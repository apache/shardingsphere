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

package org.apache.shardingsphere.sql.parser.statement.core.segment.ddl.column;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import org.apache.shardingsphere.sql.parser.statement.core.segment.ddl.CreateDefinitionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.DataTypeSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedList;
import java.util.Optional;

/**
 * Column definition segment.
 */
@RequiredArgsConstructor
@Getter
public final class ColumnDefinitionSegment implements CreateDefinitionSegment {
    
    private final int startIndex;
    
    private final int stopIndex;
    
    private final ColumnSegment columnName;
    
    private final DataTypeSegment dataType;
    
    private final boolean primaryKey;
    
    @Setter
    private boolean autoIncrement;
    
    private final boolean notNull;
    
    private final String text;
    
    @Setter
    private Collection<ExpressionSegment> defaultValueExpressions = Collections.emptyList();
    
    @Setter
    private boolean sequenceGenerated;
    
    private final Collection<SimpleTableSegment> referencedTables = new LinkedList<>();
    
    @Setter
    private boolean isRef;
    
    @Setter
    private String charsetName;
    
    @Setter
    private String collateName;
    
    @Setter
    private String comment;
    
    @Setter
    private String aggType;
    
    /**
     * Get charset name.
     *
     * @return charset name
     */
    public Optional<String> getCharsetName() {
        return Optional.ofNullable(charsetName);
    }
    
    /**
     * Get collate name.
     *
     * @return collate name
     */
    public Optional<String> getCollateName() {
        return Optional.ofNullable(collateName);
    }
}
