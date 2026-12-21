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

import io.fuzzyforge.fluks.repository.FeedItemRepository;
import io.fuzzyforge.fluks.security.OidcAuthService;
import io.fuzzyforge.fluks.service.IngestionService;
import io.fuzzyforge.fluks.service.NotificationService;
import io.yupiik.fusion.framework.api.scope.ApplicationScoped;
import io.yupiik.fusion.framework.build.api.http.HttpMatcher;
import io.yupiik.fusion.framework.build.api.json.JsonModel;
import io.yupiik.fusion.http.server.api.Request;
import io.yupiik.fusion.http.server.api.Response;
import io.yupiik.fusion.json.JsonMapper;

@ApplicationScoped
public class DigestEndpoint {

    private final FeedItemRepository itemRepository;
    private final NotificationService notificationService;
    private final IngestionService ingestionService;
    private final OidcAuthService authService;
    private final JsonMapper jsonMapper;

    public DigestEndpoint(final FeedItemRepository itemRepository,
                          final NotificationService notificationService,
                          final IngestionService ingestionService,
                          final OidcAuthService authService,
                          final JsonMapper jsonMapper) {
        this.itemRepository = itemRepository;
        this.notificationService = notificationService;
        this.ingestionService = ingestionService;
        this.authService = authService;
        this.jsonMapper = jsonMapper;
    }

    @HttpMatcher(methods = "GET", path = "/api/digest/preview", pathMatching = HttpMatcher.PathMatching.EXACT)
    public Response preview(final Request request) {
        final var userId = authService.resolveUserId(request).orElse(null);
        if (userId == null) return unauthorized();
        final var unread = itemRepository.findUnreadByUserId(userId, 40);
        final var body = notificationService.buildDigestText(unread);
        return ok(new DigestPreviewResponse(unread.size(), notificationService.isEmailConfigured(), body));
    }

    @HttpMatcher(methods = "POST", path = "/api/digest/send", pathMatching = HttpMatcher.PathMatching.EXACT)
    public Response send(final Request request, final DigestSendRequest req) {
        final var userId = authService.resolveUserId(request).orElse(null);
        if (userId == null) return unauthorized();
        final String to = req != null ? req.to() : null;
        final boolean sent = ingestionService.sendDigestEmail(userId, to);
        return ok(new DigestSendResponse(sent, notificationService.isEmailConfigured()));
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
    public record DigestPreviewResponse(int unreadCount, boolean emailConfigured, String previewText) {}

    @JsonModel
    public record DigestSendRequest(String to) {}

    @JsonModel
    public record DigestSendResponse(boolean sent, boolean emailConfigured) {}
}
