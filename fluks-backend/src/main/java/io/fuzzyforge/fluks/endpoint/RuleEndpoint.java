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

import io.fuzzyforge.fluks.persistence.RuleEntity;
import io.fuzzyforge.fluks.repository.RuleRepository;
import io.fuzzyforge.fluks.security.OidcAuthService;
import io.yupiik.fusion.framework.api.scope.ApplicationScoped;
import io.yupiik.fusion.framework.build.api.http.HttpMatcher;
import io.yupiik.fusion.framework.build.api.json.JsonModel;
import io.yupiik.fusion.http.server.api.Request;
import io.yupiik.fusion.http.server.api.Response;
import io.yupiik.fusion.json.JsonMapper;

@ApplicationScoped
public class RuleEndpoint {

    private final RuleRepository ruleRepository;
    private final OidcAuthService authService;
    private final JsonMapper jsonMapper;

    public RuleEndpoint(final RuleRepository ruleRepository,
                        final OidcAuthService authService,
                        final JsonMapper jsonMapper) {
        this.ruleRepository = ruleRepository;
        this.authService = authService;
        this.jsonMapper = jsonMapper;
    }

    @HttpMatcher(methods = "GET", path = "/api/rules", pathMatching = HttpMatcher.PathMatching.EXACT)
    public Response list(final Request request) {
        final var userId = authService.resolveUserId(request).orElse(null);
        if (userId == null) return unauthorized();
        return ok(ruleRepository.findAllByUserId(userId));
    }

    @HttpMatcher(methods = "POST", path = "/api/rules", pathMatching = HttpMatcher.PathMatching.EXACT)
    public Response create(final Request request, final RulePayload payload) {
        final var userId = authService.resolveUserId(request).orElse(null);
        if (userId == null) return unauthorized();
        if (payload == null || payload.name() == null || payload.name().isBlank()
                || payload.pattern() == null || payload.pattern().isBlank()) {
            return Response.of().status(400).header("Content-Type", "application/json")
                    .body("{\"error\":\"name and pattern are required\"}").build();
        }
        final var entity = new RuleEntity(
                null,
                userId,
                payload.name().trim(),
                payload.pattern().trim(),
                Boolean.TRUE.equals(payload.isRegex()),
                payload.action() != null && !payload.action().isBlank() ? payload.action().trim().toUpperCase() : "HIGHLIGHT",
                payload.targetTag() != null ? payload.targetTag().trim() : "",
                payload.enabled() == null || payload.enabled()
        );
        return Response.of().status(201).header("Content-Type", "application/json")
                .body(jsonMapper.toString(ruleRepository.save(entity))).build();
    }

    @HttpMatcher(methods = "PUT", path = "/api/rules/", pathMatching = HttpMatcher.PathMatching.STARTS_WITH)
    public Response update(final Request request, final RulePayload p) {
        final var userId = authService.resolveUserId(request).orElse(null);
        if (userId == null) return unauthorized();
        final var id = request.path().substring("/api/rules/".length());
        final var existingOpt = ruleRepository.findByIdAndUserId(id, userId);
        if (existingOpt.isEmpty()) {
            return Response.of().status(404).header("Content-Type", "application/json")
                    .body("{\"error\":\"Rule not found\"}").build();
        }
        final var e = existingOpt.get();
        if (p == null) {
            return Response.of().status(400).header("Content-Type", "application/json")
                    .body("{\"error\":\"Invalid payload\"}").build();
        }
        final var updated = new RuleEntity(
                e.id(), userId,
                p.name() != null && !p.name().isBlank() ? p.name().trim() : e.name(),
                p.pattern() != null && !p.pattern().isBlank() ? p.pattern().trim() : e.pattern(),
                p.isRegex() != null ? p.isRegex() : e.isRegex(),
                p.action() != null && !p.action().isBlank() ? p.action().trim().toUpperCase() : e.action(),
                p.targetTag() != null ? p.targetTag().trim() : e.targetTag(),
                p.enabled() != null ? p.enabled() : e.enabled()
        );
        return ok(ruleRepository.update(updated));
    }

    @HttpMatcher(methods = "DELETE", path = "/api/rules/", pathMatching = HttpMatcher.PathMatching.STARTS_WITH)
    public Response delete(final Request request) {
        final var userId = authService.resolveUserId(request).orElse(null);
        if (userId == null) return unauthorized();
        final var id = request.path().substring("/api/rules/".length());
        if (ruleRepository.findByIdAndUserId(id, userId).isEmpty()) {
            return Response.of().status(404).header("Content-Type", "application/json")
                    .body("{\"error\":\"Rule not found\"}").build();
        }
        ruleRepository.delete(id, userId);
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

    @JsonModel
    public record RulePayload(String name, String pattern, Boolean isRegex, String action, String targetTag, Boolean enabled) {}
}
