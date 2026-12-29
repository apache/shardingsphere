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

package org.apache.shardingsphere.sharding.metadata.reviser.schema;

import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.database.connector.core.metadata.data.model.IndexMetaData;
import org.apache.shardingsphere.database.connector.core.metadata.data.model.TableMetaData;
import org.apache.shardingsphere.database.connector.core.metadata.data.revise.SchemaTableMetaDataAggregator;
import org.apache.shardingsphere.infra.metadata.database.schema.reviser.schema.SchemaTableAggregationReviser;
import org.apache.shardingsphere.sharding.rule.ShardingRule;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Sharding schema table aggregation reviser.
 */
@RequiredArgsConstructor
public final class ShardingSchemaTableAggregationReviser implements SchemaTableAggregationReviser<ShardingRule> {
    
    private final boolean checkTableMetaDataEnabled;
    
    private final Map<String, Collection<TableMetaData>> tableMetaDataMap = new LinkedHashMap<>();
    
    @Override
    public void add(final TableMetaData metaData) {
        tableMetaDataMap.computeIfAbsent(metaData.getName(), key -> new LinkedList<>()).add(reviseDefaultPrimaryKey(metaData));
    }
    
    private TableMetaData reviseDefaultPrimaryKey(final TableMetaData table) {
        if (table.getIndexes().stream().noneMatch(IndexMetaData::isDefaultPrimaryKey)) {
            return table;
        }
        String name = getDefaultPrimaryKeyName(table);
        Collection<IndexMetaData> indexes = table.getIndexes().stream().map(each -> {
            if (!each.isDefaultPrimaryKey()) {
                return each;
            }
            IndexMetaData result = new IndexMetaData(name, each.getColumns());
            result.setUnique(each.isUnique());
            return result;
        }).collect(Collectors.toList());
        TableMetaData result = new TableMetaData(table.getName(), table.getColumns(), indexes, table.getConstraints(), table.getType());
        result.setStorageUnitName(table.getStorageUnitName());
        return result;
    }
    
    private String getDefaultPrimaryKeyName(final TableMetaData table) {
        Set<String> names = table.getIndexes().stream().filter(each -> !each.isDefaultPrimaryKey()).map(IndexMetaData::getName).collect(Collectors.toSet());
        String baseName = table.getName() + "_pkey";
        String result = baseName;
        int suffix = 0;
        while (names.contains(result)) {
            result = baseName + ++suffix;
        }
        return result;
    }
    
    @Override
    public Collection<TableMetaData> aggregate(final ShardingRule rule) {
        return new SchemaTableMetaDataAggregator(checkTableMetaDataEnabled).aggregate(tableMetaDataMap);
    }
}
