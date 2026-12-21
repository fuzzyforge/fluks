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

import io.fuzzyforge.fluks.configuration.FluksConfiguration;
import io.fuzzyforge.fluks.service.NotificationService;
import io.yupiik.fusion.framework.api.scope.ApplicationScoped;
import io.yupiik.fusion.framework.build.api.http.HttpMatcher;
import io.yupiik.fusion.framework.build.api.json.JsonModel;
import io.yupiik.fusion.http.server.api.Request;
import io.yupiik.fusion.http.server.api.Response;
import io.yupiik.fusion.json.JsonMapper;

@ApplicationScoped
public class AuthEndpoint {

    private final FluksConfiguration config;
    private final NotificationService notificationService;
    private final JsonMapper jsonMapper;

    public AuthEndpoint(final FluksConfiguration config,
                        final NotificationService notificationService,
                        final JsonMapper jsonMapper) {
        this.config = config;
        this.notificationService = notificationService;
        this.jsonMapper = jsonMapper;
    }

    @HttpMatcher(methods = "GET", path = "/api/auth/config", pathMatching = HttpMatcher.PathMatching.EXACT)
    public Response config(final Request request) {
        final var body = new AuthConfig(
                config.oidcEnabled(),
                config.oidcIssuer(),
                config.oidcClientId(),
                notificationService.isEmailConfigured());
        return Response.of()
                .status(200)
                .header("Content-Type", "application/json")
                .body(jsonMapper.toString(body))
                .build();
    }

    @HttpMatcher(methods = "GET", path = "/api/health", pathMatching = HttpMatcher.PathMatching.EXACT)
    public Response health(final Request request) {
        return Response.of()
                .status(200)
                .header("Content-Type", "application/json")
                .body(jsonMapper.toString(new HealthResponse("UP", "fluks")))
                .build();
    }

    @JsonModel
    public record AuthConfig(boolean enabled, String issuer, String clientId, boolean emailConfigured) {}

    @JsonModel
    public record HealthResponse(String status, String app) {}
}
