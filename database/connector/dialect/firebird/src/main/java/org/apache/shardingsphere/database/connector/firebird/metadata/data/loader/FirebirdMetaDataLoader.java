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

import org.apache.shardingsphere.database.connector.core.metadata.data.loader.DialectMetaDataLoader;
import org.apache.shardingsphere.database.connector.core.metadata.data.loader.MetaDataLoaderMaterial;
import org.apache.shardingsphere.database.connector.core.metadata.data.loader.type.TableMetaDataLoader;
import org.apache.shardingsphere.database.connector.core.metadata.data.model.SchemaMetaData;
import org.apache.shardingsphere.database.connector.core.metadata.data.model.TableMetaData;
import org.apache.shardingsphere.database.connector.firebird.metadata.data.FirebirdBlobInfoRegistry;
import org.apache.shardingsphere.database.connector.firebird.metadata.data.FirebirdColumnScaleRegistry.FixedPoint;
import org.apache.shardingsphere.database.connector.firebird.metadata.data.FirebirdNonFixedLengthColumnSizeRegistry;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.Map;

/**
 * Meta data loader for Firebird.
 */
public final class FirebirdMetaDataLoader implements DialectMetaDataLoader {
    
    @Override
    public Collection<SchemaMetaData> load(final MetaDataLoaderMaterial material) throws SQLException {
        Collection<TableMetaData> tableMetaData = new LinkedList<>();
        for (String each : material.getActualTableNames()) {
            TableMetaDataLoader.loadNormalized(material.getDataSource(), each, material.getStorageType()).ifPresent(tableMetaData::add);
        }
        loadBlobColumns(material);
        loadNonFixedLengthColumnSizes(material);
        return Collections.singleton(new SchemaMetaData(material.getDefaultSchemaName(), tableMetaData));
    }
    
    private void loadBlobColumns(final MetaDataLoaderMaterial material) throws SQLException {
        Map<String, Map<String, Integer>> blobColumns = new FirebirdBlobColumnLoader(material).load();
        for (String each : material.getActualTableNames()) {
            FirebirdBlobInfoRegistry.refreshTable(material.getDefaultSchemaName(), each, blobColumns.getOrDefault(each, Collections.emptyMap()));
        }
    }
    
    private void loadNonFixedLengthColumnSizes(final MetaDataLoaderMaterial material) throws SQLException {
        Map<String, Map<String, Integer>> nonFixedColumnSizes = new FirebirdNonFixedLengthColumnSizeLoader(material).load();
        for (String each : material.getActualTableNames()) {
            FirebirdNonFixedLengthColumnSizeRegistry.refreshTable(material.getDefaultSchemaName(), each, nonFixedColumnSizes.getOrDefault(each, Collections.emptyMap()));
        }
    }
    
    /**
     * Load fixed-point column metadata for an actual table.
     *
     * @param connection caller-owned connection
     * @param tableName actual table name
     * @return fixed-point columns
     * @throws SQLException if column metadata cannot be read
     */
    public static Map<String, FixedPoint> loadFixedPointColumns(final Connection connection, final String tableName) throws SQLException {
        Map<String, FixedPoint> result = new HashMap<>();
        try (ResultSet columns = connection.getMetaData().getColumns(null, null, tableName, "%")) {
            while (columns.next()) {
                if (!tableName.equals(columns.getString("TABLE_NAME"))) {
                    continue;
                }
                int dataType = columns.getInt("DATA_TYPE");
                if (Types.DECIMAL == dataType || Types.NUMERIC == dataType) {
                    result.put(columns.getString("COLUMN_NAME"), FixedPoint.of(columns.getInt("COLUMN_SIZE"), columns.getInt("DECIMAL_DIGITS")));
                }
            }
        }
        return result;
    }
    
    @Override
    public String getDatabaseType() {
        return "Firebird";
    }
}
