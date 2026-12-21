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

package io.fuzzyforge.fluks.security;

import io.fuzzyforge.fluks.configuration.FluksConfiguration;
import io.yupiik.fusion.framework.api.scope.ApplicationScoped;
import io.yupiik.fusion.http.server.api.Request;
import io.yupiik.fusion.json.JsonMapper;

import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.RSAPublicKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

/**
 * Validation OIDC JWT (RS256) agnostique de l'IdP (Pocket ID, Keycloak, Authelia...) via JWKS.
 */
@ApplicationScoped
public class OidcAuthService {

    private static final Logger log = Logger.getLogger(OidcAuthService.class.getName());
    private static final Duration HTTP_TIMEOUT = Duration.ofSeconds(5);
    private static final long JWKS_REFRESH_COOLDOWN_MS = 30_000L;

    private final FluksConfiguration config;
    private final JsonMapper jsonMapper;
    private final HttpClient httpClient;
    private final Map<String, PublicKey> keyCache = new ConcurrentHashMap<>();
    private final AtomicLong lastJwksRefreshMs = new AtomicLong(0L);

    public OidcAuthService(final FluksConfiguration config, final JsonMapper jsonMapper) {
        this.config = config;
        this.jsonMapper = jsonMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(HTTP_TIMEOUT)
                .build();
    }

    public boolean isEnabled() {
        return config != null && config.oidcEnabled();
    }

    public Optional<String> resolveUserId(final Request request) {
        if (config == null || !config.oidcEnabled()) {
            final var header = request.header("X-User-Id");
            return Optional.of(header != null && !header.isBlank() ? header.trim() : "local");
        }
        final var auth = request.header("Authorization");
        if (auth == null || !auth.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return Optional.empty();
        }
        return validateAndExtractSubject(auth.substring(7).trim());
    }

    @SuppressWarnings("unchecked")
    public Optional<String> validateAndExtractSubject(final String jwt) {
        if (jwt == null || jwt.isBlank() || config == null || jsonMapper == null) {
            return Optional.empty();
        }
        try {
            final String[] parts = jwt.split("\\.");
            if (parts.length != 3) {
                return Optional.empty();
            }
            final var decoder = Base64.getUrlDecoder();
            final var headerJson = new String(decoder.decode(parts[0]), StandardCharsets.UTF_8);
            final var payloadJson = new String(decoder.decode(parts[1]), StandardCharsets.UTF_8);
            final var signatureBytes = decoder.decode(parts[2]);

            final var header = (Map<String, Object>) jsonMapper.fromString(Object.class, headerJson);
            final var payload = (Map<String, Object>) jsonMapper.fromString(Object.class, payloadJson);

            final var alg = (String) header.get("alg");
            if (!"RS256".equals(alg)) {
                log.warning("Unsupported JWT alg: " + alg);
                return Optional.empty();
            }

            final var now = Instant.now().getEpochSecond();
            final var expObj = payload.get("exp");
            if (!(expObj instanceof Number expNum) || now >= expNum.longValue()) {
                log.warning("JWT expired");
                return Optional.empty();
            }

            final var nbfObj = payload.get("nbf");
            if (nbfObj instanceof Number nbfNum && now < nbfNum.longValue() - 30) {
                log.warning("JWT not yet valid (nbf)");
                return Optional.empty();
            }

            final var expectedIssuer = config.oidcIssuer();
            final var iss = (String) payload.get("iss");
            if (expectedIssuer != null && !expectedIssuer.isBlank() && !expectedIssuer.equals(iss)) {
                log.warning("JWT issuer mismatch");
                return Optional.empty();
            }

            final var expectedClientId = config.oidcClientId();
            if (expectedClientId != null && !expectedClientId.isBlank()
                    && !matchesClientAudience(payload, expectedClientId)) {
                log.warning("JWT audience/azp mismatch for clientId=" + expectedClientId);
                return Optional.empty();
            }

            final var kid = (String) header.get("kid");
            final var key = findPublicKey(kid);
            if (key == null) {
                log.warning("No matching JWK found for kid=" + kid);
                return Optional.empty();
            }

            final var verifier = Signature.getInstance("SHA256withRSA");
            verifier.initVerify(key);
            verifier.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
            if (!verifier.verify(signatureBytes)) {
                log.warning("Invalid JWT signature");
                return Optional.empty();
            }

            final var sub = (String) payload.get("sub");
            return sub != null && !sub.isBlank() ? Optional.of(sub) : Optional.empty();
        } catch (final Exception e) {
            log.warning("JWT validation failed: " + e.getMessage());
            return Optional.empty();
        }
    }

    private static boolean matchesClientAudience(final Map<String, Object> payload, final String expectedClientId) {
        final var azp = payload.get("azp");
        final var aud = payload.get("aud");
        if (azp == null && aud == null) {
            return true;
        }
        if (expectedClientId.equals(azp)) {
            return true;
        }
        if (aud instanceof String audStr && expectedClientId.equals(audStr)) {
            return true;
        }
        if (aud instanceof Collection<?> audList) {
            for (final var item : audList) {
                if (expectedClientId.equals(item)) {
                    return true;
                }
            }
        }
        return false;
    }

    private PublicKey findPublicKey(final String kid) {
        if (kid != null && keyCache.containsKey(kid)) {
            return keyCache.get(kid);
        }
        final long nowMs = System.currentTimeMillis();
        final long lastMs = lastJwksRefreshMs.get();
        if (keyCache.isEmpty() || nowMs - lastMs >= JWKS_REFRESH_COOLDOWN_MS) {
            if (lastJwksRefreshMs.compareAndSet(lastMs, nowMs)) {
                refreshJwks();
            }
        }
        if (kid != null) {
            return keyCache.get(kid);
        }
        return keyCache.values().stream().findFirst().orElse(null);
    }

    @SuppressWarnings("unchecked")
    private void refreshJwks() {
        try {
            final var jwksUrl = resolveJwksUrl();
            if (jwksUrl == null || jwksUrl.isBlank()) {
                return;
            }
            final var req = HttpRequest.newBuilder()
                    .uri(URI.create(jwksUrl))
                    .timeout(HTTP_TIMEOUT)
                    .GET()
                    .build();
            final var resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) {
                return;
            }
            final var root = (Map<String, Object>) jsonMapper.fromString(Object.class, resp.body());
            final var keys = (List<Map<String, Object>>) root.get("keys");
            if (keys == null) {
                return;
            }
            final var decoder = Base64.getUrlDecoder();
            final var keyFactory = KeyFactory.getInstance("RSA");
            for (final var k : keys) {
                if (!"RSA".equals(k.get("kty"))) {
                    continue;
                }
                final var n = (String) k.get("n");
                final var e = (String) k.get("e");
                final var kid = (String) k.get("kid");
                if (n == null || e == null) {
                    continue;
                }
                final var spec = new RSAPublicKeySpec(
                        new BigInteger(1, decoder.decode(n)),
                        new BigInteger(1, decoder.decode(e)));
                keyCache.put(kid != null ? kid : "default", keyFactory.generatePublic(spec));
            }
        } catch (final Exception e) {
            log.warning("Failed to refresh JWKS: " + e.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private String resolveJwksUrl() {
        if (config.oidcJwksUri() != null && !config.oidcJwksUri().isBlank()) {
            return config.oidcJwksUri();
        }
        if (config.oidcIssuer() == null || config.oidcIssuer().isBlank()) {
            return null;
        }
        try {
            final var base = config.oidcIssuer().endsWith("/")
                    ? config.oidcIssuer().substring(0, config.oidcIssuer().length() - 1)
                    : config.oidcIssuer();
            final var req = HttpRequest.newBuilder()
                    .uri(URI.create(base + "/.well-known/openid-configuration"))
                    .timeout(HTTP_TIMEOUT)
                    .GET()
                    .build();
            final var resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 200) {
                final var doc = (Map<String, Object>) jsonMapper.fromString(Object.class, resp.body());
                return (String) doc.get("jwks_uri");
            }
        } catch (final Exception e) {
            log.warning("OIDC discovery failed: " + e.getMessage());
        }
        return null;
    }
}
