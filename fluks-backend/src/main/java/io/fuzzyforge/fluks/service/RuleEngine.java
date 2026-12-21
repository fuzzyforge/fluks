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

import io.fuzzyforge.fluks.persistence.RuleEntity;
import io.yupiik.fusion.framework.api.scope.ApplicationScoped;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Moteur de règles anti-bruit : évalue les mots-clés / regex sur le titre, le résumé et la source
 * pour classer chaque article en NORMAL, HIGHLIGHT, URGENT ou MUTED et lui appliquer des tags.
 */
@ApplicationScoped
public class RuleEngine {

    public record Evaluation(String priority, String mergedTags) {}

    public Evaluation evaluate(final String title,
                               final String summary,
                               final String sourceName,
                               final String baseTags,
                               final List<RuleEntity> rules) {
        final var corpus = ((title == null ? "" : title) + " "
                + (summary == null ? "" : summary) + " "
                + (sourceName == null ? "" : sourceName)).toLowerCase(Locale.ROOT);
        final var rawCorpus = (title == null ? "" : title) + " "
                + (summary == null ? "" : summary) + " "
                + (sourceName == null ? "" : sourceName);

        final Set<String> tags = new LinkedHashSet<>();
        addSplitTags(tags, baseTags);

        boolean muted = false;
        boolean urgent = false;
        boolean highlight = false;

        if (rules != null) {
            for (final var rule : rules) {
                if (rule == null || !rule.enabled() || rule.pattern() == null || rule.pattern().isBlank()) {
                    continue;
                }
                if (!matches(rule, corpus, rawCorpus)) {
                    continue;
                }
                final var action = rule.action() == null ? "HIGHLIGHT" : rule.action().trim().toUpperCase(Locale.ROOT);
                switch (action) {
                    case "MUTE" -> muted = true;
                    case "URGENT" -> urgent = true;
                    case "HIGHLIGHT" -> highlight = true;
                    default -> {
                        // TAG only
                    }
                }
                addSplitTags(tags, rule.targetTag());
            }
        }

        final String priority;
        if (muted) {
            priority = "MUTED";
        } else if (urgent) {
            priority = "URGENT";
        } else if (highlight) {
            priority = "HIGHLIGHT";
        } else {
            priority = "NORMAL";
        }

        return new Evaluation(priority, String.join(",", tags));
    }

    private static boolean matches(final RuleEntity rule, final String lowerCorpus, final String rawCorpus) {
        final var pattern = rule.pattern().trim();
        if (rule.isRegex()) {
            try {
                return Pattern.compile(pattern, Pattern.CASE_INSENSITIVE).matcher(rawCorpus).find();
            } catch (final PatternSyntaxException ignored) {
                return false;
            }
        }
        final var tokens = pattern.split(",");
        for (final var token : tokens) {
            final var cleaned = token.trim().toLowerCase(Locale.ROOT);
            if (!cleaned.isEmpty() && lowerCorpus.contains(cleaned)) {
                return true;
            }
        }
        return false;
    }

    private static void addSplitTags(final Set<String> out, final String csv) {
        if (csv == null || csv.isBlank()) {
            return;
        }
        for (final var part : csv.split(",")) {
            final var trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                out.add(trimmed);
            }
        }
    }
}
