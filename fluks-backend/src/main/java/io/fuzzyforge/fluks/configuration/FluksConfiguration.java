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

package io.fuzzyforge.fluks.configuration;

import io.yupiik.fusion.framework.build.api.configuration.Property;
import io.yupiik.fusion.framework.build.api.configuration.RootConfiguration;

@RootConfiguration("fluks")
public record FluksConfiguration(
        @Property(defaultValue = "false", documentation = "Active l'authentification OIDC JWT.")
        boolean oidcEnabled,
        @Property(defaultValue = "\"\"", documentation = "URL de l'issuer OIDC (Pocket ID / Keycloak).")
        String oidcIssuer,
        @Property(defaultValue = "\"\"", documentation = "URL JWKS (optionnelle, déduite de l'issuer si vide).")
        String oidcJwksUri,
        @Property(defaultValue = "\"fluks-web\"", documentation = "Client ID OIDC exposé à la PWA.")
        String oidcClientId,
        @Property(defaultValue = "\"fluks-data/lucene\"", documentation = "Répertoire de l'index Apache Lucene embarqué.")
        String luceneIndexDir,
        @Property(defaultValue = "900", documentation = "Intervalle de polling automatique des sources (en secondes, 0 pour désactiver).")
        int pollIntervalSeconds,
        @Property(defaultValue = "\"\"", documentation = "Hôte SMTP pour les digests et alertes email (vide = désactivé).")
        String smtpHost,
        @Property(defaultValue = "587", documentation = "Port SMTP.")
        int smtpPort,
        @Property(defaultValue = "\"\"", documentation = "Utilisateur SMTP.")
        String smtpUsername,
        @Property(defaultValue = "\"\"", documentation = "Mot de passe SMTP.")
        String smtpPassword,
        @Property(defaultValue = "true", documentation = "Active STARTTLS sur la connexion SMTP.")
        boolean smtpStartTls,
        @Property(defaultValue = "\"fluks@fuzzyforge.org\"", documentation = "Adresse expéditeur des digests et alertes.")
        String smtpFrom,
        @Property(defaultValue = "\"\"", documentation = "Adresse email destinataire par défaut des digests.")
        String digestTo,
        @Property(defaultValue = "\"\"", documentation = "Token GitHub optionnel pour éviter le rate-limit sur les releases GitHub.")
        String githubToken
) {}
