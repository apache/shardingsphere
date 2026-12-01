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

package org.apache.shardingsphere.proxy.backend.mysql.response.header.query;

import org.apache.shardingsphere.database.connector.core.spi.DatabaseTypedSPILoader;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.connector.core.type.DatabaseTypeFactory;
import org.apache.shardingsphere.database.protocol.mysql.constant.MySQLBinaryColumnType;
import org.apache.shardingsphere.driver.jdbc.core.resultset.ShardingSphereResultSetMetaData;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.QueryResult;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereColumn;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereIndex;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.mode.manager.ContextManager;
import org.apache.shardingsphere.proxy.backend.context.ProxyContext;
import org.apache.shardingsphere.proxy.backend.mysql.connector.jdbc.MySQLYearQueryResult;
import org.apache.shardingsphere.proxy.backend.response.header.query.QueryHeader;
import org.apache.shardingsphere.proxy.backend.response.header.query.QueryHeaderBuilder;
import org.apache.shardingsphere.sqlfederation.rule.SQLFederationRule;
import org.apache.shardingsphere.test.infra.framework.extension.mock.AutoMockExtension;
import org.apache.shardingsphere.test.infra.framework.extension.mock.StaticMockSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Arrays;
import java.util.Collections;
import java.util.Optional;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(AutoMockExtension.class)
@StaticMockSettings({ProxyContext.class, DatabaseTypeFactory.class})
class MySQLQueryHeaderBuilderTest {
    
    private final QueryHeaderBuilder queryHeaderBuilder = DatabaseTypedSPILoader.getService(QueryHeaderBuilder.class, TypedSPILoader.getService(DatabaseType.class, "MySQL"));
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("timePrecisionArguments")
    void assertBuildWithTimePrecision(final String name, final int columnType, final int columnLength, final int decimals, final int expected) throws SQLException {
        ShardingSphereResultSetMetaData metaData = mock(ShardingSphereResultSetMetaData.class);
        when(metaData.getColumnType(1)).thenReturn(columnType);
        when(metaData.getColumnDisplaySize(1)).thenReturn(columnLength);
        when(metaData.getScale(1)).thenReturn(decimals);
        assertThat(queryHeaderBuilder.build(metaData, null, "foo_time", "foo_time", 1).getDecimals(), is(expected));
    }
    
    private static Stream<Arguments> timePrecisionArguments() {
        return Stream.of(
                Arguments.of("whole-second", Types.TIME, 10, 0, 0),
                Arguments.of("milliseconds", Types.TIME, 14, 0, 3),
                Arguments.of("microseconds", Types.TIME, 17, 0, 6),
                Arguments.of("explicit-scale", Types.TIME, 17, 3, 3),
                Arguments.of("unknown-width", Types.TIME, 0, 0, 0),
                Arguments.of("excessive-width", Types.TIME, 18, 0, 0),
                Arguments.of("non-time", Types.INTEGER, 14, 0, 0));
    }
    
    @Test
    void assertBuild() throws SQLException {
        ShardingSphereResultSetMetaData resultSetMetaData = createResultSetMetaData();
        when(resultSetMetaData.getColumnLabel(1)).thenReturn("order_id");
        QueryHeader actual = new MySQLQueryHeaderBuilder().build(resultSetMetaData, createDatabase(), resultSetMetaData.getColumnName(1), resultSetMetaData.getColumnLabel(1), 1);
        assertThat(actual.getSchema(), is("foo_db"));
        assertThat(actual.getTable(), is("t_logic_order"));
        assertThat(actual.getColumnLabel(), is("order_id"));
        assertThat(actual.getColumnName(), is("order_id"));
        assertThat(actual.getColumnLength(), is(1));
        assertThat(actual.getColumnType(), is(Types.INTEGER));
        assertThat(actual.getDecimals(), is(1));
        assertTrue(actual.isSigned());
        assertTrue(actual.isPrimaryKey());
        assertTrue(actual.isNotNull());
        assertTrue(actual.isAutoIncrement());
    }
    
    private ShardingSphereResultSetMetaData createResultSetMetaData() throws SQLException {
        return createResultSetMetaData("t_logic_order", 1);
    }
    
    private ShardingSphereResultSetMetaData createResultSetMetaData(final String tableName, final int columnIndex) throws SQLException {
        ShardingSphereResultSetMetaData result = mock(ShardingSphereResultSetMetaData.class);
        when(result.getTableName(columnIndex)).thenReturn(tableName);
        when(result.getColumnName(columnIndex)).thenReturn(1 == columnIndex ? "order_id" : "expr");
        when(result.getColumnType(columnIndex)).thenReturn(Types.INTEGER);
        when(result.isSigned(columnIndex)).thenReturn(true);
        when(result.isAutoIncrement(columnIndex)).thenReturn(true);
        when(result.getColumnDisplaySize(columnIndex)).thenReturn(1);
        when(result.getScale(columnIndex)).thenReturn(1);
        when(result.isNullable(columnIndex)).thenReturn(ResultSetMetaData.columnNoNulls);
        return result;
    }
    
    private ShardingSphereDatabase createDatabase() {
        ShardingSphereDatabase result = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        ShardingSphereColumn column = new ShardingSphereColumn("order_id", Types.INTEGER, true, false, false, true, false, false);
        ShardingSphereSchema schema = mock(ShardingSphereSchema.class);
        when(schema.getTable("t_logic_order")).thenReturn(new ShardingSphereTable(
                "t_logic_order", Collections.singleton(column), Collections.singleton(new ShardingSphereIndex("order_id", Collections.emptyList(), false)), Collections.emptyList()));
        when(result.getSchema("foo_db")).thenReturn(schema);
        when(result.getName()).thenReturn("foo_db");
        return result;
    }
    
    @Test
    void assertBuildWithoutPrimaryKeyColumn() throws SQLException {
        ShardingSphereResultSetMetaData resultSetMetaData = createResultSetMetaData("t_logic_order", 2);
        assertFalse(new MySQLQueryHeaderBuilder().build(resultSetMetaData, createDatabase(), resultSetMetaData.getColumnName(2), resultSetMetaData.getColumnLabel(2), 2).isPrimaryKey());
    }
    
    @Test
    void assertBuildWithAliasColumnAndOriginalPrimaryKey() throws SQLException {
        ShardingSphereResultSetMetaData resultSetMetaData = createResultSetMetaData();
        QueryHeader actual = new MySQLQueryHeaderBuilder().build(resultSetMetaData, createDatabase(), "order_id_alias", "order_id_alias", 1);
        assertTrue(actual.isPrimaryKey());
    }
    
    @Test
    void assertBuildWithNullDatabase() throws SQLException {
        ShardingSphereResultSetMetaData resultSetMetaData = createActualResultSetMetaData("t_order");
        QueryHeader actual = new MySQLQueryHeaderBuilder().build(resultSetMetaData, null, resultSetMetaData.getColumnName(1), resultSetMetaData.getColumnLabel(1), 1);
        assertFalse(actual.isPrimaryKey());
        assertThat(actual.getTable(), is("t_order"));
    }
    
    private ShardingSphereResultSetMetaData createActualResultSetMetaData(final String tableName) throws SQLException {
        ResultSetMetaData result = mock(ResultSetMetaData.class);
        when(result.getTableName(1)).thenReturn(tableName);
        when(result.getColumnLabel(1)).thenReturn("order_id");
        when(result.getColumnName(1)).thenReturn("order_id");
        when(result.getColumnType(1)).thenReturn(Types.INTEGER);
        when(result.isSigned(1)).thenReturn(true);
        when(result.isAutoIncrement(1)).thenReturn(true);
        when(result.getColumnDisplaySize(1)).thenReturn(1);
        when(result.getScale(1)).thenReturn(1);
        when(result.isNullable(1)).thenReturn(ResultSetMetaData.columnNoNulls);
        return new ShardingSphereResultSetMetaData(result, null, null);
    }
    
    @Test
    void assertBuildWithNullSchema() throws SQLException {
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        ShardingSphereResultSetMetaData resultSetMetaData = createResultSetMetaData("t_order", 1);
        QueryHeader actual = new MySQLQueryHeaderBuilder().build(resultSetMetaData, database, resultSetMetaData.getColumnName(1), resultSetMetaData.getColumnLabel(1), 1);
        assertFalse(actual.isPrimaryKey());
        assertThat(actual.getTable(), is("t_order"));
    }
    
    @Test
    void assertBuildWithoutDataNodeContainedRule() throws SQLException {
        ShardingSphereResultSetMetaData resultSetMetaData = createResultSetMetaData();
        QueryHeader actual = new MySQLQueryHeaderBuilder().build(
                resultSetMetaData, mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS), resultSetMetaData.getColumnName(1), resultSetMetaData.getColumnLabel(1), 1);
        assertFalse(actual.isPrimaryKey());
        assertThat(actual.getTable(), is(actual.getTable()));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("nativeTypeArguments")
    void assertAppendProtocolAttributesWithNativeType(final String name, final int jdbcType, final String typeName, final DatabaseType storageType,
                                                      final boolean expectedDatetime) throws SQLException {
        mockFederationRule();
        QueryHeader actual = new QueryHeader("foo_db", "foo_table", "foo_column", "foo_column", jdbcType, typeName, 26, 6, true, false, false, false);
        ResultSet resultSet = mock(ResultSet.class, RETURNS_DEEP_STUBS);
        when(DatabaseTypeFactory.get(resultSet.getStatement().getConnection().getMetaData())).thenReturn(storageType);
        queryHeaderBuilder.appendProtocolAttributes(Collections.singleton(actual), resultSet);
        assertThat(actual.getProtocolAttributes(), is(expectedDatetime ? Collections.singletonMap(MySQLQueryHeaderBuilder.COLUMN_TYPE, MySQLBinaryColumnType.DATETIME) : Collections.emptyMap()));
    }
    
    private SQLFederationRule mockFederationRule() {
        ContextManager contextManager = mock(ContextManager.class, RETURNS_DEEP_STUBS);
        when(ProxyContext.getInstance().getContextManager()).thenReturn(contextManager);
        SQLFederationRule result = mock(SQLFederationRule.class);
        RuleMetaData ruleMetaData = contextManager.getMetaDataContexts().getMetaData().getGlobalRuleMetaData();
        doReturn(result).when(ruleMetaData).getSingleRule(SQLFederationRule.class);
        return result;
    }
    
    private static Stream<Arguments> nativeTypeArguments() {
        DatabaseType sqlserver = mock(DatabaseType.class);
        when(sqlserver.getType()).thenReturn("SQLServer");
        DatabaseType mysql = TypedSPILoader.getService(DatabaseType.class, "MySQL");
        DatabaseType h2 = TypedSPILoader.getService(DatabaseType.class, "H2");
        return Stream.of(
                Arguments.of("mysql-datetime", Types.TIMESTAMP, "DATETIME", mysql, true),
                Arguments.of("sqlserver-datetime", Types.TIMESTAMP, "DATETIME", sqlserver, false),
                Arguments.of("mysql-trunk-only-datetime", Types.TIMESTAMP, "DATETIME", h2, false));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("nonDatetimeArguments")
    void assertAppendProtocolAttributesWithoutDatetime(final String name, final int jdbcType, final String typeName, final boolean federationEnabled) throws SQLException {
        SQLFederationRule federationRule = mockFederationRule();
        when(federationRule.isSqlFederationEnabled()).thenReturn(federationEnabled);
        QueryHeader actual = new QueryHeader("foo_db", "foo_table", "foo_column", "foo_column", jdbcType, typeName, 26, 6, true, false, false, false);
        ResultSet resultSet = mock(ResultSet.class);
        queryHeaderBuilder.appendProtocolAttributes(Collections.singleton(actual), resultSet);
        assertTrue(actual.getProtocolAttributes().isEmpty());
        verifyNoInteractions(resultSet);
    }
    
    private static Stream<Arguments> nonDatetimeArguments() {
        return Stream.of(
                Arguments.of("non-temporal", Types.INTEGER, "INTEGER", false),
                Arguments.of("timestamp", Types.TIMESTAMP, "TIMESTAMP", false),
                Arguments.of("missing-type-name", Types.TIMESTAMP, "", false),
                Arguments.of("unselected-year-date", Types.DATE, "YEAR", false),
                Arguments.of("unselected-year-smallint", Types.SMALLINT, "YEAR", false),
                Arguments.of("federation-year-date", Types.DATE, "YEAR", true),
                Arguments.of("federation-year-smallint", Types.SMALLINT, "YEAR", true));
    }
    
    @Test
    void assertAppendProtocolAttributesWithMultipleDatetimeColumns() throws SQLException {
        mockFederationRule();
        QueryHeader first = new QueryHeader("foo_db", "foo_table", "foo_first", "foo_first", Types.TIMESTAMP, "DATETIME", 26, 6, true, false, false, false);
        QueryHeader second = new QueryHeader("foo_db", "foo_table", "foo_second", "foo_second", Types.TIMESTAMP, "datetime", 26, 6, true, false, false, false);
        ResultSet resultSet = mock(ResultSet.class, RETURNS_DEEP_STUBS);
        when(DatabaseTypeFactory.get(resultSet.getStatement().getConnection().getMetaData())).thenReturn(TypedSPILoader.getService(DatabaseType.class, "MySQL"));
        clearInvocations(resultSet.getStatement().getConnection());
        queryHeaderBuilder.appendProtocolAttributes(Arrays.asList(first, second), resultSet);
        assertThat(first.getProtocolAttributes(), is(Collections.singletonMap(MySQLQueryHeaderBuilder.COLUMN_TYPE, MySQLBinaryColumnType.DATETIME)));
        assertThat(second.getProtocolAttributes(), is(Collections.singletonMap(MySQLQueryHeaderBuilder.COLUMN_TYPE, MySQLBinaryColumnType.DATETIME)));
        verify(resultSet.getStatement().getConnection()).getMetaData();
    }
    
    @Test
    void assertAppendQueryResultProtocolAttributesWithMixedNativeColumns() throws SQLException {
        mockFederationRule();
        QueryHeader first = new QueryHeader("foo_db", "foo_table", "foo_year", "foo_year", Types.DATE, "YEAR", 4, 0, false, false, false, false);
        QueryHeader second = new QueryHeader("foo_db", "foo_table", "foo_datetime", "foo_datetime", Types.TIMESTAMP, "DATETIME", 26, 6, true, false, false, false);
        ResultSet resultSet = mock(ResultSet.class, RETURNS_DEEP_STUBS);
        when(DatabaseTypeFactory.get(resultSet.getStatement().getConnection().getMetaData())).thenReturn(TypedSPILoader.getService(DatabaseType.class, "MySQL"));
        clearInvocations(resultSet.getStatement().getConnection());
        MySQLYearQueryResult queryResult = mock(MySQLYearQueryResult.class);
        when(queryResult.getJDBCResultSet()).thenReturn(Optional.of(resultSet));
        when(queryResult.isYearColumn(1)).thenReturn(true);
        queryHeaderBuilder.appendQueryResultProtocolAttributes(Arrays.asList(first, second), queryResult);
        assertThat(first.getProtocolAttributes(), is(Collections.singletonMap(MySQLQueryHeaderBuilder.COLUMN_TYPE, MySQLBinaryColumnType.YEAR)));
        assertThat(second.getProtocolAttributes(), is(Collections.singletonMap(MySQLQueryHeaderBuilder.COLUMN_TYPE, MySQLBinaryColumnType.DATETIME)));
        verify(resultSet.getStatement().getConnection()).getMetaData();
    }
    
    @Test
    void assertAppendProtocolAttributesWithFederationEnabled() throws SQLException {
        SQLFederationRule federationRule = mockFederationRule();
        QueryHeader actual = new QueryHeader("foo_db", "foo_table", "foo_datetime", "foo_datetime", Types.TIMESTAMP, "DATETIME", 26, 6, true, false, false, false);
        when(federationRule.isSqlFederationEnabled()).thenReturn(true);
        ResultSet resultSet = mock(ResultSet.class);
        queryHeaderBuilder.appendProtocolAttributes(Collections.singleton(actual), resultSet);
        assertTrue(actual.getProtocolAttributes().isEmpty());
        verifyNoInteractions(resultSet);
    }
    
    @ParameterizedTest(name = "{0}, federation enabled: {1}")
    @MethodSource("selectedYearArguments")
    void assertAppendQueryResultProtocolAttributesWithSelectedYear(final int jdbcType, final boolean federationEnabled) throws SQLException {
        SQLFederationRule federationRule = mockFederationRule();
        when(federationRule.isSqlFederationEnabled()).thenReturn(federationEnabled);
        QueryHeader actual = new QueryHeader("foo_db", "foo_table", "foo_year", "foo_year", jdbcType, "YEAR", 4, 0, false, false, false, false);
        actual.getProtocolAttributes().put("existing", "retained");
        MySQLYearQueryResult queryResult = mock(MySQLYearQueryResult.class);
        ResultSet resultSet = mock(ResultSet.class);
        when(queryResult.getJDBCResultSet()).thenReturn(Optional.of(resultSet));
        when(queryResult.isYearColumn(1)).thenReturn(true);
        queryHeaderBuilder.appendQueryResultProtocolAttributes(Collections.singleton(actual), queryResult);
        assertThat(actual.getColumnType(), is(jdbcType));
        assertThat(actual.getProtocolAttributes().size(), is(2));
        assertThat(actual.getProtocolAttributes().get("existing"), is("retained"));
        assertThat(actual.getProtocolAttributes().get(MySQLQueryHeaderBuilder.COLUMN_TYPE), is(MySQLBinaryColumnType.YEAR));
        verifyNoInteractions(resultSet);
    }
    
    private static Stream<Arguments> selectedYearArguments() {
        return Stream.of(Arguments.of(Types.DATE, true), Arguments.of(Types.DATE, false), Arguments.of(Types.SMALLINT, false));
    }
    
    @Test
    void assertAppendQueryResultProtocolAttributesWithUnadaptedYear() throws SQLException {
        QueryHeader actual = new QueryHeader("foo_db", "foo_table", "foo_year", "foo_year", Types.INTEGER, "YEAR", 4, 0, false, false, false, false);
        queryHeaderBuilder.appendQueryResultProtocolAttributes(Collections.singleton(actual), mock(QueryResult.class));
        assertTrue(actual.getProtocolAttributes().isEmpty());
    }
}
