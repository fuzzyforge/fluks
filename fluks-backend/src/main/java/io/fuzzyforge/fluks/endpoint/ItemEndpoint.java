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

import io.fuzzyforge.fluks.persistence.FeedItemEntity;
import io.fuzzyforge.fluks.repository.FeedItemRepository;
import io.fuzzyforge.fluks.security.OidcAuthService;
import io.fuzzyforge.fluks.service.LuceneSearchService;
import io.yupiik.fusion.framework.api.scope.ApplicationScoped;
import io.yupiik.fusion.framework.build.api.http.HttpMatcher;
import io.yupiik.fusion.framework.build.api.json.JsonModel;
import io.yupiik.fusion.http.server.api.Request;
import io.yupiik.fusion.http.server.api.Response;
import io.yupiik.fusion.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@ApplicationScoped
public class ItemEndpoint {

    private final FeedItemRepository itemRepository;
    private final LuceneSearchService luceneSearchService;
    private final OidcAuthService authService;
    private final JsonMapper jsonMapper;

    public ItemEndpoint(final FeedItemRepository itemRepository,
                        final LuceneSearchService luceneSearchService,
                        final OidcAuthService authService,
                        final JsonMapper jsonMapper) {
        this.itemRepository = itemRepository;
        this.luceneSearchService = luceneSearchService;
        this.authService = authService;
        this.jsonMapper = jsonMapper;
    }

    @HttpMatcher(methods = "GET", path = "/api/items", pathMatching = HttpMatcher.PathMatching.EXACT)
    public Response list(final Request request) {
        final var userId = authService.resolveUserId(request).orElse(null);
        if (userId == null) return unauthorized();

        final var q = request.parameter("q");
        final var filter = request.parameter("filter");
        final var sourceId = request.parameter("sourceId");
        final var tag = request.parameter("tag");
        final int limit = parseLimit(request.parameter("limit"), 100);

        List<FeedItemEntity> items;
        if (q != null && !q.isBlank()) {
            final var matchedIds = luceneSearchService.searchItemIds(userId, q, limit);
            if (matchedIds.isEmpty()) {
                return ok(List.of());
            }
            final Map<String, FeedItemEntity> byId = itemRepository.findByUserId(userId, 200).stream()
                    .collect(Collectors.toMap(FeedItemEntity::id, Function.identity(), (a, b) -> a));
            items = new ArrayList<>();
            for (final var id : matchedIds) {
                final var found = byId.get(id);
                if (found != null) {
                    items.add(found);
                }
            }
        } else {
            items = itemRepository.findByUserId(userId, limit);
        }

        final var filtered = items.stream()
                .filter(i -> matchesFilter(i, filter))
                .filter(i -> sourceId == null || sourceId.isBlank() || sourceId.equals(i.sourceId()))
                .filter(i -> tag == null || tag.isBlank() || hasTag(i.tags(), tag))
                .toList();

        return ok(filtered);
    }

    @HttpMatcher(methods = "POST", path = "/api/items/mark-all-read", pathMatching = HttpMatcher.PathMatching.EXACT)
    public Response markAllRead(final Request request) {
        final var userId = authService.resolveUserId(request).orElse(null);
        if (userId == null) return unauthorized();
        final int updated = itemRepository.markAllRead(userId);
        return ok(new MarkAllReadResponse(updated));
    }

    @HttpMatcher(methods = "PUT", path = "/api/items/", pathMatching = HttpMatcher.PathMatching.STARTS_WITH)
    public Response patch(final Request request, final ItemPatchPayload payload) {
        final var userId = authService.resolveUserId(request).orElse(null);
        if (userId == null) return unauthorized();
        final var id = request.path().substring("/api/items/".length());
        final var existingOpt = itemRepository.findByIdAndUserId(id, userId);
        if (existingOpt.isEmpty()) {
            return Response.of().status(404).header("Content-Type", "application/json")
                    .body("{\"error\":\"Item not found\"}").build();
        }
        final var e = existingOpt.get();
        if (payload == null) {
            return Response.of().status(400).header("Content-Type", "application/json")
                    .body("{\"error\":\"Invalid payload\"}").build();
        }
        final var updated = new FeedItemEntity(
                e.id(), e.userId(), e.sourceId(), e.sourceName(), e.fingerprint(),
                e.title(), e.url(), e.author(), e.summary(), e.tags(), e.priority(),
                payload.readFlag() != null ? payload.readFlag() : e.readFlag(),
                payload.starred() != null ? payload.starred() : e.starred(),
                payload.readLater() != null ? payload.readLater() : e.readLater(),
                e.publishedAt(), e.fetchedAt()
        );
        return ok(itemRepository.update(updated));
    }

    private static boolean matchesFilter(final FeedItemEntity item, final String filter) {
        if (filter == null || filter.isBlank() || "all".equalsIgnoreCase(filter)) {
            return true;
        }
        return switch (filter.toLowerCase(Locale.ROOT)) {
            case "unread" -> !item.readFlag();
            case "starred" -> item.starred();
            case "read_later", "readlater" -> item.readLater();
            case "urgent" -> "URGENT".equalsIgnoreCase(item.priority());
            case "highlight" -> "HIGHLIGHT".equalsIgnoreCase(item.priority()) || "URGENT".equalsIgnoreCase(item.priority());
            default -> true;
        };
    }

    private static boolean hasTag(final String csv, final String target) {
        if (csv == null || csv.isBlank()) return false;
        final var needle = target.trim().toLowerCase(Locale.ROOT);
        for (final var part : csv.split(",")) {
            if (part.trim().toLowerCase(Locale.ROOT).equals(needle)) {
                return true;
            }
        }
        return false;
    }

    private static int parseLimit(final String raw, final int fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            return Math.max(1, Math.min(200, Integer.parseInt(raw.trim())));
        } catch (final NumberFormatException e) {
            return fallback;
        }
    }

    private Response ok(final Object body) {
        return Response.of().status(200).header("Content-Type", "application/json")
                .body(jsonMapper.toString(body)).build();
    }

    private Response unauthorized() {
        return Response.of().status(401).header("Content-Type", "application/json")
                .body("{\"error\":\"Unauthorized\"}").build();
    }

    @JsonModel
    public record ItemPatchPayload(Boolean readFlag, Boolean starred, Boolean readLater) {}

    @JsonModel
    public record MarkAllReadResponse(int updated) {}
}
