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

package org.apache.shardingsphere.proxy.backend.connector.jdbc.executor;

import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.exception.core.exception.syntax.database.UnknownDatabaseException;
import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.executor.kernel.model.ExecutionGroupContext;
import org.apache.shardingsphere.infra.executor.kernel.model.ExecutionGroupReportContext;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.driver.jdbc.JDBCExecutionUnit;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.driver.jdbc.JDBCExecutor;
import org.apache.shardingsphere.infra.executor.sql.execute.result.ExecuteResult;
import org.apache.shardingsphere.infra.executor.sql.prepare.driver.jdbc.JDBCDriverType;
import org.apache.shardingsphere.infra.executor.sql.process.ProcessEngine;
import org.apache.shardingsphere.infra.executor.sql.process.ProcessRegistry;
import org.apache.shardingsphere.infra.metadata.database.resource.ResourceMetaData;
import org.apache.shardingsphere.infra.session.query.QueryContext;
import org.apache.shardingsphere.mode.manager.ContextManager;
import org.apache.shardingsphere.proxy.backend.connector.DatabaseProxyConnector;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.executor.callback.ProxyJDBCExecutorCallback;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.executor.callback.ProxyJDBCExecutorCallbackFactory;
import org.apache.shardingsphere.proxy.backend.context.ProxyContext;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.mockito.internal.configuration.plugins.Plugins;

import java.sql.SQLException;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ProxyJDBCExecutorTest {
    
    private Object originalBackendHandlerFactory;
    
    private Object originalDistSQLBackendHandlerFactory;
    
    @BeforeEach
    void saveHandlerFactories() throws ReflectiveOperationException {
        originalBackendHandlerFactory = Plugins.getMemberAccessor().get(ProxyContext.class.getDeclaredField("backendHandlerFactory"), ProxyContext.getInstance());
        originalDistSQLBackendHandlerFactory = Plugins.getMemberAccessor().get(ProxyContext.class.getDeclaredField("distSQLBackendHandlerFactory"), ProxyContext.getInstance());
    }
    
    @AfterEach
    void restoreHandlerFactories() throws ReflectiveOperationException {
        Plugins.getMemberAccessor().set(ProxyContext.class.getDeclaredField("backendHandlerFactory"), ProxyContext.getInstance(), originalBackendHandlerFactory);
        Plugins.getMemberAccessor().set(ProxyContext.class.getDeclaredField("distSQLBackendHandlerFactory"), ProxyContext.getInstance(), originalDistSQLBackendHandlerFactory);
    }
    
    @Test
    void assertExecuteWithCallbacks() throws SQLException, ReflectiveOperationException {
        Object originalContextManager = Plugins.getMemberAccessor().get(ProxyContext.class.getDeclaredField("contextManager"), ProxyContext.getInstance());
        ContextManager contextManager = mock(ContextManager.class, RETURNS_DEEP_STUBS);
        try {
            ProxyContext.init(contextManager);
            JDBCDriverType type = JDBCDriverType.STATEMENT;
            ConnectionSession connectionSession = mock(ConnectionSession.class);
            when(connectionSession.getUsedDatabaseName()).thenReturn("logic_db");
            DatabaseProxyConnector databaseProxyConnector = mock(DatabaseProxyConnector.class);
            JDBCExecutor jdbcExecutor = mock(JDBCExecutor.class);
            ProxyJDBCExecutor executor = new ProxyJDBCExecutor(type, connectionSession, databaseProxyConnector, jdbcExecutor);
            SQLStatement sqlStatement = mock(SQLStatement.class);
            QueryContext queryContext = mockQueryContext(sqlStatement);
            ExecutionGroupContext<JDBCExecutionUnit> executionGroupContext = new ExecutionGroupContext<>(Collections.emptyList(), new ExecutionGroupReportContext("pid", "logic_db"));
            ProxyJDBCExecutorCallback firstCallback = mock(ProxyJDBCExecutorCallback.class);
            ProxyJDBCExecutorCallback secondCallback = mock(ProxyJDBCExecutorCallback.class);
            List<ExecuteResult> expected = Collections.singletonList(mock(ExecuteResult.class));
            Function<DatabaseType, Optional<DialectJDBCQueryResultFactory>> queryResultFactorySelector = ignored -> Optional.empty();
            try (MockedStatic<ProxyJDBCExecutorCallbackFactory> mockedStatic = mockStatic(ProxyJDBCExecutorCallbackFactory.class)) {
                ResourceMetaData resourceMetaData = contextManager.getDatabase("logic_db").getResourceMetaData();
                DatabaseType protocolType = contextManager.getDatabase("logic_db").getProtocolType();
                mockedStatic.when(() -> ProxyJDBCExecutorCallbackFactory.newInstance(type, protocolType, resourceMetaData, sqlStatement, databaseProxyConnector, true, false, true,
                        queryResultFactorySelector)).thenReturn(firstCallback);
                mockedStatic.when(() -> ProxyJDBCExecutorCallbackFactory.newInstance(type, protocolType, resourceMetaData, sqlStatement, databaseProxyConnector, true, false, false,
                        queryResultFactorySelector)).thenReturn(secondCallback);
                when(jdbcExecutor.execute(executionGroupContext, firstCallback, secondCallback)).thenReturn(expected);
                assertThat(executor.execute(queryContext, executionGroupContext, true, false, queryResultFactorySelector), is(expected));
                mockedStatic.verify(() -> ProxyJDBCExecutorCallbackFactory.newInstance(type, protocolType, resourceMetaData, sqlStatement, databaseProxyConnector, true, false, true,
                        queryResultFactorySelector));
                mockedStatic.verify(() -> ProxyJDBCExecutorCallbackFactory.newInstance(type, protocolType, resourceMetaData, sqlStatement, databaseProxyConnector, true, false, false,
                        queryResultFactorySelector));
            }
        } finally {
            ProcessRegistry.getInstance().remove("pid");
            Plugins.getMemberAccessor().set(ProxyContext.class.getDeclaredField("contextManager"), ProxyContext.getInstance(), originalContextManager);
        }
    }
    
    @Test
    void assertExecuteWithUnknownDatabase() throws ReflectiveOperationException {
        Object originalContextManager = Plugins.getMemberAccessor().get(ProxyContext.class.getDeclaredField("contextManager"), ProxyContext.getInstance());
        ContextManager contextManager = mock(ContextManager.class);
        try {
            ProxyContext.init(contextManager);
            UnknownDatabaseException expected = new UnknownDatabaseException("foo_db");
            when(contextManager.getDatabase("foo_db")).thenThrow(expected);
            ConnectionSession connectionSession = mock(ConnectionSession.class);
            when(connectionSession.getUsedDatabaseName()).thenReturn("foo_db");
            JDBCExecutor jdbcExecutor = mock(JDBCExecutor.class);
            ProxyJDBCExecutor executor = new ProxyJDBCExecutor(JDBCDriverType.STATEMENT, connectionSession, mock(DatabaseProxyConnector.class), jdbcExecutor);
            ProcessEngine processEngine = mock(ProcessEngine.class);
            Plugins.getMemberAccessor().set(ProxyJDBCExecutor.class.getDeclaredField("processEngine"), executor, processEngine);
            ExecutionGroupContext<JDBCExecutionUnit> executionGroupContext = new ExecutionGroupContext<>(Collections.emptyList(), new ExecutionGroupReportContext("foo_pid", "foo_db"));
            assertThat(assertThrows(UnknownDatabaseException.class, () -> executor.execute(mock(QueryContext.class), executionGroupContext, false, true, ignored -> Optional.empty())),
                    sameInstance(expected));
            verify(processEngine).completeSQLExecution("foo_pid");
            verifyNoInteractions(jdbcExecutor);
        } finally {
            Plugins.getMemberAccessor().set(ProxyContext.class.getDeclaredField("contextManager"), ProxyContext.getInstance(), originalContextManager);
        }
    }
    
    @Test
    void assertExecuteWithSQLException() throws SQLException, ReflectiveOperationException {
        Object originalContextManager = Plugins.getMemberAccessor().get(ProxyContext.class.getDeclaredField("contextManager"), ProxyContext.getInstance());
        ContextManager contextManager = mock(ContextManager.class, RETURNS_DEEP_STUBS);
        try {
            ProxyContext.init(contextManager);
            ConnectionSession connectionSession = mock(ConnectionSession.class);
            when(connectionSession.getUsedDatabaseName()).thenReturn("foo_db");
            JDBCExecutor jdbcExecutor = mock(JDBCExecutor.class);
            ProxyJDBCExecutor executor = new ProxyJDBCExecutor(JDBCDriverType.STATEMENT, connectionSession, mock(DatabaseProxyConnector.class), jdbcExecutor);
            ProcessEngine processEngine = mock(ProcessEngine.class);
            Plugins.getMemberAccessor().set(ProxyJDBCExecutor.class.getDeclaredField("processEngine"), executor, processEngine);
            ExecutionGroupContext<JDBCExecutionUnit> executionGroupContext = new ExecutionGroupContext<>(Collections.emptyList(), new ExecutionGroupReportContext("foo_pid", "foo_db"));
            SQLException expected = new SQLException("foo execution failure");
            when(jdbcExecutor.execute(eq(executionGroupContext), any(), any())).thenThrow(expected);
            QueryContext queryContext = mockQueryContext(mock(SQLStatement.class));
            assertThat(assertThrows(SQLException.class, () -> executor.execute(queryContext, executionGroupContext, false, true, ignored -> Optional.empty())), sameInstance(expected));
            verify(processEngine).completeSQLExecution("foo_pid");
        } finally {
            Plugins.getMemberAccessor().set(ProxyContext.class.getDeclaredField("contextManager"), ProxyContext.getInstance(), originalContextManager);
        }
    }
    
    @Test
    void assertExecuteWithQueryResultFactorySelectionFailure() throws ReflectiveOperationException {
        Object originalContextManager = Plugins.getMemberAccessor().get(ProxyContext.class.getDeclaredField("contextManager"), ProxyContext.getInstance());
        ContextManager contextManager = mock(ContextManager.class, RETURNS_DEEP_STUBS);
        try {
            ProxyContext.init(contextManager);
            ConnectionSession connectionSession = mock(ConnectionSession.class);
            when(connectionSession.getUsedDatabaseName()).thenReturn("foo_db");
            JDBCExecutor jdbcExecutor = mock(JDBCExecutor.class);
            ProxyJDBCExecutor executor = new ProxyJDBCExecutor(JDBCDriverType.STATEMENT, connectionSession, mock(DatabaseProxyConnector.class), jdbcExecutor);
            ProcessEngine processEngine = mock(ProcessEngine.class);
            Plugins.getMemberAccessor().set(ProxyJDBCExecutor.class.getDeclaredField("processEngine"), executor, processEngine);
            ExecutionGroupContext<JDBCExecutionUnit> executionGroupContext = new ExecutionGroupContext<>(Collections.emptyList(), new ExecutionGroupReportContext("foo_pid", "foo_db"));
            QueryContext queryContext = mockQueryContext(mock(SQLStatement.class));
            IllegalStateException expected = new IllegalStateException("foo_factory_selection_failure");
            Function<DatabaseType, Optional<DialectJDBCQueryResultFactory>> queryResultFactorySelector = ignored -> {
                throw expected;
            };
            assertThat(assertThrows(IllegalStateException.class, () -> executor.execute(queryContext, executionGroupContext, false, true, queryResultFactorySelector)), sameInstance(expected));
            InOrder order = inOrder(processEngine);
            order.verify(processEngine).executeSQL(executionGroupContext, queryContext);
            order.verify(processEngine).completeSQLExecution("foo_pid");
            verifyNoInteractions(jdbcExecutor);
        } finally {
            Plugins.getMemberAccessor().set(ProxyContext.class.getDeclaredField("contextManager"), ProxyContext.getInstance(), originalContextManager);
        }
    }
    
    private QueryContext mockQueryContext(final SQLStatement sqlStatement) {
        QueryContext result = mock(QueryContext.class);
        when(result.getSql()).thenReturn("SELECT 1");
        SQLStatementContext sqlStatementContext = mock(SQLStatementContext.class);
        when(sqlStatementContext.getSqlStatement()).thenReturn(sqlStatement);
        when(result.getSqlStatementContext()).thenReturn(sqlStatementContext);
        return result;
    }
}
