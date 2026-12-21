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
import io.yupiik.fusion.framework.api.scope.ApplicationScoped;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.standard.StandardAnalyzer;
import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field;
import org.apache.lucene.document.StringField;
import org.apache.lucene.document.TextField;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.index.Term;
import org.apache.lucene.queryparser.classic.MultiFieldQueryParser;
import org.apache.lucene.queryparser.classic.QueryParserBase;
import org.apache.lucene.search.BooleanClause;
import org.apache.lucene.search.BooleanQuery;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.ScoreDoc;
import org.apache.lucene.search.TermQuery;
import org.apache.lucene.store.ByteBuffersDirectory;
import org.apache.lucene.store.Directory;
import org.apache.lucene.store.FSDirectory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Moteur de recherche plein texte embarqué basé sur Apache Lucene 10.
 * Aucun serveur externe requis : consomme quelques Mo de RAM sur Raspberry Pi.
 */
@ApplicationScoped
public class LuceneSearchService implements AutoCloseable {

    private static final Logger log = Logger.getLogger(LuceneSearchService.class.getName());
    private static final String[] SEARCH_FIELDS = {"title", "summary", "tags", "sourceName", "author"};
    private static final Map<String, Float> FIELD_BOOSTS = Map.of(
            "title", 3.0f,
            "tags", 2.0f,
            "sourceName", 1.5f,
            "summary", 1.0f,
            "author", 1.0f
    );

    private final Directory directory;
    private final Analyzer analyzer;
    private final IndexWriter writer;

    public LuceneSearchService(final FluksConfiguration config) {
        if (config == null) {
            this.directory = null;
            this.analyzer = null;
            this.writer = null;
            return;
        }
        this.analyzer = new StandardAnalyzer();
        Directory dir;
        try {
            final var indexDir = config.luceneIndexDir();
            if (indexDir == null || indexDir.isBlank() || ":memory:".equals(indexDir)) {
                dir = new ByteBuffersDirectory();
            } else {
                final var path = Path.of(indexDir);
                Files.createDirectories(path);
                dir = FSDirectory.open(path);
            }
            final var writerConfig = new IndexWriterConfig(analyzer);
            writerConfig.setOpenMode(IndexWriterConfig.OpenMode.CREATE_OR_APPEND);
            this.directory = dir;
            this.writer = new IndexWriter(directory, writerConfig);
            this.writer.commit();
        } catch (final IOException e) {
            throw new IllegalStateException("Unable to initialize Apache Lucene index", e);
        }
    }

    public synchronized void indexItem(final FeedItemEntity item) {
        if (writer == null || item == null || item.id() == null) {
            return;
        }
        try {
            final var doc = new Document();
            doc.add(new StringField("id", item.id(), Field.Store.YES));
            doc.add(new StringField("userId", safe(item.userId()), Field.Store.YES));
            doc.add(new StringField("sourceId", safe(item.sourceId()), Field.Store.YES));
            doc.add(new TextField("title", safe(item.title()), Field.Store.NO));
            doc.add(new TextField("summary", safe(item.summary()), Field.Store.NO));
            doc.add(new TextField("tags", safe(item.tags()).replace(',', ' '), Field.Store.NO));
            doc.add(new TextField("sourceName", safe(item.sourceName()), Field.Store.NO));
            doc.add(new TextField("author", safe(item.author()), Field.Store.NO));
            writer.updateDocument(new Term("id", item.id()), doc);
            writer.commit();
        } catch (final IOException e) {
            log.log(Level.WARNING, "Failed to index item " + item.id() + " in Lucene", e);
        }
    }

    public synchronized void deleteBySourceId(final String sourceId) {
        if (writer == null || sourceId == null || sourceId.isBlank()) {
            return;
        }
        try {
            writer.deleteDocuments(new Term("sourceId", sourceId));
            writer.commit();
        } catch (final IOException e) {
            log.log(Level.WARNING, "Failed to delete source " + sourceId + " from Lucene", e);
        }
    }

    public List<String> searchItemIds(final String userId, final String rawQuery, final int limit) {
        if (directory == null || analyzer == null || rawQuery == null || rawQuery.isBlank()) {
            return List.of();
        }
        final int safeLimit = Math.max(1, Math.min(limit, 100));
        try (final var reader = DirectoryReader.open(directory)) {
            if (reader.numDocs() == 0) {
                return List.of();
            }
            final var searcher = new IndexSearcher(reader);
            final var parser = new MultiFieldQueryParser(SEARCH_FIELDS, analyzer, FIELD_BOOSTS);
            parser.setDefaultOperator(org.apache.lucene.queryparser.classic.QueryParser.Operator.AND);

            final var escaped = QueryParserBase.escape(rawQuery.trim());
            final var textQuery = parser.parse(escaped);

            final var query = new BooleanQuery.Builder()
                    .add(new TermQuery(new Term("userId", safe(userId))), BooleanClause.Occur.FILTER)
                    .add(textQuery, BooleanClause.Occur.MUST)
                    .build();

            final var topDocs = searcher.search(query, safeLimit);
            final var storedFields = searcher.storedFields();
            final var ids = new ArrayList<String>(topDocs.scoreDocs.length);
            for (final ScoreDoc sd : topDocs.scoreDocs) {
                final var doc = storedFields.document(sd.doc);
                final var id = doc.get("id");
                if (id != null) {
                    ids.add(id);
                }
            }
            return ids;
        } catch (final Exception e) {
            log.log(Level.WARNING, "Lucene search failed for query=" + rawQuery, e);
            return List.of();
        }
    }

    private static String safe(final String v) {
        return v == null ? "" : v;
    }

    @Override
    public void close() {
        try {
            if (writer != null) {
                writer.close();
            }
            if (directory != null) {
                directory.close();
            }
            if (analyzer != null) {
                analyzer.close();
            }
        } catch (final IOException e) {
            log.log(Level.WARNING, "Error closing Lucene resources", e);
        }
    }
}
