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

@Table("sources")
@JsonModel
public record SourceEntity(
        @Id String id,
        @Column(name = "user_id") String userId,
        @Column(name = "name") String name,
        @Column(name = "type") String type,
        @Column(name = "url") String url,
        @Column(name = "category") String category,
        @Column(name = "tags") String tags,
        @Column(name = "enabled") boolean enabled,
        @Column(name = "last_polled_at") String lastPolledAt,
        @Column(name = "last_error") String lastError
) {
    @OnInsert
    public SourceEntity onInsert() {
        return id == null
                ? new SourceEntity(UUID.randomUUID().toString(), userId, name, type, url, category, tags, enabled, lastPolledAt, lastError)
                : this;
    }
}
