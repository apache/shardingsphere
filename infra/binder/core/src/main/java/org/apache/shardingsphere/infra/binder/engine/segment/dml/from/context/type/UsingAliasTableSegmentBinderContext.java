/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierCasePolicy;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierCasePolicySet;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierScope;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context.TableSegmentBinderContext;
import org.apache.shardingsphere.sql.parser.statement.core.enums.TableSourceType;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.AliasSegment;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/**
 * Using alias table segment binder context.
 */
@HighFrequencyInvocation
@RequiredArgsConstructor
@Getter
public final class UsingAliasTableSegmentBinderContext implements TableSegmentBinderContext {
    
    private final Map<String, ProjectionSegment> usingColumnProjectionSegments;
    
    private final AliasSegment usingAlias;
    
    private final IdentifierCasePolicySet identifierCasePolicySet;
    
    @Override
    public Optional<ProjectionSegment> findProjectionSegment(final IdentifierValue column) {
        IdentifierCasePolicy columnPolicy = identifierCasePolicySet.getPolicy(IdentifierScope.COLUMN);
        return Optional.ofNullable(usingColumnProjectionSegments.get(columnPolicy.normalizeForDefinition(column.getValue(), column.getQuoteCharacter())));
    }
    
    @Override
    public Optional<ProjectionSegment> findProjectionSegmentByColumnLabel(final String columnLabel) {
        for (ProjectionSegment each : usingColumnProjectionSegments.values()) {
            if (columnLabel.equalsIgnoreCase(each.getColumnLabel())) {
                return Optional.of(each);
            }
        }
        return Optional.empty();
    }
    
    @Override
    public Collection<ProjectionSegment> getProjectionSegments() {
        return usingColumnProjectionSegments.values();
    }
    
    @Override
    public TableSourceType getTableSourceType() {
        return TableSourceType.MIXED_TABLE;
    }
}
