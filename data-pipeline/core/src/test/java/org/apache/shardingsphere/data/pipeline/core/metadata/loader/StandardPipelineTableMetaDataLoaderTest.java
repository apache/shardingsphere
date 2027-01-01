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

import org.apache.shardingsphere.data.pipeline.core.datasource.PipelineDataSource;
import org.apache.shardingsphere.data.pipeline.core.metadata.model.PipelineIndexMetaData;
import org.apache.shardingsphere.data.pipeline.core.metadata.model.PipelineTableMetaData;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StandardPipelineTableMetaDataLoaderTest {
    
    @Test
    void assertGetTableMetaDataWithActualIdentifiers() throws SQLException {
        DatabaseMetaData databaseMetaData = mock(DatabaseMetaData.class);
        ResultSet tables = mockTablesResultSet();
        ResultSet primaryKeys = mock(ResultSet.class);
        ResultSet indexes = mock(ResultSet.class);
        ResultSet columns = mockColumnsResultSet("TEST", "T_USER", "USER_ID");
        when(databaseMetaData.getTables("foo_db", "TEST", "T_USER", null)).thenReturn(tables);
        when(databaseMetaData.getPrimaryKeys("foo_db", "TEST", "T_USER")).thenReturn(primaryKeys);
        when(databaseMetaData.getIndexInfo("foo_db", "TEST", "T_USER", true, true)).thenReturn(indexes);
        when(databaseMetaData.getColumns("foo_db", "TEST", "T_USER", "%")).thenReturn(columns);
        PipelineTableMetaData actual = new StandardPipelineTableMetaDataLoader(createPipelineDataSource(databaseMetaData)).getTableMetaData("TEST", "T_USER");
        assertThat(actual.getColumnNames().get(0), is("USER_ID"));
        verify(databaseMetaData).getTables("foo_db", "TEST", "T_USER", null);
    }
    
    @Test
    void assertGetTableMetaDataWithCaseDistinctKeyColumns() throws SQLException {
        DatabaseMetaData databaseMetaData = mock(DatabaseMetaData.class, RETURNS_DEEP_STUBS);
        ResultSet tables = mockTablesResultSet("t_order");
        when(databaseMetaData.getTables("foo_db", "public", "t_order", null)).thenReturn(tables);
        ResultSet primaryKeys = databaseMetaData.getPrimaryKeys("foo_db", "public", "t_order");
        when(primaryKeys.next()).thenReturn(true, true, false);
        when(primaryKeys.getString("COLUMN_NAME")).thenReturn("id", "Amount");
        when(primaryKeys.getShort("KEY_SEQ")).thenReturn((short) 2, (short) 1);
        ResultSet indexes = databaseMetaData.getIndexInfo("foo_db", "public", "t_order", true, true);
        when(indexes.next()).thenReturn(true, true, true, false);
        when(indexes.getString("INDEX_NAME")).thenReturn("t_order_idx", "t_order_idx", "T_ORDER_IDX");
        when(indexes.getString("COLUMN_NAME")).thenReturn("id", "Amount", "id");
        when(indexes.getShort("ORDINAL_POSITION")).thenReturn((short) 2, (short) 1, (short) 1);
        ResultSet columns = databaseMetaData.getColumns("foo_db", "public", "t_order", "%");
        when(columns.next()).thenReturn(true, true, true, true, false);
        when(columns.getString("TABLE_SCHEM")).thenReturn("public");
        when(columns.getString("TABLE_NAME")).thenReturn("t_order");
        when(columns.getString("COLUMN_NAME")).thenReturn("id", "amount", "Amount", "amount");
        when(columns.getInt("ORDINAL_POSITION")).thenReturn(1, 2, 3, 4);
        PipelineTableMetaData actual = new StandardPipelineTableMetaDataLoader(createPipelineDataSource(databaseMetaData)).getTableMetaData("public", "t_order");
        assertThat(actual.getColumnNames(), is(Arrays.asList("id", "amount", "Amount")));
        assertThat(actual.getColumnMetaData("AMOUNT").getName(), is("amount"));
        assertThat(actual.getPrimaryKeyColumns(), is(Arrays.asList("Amount", "id")));
        assertThat(actual.getUniqueIndexes().size(), is(2));
        Iterator<PipelineIndexMetaData> actualIndexes = actual.getUniqueIndexes().iterator();
        PipelineIndexMetaData actualPrimaryKey = actualIndexes.next();
        assertThat(actualPrimaryKey.getName(), is("t_order_idx"));
        assertTrue(actualPrimaryKey.isPrimaryKey());
        PipelineIndexMetaData actualUniqueIndex = actualIndexes.next();
        assertThat(actualUniqueIndex.getName(), is("T_ORDER_IDX"));
        assertFalse(actualUniqueIndex.isPrimaryKey());
        assertThat(actualUniqueIndex.getColumns().size(), is(1));
        assertThat(actualUniqueIndex.getColumns().get(0).getName(), is("id"));
        assertFalse(actual.getColumnMetaData("amount").isPrimaryKey());
        assertFalse(actual.getColumnMetaData("amount").isUniqueKey());
        assertTrue(actual.getColumnMetaData("Amount").isPrimaryKey());
        assertTrue(actual.getColumnMetaData("Amount").isUniqueKey());
    }
    
    @ParameterizedTest(name = "{0} also matches {1}.{2}")
    @CsvSource({"t_order,foo_db,tzorder", "t_order,foozdb,t_order", "t%order,foo_db,t123order"})
    void assertGetTableMetaDataWithMatchingJdbcPatterns(final String tableName, final String otherSchemaName, final String otherTableName) throws SQLException {
        DatabaseMetaData databaseMetaData = mock(DatabaseMetaData.class, RETURNS_DEEP_STUBS);
        ResultSet tables = mockTablesResultSet(tableName);
        when(databaseMetaData.getTables("foo_db", "foo_db", tableName, null)).thenReturn(tables);
        ResultSet columns = databaseMetaData.getColumns("foo_db", "foo_db", tableName, "%");
        when(columns.next()).thenReturn(true, true, false);
        when(columns.getString("TABLE_NAME")).thenReturn(tableName, otherTableName);
        when(columns.getString("TABLE_SCHEM")).thenReturn("foo_db", otherSchemaName);
        when(columns.getString("COLUMN_NAME")).thenReturn("amount", "Amount");
        PipelineTableMetaData actual = new StandardPipelineTableMetaDataLoader(createPipelineDataSource(databaseMetaData)).getTableMetaData("foo_db", tableName);
        assertThat(actual.getColumnNames(), is(Collections.singletonList("amount")));
    }
    
    @Test
    void assertGetTableMetaDataWithCaseDistinctTableNames() throws SQLException {
        DatabaseMetaData databaseMetaData = mock(DatabaseMetaData.class, RETURNS_DEEP_STUBS);
        ResultSet tables = databaseMetaData.getTables("foo_db", "public", "t_1", null);
        when(tables.next()).thenReturn(true, true, true, false);
        when(tables.getString("TABLE_NAME")).thenReturn("t_1", "ta1", "tA1");
        for (String each : Arrays.asList("t_1", "ta1", "tA1")) {
            ResultSet columns = mockColumnsResultSet("public", each, each + "_id");
            when(databaseMetaData.getColumns("foo_db", "public", each, "%")).thenReturn(columns);
        }
        StandardPipelineTableMetaDataLoader loader = new StandardPipelineTableMetaDataLoader(createPipelineDataSource(databaseMetaData));
        loader.getTableMetaData("public", "t_1");
        assertThat(loader.getTableMetaData("public", "ta1").getColumnNames(), is(Collections.singletonList("ta1_id")));
        assertThat(loader.getTableMetaData("public", "tA1").getColumnNames(), is(Collections.singletonList("tA1_id")));
    }
    
    @ParameterizedTest(name = "PostgreSQL, {0} then {1}")
    @CsvSource({"orders,Orders", "Orders,orders", "Orders,ORDERS"})
    void assertGetTableMetaDataWithSeparatelyLoadedCaseDistinctTables(final String firstTableName, final String secondTableName) throws SQLException {
        DatabaseMetaData databaseMetaData = mock(DatabaseMetaData.class);
        setUpTableMetaData(databaseMetaData, "public", firstTableName, "first_id");
        setUpTableMetaData(databaseMetaData, "public", secondTableName, "second_id");
        StandardPipelineTableMetaDataLoader loader = new StandardPipelineTableMetaDataLoader(createPipelineDataSource(databaseMetaData));
        assertThat(loader.getTableMetaData("public", firstTableName).getColumnNames(), is(Collections.singletonList("first_id")));
        assertThat(loader.getTableMetaData("public", secondTableName).getColumnNames(), is(Collections.singletonList("second_id")));
    }
    
    @Test
    void assertGetTableMetaDataWithQualifiedCacheIdentity() throws SQLException {
        DatabaseMetaData databaseMetaData = mock(DatabaseMetaData.class);
        setUpTableMetaData(databaseMetaData, "TEST", "T_USER", "UPPER_ID");
        setUpTableMetaData(databaseMetaData, "test", "T_USER", "LOWER_ID");
        StandardPipelineTableMetaDataLoader loader = new StandardPipelineTableMetaDataLoader(createPipelineDataSource(databaseMetaData));
        assertThat(loader.getTableMetaData("TEST", "T_USER").getColumnNames().get(0), is("UPPER_ID"));
        assertThat(loader.getTableMetaData("test", "T_USER").getColumnNames().get(0), is("LOWER_ID"));
    }
    
    @ParameterizedTest(name = "lower_case_table_names={0}, {1} then {2}")
    @CsvSource({"1,T_USER,t_user", "2,T_USER,t_user", "2,t_user,T_USER"})
    void assertGetTableMetaDataWithCaseInsensitiveMySQLTableCacheIdentity(final int lowerCaseTableNames, final String tableName, final String lookupName) throws SQLException {
        DatabaseMetaData databaseMetaData = mock(DatabaseMetaData.class);
        setUpTableMetaData(databaseMetaData, null, tableName, "USER_ID");
        PipelineDataSource dataSource = createMySQLPipelineDataSource(databaseMetaData, lowerCaseTableNames);
        StandardPipelineTableMetaDataLoader loader = new StandardPipelineTableMetaDataLoader(dataSource);
        assertThat(loader.getTableMetaData(null, tableName).getColumnNames().get(0), is("USER_ID"));
        verify(dataSource.getConnection(), never()).prepareStatement("SELECT @@lower_case_table_names");
        assertThat(loader.getTableMetaData(null, lookupName).getColumnNames().get(0), is("USER_ID"));
        verify(dataSource.getConnection()).prepareStatement("SELECT @@lower_case_table_names");
        verify(databaseMetaData).getTables("foo_db", null, tableName, null);
    }
    
    @Test
    void assertGetTableMetaDataWithCaseSensitiveMySQLTableCacheIdentity() throws SQLException {
        DatabaseMetaData databaseMetaData = mock(DatabaseMetaData.class);
        setUpTableMetaData(databaseMetaData, null, "T_USER", "USER_ID");
        StandardPipelineTableMetaDataLoader loader = new StandardPipelineTableMetaDataLoader(createMySQLPipelineDataSource(databaseMetaData, 0));
        assertThat(loader.getTableMetaData(null, "T_USER").getColumnNames().get(0), is("USER_ID"));
        ResultSet tables = mock(ResultSet.class);
        when(databaseMetaData.getTables("foo_db", null, "t_user", null)).thenReturn(tables);
        assertNull(loader.getTableMetaData(null, "t_user"));
        verify(databaseMetaData).getTables("foo_db", null, "t_user", null);
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("getMySQLCasePolicyFallbackArguments")
    void assertGetTableMetaDataWithMySQLCasePolicyFallback(final String name, final Integer lowerCaseTableNames, final boolean queryFailed) throws SQLException {
        DatabaseMetaData databaseMetaData = mock(DatabaseMetaData.class);
        setUpTableMetaData(databaseMetaData, null, "T_USER", "USER_ID");
        StandardPipelineTableMetaDataLoader loader = new StandardPipelineTableMetaDataLoader(createMySQLPipelineDataSource(databaseMetaData, lowerCaseTableNames, queryFailed));
        assertThat(name, loader.getTableMetaData(null, "T_USER").getColumnNames().get(0), is("USER_ID"));
        assertThat(name, loader.getTableMetaData(null, "t_user").getColumnNames().get(0), is("USER_ID"));
        verify(databaseMetaData).getTables("foo_db", null, "T_USER", null);
    }
    
    private PipelineDataSource createPipelineDataSource(final DatabaseMetaData databaseMetaData) throws SQLException {
        return createPipelineDataSource(databaseMetaData, TypedSPILoader.getService(DatabaseType.class, "PostgreSQL"));
    }
    
    private PipelineDataSource createPipelineDataSource(final DatabaseMetaData databaseMetaData, final DatabaseType databaseType) throws SQLException {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getCatalog()).thenReturn("foo_db");
        when(connection.getMetaData()).thenReturn(databaseMetaData);
        return createPipelineDataSource(dataSource, databaseType);
    }
    
    private PipelineDataSource createPipelineDataSource(final DataSource dataSource, final DatabaseType databaseType) {
        return new PipelineDataSource(dataSource, databaseType);
    }
    
    private PipelineDataSource createMySQLPipelineDataSource(final DatabaseMetaData databaseMetaData, final int lowerCaseTableNames) throws SQLException {
        return createMySQLPipelineDataSource(databaseMetaData, lowerCaseTableNames, false);
    }
    
    private PipelineDataSource createMySQLPipelineDataSource(final DatabaseMetaData databaseMetaData, final Integer lowerCaseTableNames, final boolean queryFailed) throws SQLException {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        when(dataSource.getConnection()).thenReturn(connection);
        if (queryFailed) {
            when(connection.prepareStatement("SELECT @@lower_case_table_names")).thenThrow(new SQLException("Query failed"));
        } else {
            setUpMySQLCasePolicyResult(connection, lowerCaseTableNames);
        }
        when(connection.getCatalog()).thenReturn("foo_db");
        when(connection.getMetaData()).thenReturn(databaseMetaData);
        return createPipelineDataSource(dataSource, TypedSPILoader.getService(DatabaseType.class, "MySQL"));
    }
    
    private void setUpMySQLCasePolicyResult(final Connection connection, final Integer lowerCaseTableNames) throws SQLException {
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        ResultSet resultSet = mock(ResultSet.class);
        when(connection.prepareStatement("SELECT @@lower_case_table_names")).thenReturn(preparedStatement);
        when(preparedStatement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(null != lowerCaseTableNames);
        if (null != lowerCaseTableNames) {
            when(resultSet.getInt(1)).thenReturn(lowerCaseTableNames);
        }
    }
    
    private static Stream<Arguments> getMySQLCasePolicyFallbackArguments() {
        return Stream.of(Arguments.of("no_result_row", null, false), Arguments.of("sql_exception", null, true), Arguments.of("unexpected_config", 3, false));
    }
    
    private void setUpTableMetaData(final DatabaseMetaData databaseMetaData, final String schemaName, final String tableName, final String columnName) throws SQLException {
        ResultSet tables = mockTablesResultSet(tableName);
        ResultSet primaryKeys = mock(ResultSet.class);
        ResultSet indexes = mock(ResultSet.class);
        ResultSet columns = mockColumnsResultSet(schemaName, tableName, columnName);
        when(databaseMetaData.getTables("foo_db", schemaName, tableName, null)).thenReturn(tables);
        when(databaseMetaData.getPrimaryKeys("foo_db", schemaName, tableName)).thenReturn(primaryKeys);
        when(databaseMetaData.getIndexInfo("foo_db", schemaName, tableName, true, true)).thenReturn(indexes);
        when(databaseMetaData.getColumns("foo_db", schemaName, tableName, "%")).thenReturn(columns);
    }
    
    private ResultSet mockTablesResultSet() throws SQLException {
        return mockTablesResultSet("T_USER");
    }
    
    private ResultSet mockTablesResultSet(final String tableName) throws SQLException {
        ResultSet result = mock(ResultSet.class);
        when(result.next()).thenReturn(true, false);
        when(result.getString("TABLE_NAME")).thenReturn(tableName);
        return result;
    }
    
    private ResultSet mockColumnsResultSet(@Nullable final String schemaName, final String tableName, final String columnName) throws SQLException {
        ResultSet result = mock(ResultSet.class);
        when(result.next()).thenReturn(true, false);
        when(result.getString("TABLE_NAME")).thenReturn(tableName);
        if (null != schemaName) {
            when(result.getString("TABLE_SCHEM")).thenReturn(schemaName);
        }
        when(result.getInt("ORDINAL_POSITION")).thenReturn(1);
        when(result.getString("COLUMN_NAME")).thenReturn(columnName);
        when(result.getInt("DATA_TYPE")).thenReturn(Types.BIGINT);
        when(result.getString("TYPE_NAME")).thenReturn("int8");
        when(result.getString("IS_NULLABLE")).thenReturn("NO");
        return result;
    }
}
