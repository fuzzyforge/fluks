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
import io.fuzzyforge.fluks.persistence.RuleEntity;
import io.yupiik.fusion.json.internal.JsonMapperImpl;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FluksBackendTest {

    private static FluksConfiguration memoryConfig() {
        return new FluksConfiguration(
                false, "", "", "fluks-web", ":memory:", 0,
                "", 587, "", "", true, "fluks@fuzzyforge.org", "", "");
    }

    @Test
    void parsesRss20Feed() {
        final var xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <title>Apache Camel Blog</title>
                    <item>
                      <title>Apache Camel 4.24 Released</title>
                      <link>https://camel.apache.org/blog/2026/12/camel-424/</link>
                      <description>&lt;p&gt;New &lt;b&gt;performance&lt;/b&gt; improvements.&lt;/p&gt;</description>
                      <category>camel</category>
                      <category>release</category>
                      <pubDate>Mon, 21 Dec 2026 10:00:00 GMT</pubDate>
                    </item>
                  </channel>
                </rss>
                """;
        final var items = FeedParsers.parseRssOrAtom(xml);
        assertEquals(1, items.size());
        assertEquals("Apache Camel 4.24 Released", items.getFirst().title());
        assertEquals("https://camel.apache.org/blog/2026/12/camel-424/", items.getFirst().url());
        assertEquals("New performance improvements.", items.getFirst().summary());
        assertEquals("camel,release", items.getFirst().tags());
    }

    @Test
    void parsesAtomAndYouTubeFeed() {
        final var xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <feed xmlns="http://www.w3.org/2005/Atom">
                  <title>Doom Riff Channel</title>
                  <entry>
                    <title>Fuzz Pedal Shootout 2026</title>
                    <link rel="alternate" href="https://www.youtube.com/watch?v=abc123"/>
                    <author><name>FuzzyForge</name></author>
                    <published>2026-12-21T12:00:00Z</published>
                    <summary>Comparing 5 classic fuzz pedals.</summary>
                  </entry>
                </feed>
                """;
        final var items = FeedParsers.parseRssOrAtom(xml);
        assertEquals(1, items.size());
        assertEquals("Fuzz Pedal Shootout 2026", items.getFirst().title());
        assertEquals("https://www.youtube.com/watch?v=abc123", items.getFirst().url());
        assertEquals("FuzzyForge", items.getFirst().author());
    }

    @Test
    void parsesGitHubReleasesAndMavenCentral() {
        final var mapper = new JsonMapperImpl(List.of(), c -> java.util.Optional.empty());
        final var ghJson = """
                [
                  {
                    "tag_name": "v1.3.1",
                    "name": "Yupiik Fusion 1.3.1",
                    "html_url": "https://github.com/yupiik/fusion/releases/tag/v1.3.1",
                    "body": "Bug fixes and compile-time DI enhancements.",
                    "published_at": "2026-12-20T09:00:00Z",
                    "prerelease": false,
                    "author": { "login": "rmannibucau" }
                  }
                ]
                """;
        final var ghItems = FeedParsers.parseGitHubReleases(ghJson, mapper);
        assertEquals(1, ghItems.size());
        assertEquals("Yupiik Fusion 1.3.1", ghItems.getFirst().title());
        assertEquals("rmannibucau", ghItems.getFirst().author());

        final var mavenJson = """
                {
                  "response": {
                    "docs": [
                      { "g": "org.apache.camel", "a": "camel-core", "v": "4.24.0", "timestamp": 1797850000000 }
                    ]
                  }
                }
                """;
        final var mvItems = FeedParsers.parseMavenCentral(mavenJson, mapper);
        assertEquals(1, mvItems.size());
        assertEquals("org.apache.camel:camel-core 4.24.0", mvItems.getFirst().title());
        assertTrue(mvItems.getFirst().url().contains("central.sonatype.com/artifact/org.apache.camel/camel-core/4.24.0"));
    }

    @Test
    void resolvesShorthandSourceUrls() {
        assertEquals("https://api.github.com/repos/apache/camel/releases?per_page=15",
                FeedParsers.resolveFetchUrl("GITHUB_RELEASES", "apache/camel"));
        assertTrue(FeedParsers.resolveFetchUrl("MAVEN_CENTRAL", "io.yupiik.fusion:fusion-api")
                .contains("search.maven.org/solrsearch/select"));
        assertEquals("https://www.youtube.com/feeds/videos.xml?channel_id=UC123",
                FeedParsers.resolveFetchUrl("YOUTUBE", "UC123"));
    }

    @Test
    void evaluatesRulesWithPriorityAndTags() {
        final var engine = new RuleEngine();
        final var rules = List.of(
                new RuleEntity("r1", "local", "Camel urgent", "camel-4\\.24", true, "URGENT", "apache", true),
                new RuleEntity("r2", "local", "Mute ads", "sponsored,promo", false, "MUTE", "", true),
                new RuleEntity("r3", "local", "Stoner highlight", "electric wizard,sleep", false, "HIGHLIGHT", "metal", true)
        );

        final var urgentEval = engine.evaluate("Apache Camel-4.24 is out", "Release notes", "Camel", "java", rules);
        assertEquals("URGENT", urgentEval.priority());
        assertTrue(urgentEval.mergedTags().contains("apache"));
        assertTrue(urgentEval.mergedTags().contains("java"));

        final var mutedEval = engine.evaluate("Sponsored: Buy this now", "Promo", "Blog", "", rules);
        assertEquals("MUTED", mutedEval.priority());

        final var hlEval = engine.evaluate("New Electric Wizard vinyl reissue", "Limited edition", "DoomBlog", "", rules);
        assertEquals("HIGHLIGHT", hlEval.priority());
        assertEquals("metal", hlEval.mergedTags());
    }

    @Test
    void indexesAndSearchesWithEmbeddedApacheLucene() {
        try (final var lucene = new LuceneSearchService(memoryConfig())) {
            lucene.indexItem(new FeedItemEntity(
                    "item-1", "loris", "src-1", "Apache Blog", "fp-1",
                    "Apache Camel 4.24 virtual threads support",
                    "https://camel.apache.org/1", "claus",
                    "Improved HTTP routing and Java 21 virtual threads.",
                    "apache,java", "HIGHLIGHT", false, false, false,
                    "2026-12-21T10:00:00Z", "2026-12-21T10:01:00Z"));
            lucene.indexItem(new FeedItemEntity(
                    "item-2", "other-user", "src-2", "Private Feed", "fp-2",
                    "Apache Camel secret note",
                    "https://example.org/2", "bob",
                    "Should not be visible to loris.",
                    "apache", "NORMAL", false, false, false,
                    "2026-12-21T10:00:00Z", "2026-12-21T10:01:00Z"));

            final var hits = lucene.searchItemIds("loris", "virtual threads", 10);
            assertEquals(List.of("item-1"), hits);

            // Multi-tenant isolation verified
            final var isolatedHits = lucene.searchItemIds("loris", "secret", 10);
            assertTrue(isolatedHits.isEmpty());
        }
    }

    @Test
    void fusionProxyNullConstructorsDoNotFail() {
        assertDoesNotThrow(() -> new LuceneSearchService(null));
        assertDoesNotThrow(() -> new IngestionService(null, null, null, null, null, null, null, null));
    }
}
