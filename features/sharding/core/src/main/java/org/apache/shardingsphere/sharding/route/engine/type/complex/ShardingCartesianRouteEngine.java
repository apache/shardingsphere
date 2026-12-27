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

package org.apache.shardingsphere.sharding.route.engine.type.complex;

import com.google.common.collect.Sets;
import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.infra.route.context.RouteContext;
import org.apache.shardingsphere.infra.route.context.RouteMapper;
import org.apache.shardingsphere.infra.route.context.RouteUnit;
import org.apache.shardingsphere.sharding.exception.algorithm.NoShardingTableRouteFactorException;
import org.apache.shardingsphere.sharding.route.engine.type.ShardingRouteEngine;
import org.apache.shardingsphere.sharding.rule.ShardingRule;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.Set;

/**
 * Sharding cartesian route engine.
 */
@RequiredArgsConstructor
public final class ShardingCartesianRouteEngine implements ShardingRouteEngine {
    
    private final Collection<RouteContext> routeContexts;
    
    @Override
    public RouteContext route(final ShardingRule shardingRule) {
        RouteContext result = new RouteContext();
        for (Entry<String, Set<String>> entry : getDataSourceLogicTablesMap().entrySet()) {
            List<Set<String>> actualTableGroups = getActualTableGroups(entry.getKey(), entry.getValue());
            List<Set<RouteMapper>> routingTableGroups = toRoutingTableGroups(entry.getKey(), actualTableGroups);
            result.getRouteUnits().addAll(getRouteUnits(entry.getKey(), Sets.cartesianProduct(routingTableGroups)));
        }
        return result;
    }
    
    private Map<String, Set<String>> getDataSourceLogicTablesMap() {
        Collection<String> intersectionDataSources = getIntersectionDataSources();
        Map<String, Set<String>> result = new HashMap<>(routeContexts.size(), 1F);
        for (RouteContext each : routeContexts) {
            mergeLogicTables(each.getDataSourceLogicTablesMap(intersectionDataSources), result);
        }
        return result;
    }
    
    private Collection<String> getIntersectionDataSources() {
        Collection<String> result = new HashSet<>();
        boolean initialized = false;
        for (RouteContext each : routeContexts) {
            Collection<String> actualDataSourceNames = each.getActualDataSourceNames();
            if (!initialized) {
                result.addAll(actualDataSourceNames);
                initialized = true;
            } else {
                result.retainAll(actualDataSourceNames);
            }
        }
        return result;
    }
    
    private void mergeLogicTables(final Map<String, Set<String>> logicTables, final Map<String, Set<String>> mergedTables) {
        for (Entry<String, Set<String>> entry : logicTables.entrySet()) {
            if (mergedTables.containsKey(entry.getKey())) {
                mergedTables.get(entry.getKey()).addAll(entry.getValue());
            } else {
                mergedTables.put(entry.getKey(), entry.getValue());
            }
        }
    }
    
    private List<Set<String>> getActualTableGroups(final String dataSourceName, final Set<String> logicTables) {
        List<Set<String>> result = new ArrayList<>(logicTables.size());
        for (RouteContext each : routeContexts) {
            result.addAll(each.getActualTableNameGroups(dataSourceName, logicTables));
        }
        return result;
    }
    
    private List<Set<RouteMapper>> toRoutingTableGroups(final String dataSource, final List<Set<String>> actualTableGroups) {
        List<Set<RouteMapper>> result = new ArrayList<>(actualTableGroups.size());
        for (Set<String> each : actualTableGroups) {
            result.add(toRoutingTableGroup(dataSource, each));
        }
        return result;
    }
    
    private Set<RouteMapper> toRoutingTableGroup(final String dataSource, final Collection<String> actualTables) {
        Set<RouteMapper> result = new LinkedHashSet<>(actualTables.size(), 1F);
        for (String each : actualTables) {
            result.add(findRoutingTable(dataSource, each));
        }
        return result;
    }
    
    private RouteMapper findRoutingTable(final String dataSource, final String actualTable) {
        for (RouteContext each : routeContexts) {
            Optional<RouteMapper> result = each.findTableMapper(dataSource, actualTable);
            if (result.isPresent()) {
                return result.get();
            }
        }
        throw new NoShardingTableRouteFactorException(dataSource, actualTable);
    }
    
    private Collection<RouteUnit> getRouteUnits(final String dataSource, final Set<List<RouteMapper>> cartesianRoutingTableGroups) {
        Collection<RouteUnit> result = new LinkedHashSet<>(cartesianRoutingTableGroups.size(), 1F);
        RouteMapper dataSourceMapper = new RouteMapper(dataSource, dataSource);
        for (List<RouteMapper> each : cartesianRoutingTableGroups) {
            result.add(new RouteUnit(dataSourceMapper, new LinkedList<>(each)));
        }
        return result;
    }
}
