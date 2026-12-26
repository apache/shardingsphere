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

package org.apache.shardingsphere.database.connector.firebird.metadata.data;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;

import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Registry for Firebird columns stored as INT128.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class FirebirdInt128ColumnRegistry {
    
    private static final Map<String, Map<String, FirebirdInt128Column>> INT128_COLUMNS = new ConcurrentHashMap<>();
    
    /**
     * Refresh INT128 column metadata for a table.
     *
     * @param schemaName schema name
     * @param tableName actual table name
     * @param columns column name to INT128 column description mapping
     */
    public static void refreshTable(final String schemaName, final String tableName, final Map<String, FirebirdInt128Column> columns) {
        if (null == tableName) {
            return;
        }
        String tableKey = buildTableKey(schemaName, tableName);
        if (null == columns || columns.isEmpty()) {
            INT128_COLUMNS.remove(tableKey);
            return;
        }
        Map<String, FirebirdInt128Column> normalizedColumns = new HashMap<>(columns.size(), 1F);
        for (Entry<String, FirebirdInt128Column> entry : columns.entrySet()) {
            if (null != entry.getKey() && null != entry.getValue()) {
                normalizedColumns.put(toKey(entry.getKey()), entry.getValue());
            }
        }
        if (normalizedColumns.isEmpty()) {
            INT128_COLUMNS.remove(tableKey);
            return;
        }
        INT128_COLUMNS.put(tableKey, Collections.unmodifiableMap(normalizedColumns));
    }
    
    /**
     * Find INT128 column description.
     *
     * @param schemaName schema name
     * @param tableName table name
     * @param columnName column name
     * @return INT128 column description if present
     */
    @HighFrequencyInvocation
    public static Optional<FirebirdInt128Column> findInt128Column(final String schemaName, final String tableName, final String columnName) {
        if (null == tableName || null == columnName) {
            return Optional.empty();
        }
        return Optional.ofNullable(INT128_COLUMNS.getOrDefault(buildTableKey(schemaName, tableName), Collections.emptyMap()).get(toKey(columnName)));
    }
    
    private static String buildTableKey(final String schemaName, final String tableName) {
        String schemaKey = null == schemaName ? "" : toKey(schemaName);
        return new StringBuilder(schemaKey).append('.').append(toKey(trimToLogicTableName(tableName))).toString();
    }
    
    private static String trimToLogicTableName(final String tableName) {
        int end = tableName.length() - 1;
        while (end >= 0 && !Character.isLetter(tableName.charAt(end))) {
            end--;
        }
        return end < 0 ? tableName : tableName.substring(0, end + 1);
    }
    
    private static String toKey(final String value) {
        return value.toUpperCase(Locale.ENGLISH);
    }
}
