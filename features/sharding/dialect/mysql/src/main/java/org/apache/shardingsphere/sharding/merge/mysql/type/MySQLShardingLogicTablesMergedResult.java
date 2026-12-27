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

package org.apache.shardingsphere.sharding.merge.mysql.type;

import com.cedarsoftware.util.CaseInsensitiveMap;
import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.QueryResult;
import org.apache.shardingsphere.infra.merge.result.impl.memory.MemoryMergedResult;
import org.apache.shardingsphere.infra.merge.result.impl.memory.MemoryQueryResultRow;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.apache.shardingsphere.sharding.rule.ShardingRule;
import org.apache.shardingsphere.sharding.rule.ShardingTable;

import java.sql.SQLException;
import java.util.Collection;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Sharding logic tables merged result for MySQL.
 */
public class MySQLShardingLogicTablesMergedResult extends MemoryMergedResult<ShardingRule> {
    
    public MySQLShardingLogicTablesMergedResult(final ShardingRule rule,
                                                final SQLStatementContext sqlStatementContext, final ShardingSphereSchema schema, final List<QueryResult> queryResults) throws SQLException {
        super(rule, schema, sqlStatementContext, queryResults);
    }
    
    @Override
    protected final List<MemoryQueryResultRow> init(final ShardingRule rule, final ShardingSphereSchema schema,
                                                    final SQLStatementContext sqlStatementContext, final List<QueryResult> queryResults) throws SQLException {
        Map<String, MemoryQueryResultRow> result = new CaseInsensitiveMap<>();
        for (QueryResult each : queryResults) {
            mergeTableRows(rule, schema, sqlStatementContext, each, result);
        }
        return new LinkedList<>(result.values());
    }
    
    private void mergeTableRows(final ShardingRule rule, final ShardingSphereSchema schema, final SQLStatementContext sqlStatementContext, final QueryResult queryResult,
                                final Map<String, MemoryQueryResultRow> rows) throws SQLException {
        while (queryResult.next()) {
            MemoryQueryResultRow memoryResultSetRow = new MemoryQueryResultRow(queryResult);
            String actualTableName = memoryResultSetRow.getCell(1).toString();
            Optional<ShardingTable> shardingTable = findShardingTable(rule, sqlStatementContext, actualTableName);
            if (shardingTable.isPresent()) {
                String logicTableName = shardingTable.get().getLogicTable();
                memoryResultSetRow.setCell(1, logicTableName);
                setCellValue(memoryResultSetRow, logicTableName, actualTableName, schema.getTable(logicTableName), rule);
                rows.putIfAbsent(logicTableName, memoryResultSetRow);
            } else {
                setCellValue(memoryResultSetRow, actualTableName, actualTableName, schema.getTable(actualTableName), rule);
                rows.putIfAbsent(actualTableName, memoryResultSetRow);
            }
        }
    }
    
    private Optional<ShardingTable> findShardingTable(final ShardingRule rule, final SQLStatementContext sqlStatementContext, final String actualTableName) {
        Collection<String> tableNames = sqlStatementContext.getTablesContext().getTableNames();
        return tableNames.isEmpty() ? rule.findShardingTableByActualTable(actualTableName) : rule.findShardingTable(tableNames.iterator().next());
    }
    
    protected void setCellValue(final MemoryQueryResultRow memoryResultSetRow, final String logicTableName, final String actualTableName, final ShardingSphereTable table, final ShardingRule rule) {
    }
}
