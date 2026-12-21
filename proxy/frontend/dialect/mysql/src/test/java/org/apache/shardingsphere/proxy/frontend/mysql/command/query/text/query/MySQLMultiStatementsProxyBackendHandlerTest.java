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

package org.apache.shardingsphere.proxy.frontend.mysql.command.query.text.query;

import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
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
import org.apache.shardingsphere.infra.executor.sql.execute.engine.driver.jdbc.JDBCExecutionUnit;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.driver.jdbc.JDBCExecutor;
import org.apache.shardingsphere.infra.executor.sql.prepare.driver.jdbc.StatementOption;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.resource.ResourceMetaData;
import org.apache.shardingsphere.infra.metadata.database.resource.unit.StorageUnit;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereColumn;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.apache.shardingsphere.infra.route.context.RouteContext;
import org.apache.shardingsphere.infra.route.context.RouteMapper;
import org.apache.shardingsphere.infra.route.context.RouteUnit;
import org.apache.shardingsphere.infra.session.query.QueryContext;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.mode.manager.ContextManager;
import org.apache.shardingsphere.parser.rule.SQLParserRule;
import org.apache.shardingsphere.parser.rule.builder.DefaultSQLParserRuleConfigurationBuilder;
import org.apache.shardingsphere.proxy.backend.connector.ProxyDatabaseConnectionManager;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.statement.JDBCBackendStatement;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.transaction.ProxyBackendTransactionManager;
import org.apache.shardingsphere.proxy.backend.context.BackendExecutorContext;
import org.apache.shardingsphere.proxy.backend.context.ProxyContext;
import org.apache.shardingsphere.proxy.backend.response.header.ResponseHeader;
import org.apache.shardingsphere.proxy.backend.response.header.update.MultiStatementsUpdateResponseHeader;
import org.apache.shardingsphere.proxy.backend.response.header.update.UpdateResponseHeader;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.UpdateStatement;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.apache.shardingsphere.sqltranslator.rule.SQLTranslatorRule;
import org.apache.shardingsphere.sqltranslator.rule.builder.DefaultSQLTranslatorRuleConfigurationBuilder;
import org.apache.shardingsphere.test.infra.framework.extension.mock.AutoMockExtension;
import org.apache.shardingsphere.test.infra.framework.extension.mock.StaticMockSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.MockedConstruction;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(AutoMockExtension.class)
@StaticMockSettings(ProxyContext.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MySQLMultiStatementsProxyBackendHandlerTest {
    
    private Statement statement;
    
    @Test
    void assertExecute() throws SQLException {
        String sql = "UPDATE t SET v=v+1 WHERE id=1;UPDATE t SET v=v+1 WHERE id=2;UPDATE t SET v=v+1 WHERE id=3";
        ConnectionSession connectionSession = mockConnectionSession();
        UpdateStatement expectedStatement = mock(UpdateStatement.class);
        ContextManager contextManager = mockContextManager();
        initBackendExecutorContext(contextManager);
        ResponseHeader actual = new MySQLMultiStatementsProxyBackendHandler(connectionSession, expectedStatement, sql).execute();
        assertThat(actual, isA(MultiStatementsUpdateResponseHeader.class));
        MultiStatementsUpdateResponseHeader actualHeader = (MultiStatementsUpdateResponseHeader) actual;
        assertThat(actualHeader.getUpdateResponseHeaders().size(), is(3));
        Iterator<UpdateResponseHeader> iterator = actualHeader.getUpdateResponseHeaders().iterator();
        UpdateResponseHeader responseHeader = iterator.next();
        assertThat(responseHeader.getUpdateCount(), is(1L));
        assertThat(responseHeader.getLastInsertId(), is(0L));
        assertThat(responseHeader.getSqlStatement(), is(expectedStatement));
        responseHeader = iterator.next();
        assertThat(responseHeader.getUpdateCount(), is(1L));
        assertThat(responseHeader.getLastInsertId(), is(0L));
        assertThat(responseHeader.getSqlStatement(), is(expectedStatement));
        responseHeader = iterator.next();
        assertThat(responseHeader.getUpdateCount(), is(1L));
        assertThat(responseHeader.getLastInsertId(), is(0L));
        assertThat(responseHeader.getSqlStatement(), is(expectedStatement));
    }
    
    @Test
    void assertExecuteAfterRepeatedProxyLifecycle() throws SQLException {
        ContextManager contextManager = mockContextManager();
        initBackendExecutorContext(contextManager);
        assertBackendExecutorContextReinitialized(BackendExecutorContext.getInstance().getExecutorEngine());
        String sql = "UPDATE t SET v=v+1 WHERE id=1;UPDATE t SET v=v+1 WHERE id=2;UPDATE t SET v=v+1 WHERE id=3";
        ConnectionSession connectionSession = mockConnectionSession();
        UpdateStatement expectedStatement = mock(UpdateStatement.class);
        ResponseHeader actual = new MySQLMultiStatementsProxyBackendHandler(connectionSession, expectedStatement, sql).execute();
        assertThat(actual, isA(MultiStatementsUpdateResponseHeader.class));
        assertThat(((MultiStatementsUpdateResponseHeader) actual).getUpdateResponseHeaders().size(), is(3));
    }
    
    private void assertBackendExecutorContextReinitialized(final ExecutorEngine previousExecutorEngine) {
        BackendExecutorContext.getInstance().shutdown();
        assertThrows(IllegalStateException.class, () -> BackendExecutorContext.getInstance().getExecutorEngine());
        BackendExecutorContext.getInstance().init();
        assertThat(BackendExecutorContext.getInstance().getExecutorEngine(), is(not(previousExecutorEngine)));
    }
    
    @Test
    void assertExecuteWithSpecifiedDatabaseName() throws SQLException {
        String sql = "UPDATE foo_db.t SET v=v+1 WHERE id=1;UPDATE foo_db.t SET v=v+1 WHERE id=2;UPDATE foo_db.t SET v=v+1 WHERE id=3";
        ConnectionSession connectionSession = mockConnectionSession();
        UpdateStatement expectedStatement = mock(UpdateStatement.class);
        ContextManager contextManager = mockContextManager();
        initBackendExecutorContext(contextManager);
        ResponseHeader actual = new MySQLMultiStatementsProxyBackendHandler(connectionSession, expectedStatement, sql).execute();
        assertThat(actual, isA(MultiStatementsUpdateResponseHeader.class));
        MultiStatementsUpdateResponseHeader actualHeader = (MultiStatementsUpdateResponseHeader) actual;
        assertThat(actualHeader.getUpdateResponseHeaders().size(), is(3));
        Iterator<UpdateResponseHeader> iterator = actualHeader.getUpdateResponseHeaders().iterator();
        UpdateResponseHeader responseHeader = iterator.next();
        assertThat(responseHeader.getUpdateCount(), is(1L));
        assertThat(responseHeader.getLastInsertId(), is(0L));
        assertThat(responseHeader.getSqlStatement(), is(expectedStatement));
        responseHeader = iterator.next();
        assertThat(responseHeader.getUpdateCount(), is(1L));
        assertThat(responseHeader.getLastInsertId(), is(0L));
        assertThat(responseHeader.getSqlStatement(), is(expectedStatement));
        responseHeader = iterator.next();
        assertThat(responseHeader.getUpdateCount(), is(1L));
        assertThat(responseHeader.getLastInsertId(), is(0L));
        assertThat(responseHeader.getSqlStatement(), is(expectedStatement));
    }
    
    @Test
    void assertExecuteWithMultiInsertOnDuplicateKey() throws SQLException {
        String sql = "INSERT INTO t (id, v) VALUES(1,1) ON DUPLICATE KEY UPDATE v=2;"
                + "INSERT INTO t (id, v) VALUES(2,1) ON DUPLICATE KEY UPDATE v=3;INSERT INTO t (id, v) VALUES(2,1) ON DUPLICATE KEY UPDATE v=3";
        ConnectionSession connectionSession = mockConnectionSession();
        UpdateStatement expectedStatement = mock(UpdateStatement.class);
        ContextManager contextManager = mockContextManager();
        initBackendExecutorContext(contextManager);
        ResponseHeader actual = new MySQLMultiStatementsProxyBackendHandler(connectionSession, expectedStatement, sql).execute();
        assertThat(actual, isA(MultiStatementsUpdateResponseHeader.class));
        MultiStatementsUpdateResponseHeader actualHeader = (MultiStatementsUpdateResponseHeader) actual;
        assertThat(actualHeader.getUpdateResponseHeaders().size(), is(3));
        Iterator<UpdateResponseHeader> iterator = actualHeader.getUpdateResponseHeaders().iterator();
        UpdateResponseHeader responseHeader = iterator.next();
        assertThat(responseHeader.getUpdateCount(), is(1L));
        assertThat(responseHeader.getLastInsertId(), is(0L));
        assertThat(responseHeader.getSqlStatement(), is(expectedStatement));
        responseHeader = iterator.next();
        assertThat(responseHeader.getUpdateCount(), is(1L));
        assertThat(responseHeader.getLastInsertId(), is(0L));
        assertThat(responseHeader.getSqlStatement(), is(expectedStatement));
        responseHeader = iterator.next();
        assertThat(responseHeader.getUpdateCount(), is(1L));
        assertThat(responseHeader.getLastInsertId(), is(0L));
        assertThat(responseHeader.getSqlStatement(), is(expectedStatement));
    }
    
    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void assertExecuteWithSplitInsert() throws SQLException {
        String sql = "INSERT INTO t (id, v) VALUES (1, 1), (2, 1) ON DUPLICATE KEY UPDATE v = 2;" + "INSERT INTO t (id, v) VALUES (3, 1) ON DUPLICATE KEY UPDATE v = 3;"
                + "INSERT INTO t (id, v) VALUES (4, 1) ON DUPLICATE KEY UPDATE v = 4";
        ConnectionSession connectionSession = mockConnectionSession();
        UpdateStatement expectedStatement = mock(UpdateStatement.class);
        ContextManager contextManager = mockContextManager(true);
        initBackendExecutorContext(contextManager);
        List<Collection<ExecutionUnit>> statementExecutionUnits = createStatementExecutionUnits();
        List<RouteContext> statementRouteContexts = createStatementRouteContexts();
        try (
                MockedConstruction<KernelProcessor> mockedKernelProcessors = mockConstruction(KernelProcessor.class,
                        (mock, context) -> {
                            int index = context.getCount() - 1;
                            when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class)))
                                    .thenAnswer(invocation -> new ExecutionContext(invocation.getArgument(0), statementExecutionUnits.get(index), statementRouteContexts.get(index)));
                        });
                MockedConstruction<JDBCExecutor> mockedJdbcExecutors = mockConstruction(JDBCExecutor.class,
                        (mock, context) -> when(mock.execute(any(ExecutionGroupContext.class), any())).thenAnswer(invocation -> createUpdateResults(invocation.getArgument(0))))) {
            ResponseHeader actual = new MySQLMultiStatementsProxyBackendHandler(connectionSession, expectedStatement, sql).execute();
            assertThat(actual, isA(MultiStatementsUpdateResponseHeader.class));
            Iterator<UpdateResponseHeader> iterator = ((MultiStatementsUpdateResponseHeader) actual).getUpdateResponseHeaders().iterator();
            UpdateResponseHeader responseHeader = iterator.next();
            assertThat(responseHeader.getUpdateCount(), is(3L));
            assertThat(responseHeader.getSqlStatement(), is(expectedStatement));
            responseHeader = iterator.next();
            assertThat(responseHeader.getUpdateCount(), is(4L));
            assertThat(responseHeader.getSqlStatement(), is(expectedStatement));
            responseHeader = iterator.next();
            assertThat(responseHeader.getUpdateCount(), is(5L));
            assertThat(responseHeader.getSqlStatement(), is(expectedStatement));
        }
    }
    
    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void assertExecuteWithMixedBroadcastAndSplitInserts() throws SQLException {
        String sql = "INSERT INTO t (id, v) VALUES (5, 1) ON DUPLICATE KEY UPDATE v = 2;" + "INSERT INTO t (id, v) VALUES (7, 1), (8, 1) ON DUPLICATE KEY UPDATE v = 3";
        ConnectionSession connectionSession = mockConnectionSession();
        UpdateStatement expectedStatement = mock(UpdateStatement.class);
        ContextManager contextManager = mockContextManager(true);
        initBackendExecutorContext(contextManager);
        List<Collection<ExecutionUnit>> statementExecutionUnits = createMixedStatementExecutionUnits();
        List<RouteContext> statementRouteContexts = createMixedStatementRouteContexts();
        try (
                MockedConstruction<KernelProcessor> mockedKernelProcessors = mockConstruction(KernelProcessor.class,
                        (mock, context) -> {
                            int index = context.getCount() - 1;
                            when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class)))
                                    .thenAnswer(invocation -> new ExecutionContext(invocation.getArgument(0), statementExecutionUnits.get(index), statementRouteContexts.get(index)));
                        });
                MockedConstruction<JDBCExecutor> mockedJdbcExecutors = mockConstruction(JDBCExecutor.class,
                        (mock, context) -> when(mock.execute(any(ExecutionGroupContext.class), any())).thenAnswer(invocation -> createUpdateResults(invocation.getArgument(0))))) {
            ResponseHeader actual = new MySQLMultiStatementsProxyBackendHandler(connectionSession, expectedStatement, sql).execute();
            assertThat(actual, isA(MultiStatementsUpdateResponseHeader.class));
            Iterator<UpdateResponseHeader> iterator = ((MultiStatementsUpdateResponseHeader) actual).getUpdateResponseHeaders().iterator();
            assertThat(iterator.next().getUpdateCount(), is(1L));
            assertThat(iterator.next().getUpdateCount(), is(4L));
        }
    }
    
    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void assertExecuteWithDuplicateProductionFragments() throws SQLException {
        String sql = "INSERT INTO t (id, v) VALUES (1, 1), (2, 1) ON DUPLICATE KEY UPDATE v = 2;" + "INSERT INTO t (id, v) VALUES (3, 1), (2, 1) ON DUPLICATE KEY UPDATE v = 2";
        ConnectionSession connectionSession = mockConnectionSession();
        UpdateStatement expectedStatement = mock(UpdateStatement.class);
        ContextManager contextManager = mockContextManager(true);
        initBackendExecutorContext(contextManager);
        List<Collection<ExecutionUnit>> statementExecutionUnits = createDuplicateProductionExecutionUnits();
        List<RouteContext> statementRouteContexts = createDuplicateProductionRouteContexts();
        try (
                MockedConstruction<KernelProcessor> mockedKernelProcessors = mockConstruction(KernelProcessor.class,
                        (mock, context) -> {
                            int index = context.getCount() - 1;
                            when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class)))
                                    .thenAnswer(invocation -> new ExecutionContext(invocation.getArgument(0), statementExecutionUnits.get(index), statementRouteContexts.get(index)));
                        });
                MockedConstruction<JDBCExecutor> mockedJdbcExecutors = mockConstruction(JDBCExecutor.class,
                        (mock, context) -> when(mock.execute(any(ExecutionGroupContext.class), any())).thenAnswer(invocation -> createUpdateResults(invocation.getArgument(0))))) {
            ResponseHeader actual = new MySQLMultiStatementsProxyBackendHandler(connectionSession, expectedStatement, sql).execute();
            assertThat(actual, isA(MultiStatementsUpdateResponseHeader.class));
            Iterator<UpdateResponseHeader> iterator = ((MultiStatementsUpdateResponseHeader) actual).getUpdateResponseHeaders().iterator();
            assertThat(iterator.next().getUpdateCount(), is(3L));
            assertThat(iterator.next().getUpdateCount(), is(6L));
            verify(statement, times(2)).addBatch("INSERT INTO t (id, v) VALUES (2, 1) ON DUPLICATE KEY UPDATE v = 2");
            verify(statement).addBatch("INSERT INTO t (id, v) VALUES (1, 1) ON DUPLICATE KEY UPDATE v = 2");
            verify(statement).addBatch("INSERT INTO t (id, v) VALUES (3, 1) ON DUPLICATE KEY UPDATE v = 3");
        }
    }
    
    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void assertExecuteWithInterleavedProductionFragmentsPreservesOrder() throws SQLException {
        String sql = "INSERT INTO t (id, v) VALUES (2, 1) ON DUPLICATE KEY UPDATE v = 2;"
                + "INSERT INTO t (id, v) VALUES (2, 1) ON DUPLICATE KEY UPDATE v = 3;"
                + "INSERT INTO t (id, v) VALUES (2, 1) ON DUPLICATE KEY UPDATE v = 2";
        ConnectionSession connectionSession = mockConnectionSession();
        UpdateStatement expectedStatement = mock(UpdateStatement.class);
        ContextManager contextManager = mockContextManager(true);
        initBackendExecutorContext(contextManager);
        List<Collection<ExecutionUnit>> statementExecutionUnits = createInterleavedStatementExecutionUnits();
        List<RouteContext> statementRouteContexts = createSplitRouteContexts(3);
        List<List<String>> executedSQLs = new ArrayList<>(3);
        try (
                MockedConstruction<KernelProcessor> mockedKernelProcessors = mockConstruction(KernelProcessor.class,
                        (mock, context) -> {
                            int index = context.getCount() - 1;
                            when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class)))
                                    .thenAnswer(invocation -> new ExecutionContext(invocation.getArgument(0), statementExecutionUnits.get(index), statementRouteContexts.get(index)));
                        });
                MockedConstruction<JDBCExecutor> mockedJdbcExecutors = mockConstruction(JDBCExecutor.class,
                        (mock, context) -> when(mock.execute(any(ExecutionGroupContext.class), any())).thenAnswer(invocation -> {
                            ExecutionGroupContext<JDBCExecutionUnit> executionGroupContext = invocation.getArgument(0);
                            executedSQLs.add(collectSQLs(executionGroupContext));
                            return createUpdateResults(executionGroupContext);
                        }))) {
            ResponseHeader actual = new MySQLMultiStatementsProxyBackendHandler(connectionSession, expectedStatement, sql).execute();
            assertThat(actual, isA(MultiStatementsUpdateResponseHeader.class));
            Iterator<UpdateResponseHeader> iterator = ((MultiStatementsUpdateResponseHeader) actual).getUpdateResponseHeaders().iterator();
            assertThat(iterator.next().getUpdateCount(), is(3L));
            assertThat(iterator.next().getUpdateCount(), is(3L));
            assertThat(iterator.next().getUpdateCount(), is(5L));
            assertThat(executedSQLs.size(), is(3));
            List<String> productionSQLs = new ArrayList<>(3);
            for (List<String> each : executedSQLs) {
                assertThat(each.size(), is(2));
                productionSQLs.add(each.get(0));
            }
            assertThat(productionSQLs, is(Arrays.asList(
                    "INSERT INTO t (id, v) VALUES (2, 1) ON DUPLICATE KEY UPDATE v = 2",
                    "INSERT INTO t (id, v) VALUES (2, 1) ON DUPLICATE KEY UPDATE v = 3",
                    "INSERT INTO t (id, v) VALUES (2, 1) ON DUPLICATE KEY UPDATE v = 2")));
        }
    }
    
    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void assertExecuteWithNonRepeatingProductionShapesAndMultipleConnectionsPreservesOrder() throws SQLException {
        String firstSQL = "INSERT INTO t (id, v) VALUES (2, 1) ON DUPLICATE KEY UPDATE v = 2";
        String secondSQL = "INSERT INTO t (id, v) VALUES (2, 1) ON DUPLICATE KEY UPDATE v = 3";
        String sql = firstSQL + ";" + secondSQL + ";" + secondSQL;
        ConnectionSession connectionSession = mockConnectionSession();
        UpdateStatement expectedStatement = mock(UpdateStatement.class);
        ContextManager contextManager = mockContextManager(true, 2);
        initBackendExecutorContext(contextManager);
        List<String> statementSQLs = Arrays.asList(firstSQL, secondSQL, secondSQL);
        List<List<String>> executedSQLs = new ArrayList<>(3);
        try (
                MockedConstruction<KernelProcessor> mockedKernelProcessors = mockConstruction(KernelProcessor.class,
                        (mock, context) -> {
                            int index = context.getCount() - 1;
                            when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class)))
                                    .thenAnswer(invocation -> new ExecutionContext(invocation.getArgument(0),
                                            Collections.singletonList(new ExecutionUnit("foo_ds", new SQLUnit(statementSQLs.get(index), Collections.emptyList()))), new RouteContext()));
                        });
                MockedConstruction<JDBCExecutor> mockedJdbcExecutors = mockConstruction(JDBCExecutor.class,
                        (mock, context) -> when(mock.execute(any(ExecutionGroupContext.class), any())).thenAnswer(invocation -> {
                            executedSQLs.add(collectSQLs(invocation.getArgument(0)));
                            return Collections.singletonList(new int[]{1});
                        }))) {
            ResponseHeader actual = new MySQLMultiStatementsProxyBackendHandler(connectionSession, expectedStatement, sql).execute();
            assertThat(actual, isA(MultiStatementsUpdateResponseHeader.class));
            Iterator<UpdateResponseHeader> iterator = ((MultiStatementsUpdateResponseHeader) actual).getUpdateResponseHeaders().iterator();
            assertThat(iterator.next().getUpdateCount(), is(1L));
            assertThat(iterator.next().getUpdateCount(), is(1L));
            assertThat(iterator.next().getUpdateCount(), is(1L));
            assertThat(executedSQLs, is(Arrays.asList(Collections.singletonList(firstSQL), Collections.singletonList(secondSQL), Collections.singletonList(secondSQL))));
        }
    }
    
    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void assertExecuteWithAutocommitCommitsOnlySuccessfulStatementFragments() throws SQLException {
        String sql = "INSERT INTO t (id, v) VALUES (5, 1) ON DUPLICATE KEY UPDATE v = 2;"
                + "INSERT INTO t (id, v) VALUES (2, 1) ON DUPLICATE KEY UPDATE v = 2;"
                + "INSERT INTO t (id, v) VALUES (4, 1) ON DUPLICATE KEY UPDATE v = 4";
        ConnectionSession connectionSession = mockConnectionSession();
        when(connectionSession.isAutoCommit()).thenReturn(true);
        when(connectionSession.getConnectionContext().getTransactionContext().getTransactionType()).thenReturn(Optional.of("XA"));
        UpdateStatement expectedStatement = mock(UpdateStatement.class);
        ContextManager contextManager = mockContextManager(true);
        initBackendExecutorContext(contextManager);
        List<Collection<ExecutionUnit>> statementExecutionUnits = createAutocommitIsolationExecutionUnits();
        List<RouteContext> statementRouteContexts = Arrays.asList(new RouteContext(), createSplitRouteContext(), createSplitRouteContext());
        try (
                MockedConstruction<KernelProcessor> mockedKernelProcessors = mockConstruction(KernelProcessor.class,
                        (mock, context) -> {
                            int index = context.getCount() - 1;
                            when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class)))
                                    .thenAnswer(invocation -> new ExecutionContext(invocation.getArgument(0), statementExecutionUnits.get(index), statementRouteContexts.get(index)));
                        });
                MockedConstruction<JDBCExecutor> mockedJdbcExecutors = mockConstruction(JDBCExecutor.class,
                        (mock, context) -> when(mock.execute(any(ExecutionGroupContext.class), any())).thenAnswer(invocation -> {
                            ExecutionGroupContext<JDBCExecutionUnit> executionGroupContext = invocation.getArgument(0);
                            if (collectSQLs(executionGroupContext).stream().anyMatch(each -> each.contains("(4, 1)"))) {
                                throw new SQLException("foo");
                            }
                            return createUpdateResults(executionGroupContext);
                        }));
                MockedConstruction<ProxyBackendTransactionManager> transactionManagers = mockConstruction(ProxyBackendTransactionManager.class)) {
            assertThrows(SQLException.class, () -> new MySQLMultiStatementsProxyBackendHandler(connectionSession, expectedStatement, sql).execute());
            verify(mockedJdbcExecutors.constructed().get(0), times(3)).execute(any(), any());
            assertThat(transactionManagers.constructed().size(), is(2));
            ProxyBackendTransactionManager committedTransaction = transactionManagers.constructed().get(0);
            verify(committedTransaction).begin();
            verify(committedTransaction).commit();
            verify(committedTransaction, never()).rollback();
            ProxyBackendTransactionManager rolledBackTransaction = transactionManagers.constructed().get(1);
            verify(rolledBackTransaction).begin();
            verify(rolledBackTransaction).rollback();
            verify(rolledBackTransaction, never()).commit();
        }
    }
    
    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void assertExecuteSplitInsertRollsBackWhenOneDataSourceFails() throws SQLException {
        String sql = "INSERT INTO t (id, v) VALUES (1, 1), (2, 1) ON DUPLICATE KEY UPDATE v = 2;"
                + "INSERT INTO t (id, v) VALUES (3, 1) ON DUPLICATE KEY UPDATE v = 3;"
                + "INSERT INTO t (id, v) VALUES (4, 1) ON DUPLICATE KEY UPDATE v = 4";
        ConnectionSession connectionSession = mockConnectionSession();
        when(connectionSession.isAutoCommit()).thenReturn(true);
        when(connectionSession.getConnectionContext().getTransactionContext().getTransactionType()).thenReturn(Optional.of("XA"));
        UpdateStatement expectedStatement = mock(UpdateStatement.class);
        ContextManager contextManager = mockContextManager(true);
        initBackendExecutorContext(contextManager);
        List<Collection<ExecutionUnit>> statementExecutionUnits = createStatementExecutionUnits();
        List<RouteContext> statementRouteContexts = createStatementRouteContexts();
        try (
                MockedConstruction<KernelProcessor> mockedKernelProcessors = mockConstruction(KernelProcessor.class,
                        (mock, context) -> {
                            int index = context.getCount() - 1;
                            when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class)))
                                    .thenAnswer(invocation -> new ExecutionContext(invocation.getArgument(0), statementExecutionUnits.get(index), statementRouteContexts.get(index)));
                        });
                MockedConstruction<JDBCExecutor> mockedJdbcExecutors = mockConstruction(JDBCExecutor.class,
                        (mock, context) -> when(mock.execute(any(ExecutionGroupContext.class), any())).thenThrow(new SQLException("")));
                MockedConstruction<ProxyBackendTransactionManager> transactionManagers = mockConstruction(ProxyBackendTransactionManager.class)) {
            assertThrows(SQLException.class, () -> new MySQLMultiStatementsProxyBackendHandler(connectionSession, expectedStatement, sql).execute());
            ProxyBackendTransactionManager transactionManager = transactionManagers.constructed().get(0);
            verify(transactionManager).begin();
            verify(transactionManager).rollback();
            verify(transactionManager, never()).commit();
        }
    }
    
    private List<Collection<ExecutionUnit>> createStatementExecutionUnits() {
        List<Collection<ExecutionUnit>> result = new ArrayList<>(3);
        result.add(Arrays.asList(new ExecutionUnit("foo_ds", new SQLUnit("INSERT INTO t (id, v) VALUES (2, 1) ON DUPLICATE KEY UPDATE v = 2", Collections.emptyList())),
                new ExecutionUnit("shadow_ds", new SQLUnit("INSERT INTO t (id, v) VALUES (1, 1) ON DUPLICATE KEY UPDATE v = 2", Collections.emptyList()))));
        result.add(Collections.singletonList(new ExecutionUnit("foo_ds", new SQLUnit("INSERT INTO t (id, v) VALUES (3, 1) ON DUPLICATE KEY UPDATE v = 3", Collections.emptyList()))));
        result.add(Collections.singletonList(new ExecutionUnit("foo_ds", new SQLUnit("INSERT INTO t (id, v) VALUES (4, 1) ON DUPLICATE KEY UPDATE v = 4", Collections.emptyList()))));
        return result;
    }
    
    private List<RouteContext> createStatementRouteContexts() {
        List<RouteContext> result = new ArrayList<>(3);
        RouteContext splitRouteContext = new RouteContext();
        RouteUnit productionRouteUnit = new RouteUnit(new RouteMapper("foo_ds", "foo_ds"), Collections.singleton(new RouteMapper("t", "t")));
        RouteUnit shadowRouteUnit = new RouteUnit(new RouteMapper("foo_ds", "shadow_ds"), Collections.singleton(new RouteMapper("t", "t")));
        splitRouteContext.getRouteUnits().add(productionRouteUnit);
        splitRouteContext.getRouteUnits().add(shadowRouteUnit);
        splitRouteContext.getRouteUnitInsertValueIndexes().put(productionRouteUnit, Collections.singletonList(0));
        splitRouteContext.getRouteUnitInsertValueIndexes().put(shadowRouteUnit, Collections.singletonList(1));
        result.add(splitRouteContext);
        result.add(new RouteContext());
        result.add(new RouteContext());
        return result;
    }
    
    private List<Collection<ExecutionUnit>> createMixedStatementExecutionUnits() {
        List<Collection<ExecutionUnit>> result = new ArrayList<>(2);
        result.add(Arrays.asList(new ExecutionUnit("foo_ds", new SQLUnit("INSERT INTO t (id, v) VALUES (5, 1) ON DUPLICATE KEY UPDATE v = 2", Collections.emptyList())),
                new ExecutionUnit("shadow_ds", new SQLUnit("INSERT INTO t (id, v) VALUES (6, 1) ON DUPLICATE KEY UPDATE v = 2", Collections.emptyList()))));
        result.add(Arrays.asList(new ExecutionUnit("foo_ds", new SQLUnit("INSERT INTO t (id, v) VALUES (7, 1) ON DUPLICATE KEY UPDATE v = 3", Collections.emptyList())),
                new ExecutionUnit("shadow_ds", new SQLUnit("INSERT INTO t (id, v) VALUES (8, 1) ON DUPLICATE KEY UPDATE v = 3", Collections.emptyList()))));
        return result;
    }
    
    private List<RouteContext> createMixedStatementRouteContexts() {
        List<RouteContext> result = new ArrayList<>(2);
        result.add(new RouteContext());
        RouteContext splitRouteContext = new RouteContext();
        RouteUnit productionRouteUnit = new RouteUnit(new RouteMapper("foo_ds", "foo_ds"), Collections.singleton(new RouteMapper("t", "t")));
        RouteUnit shadowRouteUnit = new RouteUnit(new RouteMapper("foo_ds", "shadow_ds"), Collections.singleton(new RouteMapper("t", "t")));
        splitRouteContext.getRouteUnits().add(productionRouteUnit);
        splitRouteContext.getRouteUnits().add(shadowRouteUnit);
        splitRouteContext.getRouteUnitInsertValueIndexes().put(productionRouteUnit, Collections.singletonList(0));
        splitRouteContext.getRouteUnitInsertValueIndexes().put(shadowRouteUnit, Collections.singletonList(1));
        result.add(splitRouteContext);
        return result;
    }
    
    private List<Collection<ExecutionUnit>> createDuplicateProductionExecutionUnits() {
        List<Collection<ExecutionUnit>> result = new ArrayList<>(2);
        result.add(Arrays.asList(new ExecutionUnit("foo_ds", new SQLUnit("INSERT INTO t (id, v) VALUES (2, 1) ON DUPLICATE KEY UPDATE v = 2", Collections.emptyList())),
                new ExecutionUnit("shadow_ds", new SQLUnit("INSERT INTO t (id, v) VALUES (1, 1) ON DUPLICATE KEY UPDATE v = 2", Collections.emptyList()))));
        result.add(Arrays.asList(new ExecutionUnit("foo_ds", new SQLUnit("INSERT INTO t (id, v) VALUES (2, 1) ON DUPLICATE KEY UPDATE v = 2", Collections.emptyList())),
                new ExecutionUnit("shadow_ds", new SQLUnit("INSERT INTO t (id, v) VALUES (3, 1) ON DUPLICATE KEY UPDATE v = 3", Collections.emptyList()))));
        return result;
    }
    
    private List<RouteContext> createDuplicateProductionRouteContexts() {
        List<RouteContext> result = new ArrayList<>(2);
        for (int i = 0; i < 2; i++) {
            RouteContext splitRouteContext = new RouteContext();
            RouteUnit productionRouteUnit = new RouteUnit(new RouteMapper("foo_ds", "foo_ds"), Collections.singleton(new RouteMapper("t", "t")));
            RouteUnit shadowRouteUnit = new RouteUnit(new RouteMapper("foo_ds", "shadow_ds"), Collections.singleton(new RouteMapper("t", "t")));
            splitRouteContext.getRouteUnits().add(productionRouteUnit);
            splitRouteContext.getRouteUnits().add(shadowRouteUnit);
            splitRouteContext.getRouteUnitInsertValueIndexes().put(productionRouteUnit, Collections.singletonList(0));
            splitRouteContext.getRouteUnitInsertValueIndexes().put(shadowRouteUnit, Collections.singletonList(1));
            result.add(splitRouteContext);
        }
        return result;
    }
    
    private List<Collection<ExecutionUnit>> createInterleavedStatementExecutionUnits() {
        List<Collection<ExecutionUnit>> result = new ArrayList<>(3);
        result.add(createSplitExecutionUnits("(2, 1)", 2, "(5, 1)", 2));
        result.add(createSplitExecutionUnits("(2, 1)", 3, "(6, 1)", 3));
        result.add(createSplitExecutionUnits("(2, 1)", 2, "(7, 1)", 2));
        return result;
    }
    
    private List<Collection<ExecutionUnit>> createAutocommitIsolationExecutionUnits() {
        List<Collection<ExecutionUnit>> result = new ArrayList<>(3);
        result.add(Collections.singletonList(new ExecutionUnit("foo_ds",
                new SQLUnit("INSERT INTO t (id, v) VALUES (5, 1) ON DUPLICATE KEY UPDATE v = 2", Collections.emptyList()))));
        result.add(createSplitExecutionUnits("(2, 1)", 2, "(1, 1)", 2));
        result.add(createSplitExecutionUnits("(4, 1)", 4, "(3, 1)", 4));
        return result;
    }
    
    private Collection<ExecutionUnit> createSplitExecutionUnits(final String productionValue, final int productionUpdatedValue, final String shadowValue, final int shadowUpdatedValue) {
        return Arrays.asList(
                new ExecutionUnit("foo_ds", new SQLUnit(String.format("INSERT INTO t (id, v) VALUES %s ON DUPLICATE KEY UPDATE v = %d", productionValue, productionUpdatedValue),
                        Collections.emptyList())),
                new ExecutionUnit("shadow_ds", new SQLUnit(String.format("INSERT INTO t (id, v) VALUES %s ON DUPLICATE KEY UPDATE v = %d", shadowValue, shadowUpdatedValue),
                        Collections.emptyList())));
    }
    
    private List<RouteContext> createSplitRouteContexts(final int count) {
        List<RouteContext> result = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            result.add(createSplitRouteContext());
        }
        return result;
    }
    
    private RouteContext createSplitRouteContext() {
        RouteContext result = new RouteContext();
        RouteUnit productionRouteUnit = new RouteUnit(new RouteMapper("foo_ds", "foo_ds"), Collections.singleton(new RouteMapper("t", "t")));
        RouteUnit shadowRouteUnit = new RouteUnit(new RouteMapper("foo_ds", "shadow_ds"), Collections.singleton(new RouteMapper("t", "t")));
        result.getRouteUnits().add(productionRouteUnit);
        result.getRouteUnits().add(shadowRouteUnit);
        result.getRouteUnitInsertValueIndexes().put(productionRouteUnit, Collections.singletonList(0));
        result.getRouteUnitInsertValueIndexes().put(shadowRouteUnit, Collections.singletonList(1));
        return result;
    }
    
    private List<String> collectSQLs(final ExecutionGroupContext<JDBCExecutionUnit> executionGroupContext) {
        List<String> result = new ArrayList<>(2);
        for (ExecutionGroup<JDBCExecutionUnit> eachGroup : executionGroupContext.getInputGroups()) {
            for (JDBCExecutionUnit each : eachGroup.getInputs()) {
                result.add(each.getExecutionUnit().getSqlUnit().getSql());
            }
        }
        return result;
    }
    
    private List<int[]> createUpdateResults(final ExecutionGroupContext<JDBCExecutionUnit> executionGroupContext) {
        List<int[]> result = new ArrayList<>(4);
        for (ExecutionGroup<JDBCExecutionUnit> each : executionGroupContext.getInputGroups()) {
            addUpdateResults(result, each);
        }
        return result;
    }
    
    private void addUpdateResults(final List<int[]> results, final ExecutionGroup<JDBCExecutionUnit> executionGroup) {
        for (JDBCExecutionUnit each : executionGroup.getInputs()) {
            results.add(createUpdateResult(each.getExecutionUnit().getSqlUnit().getSql()));
        }
    }
    
    private int[] createUpdateResult(final String sql) {
        if (sql.contains("(1, 1)")) {
            return new int[]{1};
        }
        if (sql.contains("(2, 1)")) {
            return new int[]{2, 2};
        }
        if (sql.contains("(3, 1)")) {
            return new int[]{4};
        }
        if (sql.contains("(4, 1)")) {
            return new int[]{5};
        }
        if (sql.contains("(5, 1)")) {
            return new int[]{1};
        }
        if (sql.contains("(6, 1)")) {
            return new int[]{1};
        }
        if (sql.contains("(7, 1)")) {
            return new int[]{3};
        }
        if (sql.contains("(8, 1)")) {
            return new int[]{1};
        }
        throw new IllegalArgumentException(sql);
    }
    
    private void initBackendExecutorContext(final ContextManager contextManager) {
        when(ProxyContext.getInstance().getContextManager()).thenReturn(contextManager);
        BackendExecutorContext.getInstance().init();
    }
    
    private ConnectionSession mockConnectionSession() throws SQLException {
        ConnectionSession result = mock(ConnectionSession.class, RETURNS_DEEP_STUBS);
        when(result.getCurrentDatabaseName()).thenReturn("foo_db");
        when(result.getUsedDatabaseName()).thenReturn("foo_db");
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        when(connection.getMetaData().getURL()).thenReturn("jdbc:mysql://127.0.0.1/db");
        statement = mock(Statement.class);
        when(statement.getConnection()).thenReturn(connection);
        when(statement.executeBatch()).thenReturn(new int[]{1, 1, 1});
        ProxyDatabaseConnectionManager databaseConnectionManager = mock(ProxyDatabaseConnectionManager.class);
        when(databaseConnectionManager.getConnections(any(), nullable(String.class), anyInt(), anyInt(), any(ConnectionMode.class))).thenReturn(Collections.singletonList(connection));
        when(result.getDatabaseConnectionManager()).thenReturn(databaseConnectionManager);
        JDBCBackendStatement backendStatement = mock(JDBCBackendStatement.class);
        when(backendStatement.createStorageResource(eq(connection), any(ConnectionMode.class), any(StatementOption.class), nullable(DatabaseType.class))).thenReturn(statement);
        when(result.getStatementManager()).thenReturn(backendStatement);
        return result;
    }
    
    private ContextManager mockContextManager() {
        return mockContextManager(false);
    }
    
    private ContextManager mockContextManager(final boolean containsShadowDataSource) {
        return mockContextManager(containsShadowDataSource, 1);
    }
    
    private ContextManager mockContextManager(final boolean containsShadowDataSource, final int maxConnectionsSizePerQuery) {
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        ResourceMetaData resourceMetaData = mock(ResourceMetaData.class, RETURNS_DEEP_STUBS);
        when(database.getResourceMetaData()).thenReturn(resourceMetaData);
        Map<String, StorageUnit> storageUnits = new HashMap<>(2, 1F);
        StorageUnit storageUnit = mock(StorageUnit.class, RETURNS_DEEP_STUBS);
        when(storageUnit.getStorageType()).thenReturn(TypedSPILoader.getService(DatabaseType.class, "FIXTURE"));
        storageUnits.put("foo_ds", storageUnit);
        Collection<String> instanceDataSourceNames = new LinkedList<>(Collections.singletonList("foo_ds"));
        if (containsShadowDataSource) {
            StorageUnit shadowStorageUnit = mock(StorageUnit.class, RETURNS_DEEP_STUBS);
            when(shadowStorageUnit.getStorageType()).thenReturn(TypedSPILoader.getService(DatabaseType.class, "FIXTURE"));
            storageUnits.put("shadow_ds", shadowStorageUnit);
            instanceDataSourceNames.add("shadow_ds");
        }
        when(resourceMetaData.getAllInstanceDataSourceNames()).thenReturn(instanceDataSourceNames);
        when(resourceMetaData.getStorageUnits()).thenReturn(storageUnits);
        when(database.getProtocolType()).thenReturn(TypedSPILoader.getService(DatabaseType.class, "MySQL"));
        when(database.getRuleMetaData()).thenReturn(new RuleMetaData(Collections.emptyList()));
        RuleMetaData globalRuleMetaData = new RuleMetaData(
                Arrays.asList(new SQLParserRule(new DefaultSQLParserRuleConfigurationBuilder().build()), new SQLTranslatorRule(new DefaultSQLTranslatorRuleConfigurationBuilder().build())));
        ContextManager result = mock(ContextManager.class, RETURNS_DEEP_STUBS);
        when(result.getMetaDataContexts().getMetaData().getGlobalRuleMetaData()).thenReturn(globalRuleMetaData);
        when(result.getMetaDataContexts().getMetaData().getProps().<Integer>getValue(ConfigurationPropertyKey.KERNEL_EXECUTOR_SIZE)).thenReturn(1);
        when(result.getMetaDataContexts().getMetaData().getProps().<Boolean>getValue(ConfigurationPropertyKey.SQL_SHOW)).thenReturn(false);
        when(result.getMetaDataContexts().getMetaData().getProps().<Integer>getValue(ConfigurationPropertyKey.MAX_CONNECTIONS_SIZE_PER_QUERY)).thenReturn(maxConnectionsSizePerQuery);
        ShardingSphereSchema schema = mock(ShardingSphereSchema.class, RETURNS_DEEP_STUBS);
        ShardingSphereTable table = new ShardingSphereTable("t", Arrays.asList(new ShardingSphereColumn("id", Types.BIGINT, true, false, false, false, true, false),
                new ShardingSphereColumn("v", Types.INTEGER, false, false, false, false, true, false)), Collections.emptyList(), Collections.emptyList());
        when(database.getSchema("foo_db")).thenReturn(schema);
        when(database.getSchema(new IdentifierValue("foo_db"))).thenReturn(schema);
        when(schema.getTable("t")).thenReturn(table);
        when(schema.getTable(new IdentifierValue("t"))).thenReturn(table);
        when(result.getMetaDataContexts().getMetaData().containsDatabase("foo_db")).thenReturn(true);
        when(result.getMetaDataContexts().getMetaData().containsDatabase(new IdentifierValue("foo_db"))).thenReturn(true);
        when(result.getMetaDataContexts().getMetaData().getDatabase("foo_db")).thenReturn(database);
        when(result.getMetaDataContexts().getMetaData().getDatabase(new IdentifierValue("foo_db"))).thenReturn(database);
        when(database.getDefaultSchemaName()).thenReturn("foo_db");
        when(database.containsSchema("foo_db")).thenReturn(true);
        when(database.containsSchema(new IdentifierValue("foo_db"))).thenReturn(true);
        when(schema.containsTable("t")).thenReturn(true);
        when(schema.containsTable(new IdentifierValue("t"))).thenReturn(true);
        when(result.getMetaDataContexts().getMetaData().getProps()).thenReturn(new ConfigurationProperties(new Properties()));
        return result;
    }
}
