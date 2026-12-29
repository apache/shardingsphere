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

import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Registry for Firebird text BLOB column character sets.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class FirebirdBlobCharsetRegistry {
    
    private static final Map<String, Map<String, Integer>> BLOB_CHARSETS = new ConcurrentHashMap<>();
    
    /**
     * Refresh character set metadata for text BLOB columns of a table.
     *
     * @param schemaName schema name
     * @param tableName actual table name
     * @param blobCharsets blob column name to Firebird character set id mapping
     */
    public static void refreshTable(final String schemaName, final String tableName, final Map<String, Integer> blobCharsets) {
        if (null == tableName) {
            return;
        }
        String tableKey = buildTableKey(schemaName, tableName);
        if (null == blobCharsets || blobCharsets.isEmpty()) {
            BLOB_CHARSETS.remove(tableKey);
            return;
        }
        Map<String, Integer> normalizedColumns = new HashMap<>(blobCharsets.size(), 1F);
        for (Entry<String, Integer> entry : blobCharsets.entrySet()) {
            if (null != entry.getKey() && null != entry.getValue()) {
                normalizedColumns.put(toKey(entry.getKey()), entry.getValue());
            }
        }
        if (normalizedColumns.isEmpty()) {
            BLOB_CHARSETS.remove(tableKey);
            return;
        }
        BLOB_CHARSETS.put(tableKey, Collections.unmodifiableMap(normalizedColumns));
    }
    
    /**
     * Find Firebird character set id for a text BLOB column.
     *
     * @param schemaName schema name
     * @param tableName actual table name
     * @param columnName column name
     * @return Firebird character set id if present
     */
    public static OptionalInt findBlobCharset(final String schemaName, final String tableName, final String columnName) {
        if (null == tableName || null == columnName) {
            return OptionalInt.empty();
        }
        Integer charsetId = BLOB_CHARSETS.getOrDefault(buildTableKey(schemaName, tableName), Collections.emptyMap()).get(toKey(columnName));
        return null == charsetId ? OptionalInt.empty() : OptionalInt.of(charsetId);
    }
    
    private static String buildTableKey(final String schemaName, final String tableName) {
        String schemaKey = null == schemaName ? "" : toKey(schemaName);
        return schemaKey + "." + toKey(tableName);
    }
    
    private static String toKey(final String value) {
        return value.toUpperCase(Locale.ENGLISH);
    }
}
