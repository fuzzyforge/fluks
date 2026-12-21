/*
 * Copyright 2026 FuzzyForge
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package io.fuzzyforge.fluks.service;

import io.fuzzyforge.fluks.configuration.FluksConfiguration;
import io.fuzzyforge.fluks.persistence.FeedItemEntity;
import io.fuzzyforge.fluks.persistence.SourceEntity;
import io.fuzzyforge.fluks.repository.FeedItemRepository;
import io.fuzzyforge.fluks.repository.RuleRepository;
import io.fuzzyforge.fluks.repository.SourceRepository;
import io.yupiik.fusion.framework.api.scope.ApplicationScoped;
import io.yupiik.fusion.json.JsonMapper;
import org.apache.camel.CamelContext;
import org.apache.camel.Exchange;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.impl.DefaultCamelContext;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Orchestrateur d'ingestion multi-sources basé sur Apache Camel 4 :
 * télécharge les flux via camel-http, déduplique, applique RuleEngine, indexe dans Apache Lucene
 * et déclenche les alertes email via camel-mail.
 */
@ApplicationScoped
public class IngestionService implements AutoCloseable {

    private static final Logger log = Logger.getLogger(IngestionService.class.getName());
    private static final String USER_AGENT = "Fluks/0.1 (+https://fuzzyforge.org)";

    private final FluksConfiguration config;
    private final JsonMapper jsonMapper;
    private final SourceRepository sourceRepository;
    private final FeedItemRepository itemRepository;
    private final RuleRepository ruleRepository;
    private final RuleEngine ruleEngine;
    private final LuceneSearchService luceneSearchService;
    private final NotificationService notificationService;

    private final CamelContext camelContext;
    private final ProducerTemplate producer;
    private final ScheduledExecutorService scheduler;

    public IngestionService(final FluksConfiguration config,
                            final JsonMapper jsonMapper,
                            final SourceRepository sourceRepository,
                            final FeedItemRepository itemRepository,
                            final RuleRepository ruleRepository,
                            final RuleEngine ruleEngine,
                            final LuceneSearchService luceneSearchService,
                            final NotificationService notificationService) {
        this.config = config;
        this.jsonMapper = jsonMapper;
        this.sourceRepository = sourceRepository;
        this.itemRepository = itemRepository;
        this.ruleRepository = ruleRepository;
        this.ruleEngine = ruleEngine;
        this.luceneSearchService = luceneSearchService;
        this.notificationService = notificationService;

        if (config == null || jsonMapper == null) {
            this.camelContext = null;
            this.producer = null;
            this.scheduler = null;
            return;
        }

        try {
            this.camelContext = new DefaultCamelContext();
            this.camelContext.addRoutes(new RouteBuilder() {
                @Override
                public void configure() {
                    from("direct:fetch-source")
                            .routeId("fluks-fetch-source")
                            .setHeader(Exchange.HTTP_METHOD, constant("GET"))
                            .setHeader("User-Agent", constant(USER_AGENT))
                            .toD("${header.targetUrl}");
                }
            });
            this.camelContext.start();
            this.producer = camelContext.createProducerTemplate();
        } catch (final Exception e) {
            throw new IllegalStateException("Failed to start Apache Camel context for Fluks", e);
        }

        if (config.pollIntervalSeconds() > 0 && sourceRepository != null) {
            this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
                final var t = new Thread(r, "fluks-poller");
                t.setDaemon(true);
                return t;
            });
            final int interval = Math.max(60, config.pollIntervalSeconds());
            this.scheduler.scheduleWithFixedDelay(this::pollAllEnabledSafely, 30, interval, TimeUnit.SECONDS);
        } else {
            this.scheduler = null;
        }
    }

    public record PollResult(int sourcesPolled, int newItems, int urgentAlerts, List<String> errors) {}

    public PollResult pollAllForUser(final String userId) {
        final var sources = sourceRepository.findAllByUserId(userId).stream()
                .filter(SourceEntity::enabled)
                .toList();
        int totalNew = 0;
        int totalUrgent = 0;
        final var errors = new java.util.ArrayList<String>();
        for (final var source : sources) {
            final var r = pollSource(source);
            totalNew += r.newItems();
            totalUrgent += r.urgentAlerts();
            errors.addAll(r.errors());
        }
        return new PollResult(sources.size(), totalNew, totalUrgent, errors);
    }

    public PollResult pollSource(final SourceEntity source) {
        if (producer == null || source == null) {
            return new PollResult(0, 0, 0, List.of("Ingestion service not initialized"));
        }
        final var now = Instant.now().toString();
        final var fetchUrl = FeedParsers.resolveFetchUrl(source.type(), source.url());
        try {
            final Map<String, Object> headers = new HashMap<>();
            headers.put("targetUrl", fetchUrl);
            if ("GITHUB_RELEASES".equalsIgnoreCase(source.type())) {
                headers.put("Accept", "application/vnd.github+json");
                if (config.githubToken() != null && !config.githubToken().isBlank()) {
                    headers.put("Authorization", "Bearer " + config.githubToken().trim());
                }
            }
            final var body = producer.requestBodyAndHeaders("direct:fetch-source", null, headers, String.class);
            final var rawItems = FeedParsers.parse(source.type(), body, jsonMapper);
            final var rules = ruleRepository.findAllByUserId(source.userId());

            int inserted = 0;
            int urgentSent = 0;

            for (final var raw : rawItems) {
                final var fp = FeedParsers.fingerprint(raw.url(), raw.title());
                if (itemRepository.existsByFingerprint(source.userId(), fp)) {
                    continue;
                }
                final var baseTags = combineTags(source.tags(), raw.tags());
                final var eval = ruleEngine.evaluate(raw.title(), raw.summary(), source.name(), baseTags, rules);

                final var entity = new FeedItemEntity(
                        null,
                        source.userId(),
                        source.id(),
                        source.name(),
                        fp,
                        raw.title(),
                        raw.url(),
                        raw.author(),
                        raw.summary(),
                        eval.mergedTags(),
                        eval.priority(),
                        false,
                        false,
                        false,
                        raw.publishedAt(),
                        now
                );
                final var saved = itemRepository.save(entity);
                luceneSearchService.indexItem(saved);
                inserted++;

                if ("URGENT".equals(saved.priority()) && notificationService.isEmailConfigured()) {
                    final var sent = notificationService.sendEmail(
                            producer,
                            null,
                            "[Fluks URGENT] " + saved.title(),
                            notificationService.buildDigestText(List.of(saved)));
                    if (sent) {
                        urgentSent++;
                    }
                }
            }

            sourceRepository.update(new SourceEntity(
                    source.id(), source.userId(), source.name(), source.type(), source.url(),
                    source.category(), source.tags(), source.enabled(), now, ""));
            return new PollResult(1, inserted, urgentSent, List.of());
        } catch (final Exception e) {
            final var msg = source.name() + ": " + e.getMessage();
            log.log(Level.WARNING, "Failed to poll source " + source.name(), e);
            sourceRepository.update(new SourceEntity(
                    source.id(), source.userId(), source.name(), source.type(), source.url(),
                    source.category(), source.tags(), source.enabled(), now, e.getMessage()));
            return new PollResult(1, 0, 0, List.of(msg));
        }
    }

    public boolean sendDigestEmail(final String userId, final String recipientOverride) {
        if (producer == null) {
            return false;
        }
        final var unread = itemRepository.findUnreadByUserId(userId, 40);
        if (unread.isEmpty()) {
            return false;
        }
        final var body = notificationService.buildDigestText(unread);
        return notificationService.sendEmail(
                producer,
                recipientOverride,
                "[Fluks] Digest de veille (" + unread.size() + " non lus)",
                body);
    }

    private void pollAllEnabledSafely() {
        try {
            for (final var source : sourceRepository.findAllEnabled()) {
                pollSource(source);
            }
        } catch (final Exception e) {
            log.log(Level.WARNING, "Scheduled poll failed", e);
        }
    }

    private static String combineTags(final String a, final String b) {
        if (a == null || a.isBlank()) return b == null ? "" : b;
        if (b == null || b.isBlank()) return a;
        return a + "," + b;
    }

    @Override
    public void close() {
        if (scheduler != null) {
            scheduler.shutdownNow();
        }
        if (camelContext != null) {
            try {
                camelContext.stop();
            } catch (final Exception e) {
                log.log(Level.WARNING, "Error stopping Camel context", e);
            }
        }
    }
}
