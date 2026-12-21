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

package org.apache.shardingsphere.proxy.frontend.postgresql.command.query.extended;

import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.protocol.postgresql.packet.command.query.extended.PostgreSQLBinaryColumnType;
import org.apache.shardingsphere.database.protocol.postgresql.packet.command.query.extended.bind.PostgreSQLTypeUnspecifiedSQLParameter;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.InsertStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.UpdateStatementContext;
import org.apache.shardingsphere.infra.config.props.ConfigurationProperties;
import org.apache.shardingsphere.infra.config.props.ConfigurationPropertyKey;
import org.apache.shardingsphere.infra.connection.kernel.KernelProcessor;
import org.apache.shardingsphere.infra.executor.kernel.ExecutorEngine;
import org.apache.shardingsphere.infra.executor.kernel.model.ExecutionGroup;
import org.apache.shardingsphere.infra.executor.kernel.model.ExecutionGroupContext;
import org.apache.shardingsphere.infra.executor.sql.context.ExecutionContext;
import org.apache.shardingsphere.infra.executor.sql.context.ExecutionUnit;
import org.apache.shardingsphere.infra.executor.sql.context.SQLUnit;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.ConnectionMode;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.SQLExecutorExceptionHandler;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.driver.jdbc.JDBCExecutionUnit;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.driver.jdbc.JDBCExecutor;
import org.apache.shardingsphere.infra.executor.sql.prepare.driver.jdbc.StatementOption;
import org.apache.shardingsphere.infra.hint.HintValueContext;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.resource.unit.StorageUnit;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereColumn;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.route.context.RouteContext;
import org.apache.shardingsphere.infra.session.connection.ConnectionContext;
import org.apache.shardingsphere.infra.session.query.QueryContext;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.mode.manager.ContextManager;
import org.apache.shardingsphere.proxy.backend.connector.ProxyDatabaseConnectionManager;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.statement.JDBCBackendStatement;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.transaction.ProxyBackendTransactionManager;
import org.apache.shardingsphere.proxy.backend.context.BackendExecutorContext;
import org.apache.shardingsphere.proxy.backend.context.ProxyContext;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.backend.session.transaction.TransactionStatus;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.assignment.SetAssignmentSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.TableNameSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.InsertStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.UpdateStatement;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.apache.shardingsphere.sqltranslator.rule.SQLTranslatorRule;
import org.apache.shardingsphere.sqltranslator.rule.builder.DefaultSQLTranslatorRuleConfigurationBuilder;
import org.apache.shardingsphere.test.infra.framework.extension.mock.AutoMockExtension;
import org.apache.shardingsphere.test.infra.framework.extension.mock.StaticMockSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.internal.configuration.plugins.Plugins;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(AutoMockExtension.class)
@StaticMockSettings(ProxyContext.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PostgreSQLBatchedStatementsExecutorTest {
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "PostgreSQL");
    
    private final DatabaseType mysqlDatabaseType = TypedSPILoader.getService(DatabaseType.class, "MySQL");
    
    @Mock
    private ProxyDatabaseConnectionManager databaseConnectionManager;
    
    @Mock
    private JDBCBackendStatement backendStatement;
    
    @Test
    void assertExecuteBatchWithCounts() throws SQLException {
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        when(connection.getMetaData().getURL()).thenReturn("jdbc:postgresql://127.0.0.1/db");
        when(databaseConnectionManager.getConnections(any(), nullable(String.class), anyInt(), anyInt(), any(ConnectionMode.class))).thenReturn(Collections.singletonList(connection));
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        when(preparedStatement.getConnection()).thenReturn(connection);
        when(preparedStatement.executeUpdate()).thenReturn(1, 2, 2);
        when(preparedStatement.executeBatch()).thenReturn(new int[]{Statement.SUCCESS_NO_INFO, Statement.SUCCESS_NO_INFO, Statement.SUCCESS_NO_INFO});
        when(backendStatement.createStorageResource(any(ExecutionUnit.class), eq(connection), anyInt(), any(ConnectionMode.class), any(StatementOption.class), nullable(DatabaseType.class)))
                .thenReturn(preparedStatement);
        ContextManager contextManager = mockContextManager(databaseType);
        ConnectionSession connectionSession = mockConnectionSession();
        PostgreSQLServerPreparedStatement postgresqlPreparedStatement = new PostgreSQLServerPreparedStatement("INSERT INTO t (id, col) VALUES (?, ?)", mockInsertStatementContext(),
                new HintValueContext(), Arrays.asList(PostgreSQLBinaryColumnType.INT4, PostgreSQLBinaryColumnType.VARCHAR), Arrays.asList(0, 1));
        List<List<Object>> parameterSets = Arrays.asList(Arrays.asList(1, new PostgreSQLTypeUnspecifiedSQLParameter("foo")),
                Arrays.asList(2, new PostgreSQLTypeUnspecifiedSQLParameter("bar")), Arrays.asList(3, new PostgreSQLTypeUnspecifiedSQLParameter("baz")));
        initBackendExecutorContext(contextManager);
        List<ExecutionContext> executionContexts = Arrays.asList(
                createExecutionContext("INSERT INTO t (id, col) VALUES (?, ?)", Arrays.asList(1, "foo")),
                createExecutionContext("INSERT INTO t (id, col) VALUES (?, ?)", Arrays.asList(2, "bar")),
                createExecutionContext("INSERT INTO t (id, col) VALUES (?, ?)", Arrays.asList(3, "baz")));
        AtomicInteger kernelInvocation = new AtomicInteger();
        try (
                MockedConstruction<KernelProcessor> mockedKernelProcessors = mockConstruction(KernelProcessor.class,
                        (mock, context) -> {
                            when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class)))
                                    .thenAnswer(invocation -> executionContexts.get(kernelInvocation.getAndIncrement()));
                        })) {
            PostgreSQLBatchedStatementsExecutor actual = new PostgreSQLBatchedStatementsExecutor(connectionSession, postgresqlPreparedStatement, parameterSets);
            assertThat(actual.executeBatchWithCounts(), is(new int[]{1, 2, 2}));
        }
        InOrder inOrder = inOrder(preparedStatement);
        for (List<Object> each : parameterSets) {
            inOrder.verify(preparedStatement).setObject(1, each.get(0));
            inOrder.verify(preparedStatement).setObject(2, each.get(1).toString());
            inOrder.verify(preparedStatement).executeUpdate();
            inOrder.verify(preparedStatement).close();
        }
        verify(preparedStatement, never()).executeBatch();
    }
    
    @Test
    void assertExecuteBatchAfterRepeatedProxyLifecycle() throws SQLException {
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        when(connection.getMetaData().getURL()).thenReturn("jdbc:postgresql://127.0.0.1/db");
        when(databaseConnectionManager.getConnections(any(), nullable(String.class), anyInt(), anyInt(), any(ConnectionMode.class))).thenReturn(Collections.singletonList(connection));
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        when(preparedStatement.getConnection()).thenReturn(connection);
        when(preparedStatement.executeUpdate()).thenReturn(1);
        when(backendStatement.createStorageResource(any(ExecutionUnit.class), eq(connection), anyInt(), any(ConnectionMode.class), any(StatementOption.class), nullable(DatabaseType.class)))
                .thenReturn(preparedStatement);
        ContextManager contextManager = mockContextManager(databaseType);
        initBackendExecutorContext(contextManager);
        assertBackendExecutorContextReinitialized(BackendExecutorContext.getInstance().getExecutorEngine());
        PostgreSQLServerPreparedStatement postgresqlPreparedStatement = new PostgreSQLServerPreparedStatement("INSERT INTO t (id, col) VALUES (?, ?)", mockInsertStatementContext(),
                new HintValueContext(), Arrays.asList(PostgreSQLBinaryColumnType.INT4, PostgreSQLBinaryColumnType.VARCHAR), Arrays.asList(0, 1));
        List<List<Object>> parameterSets = Arrays.asList(Arrays.asList(1, new PostgreSQLTypeUnspecifiedSQLParameter("foo")),
                Arrays.asList(2, new PostgreSQLTypeUnspecifiedSQLParameter("bar")), Arrays.asList(3, new PostgreSQLTypeUnspecifiedSQLParameter("baz")));
        PostgreSQLBatchedStatementsExecutor actual = new PostgreSQLBatchedStatementsExecutor(mockConnectionSession(), postgresqlPreparedStatement, parameterSets);
        assertThat(actual.executeBatch(), is(3));
    }
    
    private void assertBackendExecutorContextReinitialized(final ExecutorEngine previousExecutorEngine) {
        BackendExecutorContext.getInstance().shutdown();
        assertThrows(IllegalStateException.class, () -> BackendExecutorContext.getInstance().getExecutorEngine());
        BackendExecutorContext.getInstance().init();
        assertThat(BackendExecutorContext.getInstance().getExecutorEngine(), is(not(previousExecutorEngine)));
    }
    
    @Test
    void assertExecuteBatchWhenExecuteBatchThrowsSQLException() throws SQLException {
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        when(connection.getMetaData().getURL()).thenReturn("jdbc:mysql://127.0.0.1/db");
        when(databaseConnectionManager.getConnections(any(), nullable(String.class), anyInt(), anyInt(), any(ConnectionMode.class))).thenReturn(Collections.singletonList(connection));
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        when(preparedStatement.getConnection()).thenReturn(connection);
        when(preparedStatement.executeUpdate()).thenThrow(new SQLException("fail"));
        when(backendStatement.createStorageResource(any(ExecutionUnit.class), eq(connection), anyInt(), any(ConnectionMode.class), any(StatementOption.class), nullable(DatabaseType.class)))
                .thenReturn(preparedStatement);
        ContextManager contextManager = mockContextManager(mysqlDatabaseType);
        ConnectionSession connectionSession = mockConnectionSession();
        PostgreSQLServerPreparedStatement postgresqlPreparedStatement = new PostgreSQLServerPreparedStatement("UPDATE t SET col = ? WHERE id = ?", mockUpdateStatementContext(),
                new HintValueContext(), Arrays.asList(PostgreSQLBinaryColumnType.INT4, PostgreSQLBinaryColumnType.VARCHAR), Arrays.asList(0, 1));
        List<List<Object>> parameterSets = Collections.singletonList(Arrays.asList(10, "foo"));
        initBackendExecutorContext(contextManager);
        PostgreSQLBatchedStatementsExecutor actual = new PostgreSQLBatchedStatementsExecutor(connectionSession, postgresqlPreparedStatement, parameterSets);
        try {
            SQLExecutorExceptionHandler.setExceptionThrown(false);
            int actualUpdated = actual.executeBatch();
            assertThat(actualUpdated, is(0));
        } finally {
            SQLExecutorExceptionHandler.setExceptionThrown(true);
        }
        InOrder inOrder = inOrder(preparedStatement);
        inOrder.verify(preparedStatement).setObject(1, 10);
        inOrder.verify(preparedStatement).setObject(2, "foo");
        inOrder.verify(preparedStatement).executeUpdate();
        inOrder.verify(preparedStatement).close();
    }
    
    @Test
    void assertExecuteSplitBatchRollsBackWhenExecutionFails() throws SQLException, ReflectiveOperationException {
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        when(connection.getMetaData().getURL()).thenReturn("jdbc:mysql://127.0.0.1/db");
        when(databaseConnectionManager.getConnections(any(), nullable(String.class), anyInt(), anyInt(), any(ConnectionMode.class))).thenReturn(Collections.singletonList(connection));
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        when(preparedStatement.getConnection()).thenReturn(connection);
        when(preparedStatement.executeUpdate()).thenThrow(new SQLException("fail"));
        when(backendStatement.createStorageResource(any(ExecutionUnit.class), eq(connection), anyInt(), any(ConnectionMode.class), any(StatementOption.class), nullable(DatabaseType.class)))
                .thenReturn(preparedStatement);
        ContextManager contextManager = mockContextManager(mysqlDatabaseType);
        ConnectionSession connectionSession = mockConnectionSession();
        when(connectionSession.isAutoCommit()).thenReturn(true);
        ConnectionContext connectionContext = mock(ConnectionContext.class, RETURNS_DEEP_STUBS);
        when(connectionContext.getTransactionContext().getTransactionType()).thenReturn(Optional.of("XA"));
        when(connectionSession.getConnectionContext()).thenReturn(connectionContext);
        when(connectionSession.getTransactionStatus()).thenReturn(mock(TransactionStatus.class));
        PostgreSQLServerPreparedStatement postgresqlPreparedStatement = new PostgreSQLServerPreparedStatement("UPDATE t SET col = ? WHERE id = ?", mockUpdateStatementContext(),
                new HintValueContext(), Arrays.asList(PostgreSQLBinaryColumnType.INT4, PostgreSQLBinaryColumnType.VARCHAR), Arrays.asList(0, 1));
        List<List<Object>> parameterSets = Collections.singletonList(Arrays.asList(10, "foo"));
        initBackendExecutorContext(contextManager);
        PostgreSQLBatchedStatementsExecutor actual = new PostgreSQLBatchedStatementsExecutor(connectionSession, postgresqlPreparedStatement, parameterSets);
        Plugins.getMemberAccessor().set(PostgreSQLBatchedStatementsExecutor.class.getDeclaredField("multiExecutionUnits"), actual, true);
        try (MockedConstruction<ProxyBackendTransactionManager> transactionManagers = mockConstruction(ProxyBackendTransactionManager.class)) {
            assertThrows(SQLException.class, actual::executeBatch);
            ProxyBackendTransactionManager transactionManager = transactionManagers.constructed().get(0);
            verify(transactionManager).begin();
            verify(transactionManager).rollback();
            verify(transactionManager, never()).commit();
        }
    }
    
    @Test
    void assertExecuteBatchPreservesBindOrderAcrossPhysicalSQLShapes() throws SQLException {
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        when(connection.getMetaData().getURL()).thenReturn("jdbc:postgresql://127.0.0.1/db");
        when(databaseConnectionManager.getConnections(any(), nullable(String.class), anyInt(), anyInt(), any(ConnectionMode.class))).thenReturn(Collections.singletonList(connection));
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        when(preparedStatement.getConnection()).thenReturn(connection);
        when(backendStatement.createStorageResource(any(ExecutionUnit.class), eq(connection), anyInt(), any(ConnectionMode.class), any(StatementOption.class), nullable(DatabaseType.class)))
                .thenReturn(preparedStatement);
        ContextManager contextManager = mockContextManager(databaseType);
        initBackendExecutorContext(contextManager);
        ConnectionSession connectionSession = mockConnectionSession();
        PostgreSQLServerPreparedStatement postgresqlPreparedStatement = new PostgreSQLServerPreparedStatement("INSERT INTO t (id, col) VALUES (?, ?)", mockInsertStatementContext(),
                new HintValueContext(), Arrays.asList(PostgreSQLBinaryColumnType.INT4, PostgreSQLBinaryColumnType.VARCHAR), Arrays.asList(0, 1));
        List<List<Object>> parameterSets = Arrays.asList(Arrays.asList(1, "foo"), Arrays.asList(2, "bar"), Arrays.asList(3, "baz"));
        List<ExecutionContext> executionContexts = createInterleavedExecutionContexts();
        List<List<String>> executedSQLs = new ArrayList<>(3);
        AtomicInteger kernelInvocation = new AtomicInteger();
        try (
                MockedConstruction<KernelProcessor> mockedKernelProcessors = mockConstruction(KernelProcessor.class,
                        (mock, context) -> {
                            when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class)))
                                    .thenAnswer(invocation -> executionContexts.get(kernelInvocation.getAndIncrement()));
                        });
                MockedConstruction<JDBCExecutor> mockedJdbcExecutors = mockConstruction(JDBCExecutor.class,
                        (mock, context) -> when(mock.execute(any(ExecutionGroupContext.class), any())).thenAnswer(invocation -> {
                            executedSQLs.add(collectSQLs(invocation.getArgument(0)));
                            return Collections.singletonList(1);
                        }))) {
            PostgreSQLBatchedStatementsExecutor actual = new PostgreSQLBatchedStatementsExecutor(connectionSession, postgresqlPreparedStatement, parameterSets);
            assertThat(actual.executeBatchWithCounts(), is(new int[]{1, 1, 1}));
        }
        assertThat(executedSQLs, is(Arrays.asList(
                Collections.singletonList("INSERT INTO t (id, col) VALUES (?, ?)"),
                Collections.singletonList("INSERT INTO t (id, col) VALUES (?, ?) ON CONFLICT (id) DO UPDATE SET col = ?"),
                Collections.singletonList("INSERT INTO t (id, col) VALUES (?, ?)"))));
    }
    
    @Test
    void assertExecuteBatchPreservesDependentWriteOrderAcrossDifferentSQLShapesWithMultipleConnections() throws SQLException {
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        when(connection.getMetaData().getURL()).thenReturn("jdbc:postgresql://127.0.0.1/db");
        when(databaseConnectionManager.getConnections(any(), nullable(String.class), anyInt(), anyInt(), any(ConnectionMode.class))).thenReturn(Collections.singletonList(connection));
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        when(preparedStatement.getConnection()).thenReturn(connection);
        when(backendStatement.createStorageResource(any(ExecutionUnit.class), eq(connection), anyInt(), any(ConnectionMode.class), any(StatementOption.class), nullable(DatabaseType.class)))
                .thenReturn(preparedStatement);
        initBackendExecutorContext(mockContextManager(databaseType, 2));
        ConnectionSession connectionSession = mockConnectionSession();
        PostgreSQLServerPreparedStatement postgresqlPreparedStatement = new PostgreSQLServerPreparedStatement("INSERT INTO t (id, col) VALUES (?, ?)", mockInsertStatementContext(),
                new HintValueContext(), Arrays.asList(PostgreSQLBinaryColumnType.INT4, PostgreSQLBinaryColumnType.VARCHAR), Arrays.asList(0, 1));
        List<List<Object>> parameterSets = Arrays.asList(Arrays.asList(1, "foo"), Arrays.asList(2, "bar"), Arrays.asList(1, "baz"));
        List<ExecutionContext> executionContexts = createInterleavedExecutionContexts();
        executionContexts.set(2, createExecutionContext("INSERT INTO t (id, col) VALUES (?, ?) ON CONFLICT (id) DO UPDATE SET col = ?", Arrays.asList(1, "baz")));
        List<List<String>> executedSQLs = new ArrayList<>(3);
        AtomicInteger kernelInvocation = new AtomicInteger();
        try (
                MockedConstruction<KernelProcessor> mockedKernelProcessors = mockConstruction(KernelProcessor.class,
                        (mock, context) -> {
                            when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class)))
                                    .thenAnswer(invocation -> executionContexts.get(kernelInvocation.getAndIncrement()));
                        });
                MockedConstruction<JDBCExecutor> mockedJdbcExecutors = mockConstruction(JDBCExecutor.class,
                        (mock, context) -> when(mock.execute(any(ExecutionGroupContext.class), any())).thenAnswer(invocation -> {
                            executedSQLs.add(collectSQLs(invocation.getArgument(0)));
                            return Collections.singletonList(1);
                        }))) {
            PostgreSQLBatchedStatementsExecutor actual = new PostgreSQLBatchedStatementsExecutor(connectionSession, postgresqlPreparedStatement, parameterSets);
            assertThat(actual.executeBatchWithCounts(), is(new int[]{1, 1, 1}));
        }
        String otherSQL = "INSERT INTO t (id, col) VALUES (?, ?) ON CONFLICT (id) DO UPDATE SET col = ?";
        assertThat(executedSQLs, is(Arrays.asList(
                Collections.singletonList("INSERT INTO t (id, col) VALUES (?, ?)"),
                Collections.singletonList(otherSQL),
                Collections.singletonList(otherSQL))));
    }
    
    private List<ExecutionContext> createInterleavedExecutionContexts() {
        List<ExecutionContext> result = new ArrayList<>(3);
        result.add(createExecutionContext("INSERT INTO t (id, col) VALUES (?, ?)", Arrays.asList(1, "foo")));
        result.add(createExecutionContext("INSERT INTO t (id, col) VALUES (?, ?) ON CONFLICT (id) DO UPDATE SET col = ?", Arrays.asList(2, "bar")));
        result.add(createExecutionContext("INSERT INTO t (id, col) VALUES (?, ?)", Arrays.asList(3, "baz")));
        return result;
    }
    
    private ExecutionContext createExecutionContext(final String sql, final List<Object> parameters) {
        ExecutionUnit executionUnit = new ExecutionUnit("ds_0", new SQLUnit(sql, parameters));
        return new ExecutionContext(mock(QueryContext.class), Collections.singletonList(executionUnit), new RouteContext());
    }
    
    private List<String> collectSQLs(final ExecutionGroupContext<JDBCExecutionUnit> executionGroupContext) {
        List<String> result = new ArrayList<>(1);
        for (ExecutionGroup<JDBCExecutionUnit> eachGroup : executionGroupContext.getInputGroups()) {
            for (JDBCExecutionUnit each : eachGroup.getInputs()) {
                result.add(each.getExecutionUnit().getSqlUnit().getSql());
            }
        }
        return result;
    }
    
    @SuppressWarnings("unchecked")
    @Test
    void assertCreateExecutorWithoutParameterSets() throws ReflectiveOperationException {
        ContextManager contextManager = mockContextManager(databaseType);
        initBackendExecutorContext(contextManager);
        ConnectionSession connectionSession = mockConnectionSession();
        PostgreSQLServerPreparedStatement postgresqlPreparedStatement = new PostgreSQLServerPreparedStatement("INSERT INTO t (id, col) VALUES (?, ?)", mockInsertStatementContext(),
                new HintValueContext(), Arrays.asList(PostgreSQLBinaryColumnType.INT4, PostgreSQLBinaryColumnType.VARCHAR), Arrays.asList(0, 1));
        PostgreSQLBatchedStatementsExecutor actual = new PostgreSQLBatchedStatementsExecutor(connectionSession, postgresqlPreparedStatement, Collections.emptyList());
        List<ExecutionContext> batchExecutionContexts = (List<ExecutionContext>) Plugins.getMemberAccessor()
                .get(PostgreSQLBatchedStatementsExecutor.class.getDeclaredField("batchExecutionContexts"), actual);
        assertTrue(batchExecutionContexts.isEmpty());
    }
    
    @SuppressWarnings("unchecked")
    @Test
    void assertResolveParameterSetsWithoutParameterAware() throws ReflectiveOperationException {
        ContextManager contextManager = mockContextManager(databaseType);
        initBackendExecutorContext(contextManager);
        ConnectionSession connectionSession = mockConnectionSession();
        PostgreSQLServerPreparedStatement postgresqlPreparedStatement = new PostgreSQLServerPreparedStatement("UPDATE t SET col = ? WHERE id = ?", mockUpdateStatementContext(),
                new HintValueContext(), Arrays.asList(PostgreSQLBinaryColumnType.INT4, PostgreSQLBinaryColumnType.VARCHAR), Arrays.asList(0, 1));
        List<List<Object>> parameterSets = Arrays.asList(Arrays.asList(1, "foo"), Arrays.asList(2, "bar"));
        PostgreSQLBatchedStatementsExecutor actual = new PostgreSQLBatchedStatementsExecutor(connectionSession, postgresqlPreparedStatement, parameterSets);
        List<ExecutionContext> batchExecutionContexts = (List<ExecutionContext>) Plugins.getMemberAccessor()
                .get(PostgreSQLBatchedStatementsExecutor.class.getDeclaredField("batchExecutionContexts"), actual);
        assertThat(batchExecutionContexts.size(), is(2));
    }
    
    private void initBackendExecutorContext(final ContextManager contextManager) {
        when(ProxyContext.getInstance().getContextManager()).thenReturn(contextManager);
        BackendExecutorContext.getInstance().init();
    }
    
    private InsertStatementContext mockInsertStatementContext() {
        InsertStatement insertStatement = InsertStatement.builder().databaseType(databaseType).table(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t")))).build();
        InsertStatementContext result = mock(InsertStatementContext.class);
        when(result.getSqlStatement()).thenReturn(insertStatement);
        return result;
    }
    
    private UpdateStatementContext mockUpdateStatementContext() {
        UpdateStatement updateStatement = UpdateStatement.builder()
                .databaseType(databaseType)
                .table(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t"))))
                .setAssignment(new SetAssignmentSegment(0, 0, Collections.emptyList()))
                .build();
        return new UpdateStatementContext(updateStatement);
    }
    
    private ContextManager mockContextManager(final DatabaseType storageType) {
        return mockContextManager(storageType, 1);
    }
    
    private ContextManager mockContextManager(final DatabaseType storageType, final int maxConnectionsSizePerQuery) {
        ContextManager result = mock(ContextManager.class, RETURNS_DEEP_STUBS);
        when(result.getMetaDataContexts().getMetaData().getProps().getValue(ConfigurationPropertyKey.KERNEL_EXECUTOR_SIZE)).thenReturn(1);
        when(result.getMetaDataContexts().getMetaData().getProps().getValue(ConfigurationPropertyKey.MAX_CONNECTIONS_SIZE_PER_QUERY)).thenReturn(maxConnectionsSizePerQuery);
        when(result.getMetaDataContexts().getMetaData().getProps().getValue(ConfigurationPropertyKey.SQL_SHOW)).thenReturn(false);
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        StorageUnit storageUnit = mock(StorageUnit.class, RETURNS_DEEP_STUBS);
        when(database.getProtocolType()).thenReturn(databaseType);
        when(storageUnit.getStorageType()).thenReturn(storageType);
        when(database.getResourceMetaData().getStorageUnits()).thenReturn(Collections.singletonMap("ds_0", storageUnit));
        when(database.getResourceMetaData().getAllInstanceDataSourceNames()).thenReturn(Collections.singletonList("ds_0"));
        when(database.getRuleMetaData()).thenReturn(new RuleMetaData(Collections.emptyList()));
        when(database.getDefaultSchemaName()).thenReturn("public");
        when(database.containsSchema("public")).thenReturn(true);
        when(database.containsSchema(new IdentifierValue("public"))).thenReturn(true);
        ShardingSphereSchema schema = mock(ShardingSphereSchema.class, RETURNS_DEEP_STUBS);
        when(schema.getName()).thenReturn("public");
        when(database.getAllSchemas()).thenReturn(Collections.singleton(schema));
        when(database.getSchema("public")).thenReturn(schema);
        when(database.getSchema(new IdentifierValue("public"))).thenReturn(schema);
        when(schema.containsTable("t")).thenReturn(true);
        when(schema.containsTable(new IdentifierValue("t"))).thenReturn(true);
        when(schema.getTable("t").getAllColumns()).thenReturn(Arrays.asList(new ShardingSphereColumn("id", Types.VARCHAR, false, false, false, true, false, false),
                new ShardingSphereColumn("col", Types.VARCHAR, false, false, false, true, false, false)));
        when(schema.getTable(new IdentifierValue("t")).getAllColumns()).thenReturn(Arrays.asList(new ShardingSphereColumn("id", Types.VARCHAR, false, false, false, true, false, false),
                new ShardingSphereColumn("col", Types.VARCHAR, false, false, false, true, false, false)));
        when(result.getMetaDataContexts().getMetaData().containsDatabase("db")).thenReturn(true);
        when(result.getMetaDataContexts().getMetaData().containsDatabase(new IdentifierValue("db"))).thenReturn(true);
        when(result.getMetaDataContexts().getMetaData().getDatabase("db")).thenReturn(database);
        when(result.getMetaDataContexts().getMetaData().getDatabase(new IdentifierValue("db"))).thenReturn(database);
        RuleMetaData globalRuleMetaData = new RuleMetaData(Collections.singleton(new SQLTranslatorRule(new DefaultSQLTranslatorRuleConfigurationBuilder().build())));
        when(result.getMetaDataContexts().getMetaData().getGlobalRuleMetaData()).thenReturn(globalRuleMetaData);
        when(result.getMetaDataContexts().getMetaData().getProps()).thenReturn(new ConfigurationProperties(new Properties()));
        return result;
    }
    
    private ConnectionSession mockConnectionSession() {
        ConnectionSession result = mock(ConnectionSession.class);
        when(result.getCurrentDatabaseName()).thenReturn("db");
        when(result.getUsedDatabaseName()).thenReturn("db");
        when(result.getDatabaseConnectionManager()).thenReturn(databaseConnectionManager);
        when(result.getStatementManager()).thenReturn(backendStatement);
        ConnectionContext connectionContext = new ConnectionContext(Collections::emptySet);
        connectionContext.setCurrentDatabaseName("db");
        when(result.getConnectionContext()).thenReturn(connectionContext);
        return result;
    }
    
}
