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

import com.google.common.collect.ImmutableMap;
import com.mysql.cj.conf.PropertyKey;
import com.mysql.cj.jdbc.JdbcConnection;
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

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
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
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("temporalPrecisionArguments")
    void assertAppendTemporalPrecision(final String name, final int columnLength, final int decimals, final int expected) {
        QueryHeader actual = new QueryHeader("foo_db", "foo_table", "foo_datetime", "foo_datetime", Types.TIMESTAMP, "DATETIME", columnLength, decimals, true, false, false, false);
        MySQLQueryHeaderBuilder.appendTemporalPrecision(actual);
        assertThat(actual.getProtocolAttributes().getOrDefault(MySQLQueryHeaderBuilder.DECIMALS, actual.getDecimals()), is(expected));
    }
    
    private static Stream<Arguments> temporalPrecisionArguments() {
        return Stream.of(
                Arguments.of("whole-second", 19, 0, 0),
                Arguments.of("one-fractional-digit", 21, 0, 1),
                Arguments.of("milliseconds", 23, 0, 3),
                Arguments.of("microseconds", 26, 0, 6),
                Arguments.of("explicit-scale", 26, 3, 3));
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
    @MethodSource("temporalStorageArguments")
    void assertAppendProtocolAttributesWithTemporalPrecision(final String name, final String typeName, final int columnLength, final int decimals,
                                                             final DatabaseType storageType, final Map<String, Object> expected) throws SQLException {
        mockFederationRule();
        QueryHeader actual = new QueryHeader("foo_db", "foo_table", "foo_temporal", "foo_temporal", Types.TIMESTAMP, typeName, columnLength, decimals, true, false, false, false);
        ResultSet resultSet = mock(ResultSet.class, RETURNS_DEEP_STUBS);
        when(DatabaseTypeFactory.get(resultSet.getStatement().getConnection().getMetaData())).thenReturn(storageType);
        queryHeaderBuilder.appendProtocolAttributes(Collections.singleton(actual), resultSet);
        assertThat(actual.getProtocolAttributes(), is(expected));
    }
    
    private SQLFederationRule mockFederationRule() {
        ContextManager contextManager = mock(ContextManager.class, RETURNS_DEEP_STUBS);
        when(ProxyContext.getInstance().getContextManager()).thenReturn(contextManager);
        SQLFederationRule result = mock(SQLFederationRule.class);
        RuleMetaData ruleMetaData = contextManager.getMetaDataContexts().getMetaData().getGlobalRuleMetaData();
        doReturn(result).when(ruleMetaData).getSingleRule(SQLFederationRule.class);
        return result;
    }
    
    private static Stream<Arguments> temporalStorageArguments() {
        DatabaseType mysql = TypedSPILoader.getService(DatabaseType.class, "MySQL");
        DatabaseType sqlserver = mock(DatabaseType.class);
        when(sqlserver.getType()).thenReturn("SQLServer");
        return Stream.of(
                Arguments.of("mysql-explicit-scale", "DATETIME", 26, 6, mysql, Collections.singletonMap(MySQLQueryHeaderBuilder.COLUMN_TYPE, MySQLBinaryColumnType.DATETIME)),
                Arguments.of("sqlserver-explicit-scale", "DATETIME", 26, 6, sqlserver, Collections.emptyMap()),
                Arguments.of("mysql-trunk-only-explicit-scale", "DATETIME", 26, 6, TypedSPILoader.getService(DatabaseType.class, "H2"), Collections.emptyMap()),
                Arguments.of("datetime-whole-second", "DATETIME", 19, 0, mysql, Collections.singletonMap(MySQLQueryHeaderBuilder.COLUMN_TYPE, MySQLBinaryColumnType.DATETIME)),
                Arguments.of("datetime-milliseconds", "DATETIME", 23, 0, mysql,
                        ImmutableMap.of(MySQLQueryHeaderBuilder.COLUMN_TYPE, MySQLBinaryColumnType.DATETIME, MySQLQueryHeaderBuilder.DECIMALS, 3)),
                Arguments.of("datetime-microseconds", "DATETIME", 26, 0, mysql,
                        ImmutableMap.of(MySQLQueryHeaderBuilder.COLUMN_TYPE, MySQLBinaryColumnType.DATETIME, MySQLQueryHeaderBuilder.DECIMALS, 6)),
                Arguments.of("timestamp-whole-second", "TIMESTAMP", 19, 0, mysql, Collections.emptyMap()),
                Arguments.of("timestamp-milliseconds", "TIMESTAMP", 23, 0, mysql, Collections.singletonMap(MySQLQueryHeaderBuilder.DECIMALS, 3)),
                Arguments.of("timestamp-microseconds", "TIMESTAMP", 26, 0, mysql, Collections.singletonMap(MySQLQueryHeaderBuilder.DECIMALS, 6)),
                Arguments.of("sqlserver-datetime", "DATETIME", 26, 0, sqlserver, Collections.emptyMap()),
                Arguments.of("sqlserver-timestamp", "TIMESTAMP", 26, 0, sqlserver, Collections.emptyMap()),
                Arguments.of("mysql-trunk-only", "TIMESTAMP", 26, 0, TypedSPILoader.getService(DatabaseType.class, "H2"), Collections.emptyMap()));
    }
    
    @Test
    void assertAppendProtocolAttributesWithoutTemporalColumns() throws SQLException {
        mockFederationRule();
        QueryHeader actualInteger = new QueryHeader("foo_db", "foo_table", "foo_int", "foo_int", Types.INTEGER, "INTEGER", 11, 0, true, false, false, false);
        QueryHeader actualUnknown = new QueryHeader("foo_db", "foo_table", "foo_unknown", "foo_unknown", Types.TIMESTAMP, "", 26, 0, true, false, false, false);
        ResultSet resultSet = mock(ResultSet.class);
        queryHeaderBuilder.appendProtocolAttributes(Arrays.asList(actualInteger, actualUnknown), resultSet);
        assertTrue(actualInteger.getProtocolAttributes().isEmpty());
        assertTrue(actualUnknown.getProtocolAttributes().isEmpty());
        verifyNoInteractions(resultSet);
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("nonDatetimeArguments")
    void assertAppendProtocolAttributesWithoutDatetime(final String name, final int jdbcType, final String typeName, final int decimals, final boolean federationEnabled) throws SQLException {
        SQLFederationRule federationRule = mockFederationRule();
        when(federationRule.isSqlFederationEnabled()).thenReturn(federationEnabled);
        QueryHeader actual = new QueryHeader("foo_db", "foo_table", "foo_column", "foo_column", jdbcType, typeName, 26, decimals, true, false, false, false);
        ResultSet resultSet = mock(ResultSet.class);
        queryHeaderBuilder.appendProtocolAttributes(Collections.singleton(actual), resultSet);
        assertTrue(actual.getProtocolAttributes().isEmpty());
        verifyNoInteractions(resultSet);
    }
    
    private static Stream<Arguments> nonDatetimeArguments() {
        return Stream.of(
                Arguments.of("non-temporal", Types.INTEGER, "INTEGER", 6, false),
                Arguments.of("missing-type-name", Types.TIMESTAMP, "", 0, false),
                Arguments.of("unselected-year-date", Types.DATE, "YEAR", 6, false),
                Arguments.of("unselected-year-smallint", Types.SMALLINT, "YEAR", 6, false),
                Arguments.of("federation-year-date", Types.DATE, "YEAR", 6, true),
                Arguments.of("federation-year-smallint", Types.SMALLINT, "YEAR", 6, true));
    }
    
    @ParameterizedTest(name = "{0}, federation enabled={1}")
    @MethodSource("timestampInstantArguments")
    void assertAppendTimestampInstant(final String connectionTimeZone, final boolean federationEnabled) throws SQLException {
        when(mockFederationRule().isSqlFederationEnabled()).thenReturn(federationEnabled);
        QueryHeader actualWholeSecond = new QueryHeader("foo_db", "foo_table", "ts", "ts", Types.TIMESTAMP, "TIMESTAMP", 19, 0, true, false, false, false);
        QueryHeader actualMicrosecond = new QueryHeader("foo_db", "foo_table", "ts6", "ts6", Types.TIMESTAMP, "timestamp", 26, 6, true, false, false, false);
        QueryHeader actualDatetime = new QueryHeader("foo_db", "foo_table", "dt", "dt", Types.TIMESTAMP, "DATETIME", 26, 6, true, false, false, false);
        QueryHeader actualInteger = new QueryHeader("foo_db", "foo_table", "n", "n", Types.INTEGER, "INT", 11, 0, true, false, false, false);
        ResultSet resultSet = mock(ResultSet.class, RETURNS_DEEP_STUBS);
        JdbcConnection connection = mock(JdbcConnection.class, RETURNS_DEEP_STUBS);
        when(resultSet.getStatement().getConnection()).thenReturn(connection);
        if (!federationEnabled) {
            when(DatabaseTypeFactory.get(connection.getMetaData())).thenReturn(TypedSPILoader.getService(DatabaseType.class, "MySQL"));
        }
        when(connection.isWrapperFor(JdbcConnection.class)).thenReturn(true);
        when(connection.unwrap(JdbcConnection.class)).thenReturn(connection);
        when(connection.getPropertySet().getBooleanProperty(PropertyKey.preserveInstants).getValue()).thenReturn(true);
        when(connection.getPropertySet().getStringProperty(PropertyKey.connectionTimeZone).getValue()).thenReturn(connectionTimeZone);
        queryHeaderBuilder.appendProtocolAttributes(Arrays.asList(actualDatetime, actualInteger, actualWholeSecond, actualMicrosecond), resultSet);
        assertThat(actualWholeSecond.getProtocolAttributes(), is(Collections.singletonMap(MySQLQueryHeaderBuilder.TIMESTAMP_INSTANT, true)));
        assertThat(actualMicrosecond.getProtocolAttributes(), is(Collections.singletonMap(MySQLQueryHeaderBuilder.TIMESTAMP_INSTANT, true)));
        assertThat(actualDatetime.getProtocolAttributes(),
                is(federationEnabled ? Collections.emptyMap() : Collections.singletonMap(MySQLQueryHeaderBuilder.COLUMN_TYPE, MySQLBinaryColumnType.DATETIME)));
        assertTrue(actualInteger.getProtocolAttributes().isEmpty());
        verify(connection).unwrap(JdbcConnection.class);
    }
    
    private static Stream<Arguments> timestampInstantArguments() {
        return Stream.of(Arguments.of("UTC", false), Arguments.of("SERVER", false), Arguments.of("SERVER", true));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("unchangedTimestampArguments")
    void assertAppendTimestampWithoutConversion(final String name, final boolean mysqlConnection, final boolean preserveInstants, final String connectionTimeZone) throws SQLException {
        mockFederationRule();
        QueryHeader actual = new QueryHeader("foo_db", "foo_table", "ts", "ts", Types.TIMESTAMP, "TIMESTAMP", 26, 6, true, false, false, false);
        ResultSet resultSet = mock(ResultSet.class, RETURNS_DEEP_STUBS);
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        when(resultSet.getStatement().getConnection()).thenReturn(connection);
        when(connection.isWrapperFor(JdbcConnection.class)).thenReturn(mysqlConnection);
        if (mysqlConnection) {
            JdbcConnection jdbcConnection = mock(JdbcConnection.class, RETURNS_DEEP_STUBS);
            when(connection.unwrap(JdbcConnection.class)).thenReturn(jdbcConnection);
            when(jdbcConnection.getPropertySet().getBooleanProperty(PropertyKey.preserveInstants).getValue()).thenReturn(preserveInstants);
            if (preserveInstants) {
                when(jdbcConnection.getPropertySet().getStringProperty(PropertyKey.connectionTimeZone).getValue()).thenReturn(connectionTimeZone);
            }
        }
        queryHeaderBuilder.appendProtocolAttributes(Collections.singleton(actual), resultSet);
        assertTrue(actual.getProtocolAttributes().isEmpty());
    }
    
    private static Stream<Arguments> unchangedTimestampArguments() {
        return Stream.of(
                Arguments.of("default-local", true, true, null),
                Arguments.of("explicit-local", true, true, "LOCAL"),
                Arguments.of("empty-local", true, true, ""),
                Arguments.of("blank-local", true, true, " "),
                Arguments.of("other-explicit-zone", true, true, "+08:00"),
                Arguments.of("preserve-disabled", true, false, "UTC"),
                Arguments.of("different-driver", false, true, "SERVER"));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("timestampInstantPreservationArguments")
    void assertIsTimestampInstantPreserved(final String name, final boolean mysqlConnection, final boolean preserveInstants, final String connectionTimeZone,
                                           final boolean expected) throws SQLException {
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        when(connection.isWrapperFor(JdbcConnection.class)).thenReturn(mysqlConnection);
        if (mysqlConnection) {
            JdbcConnection jdbcConnection = mock(JdbcConnection.class, RETURNS_DEEP_STUBS);
            when(connection.unwrap(JdbcConnection.class)).thenReturn(jdbcConnection);
            when(jdbcConnection.getPropertySet().getBooleanProperty(PropertyKey.preserveInstants).getValue()).thenReturn(preserveInstants);
            if (preserveInstants) {
                when(jdbcConnection.getPropertySet().getStringProperty(PropertyKey.connectionTimeZone).getValue()).thenReturn(connectionTimeZone);
            }
        }
        boolean actual = MySQLQueryHeaderBuilder.isTimestampInstantPreserved(connection);
        assertTrue(actual == expected);
    }
    
    private static Stream<Arguments> timestampInstantPreservationArguments() {
        return Stream.of(
                Arguments.of("UTC", true, true, "UTC", true),
                Arguments.of("SERVER", true, true, "SERVER", true),
                Arguments.of("LOCAL", true, true, "LOCAL", false),
                Arguments.of("preserve-disabled", true, false, "UTC", false),
                Arguments.of("other-driver", false, true, "UTC", false));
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
        QueryHeader first = new QueryHeader("foo_db", "foo_table", "foo_year", "foo_year", Types.DATE, "YEAR", 4, 0, false, false, false, false);
        QueryHeader second = new QueryHeader("foo_db", "foo_table", "foo_datetime", "foo_datetime", Types.TIMESTAMP, "DATETIME", 26, 6, true, false, false, false);
        second.getProtocolAttributes().put(MySQLQueryHeaderBuilder.COLUMN_TYPE, MySQLBinaryColumnType.DATETIME);
        MySQLYearQueryResult queryResult = mock(MySQLYearQueryResult.class);
        when(queryResult.isYearColumn(1)).thenReturn(true);
        queryHeaderBuilder.appendQueryResultProtocolAttributes(Arrays.asList(first, second), queryResult);
        assertThat(first.getProtocolAttributes(), is(Collections.singletonMap(MySQLQueryHeaderBuilder.COLUMN_TYPE, MySQLBinaryColumnType.YEAR)));
        assertThat(second.getProtocolAttributes(), is(Collections.singletonMap(MySQLQueryHeaderBuilder.COLUMN_TYPE, MySQLBinaryColumnType.DATETIME)));
    }
    
    @Test
    void assertAppendProtocolAttributesWithFederationEnabled() throws SQLException {
        SQLFederationRule federationRule = mockFederationRule();
        QueryHeader actualDatetime = new QueryHeader("foo_db", "foo_table", "foo_datetime", "foo_datetime", Types.TIMESTAMP, "DATETIME", 26, 0, true, false, false, false);
        QueryHeader actualTimestamp = new QueryHeader("foo_db", "foo_table", "foo_timestamp", "foo_timestamp", Types.TIMESTAMP, "TIMESTAMP", 26, 0, true, false, false, false);
        when(federationRule.isSqlFederationEnabled()).thenReturn(true);
        ResultSet resultSet = mock(ResultSet.class, RETURNS_DEEP_STUBS);
        queryHeaderBuilder.appendProtocolAttributes(Arrays.asList(actualDatetime, actualTimestamp), resultSet);
        assertTrue(actualDatetime.getProtocolAttributes().isEmpty());
        assertTrue(actualTimestamp.getProtocolAttributes().isEmpty());
    }
    
    @Test
    void assertAppendQueryResultProtocolAttributesWithSelectedYear() throws SQLException {
        QueryHeader actual = new QueryHeader("foo_db", "foo_table", "foo_year", "foo_year", Types.SMALLINT, "YEAR", 4, 0, false, false, false, false);
        actual.getProtocolAttributes().put("existing", "retained");
        MySQLYearQueryResult queryResult = mock(MySQLYearQueryResult.class);
        when(queryResult.isYearColumn(1)).thenReturn(true);
        queryHeaderBuilder.appendQueryResultProtocolAttributes(Collections.singleton(actual), queryResult);
        assertThat(actual.getColumnType(), is(Types.SMALLINT));
        assertThat(actual.getProtocolAttributes().size(), is(2));
        assertThat(actual.getProtocolAttributes().get("existing"), is("retained"));
        assertThat(actual.getProtocolAttributes().get(MySQLQueryHeaderBuilder.COLUMN_TYPE), is(MySQLBinaryColumnType.YEAR));
    }
    
    @Test
    void assertAppendQueryResultProtocolAttributesWithUnadaptedYear() throws SQLException {
        QueryHeader actual = new QueryHeader("foo_db", "foo_table", "foo_year", "foo_year", Types.INTEGER, "YEAR", 4, 0, false, false, false, false);
        queryHeaderBuilder.appendQueryResultProtocolAttributes(Collections.singleton(actual), mock(QueryResult.class));
        assertTrue(actual.getProtocolAttributes().isEmpty());
    }
}
