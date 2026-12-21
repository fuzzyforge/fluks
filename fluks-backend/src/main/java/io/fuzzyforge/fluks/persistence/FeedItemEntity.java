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

package io.fuzzyforge.fluks.persistence;

import io.yupiik.fusion.framework.build.api.json.JsonModel;
import io.yupiik.fusion.framework.build.api.persistence.Column;
import io.yupiik.fusion.framework.build.api.persistence.Id;
import io.yupiik.fusion.framework.build.api.persistence.OnInsert;
import io.yupiik.fusion.framework.build.api.persistence.Table;

import java.util.UUID;

@Table("feed_items")
@JsonModel
public record FeedItemEntity(
        @Id String id,
        @Column(name = "user_id") String userId,
        @Column(name = "source_id") String sourceId,
        @Column(name = "source_name") String sourceName,
        @Column(name = "fingerprint") String fingerprint,
        @Column(name = "title") String title,
        @Column(name = "url") String url,
        @Column(name = "author") String author,
        @Column(name = "summary") String summary,
        @Column(name = "tags") String tags,
        @Column(name = "priority") String priority,
        @Column(name = "read_flag") boolean readFlag,
        @Column(name = "starred") boolean starred,
        @Column(name = "read_later") boolean readLater,
        @Column(name = "published_at") String publishedAt,
        @Column(name = "fetched_at") String fetchedAt
) {
    @OnInsert
    public FeedItemEntity onInsert() {
        return id == null
                ? new FeedItemEntity(UUID.randomUUID().toString(), userId, sourceId, sourceName, fingerprint,
                title, url, author, summary, tags, priority, readFlag, starred, readLater, publishedAt, fetchedAt)
                : this;
    }
}
