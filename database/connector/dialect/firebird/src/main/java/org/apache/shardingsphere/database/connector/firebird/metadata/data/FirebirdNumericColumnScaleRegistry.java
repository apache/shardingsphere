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
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Registry for Firebird NUMERIC and DECIMAL column scales.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class FirebirdNumericColumnScaleRegistry {
    
    private static final Map<String, Map<String, Integer>> COLUMN_SCALES = new ConcurrentHashMap<>();
    
    /**
     * Refresh NUMERIC and DECIMAL column scales for a table.
     *
     * @param schemaName schema name
     * @param tableName actual table name
     * @param columnScales column name to scale mapping
     */
    public static void refreshTable(final String schemaName, final String tableName, final Map<String, Integer> columnScales) {
        Map<String, Integer> normalizedColumnScales = new HashMap<>(columnScales.size(), 1F);
        for (Entry<String, Integer> entry : columnScales.entrySet()) {
            normalizedColumnScales.put(toKey(entry.getKey()), entry.getValue());
        }
        COLUMN_SCALES.put(buildTableKey(schemaName, tableName), normalizedColumnScales);
    }
    
    /**
     * Judge whether column scales of a table have been loaded.
     *
     * @param schemaName schema name
     * @param tableName actual table name
     * @return column scales have been loaded or not
     */
    @HighFrequencyInvocation
    public static boolean isLoaded(final String schemaName, final String tableName) {
        return COLUMN_SCALES.containsKey(buildTableKey(schemaName, tableName));
    }
    
    /**
     * Find NUMERIC or DECIMAL column scale.
     *
     * @param schemaName schema name
     * @param tableName actual table name
     * @param columnName column name
     * @return column scale if present
     */
    @HighFrequencyInvocation
    public static OptionalInt findColumnScale(final String schemaName, final String tableName, final String columnName) {
        Integer scale = COLUMN_SCALES.getOrDefault(buildTableKey(schemaName, tableName), Collections.emptyMap()).get(toKey(columnName));
        return null == scale ? OptionalInt.empty() : OptionalInt.of(scale);
    }
    
    private static String buildTableKey(final String schemaName, final String tableName) {
        return new StringBuilder(toKey(schemaName)).append('.').append(toKey(tableName)).toString();
    }
    
    private static String toKey(final String value) {
        return value.toUpperCase(Locale.ENGLISH);
    }
}
