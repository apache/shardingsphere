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

import com.cedarsoftware.util.CaseInsensitiveMap;
import lombok.Getter;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierCasePolicy;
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
public final class UsingAliasTableSegmentBinderContext implements TableSegmentBinderContext {
    
    private final Collection<ProjectionSegment> projectionSegments;
    
    private final Map<String, ProjectionSegment> columnLabelProjectionSegments;
    
    @Getter
    private final AliasSegment usingAlias;
    
    public UsingAliasTableSegmentBinderContext(final Collection<ProjectionSegment> projectionSegments, final AliasSegment usingAlias) {
        this.projectionSegments = projectionSegments;
        columnLabelProjectionSegments = new CaseInsensitiveMap<>(projectionSegments.size(), 1F);
        for (ProjectionSegment each : projectionSegments) {
            columnLabelProjectionSegments.put(each.getColumnLabel(), each);
        }
        this.usingAlias = usingAlias;
    }
    
    /**
     * Judge whether using alias is referenced by owner.
     *
     * @param owner owner identifier
     * @param identifierCasePolicy identifier case policy
     * @return whether using alias is referenced by owner
     */
    public boolean isReferencedBy(final IdentifierValue owner, final IdentifierCasePolicy identifierCasePolicy) {
        IdentifierValue alias = usingAlias.getIdentifier();
        return identifierCasePolicy.matches(identifierCasePolicy.normalizeForDefinition(alias.getValue(), alias.getQuoteCharacter()), owner.getValue(), owner.getQuoteCharacter());
    }
    
    @Override
    public Optional<ProjectionSegment> findProjectionSegmentByColumnLabel(final String columnLabel) {
        return Optional.ofNullable(columnLabelProjectionSegments.get(columnLabel));
    }
    
    @Override
    public Collection<ProjectionSegment> getProjectionSegments() {
        return projectionSegments;
    }
    
    @Override
    public TableSourceType getTableSourceType() {
        return TableSourceType.MIXED_TABLE;
    }
}
