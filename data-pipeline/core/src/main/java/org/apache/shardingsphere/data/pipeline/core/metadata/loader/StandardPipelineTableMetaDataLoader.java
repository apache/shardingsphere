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

package org.apache.shardingsphere.data.pipeline.core.metadata.loader;

import lombok.EqualsAndHashCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.shardingsphere.data.pipeline.core.consistencycheck.DataConsistencyCheckUtils;
import org.apache.shardingsphere.data.pipeline.core.datasource.PipelineDataSource;
import org.apache.shardingsphere.data.pipeline.core.exception.PipelineInternalException;
import org.apache.shardingsphere.data.pipeline.core.metadata.model.PipelineColumnMetaData;
import org.apache.shardingsphere.data.pipeline.core.metadata.model.PipelineIndexMetaData;
import org.apache.shardingsphere.data.pipeline.core.metadata.model.PipelineTableMetaData;
import org.apache.shardingsphere.database.connector.core.metadata.database.enums.QuoteCharacter;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierCasePolicy;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierScope;
import org.apache.shardingsphere.database.connector.core.type.DatabaseTypeRegistry;
import org.apache.shardingsphere.infra.metadata.identifier.DatabaseIdentifierContext;
import org.apache.shardingsphere.infra.metadata.identifier.IdentifierCasePolicyResolver;
import org.apache.shardingsphere.infra.metadata.identifier.ShardingSphereIdentifier;
import org.jspecify.annotations.Nullable;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Standard pipeline table meta data loader.
 */
@Slf4j
public final class StandardPipelineTableMetaDataLoader implements PipelineTableMetaDataLoader {
    
    private static final boolean ALLOW_APPROXIMATE_INDEX_STATISTICS = true;
    
    private final PipelineDataSource dataSource;
    
    private final DatabaseIdentifierContext columnIdentifierContext;
    
    private volatile IdentifierCasePolicy tableIdentifierCasePolicy;
    
    private final Map<TableMetaDataCacheKey, PipelineTableMetaData> tableMetaDataMap = new ConcurrentHashMap<>();
    
    public StandardPipelineTableMetaDataLoader(final PipelineDataSource dataSource) {
        this.dataSource = dataSource;
        columnIdentifierContext = new DatabaseIdentifierContext(IdentifierCasePolicyResolver.resolveProtocol(dataSource.getDatabaseType()));
    }
    
    @Override
    public PipelineTableMetaData getTableMetaData(final String schemaName, final String tableName) {
        String qualifiedSchemaName = getQualifiedSchemaName(schemaName, new DatabaseTypeRegistry(dataSource.getDatabaseType()));
        PipelineTableMetaData result = findTableMetaData(qualifiedSchemaName, tableName);
        if (null != result) {
            return result;
        }
        try {
            loadTableMetaData(qualifiedSchemaName, tableName);
        } catch (final SQLException ex) {
            throw new PipelineInternalException(String.format("Load meta data for schema '%s' and table '%s' failed", schemaName, tableName), ex);
        }
        result = findTableMetaData(qualifiedSchemaName, tableName);
        if (null == result) {
            log.warn("Can not load meta data for table '{}'", tableName);
        }
        return result;
    }
    
    private String getQualifiedSchemaName(final String schemaName, final DatabaseTypeRegistry databaseTypeRegistry) {
        return null == schemaName || !databaseTypeRegistry.getDialectDatabaseMetaData().getSchemaOption().isSchemaAvailable() ? null : schemaName;
    }
    
    private PipelineTableMetaData findTableMetaData(final String schemaName, final String tableName) {
        PipelineTableMetaData result = tableMetaDataMap.get(new TableMetaDataCacheKey(schemaName, tableName));
        if (null != result) {
            return result;
        }
        return tableMetaDataMap.entrySet().stream().filter(entry -> null == schemaName ? null == entry.getKey().schemaName : schemaName.equals(entry.getKey().schemaName))
                .filter(entry -> isSameTable(entry.getKey().tableName, tableName)).map(Entry::getValue).findFirst().orElse(null);
    }
    
    private boolean isSameTable(final String storedTableName, final String tableName) {
        return storedTableName.equals(tableName) || getTableIdentifierCasePolicy().matches(storedTableName, tableName, QuoteCharacter.NONE);
    }
    
    private IdentifierCasePolicy getTableIdentifierCasePolicy() {
        IdentifierCasePolicy result = tableIdentifierCasePolicy;
        if (null == result) {
            synchronized (this) {
                result = tableIdentifierCasePolicy;
                if (null == result) {
                    result = IdentifierCasePolicyResolver.resolveStorage(dataSource.getDatabaseType(), dataSource).getPolicy(IdentifierScope.TABLE);
                    tableIdentifierCasePolicy = result;
                }
            }
        }
        return result;
    }
    
    private void loadTableMetaData(final String schemaName, final String tableName) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            Map<ShardingSphereIdentifier, PipelineTableMetaData> loadedTableMetaData = loadTableMetaData(connection, schemaName, tableName);
            loadedTableMetaData.forEach((key, value) -> tableMetaDataMap.put(new TableMetaDataCacheKey(schemaName, key.getValue()), value));
        }
    }
    
    private Map<ShardingSphereIdentifier, PipelineTableMetaData> loadTableMetaData(final Connection connection, final String schemaName, final String tableNamePattern) throws SQLException {
        Collection<String> tableNames = new LinkedList<>();
        try (ResultSet resultSet = connection.getMetaData().getTables(connection.getCatalog(), schemaName, tableNamePattern, null)) {
            while (resultSet.next()) {
                tableNames.add(resultSet.getString("TABLE_NAME"));
            }
        }
        Map<ShardingSphereIdentifier, PipelineTableMetaData> result = new LinkedHashMap<>(tableNames.size(), 1F);
        for (String each : tableNames) {
            Collection<String> primaryKeys = loadPrimaryKeys(connection, schemaName, each);
            Map<String, SortedMap<Short, String>> uniqueKeys = loadUniqueKeys(connection, schemaName, each);
            Map<String, PipelineColumnMetaData> columnMetaDataMap;
            try (ResultSet resultSet = connection.getMetaData().getColumns(connection.getCatalog(), schemaName, each, "%")) {
                columnMetaDataMap = loadColumnMetaData(resultSet, schemaName, each, primaryKeys, uniqueKeys);
            }
            Collection<PipelineIndexMetaData> uniqueIndexMetaData = new ArrayList<>(uniqueKeys.size());
            uniqueKeys.forEach((indexName, orderedColumns) -> {
                Collection<String> columnNames = orderedColumns.values();
                List<PipelineColumnMetaData> indexColumns = columnNames.stream().map(columnMetaDataMap::get).collect(Collectors.toList());
                uniqueIndexMetaData.add(new PipelineIndexMetaData(new ShardingSphereIdentifier(indexName), indexColumns, DataConsistencyCheckUtils.compareLists(primaryKeys, columnNames)));
            });
            result.put(new ShardingSphereIdentifier(each), new PipelineTableMetaData(each, columnMetaDataMap, uniqueIndexMetaData, columnIdentifierContext));
        }
        return result;
    }
    
    private Collection<String> loadPrimaryKeys(final Connection connection, final String schemaName, final String tableName) throws SQLException {
        SortedMap<Short, String> result = new TreeMap<>();
        try (ResultSet resultSet = connection.getMetaData().getPrimaryKeys(connection.getCatalog(), schemaName, tableName)) {
            while (resultSet.next()) {
                result.put(resultSet.getShort("KEY_SEQ"), resultSet.getString("COLUMN_NAME"));
            }
        }
        return result.values();
    }
    
    private Map<String, SortedMap<Short, String>> loadUniqueKeys(final Connection connection, final String schemaName, final String tableName) throws SQLException {
        Map<String, SortedMap<Short, String>> result = new LinkedHashMap<>();
        try (ResultSet resultSet = connection.getMetaData().getIndexInfo(connection.getCatalog(), schemaName, tableName, true, ALLOW_APPROXIMATE_INDEX_STATISTICS)) {
            while (resultSet.next()) {
                String indexName = resultSet.getString("INDEX_NAME");
                if (null == indexName) {
                    continue;
                }
                result.computeIfAbsent(indexName, unused -> new TreeMap<>()).put(resultSet.getShort("ORDINAL_POSITION"), resultSet.getString("COLUMN_NAME"));
            }
        }
        return result;
    }
    
    private Map<String, PipelineColumnMetaData> loadColumnMetaData(final ResultSet resultSet, @Nullable final String schemaName, final String tableName, final Collection<String> primaryKeys,
                                                                   final Map<String, SortedMap<Short, String>> uniqueKeys) throws SQLException {
        Map<String, PipelineColumnMetaData> result = new LinkedHashMap<>();
        while (resultSet.next()) {
            if (!tableName.equals(resultSet.getString("TABLE_NAME")) || null != schemaName && !schemaName.equals(resultSet.getString("TABLE_SCHEM"))) {
                continue;
            }
            int ordinalPosition = resultSet.getInt("ORDINAL_POSITION");
            String columnName = resultSet.getString("COLUMN_NAME");
            if (result.containsKey(columnName)) {
                continue;
            }
            int dataType = resultSet.getInt("DATA_TYPE");
            String dataTypeName = resultSet.getString("TYPE_NAME");
            boolean primaryKey = primaryKeys.contains(columnName);
            boolean isNullable = "YES".equals(resultSet.getString("IS_NULLABLE"));
            boolean isUniqueKey = uniqueKeys.values().stream().anyMatch(names -> names.containsValue(columnName));
            result.put(columnName, new PipelineColumnMetaData(ordinalPosition, columnName, dataType, dataTypeName, isNullable, primaryKey, isUniqueKey));
        }
        return result;
    }
    
    @RequiredArgsConstructor
    @EqualsAndHashCode
    private static final class TableMetaDataCacheKey {
        
        private final String schemaName;
        
        private final String tableName;
    }
}
