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

package org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context;

import org.apache.shardingsphere.sql.parser.statement.core.enums.TableSourceType;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.OwnerSegment;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;

import java.util.Collection;
import java.util.Optional;

/**
 * Table segment binder context.
 */
public interface TableSegmentBinderContext {
    
    /**
     * Find projection segment by column identifier.
     *
     * @param column column identifier
     * @return projection segment
     */
    default Optional<ProjectionSegment> findProjectionSegment(final IdentifierValue column) {
        return findProjectionSegmentByColumnLabel(column.getValue());
    }
    
    /**
     * Find projection segment by column label.
     *
     * @param columnLabel column label
     * @return projection segment
     */
    Optional<ProjectionSegment> findProjectionSegmentByColumnLabel(String columnLabel);
    
    /**
     * Get projection segments.
     *
     * @return projection segments
     */
    Collection<ProjectionSegment> getProjectionSegments();
    
    /**
     * Get table source type.
     *
     * @return table source type
     */
    TableSourceType getTableSourceType();
    
    /**
     * Get original table name.
     *
     * @return original table name
     */
    default Optional<IdentifierValue> getOriginalTableName() {
        return Optional.empty();
    }
    
    /**
     * Get original owner.
     *
     * @return original owner segment
     */
    default Optional<OwnerSegment> getOriginalOwner() {
        return Optional.empty();
    }
}
