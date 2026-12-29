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
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context.TableSegmentBinderContext;
import org.apache.shardingsphere.sql.parser.statement.core.enums.TableSourceType;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.OwnerSegment;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/**
 * Function table segment binder context.
 */
public final class FunctionTableSegmentBinderContext implements TableSegmentBinderContext {
    
    private final Map<String, ProjectionSegment> columnLabelProjectionSegments;
    
    private final OwnerSegment originalOwner;
    
    private final IdentifierValue aliasOrFunctionName;
    
    /**
     * Create a function source context with its declared alias; a null owner represents an unaliased source.
     *
     * @param projectionSegments declared function output columns
     * @param owner declared source alias, or null when absent
     * @param functionName function name which names an unaliased source, or null when absent
     */
    public FunctionTableSegmentBinderContext(final Collection<ProjectionSegment> projectionSegments, final OwnerSegment owner, final IdentifierValue functionName) {
        columnLabelProjectionSegments = new CaseInsensitiveMap<>(projectionSegments.size(), 1F);
        projectionSegments.forEach(each -> columnLabelProjectionSegments.put(each.getColumnLabel(), each));
        originalOwner = owner;
        aliasOrFunctionName = null == owner ? functionName : owner.getIdentifier();
    }
    
    @Override
    public Optional<ProjectionSegment> findProjectionSegmentByColumnLabel(final String columnLabel) {
        return Optional.ofNullable(columnLabelProjectionSegments.get(columnLabel));
    }
    
    @Override
    public Collection<ProjectionSegment> getProjectionSegments() {
        return columnLabelProjectionSegments.values();
    }
    
    @Override
    public TableSourceType getTableSourceType() {
        return TableSourceType.TEMPORARY_TABLE;
    }
    
    @Override
    public Optional<OwnerSegment> getOriginalOwner() {
        return Optional.ofNullable(originalOwner);
    }
    
    @HighFrequencyInvocation
    @Override
    public Optional<IdentifierValue> getAliasOrTableName() {
        return Optional.ofNullable(aliasOrFunctionName);
    }
}
