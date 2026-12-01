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

import com.mysql.cj.jdbc.JdbcConnection;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.connector.core.type.DatabaseTypeFactory;
import org.apache.shardingsphere.database.protocol.mysql.constant.MySQLBinaryColumnType;
import org.apache.shardingsphere.database.protocol.mysql.packet.MySQLPacket;
import org.apache.shardingsphere.database.protocol.mysql.packet.command.query.MySQLColumnDefinition41Packet;
import org.apache.shardingsphere.database.protocol.mysql.payload.MySQLPacketPayload;
import org.apache.shardingsphere.infra.binder.context.segment.table.TablesContext;
import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.SelectStatementContext;
import org.apache.shardingsphere.infra.config.props.ConfigurationProperties;
import org.apache.shardingsphere.infra.connection.kernel.KernelProcessor;
import org.apache.shardingsphere.infra.exception.external.sql.ShardingSphereSQLException;
import org.apache.shardingsphere.infra.exception.kernel.metadata.PreparedStatementMetadataResolutionException;
import org.apache.shardingsphere.infra.executor.sql.context.ExecutionContext;
import org.apache.shardingsphere.infra.executor.sql.context.ExecutionContextBuilder;
import org.apache.shardingsphere.infra.executor.sql.context.ExecutionUnit;
import org.apache.shardingsphere.infra.executor.sql.context.SQLUnit;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.ConnectionMode;
import org.apache.shardingsphere.infra.hint.HintValueContext;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.resource.ResourceMetaData;
import org.apache.shardingsphere.infra.metadata.database.resource.unit.StorageUnit;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.rewrite.SQLRewriteEntry;
import org.apache.shardingsphere.infra.rewrite.engine.result.SQLRewriteResult;
import org.apache.shardingsphere.infra.route.context.RouteContext;
import org.apache.shardingsphere.infra.route.engine.SQLRouteEngine;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.mode.manager.ContextManager;
import org.apache.shardingsphere.proxy.backend.connector.ProxyDatabaseConnectionManager;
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
import org.mockito.Mock;
import org.mockito.MockedConstruction;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(AutoMockExtension.class)
@StaticMockSettings({ProxyContext.class, DatabaseTypeFactory.class, ExecutionContextBuilder.class})
class MySQLPreparedStatementMetadataFactoryTest {
    
    @Mock
    private ConnectionSession connectionSession;
    
    @Test
    void assertLoad() throws SQLException {
        MetadataBackend backend = new MetadataBackend();
        PreparedStatement expected = mockPreparedStatement();
        backend.mockMetaDataWithDatabase();
        backend.mockDatabaseConnectionManager(Collections.singletonList(backend.mockBackendConnection(expected, null)));
        try (MockedConstruction<KernelProcessor> mockedKernel = mockKernelProcessor(createExecutionContext(createExecutionUnits()))) {
            assertThat(MySQLPreparedStatementMetadataFactory.load(connectionSession, createPreparedStatement()), is(expected));
            verify(mockedKernel.constructed().get(0)).generateExecutionContext(argThat(queryContext -> queryContext.getParameters().isEmpty()), any(), any());
        }
    }
    
    private PreparedStatement mockPreparedStatement() {
        return mock(PreparedStatement.class);
    }
    
    private MockedConstruction<KernelProcessor> mockKernelProcessor(final ExecutionContext executionContext) {
        return mockConstruction(KernelProcessor.class, (mock, context) -> when(mock.generateExecutionContext(any(), any(), any())).thenReturn(executionContext));
    }
    
    private ExecutionContext createExecutionContext(final Collection<ExecutionUnit> executionUnits) {
        return new ExecutionContext(mock(), executionUnits, mock(RouteContext.class));
    }
    
    private Collection<ExecutionUnit> createExecutionUnits() {
        return Collections.singletonList(new ExecutionUnit("ds_0", new SQLUnit("SELECT 1", Collections.emptyList())));
    }
    
    private MySQLServerPreparedStatement createPreparedStatement() {
        SQLStatementContext sqlStatementContext = mock(SQLStatementContext.class);
        TablesContext tablesContext = mock(TablesContext.class);
        when(tablesContext.getDatabaseNames()).thenReturn(Collections.singleton("foo_db"));
        when(sqlStatementContext.getTablesContext()).thenReturn(tablesContext);
        return new MySQLServerPreparedStatement("SELECT 1", sqlStatementContext, new HintValueContext());
    }
    
    @Test
    void assertLoadWithNoExecutionUnit() {
        MetadataBackend backend = new MetadataBackend();
        backend.mockMetaData();
        try (MockedConstruction<KernelProcessor> ignored = mockKernelProcessor(createExecutionContext(Collections.emptyList()))) {
            ShardingSphereSQLException actual = assertThrows(PreparedStatementMetadataResolutionException.class,
                    () -> MySQLPreparedStatementMetadataFactory.load(connectionSession, createPreparedStatement()));
            assertThat(actual.getMessage(), is("Can not resolve prepared statement metadata because no execution unit was generated."));
        }
    }
    
    @Test
    void assertLoadWithNoBackendConnection() throws SQLException {
        MetadataBackend backend = new MetadataBackend();
        backend.mockMetaDataWithDatabase();
        backend.mockDatabaseConnectionManager(Collections.emptyList());
        try (MockedConstruction<KernelProcessor> ignored = mockKernelProcessor(createExecutionContext(createExecutionUnits()))) {
            ShardingSphereSQLException actual = assertThrows(PreparedStatementMetadataResolutionException.class,
                    () -> MySQLPreparedStatementMetadataFactory.load(connectionSession, createPreparedStatement()));
            assertThat(actual.getMessage(), is("Can not resolve prepared statement metadata because no backend connection was acquired."));
        }
    }
    
    @Test
    void assertLoadWithSQLException() throws SQLException {
        MetadataBackend backend = new MetadataBackend();
        SQLException expected = new SQLException("expected");
        backend.mockMetaDataWithDatabase();
        backend.mockDatabaseConnectionManager(Collections.singletonList(backend.mockBackendConnection(null, expected)));
        try (MockedConstruction<KernelProcessor> ignored = mockKernelProcessor(createExecutionContext(createExecutionUnits()))) {
            assertThat(assertThrows(SQLException.class, () -> MySQLPreparedStatementMetadataFactory.load(connectionSession, createPreparedStatement())), is(expected));
        }
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("metadataTargetArguments")
    void assertResolveLocalYearProjectionByActualTarget(final String name, final boolean mysqlFirst, final boolean multipleUnits, final int driverMajorVersion, final int parameterCount,
                                                        final int expectedType, final int expectedBackendCalls) throws SQLException {
        MetadataBackend backend = new MetadataBackend();
        backend.mockMetadataTarget(mysqlFirst);
        MySQLServerPreparedStatement serverPreparedStatement = backend.createMetadataPreparedStatement();
        when(serverPreparedStatement.getSqlStatementContext().getSqlStatement().getParameterCount()).thenReturn(parameterCount);
        if (mysqlFirst) {
            when(backend.statementContext.getTablesContext().getDatabaseName()).thenReturn(Optional.of("foo_db"));
            backend.mockNativePreparedStatement(driverMajorVersion);
        }
        MetadataRouting routing = new MetadataRouting();
        MetadataPackets packets = new MetadataPackets();
        try (
                MockedConstruction<?> ignoredRouter = routing.mockMetadataRouter();
                MockedConstruction<?> ignoredRewriter = routing.mockMetadataRewriter(routing.createMetadataExecutionUnits(multipleUnits))) {
            assertThat(packets.getColumnDefinitionType(MySQLProjectionMetadataResolver.resolveProjectionPackets(connectionSession, serverPreparedStatement,
                    backend.statementContext, 45, true, packets.localPackets).iterator().next()), is(expectedType));
            assertThat(routing.router.constructed().size(), is(1));
            assertThat(routing.rewriter.constructed().size(), is(1));
            verify(routing.router.constructed().get(0)).route(argThat(queryContext -> queryContext.getParameters().isEmpty()), any(), any());
            verify(routing.rewriter.constructed().get(0)).rewrite(argThat(queryContext -> queryContext.getParameters().equals(Collections.nCopies(parameterCount, null))), any());
            verify(connectionSession, times(expectedBackendCalls)).getDatabaseConnectionManager();
            verify(backend.connectionManager, times(expectedBackendCalls)).getConnections("foo_db", "foo_ds", 0, 1, ConnectionMode.CONNECTION_STRICTLY);
            verify(backend.connection, times(expectedBackendCalls)).unwrap(JdbcConnection.class);
            verify(backend.nativeConnection, times(expectedBackendCalls)).serverPrepareStatement("SELECT year_value FROM foo_table");
            verify(backend.connection, never()).prepareStatement("SELECT year_value FROM foo_table");
            verify(backend.preparedStatement, never()).execute();
            verify(backend.preparedStatement, never()).executeQuery();
            verify(backend.preparedStatement, never()).getResultSet();
            verify(backend.preparedStatement, times(expectedBackendCalls)).getMetaData();
            verify(backend.preparedStatement, times(expectedBackendCalls)).close();
            verify(backend.otherStorageUnit, never()).getStorageType();
        }
    }
    
    private static Stream<Arguments> metadataTargetArguments() {
        return Stream.of(
                Arguments.of("postgresql-before-mysql", false, true, 8, 0, MySQLBinaryColumnType.DATE.getValue(), 0),
                Arguments.of("mysql-before-postgresql", true, true, 8, 1, MySQLBinaryColumnType.YEAR.getValue(), 1),
                Arguments.of("single-mysql", true, false, 9, 2, MySQLBinaryColumnType.YEAR.getValue(), 1));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("nativePrepareFailures")
    void assertResolveLocalProjectionWithNativePrepareFailure(final Throwable expected) throws SQLException {
        MetadataBackend backend = new MetadataBackend();
        MySQLServerPreparedStatement serverPreparedStatement = backend.createMetadataPreparedStatement();
        Connection connection = backend.mockNativeMetadataConnection();
        when(connection.unwrap(JdbcConnection.class)).thenReturn(backend.nativeConnection);
        when(backend.nativeConnection.serverPrepareStatement("SELECT year_value FROM foo_table")).thenThrow(expected);
        MetadataRouting routing = new MetadataRouting();
        MetadataPackets packets = new MetadataPackets();
        try (MockedConstruction<?> ignoredRouter = routing.mockMetadataRouter(); MockedConstruction<?> ignoredRewriter = routing.mockMetadataRewriter(routing.createMetadataExecutionUnits(false))) {
            Throwable actual = assertThrows(expected.getClass(), () -> MySQLProjectionMetadataResolver.resolveProjectionPackets(connectionSession, serverPreparedStatement,
                    backend.statementContext, 45, true, packets.localPackets));
            assertThat(actual, sameInstance(expected));
            verify(connection, never()).prepareStatement("SELECT year_value FROM foo_table");
        }
    }
    
    private static Stream<Arguments> nativePrepareFailures() {
        return Stream.of(
                Arguments.of(new SQLException("foo_native_metadata")),
                Arguments.of(new IllegalStateException("foo_native_metadata")),
                Arguments.of(new AssertionError("foo_native_metadata")));
    }
    
    @Test
    void assertResolveLocalProjectionWithNativeUnwrapFailure() throws SQLException {
        MetadataBackend backend = new MetadataBackend();
        MySQLServerPreparedStatement serverPreparedStatement = backend.createMetadataPreparedStatement();
        Connection connection = backend.mockNativeMetadataConnection();
        SQLException expected = new SQLException("foo_native_unwrap");
        when(connection.unwrap(JdbcConnection.class)).thenThrow(expected);
        MetadataRouting routing = new MetadataRouting();
        MetadataPackets packets = new MetadataPackets();
        try (MockedConstruction<?> ignoredRouter = routing.mockMetadataRouter(); MockedConstruction<?> ignoredRewriter = routing.mockMetadataRewriter(routing.createMetadataExecutionUnits(false))) {
            SQLException actual = assertThrows(SQLException.class, () -> MySQLProjectionMetadataResolver.resolveProjectionPackets(connectionSession, serverPreparedStatement,
                    backend.statementContext, 45, true, packets.localPackets));
            assertThat(actual, sameInstance(expected));
            verify(connection, never()).prepareStatement("SELECT year_value FROM foo_table");
        }
    }
    
    private final class MetadataBackend {
        
        private final StorageUnit otherStorageUnit = mock(StorageUnit.class);
        
        private final ProxyDatabaseConnectionManager connectionManager = mock(ProxyDatabaseConnectionManager.class);
        
        private final Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        
        private final JdbcConnection nativeConnection = mock(JdbcConnection.class, RETURNS_DEEP_STUBS);
        
        private final PreparedStatement preparedStatement = mock(PreparedStatement.class);
        
        private final SelectStatementContext statementContext = mock(SelectStatementContext.class, RETURNS_DEEP_STUBS);
        
        private void mockMetaDataWithDatabase() {
            mockMetaData();
            ShardingSphereMetaData metaData = ProxyContext.getInstance().getContextManager().getMetaDataContexts().getMetaData();
            ShardingSphereDatabase database = mock(ShardingSphereDatabase.class);
            when(metaData.getDatabase("foo_db")).thenReturn(database);
            when(database.getName()).thenReturn("foo_db");
        }
        
        private void mockMetaData() {
            ContextManager contextManager = mock(ContextManager.class, RETURNS_DEEP_STUBS);
            ShardingSphereMetaData metaData = mock(ShardingSphereMetaData.class);
            when(contextManager.getMetaDataContexts().getMetaData()).thenReturn(metaData);
            when(metaData.getGlobalRuleMetaData()).thenReturn(mock(RuleMetaData.class));
            when(metaData.getProps()).thenReturn(new ConfigurationProperties(new Properties()));
            when(ProxyContext.getInstance().getContextManager()).thenReturn(contextManager);
        }
        
        private void mockDatabaseConnectionManager(final List<Connection> connections) throws SQLException {
            ProxyDatabaseConnectionManager databaseConnectionManager = mock(ProxyDatabaseConnectionManager.class);
            when(databaseConnectionManager.getConnections(anyString(), anyString(), anyInt(), anyInt(), any())).thenReturn(connections);
            when(connectionSession.getDatabaseConnectionManager()).thenReturn(databaseConnectionManager);
        }
        
        private Connection mockBackendConnection(final PreparedStatement preparedStatement, final SQLException ex) throws SQLException {
            Connection result = mock(Connection.class);
            if (null == ex) {
                when(result.prepareStatement(anyString())).thenReturn(preparedStatement);
            } else {
                when(result.prepareStatement(anyString())).thenThrow(ex);
            }
            return result;
        }
        
        private void mockMetadataTarget(final boolean mysqlFirst) {
            mockMetaData();
            ShardingSphereMetaData metaData = ProxyContext.getInstance().getContextManager().getMetaDataContexts().getMetaData();
            ShardingSphereDatabase database = mock(ShardingSphereDatabase.class);
            when(metaData.getDatabase("foo_db")).thenReturn(database);
            when(database.getRuleMetaData()).thenReturn(new RuleMetaData(Collections.emptyList()));
            ResourceMetaData resourceMetaData = mock(ResourceMetaData.class);
            when(database.getResourceMetaData()).thenReturn(resourceMetaData);
            StorageUnit firstStorageUnit = mock(StorageUnit.class, RETURNS_DEEP_STUBS);
            when(firstStorageUnit.getStorageType().getType()).thenReturn(mysqlFirst ? "MySQL" : "PostgreSQL");
            Map<String, StorageUnit> storageUnits = new HashMap<>(2, 1F);
            storageUnits.put("foo_ds", firstStorageUnit);
            storageUnits.put("bar_ds", otherStorageUnit);
            when(resourceMetaData.getStorageUnits()).thenReturn(storageUnits);
            if (mysqlFirst) {
                when(database.getName()).thenReturn("foo_db");
                when(database.getProtocolType()).thenReturn(TypedSPILoader.getService(DatabaseType.class, "MySQL"));
                SQLFederationRule federationRule = mock(SQLFederationRule.class);
                RuleMetaData globalRuleMetaData = metaData.getGlobalRuleMetaData();
                doReturn(federationRule).when(globalRuleMetaData).getSingleRule(SQLFederationRule.class);
            }
        }
        
        private MySQLServerPreparedStatement createMetadataPreparedStatement() {
            when(statementContext.getTablesContext().getDatabaseNames()).thenReturn(Collections.singleton("foo_db"));
            return new MySQLServerPreparedStatement("SELECT year_value FROM foo_table", statementContext, new HintValueContext());
        }
        
        private void mockNativePreparedStatement(final int driverMajorVersion) throws SQLException {
            when(connectionSession.getDatabaseConnectionManager()).thenReturn(connectionManager);
            when(connectionManager.getConnections("foo_db", "foo_ds", 0, 1, ConnectionMode.CONNECTION_STRICTLY)).thenReturn(Collections.singletonList(connection));
            when(connection.getMetaData().getDriverMajorVersion()).thenReturn(driverMajorVersion);
            when(connection.unwrap(JdbcConnection.class)).thenReturn(nativeConnection);
            when(nativeConnection.serverPrepareStatement("SELECT year_value FROM foo_table")).thenReturn(preparedStatement);
            when(preparedStatement.getConnection()).thenReturn(nativeConnection);
            when(DatabaseTypeFactory.get(nativeConnection.getMetaData())).thenReturn(TypedSPILoader.getService(DatabaseType.class, "MySQL"));
            ResultSetMetaData resultSetMetaData = mock(ResultSetMetaData.class);
            when(preparedStatement.getMetaData()).thenReturn(resultSetMetaData);
            when(resultSetMetaData.getColumnCount()).thenReturn(1);
            when(resultSetMetaData.getColumnName(1)).thenReturn("content");
            when(resultSetMetaData.getColumnLabel(1)).thenReturn("content");
            when(resultSetMetaData.getColumnType(1)).thenReturn(Types.DATE);
            when(resultSetMetaData.getColumnTypeName(1)).thenReturn("YEAR");
            when(resultSetMetaData.getColumnDisplaySize(1)).thenReturn(1024);
            when(resultSetMetaData.isNullable(1)).thenReturn(ResultSetMetaData.columnNullable);
            when(resultSetMetaData.getTableName(1)).thenReturn("");
        }
        
        private Connection mockNativeMetadataConnection() throws SQLException {
            mockMetaDataWithDatabase();
            ShardingSphereDatabase database = ProxyContext.getInstance().getContextManager().getMetaDataContexts().getMetaData().getDatabase("foo_db");
            when(database.getRuleMetaData()).thenReturn(new RuleMetaData(Collections.emptyList()));
            ResourceMetaData resourceMetaData = mock(ResourceMetaData.class);
            when(database.getResourceMetaData()).thenReturn(resourceMetaData);
            StorageUnit storageUnit = mock(StorageUnit.class, RETURNS_DEEP_STUBS);
            when(storageUnit.getStorageType().getType()).thenReturn("MySQL");
            when(resourceMetaData.getStorageUnits()).thenReturn(Collections.singletonMap("foo_ds", storageUnit));
            Connection result = mock(Connection.class, RETURNS_DEEP_STUBS);
            when(result.getMetaData().getDriverMajorVersion()).thenReturn(8);
            mockDatabaseConnectionManager(Collections.singletonList(result));
            return result;
        }
    }
    
    private static final class MetadataRouting {
        
        private MockedConstruction<SQLRouteEngine> router;
        
        private MockedConstruction<SQLRewriteEntry> rewriter;
        
        private MockedConstruction<SQLRouteEngine> mockMetadataRouter() {
            RouteContext routeContext = mock(RouteContext.class);
            router = mockConstruction(SQLRouteEngine.class, (mock, context) -> when(mock.route(any(), any(), any())).thenReturn(routeContext));
            return router;
        }
        
        private MockedConstruction<SQLRewriteEntry> mockMetadataRewriter(final Collection<ExecutionUnit> executionUnits) {
            when(ExecutionContextBuilder.build(any(), any(), any())).thenReturn(executionUnits);
            SQLRewriteResult rewriteResult = mock(SQLRewriteResult.class);
            rewriter = mockConstruction(SQLRewriteEntry.class, (mock, context) -> when(mock.rewrite(any(), any())).thenReturn(rewriteResult));
            return rewriter;
        }
        
        private Collection<ExecutionUnit> createMetadataExecutionUnits(final boolean multipleUnits) {
            Collection<ExecutionUnit> result = new ArrayList<>(2);
            result.add(new ExecutionUnit("foo_ds", new SQLUnit("SELECT year_value FROM foo_table", Collections.emptyList())));
            if (multipleUnits) {
                result.add(new ExecutionUnit("bar_ds", new SQLUnit("SELECT year_value FROM foo_table", Collections.emptyList())));
            }
            return result;
        }
    }
    
    private static final class MetadataPackets {
        
        private final Collection<MySQLPacket> localPackets = Collections.singletonList(new MySQLColumnDefinition41Packet(45, 0, "", "", "", "", "", 0, MySQLBinaryColumnType.DATE, 0, false));
        
        private int getColumnDefinitionType(final MySQLPacket packet) {
            ByteBuf byteBuf = Unpooled.buffer();
            MySQLPacketPayload payload = new MySQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
            try {
                ((MySQLColumnDefinition41Packet) packet).write(payload);
                for (int i = 0; i < 6; i++) {
                    payload.readStringLenenc();
                }
                payload.readIntLenenc();
                payload.skipReserved(6);
                return payload.readInt1();
            } finally {
                byteBuf.release();
            }
        }
    }
}
