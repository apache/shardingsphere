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

package org.apache.shardingsphere.sql.parser.statement.core.segment.ddl.column.alter;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import org.apache.shardingsphere.sql.parser.statement.core.segment.ddl.AlterDefinitionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.ddl.column.ColumnDefinitionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.ddl.column.position.ColumnPositionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.ddl.index.IndexSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.ddl.property.PropertiesSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExpressionSegment;

import java.util.Optional;

/**
 * Modify column definition segment.
 */
@RequiredArgsConstructor
@Getter
@Setter
public final class ModifyColumnDefinitionSegment implements AlterDefinitionSegment {
    
    private final int startIndex;
    
    private final int stopIndex;
    
    private final ColumnDefinitionSegment columnDefinition;
    
    private boolean dropNotNull;
    
    private ExpressionSegment typeConversionExpression;
    
    private ColumnPositionSegment columnPosition;
    
    private IndexSegment rollupIndex;
    
    private PropertiesSegment properties;
    
    /**
     * Get column position.
     *
     * @return column position
     */
    public Optional<ColumnPositionSegment> getColumnPosition() {
        return Optional.ofNullable(columnPosition);
    }
    
    /**
     * Get rollup index.
     *
     * @return rollup index
     */
    public Optional<IndexSegment> getRollupIndex() {
        return Optional.ofNullable(rollupIndex);
    }
    
    /**
     * Get properties.
     *
     * @return properties
     */
    public Optional<PropertiesSegment> getProperties() {
        return Optional.ofNullable(properties);
    }
}
