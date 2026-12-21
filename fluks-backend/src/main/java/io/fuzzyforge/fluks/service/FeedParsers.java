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

import io.yupiik.fusion.json.JsonMapper;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Parseurs multi-sources : RSS 2.0, Atom 1.0 (incl. YouTube & lists.apache.org),
 * GitHub Releases et Maven Central.
 */
public final class FeedParsers {

    private static final Pattern HTML_TAGS = Pattern.compile("<[^>]+>");
    private static final Pattern MULTI_SPACE = Pattern.compile("\\s+");

    private FeedParsers() {}

    public record RawItem(
            String title,
            String url,
            String author,
            String summary,
            String publishedAt,
            String tags
    ) {}

    public static String resolveFetchUrl(final String type, final String rawUrl) {
        if (rawUrl == null) {
            return "";
        }
        final var trimmed = rawUrl.trim();
        final var normalizedType = type == null ? "RSS" : type.trim().toUpperCase(Locale.ROOT);
        return switch (normalizedType) {
            case "GITHUB_RELEASES" -> {
                if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                    if (trimmed.contains("api.github.com/")) {
                        yield trimmed;
                    }
                    final var cleaned = trimmed.replaceFirst("^https?://github\\.com/", "").replaceFirst("/+$", "");
                    yield "https://api.github.com/repos/" + cleaned + "/releases?per_page=15";
                }
                yield "https://api.github.com/repos/" + trimmed + "/releases?per_page=15";
            }
            case "MAVEN_CENTRAL" -> {
                if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                    yield trimmed;
                }
                final var parts = trimmed.split(":");
                if (parts.length >= 2) {
                    final var q = URLEncoder.encode("g:\"" + parts[0].trim() + "\" AND a:\"" + parts[1].trim() + "\"", StandardCharsets.UTF_8);
                    yield "https://search.maven.org/solrsearch/select?q=" + q + "&core=gav&rows=10&wt=json";
                }
                final var q = URLEncoder.encode(trimmed, StandardCharsets.UTF_8);
                yield "https://search.maven.org/solrsearch/select?q=" + q + "&rows=10&wt=json";
            }
            case "YOUTUBE" -> {
                if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                    yield trimmed;
                }
                yield "https://www.youtube.com/feeds/videos.xml?channel_id=" + URLEncoder.encode(trimmed, StandardCharsets.UTF_8);
            }
            default -> trimmed;
        };
    }

    public static List<RawItem> parse(final String type, final String body, final JsonMapper jsonMapper) {
        if (body == null || body.isBlank()) {
            return List.of();
        }
        final var normalizedType = type == null ? "RSS" : type.trim().toUpperCase(Locale.ROOT);
        return switch (normalizedType) {
            case "GITHUB_RELEASES" -> parseGitHubReleases(body, jsonMapper);
            case "MAVEN_CENTRAL" -> parseMavenCentral(body, jsonMapper);
            default -> parseRssOrAtom(body);
        };
    }

    public static List<RawItem> parseRssOrAtom(final String xml) {
        final var results = new ArrayList<RawItem>();
        try {
            final var factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);

            final var doc = factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
            final var root = doc.getDocumentElement();
            if (root == null) {
                return results;
            }
            final var rootName = localName(root);
            if ("feed".equalsIgnoreCase(rootName)) {
                final var entries = root.getElementsByTagNameNS("*", "entry");
                for (int i = 0; i < entries.getLength() && i < 30; i++) {
                    if (entries.item(i) instanceof Element entry) {
                        final var title = cleanText(firstChildText(entry, "title"));
                        final var url = extractAtomLink(entry);
                        final var author = cleanText(firstDescendantText(entry, "name"));
                        var summary = firstChildText(entry, "summary");
                        if (summary.isBlank()) {
                            summary = firstChildText(entry, "content");
                        }
                        if (summary.isBlank()) {
                            summary = firstDescendantText(entry, "description");
                        }
                        var published = firstChildText(entry, "published");
                        if (published.isBlank()) {
                            published = firstChildText(entry, "updated");
                        }
                        if (published.isBlank()) {
                            published = Instant.now().toString();
                        }
                        final var cats = extractCategories(entry);
                        if (!title.isBlank() && !url.isBlank()) {
                            results.add(new RawItem(title, url, author, truncate(cleanHtml(summary), 480), published, cats));
                        }
                    }
                }
            } else {
                final var items = root.getElementsByTagNameNS("*", "item");
                for (int i = 0; i < items.getLength() && i < 30; i++) {
                    if (items.item(i) instanceof Element item) {
                        final var title = cleanText(firstChildText(item, "title"));
                        final var url = cleanText(firstChildText(item, "link"));
                        var author = cleanText(firstChildText(item, "author"));
                        if (author.isBlank()) {
                            author = cleanText(firstChildText(item, "creator"));
                        }
                        var summary = firstChildText(item, "description");
                        if (summary.isBlank()) {
                            summary = firstChildText(item, "encoded");
                        }
                        var pubDate = cleanText(firstChildText(item, "pubDate"));
                        if (pubDate.isBlank()) {
                            pubDate = cleanText(firstChildText(item, "date"));
                        }
                        if (pubDate.isBlank()) {
                            pubDate = Instant.now().toString();
                        }
                        final var cats = extractCategories(item);
                        if (!title.isBlank() && !url.isBlank()) {
                            results.add(new RawItem(title, url, author, truncate(cleanHtml(summary), 480), pubDate, cats));
                        }
                    }
                }
            }
        } catch (final Exception ignored) {
            // Malformed XML is handled gracefully as empty list
        }
        return results;
    }

    @SuppressWarnings("unchecked")
    public static List<RawItem> parseGitHubReleases(final String json, final JsonMapper jsonMapper) {
        final var results = new ArrayList<RawItem>();
        if (jsonMapper == null) {
            return results;
        }
        try {
            final var parsed = jsonMapper.fromString(Object.class, json);
            if (!(parsed instanceof List<?> list)) {
                return results;
            }
            for (final var entry : list) {
                if (!(entry instanceof Map<?, ?> map)) {
                    continue;
                }
                final var tagName = str(map.get("tag_name"));
                final var name = str(map.get("name"));
                final var strippedTag = tagName.replaceFirst("^[vV]", "");
                final var title = name.isBlank() ? tagName
                        : (name.contains(tagName) || (!strippedTag.isBlank() && name.contains(strippedTag))
                        ? name : name + " (" + tagName + ")");
                final var url = str(map.get("html_url"));
                final var body = truncate(cleanHtml(str(map.get("body"))), 480);
                final var published = !str(map.get("published_at")).isBlank()
                        ? str(map.get("published_at"))
                        : Instant.now().toString();
                var author = "";
                if (map.get("author") instanceof Map<?, ?> authorMap) {
                    author = str(authorMap.get("login"));
                }
                final var prerelease = Boolean.TRUE.equals(map.get("prerelease"));
                final var tags = prerelease ? "release,prerelease" : "release";
                if (!title.isBlank() && !url.isBlank()) {
                    results.add(new RawItem(title, url, author, body, published, tags));
                }
            }
        } catch (final Exception ignored) {
            // Invalid JSON ignored
        }
        return results;
    }

    @SuppressWarnings("unchecked")
    public static List<RawItem> parseMavenCentral(final String json, final JsonMapper jsonMapper) {
        final var results = new ArrayList<RawItem>();
        if (jsonMapper == null) {
            return results;
        }
        try {
            final var root = jsonMapper.fromString(Object.class, json);
            if (!(root instanceof Map<?, ?> map)) {
                return results;
            }
            final var response = map.get("response");
            if (!(response instanceof Map<?, ?> respMap)) {
                return results;
            }
            final var docs = respMap.get("docs");
            if (!(docs instanceof List<?> list)) {
                return results;
            }
            for (final var entry : list) {
                if (!(entry instanceof Map<?, ?> doc)) {
                    continue;
                }
                final var g = str(doc.get("g"));
                final var a = str(doc.get("a"));
                final var v = !str(doc.get("v")).isBlank() ? str(doc.get("v")) : str(doc.get("latestVersion"));
                if (g.isBlank() || a.isBlank() || v.isBlank()) {
                    continue;
                }
                final var title = g + ":" + a + " " + v;
                final var url = "https://central.sonatype.com/artifact/" + g + "/" + a + "/" + v;
                final var tsObj = doc.get("timestamp");
                final var published = tsObj instanceof Number n
                        ? Instant.ofEpochMilli(n.longValue()).toString()
                        : Instant.now().toString();
                results.add(new RawItem(
                        title,
                        url,
                        g,
                        "New Maven Central artifact version " + v + " for " + g + ":" + a + ".",
                        published,
                        "maven,release"));
            }
        } catch (final Exception ignored) {
            // Invalid JSON ignored
        }
        return results;
    }

    public static String fingerprint(final String url, final String title) {
        final var normalizedUrl = url == null ? "" : url.trim().toLowerCase(Locale.ROOT).replaceFirst("#.*$", "");
        final var normalizedTitle = title == null ? "" : title.trim().toLowerCase(Locale.ROOT);
        final var input = normalizedUrl.isBlank() ? normalizedTitle : normalizedUrl;
        try {
            final var digest = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (final Exception e) {
            return Integer.toHexString(input.hashCode());
        }
    }

    private static String extractAtomLink(final Element entry) {
        final NodeList children = entry.getChildNodes();
        String fallback = "";
        for (int i = 0; i < children.getLength(); i++) {
            final Node node = children.item(i);
            if (node instanceof Element el && "link".equalsIgnoreCase(localName(el))) {
                final var href = el.getAttribute("href");
                final var rel = el.getAttribute("rel");
                if (href != null && !href.isBlank()) {
                    if (rel == null || rel.isBlank() || "alternate".equalsIgnoreCase(rel)) {
                        return href.trim();
                    }
                    if (fallback.isBlank()) {
                        fallback = href.trim();
                    }
                }
            }
        }
        return fallback;
    }

    private static String extractCategories(final Element parent) {
        final var tags = new ArrayList<String>();
        final NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            if (children.item(i) instanceof Element el && "category".equalsIgnoreCase(localName(el))) {
                var value = el.getAttribute("term");
                if (value == null || value.isBlank()) {
                    value = el.getTextContent();
                }
                final var cleaned = cleanText(value);
                if (!cleaned.isBlank() && !tags.contains(cleaned) && tags.size() < 6) {
                    tags.add(cleaned);
                }
            }
        }
        return String.join(",", tags);
    }

    private static String firstChildText(final Element parent, final String targetName) {
        final NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            if (children.item(i) instanceof Element el && targetName.equalsIgnoreCase(localName(el))) {
                return el.getTextContent() == null ? "" : el.getTextContent();
            }
        }
        return "";
    }

    private static String firstDescendantText(final Element parent, final String targetName) {
        final NodeList nodes = parent.getElementsByTagNameNS("*", targetName);
        if (nodes.getLength() > 0 && nodes.item(0) != null) {
            return nodes.item(0).getTextContent() == null ? "" : nodes.item(0).getTextContent();
        }
        return "";
    }

    private static String localName(final Element el) {
        return el.getLocalName() != null ? el.getLocalName() : el.getTagName();
    }

    private static String cleanHtml(final String raw) {
        if (raw == null) {
            return "";
        }
        final var stripped = HTML_TAGS.matcher(raw).replaceAll(" ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&nbsp;", " ");
        return cleanText(stripped);
    }

    private static String cleanText(final String raw) {
        if (raw == null) {
            return "";
        }
        return MULTI_SPACE.matcher(raw).replaceAll(" ").trim();
    }

    private static String truncate(final String text, final int maxLen) {
        if (text == null || text.length() <= maxLen) {
            return text == null ? "" : text;
        }
        return text.substring(0, maxLen - 1).trim() + "…";
    }

    private static String str(final Object obj) {
        return obj == null ? "" : obj.toString().trim();
    }
}
