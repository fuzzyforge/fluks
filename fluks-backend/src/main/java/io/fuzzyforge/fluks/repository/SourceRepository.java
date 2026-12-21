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

import io.fuzzyforge.fluks.persistence.SourceEntity;
import io.yupiik.fusion.framework.api.scope.ApplicationScoped;
import io.yupiik.fusion.persistence.api.ContextLessDatabase;
import io.yupiik.fusion.persistence.api.TransactionManager;

import java.util.List;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

@ApplicationScoped
public class SourceRepository {

    private static final Logger log = Logger.getLogger(SourceRepository.class.getName());

    private final ContextLessDatabase database;
    private final TransactionManager txMgr;

    public SourceRepository(final ContextLessDatabase database, final TransactionManager txMgr) {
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
                        CREATE TABLE IF NOT EXISTS sources (
                            id             VARCHAR(36)  PRIMARY KEY,
                            user_id        VARCHAR(128) NOT NULL DEFAULT 'local',
                            name           VARCHAR(200) NOT NULL,
                            type           VARCHAR(32)  NOT NULL DEFAULT 'RSS',
                            url            TEXT         NOT NULL,
                            category       VARCHAR(64)  NOT NULL DEFAULT 'Tech',
                            tags           TEXT         NOT NULL DEFAULT '',
                            enabled        BOOLEAN      NOT NULL DEFAULT TRUE,
                            last_polled_at VARCHAR(64),
                            last_error     TEXT
                        )
                        """, b -> {});
                database.execute(connection,
                        "CREATE INDEX IF NOT EXISTS idx_sources_user ON sources (user_id)", b -> {});
                return null;
            });
        } catch (final RuntimeException e) {
            log.log(Level.WARNING, "Unable to auto-create sources table", e);
        }
    }

    public List<SourceEntity> findAllByUserId(final String userId) {
        return txMgr.read(conn -> database.query(conn, SourceEntity.class,
                "SELECT * FROM sources WHERE user_id = ? ORDER BY name ASC",
                b -> b.bind(userId)));
    }

    public List<SourceEntity> findAllEnabled() {
        return txMgr.read(conn -> database.query(conn, SourceEntity.class,
                "SELECT * FROM sources WHERE enabled = TRUE ORDER BY name ASC",
                b -> {}));
    }

    public Optional<SourceEntity> findByIdAndUserId(final String id, final String userId) {
        return txMgr.read(conn -> database.query(conn, SourceEntity.class,
                        "SELECT * FROM sources WHERE id = ? AND user_id = ?",
                        b -> b.bind(id).bind(userId))
                .stream().findFirst());
    }

    public SourceEntity save(final SourceEntity source) {
        return txMgr.write(conn -> database.insert(conn, source));
    }

    public SourceEntity update(final SourceEntity source) {
        return txMgr.write(conn -> database.update(conn, source));
    }

    public void delete(final String id, final String userId) {
        txMgr.write(conn -> {
            database.execute(conn, "DELETE FROM sources WHERE id = ? AND user_id = ?",
                    b -> b.bind(id).bind(userId));
            return null;
        });
    }
}
