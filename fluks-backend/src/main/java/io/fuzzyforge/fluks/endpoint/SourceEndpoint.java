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

package io.fuzzyforge.fluks.endpoint;

import io.fuzzyforge.fluks.persistence.SourceEntity;
import io.fuzzyforge.fluks.repository.FeedItemRepository;
import io.fuzzyforge.fluks.repository.SourceRepository;
import io.fuzzyforge.fluks.security.OidcAuthService;
import io.fuzzyforge.fluks.service.IngestionService;
import io.fuzzyforge.fluks.service.LuceneSearchService;
import io.yupiik.fusion.framework.api.scope.ApplicationScoped;
import io.yupiik.fusion.framework.build.api.http.HttpMatcher;
import io.yupiik.fusion.framework.build.api.json.JsonModel;
import io.yupiik.fusion.http.server.api.Request;
import io.yupiik.fusion.http.server.api.Response;
import io.yupiik.fusion.json.JsonMapper;

import java.util.List;

@ApplicationScoped
public class SourceEndpoint {

    private final SourceRepository sourceRepository;
    private final FeedItemRepository itemRepository;
    private final IngestionService ingestionService;
    private final LuceneSearchService luceneSearchService;
    private final OidcAuthService authService;
    private final JsonMapper jsonMapper;

    public SourceEndpoint(final SourceRepository sourceRepository,
                          final FeedItemRepository itemRepository,
                          final IngestionService ingestionService,
                          final LuceneSearchService luceneSearchService,
                          final OidcAuthService authService,
                          final JsonMapper jsonMapper) {
        this.sourceRepository = sourceRepository;
        this.itemRepository = itemRepository;
        this.ingestionService = ingestionService;
        this.luceneSearchService = luceneSearchService;
        this.authService = authService;
        this.jsonMapper = jsonMapper;
    }

    @HttpMatcher(methods = "GET", path = "/api/sources", pathMatching = HttpMatcher.PathMatching.EXACT)
    public Response list(final Request request) {
        final var userId = authService.resolveUserId(request).orElse(null);
        if (userId == null) return unauthorized();
        return ok(sourceRepository.findAllByUserId(userId));
    }

    @HttpMatcher(methods = "POST", path = "/api/sources", pathMatching = HttpMatcher.PathMatching.EXACT)
    public Response create(final Request request, final SourcePayload payload) {
        final var userId = authService.resolveUserId(request).orElse(null);
        if (userId == null) return unauthorized();
        if (payload == null || payload.name() == null || payload.name().isBlank()
                || payload.url() == null || payload.url().isBlank()) {
            return badRequest("name and url are required");
        }
        final var entity = new SourceEntity(
                null,
                userId,
                payload.name().trim(),
                payload.type() != null && !payload.type().isBlank() ? payload.type().trim().toUpperCase() : "RSS",
                payload.url().trim(),
                payload.category() != null && !payload.category().isBlank() ? payload.category().trim() : "Tech",
                payload.tags() != null ? payload.tags().trim() : "",
                payload.enabled() == null || payload.enabled(),
                null,
                null
        );
        final var saved = sourceRepository.save(entity);
        return Response.of().status(201).header("Content-Type", "application/json")
                .body(jsonMapper.toString(saved)).build();
    }

    @HttpMatcher(methods = "POST", path = "/api/sources/poll-all", pathMatching = HttpMatcher.PathMatching.EXACT)
    public Response pollAll(final Request request) {
        final var userId = authService.resolveUserId(request).orElse(null);
        if (userId == null) return unauthorized();
        final var result = ingestionService.pollAllForUser(userId);
        return ok(new PollResponse(result.sourcesPolled(), result.newItems(), result.urgentAlerts(), result.errors()));
    }

    @HttpMatcher(methods = "POST", path = "/api/sources/", pathMatching = HttpMatcher.PathMatching.STARTS_WITH)
    public Response pollOne(final Request request) {
        final var userId = authService.resolveUserId(request).orElse(null);
        if (userId == null) return unauthorized();
        final var path = request.path();
        if (!path.endsWith("/poll")) {
            return notFound();
        }
        final var id = path.substring("/api/sources/".length(), path.length() - "/poll".length());
        final var sourceOpt = sourceRepository.findByIdAndUserId(id, userId);
        if (sourceOpt.isEmpty()) return notFound();
        final var result = ingestionService.pollSource(sourceOpt.get());
        return ok(new PollResponse(result.sourcesPolled(), result.newItems(), result.urgentAlerts(), result.errors()));
    }

    @HttpMatcher(methods = "PUT", path = "/api/sources/", pathMatching = HttpMatcher.PathMatching.STARTS_WITH)
    public Response update(final Request request, final SourcePayload payload) {
        final var userId = authService.resolveUserId(request).orElse(null);
        if (userId == null) return unauthorized();
        final var id = request.path().substring("/api/sources/".length());
        final var existingOpt = sourceRepository.findByIdAndUserId(id, userId);
        if (existingOpt.isEmpty()) return notFound();
        final var existing = existingOpt.get();
        if (payload == null) return badRequest("invalid payload");
        final var updated = new SourceEntity(
                existing.id(),
                userId,
                payload.name() != null && !payload.name().isBlank() ? payload.name().trim() : existing.name(),
                payload.type() != null && !payload.type().isBlank() ? payload.type().trim().toUpperCase() : existing.type(),
                payload.url() != null && !payload.url().isBlank() ? payload.url().trim() : existing.url(),
                payload.category() != null && !payload.category().isBlank() ? payload.category().trim() : existing.category(),
                payload.tags() != null ? payload.tags().trim() : existing.tags(),
                payload.enabled() != null ? payload.enabled() : existing.enabled(),
                existing.lastPolledAt(),
                existing.lastError()
        );
        return ok(sourceRepository.update(updated));
    }

    @HttpMatcher(methods = "DELETE", path = "/api/sources/", pathMatching = HttpMatcher.PathMatching.STARTS_WITH)
    public Response delete(final Request request) {
        final var userId = authService.resolveUserId(request).orElse(null);
        if (userId == null) return unauthorized();
        final var id = request.path().substring("/api/sources/".length());
        if (sourceRepository.findByIdAndUserId(id, userId).isEmpty()) return notFound();
        itemRepository.deleteBySourceId(id, userId);
        luceneSearchService.deleteBySourceId(id);
        sourceRepository.delete(id, userId);
        return Response.of().status(204).build();
    }

    private Response ok(final Object body) {
        return Response.of().status(200).header("Content-Type", "application/json")
                .body(jsonMapper.toString(body)).build();
    }

    private Response unauthorized() {
        return Response.of().status(401).header("Content-Type", "application/json")
                .body("{\"error\":\"Unauthorized\"}").build();
    }

    private Response badRequest(final String msg) {
        return Response.of().status(400).header("Content-Type", "application/json")
                .body("{\"error\":\"" + msg.replace("\"", "'") + "\"}").build();
    }

    private Response notFound() {
        return Response.of().status(404).header("Content-Type", "application/json")
                .body("{\"error\":\"Not found\"}").build();
    }

    @JsonModel
    public record SourcePayload(String name, String type, String url, String category, String tags, Boolean enabled) {}

    @JsonModel
    public record PollResponse(int sourcesPolled, int newItems, int urgentAlerts, List<String> errors) {}
}
