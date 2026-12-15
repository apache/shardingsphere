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

package org.apache.shardingsphere.shadow.route.determiner;

import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.binder.context.segment.insert.values.InsertValueContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.InsertStatementContext;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.apache.shardingsphere.shadow.condition.ShadowColumnCondition;
import org.apache.shardingsphere.shadow.condition.ShadowCondition;
import org.apache.shardingsphere.shadow.exception.syntax.UnsupportedShadowInsertValueException;
import org.apache.shardingsphere.shadow.rule.ShadowRule;
import org.apache.shardingsphere.shadow.spi.ShadowOperationType;
import org.apache.shardingsphere.shadow.spi.column.ColumnShadowAlgorithm;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

/**
 * Shadow insert value route decider.
 */
@HighFrequencyInvocation
public final class ShadowInsertValueRouteDecider {
    
    private final ShadowRule rule;
    
    private final InsertStatementContext sqlStatementContext;
    
    private final String tableName;
    
    public ShadowInsertValueRouteDecider(final ShadowRule rule, final InsertStatementContext sqlStatementContext) {
        this.rule = rule;
        this.sqlStatementContext = sqlStatementContext;
        tableName = sqlStatementContext.getTablesContext().getTableNames().iterator().next();
    }
    
    /**
     * Decide shadow routing for every insert value.
     *
     * @return shadow routing flags ordered by insert value
     */
    public Collection<Boolean> decide() {
        Map<String, Integer> columnIndexes = new LinkedHashMap<>();
        List<String> insertColumnNames = new ArrayList<>(sqlStatementContext.getInsertColumnNames());
        for (String each : rule.getShadowColumnNames(ShadowOperationType.INSERT, tableName)) {
            if (!columnIndexes.containsKey(each)) {
                columnIndexes.put(each, insertColumnNames.indexOf(each));
            }
        }
        Map<String, Collection<ColumnShadowAlgorithm<Comparable<?>>>> columnAlgorithms = new LinkedHashMap<>();
        for (Entry<String, Integer> entry : columnIndexes.entrySet()) {
            if (entry.getValue() >= 0) {
                columnAlgorithms.put(entry.getKey(), rule.getColumnShadowAlgorithms(ShadowOperationType.INSERT, tableName, entry.getKey()));
            }
        }
        Collection<Boolean> result = new ArrayList<>(sqlStatementContext.getInsertValueContexts().size());
        for (InsertValueContext each : sqlStatementContext.getInsertValueContexts()) {
            result.add(isShadow(each, columnIndexes, columnAlgorithms));
        }
        return result;
    }
    
    private boolean isShadow(final InsertValueContext insertValueContext, final Map<String, Integer> columnIndexes,
                             final Map<String, Collection<ColumnShadowAlgorithm<Comparable<?>>>> columnAlgorithms) {
        for (Entry<String, Collection<ColumnShadowAlgorithm<Comparable<?>>>> entry : columnAlgorithms.entrySet()) {
            if (isMatchAnyColumnShadowAlgorithm(insertValueContext, columnIndexes.get(entry.getKey()), entry.getKey(), entry.getValue())) {
                return true;
            }
        }
        return false;
    }
    
    private boolean isMatchAnyColumnShadowAlgorithm(final InsertValueContext insertValueContext, final int columnIndex, final String shadowColumnName,
                                                    final Collection<ColumnShadowAlgorithm<Comparable<?>>> shadowAlgorithms) {
        Comparable<?> columnValue = getColumnValue(insertValueContext, columnIndex);
        ShadowCondition shadowCondition = new ShadowCondition(tableName, ShadowOperationType.INSERT, new ShadowColumnCondition(tableName, shadowColumnName, Collections.singletonList(columnValue)));
        for (ColumnShadowAlgorithm<Comparable<?>> each : shadowAlgorithms) {
            if (ColumnShadowAlgorithmDeterminer.isShadow(each, shadowCondition)) {
                return true;
            }
        }
        return false;
    }
    
    private Comparable<?> getColumnValue(final InsertValueContext insertValueContext, final int columnIndex) {
        Object result = insertValueContext.getLiteralValue(columnIndex).orElseThrow(() -> new UnsupportedShadowInsertValueException(columnIndex));
        ShardingSpherePreconditions.checkState(result instanceof Comparable<?>, () -> new UnsupportedShadowInsertValueException(columnIndex));
        return (Comparable<?>) result;
    }
}
