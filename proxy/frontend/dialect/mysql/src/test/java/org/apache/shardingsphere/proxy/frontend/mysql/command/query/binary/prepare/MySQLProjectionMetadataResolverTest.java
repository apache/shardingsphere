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

package org.apache.shardingsphere.proxy.frontend.mysql.command.query.binary.prepare;

import io.netty.buffer.Unpooled;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.connector.core.type.DatabaseTypeFactory;
import org.apache.shardingsphere.database.protocol.mysql.constant.MySQLBinaryColumnType;
import org.apache.shardingsphere.database.protocol.mysql.constant.MySQLCharacterSets;
import org.apache.shardingsphere.database.protocol.mysql.packet.MySQLPacket;
import org.apache.shardingsphere.database.protocol.mysql.packet.command.query.MySQLColumnDefinition41Packet;
import org.apache.shardingsphere.database.protocol.mysql.packet.command.query.MySQLColumnDefinitionFlag;
import org.apache.shardingsphere.database.protocol.mysql.payload.MySQLPacketPayload;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.Projection;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.ProjectionsContext;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.impl.ShorthandProjection;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.SelectStatementContext;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.spi.ShardingSphereServiceLoader;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.mode.manager.ContextManager;
import org.apache.shardingsphere.proxy.backend.connector.AdvancedProxySQLExecutor;
import org.apache.shardingsphere.proxy.backend.context.ProxyContext;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.frontend.mysql.command.query.binary.MySQLServerPreparedStatement;
import org.apache.shardingsphere.sqlfederation.rule.SQLFederationRule;
import org.apache.shardingsphere.test.infra.framework.extension.mock.AutoMockExtension;
import org.apache.shardingsphere.test.infra.framework.extension.mock.StaticMockSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;

import java.nio.charset.StandardCharsets;
import java.sql.PreparedStatement;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Optional;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(AutoMockExtension.class)
@StaticMockSettings({ProxyContext.class, MySQLPreparedStatementMetadataFactory.class, DatabaseTypeFactory.class})
class MySQLProjectionMetadataResolverTest {
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("projectionArguments")
    void assertResolveProjectionPackets(final String name, final int jdbcType, final String typeName, final int columnLength, final int decimals, final int nullable, final DatabaseType storageType,
                                        final boolean federationEnabled, final MySQLBinaryColumnType expectedColumnType, final int expectedFlags, final int expectedDecimals,
                                        final int expectedStorageLookups, final boolean advanced) throws SQLException {
        try (MockedStatic<ShardingSphereServiceLoader> ignored = mockAdvancedExecutor(advanced)) {
            SelectStatementContext selectStatementContext = mock(SelectStatementContext.class, RETURNS_DEEP_STUBS);
            when(selectStatementContext.getTablesContext().getDatabaseName()).thenReturn(Optional.of("foo_db"));
            when(selectStatementContext.getProjectionsContext().getExpandProjections()).thenReturn(Collections.nCopies(2, mock(Projection.class)));
            PreparedStatement preparedStatement = mock(PreparedStatement.class, RETURNS_DEEP_STUBS);
            ResultSetMetaData resultSetMetaData = mock(ResultSetMetaData.class);
            when(preparedStatement.getMetaData()).thenReturn(resultSetMetaData);
            mockResultSetMetaData(resultSetMetaData, jdbcType, typeName, nullable, 2, columnLength, decimals);
            if (0 != expectedStorageLookups || advanced) {
                when(DatabaseTypeFactory.get(preparedStatement.getConnection().getMetaData())).thenReturn(storageType);
                clearInvocations(preparedStatement);
            }
            ConnectionSession connectionSession = mock(ConnectionSession.class);
            MySQLServerPreparedStatement serverPreparedStatement = mock(MySQLServerPreparedStatement.class);
            when(MySQLPreparedStatementMetadataFactory.load(connectionSession, serverPreparedStatement)).thenReturn(preparedStatement);
            mockContextManager(true);
            RuleMetaData globalRuleMetaData = ProxyContext.getInstance().getContextManager().getMetaDataContexts().getMetaData().getGlobalRuleMetaData();
            SQLFederationRule sqlFederationRule = mock(SQLFederationRule.class);
            doReturn(sqlFederationRule).when(globalRuleMetaData).getSingleRule(SQLFederationRule.class);
            when(sqlFederationRule.isSqlFederationEnabled()).thenReturn(federationEnabled);
            int characterSet = MySQLCharacterSets.UTF8MB4_UNICODE_CI.getId();
            int expectedCharacterSet = Types.BINARY == jdbcType ? MySQLCharacterSets.BINARY.getId() : characterSet;
            Collection<MySQLPacket> actual = MySQLProjectionMetadataResolver.resolveProjectionPackets(connectionSession, serverPreparedStatement, selectStatementContext, characterSet,
                    !federationEnabled, Collections.emptyList());
            assertThat(actual.size(), is(2));
            for (MySQLPacket each : actual) {
                MySQLPacketPayload payload = createPayload((MySQLColumnDefinition41Packet) each);
                skipColumnDefinitionStrings(payload);
                payload.readIntLenenc();
                assertThat(payload.readInt2(), is(expectedCharacterSet));
                assertThat(payload.readInt4(), is(columnLength));
                assertThat(payload.readInt1(), is(expectedColumnType.getValue()));
                assertThat(payload.readInt2(), is(expectedFlags));
                assertThat(payload.readInt1(), is(expectedDecimals));
            }
            verify(preparedStatement, times(expectedStorageLookups)).getConnection();
            verify(preparedStatement).close();
        }
    }
    
    private MockedStatic<ShardingSphereServiceLoader> mockAdvancedExecutor(final boolean advanced) {
        MockedStatic<ShardingSphereServiceLoader> result = mockStatic(ShardingSphereServiceLoader.class, CALLS_REAL_METHODS);
        result.when(() -> ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class))
                .thenReturn(advanced ? Collections.singletonList(mock(AdvancedProxySQLExecutor.class)) : Collections.emptyList());
        return result;
    }
    
    private void mockResultSetMetaData(final ResultSetMetaData resultSetMetaData, final int jdbcType, final String typeName, final int nullable, final int columnCount, final int columnLength,
                                       final int decimals) throws SQLException {
        when(resultSetMetaData.getColumnCount()).thenReturn(columnCount);
        for (int columnIndex = 1; columnIndex <= columnCount; columnIndex++) {
            when(resultSetMetaData.getColumnName(columnIndex)).thenReturn("content" + columnIndex);
            when(resultSetMetaData.getColumnLabel(columnIndex)).thenReturn("content" + columnIndex);
            when(resultSetMetaData.getColumnType(columnIndex)).thenReturn(jdbcType);
            when(resultSetMetaData.getColumnTypeName(columnIndex)).thenReturn(typeName);
            when(resultSetMetaData.getColumnDisplaySize(columnIndex)).thenReturn(columnLength);
            if (0 != decimals) {
                when(resultSetMetaData.getScale(columnIndex)).thenReturn(decimals);
            }
            when(resultSetMetaData.isNullable(columnIndex)).thenReturn(nullable);
            when(resultSetMetaData.getTableName(columnIndex)).thenReturn("");
        }
    }
    
    private void mockContextManager(final boolean buildQueryHeaders) {
        ContextManager contextManager = mock(ContextManager.class, RETURNS_DEEP_STUBS);
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class);
        if (buildQueryHeaders) {
            when(database.getName()).thenReturn("foo_db");
            when(database.getRuleMetaData()).thenReturn(new RuleMetaData(Collections.emptyList()));
        }
        DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "MySQL");
        when(database.getProtocolType()).thenReturn(databaseType);
        when(contextManager.getMetaDataContexts().getMetaData().getDatabase("foo_db")).thenReturn(database);
        when(ProxyContext.getInstance().getContextManager()).thenReturn(contextManager);
    }
    
    private MySQLPacketPayload createPayload(final MySQLColumnDefinition41Packet packet) {
        MySQLPacketPayload result = new MySQLPacketPayload(Unpooled.buffer(), StandardCharsets.UTF_8);
        packet.write(result);
        return result;
    }
    
    private void skipColumnDefinitionStrings(final MySQLPacketPayload payload) {
        payload.readStringLenenc();
        payload.readStringLenenc();
        payload.readStringLenenc();
        payload.readStringLenenc();
        payload.readStringLenenc();
        payload.readStringLenenc();
    }
    
    private static Stream<Arguments> projectionArguments() {
        DatabaseType mysql = TypedSPILoader.getService(DatabaseType.class, "MySQL");
        DatabaseType sqlserver = mock(DatabaseType.class);
        int expectedUnsignedFlag = MySQLColumnDefinitionFlag.UNSIGNED.getValue();
        return Stream.of(
                Arguments.of("mysql-year-date", Types.DATE, "YEAR", 4, 0, ResultSetMetaData.columnNullable, mysql, false, MySQLBinaryColumnType.YEAR, expectedUnsignedFlag, 0, 1, false),
                Arguments.of("mysql-year-smallint", Types.SMALLINT, "YEAR", 4, 0, ResultSetMetaData.columnNullable, mysql, false, MySQLBinaryColumnType.YEAR, expectedUnsignedFlag, 0, 1, false),
                Arguments.of("non-mysql-year", Types.DATE, "YEAR", 4, 0, ResultSetMetaData.columnNullable, sqlserver, false, MySQLBinaryColumnType.DATE, expectedUnsignedFlag, 0, 1, false),
                Arguments.of("non-mysql-year-integer", Types.INTEGER, "YEAR", 4, 0, ResultSetMetaData.columnNullable, sqlserver, false, MySQLBinaryColumnType.LONG, expectedUnsignedFlag, 0, 1, false),
                Arguments.of("federation-year-date", Types.DATE, "YEAR", 4, 0, ResultSetMetaData.columnNullable, mysql, true, MySQLBinaryColumnType.DATE, expectedUnsignedFlag, 0, 0, false),
                Arguments.of("federation-year-smallint", Types.SMALLINT, "YEAR", 4, 0, ResultSetMetaData.columnNullable, mysql, true, MySQLBinaryColumnType.SHORT, expectedUnsignedFlag, 0, 0, false),
                Arguments.of("time", Types.TIME, "TIME", 10, 0, ResultSetMetaData.columnNullable, mysql, false, MySQLBinaryColumnType.TIME, expectedUnsignedFlag, 0, 0, false),
                Arguments.of("binary", Types.BINARY, "BINARY", 10, 0, ResultSetMetaData.columnNullable, mysql, false, MySQLBinaryColumnType.LONG_BLOB,
                        expectedUnsignedFlag | MySQLColumnDefinitionFlag.BINARY_COLLATION.getValue() | MySQLColumnDefinitionFlag.BLOB.getValue(), 0, 0, false),
                Arguments.of("character-large-object", Types.CLOB, "BLOB SUB_TYPE TEXT", 1024, 0, ResultSetMetaData.columnNullable, mysql, false, MySQLBinaryColumnType.BLOB,
                        MySQLColumnDefinitionFlag.BLOB.getValue(), 0, 0, false),
                Arguments.of("unsigned-not-null-bigint", Types.BIGINT, "BIGINT UNSIGNED", 1024, 0, ResultSetMetaData.columnNoNulls, mysql, false, MySQLBinaryColumnType.LONGLONG,
                        expectedUnsignedFlag | MySQLColumnDefinitionFlag.NOT_NULL.getValue(), 0, 0, false),
                Arguments.of("mysql-datetime-whole-second", Types.TIMESTAMP, "DATETIME", 19, 0, ResultSetMetaData.columnNullable, mysql, false, MySQLBinaryColumnType.DATETIME, expectedUnsignedFlag, 0,
                        1, false),
                Arguments.of("mysql-datetime-milliseconds", Types.TIMESTAMP, "DATETIME", 23, 0, ResultSetMetaData.columnNullable, mysql, false, MySQLBinaryColumnType.DATETIME, expectedUnsignedFlag, 3,
                        1, false),
                Arguments.of("case-insensitive-datetime", Types.TIMESTAMP, "datetime", 26, 0, ResultSetMetaData.columnNullable, mysql, false, MySQLBinaryColumnType.DATETIME, expectedUnsignedFlag, 6,
                        1, false),
                Arguments.of("datetime-explicit-scale", Types.TIMESTAMP, "DATETIME", 26, 3, ResultSetMetaData.columnNullable, mysql, false, MySQLBinaryColumnType.DATETIME, expectedUnsignedFlag, 3, 1,
                        false),
                Arguments.of("federation-enabled", Types.TIMESTAMP, "DATETIME", 26, 0, ResultSetMetaData.columnNullable, mysql, true, MySQLBinaryColumnType.TIMESTAMP, expectedUnsignedFlag, 0, 0,
                        false),
                Arguments.of("federation-timestamp", Types.TIMESTAMP, "TIMESTAMP", 26, 0, ResultSetMetaData.columnNullable, mysql, true, MySQLBinaryColumnType.TIMESTAMP, expectedUnsignedFlag, 0, 0,
                        false),
                Arguments.of("mysql-trunk-only-datetime", Types.TIMESTAMP, "DATETIME", 26, 0, ResultSetMetaData.columnNullable, TypedSPILoader.getService(DatabaseType.class, "H2"), false,
                        MySQLBinaryColumnType.TIMESTAMP, expectedUnsignedFlag, 0, 1, false),
                Arguments.of("sqlserver-datetime", Types.TIMESTAMP, "DATETIME", 26, 0, ResultSetMetaData.columnNullable, sqlserver, false, MySQLBinaryColumnType.TIMESTAMP, expectedUnsignedFlag, 0, 1,
                        false),
                Arguments.of("sqlserver-timestamp", Types.TIMESTAMP, "TIMESTAMP", 26, 0, ResultSetMetaData.columnNullable, sqlserver, false, MySQLBinaryColumnType.TIMESTAMP, expectedUnsignedFlag, 0,
                        1, false),
                Arguments.of("timestamp-whole-second", Types.TIMESTAMP, "TIMESTAMP", 19, 0, ResultSetMetaData.columnNullable, mysql, false, MySQLBinaryColumnType.TIMESTAMP, expectedUnsignedFlag, 0,
                        1, false),
                Arguments.of("timestamp-milliseconds", Types.TIMESTAMP, "TIMESTAMP", 23, 0, ResultSetMetaData.columnNullable, mysql, false, MySQLBinaryColumnType.TIMESTAMP, expectedUnsignedFlag, 3,
                        1, false),
                Arguments.of("timestamp-microseconds", Types.TIMESTAMP, "TIMESTAMP", 26, 0, ResultSetMetaData.columnNullable, mysql, false, MySQLBinaryColumnType.TIMESTAMP, expectedUnsignedFlag, 6,
                        1, false),
                Arguments.of("timestamp-explicit-scale", Types.TIMESTAMP, "TIMESTAMP", 26, 3, ResultSetMetaData.columnNullable, mysql, false, MySQLBinaryColumnType.TIMESTAMP, expectedUnsignedFlag, 3,
                        0, false),
                Arguments.of("date", Types.DATE, "DATETIME", 1024, 0, ResultSetMetaData.columnNullable, mysql, false, MySQLBinaryColumnType.DATE, expectedUnsignedFlag, 0, 0, false),
                Arguments.of("missing-type-name", Types.TIMESTAMP, "", 26, 0, ResultSetMetaData.columnNullable, mysql, false, MySQLBinaryColumnType.TIMESTAMP, expectedUnsignedFlag, 0, 0, false),
                Arguments.of("advanced-year-date", Types.DATE, "YEAR", 4, 0, ResultSetMetaData.columnNullable, mysql, false, MySQLBinaryColumnType.DATE, expectedUnsignedFlag, 0, 0, true),
                Arguments.of("advanced-year-smallint", Types.SMALLINT, "YEAR", 4, 0, ResultSetMetaData.columnNullable, mysql, false, MySQLBinaryColumnType.SHORT, expectedUnsignedFlag, 0, 0, true),
                Arguments.of("advanced-datetime", Types.TIMESTAMP, "DATETIME", 26, 0, ResultSetMetaData.columnNullable, mysql, false, MySQLBinaryColumnType.DATETIME, expectedUnsignedFlag, 6, 1,
                        true));
    }
    
    @ParameterizedTest(name = "{0}: {1}, native={2}, advanced={4}")
    @MethodSource("yearMetadataArguments")
    void assertResolveLocalYearProjection(final int jdbcType, final String typeName, final boolean useNativeYearType, final MySQLBinaryColumnType expectedType,
                                          final boolean advanced) throws SQLException {
        try (MockedStatic<ShardingSphereServiceLoader> ignored = mockAdvancedExecutor(advanced)) {
            SelectStatementContext selectStatementContext = mock(SelectStatementContext.class, RETURNS_DEEP_STUBS);
            when(selectStatementContext.getTablesContext().getDatabaseName()).thenReturn(Optional.of("foo_db"));
            PreparedStatement preparedStatement = mock(PreparedStatement.class, RETURNS_DEEP_STUBS);
            ResultSetMetaData resultSetMetaData = mock(ResultSetMetaData.class);
            when(preparedStatement.getMetaData()).thenReturn(resultSetMetaData);
            boolean yearColumn = "YEAR".equalsIgnoreCase(typeName);
            if (useNativeYearType && yearColumn) {
                mockResultSetMetaData(resultSetMetaData, jdbcType, typeName, ResultSetMetaData.columnNullable, 2, 4, 0);
                when(resultSetMetaData.getColumnTypeName(3)).thenReturn("DATETIME");
            } else if (useNativeYearType) {
                when(resultSetMetaData.getColumnTypeName(1)).thenReturn(typeName);
                when(resultSetMetaData.getColumnTypeName(2)).thenReturn(typeName);
                when(resultSetMetaData.getColumnTypeName(3)).thenReturn("DATETIME");
            }
            when(resultSetMetaData.getColumnCount()).thenReturn(3);
            ConnectionSession connectionSession = mock(ConnectionSession.class);
            MySQLServerPreparedStatement serverPreparedStatement = mock(MySQLServerPreparedStatement.class);
            when(MySQLPreparedStatementMetadataFactory.load(connectionSession, serverPreparedStatement, true)).thenReturn(preparedStatement);
            mockContextManager(useNativeYearType && yearColumn);
            Collection<MySQLPacket> localPackets = Arrays.asList(
                    new MySQLColumnDefinition41Packet(45, 0, "", "", "", "", "", 0, MySQLBinaryColumnType.DATE, 0, false),
                    new MySQLColumnDefinition41Packet(45, 0, "", "", "", "", "", 0, MySQLBinaryColumnType.DATE, 0, false),
                    new MySQLColumnDefinition41Packet(45, 0, "", "", "", "", "", 0, MySQLBinaryColumnType.TIMESTAMP, 0, false));
            Collection<MySQLPacket> actual = MySQLProjectionMetadataResolver.resolveProjectionPackets(connectionSession, serverPreparedStatement, selectStatementContext, 45, useNativeYearType,
                    localPackets);
            assertThat(actual.size(), is(3));
            int columnIndex = 0;
            for (MySQLPacket each : actual) {
                assertThat(getColumnDefinitionType(each), is(columnIndex++ < 2 ? expectedType.getValue() : MySQLBinaryColumnType.TIMESTAMP.getValue()));
            }
            assertThat(getColumnDefinitionType(localPackets.iterator().next()), is(MySQLBinaryColumnType.DATE.getValue()));
            verify(preparedStatement, never()).getConnection();
            verify(preparedStatement).close();
        }
    }
    
    private int getColumnDefinitionType(final MySQLPacket packet) {
        MySQLPacketPayload payload = createPayload((MySQLColumnDefinition41Packet) packet);
        try {
            skipColumnDefinitionStrings(payload);
            payload.readIntLenenc();
            payload.skipReserved(6);
            return payload.readInt1();
        } finally {
            payload.getByteBuf().release();
        }
    }
    
    private static Stream<Arguments> yearMetadataArguments() {
        return Stream.of(
                Arguments.of(Types.DATE, "YEAR", true, MySQLBinaryColumnType.YEAR, false),
                Arguments.of(Types.SMALLINT, "YEAR", true, MySQLBinaryColumnType.YEAR, false),
                Arguments.of(Types.DATE, "year", true, MySQLBinaryColumnType.YEAR, false),
                Arguments.of(Types.DATE, "YEAR", false, MySQLBinaryColumnType.DATE, false),
                Arguments.of(Types.DATE, "DATE", true, MySQLBinaryColumnType.DATE, false),
                Arguments.of(Types.DATE, "YEAR", false, MySQLBinaryColumnType.DATE, true));
    }
    
    @Test
    void assertResolveLocalYearProjectionWithAdvanced() throws SQLException {
        try (MockedStatic<ShardingSphereServiceLoader> ignored = mockAdvancedExecutor(true)) {
            ConnectionSession connectionSession = mock(ConnectionSession.class);
            MySQLServerPreparedStatement serverPreparedStatement = mock(MySQLServerPreparedStatement.class);
            when(MySQLPreparedStatementMetadataFactory.load(connectionSession, serverPreparedStatement, true)).thenThrow(new SQLException("foo_metadata_probe"));
            Collection<MySQLPacket> localPackets = Collections.singletonList(new MySQLColumnDefinition41Packet(45, 0, "", "", "", "", "", 0, MySQLBinaryColumnType.DATE, 0, false));
            Collection<MySQLPacket> actual = MySQLProjectionMetadataResolver.resolveProjectionPackets(connectionSession, serverPreparedStatement, mock(SelectStatementContext.class), 45, true,
                    localPackets);
            assertThat(getColumnDefinitionType(actual.iterator().next()), is(MySQLBinaryColumnType.DATE.getValue()));
        }
    }
    
    @Test
    void assertResolveLocalProjectionWithNullMetadata() throws SQLException {
        ConnectionSession connectionSession = mock(ConnectionSession.class);
        MySQLServerPreparedStatement serverPreparedStatement = mock(MySQLServerPreparedStatement.class);
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        when(MySQLPreparedStatementMetadataFactory.load(connectionSession, serverPreparedStatement, true)).thenReturn(preparedStatement);
        SelectStatementContext selectStatementContext = mock(SelectStatementContext.class);
        Collection<MySQLPacket> localPackets = Collections.singletonList(new MySQLColumnDefinition41Packet(45, 0, "", "", "", "", "", 0, MySQLBinaryColumnType.DATE, 0, false));
        Collection<MySQLPacket> actual = MySQLProjectionMetadataResolver.resolveProjectionPackets(connectionSession, serverPreparedStatement, selectStatementContext, 45, true, localPackets);
        assertThat(getColumnDefinitionType(actual.iterator().next()), is(MySQLBinaryColumnType.DATE.getValue()));
        verify(preparedStatement).close();
    }
    
    @Test
    void assertResolveProjectionPacketsWithUnexpandedShorthandProjection() throws SQLException {
        ProjectionsContext projectionsContext = new ProjectionsContext(0, 0, false, Collections.singletonList(new ShorthandProjection(null, Collections.emptyList())));
        SelectStatementContext selectStatementContext = mock(SelectStatementContext.class, RETURNS_DEEP_STUBS);
        when(selectStatementContext.getTablesContext().getDatabaseName()).thenReturn(Optional.of("foo_db"));
        when(selectStatementContext.getProjectionsContext()).thenReturn(projectionsContext);
        when(selectStatementContext.containsDerivedProjections()).thenAnswer(ignored -> !selectStatementContext.getProjectionsContext().getExpandProjections().isEmpty());
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        ResultSetMetaData resultSetMetaData = mock(ResultSetMetaData.class);
        when(preparedStatement.getMetaData()).thenReturn(resultSetMetaData);
        mockResultSetMetaData(resultSetMetaData, Types.VARCHAR, "VARCHAR", ResultSetMetaData.columnNullable, 3, 1024, 0);
        ConnectionSession connectionSession = mock(ConnectionSession.class);
        MySQLServerPreparedStatement serverPreparedStatement = mock(MySQLServerPreparedStatement.class);
        when(MySQLPreparedStatementMetadataFactory.load(connectionSession, serverPreparedStatement)).thenReturn(preparedStatement);
        mockContextManager(true);
        RuleMetaData globalRuleMetaData = ProxyContext.getInstance().getContextManager().getMetaDataContexts().getMetaData().getGlobalRuleMetaData();
        SQLFederationRule sqlFederationRule = mock(SQLFederationRule.class);
        doReturn(sqlFederationRule).when(globalRuleMetaData).getSingleRule(SQLFederationRule.class);
        when(sqlFederationRule.isSqlFederationEnabled()).thenReturn(false);
        Collection<MySQLPacket> actual = MySQLProjectionMetadataResolver.resolveProjectionPackets(connectionSession, serverPreparedStatement, selectStatementContext, 45, true,
                Collections.emptyList());
        assertThat(actual.size(), is(3));
        int columnIndex = 1;
        for (MySQLPacket each : actual) {
            MySQLPacketPayload payload = createPayload((MySQLColumnDefinition41Packet) each);
            payload.readStringLenenc();
            payload.readStringLenenc();
            payload.readStringLenenc();
            payload.readStringLenenc();
            assertThat(payload.readStringLenenc(), is("content" + columnIndex));
            assertThat(payload.readStringLenenc(), is("content" + columnIndex));
            columnIndex++;
        }
        verify(preparedStatement, never()).getConnection();
        verify(preparedStatement).close();
    }
    
    @Test
    void assertResolveProjectionPacketsWithNullMetadata() throws SQLException {
        ConnectionSession connectionSession = mock(ConnectionSession.class);
        MySQLServerPreparedStatement serverPreparedStatement = mock(MySQLServerPreparedStatement.class);
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        when(MySQLPreparedStatementMetadataFactory.load(connectionSession, serverPreparedStatement)).thenReturn(preparedStatement);
        SelectStatementContext selectStatementContext = mock(SelectStatementContext.class, RETURNS_DEEP_STUBS);
        when(selectStatementContext.getProjectionsContext().getExpandProjections()).thenReturn(Collections.singletonList(mock(Projection.class)));
        Collection<MySQLPacket> actual = MySQLProjectionMetadataResolver.resolveProjectionPackets(connectionSession, serverPreparedStatement, selectStatementContext, 45, true,
                Collections.emptyList());
        MySQLPacketPayload payload = createPayload((MySQLColumnDefinition41Packet) actual.iterator().next());
        skipColumnDefinitionStrings(payload);
        payload.readIntLenenc();
        assertThat(payload.readInt2(), is(45));
        payload.skipReserved(4);
        assertThat(payload.readInt1(), is(MySQLBinaryColumnType.VAR_STRING.getValue()));
        verify(preparedStatement).close();
    }
}
