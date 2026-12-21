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

package io.fuzzyforge.fluks.repository;

import io.fuzzyforge.fluks.persistence.FeedItemEntity;
import io.yupiik.fusion.framework.api.scope.ApplicationScoped;
import io.yupiik.fusion.persistence.api.ContextLessDatabase;
import io.yupiik.fusion.persistence.api.TransactionManager;

import java.util.List;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

@ApplicationScoped
public class FeedItemRepository {

    private static final Logger log = Logger.getLogger(FeedItemRepository.class.getName());

    private final ContextLessDatabase database;
    private final TransactionManager txMgr;

    public FeedItemRepository(final ContextLessDatabase database, final TransactionManager txMgr) {
        this.database = database;
        this.txMgr = txMgr;
        ensureTables();
    }

    private void ensureTables() {
        if (database == null || txMgr == null) {
            return;
        }
        try {
            txMgr.write(connection -> {
                database.execute(connection, """
                        CREATE TABLE IF NOT EXISTS feed_items (
                            id           VARCHAR(36)  PRIMARY KEY,
                            user_id      VARCHAR(128) NOT NULL DEFAULT 'local',
                            source_id    VARCHAR(36)  NOT NULL,
                            source_name  VARCHAR(200) NOT NULL,
                            fingerprint  VARCHAR(64)  NOT NULL,
                            title        TEXT         NOT NULL,
                            url          TEXT         NOT NULL,
                            author       VARCHAR(200) NOT NULL DEFAULT '',
                            summary      TEXT         NOT NULL DEFAULT '',
                            tags         TEXT         NOT NULL DEFAULT '',
                            priority     VARCHAR(16)  NOT NULL DEFAULT 'NORMAL',
                            read_flag    BOOLEAN      NOT NULL DEFAULT FALSE,
                            starred      BOOLEAN      NOT NULL DEFAULT FALSE,
                            read_later   BOOLEAN      NOT NULL DEFAULT FALSE,
                            published_at VARCHAR(64)  NOT NULL,
                            fetched_at   VARCHAR(64)  NOT NULL,
                            UNIQUE (user_id, fingerprint)
                        )
                        """, b -> {});
                database.execute(connection,
                        "CREATE INDEX IF NOT EXISTS idx_items_user_pub ON feed_items (user_id, published_at DESC)", b -> {});
                database.execute(connection,
                        "CREATE INDEX IF NOT EXISTS idx_items_source ON feed_items (source_id)", b -> {});
                return null;
            });
        } catch (final RuntimeException e) {
            log.log(Level.WARNING, "Unable to auto-create feed_items table", e);
        }
    }

    public List<FeedItemEntity> findByUserId(final String userId, final int limit) {
        final int safeLimit = Math.max(1, Math.min(limit, 200));
        return txMgr.read(conn -> database.query(conn, FeedItemEntity.class,
                "SELECT * FROM feed_items WHERE user_id = ? AND priority <> 'MUTED' ORDER BY published_at DESC, fetched_at DESC LIMIT ?",
                b -> b.bind(userId).bind(safeLimit)));
    }

    public List<FeedItemEntity> findUnreadByUserId(final String userId, final int limit) {
        final int safeLimit = Math.max(1, Math.min(limit, 200));
        return txMgr.read(conn -> database.query(conn, FeedItemEntity.class,
                "SELECT * FROM feed_items WHERE user_id = ? AND read_flag = FALSE AND priority <> 'MUTED' ORDER BY published_at DESC LIMIT ?",
                b -> b.bind(userId).bind(safeLimit)));
    }

    public Optional<FeedItemEntity> findByIdAndUserId(final String id, final String userId) {
        return txMgr.read(conn -> database.query(conn, FeedItemEntity.class,
                        "SELECT * FROM feed_items WHERE id = ? AND user_id = ?",
                        b -> b.bind(id).bind(userId))
                .stream().findFirst());
    }

    public boolean existsByFingerprint(final String userId, final String fingerprint) {
        return txMgr.read(conn -> !database.query(conn, FeedItemEntity.class,
                "SELECT * FROM feed_items WHERE user_id = ? AND fingerprint = ? LIMIT 1",
                b -> b.bind(userId).bind(fingerprint)).isEmpty());
    }

    public FeedItemEntity save(final FeedItemEntity item) {
        return txMgr.write(conn -> database.insert(conn, item));
    }

    public FeedItemEntity update(final FeedItemEntity item) {
        return txMgr.write(conn -> database.update(conn, item));
    }

    public int markAllRead(final String userId) {
        return txMgr.write(conn -> database.execute(conn,
                "UPDATE feed_items SET read_flag = TRUE WHERE user_id = ? AND read_flag = FALSE",
                b -> b.bind(userId)));
    }

    public void deleteBySourceId(final String sourceId, final String userId) {
        txMgr.write(conn -> {
            database.execute(conn, "DELETE FROM feed_items WHERE source_id = ? AND user_id = ?",
                    b -> b.bind(sourceId).bind(userId));
            return null;
        });
    }
}
