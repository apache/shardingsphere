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

package org.apache.shardingsphere.proxy.backend.connector;

import com.google.common.collect.Multimap;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import lombok.SneakyThrows;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.config.mode.ModeConfiguration;
import org.apache.shardingsphere.infra.config.props.ConfigurationPropertyKey;
import org.apache.shardingsphere.infra.datasource.pool.CatalogSwitchableDataSource;
import org.apache.shardingsphere.infra.executor.sql.context.ExecutionUnit;
import org.apache.shardingsphere.infra.executor.sql.context.SQLUnit;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.ConnectionMode;
import org.apache.shardingsphere.infra.executor.sql.prepare.driver.jdbc.StatementOption;
import org.apache.shardingsphere.infra.instance.ComputeNodeInstanceContext;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.resource.unit.StorageUnit;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.metadata.statistics.ShardingSphereStatistics;
import org.apache.shardingsphere.infra.metadata.statistics.builder.ShardingSphereStatisticsFactory;
import org.apache.shardingsphere.infra.rule.ShardingSphereRule;
import org.apache.shardingsphere.infra.session.connection.transaction.TransactionConnectionContext;
import org.apache.shardingsphere.infra.session.connection.transaction.TransactionOptionReplayCallback;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.mode.manager.ContextManager;
import org.apache.shardingsphere.mode.metadata.MetaDataContexts;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.connection.ConnectionPostProcessor;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.datasource.JDBCBackendDataSource;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.statement.JDBCBackendStatement;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.transaction.ProxyBackendTransactionManager;
import org.apache.shardingsphere.proxy.backend.context.ProxyContext;
import org.apache.shardingsphere.proxy.backend.exception.BackendConnectionException;
import org.apache.shardingsphere.proxy.backend.handler.ProxyBackendHandler;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.backend.session.PreparedStatementCacheContext;
import org.apache.shardingsphere.proxy.backend.session.PreparedStatementCacheKey;
import org.apache.shardingsphere.proxy.backend.session.RequiredSessionVariableRecorder;
import org.apache.shardingsphere.proxy.backend.session.transaction.TransactionStatus;
import org.apache.shardingsphere.sql.parser.statement.core.enums.TransactionIsolationLevel;
import org.apache.shardingsphere.test.infra.framework.extension.mock.AutoMockExtension;
import org.apache.shardingsphere.test.infra.framework.extension.mock.StaticMockSettings;
import org.apache.shardingsphere.transaction.api.TransactionType;
import org.apache.shardingsphere.transaction.rule.TransactionRule;
import org.apache.shardingsphere.transaction.spi.TransactionHook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Answers;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.internal.configuration.plugins.Plugins;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.lang.reflect.Field;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(AutoMockExtension.class)
@StaticMockSettings(ProxyContext.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ProxyDatabaseConnectionManagerTest {
    
    private static final String SCHEMA_PATTERN = "schema_%s";
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "FIXTURE");
    
    @Mock
    private JDBCBackendDataSource backendDataSource;
    
    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ConnectionSession connectionSession;
    
    private StorageUnit storageUnit;
    
    private ProxyDatabaseConnectionManager databaseConnectionManager;
    
    @BeforeEach
    void setUp() {
        ContextManager contextManager = mockContextManager();
        when(ProxyContext.getInstance().getContextManager()).thenReturn(contextManager);
        when(ProxyContext.getInstance().getBackendDataSource()).thenReturn(backendDataSource);
        when(connectionSession.getConnectionContext().getTransactionContext()).thenReturn(new TransactionConnectionContext());
        when(connectionSession.getTransactionStatus()).thenReturn(new TransactionStatus());
        when(connectionSession.getUsedDatabaseName()).thenReturn(String.format(SCHEMA_PATTERN, 0));
        when(connectionSession.getCurrentPreparedStatementCacheKey()).thenReturn(Optional.empty());
        databaseConnectionManager = new ProxyDatabaseConnectionManager(connectionSession);
        when(connectionSession.getDatabaseConnectionManager()).thenReturn(databaseConnectionManager);
        JDBCBackendStatement backendStatement = new JDBCBackendStatement(connectionSession);
        when(connectionSession.getStatementManager()).thenReturn(backendStatement);
        when(connectionSession.getRequiredSessionVariableRecorder()).thenReturn(new RequiredSessionVariableRecorder());
    }
    
    private ContextManager mockContextManager() {
        ShardingSphereMetaData metaData = mock(ShardingSphereMetaData.class, RETURNS_DEEP_STUBS);
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        storageUnit = mock(StorageUnit.class);
        when(storageUnit.getStorageType()).thenReturn(databaseType);
        when(database.getResourceMetaData().getStorageUnits()).thenReturn(Collections.singletonMap("foo_ds", storageUnit));
        when(database.getProtocolType()).thenReturn(databaseType);
        when(metaData.getDatabase("foo_db")).thenReturn(database);
        when(metaData.getAllDatabases()).thenReturn(Collections.singleton(database));
        when(metaData.getProps().<Integer>getValue(ConfigurationPropertyKey.KERNEL_EXECUTOR_SIZE)).thenReturn(0);
        TransactionRule transactionRule = mock(TransactionRule.class);
        when(transactionRule.getDefaultType()).thenReturn(TransactionType.LOCAL);
        when(metaData.getGlobalRuleMetaData()).thenReturn(new RuleMetaData(Collections.singletonList(transactionRule)));
        ComputeNodeInstanceContext computeNodeInstanceContext = mock(ComputeNodeInstanceContext.class);
        when(computeNodeInstanceContext.getModeConfiguration()).thenReturn(mock(ModeConfiguration.class));
        return new ContextManager(new MetaDataContexts(metaData, ShardingSphereStatisticsFactory.create(metaData, new ShardingSphereStatistics())), computeNodeInstanceContext, mock(), mock());
    }
    
    @AfterEach
    void clean() throws ReflectiveOperationException {
        Field field = ProxyContext.class.getDeclaredField("backendDataSource");
        Object datasource = field.getType().getDeclaredConstructor().newInstance();
        Plugins.getMemberAccessor().set(field, ProxyContext.getInstance(), datasource);
    }
    
    @Test
    void assertGetConnectionCacheIsEmpty() throws SQLException {
        connectionSession.getTransactionStatus().setInTransaction(true);
        when(backendDataSource.getConnections(anyString(), anyString(), eq(2), any(), any())).thenReturn(MockConnectionUtils.mockNewConnections(2));
        List<Connection> actualConnections = databaseConnectionManager.getConnections("foo_db", "ds1", 0, 2, ConnectionMode.MEMORY_STRICTLY);
        assertThat(actualConnections.size(), is(2));
        assertThat(databaseConnectionManager.getConnectionSize(), is(2));
        assertTrue(connectionSession.getTransactionStatus().isInTransaction());
    }
    
    @Test
    void assertGetConnectionsWithNullDatabaseName() {
        NullPointerException actualException = assertThrows(NullPointerException.class, () -> databaseConnectionManager.getConnections(null, "ds1", 0, 1, ConnectionMode.MEMORY_STRICTLY));
        assertThat(actualException.getMessage(), is("Current database name is null."));
    }
    
    @Test
    void assertGetConnectionSizeLessThanCache() throws SQLException {
        connectionSession.getTransactionStatus().setInTransaction(true);
        MockConnectionUtils.setCachedConnections(databaseConnectionManager, "ds1", 10);
        List<Connection> actualConnections = databaseConnectionManager.getConnections(connectionSession.getUsedDatabaseName(), "ds1", 0, 2, ConnectionMode.MEMORY_STRICTLY);
        assertThat(actualConnections.size(), is(2));
        assertThat(databaseConnectionManager.getConnectionSize(), is(10));
        assertTrue(connectionSession.getTransactionStatus().isInTransaction());
    }
    
    @Test
    void assertGetConnectionSizeGreaterThanCache() throws SQLException {
        connectionSession.getTransactionStatus().setInTransaction(true);
        MockConnectionUtils.setCachedConnections(databaseConnectionManager, "ds1", 10);
        when(backendDataSource.getConnections(anyString(), anyString(), eq(2), any(), any())).thenReturn(MockConnectionUtils.mockNewConnections(2));
        List<Connection> actualConnections = databaseConnectionManager.getConnections(connectionSession.getUsedDatabaseName(), "ds1", 0, 12, ConnectionMode.MEMORY_STRICTLY);
        assertThat(actualConnections.size(), is(12));
        assertThat(databaseConnectionManager.getConnectionSize(), is(12));
        assertTrue(connectionSession.getTransactionStatus().isInTransaction());
    }
    
    @Test
    void assertGetConnectionWithConnectionPostProcessors() throws SQLException {
        connectionSession.getTransactionStatus().setInTransaction(true);
        connectionSession.getConnectionContext().getTransactionContext().beginTransaction(TransactionType.LOCAL.name(), null);
        when(backendDataSource.getConnections(anyString(), anyString(), eq(2), any(), any())).thenReturn(MockConnectionUtils.mockNewConnections(2));
        setConnectionPostProcessors();
        List<Connection> actualConnections = databaseConnectionManager.getConnections("foo_db", "ds1", 0, 2, ConnectionMode.MEMORY_STRICTLY);
        verify(databaseConnectionManager.getConnectionPostProcessors().iterator().next(), times(2)).process(any());
        assertThat(actualConnections.size(), is(2));
        assertTrue(connectionSession.getTransactionStatus().isInTransaction());
    }
    
    @SneakyThrows(ReflectiveOperationException.class)
    private void setConnectionPostProcessors() {
        ConnectionPostProcessor connectionPostProcessor = mock(ConnectionPostProcessor.class);
        Collection<ConnectionPostProcessor> connectionPostProcessors = new LinkedList<>();
        connectionPostProcessors.add(connectionPostProcessor);
        Plugins.getMemberAccessor().set(ProxyDatabaseConnectionManager.class.getDeclaredField("connectionPostProcessors"), databaseConnectionManager, connectionPostProcessors);
    }
    
    @Test
    void assertGetConnectionWithTransactionHook() throws SQLException {
        connectionSession.getTransactionStatus().setInTransaction(true);
        ShardingSphereRule rule = mock(ShardingSphereRule.class);
        TransactionHook transactionHook = mock(TransactionHook.class);
        setTransactionHooks(Collections.singletonMap(rule, transactionHook));
        when(backendDataSource.getConnections(anyString(), anyString(), eq(1), any(), any())).thenReturn(MockConnectionUtils.mockNewConnections(1));
        databaseConnectionManager.getConnections("foo_db", "ds1", 0, 1, ConnectionMode.MEMORY_STRICTLY);
        verify(transactionHook).afterCreateConnections(eq(rule), any(), anyList(), any());
    }
    
    @SneakyThrows(ReflectiveOperationException.class)
    private void setTransactionHooks(final Map<ShardingSphereRule, TransactionHook> transactionHooks) {
        Plugins.getMemberAccessor().set(ProxyDatabaseConnectionManager.class.getDeclaredField("transactionHooks"), databaseConnectionManager, transactionHooks);
    }
    
    @Test
    void assertGetConnectionWithReplayTransactionOptions() throws SQLException {
        when(connectionSession.isReadOnly()).thenReturn(true);
        when(connectionSession.getIsolationLevel()).thenReturn(Optional.of(TransactionIsolationLevel.READ_UNCOMMITTED));
        Connection connection = mock(Connection.class);
        when(backendDataSource.getConnections(anyString(), anyString(), eq(1), any(), any())).thenAnswer(invocation -> {
            invocation.getArgument(4, TransactionOptionReplayCallback.class).replay(connection);
            return Collections.singletonList(connection);
        });
        databaseConnectionManager.getConnections("foo_db", "ds1", 0, 1, ConnectionMode.MEMORY_STRICTLY);
        verify(connection).setReadOnly(true);
        verify(connection).setTransactionIsolation(anyInt());
    }
    
    @SuppressWarnings("unchecked")
    @Test
    void assertCloseConnectionsCorrectlyWhenNotForceRollback() throws ReflectiveOperationException, SQLException {
        Multimap<String, Connection> cachedConnections = (Multimap<String, Connection>) Plugins.getMemberAccessor()
                .get(ProxyDatabaseConnectionManager.class.getDeclaredField("cachedConnections"), databaseConnectionManager);
        Connection connection = prepareCachedConnections();
        databaseConnectionManager.closeConnections(false);
        verify(connection).close();
        assertTrue(cachedConnections.isEmpty());
        verifyConnectionPostProcessorsEmpty();
    }
    
    @Test
    void assertCloseConnectionsClosesPreparedStatementCache() throws SQLException {
        PreparedStatementCacheContext cacheContext = new PreparedStatementCacheContext(8);
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        Connection connection = prepareCachedConnections();
        cacheContext.getOrCreate(connection, "SELECT 1", false, new PreparedStatementCacheKey("statement-1"), () -> preparedStatement);
        when(connectionSession.getPreparedStatementCacheContext()).thenReturn(cacheContext);
        databaseConnectionManager.closeConnections(false);
        verify(preparedStatement).close();
        assertThat(cacheContext.size(), is(0));
    }
    
    @SuppressWarnings("unchecked")
    @SneakyThrows(ReflectiveOperationException.class)
    private void verifyConnectionPostProcessorsEmpty() {
        Collection<ConnectionPostProcessor> connectionPostProcessors = (Collection<ConnectionPostProcessor>) Plugins.getMemberAccessor()
                .get(ProxyDatabaseConnectionManager.class.getDeclaredField("connectionPostProcessors"), databaseConnectionManager);
        assertTrue(connectionPostProcessors.isEmpty());
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("closeConnectionsWithForceRollbackArguments")
    void assertCloseConnectionsWithForceRollback(final String scenario, final boolean inTransaction, final boolean rollbackFailed, final int expectedRollbackCount,
                                                 final boolean expectedAbort) throws SQLException {
        connectionSession.getTransactionStatus().setInTransaction(inTransaction);
        Connection connection = prepareCachedConnections();
        if (rollbackFailed) {
            doThrow(new SQLException("")).when(connection).rollback();
        }
        Collection<SQLException> actualExceptions = databaseConnectionManager.closeConnections(true);
        verify(connection, times(expectedRollbackCount)).rollback();
        if (expectedAbort) {
            assertThat(actualExceptions.size(), is(1));
            verify(connection).abort(any());
            verify(connection, never()).close();
        } else {
            assertTrue(actualExceptions.isEmpty());
            verify(connection).close();
        }
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("closeConnectionsWithCloseExceptionArguments")
    void assertCloseConnectionsWithCloseException(final String scenario, final boolean connectionClosed, final boolean checkClosedFailed, final int expectedExceptionCount) throws SQLException {
        Connection connection = prepareCachedConnections();
        SQLException expectedException = new SQLException("");
        doThrow(expectedException).when(connection).close();
        if (checkClosedFailed) {
            when(connection.isClosed()).thenThrow(new SQLException(""));
        } else {
            when(connection.isClosed()).thenReturn(connectionClosed);
        }
        Collection<SQLException> actualExceptions = databaseConnectionManager.closeConnections(false);
        assertThat(actualExceptions.size(), is(expectedExceptionCount));
        if (1 == expectedExceptionCount) {
            assertThat(actualExceptions.iterator().next(), sameInstance(expectedException));
        }
    }
    
    @Test
    void assertCreateStorageResourceCorrectlyWhenConnectionModeMemoryStrictly() throws SQLException {
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        when(connection.createStatement()).thenReturn(statement);
        JDBCBackendStatement backendStatement = (JDBCBackendStatement) connectionSession.getStatementManager();
        assertThat(backendStatement.createStorageResource(connection, ConnectionMode.MEMORY_STRICTLY, null, connectionSession.getProtocolType()), is(statement));
        verify(connection).createStatement();
    }
    
    @Test
    void assertGetConnectionsAndReplaySessionVariables() throws SQLException {
        connectionSession.getRequiredSessionVariableRecorder().setVariable("key", "value");
        when(connectionSession.getProtocolType()).thenReturn(TypedSPILoader.getService(DatabaseType.class, "PostgreSQL"));
        ProxyContext proxyContext = mock(ProxyContext.class, RETURNS_DEEP_STUBS);
        when(ProxyContext.getInstance()).thenReturn(proxyContext);
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        when(connection.getMetaData().getDatabaseProductName()).thenReturn("PostgreSQL");
        when(proxyContext.getBackendDataSource().getConnections(anyString(), anyString(), anyInt(), any(ConnectionMode.class), any())).thenReturn(Collections.singletonList(connection));
        List<Connection> actualConnections = databaseConnectionManager.getConnections("foo_db", "", 0, 1, ConnectionMode.CONNECTION_STRICTLY);
        Connection actualConnection = actualConnections.get(0);
        verify(actualConnection.createStatement()).execute("SET key=value");
    }
    
    @Test
    void assertGetConnectionsWithoutReplayingVariablesForDifferentDatabaseType() throws SQLException {
        connectionSession.getRequiredSessionVariableRecorder().setVariable("collation_connection", "'utf8mb4_unicode_ci'");
        when(connectionSession.getProtocolType()).thenReturn(TypedSPILoader.getService(DatabaseType.class, "MySQL"));
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        when(connection.getMetaData().getDatabaseProductName()).thenReturn("PostgreSQL");
        when(backendDataSource.getConnections(anyString(), anyString(), eq(1), any(), any())).thenReturn(Collections.singletonList(connection));
        assertThat(databaseConnectionManager.getConnections("foo_db", "ds1", 0, 1, ConnectionMode.CONNECTION_STRICTLY), is(Collections.singletonList(connection)));
        verify(connection, never()).createStatement();
    }
    
    @Test
    void assertGetConnectionsAndReplaySessionVariablesForBranchProtocol() throws SQLException {
        connectionSession.getRequiredSessionVariableRecorder().setVariable("collation_connection", "'utf8mb4_unicode_ci'");
        DatabaseType branchProtocolType = mock(DatabaseType.class);
        when(branchProtocolType.getTrunkDatabaseType()).thenReturn(Optional.of(TypedSPILoader.getService(DatabaseType.class, "MySQL")));
        when(connectionSession.getProtocolType()).thenReturn(branchProtocolType);
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        when(connection.getMetaData().getDatabaseProductName()).thenReturn("MySQL");
        when(backendDataSource.getConnections(anyString(), anyString(), eq(1), any(), any())).thenReturn(Collections.singletonList(connection));
        assertThat(databaseConnectionManager.getConnections("foo_db", "ds1", 0, 1, ConnectionMode.CONNECTION_STRICTLY), is(Collections.singletonList(connection)));
        verify(connection.createStatement()).execute("SET collation_connection='utf8mb4_unicode_ci'");
    }
    
    @Test
    void assertGetConnectionsWithoutReplaySQL() throws SQLException {
        connectionSession.getRequiredSessionVariableRecorder().setVariable("key", "value");
        when(connectionSession.getProtocolType()).thenReturn(databaseType);
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        when(connection.getMetaData().getDatabaseProductName()).thenReturn(databaseType.getType());
        when(backendDataSource.getConnections(anyString(), anyString(), eq(1), any(), any())).thenReturn(Collections.singletonList(connection));
        assertThat(databaseConnectionManager.getConnections("foo_db", "ds1", 0, 1, ConnectionMode.CONNECTION_STRICTLY), is(Collections.singletonList(connection)));
        verify(connection, never()).createStatement();
    }
    
    @Test
    void assertGetCachedConnectionsAndReplayDirtySessionVariables() throws SQLException {
        connectionSession.getRequiredSessionVariableRecorder().setVariable("key", "value");
        when(connectionSession.getProtocolType()).thenReturn(TypedSPILoader.getService(DatabaseType.class, "PostgreSQL"));
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        when(connection.getMetaData().getDatabaseProductName()).thenReturn("PostgreSQL");
        databaseConnectionManager.getCachedConnections().put("foo_db.ds1", connection);
        databaseConnectionManager.markSessionVariablesDirty();
        assertThat(databaseConnectionManager.getConnections("foo_db", "ds1", 0, 1, ConnectionMode.CONNECTION_STRICTLY), is(Collections.singletonList(connection)));
        verify(connection.createStatement()).execute("SET key=value");
    }
    
    @Test
    void assertGetCachedConnectionsAndFailedToReplayDirtySessionVariables() throws SQLException {
        connectionSession.getRequiredSessionVariableRecorder().setVariable("key", "value");
        when(connectionSession.getProtocolType()).thenReturn(TypedSPILoader.getService(DatabaseType.class, "PostgreSQL"));
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        when(connection.getMetaData().getDatabaseProductName()).thenReturn("PostgreSQL");
        SQLException expectedException = new SQLException("");
        when(connection.createStatement().execute("SET key=value")).thenThrow(expectedException);
        databaseConnectionManager.getCachedConnections().put("foo_db.ds1", connection);
        databaseConnectionManager.markSessionVariablesDirty();
        assertThat(assertThrows(SQLException.class, () -> databaseConnectionManager.getConnections("foo_db", "ds1", 0, 1, ConnectionMode.CONNECTION_STRICTLY)), is(expectedException));
        verify(connection).close();
        assertThat(databaseConnectionManager.getConnectionSize(), is(0));
    }
    
    @Test
    void assertGetCachedConnectionsAndFailedToReplayDirtySessionVariablesWithTableLocked() throws SQLException {
        connectionSession.getRequiredSessionVariableRecorder().setVariable("key", "value");
        when(connectionSession.getProtocolType()).thenReturn(TypedSPILoader.getService(DatabaseType.class, "PostgreSQL"));
        TransactionStatus transactionStatus = new TransactionStatus();
        transactionStatus.setInTransaction(true);
        transactionStatus.setTableLocked(true);
        transactionStatus.setTableLockedDataSourceNames(Collections.singleton("ds1"));
        when(connectionSession.getTransactionStatus()).thenReturn(transactionStatus);
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        when(connection.getMetaData().getDatabaseProductName()).thenReturn("PostgreSQL");
        SQLException expectedException = new SQLException("");
        when(connection.createStatement().execute("SET key=value")).thenThrow(expectedException);
        databaseConnectionManager.getCachedConnections().put("foo_db.ds1", connection);
        databaseConnectionManager.markSessionVariablesDirty();
        assertThat(assertThrows(SQLException.class, () -> databaseConnectionManager.getConnections("foo_db", "ds1", 0, 1, ConnectionMode.CONNECTION_STRICTLY)), is(expectedException));
        InOrder inOrder = inOrder(connection, connection.createStatement());
        inOrder.verify(connection).rollback();
        inOrder.verify(connection.createStatement()).execute("UNLOCK TABLES");
        inOrder.verify(connection).close();
        assertThat(databaseConnectionManager.getConnectionSize(), is(0));
    }
    
    @Test
    void assertGetCachedConnectionsAndFailedToRollbackDroppedConnection() throws SQLException {
        connectionSession.getRequiredSessionVariableRecorder().setVariable("key", "value");
        when(connectionSession.getProtocolType()).thenReturn(TypedSPILoader.getService(DatabaseType.class, "PostgreSQL"));
        TransactionStatus transactionStatus = new TransactionStatus();
        transactionStatus.setInTransaction(true);
        transactionStatus.setTableLocked(true);
        transactionStatus.setTableLockedDataSourceNames(Collections.singleton("ds1"));
        when(connectionSession.getTransactionStatus()).thenReturn(transactionStatus);
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        when(connection.getMetaData().getDatabaseProductName()).thenReturn("PostgreSQL");
        Statement statement = connection.createStatement();
        when(statement.execute("SET key=value")).thenThrow(new SQLException(""));
        doThrow(new SQLException("")).when(connection).rollback();
        databaseConnectionManager.getCachedConnections().put("foo_db.ds1", connection);
        databaseConnectionManager.markSessionVariablesDirty();
        assertThrows(SQLException.class, () -> databaseConnectionManager.getConnections("foo_db", "ds1", 0, 1, ConnectionMode.CONNECTION_STRICTLY));
        verify(statement, never()).execute("UNLOCK TABLES");
        verify(connection, never()).close();
        verify(connection).abort(any());
        assertThat(databaseConnectionManager.getConnectionSize(), is(0));
    }
    
    @Test
    void assertGetCachedConnectionsAndFailedToUnlockDroppedConnections() throws SQLException {
        connectionSession.getRequiredSessionVariableRecorder().setVariable("key", "value");
        when(connectionSession.getProtocolType()).thenReturn(TypedSPILoader.getService(DatabaseType.class, "PostgreSQL"));
        TransactionStatus transactionStatus = new TransactionStatus();
        transactionStatus.setTableLocked(true);
        transactionStatus.setTableLockedDataSourceNames(Collections.singleton("ds1"));
        when(connectionSession.getTransactionStatus()).thenReturn(transactionStatus);
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        when(connection.getMetaData().getDatabaseProductName()).thenReturn("PostgreSQL");
        when(connection.createStatement().execute("SET key=value")).thenThrow(new SQLException(""));
        when(connection.createStatement().execute("UNLOCK TABLES")).thenThrow(new SQLException(""));
        databaseConnectionManager.getCachedConnections().put("foo_db.ds1", connection);
        databaseConnectionManager.markSessionVariablesDirty();
        assertThrows(SQLException.class, () -> databaseConnectionManager.getConnections("foo_db", "ds1", 0, 1, ConnectionMode.CONNECTION_STRICTLY));
        verify(connection).abort(any());
        assertThat(databaseConnectionManager.getConnectionSize(), is(0));
    }
    
    @Test
    void assertGetConnectionsWithEmptyConnectionAndSessionVariables() throws SQLException {
        connectionSession.getRequiredSessionVariableRecorder().setVariable("key", "value");
        when(backendDataSource.getConnections(anyString(), anyString(), eq(1), any(), any())).thenReturn(Collections.emptyList());
        assertThrows(IndexOutOfBoundsException.class, () -> databaseConnectionManager.getConnections("foo_db", "ds1", 0, 1, ConnectionMode.CONNECTION_STRICTLY));
    }
    
    @SuppressWarnings("JDBCResourceOpenedButNotSafelyClosed")
    @Test
    void assertGetConnectionsAndFailedToReplaySessionVariables() throws SQLException {
        connectionSession.getRequiredSessionVariableRecorder().setVariable("key", "value");
        when(connectionSession.getProtocolType()).thenReturn(TypedSPILoader.getService(DatabaseType.class, "PostgreSQL"));
        Connection connection = null;
        SQLException expectedException = new SQLException("");
        try {
            connection = mock(Connection.class, RETURNS_DEEP_STUBS);
            when(connection.getMetaData().getDatabaseProductName()).thenReturn("PostgreSQL");
            when(connection.createStatement().execute("SET key=value")).thenThrow(expectedException);
            when(ProxyContext.getInstance().getBackendDataSource().getConnections(anyString(), anyString(), anyInt(), any(ConnectionMode.class), any()))
                    .thenReturn(Collections.singletonList(connection));
            databaseConnectionManager.getConnections("foo_db", "", 0, 1, ConnectionMode.CONNECTION_STRICTLY);
        } catch (final SQLException ex) {
            assertThat(ex, is(expectedException));
            verify(connection).close();
        }
    }
    
    @Test
    void assertGetConnectionsAndFailedToGetReplayDatabaseType() throws SQLException {
        connectionSession.getRequiredSessionVariableRecorder().setVariable("key", "value");
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        SQLException expectedException = new SQLException("");
        when(connection.getMetaData().getDatabaseProductName()).thenThrow(expectedException);
        when(backendDataSource.getConnections(anyString(), anyString(), eq(1), any(), any())).thenReturn(Collections.singletonList(connection));
        assertThat(assertThrows(SQLException.class, () -> databaseConnectionManager.getConnections("foo_db", "ds1", 0, 1, ConnectionMode.CONNECTION_STRICTLY)), is(expectedException));
        verify(connection).close();
    }
    
    @SuppressWarnings("JDBCResourceOpenedButNotSafelyClosed")
    @Test
    void assertGetConnectionsAndFailedToReleaseConnection() throws SQLException {
        connectionSession.getRequiredSessionVariableRecorder().setVariable("key", "value");
        when(connectionSession.getProtocolType()).thenReturn(TypedSPILoader.getService(DatabaseType.class, "PostgreSQL"));
        SQLException expectedException = new SQLException("");
        SQLException expectedNextException = new SQLException("");
        Connection firstConnection = mock(Connection.class, RETURNS_DEEP_STUBS);
        Connection secondConnection = mock(Connection.class, RETURNS_DEEP_STUBS);
        when(firstConnection.getMetaData().getDatabaseProductName()).thenReturn("PostgreSQL");
        when(firstConnection.createStatement().execute("SET key=value")).thenThrow(expectedException);
        when(secondConnection.getMetaData().getDatabaseProductName()).thenReturn("PostgreSQL");
        doThrow(expectedNextException).when(secondConnection).close();
        when(ProxyContext.getInstance().getBackendDataSource().getConnections(anyString(), anyString(), anyInt(), any(ConnectionMode.class), any()))
                .thenReturn(Arrays.asList(firstConnection, secondConnection));
        SQLException actualException = assertThrows(SQLException.class, () -> databaseConnectionManager.getConnections("foo_db", "", 0, 2, ConnectionMode.CONNECTION_STRICTLY));
        assertThat(actualException, is(expectedException));
        assertThat(actualException.getNextException(), is(expectedNextException));
    }
    
    @Test
    void assertGetConnectionsWithoutTransactions() throws SQLException {
        connectionSession.getTransactionStatus().setInTransaction(false);
        List<Connection> connections = MockConnectionUtils.mockNewConnections(1);
        when(backendDataSource.getConnections(anyString(), anyString(), eq(1), any(), any())).thenReturn(connections);
        List<Connection> fetchedConnections = databaseConnectionManager.getConnections(connectionSession.getUsedDatabaseName(), "ds1", 0, 1, null);
        assertThat(fetchedConnections.size(), is(1));
        assertTrue(fetchedConnections.contains(connections.get(0)));
        assertConnectionsCached(connectionSession.getUsedDatabaseName() + ".ds1", connections);
    }
    
    @SuppressWarnings("unchecked")
    @SneakyThrows(ReflectiveOperationException.class)
    private void assertConnectionsCached(final String dataSourceName, final Collection<Connection> connections) {
        Multimap<String, Connection> cachedConnections = (Multimap<String, Connection>) Plugins.getMemberAccessor()
                .get(ProxyDatabaseConnectionManager.class.getDeclaredField("cachedConnections"), databaseConnectionManager);
        assertTrue(cachedConnections.containsKey(dataSourceName));
        assertThat(connections.toArray(), is(cachedConnections.get(dataSourceName).toArray()));
    }
    
    @Test
    void assertGetConnectionWithConnectionOffset() throws SQLException {
        when(backendDataSource.getConnections(anyString(), anyString(), eq(1), any(), any())).thenReturn(MockConnectionUtils.mockNewConnections(1));
        assertThat(databaseConnectionManager.getConnections("foo_db", "ds1", 0, 1, ConnectionMode.MEMORY_STRICTLY),
                is(databaseConnectionManager.getConnections("foo_db", "ds1", 0, 1, ConnectionMode.MEMORY_STRICTLY)));
        when(backendDataSource.getConnections(anyString(), anyString(), eq(1), any(), any())).thenReturn(MockConnectionUtils.mockNewConnections(1));
        assertThat(databaseConnectionManager.getConnections("foo_db", "ds1", 1, 1, ConnectionMode.MEMORY_STRICTLY),
                is(databaseConnectionManager.getConnections("foo_db", "ds1", 1, 1, ConnectionMode.MEMORY_STRICTLY)));
        when(backendDataSource.getConnections(anyString(), anyString(), eq(1), any(), any())).thenReturn(MockConnectionUtils.mockNewConnections(1));
        assertThat(databaseConnectionManager.getConnections("foo_db", "ds1", 0, 1, ConnectionMode.MEMORY_STRICTLY),
                not(databaseConnectionManager.getConnections("foo_db", "ds1", 1, 1, ConnectionMode.MEMORY_STRICTLY)));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("handleAutoCommitArguments")
    void assertHandleAutoCommit(final String scenario, final boolean autoCommit, final boolean inTransaction, final int expectedTransactionManagerCount) throws SQLException {
        when(connectionSession.isAutoCommit()).thenReturn(autoCommit);
        connectionSession.getTransactionStatus().setInTransaction(inTransaction);
        try (MockedConstruction<ProxyBackendTransactionManager> mockedConstruction = mockConstruction(ProxyBackendTransactionManager.class)) {
            databaseConnectionManager.handleAutoCommit();
            assertThat(mockedConstruction.constructed().size(), is(expectedTransactionManagerCount));
            if (1 == expectedTransactionManagerCount) {
                verify(mockedConstruction.constructed().get(0)).begin();
            }
        }
    }
    
    @Test
    void assertAddDatabaseProxyConnector() {
        ProxyBackendHandler expectedEngine = mock(DatabaseProxyConnector.class);
        databaseConnectionManager.add(expectedEngine);
        Collection<ProxyBackendHandler> actual = getProxyBackendHandlers();
        assertThat(actual.size(), is(1));
        assertThat(actual.iterator().next(), is(expectedEngine));
    }
    
    @Test
    void assertMarkDatabaseProxyConnectorInUse() {
        ProxyBackendHandler expectedEngine = mock(DatabaseProxyConnector.class);
        databaseConnectionManager.add(expectedEngine);
        databaseConnectionManager.markResourceInUse(expectedEngine);
        Collection<ProxyBackendHandler> actual = getInUseProxyBackendHandlers();
        assertThat(actual.size(), is(1));
        assertThat(actual.iterator().next(), is(expectedEngine));
    }
    
    @Test
    void assertUnmarkInUseDatabaseProxyConnector() {
        ProxyBackendHandler engine = mock(DatabaseProxyConnector.class);
        Collection<ProxyBackendHandler> actual = getInUseProxyBackendHandlers();
        actual.add(engine);
        databaseConnectionManager.unmarkResourceInUse(engine);
        assertTrue(actual.isEmpty());
    }
    
    @Test
    void assertRemoveDatabaseProxyConnectorResource() {
        ProxyBackendHandler engine = mock(DatabaseProxyConnector.class);
        Collection<ProxyBackendHandler> backendHandlers = getProxyBackendHandlers();
        Collection<ProxyBackendHandler> inUseProxyBackendHandlers = getInUseProxyBackendHandlers();
        backendHandlers.add(engine);
        inUseProxyBackendHandlers.add(engine);
        databaseConnectionManager.removeResource(engine);
        assertFalse(backendHandlers.contains(engine));
        assertFalse(inUseProxyBackendHandlers.contains(engine));
    }
    
    @Test
    void assertCloseHandlers() throws SQLException {
        ProxyBackendHandler engine = mock(DatabaseProxyConnector.class);
        ProxyBackendHandler inUseEngine = mock(DatabaseProxyConnector.class);
        SQLException expectedException = mock(SQLException.class);
        doThrow(expectedException).when(engine).close();
        Collection<ProxyBackendHandler> backendHandlers = getProxyBackendHandlers();
        Collection<ProxyBackendHandler> inUseProxyBackendHandlers = getInUseProxyBackendHandlers();
        backendHandlers.add(engine);
        backendHandlers.add(inUseEngine);
        inUseProxyBackendHandlers.add(inUseEngine);
        Collection<SQLException> actual = databaseConnectionManager.closeHandlers(false);
        assertThat(actual.size(), is(1));
        assertThat(actual.iterator().next(), sameInstance(expectedException));
        assertThat(inUseProxyBackendHandlers.size(), is(1));
        assertThat(backendHandlers.size(), is(1));
        verify(engine).close();
        databaseConnectionManager.closeHandlers(true);
        verify(inUseEngine).close();
        assertTrue(backendHandlers.isEmpty());
        assertTrue(inUseProxyBackendHandlers.isEmpty());
    }
    
    @Test
    void assertCloseExecutionResourcesNotInTransaction() throws BackendConnectionException, SQLException {
        ProxyBackendHandler notInUseHandler = mock(ProxyBackendHandler.class);
        ProxyBackendHandler inUseHandler = mock(ProxyBackendHandler.class);
        getProxyBackendHandlers().addAll(Arrays.asList(notInUseHandler, inUseHandler));
        getInUseProxyBackendHandlers().add(inUseHandler);
        Connection cachedConnection = prepareCachedConnections();
        databaseConnectionManager.closeExecutionResources();
        verify(cachedConnection).close();
        assertTrue(getProxyBackendHandlers().isEmpty());
        assertTrue(getInUseProxyBackendHandlers().isEmpty());
        verify(notInUseHandler).close();
        verify(inUseHandler).close();
    }
    
    @Test
    void assertCloseExecutionResourcesInTransaction() throws BackendConnectionException {
        connectionSession.getTransactionStatus().setInTransaction(true);
        ProxyBackendHandler notInUseHandler = mock(ProxyBackendHandler.class);
        ProxyBackendHandler inUseHandler = mock(ProxyBackendHandler.class);
        getProxyBackendHandlers().addAll(Arrays.asList(notInUseHandler, inUseHandler));
        getInUseProxyBackendHandlers().add(inUseHandler);
        Connection cachedConnection = prepareCachedConnections();
        databaseConnectionManager.closeExecutionResources();
        verifyNoInteractions(inUseHandler, cachedConnection);
        assertThat(getProxyBackendHandlers(), is(Collections.singleton(inUseHandler)));
        assertThat(getInUseProxyBackendHandlers(), is(Collections.singleton(inUseHandler)));
    }
    
    @Test
    void assertCloseExecutionResourcesWhenTableLocked() throws BackendConnectionException, SQLException {
        connectionSession.getTransactionStatus().setTableLocked(true);
        Connection cachedConnection = prepareCachedConnections();
        databaseConnectionManager.closeExecutionResources();
        verify(cachedConnection, never()).close();
        assertThat(databaseConnectionManager.getConnectionSize(), is(1));
    }
    
    @Test
    void assertCloseConnectionsReleasesTableLocks() throws SQLException {
        connectionSession.getTransactionStatus().setTableLocked(true);
        connectionSession.getTransactionStatus().setTableLockedDataSourceNames(Collections.singleton("ignoredDataSourceName"));
        Connection connection = prepareCachedConnections();
        Statement statement = mock(Statement.class);
        when(connection.createStatement()).thenReturn(statement);
        databaseConnectionManager.closeConnections(false);
        verify(statement).execute("UNLOCK TABLES");
        verify(connection).close();
        assertFalse(connectionSession.getTransactionStatus().isTableLocked());
    }
    
    @Test
    void assertReleaseTableLocks() throws SQLException {
        connectionSession.getTransactionStatus().setTableLocked(true);
        connectionSession.getTransactionStatus().setTableLockedDataSourceNames(Collections.singleton("ignoredDataSourceName"));
        Connection connection = prepareCachedConnections();
        Statement statement = mock(Statement.class);
        when(connection.createStatement()).thenReturn(statement);
        Collection<SQLException> actual = databaseConnectionManager.releaseTableLocks();
        assertTrue(actual.isEmpty());
        verify(statement).execute("UNLOCK TABLES");
        assertFalse(connectionSession.getTransactionStatus().isTableLocked());
    }
    
    @Test
    void assertReleaseTableLocksWithException() throws SQLException {
        connectionSession.getTransactionStatus().setTableLocked(true);
        connectionSession.getTransactionStatus().setTableLockedDataSourceNames(Collections.singleton("ignoredDataSourceName"));
        Connection connection = prepareCachedConnections();
        Statement statement = mock(Statement.class);
        SQLException expectedException = new SQLException("");
        when(connection.createStatement()).thenReturn(statement);
        when(statement.execute("UNLOCK TABLES")).thenThrow(expectedException);
        Collection<SQLException> actual = databaseConnectionManager.releaseTableLocks();
        assertThat(actual.size(), is(1));
        assertThat(actual.iterator().next(), sameInstance(expectedException));
        assertTrue(connectionSession.getTransactionStatus().isTableLocked());
        assertThat(connectionSession.getTransactionStatus().getTableLockedDataSourceNames(), is(Collections.singleton("ignoredDataSourceName")));
    }
    
    @Test
    void assertReleaseTableLocksKeepsOwnershipOfFailedDataSource() throws SQLException {
        connectionSession.getTransactionStatus().setTableLocked(true);
        connectionSession.getTransactionStatus().setTableLockedDataSourceNames(new LinkedHashSet<>(Arrays.asList("ignoredDataSourceName", "unlockedDataSourceName")));
        Connection failedConnection = prepareCachedConnections();
        Statement failedStatement = mock(Statement.class);
        when(failedConnection.createStatement()).thenReturn(failedStatement);
        when(failedStatement.execute("UNLOCK TABLES")).thenThrow(new SQLException(""));
        Connection unlockedConnection = prepareCachedConnections("unlockedDataSourceName");
        Statement unlockedStatement = mock(Statement.class);
        when(unlockedConnection.createStatement()).thenReturn(unlockedStatement);
        Collection<SQLException> actual = databaseConnectionManager.releaseTableLocks();
        assertThat(actual.size(), is(1));
        verify(unlockedStatement).execute("UNLOCK TABLES");
        assertTrue(connectionSession.getTransactionStatus().isTableLocked());
        assertThat(connectionSession.getTransactionStatus().getTableLockedDataSourceNames(), is(Collections.singleton("ignoredDataSourceName")));
    }
    
    @Test
    void assertGetConnectionsWithTableLocked() throws SQLException {
        connectionSession.getTransactionStatus().setTableLocked(true);
        connectionSession.getTransactionStatus().setTableLockedDataSourceNames(Collections.singleton("ignoredDataSourceName"));
        Connection expected = prepareCachedConnections();
        List<Connection> actual = databaseConnectionManager.getConnections(connectionSession.getUsedDatabaseName(), "ignoredDataSourceName", 0, 1, ConnectionMode.MEMORY_STRICTLY);
        assertThat(actual, is(Collections.singletonList(expected)));
    }
    
    @Test
    void assertGetConnectionsWithTableLockedAndUnlockedDataSource() {
        connectionSession.getTransactionStatus().setTableLocked(true);
        connectionSession.getTransactionStatus().setTableLockedDataSourceNames(Collections.singleton("ignoredDataSourceName"));
        prepareCachedConnections();
        assertThrows(SQLException.class, () -> databaseConnectionManager.getConnections(connectionSession.getUsedDatabaseName(), "otherDataSourceName", 0, 1, ConnectionMode.MEMORY_STRICTLY));
    }
    
    @Test
    void assertGetConnectionsWithTableLockedAndUnlockedDataSourceAllowed() throws SQLException {
        connectionSession.getTransactionStatus().setTableLocked(true);
        connectionSession.getTransactionStatus().setTableLockedDataSourceNames(Collections.singleton("ignoredDataSourceName"));
        Connection expected = prepareCachedConnections("otherDataSourceName");
        databaseConnectionManager.setUnlockedDataSourceAllowed(true);
        List<Connection> actual = databaseConnectionManager.getConnections(connectionSession.getUsedDatabaseName(), "otherDataSourceName", 0, 1, ConnectionMode.MEMORY_STRICTLY);
        assertThat(actual, is(Collections.singletonList(expected)));
    }
    
    @Test
    void assertGetConnectionsWithTableLockedAndExceededConnectionSize() {
        connectionSession.getTransactionStatus().setTableLocked(true);
        connectionSession.getTransactionStatus().setTableLockedDataSourceNames(Collections.singleton("ignoredDataSourceName"));
        prepareCachedConnections();
        assertThrows(SQLException.class, () -> databaseConnectionManager.getConnections(connectionSession.getUsedDatabaseName(), "ignoredDataSourceName", 0, 2, ConnectionMode.MEMORY_STRICTLY));
    }
    
    @Test
    void assertReleaseTableLocksIgnoresDataSourcesNotLocked() throws SQLException {
        connectionSession.getTransactionStatus().setTableLocked(true);
        connectionSession.getTransactionStatus().setTableLockedDataSourceNames(Collections.singleton("ignoredDataSourceName"));
        Connection lockedConnection = prepareCachedConnections();
        Statement lockedStatement = mock(Statement.class);
        when(lockedConnection.createStatement()).thenReturn(lockedStatement);
        Connection otherConnection = prepareCachedConnections("otherDataSourceName");
        Collection<SQLException> actual = databaseConnectionManager.releaseTableLocks();
        assertTrue(actual.isEmpty());
        verify(lockedStatement).execute("UNLOCK TABLES");
        verify(otherConnection, never()).createStatement();
        assertFalse(connectionSession.getTransactionStatus().isTableLocked());
    }
    
    @Test
    void assertProcessConnectionPostProcessors() throws SQLException {
        Connection connection = prepareCachedConnections();
        ConnectionPostProcessor postProcessor = mock(ConnectionPostProcessor.class);
        databaseConnectionManager.getConnectionPostProcessors().add(postProcessor);
        databaseConnectionManager.processConnectionPostProcessors();
        verify(postProcessor).process(connection);
    }
    
    @Test
    void assertProcessConnectionPostProcessorsDiscardsFailedConnection() throws SQLException {
        Connection connection = prepareCachedConnections();
        ConnectionPostProcessor postProcessor = mock(ConnectionPostProcessor.class);
        SQLException expectedException = new SQLException("");
        doThrow(expectedException).when(postProcessor).process(connection);
        databaseConnectionManager.getConnectionPostProcessors().add(postProcessor);
        SQLException actualException = assertThrows(SQLException.class, databaseConnectionManager::processConnectionPostProcessors);
        assertThat(actualException, sameInstance(expectedException));
        verify(connection).abort(any());
        assertThat(databaseConnectionManager.getConnectionSize(), is(0));
    }
    
    @Test
    void assertRestoreAutoCommitStateDiscardsFailedConnection() throws SQLException {
        Connection connection = prepareCachedConnections();
        when(connectionSession.isAutoCommit()).thenReturn(true);
        SQLException expectedException = new SQLException("");
        doThrow(expectedException).when(connection).setAutoCommit(true);
        SQLException actualException = assertThrows(SQLException.class, databaseConnectionManager::restoreAutoCommitState);
        assertThat(actualException, sameInstance(expectedException));
        verify(connection).abort(any());
        assertThat(databaseConnectionManager.getConnectionSize(), is(0));
    }
    
    @Test
    void assertRestoreAutoCommitStateDiscardsFailedLockedConnection() throws SQLException {
        connectionSession.getTransactionStatus().setTableLocked(true);
        connectionSession.getTransactionStatus().setTableLockedDataSourceNames(Collections.singleton("ignoredDataSourceName"));
        Connection connection = prepareCachedConnections();
        when(connectionSession.isAutoCommit()).thenReturn(true);
        SQLException expectedException = new SQLException("");
        doThrow(expectedException).when(connection).setAutoCommit(true);
        SQLException actualException = assertThrows(SQLException.class, databaseConnectionManager::restoreAutoCommitState);
        assertThat(actualException, sameInstance(expectedException));
        verify(connection).abort(any());
        assertFalse(connectionSession.getTransactionStatus().isTableLocked());
        assertTrue(connectionSession.getTransactionStatus().getTableLockedDataSourceNames().isEmpty());
    }
    
    @Test
    void assertCloseConnectionsAbortsRollbackFailedConnectionBeforeUnlock() throws SQLException {
        connectionSession.getTransactionStatus().setInTransaction(true);
        connectionSession.getTransactionStatus().setTableLocked(true);
        connectionSession.getTransactionStatus().setTableLockedDataSourceNames(Collections.singleton("ignoredDataSourceName"));
        Connection connection = prepareCachedConnections();
        Statement statement = mock(Statement.class);
        when(connection.createStatement()).thenReturn(statement);
        SQLException expectedException = new SQLException("");
        doThrow(expectedException).when(connection).rollback();
        Collection<SQLException> actual = databaseConnectionManager.closeConnections(true);
        assertThat(actual, is(Collections.singletonList(expectedException)));
        verify(statement, never()).execute("UNLOCK TABLES");
        verify(connection).abort(any());
        verify(connection, never()).close();
        assertFalse(connectionSession.getTransactionStatus().isTableLocked());
    }
    
    @Test
    void assertCloseConnectionsEvictsHikariConnectionWhenUnlockFails() throws SQLException {
        HikariConfig hikariConfig = new HikariConfig();
        hikariConfig.setJdbcUrl("jdbc:h2:mem:proxy_connection_manager_test;DB_CLOSE_DELAY=-1");
        hikariConfig.setMaximumPoolSize(1);
        hikariConfig.setConnectionTimeout(1000L);
        HikariDataSource dataSource = new HikariDataSource(hikariConfig);
        try {
            when(storageUnit.getDataSource()).thenReturn(dataSource);
            when(backendDataSource.getConnections(anyString(), anyString(), eq(1), any(), any()))
                    .thenAnswer(invocation -> Collections.singletonList(dataSource.getConnection()));
            List<Connection> actualConnections = databaseConnectionManager.getConnections("foo_db", "foo_ds", 0, 1, ConnectionMode.CONNECTION_STRICTLY);
            assertThat(actualConnections.size(), is(1));
            connectionSession.getTransactionStatus().setTableLocked(true);
            connectionSession.getTransactionStatus().setTableLockedDataSourceNames(Collections.singleton("foo_ds"));
            Collection<SQLException> actualExceptions = databaseConnectionManager.closeConnections(false);
            assertThat(actualExceptions.size(), is(1));
            assertThat(dataSource.getHikariPoolMXBean().getActiveConnections(), is(0));
            Connection nextConnection = dataSource.getConnection();
            assertNotNull(nextConnection);
            nextConnection.close();
        } finally {
            dataSource.close();
        }
    }
    
    @Test
    void assertCloseConnectionsEvictsHikariConnectionFromCatalogSwitchableDataSource() throws SQLException {
        HikariConfig hikariConfig = new HikariConfig();
        hikariConfig.setJdbcUrl("jdbc:h2:mem:proxy_connection_manager_catalog_test;DB_CLOSE_DELAY=-1");
        hikariConfig.setMaximumPoolSize(1);
        hikariConfig.setConnectionTimeout(1000L);
        HikariDataSource hikariDataSource = new HikariDataSource(hikariConfig);
        try {
            when(storageUnit.getDataSource()).thenReturn(new CatalogSwitchableDataSource(hikariDataSource, null, hikariConfig.getJdbcUrl()));
            when(backendDataSource.getConnections(anyString(), anyString(), eq(1), any(), any()))
                    .thenAnswer(invocation -> Collections.singletonList(hikariDataSource.getConnection()));
            List<Connection> actualConnections = databaseConnectionManager.getConnections("foo_db", "foo_ds", 0, 1, ConnectionMode.CONNECTION_STRICTLY);
            assertThat(actualConnections.size(), is(1));
            connectionSession.getTransactionStatus().setTableLocked(true);
            connectionSession.getTransactionStatus().setTableLockedDataSourceNames(Collections.singleton("foo_ds"));
            Collection<SQLException> actualExceptions = databaseConnectionManager.closeConnections(false);
            assertThat(actualExceptions.size(), is(1));
            assertThat(hikariDataSource.getHikariPoolMXBean().getActiveConnections(), is(0));
            Connection nextConnection = hikariDataSource.getConnection();
            assertNotNull(nextConnection);
            nextConnection.close();
        } finally {
            hikariDataSource.close();
        }
    }
    
    @Test
    void assertCloseConnectionsAbortsConnectionWhenUnlockFails() throws SQLException {
        connectionSession.getTransactionStatus().setTableLocked(true);
        connectionSession.getTransactionStatus().setTableLockedDataSourceNames(Collections.singleton("ignoredDataSourceName"));
        Connection connection = prepareCachedConnections();
        Statement statement = mock(Statement.class);
        when(connection.createStatement()).thenReturn(statement);
        doThrow(new SQLException("")).when(statement).execute("UNLOCK TABLES");
        Collection<SQLException> actual = databaseConnectionManager.closeConnections(false);
        assertThat(actual.size(), is(1));
        verify(connection).abort(any());
        verify(connection, never()).close();
        assertFalse(connectionSession.getTransactionStatus().isTableLocked());
    }
    
    @Test
    void assertRestoreAutoCommitState() throws SQLException {
        Connection connection = prepareCachedConnections();
        when(connectionSession.isAutoCommit()).thenReturn(true);
        databaseConnectionManager.restoreAutoCommitState();
        verify(connection).setAutoCommit(true);
    }
    
    @Test
    void assertCloseConnectionsRollsBackBeforeReleasingTableLocks() throws SQLException {
        connectionSession.getTransactionStatus().setInTransaction(true);
        connectionSession.getTransactionStatus().setTableLocked(true);
        connectionSession.getTransactionStatus().setTableLockedDataSourceNames(Collections.singleton("ignoredDataSourceName"));
        Connection connection = prepareCachedConnections();
        Statement statement = mock(Statement.class);
        when(connection.createStatement()).thenReturn(statement);
        databaseConnectionManager.closeConnections(true);
        InOrder inOrder = inOrder(connection, statement);
        inOrder.verify(connection).rollback();
        inOrder.verify(statement).execute("UNLOCK TABLES");
        inOrder.verify(connection).close();
    }
    
    @Test
    void assertCloseExecutionResourcesKeepsFirebirdPreparedStatementReuseInHeldTransaction() throws SQLException, BackendConnectionException {
        connectionSession.getTransactionStatus().setInTransaction(true);
        connectionSession.getConnectionContext().getTransactionContext().beginTransaction(TransactionType.XA.name(), null);
        PreparedStatementCacheContext cacheContext = new PreparedStatementCacheContext(8);
        when(connectionSession.getPreparedStatementCacheContext()).thenReturn(cacheContext);
        when(connectionSession.getCurrentPreparedStatementCacheKey()).thenReturn(Optional.of(new PreparedStatementCacheKey("statement-1")));
        DatabaseType firebirdDatabaseType = mock(DatabaseType.class);
        JDBCBackendStatement backendStatement = new JDBCBackendStatement(connectionSession);
        Connection cachedConnection = prepareCachedConnections();
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        when(cachedConnection.prepareStatement("SELECT 1")).thenReturn(preparedStatement);
        StatementOption statementOption = new StatementOption(false);
        backendStatement.createStorageResource(
                new ExecutionUnit("ds", new SQLUnit("SELECT 1", Collections.singletonList(1))),
                cachedConnection, 0, ConnectionMode.CONNECTION_STRICTLY, statementOption, firebirdDatabaseType);
        databaseConnectionManager.closeExecutionResources();
        backendStatement.createStorageResource(
                new ExecutionUnit("ds", new SQLUnit("SELECT 1", Collections.singletonList(2))),
                cachedConnection, 0, ConnectionMode.CONNECTION_STRICTLY, statementOption, firebirdDatabaseType);
        verify(cachedConnection, times(1)).prepareStatement("SELECT 1");
        verify(preparedStatement, times(2)).clearParameters();
        verify(preparedStatement).setObject(1, 1);
        verify(preparedStatement).setObject(1, 2);
        verify(cachedConnection, never()).close();
        assertThat(cacheContext.size(), is(1));
    }
    
    @Test
    void assertCloseExecutionResourcesInTransactionWhenClosed() throws BackendConnectionException, SQLException {
        connectionSession.getTransactionStatus().setInTransaction(true);
        ProxyBackendHandler inUseHandler = mock(ProxyBackendHandler.class);
        getProxyBackendHandlers().add(inUseHandler);
        getInUseProxyBackendHandlers().add(inUseHandler);
        Connection cachedConnection = mock(Connection.class);
        databaseConnectionManager.getCachedConnections().put("ignoredDataSourceName", cachedConnection);
        databaseConnectionManager.getClosed().set(true);
        databaseConnectionManager.closeExecutionResources();
        verify(inUseHandler).close();
        verify(cachedConnection).rollback();
        verify(cachedConnection).close();
    }
    
    @Test
    void assertCloseExecutionResourcesWithException() throws SQLException {
        ProxyBackendHandler handler = mock(ProxyBackendHandler.class);
        SQLException expectedException = new SQLException("");
        doThrow(expectedException).when(handler).close();
        getProxyBackendHandlers().add(handler);
        BackendConnectionException actualException = assertThrows(BackendConnectionException.class, () -> databaseConnectionManager.closeExecutionResources());
        assertThat(actualException.getExceptions().size(), is(1));
        assertThat(actualException.getExceptions().iterator().next(), sameInstance(expectedException));
    }
    
    @SuppressWarnings("unchecked")
    @SneakyThrows(ReflectiveOperationException.class)
    private Collection<ProxyBackendHandler> getProxyBackendHandlers() {
        return (Collection<ProxyBackendHandler>) Plugins.getMemberAccessor().get(ProxyDatabaseConnectionManager.class.getDeclaredField("proxyBackendHandlers"), databaseConnectionManager);
    }
    
    @SuppressWarnings("unchecked")
    @SneakyThrows(ReflectiveOperationException.class)
    private Collection<ProxyBackendHandler> getInUseProxyBackendHandlers() {
        return (Collection<ProxyBackendHandler>) Plugins.getMemberAccessor().get(ProxyDatabaseConnectionManager.class.getDeclaredField("inUseProxyBackendHandlers"), databaseConnectionManager);
    }
    
    @Test
    void assertCloseAllResourcesInTransaction() throws SQLException {
        connectionSession.getTransactionStatus().setInTransaction(true);
        Connection cachedConnection = prepareCachedConnections();
        databaseConnectionManager.closeAllResources();
        assertTrue(databaseConnectionManager.getClosed().get());
        verify(cachedConnection).rollback();
    }
    
    private Connection prepareCachedConnections() {
        return prepareCachedConnections("ignoredDataSourceName");
    }
    
    @SuppressWarnings("unchecked")
    @SneakyThrows(ReflectiveOperationException.class)
    private Connection prepareCachedConnections(final String dataSourceName) {
        Multimap<String, Connection> cachedConnections = (Multimap<String, Connection>) Plugins.getMemberAccessor()
                .get(ProxyDatabaseConnectionManager.class.getDeclaredField("cachedConnections"), databaseConnectionManager);
        Connection connection = mock(Connection.class);
        cachedConnections.put(connectionSession.getUsedDatabaseName().toLowerCase() + "." + dataSourceName, connection);
        return connection;
    }
    
    @Test
    void assertCloseConnectionsAndResetVariables() throws SQLException {
        connectionSession.getRequiredSessionVariableRecorder().setVariable("key", "default");
        when(connectionSession.getProtocolType()).thenReturn(TypedSPILoader.getService(DatabaseType.class, "PostgreSQL"));
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        when(connection.getMetaData().getDatabaseProductName()).thenReturn("PostgreSQL");
        databaseConnectionManager.getCachedConnections().put("", connection);
        databaseConnectionManager.closeConnections(false);
        verify(connection.createStatement()).execute("RESET ALL");
        assertTrue(connectionSession.getRequiredSessionVariableRecorder().isEmpty());
    }
    
    @Test
    void assertCloseConnectionsWithoutResettingVariablesForDifferentDatabaseType() throws SQLException {
        connectionSession.getRequiredSessionVariableRecorder().setVariable("collation_connection", "'utf8mb4_unicode_ci'");
        when(connectionSession.getProtocolType()).thenReturn(TypedSPILoader.getService(DatabaseType.class, "MySQL"));
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        when(connection.getMetaData().getDatabaseProductName()).thenReturn("PostgreSQL");
        databaseConnectionManager.getCachedConnections().put("", connection);
        databaseConnectionManager.closeConnections(false);
        verify(connection, never()).createStatement();
        verify(connection).close();
    }
    
    @Test
    void assertCloseConnectionsWithoutResetSQL() throws SQLException {
        connectionSession.getRequiredSessionVariableRecorder().setVariable("key", "value");
        when(connectionSession.getProtocolType()).thenReturn(databaseType);
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        when(connection.getMetaData().getDatabaseProductName()).thenReturn(databaseType.getType());
        databaseConnectionManager.getCachedConnections().put("", connection);
        databaseConnectionManager.closeConnections(false);
        verify(connection, never()).createStatement();
        verify(connection).close();
    }
    
    @Test
    void assertCloseConnectionsAndFailedToGetDatabaseType() throws SQLException {
        connectionSession.getRequiredSessionVariableRecorder().setVariable("key", "default");
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        SQLException expectedException = new SQLException("");
        when(connection.getMetaData().getDatabaseProductName()).thenThrow(expectedException);
        databaseConnectionManager.getCachedConnections().put("", connection);
        Collection<SQLException> actualExceptions = databaseConnectionManager.closeConnections(false);
        assertThat(actualExceptions, is(Collections.singletonList(expectedException)));
    }
    
    @Test
    void assertCloseConnectionsAndFailedToResetVariables() throws SQLException {
        connectionSession.getRequiredSessionVariableRecorder().setVariable("key", "default");
        when(connectionSession.getProtocolType()).thenReturn(TypedSPILoader.getService(DatabaseType.class, "PostgreSQL"));
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        when(connection.getMetaData().getDatabaseProductName()).thenReturn("PostgreSQL");
        SQLException expectedException = new SQLException("");
        when(connection.createStatement()).thenThrow(expectedException);
        databaseConnectionManager.getCachedConnections().put("", connection);
        Collection<SQLException> actualExceptions = databaseConnectionManager.closeConnections(false);
        assertThat(actualExceptions, is(Collections.singletonList(expectedException)));
    }
    
    @Test
    void assertCloseConnectionsWithoutCachedConnectionsAndVariables() {
        connectionSession.getRequiredSessionVariableRecorder().setVariable("key", "default");
        databaseConnectionManager.closeConnections(false);
        assertFalse(connectionSession.getRequiredSessionVariableRecorder().isEmpty());
    }
    
    @Test
    void assertGetDataSourceNamesOfCachedConnections() {
        databaseConnectionManager.getCachedConnections().put(connectionSession.getUsedDatabaseName() + ".ds_0", null);
        databaseConnectionManager.getCachedConnections().put(connectionSession.getUsedDatabaseName() + ".ds_1", null);
        databaseConnectionManager.getCachedConnections().put(connectionSession.getUsedDatabaseName() + ".ds_2", null);
        List<String> actual = new ArrayList<>(databaseConnectionManager.getUsedDataSourceNames());
        Collections.sort(actual);
        assertThat(actual, is(Arrays.asList("ds_0", "ds_1", "ds_2")));
    }
    
    @Test
    void assertGetDataSourceNamesWithoutCurrentDatabaseName() {
        databaseConnectionManager.getCachedConnections().put(connectionSession.getUsedDatabaseName() + ".ds_0", mock(Connection.class));
        databaseConnectionManager.getCachedConnections().put("schema_1.ds_1", mock(Connection.class));
        List<String> actual = new ArrayList<>(databaseConnectionManager.getUsedDataSourceNames());
        assertThat(actual, is(Collections.singletonList("ds_0")));
    }
    
    private static Stream<Arguments> closeConnectionsWithForceRollbackArguments() {
        return Stream.of(
                Arguments.of("closeConnections_forceRollback_notInTransaction", false, false, 0, false),
                Arguments.of("closeConnections_forceRollback_inTransaction", true, false, 1, false),
                Arguments.of("closeConnections_forceRollback_rollbackFailed", true, true, 1, true));
    }
    
    private static Stream<Arguments> closeConnectionsWithCloseExceptionArguments() {
        return Stream.of(
                Arguments.of("closeConnections_closeException_notClosed", false, false, 1),
                Arguments.of("closeConnections_closeException_connectionClosed", true, false, 0),
                Arguments.of("closeConnections_closeException_checkClosedFailed", false, true, 1));
    }
    
    private static Stream<Arguments> handleAutoCommitArguments() {
        return Stream.of(
                Arguments.of("handleAutoCommit_beginTransaction", false, false, 1),
                Arguments.of("handleAutoCommit_autoCommitEnabled", true, false, 0),
                Arguments.of("handleAutoCommit_inTransaction", false, true, 0));
    }
}
