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
import org.apache.shardingsphere.database.connector.core.spi.DatabaseTypedSPILoader;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.connector.firebird.metadata.data.FirebirdBlobInfoRegistry;
import org.apache.shardingsphere.database.connector.firebird.metadata.data.FirebirdNonFixedLengthColumnSizeRegistry;
import org.apache.shardingsphere.database.connector.firebird.metadata.data.FirebirdNonFixedLengthColumnSizeRegistry.NumericColumn;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Metadata loading with constructor stubs and static call verification unavailable in AutoMockExtension.
 */
class FirebirdMetaDataLoaderTest {
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "Firebird");
    
    private final DialectMetaDataLoader dialectMetaDataLoader = DatabaseTypedSPILoader.getService(DialectMetaDataLoader.class, databaseType);
    
    @Test
    void assertLoadRefreshesSizeRegistry() throws SQLException {
        DataSource dataSource = mock(DataSource.class);
        MetaDataLoaderMaterial material = new MetaDataLoaderMaterial(Collections.singleton("TEST_TABLE"), "logic_ds", dataSource, databaseType, "schema");
        TableMetaData tableMetaData = new TableMetaData("TEST_TABLE", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        Map<String, Integer> tableSizes = Collections.singletonMap("COLUMN", 16);
        Map<String, Map<String, Integer>> allSizes = Collections.singletonMap("TEST_TABLE", tableSizes);
        Map<String, NumericColumn> numericColumns = Collections.singletonMap("FOO_NUMBER", new NumericColumn(4, 2));
        Map<String, Integer> tableBlobColumns = Collections.singletonMap("BLOB_COL", 1);
        Map<String, Map<String, Integer>> allBlobColumns = Collections.singletonMap("TEST_TABLE", tableBlobColumns);
        try (
                MockedStatic<TableMetaDataLoader> tableLoaderMocked = mockStatic(TableMetaDataLoader.class);
                MockedStatic<FirebirdNonFixedLengthColumnSizeRegistry> sizeRegistryMocked = mockStatic(FirebirdNonFixedLengthColumnSizeRegistry.class);
                MockedStatic<FirebirdBlobInfoRegistry> blobRegistryMocked = mockStatic(FirebirdBlobInfoRegistry.class);
                MockedConstruction<FirebirdNonFixedLengthColumnSizeLoader> columnSizeLoaderMocked =
                        mockConstruction(FirebirdNonFixedLengthColumnSizeLoader.class, (mock, context) -> {
                            when(mock.load()).thenReturn(allSizes);
                            when(mock.getNumericColumns()).thenReturn(Collections.singletonMap("TEST_TABLE", numericColumns));
                        });
                MockedConstruction<FirebirdBlobColumnLoader> blobColumnLoaderMocked =
                        mockConstruction(FirebirdBlobColumnLoader.class, (mock, context) -> when(mock.load()).thenReturn(allBlobColumns))) {
            tableLoaderMocked.when(() -> TableMetaDataLoader.loadNormalized(dataSource, "TEST_TABLE", databaseType)).thenReturn(Optional.of(tableMetaData));
            Collection<SchemaMetaData> actual = dialectMetaDataLoader.load(material);
            assertThat(actual.size(), is(1));
            SchemaMetaData schema = actual.iterator().next();
            assertThat(schema.getName(), is("schema"));
            assertThat(schema.getTables(), contains(tableMetaData));
            sizeRegistryMocked.verify(() -> FirebirdNonFixedLengthColumnSizeRegistry.refreshTable("schema", "TEST_TABLE", tableSizes));
            sizeRegistryMocked.verify(() -> FirebirdNonFixedLengthColumnSizeRegistry.refreshNumericColumns("schema", "TEST_TABLE", numericColumns));
            blobRegistryMocked.verify(() -> FirebirdBlobInfoRegistry.refreshTable("schema", "TEST_TABLE", tableBlobColumns));
            verify(columnSizeLoaderMocked.constructed().get(0)).load();
            verify(blobColumnLoaderMocked.constructed().get(0)).load();
        }
    }
    
    @Test
    void assertLoadNumericColumns() throws SQLException {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        ResultSet columns = mock(ResultSet.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.getColumns(null, null, "FOO_NUMBERS", "%")).thenReturn(columns);
        when(columns.next()).thenReturn(true, true, false);
        when(columns.getString("TABLE_NAME")).thenReturn("FOO_NUMBERS");
        when(columns.getInt("DATA_TYPE")).thenReturn(Types.NUMERIC, Types.DECIMAL);
        when(columns.getString("COLUMN_NAME")).thenReturn("FOO_NUM", "FOO_DEC");
        when(columns.getInt("COLUMN_SIZE")).thenReturn(4, 18);
        when(columns.getInt("DECIMAL_DIGITS")).thenReturn(2, 0);
        MetaDataLoaderMaterial material = new MetaDataLoaderMaterial(Collections.singleton("FOO_NUMBERS"), "logic_ds", dataSource, databaseType, "schema");
        try (
                MockedStatic<TableMetaDataLoader> tableLoaderMocked = mockStatic(TableMetaDataLoader.class);
                MockedConstruction<FirebirdBlobColumnLoader> ignored = mockConstruction(FirebirdBlobColumnLoader.class)) {
            dialectMetaDataLoader.load(material);
            tableLoaderMocked.verify(() -> TableMetaDataLoader.loadNormalized(dataSource, "FOO_NUMBERS", databaseType));
            NumericColumn actualNumber = FirebirdNonFixedLengthColumnSizeRegistry.findNumericColumn("schema", "FOO_NUMBERS", "FOO_NUM").get();
            NumericColumn actualDecimal = FirebirdNonFixedLengthColumnSizeRegistry.findNumericColumn("schema", "FOO_NUMBERS", "FOO_DEC").get();
            assertThat(actualNumber.getPrecision(), is(4));
            assertThat(actualNumber.getScale(), is(2));
            assertThat(actualDecimal.getPrecision(), is(18));
            assertThat(actualDecimal.getScale(), is(0));
            assertFalse(FirebirdNonFixedLengthColumnSizeRegistry.findColumnSize("schema", "FOO_NUMBERS", "FOO_NUM").isPresent());
        } finally {
            FirebirdNonFixedLengthColumnSizeRegistry.refreshNumericColumns("schema", "FOO_NUMBERS", Collections.emptyMap());
        }
    }
}
