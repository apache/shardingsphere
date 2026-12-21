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

package org.apache.shardingsphere.sharding.route.engine.type.broadcast;

import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.infra.datanode.DataNode;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.apache.shardingsphere.infra.exception.generic.UnsupportedSQLOperationException;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.schema.QualifiedTable;
import org.apache.shardingsphere.infra.metadata.database.schema.util.IndexMetaDataUtils;
import org.apache.shardingsphere.infra.route.context.RouteContext;
import org.apache.shardingsphere.infra.route.context.RouteMapper;
import org.apache.shardingsphere.infra.route.context.RouteUnit;
import org.apache.shardingsphere.sharding.route.engine.type.ShardingRouteEngine;
import org.apache.shardingsphere.sharding.route.engine.type.complex.ShardingCartesianRouteEngine;
import org.apache.shardingsphere.sharding.rule.ShardingRule;
import org.apache.shardingsphere.sharding.rule.ShardingTable;
import org.apache.shardingsphere.sql.parser.statement.core.segment.ddl.index.IndexSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.attribute.type.IndexSQLStatementAttribute;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.lcl.LockStatement;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Sharding broadcast route engine for tables.
 */
@RequiredArgsConstructor
public final class ShardingTableBroadcastRouteEngine implements ShardingRouteEngine {
    
    private final ShardingSphereDatabase database;
    
    private final SQLStatement sqlStatement;
    
    private final Collection<String> shardingRuleTableNames;
    
    @Override
    public RouteContext route(final ShardingRule shardingRule) {
        RouteContext result = new RouteContext();
        Collection<String> logicTableNames = getLogicTableNames();
        if (logicTableNames.isEmpty()) {
            result.getRouteUnits().addAll(getBroadcastTableRouteUnits(shardingRule, ""));
            return result;
        }
        if (logicTableNames.size() > 1 && shardingRule.isAllConfigBindingTables(logicTableNames)) {
            result.getRouteUnits().addAll(getBindingTableRouteUnits(shardingRule, logicTableNames));
        } else {
            Collection<RouteContext> routeContexts = getRouteContexts(shardingRule, logicTableNames);
            RouteContext routeContext = new ShardingCartesianRouteEngine(routeContexts).route(shardingRule);
            result.getOriginalDataNodes().addAll(routeContext.getOriginalDataNodes());
            result.getRouteUnits().addAll(routeContext.getRouteUnits());
        }
        checkLockTableRouteCoverage(shardingRule, result);
        return result;
    }
    
    private Collection<RouteContext> getRouteContexts(final ShardingRule shardingRule, final Collection<String> logicTableNames) {
        Collection<RouteContext> result = new LinkedList<>();
        for (String each : logicTableNames) {
            RouteContext routeContext = new RouteContext();
            if (shardingRule.findShardingTable(each).isPresent()) {
                routeContext.getRouteUnits().addAll(getAllRouteUnits(shardingRule, each));
            }
            if (!routeContext.getRouteUnits().isEmpty()) {
                result.add(routeContext);
            }
        }
        return result;
    }
    
    /**
     * Verify that the route covers every data node of each locked sharding table,
     * because a partially routed LOCK statement would leave some shards unlocked while reporting success.
     *
     * @param shardingRule sharding rule
     * @param routeContext route context
     */
    private void checkLockTableRouteCoverage(final ShardingRule shardingRule, final RouteContext routeContext) {
        if (!(sqlStatement instanceof LockStatement) || isMySQLBasedDatabase()) {
            return;
        }
        Map<String, Map<String, Collection<String>>> routedTables = collectRoutedTables(routeContext);
        for (SimpleTableSegment each : ((LockStatement) sqlStatement).getTables()) {
            checkLockTableRouteCoverage(shardingRule, each, routedTables);
        }
    }
    
    private void checkLockTableRouteCoverage(final ShardingRule shardingRule, final SimpleTableSegment table, final Map<String, Map<String, Collection<String>>> routedTables) {
        String logicTableName = table.getTableName().getIdentifier().getValue().toLowerCase(Locale.ROOT);
        Optional<ShardingTable> shardingTable = shardingRule.findShardingTable(logicTableName);
        ShardingSpherePreconditions.checkState(shardingTable.isPresent(),
                () -> new UnsupportedSQLOperationException(String.format("LOCK TABLE of table `%s` is not supported because it is not a sharding table", logicTableName)));
        Map<String, Collection<String>> routedDataNodes = routedTables.getOrDefault(logicTableName, Collections.emptyMap());
        for (DataNode each : shardingTable.get().getActualDataNodes()) {
            ShardingSpherePreconditions.checkContains(routedDataNodes.getOrDefault(each.getDataSourceName(), Collections.emptyList()), each.getTableName(),
                    () -> new UnsupportedSQLOperationException(String.format("LOCK TABLE of table `%s` is not supported because data node `%s.%s` can not be locked by the current routing",
                            logicTableName, each.getDataSourceName(), each.getTableName())));
        }
    }
    
    private boolean isMySQLBasedDatabase() {
        return "MySQL".equalsIgnoreCase(sqlStatement.getDatabaseType().getTrunkDatabaseType().orElse(sqlStatement.getDatabaseType()).getType());
    }
    
    private Map<String, Map<String, Collection<String>>> collectRoutedTables(final RouteContext routeContext) {
        Map<String, Map<String, Collection<String>>> result = new HashMap<>(routeContext.getRouteUnits().size(), 1F);
        for (RouteUnit each : routeContext.getRouteUnits()) {
            appendRoutedTables(result, each);
        }
        return result;
    }
    
    private void appendRoutedTables(final Map<String, Map<String, Collection<String>>> routedTables, final RouteUnit routeUnit) {
        for (RouteMapper each : routeUnit.getTableMappers()) {
            routedTables.computeIfAbsent(each.getLogicName().toLowerCase(Locale.ROOT), key -> new HashMap<>(1, 1F))
                    .computeIfAbsent(routeUnit.getDataSourceMapper().getLogicName(), key -> new HashSet<>(1, 1F)).add(each.getActualName());
        }
    }
    
    private Collection<RouteUnit> getBindingTableRouteUnits(final ShardingRule shardingRule, final Collection<String> tableNames) {
        String primaryTableName = tableNames.iterator().next();
        Collection<RouteUnit> result = new LinkedList<>();
        ShardingTable shardingTable = shardingRule.getShardingTable(primaryTableName);
        for (DataNode each : shardingTable.getActualDataNodes()) {
            result.add(new RouteUnit(new RouteMapper(each.getDataSourceName(), each.getDataSourceName()), getBindingTableMappers(shardingRule, each, primaryTableName, tableNames)));
        }
        return result;
    }
    
    private Collection<RouteMapper> getBindingTableMappers(final ShardingRule shardingRule, final DataNode dataNode, final String primaryTableName, final Collection<String> tableNames) {
        Collection<RouteMapper> result = new LinkedList<>();
        result.add(new RouteMapper(primaryTableName, dataNode.getTableName()));
        result.addAll(shardingRule.getLogicAndActualTablesFromBindingTable(dataNode.getDataSourceName(), primaryTableName, dataNode.getTableName(), tableNames)
                .entrySet().stream().map(each -> new RouteMapper(each.getKey(), each.getValue())).collect(Collectors.toList()));
        return result;
    }
    
    private Collection<String> getLogicTableNames() {
        if (!shardingRuleTableNames.isEmpty()) {
            return shardingRuleTableNames;
        }
        return sqlStatement.getAttributes().findAttribute(IndexSQLStatementAttribute.class)
                .map(optional -> getTableNames(database, optional.getIndexes())).orElse(Collections.emptyList());
    }
    
    private Collection<String> getTableNames(final ShardingSphereDatabase database, final Collection<IndexSegment> indexes) {
        Collection<String> result = new LinkedList<>();
        for (QualifiedTable each : IndexMetaDataUtils.getTableNames(database, indexes)) {
            result.add(each.getTableName());
        }
        return result;
    }
    
    private Collection<RouteUnit> getBroadcastTableRouteUnits(final ShardingRule shardingRule, final String broadcastTableName) {
        Collection<RouteUnit> result = new LinkedList<>();
        for (String each : shardingRule.getDataSourceNames()) {
            result.add(new RouteUnit(new RouteMapper(each, each), Collections.singletonList(new RouteMapper(broadcastTableName, broadcastTableName))));
        }
        return result;
    }
    
    private Collection<RouteUnit> getAllRouteUnits(final ShardingRule shardingRule, final String logicTableName) {
        Collection<RouteUnit> result = new LinkedList<>();
        ShardingTable shardingTable = shardingRule.getShardingTable(logicTableName);
        for (DataNode each : shardingTable.getActualDataNodes()) {
            result.add(new RouteUnit(new RouteMapper(each.getDataSourceName(), each.getDataSourceName()), Collections.singletonList(new RouteMapper(logicTableName, each.getTableName()))));
        }
        return result;
    }
}
