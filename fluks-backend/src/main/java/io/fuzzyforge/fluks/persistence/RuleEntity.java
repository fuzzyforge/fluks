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

@Table("alert_rules")
@JsonModel
public record RuleEntity(
        @Id String id,
        @Column(name = "user_id") String userId,
        @Column(name = "name") String name,
        @Column(name = "pattern") String pattern,
        @Column(name = "is_regex") boolean isRegex,
        @Column(name = "action") String action,
        @Column(name = "target_tag") String targetTag,
        @Column(name = "enabled") boolean enabled
) {
    @OnInsert
    public RuleEntity onInsert() {
        return id == null
                ? new RuleEntity(UUID.randomUUID().toString(), userId, name, pattern, isRegex, action, targetTag, enabled)
                : this;
    }
}
