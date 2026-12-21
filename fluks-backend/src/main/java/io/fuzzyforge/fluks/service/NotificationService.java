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
import io.yupiik.fusion.framework.api.scope.ApplicationScoped;
import org.apache.camel.ProducerTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Service d'envoi de digests et d'alertes urgentes via Apache Camel (camel-mail).
 * Conçu de manière extensible pour accueillir d'autres canaux (ex. Web Push / Firebase) en v2.
 */
@ApplicationScoped
public class NotificationService {

    private static final Logger log = Logger.getLogger(NotificationService.class.getName());

    private final FluksConfiguration config;

    public NotificationService(final FluksConfiguration config) {
        this.config = config;
    }

    public boolean isEmailConfigured() {
        return config != null
                && config.smtpHost() != null && !config.smtpHost().isBlank()
                && config.digestTo() != null && !config.digestTo().isBlank();
    }

    public String buildDigestText(final List<FeedItemEntity> items) {
        final var sb = new StringBuilder();
        sb.append("Fluks — Digest de veille (").append(items.size()).append(" articles)\n");
        sb.append("====================================================\n\n");
        for (final var item : items) {
            final var badge = switch (item.priority()) {
                case "URGENT" -> "[URGENT] ";
                case "HIGHLIGHT" -> "[★] ";
                default -> "";
            };
            sb.append(badge).append(item.title()).append("\n");
            sb.append("  Source : ").append(item.sourceName());
            if (item.tags() != null && !item.tags().isBlank()) {
                sb.append(" · Tags : ").append(item.tags());
            }
            sb.append("\n");
            sb.append("  Lien   : ").append(item.url()).append("\n");
            if (item.summary() != null && !item.summary().isBlank()) {
                sb.append("  ").append(item.summary()).append("\n");
            }
            sb.append("\n");
        }
        sb.append("--\nForged by FuzzyForge · Fluks\n");
        return sb.toString();
    }

    public boolean sendEmail(final ProducerTemplate producer,
                             final String recipientOverride,
                             final String subject,
                             final String body) {
        if (config == null || config.smtpHost() == null || config.smtpHost().isBlank() || producer == null) {
            log.info("SMTP not configured — skipping email send for subject: " + subject);
            return false;
        }
        final var to = recipientOverride != null && !recipientOverride.isBlank()
                ? recipientOverride.trim()
                : config.digestTo();
        if (to == null || to.isBlank()) {
            log.info("No recipient email configured — skipping email send.");
            return false;
        }
        try {
            final var uri = buildSmtpUri();
            final Map<String, Object> headers = new HashMap<>();
            headers.put("From", config.smtpFrom());
            headers.put("To", to);
            headers.put("Subject", subject);
            headers.put("Content-Type", "text/plain; charset=UTF-8");
            producer.sendBodyAndHeaders(uri, body, headers);
            return true;
        } catch (final Exception e) {
            log.log(Level.WARNING, "Failed to send email via Apache Camel SMTP: " + e.getMessage(), e);
            return false;
        }
    }

    private String buildSmtpUri() {
        final var sb = new StringBuilder("smtp://")
                .append(config.smtpHost().trim())
                .append(":")
                .append(config.smtpPort());
        final var params = new StringBuilder();
        if (config.smtpUsername() != null && !config.smtpUsername().isBlank()) {
            params.append("username=").append(config.smtpUsername());
        }
        if (config.smtpPassword() != null && !config.smtpPassword().isBlank()) {
            if (!params.isEmpty()) params.append("&");
            params.append("password=").append(config.smtpPassword());
        }
        if (config.smtpStartTls()) {
            if (!params.isEmpty()) params.append("&");
            params.append("mail.smtp.starttls.enable=true");
        }
        if (!params.isEmpty()) {
            sb.append("?").append(params);
        }
        return sb.toString();
    }
}
