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

package org.apache.shardingsphere.proxy.backend.handler.data.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.infra.datanode.DataNode;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.apache.shardingsphere.infra.exception.generic.UnsupportedSQLOperationException;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.ConnectionMode;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.route.context.RouteContext;
import org.apache.shardingsphere.infra.route.context.RouteMapper;
import org.apache.shardingsphere.infra.route.context.RouteUnit;
import org.apache.shardingsphere.infra.route.engine.SQLRouteEngine;
import org.apache.shardingsphere.infra.rule.attribute.datanode.DataNodeRuleAttribute;
import org.apache.shardingsphere.infra.session.query.QueryContext;
import org.apache.shardingsphere.proxy.backend.handler.data.DatabaseProxyBackendHandler;
import org.apache.shardingsphere.proxy.backend.response.header.ResponseHeader;
import org.apache.shardingsphere.proxy.backend.response.header.update.UpdateResponseHeader;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.lcl.LockStatement;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;

/**
 * Database lock backend handler whose routing locks every physical table of one data source with a single statement,
 * because MySQL releases the table locks a session already holds whenever that session issues a new LOCK TABLES statement.
 */
@RequiredArgsConstructor
public final class DatabaseLockBackendHandler implements DatabaseProxyBackendHandler {
    
    private final QueryContext queryContext;
    
    private final ConnectionSession connectionSession;
    
    @Override
    public ResponseHeader execute() throws SQLException {
        ShardingSpherePreconditions.checkState(!connectionSession.getTransactionStatus().isInTransaction(),
                () -> new UnsupportedSQLOperationException("LOCK TABLES is not supported within a transaction"));
        LockStatement lockStatement = (LockStatement) queryContext.getSqlStatementContext().getSqlStatement();
        connectionSession.getDatabaseConnectionManager().releaseTableLocks();
        Map<String, String> lockSQLs = createLockTableSQLs(lockStatement);
        connectionSession.getTransactionStatus().setTableLockedDataSourceNames(new LinkedHashSet<>(lockSQLs.keySet()));
        try {
            for (Entry<String, String> entry : lockSQLs.entrySet()) {
                executeLock(entry.getKey(), entry.getValue());
            }
        } catch (final SQLException ex) {
            connectionSession.getDatabaseConnectionManager().releaseTableLocks();
            throw ex;
        }
        connectionSession.getTransactionStatus().setTableLocked(true);
        return new UpdateResponseHeader(lockStatement);
    }
    
    private Map<String, String> createLockTableSQLs(final LockStatement lockStatement) {
        Collection<LockTable> lockTables = getLockTables(lockStatement);
        RouteContext routeContext = route();
        Map<String, Map<String, Collection<String>>> routedActualTables = collectRoutedTables(routeContext, lockTables);
        Map<String, String> dataSourceMappings = collectDataSourceMappings(routeContext);
        Map<String, Collection<String>> dataSourceLockExpressions = new LinkedHashMap<>(1, 1F);
        for (LockTable each : lockTables) {
            Map<String, Collection<String>> dataSourceActualTables = resolveActualTables(each.getLogicName(), routedActualTables, dataSourceMappings);
            for (Entry<String, Collection<String>> entry : dataSourceActualTables.entrySet()) {
                for (String actualTable : entry.getValue()) {
                    dataSourceLockExpressions.computeIfAbsent(entry.getKey(), key -> new LinkedHashSet<>()).add(createLockTableExpression(each, actualTable, entry.getValue().size()));
                }
            }
        }
        Map<String, String> result = new LinkedHashMap<>(dataSourceLockExpressions.size(), 1F);
        for (Entry<String, Collection<String>> entry : dataSourceLockExpressions.entrySet()) {
            result.put(entry.getKey(), String.format("LOCK TABLES %s", String.join(", ", entry.getValue())));
        }
        return result;
    }
    
    private Collection<LockTable> getLockTables(final LockStatement lockStatement) {
        Collection<LockTable> result = new LinkedList<>();
        Iterator<String> lockTypes = lockStatement.getTableLockTypes().iterator();
        for (SimpleTableSegment each : lockStatement.getTables()) {
            ShardingSpherePreconditions.checkState(lockTypes.hasNext(),
                    () -> new UnsupportedSQLOperationException(String.format("Lock type is not specified for table `%s`", each.getTableName().getIdentifier().getValue())));
            result.add(new LockTable(each, lockTypes.next()));
        }
        return result;
    }
    
    private RouteContext route() {
        ShardingSphereDatabase database = queryContext.getUsedDatabase();
        return new SQLRouteEngine(database.getRuleMetaData().getRules(), queryContext.getMetaData().getProps())
                .route(queryContext, queryContext.getMetaData().getGlobalRuleMetaData(), database);
    }
    
    private Map<String, Map<String, Collection<String>>> collectRoutedTables(final RouteContext routeContext, final Collection<LockTable> lockTables) {
        Collection<String> lockedTableNames = new LinkedHashSet<>(lockTables.size(), 1F);
        for (LockTable each : lockTables) {
            lockedTableNames.add(each.getLogicName());
        }
        Map<String, Map<String, Collection<String>>> result = new LinkedHashMap<>(lockTables.size(), 1F);
        for (RouteUnit each : routeContext.getRouteUnits()) {
            for (RouteMapper tableMapper : each.getTableMappers()) {
                String logicName = tableMapper.getLogicName().toLowerCase(Locale.ROOT);
                if (lockedTableNames.contains(logicName)) {
                    result.computeIfAbsent(logicName, key -> new LinkedHashMap<>(1, 1F))
                            .computeIfAbsent(each.getDataSourceMapper().getActualName(), key -> new LinkedHashSet<>()).add(tableMapper.getActualName());
                }
            }
        }
        return result;
    }
    
    private Map<String, String> collectDataSourceMappings(final RouteContext routeContext) {
        Map<String, String> result = new LinkedHashMap<>(1, 1F);
        for (RouteUnit each : routeContext.getRouteUnits()) {
            result.putIfAbsent(each.getDataSourceMapper().getLogicName(), each.getDataSourceMapper().getActualName());
        }
        return result;
    }
    
    private Map<String, Collection<String>> resolveActualTables(final String logicName, final Map<String, Map<String, Collection<String>>> routedActualTables,
                                                                final Map<String, String> dataSourceMappings) {
        for (DataNodeRuleAttribute each : queryContext.getUsedDatabase().getRuleMetaData().getAttributes(DataNodeRuleAttribute.class)) {
            Collection<DataNode> dataNodes = each.getDataNodesByTableName(logicName);
            if (!dataNodes.isEmpty()) {
                Map<String, Collection<String>> result = new LinkedHashMap<>(1, 1F);
                for (DataNode dataNode : dataNodes) {
                    result.computeIfAbsent(getPhysicalDataSourceName(dataNode.getDataSourceName(), dataSourceMappings), key -> new LinkedHashSet<>()).add(dataNode.getTableName());
                }
                return result;
            }
        }
        Map<String, Collection<String>> routed = routedActualTables.get(logicName);
        if (null != routed) {
            return routed;
        }
        Map<String, Collection<String>> result = new LinkedHashMap<>(1, 1F);
        for (String each : queryContext.getUsedDatabase().getResourceMetaData().getStorageUnits().keySet()) {
            result.computeIfAbsent(each, key -> new LinkedHashSet<>()).add(logicName);
        }
        return result;
    }
    
    private String getPhysicalDataSourceName(final String dataSourceName, final Map<String, String> dataSourceMappings) {
        String result = dataSourceMappings.getOrDefault(dataSourceName, dataSourceName);
        ShardingSpherePreconditions.checkContainsKey(queryContext.getUsedDatabase().getResourceMetaData().getStorageUnits(), result,
                () -> new UnsupportedSQLOperationException(String.format("LOCK TABLES can not resolve data source `%s`", dataSourceName)));
        return result;
    }
    
    private String createLockTableExpression(final LockTable lockTable, final String actualTableName, final int actualTableCountInDataSource) {
        IdentifierValue tableIdentifier = lockTable.getTable().getTableName().getIdentifier();
        String tableReference = tableIdentifier.getQuoteCharacter().wrap(actualTableName);
        if (!lockTable.getTable().getAlias().isPresent()) {
            return String.format("%s %s", tableReference, lockTable.getLockType());
        }
        ShardingSpherePreconditions.checkState(1 == actualTableCountInDataSource,
                () -> new UnsupportedSQLOperationException(String.format("LOCK TABLES with alias is not supported for `%s` with multiple data nodes in one data source", tableIdentifier.getValue())));
        IdentifierValue alias = lockTable.getTable().getAlias().get();
        return String.format("%s AS %s %s", tableReference, alias.getQuoteCharacter().wrap(alias.getValue()), lockTable.getLockType());
    }
    
    private void executeLock(final String dataSourceName, final String lockTableSQL) throws SQLException {
        Collection<Connection> connections = connectionSession.getDatabaseConnectionManager()
                .getConnections(connectionSession.getUsedDatabaseName(), dataSourceName, 0, 1, ConnectionMode.MEMORY_STRICTLY);
        try (Statement statement = connections.iterator().next().createStatement()) {
            statement.execute(lockTableSQL);
        }
    }
    
    @RequiredArgsConstructor
    @Getter
    private static final class LockTable {
        
        private final SimpleTableSegment table;
        
        private final String lockType;
        
        private String getLogicName() {
            return table.getTableName().getIdentifier().getValue().toLowerCase(Locale.ROOT);
        }
    }
    
}
