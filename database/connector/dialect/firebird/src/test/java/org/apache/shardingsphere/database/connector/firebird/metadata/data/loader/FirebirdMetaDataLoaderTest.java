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
import org.apache.shardingsphere.database.connector.firebird.metadata.data.FirebirdColumnScaleRegistry.FixedPoint;
import org.apache.shardingsphere.database.connector.firebird.metadata.data.FirebirdNonFixedLengthColumnSizeRegistry;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import javax.sql.DataSource;
import java.sql.Connection;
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
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
        Map<String, Integer> tableBlobColumns = Collections.singletonMap("BLOB_COL", 1);
        Map<String, Map<String, Integer>> allBlobColumns = Collections.singletonMap("TEST_TABLE", tableBlobColumns);
        try (
                MockedStatic<TableMetaDataLoader> tableLoaderMocked = mockStatic(TableMetaDataLoader.class);
                MockedStatic<FirebirdNonFixedLengthColumnSizeRegistry> sizeRegistryMocked = mockStatic(FirebirdNonFixedLengthColumnSizeRegistry.class);
                MockedStatic<FirebirdBlobInfoRegistry> blobRegistryMocked = mockStatic(FirebirdBlobInfoRegistry.class);
                MockedConstruction<FirebirdNonFixedLengthColumnSizeLoader> columnSizeLoaderMocked =
                        mockConstruction(FirebirdNonFixedLengthColumnSizeLoader.class, (mock, context) -> when(mock.load()).thenReturn(allSizes));
                MockedConstruction<FirebirdBlobColumnLoader> blobColumnLoaderMocked =
                        mockConstruction(FirebirdBlobColumnLoader.class, (mock, context) -> when(mock.load()).thenReturn(allBlobColumns))) {
            tableLoaderMocked.when(() -> TableMetaDataLoader.loadNormalized(dataSource, "TEST_TABLE", databaseType)).thenReturn(Optional.of(tableMetaData));
            Collection<SchemaMetaData> actual = dialectMetaDataLoader.load(material);
            assertThat(actual.size(), is(1));
            SchemaMetaData schema = actual.iterator().next();
            assertThat(schema.getName(), is("schema"));
            assertThat(schema.getTables(), contains(tableMetaData));
            sizeRegistryMocked.verify(() -> FirebirdNonFixedLengthColumnSizeRegistry.refreshTable("schema", "TEST_TABLE", tableSizes));
            blobRegistryMocked.verify(() -> FirebirdBlobInfoRegistry.refreshTable("schema", "TEST_TABLE", tableBlobColumns));
            verify(columnSizeLoaderMocked.constructed().get(0)).load();
            verify(blobColumnLoaderMocked.constructed().get(0)).load();
        }
    }
    
    @Test
    void assertLoadFixedPointColumns() throws SQLException {
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        ResultSet columns = connection.getMetaData().getColumns(null, null, "TEST_TABLE", "%");
        when(columns.next()).thenReturn(true, true, true, true, true, false);
        when(columns.getString("TABLE_NAME")).thenReturn("TESTXTABLE", "TEST_TABLE");
        when(columns.getInt("DATA_TYPE")).thenReturn(Types.INTEGER, Types.DECIMAL, Types.NUMERIC, Types.NUMERIC);
        when(columns.getString("COLUMN_NAME")).thenReturn("D", "d", "ID");
        when(columns.getInt("COLUMN_SIZE")).thenReturn(20, 4, 9);
        when(columns.getInt("DECIMAL_DIGITS")).thenReturn(4, 2, 0);
        Map<String, FixedPoint> actual = FirebirdMetaDataLoader.loadFixedPointColumns(connection, "TEST_TABLE");
        assertThat(actual.size(), is(3));
        assertThat(actual.get("D").getPrecision(), is(20));
        assertThat(actual.get("D").getScale(), is(4));
        assertThat(actual.get("d").getScale(), is(2));
        assertThat(actual.get("ID").getScale(), is(0));
        verify(columns, times(3)).getInt("DECIMAL_DIGITS");
        verify(columns).close();
        verify(connection, never()).close();
    }
}
