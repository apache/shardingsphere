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

package org.apache.shardingsphere.database.connector.firebird.metadata.data.loader;

import com.google.common.base.Strings;
import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.database.connector.core.metadata.data.loader.MetaDataLoaderConnection;
import org.apache.shardingsphere.database.connector.core.metadata.data.loader.MetaDataLoaderMaterial;
import org.apache.shardingsphere.database.connector.firebird.metadata.data.FirebirdInt128Column;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Loader for Firebird columns stored as INT128.
 */
@RequiredArgsConstructor
final class FirebirdInt128ColumnLoader {
    
    private static final String SELECT_INT128_COLUMNS_SQL =
            "SELECT TRIM(rf.RDB$FIELD_NAME) AS COLUMN_NAME, f.RDB$FIELD_SUB_TYPE AS SUB_TYPE, f.RDB$FIELD_SCALE AS SCALE "
                    + "FROM RDB$RELATION_FIELDS rf "
                    + "JOIN RDB$FIELDS f ON rf.RDB$FIELD_SOURCE = f.RDB$FIELD_NAME "
                    + "WHERE TRIM(UPPER(rf.RDB$RELATION_NAME)) = ? "
                    + "AND f.RDB$FIELD_TYPE = 26";
    
    private final MetaDataLoaderMaterial material;
    
    Map<String, Map<String, FirebirdInt128Column>> load() throws SQLException {
        if (material.getActualTableNames().isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, Map<String, FirebirdInt128Column>> result = new HashMap<>(material.getActualTableNames().size(), 1F);
        try (MetaDataLoaderConnection connection = new MetaDataLoaderConnection(material.getStorageType(), material.getDataSource().getConnection())) {
            for (String each : material.getActualTableNames()) {
                result.put(each, loadTableInt128Columns(connection, each));
            }
        }
        return result;
    }
    
    private Map<String, FirebirdInt128Column> loadTableInt128Columns(final MetaDataLoaderConnection connection, final String formattedTableName) throws SQLException {
        Map<String, FirebirdInt128Column> result = new HashMap<>();
        try (PreparedStatement preparedStatement = connection.prepareStatement(SELECT_INT128_COLUMNS_SQL)) {
            preparedStatement.setString(1, formattedTableName.toUpperCase(Locale.ENGLISH));
            try (ResultSet resultSet = preparedStatement.executeQuery()) {
                while (resultSet.next()) {
                    String columnName = Strings.nullToEmpty(resultSet.getString("COLUMN_NAME")).trim();
                    if (!columnName.isEmpty()) {
                        result.put(columnName.toUpperCase(Locale.ENGLISH), FirebirdInt128Column.of(getIntValue(resultSet, "SUB_TYPE"), -getIntValue(resultSet, "SCALE")));
                    }
                }
            }
        }
        return result;
    }
    
    private int getIntValue(final ResultSet resultSet, final String columnLabel) throws SQLException {
        Object value = resultSet.getObject(columnLabel);
        return null == value ? 0 : ((Number) value).intValue();
    }
}
