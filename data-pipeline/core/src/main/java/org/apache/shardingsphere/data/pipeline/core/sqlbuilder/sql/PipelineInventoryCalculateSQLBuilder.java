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

package org.apache.shardingsphere.data.pipeline.core.sqlbuilder.sql;

import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.inventory.query.Range;
import org.apache.shardingsphere.data.pipeline.core.sqlbuilder.dialect.DialectPipelineSQLBuilder;
import org.apache.shardingsphere.data.pipeline.core.sqlbuilder.segment.PipelineSQLSegmentBuilder;
import org.apache.shardingsphere.database.connector.core.spi.DatabaseTypedSPILoader;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.metadata.database.schema.QualifiedTable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.StringJoiner;
import java.util.stream.Collectors;

/**
 * Pipeline inventory calculate SQL builder.
 */
public final class PipelineInventoryCalculateSQLBuilder {
    
    private final DialectPipelineSQLBuilder dialectSQLBuilder;
    
    private final PipelineSQLSegmentBuilder sqlSegmentBuilder;
    
    public PipelineInventoryCalculateSQLBuilder(final DatabaseType databaseType) {
        dialectSQLBuilder = DatabaseTypedSPILoader.getService(DialectPipelineSQLBuilder.class, databaseType);
        sqlSegmentBuilder = new PipelineSQLSegmentBuilder(databaseType);
    }
    
    /**
     * Build range query ordering SQL.
     *
     * @param qualifiedTable qualified table
     * @param columnNames column names
     * @param uniqueKeys unique keys, it may be primary key, not null
     * @param range range
     * @param pageQuery whether it is page query
     * @param shardingColumnsNames sharding columns names
     * @return built SQL
     */
    public String buildRangeQueryOrderingSQL(final QualifiedTable qualifiedTable, final Collection<String> columnNames, final List<String> uniqueKeys, final Range<?> range,
                                             final boolean pageQuery, final List<String> shardingColumnsNames) {
        String result = buildRangeQueryOrderingSQL0(qualifiedTable, columnNames, uniqueKeys, range, shardingColumnsNames);
        return pageQuery ? dialectSQLBuilder.wrapWithPageQuery(result) : result;
    }
    
    private String buildRangeQueryOrderingSQL0(final QualifiedTable qualifiedTable, final Collection<String> columnNames, final List<String> uniqueKeys, final Range<?> range,
                                               final List<String> shardingColumnsNames) {
        String qualifiedTableName = sqlSegmentBuilder.getQualifiedActualTableName(qualifiedTable.getSchemaName(), qualifiedTable.getTableName());
        String queryColumns = columnNames.stream().map(sqlSegmentBuilder::getEscapedActualIdentifier).collect(Collectors.joining(","));
        String firstUniqueKey = uniqueKeys.get(0);
        String orderByColumns = buildOrderByColumns(uniqueKeys, shardingColumnsNames);
        if (null != range.getLowerBound() && null != range.getUpperBound()) {
            return String.format("SELECT %s FROM %s WHERE %s AND %s ORDER BY %s", queryColumns, qualifiedTableName,
                    buildRangeQueryLowerCondition(range.isLowerInclusive(), firstUniqueKey),
                    buildRangeQueryUpperCondition(firstUniqueKey), orderByColumns);
        }
        if (null != range.getLowerBound()) {
            return String.format("SELECT %s FROM %s WHERE %s ORDER BY %s", queryColumns, qualifiedTableName,
                    buildRangeQueryLowerCondition(range.isLowerInclusive(), firstUniqueKey), orderByColumns);
        }
        if (null != range.getUpperBound()) {
            return String.format("SELECT %s FROM %s WHERE %s ORDER BY %s", queryColumns, qualifiedTableName,
                    buildRangeQueryUpperCondition(firstUniqueKey), orderByColumns);
        }
        return String.format("SELECT %s FROM %s ORDER BY %s", queryColumns, qualifiedTableName, orderByColumns);
    }
    
    private String buildOrderByColumns(final List<String> uniqueKeys, final List<String> shardingColumnsNames) {
        StringJoiner result = new StringJoiner(", ");
        for (String each : joinColumns(uniqueKeys, shardingColumnsNames)) {
            result.add(sqlSegmentBuilder.getEscapedActualIdentifier(each).concat(" ASC"));
        }
        return result.toString();
    }
    
    private String buildRangeQueryLowerCondition(final boolean inclusive, final String firstUniqueKey) {
        String delimiter = inclusive ? ">=?" : ">?";
        return sqlSegmentBuilder.getEscapedActualIdentifier(firstUniqueKey) + delimiter;
    }
    
    private String buildRangeQueryUpperCondition(final String firstUniqueKey) {
        return sqlSegmentBuilder.getEscapedActualIdentifier(firstUniqueKey) + "<=?";
    }
    
    /**
     * Build point query SQL.
     *
     * @param qualifiedTable qualified table
     * @param columnNames column names
     * @param uniqueKeys unique keys, it may be primary key, not null
     * @param shardingColumnsNames sharding columns names, nullable
     * @return built SQL
     */
    public String buildPointQuerySQL(final QualifiedTable qualifiedTable, final Collection<String> columnNames, final List<String> uniqueKeys, final List<String> shardingColumnsNames) {
        String qualifiedTableName = sqlSegmentBuilder.getQualifiedActualTableName(qualifiedTable.getSchemaName(), qualifiedTable.getTableName());
        String queryColumns = columnNames.stream().map(sqlSegmentBuilder::getEscapedActualIdentifier).collect(Collectors.joining(","));
        String equalsConditions = joinColumns(uniqueKeys, shardingColumnsNames).stream().map(each -> sqlSegmentBuilder.getEscapedActualIdentifier(each) + "=?").collect(Collectors.joining(" AND "));
        return String.format("SELECT %s FROM %s WHERE %s", queryColumns, qualifiedTableName, equalsConditions);
    }
    
    /**
     * Build an ordered query for the rows sharing the first unique key value.
     *
     * @param qualifiedTable qualified table
     * @param columnNames column names
     * @param uniqueKeys columns of the composite unique key in range-query order
     * @param shardingColumnsNames sharding column names
     * @return built SQL
     */
    @HighFrequencyInvocation
    public String buildPointRangeQuerySQL(final QualifiedTable qualifiedTable, final Collection<String> columnNames, final List<String> uniqueKeys, final List<String> shardingColumnsNames) {
        String pointQuery = buildPointQuerySQL(qualifiedTable, columnNames, Collections.singletonList(uniqueKeys.get(0)), shardingColumnsNames);
        return new StringBuilder(pointQuery).append(" ORDER BY ").append(buildOrderByColumns(uniqueKeys, shardingColumnsNames)).toString();
    }
    
    private List<String> joinColumns(final List<String> uniqueKeys, final List<String> shardingColumnsNames) {
        if (shardingColumnsNames.isEmpty()) {
            return uniqueKeys;
        }
        List<String> result = new ArrayList<>(uniqueKeys.size() + shardingColumnsNames.size());
        result.addAll(uniqueKeys);
        result.addAll(shardingColumnsNames);
        return result;
    }
}
