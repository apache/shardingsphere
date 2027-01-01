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

package org.apache.shardingsphere.data.pipeline.core.ingest.dumper.mapper;

import lombok.ToString;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierScope;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.metadata.database.schema.QualifiedTable;
import org.apache.shardingsphere.infra.metadata.identifier.DatabaseIdentifierContextFactory;
import org.apache.shardingsphere.infra.metadata.identifier.ShardingSphereMetaDataContainer;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Table and schema name mapper.
 */
@ToString
public final class TableAndSchemaNameMapper {
    
    private final ShardingSphereMetaDataContainer<QualifiedTable> tables = new ShardingSphereMetaDataContainer<>(DatabaseIdentifierContextFactory.createDefault(), IdentifierScope.TABLE);
    
    public TableAndSchemaNameMapper(@Nullable final Map<String, String> tableSchemaMap) {
        if (null != tableSchemaMap) {
            Map<String, QualifiedTable> qualifiedTables = new HashMap<>(tableSchemaMap.size(), 1F);
            tableSchemaMap.forEach((tableName, schemaName) -> qualifiedTables.put(tableName, new QualifiedTable(schemaName, tableName)));
            tables.rebuild(qualifiedTables);
        }
    }
    
    public TableAndSchemaNameMapper(final Collection<String> tableNames) {
        tables.rebuild(tableNames.stream().map(each -> each.split("\\.")).filter(split -> split.length > 1)
                .collect(Collectors.toMap(split -> split[1], split -> new QualifiedTable(split[0], split[1]))));
    }
    
    /**
     * Get the schema name by exact table name or a unique case-insensitive match.
     *
     * @param logicTableName logic table name
     * @return schema name, or {@code null} if unavailable
     */
    @HighFrequencyInvocation
    @Nullable
    public String getSchemaName(@Nullable final String logicTableName) {
        QualifiedTable table = null == logicTableName ? null : tables.get(logicTableName);
        return null == table ? null : table.getSchemaName();
    }
    
    /**
     * Get qualified tables.
     *
     * @return qualified tables
     */
    public Collection<QualifiedTable> getQualifiedTables() {
        return tables.getAll().stream().filter(each -> null != each.getSchemaName()).collect(Collectors.toList());
    }
}
