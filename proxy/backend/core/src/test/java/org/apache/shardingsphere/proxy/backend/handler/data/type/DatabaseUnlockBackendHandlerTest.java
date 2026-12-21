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

package org.apache.shardingsphere.proxy.backend.handler.data.type;

import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.session.query.QueryContext;
import org.apache.shardingsphere.proxy.backend.connector.ProxyDatabaseConnectionManager;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.transaction.ProxyBackendTransactionManager;
import org.apache.shardingsphere.proxy.backend.response.header.ResponseHeader;
import org.apache.shardingsphere.proxy.backend.response.header.update.UpdateResponseHeader;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.backend.session.transaction.TransactionStatus;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;
import org.apache.shardingsphere.test.infra.framework.extension.mock.AutoMockExtension;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.sql.SQLException;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.isA;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(AutoMockExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DatabaseUnlockBackendHandlerTest {
    
    @Mock
    private ConnectionSession connectionSession;
    
    @Mock
    private ProxyDatabaseConnectionManager connectionManager;
    
    @Mock
    private QueryContext queryContext;
    
    private DatabaseUnlockBackendHandler databaseUnlockBackendHandler;
    
    private final TransactionStatus transactionStatus = new TransactionStatus();
    
    @BeforeEach
    void setUp() {
        when(connectionSession.getTransactionStatus()).thenReturn(transactionStatus);
        when(connectionSession.getDatabaseConnectionManager()).thenReturn(connectionManager);
        databaseUnlockBackendHandler = new DatabaseUnlockBackendHandler(queryContext, connectionSession);
    }
    
    @Test
    void assertExecuteWithoutTableLocks() throws SQLException {
        SQLStatementContext sqlStatementContext = mock(SQLStatementContext.class);
        when(sqlStatementContext.getSqlStatement()).thenReturn(mock(SQLStatement.class));
        when(queryContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        try (MockedConstruction<ProxyBackendTransactionManager> mocked = mockConstruction(ProxyBackendTransactionManager.class)) {
            ResponseHeader actual = databaseUnlockBackendHandler.execute();
            assertThat(actual, isA(UpdateResponseHeader.class));
            assertTrue(mocked.constructed().isEmpty());
            verify(connectionManager, never()).releaseTableLocksOrThrow();
        }
    }
    
    @Test
    void assertExecute() throws SQLException {
        transactionStatus.setTableLocked(true);
        SQLStatementContext sqlStatementContext = mock(SQLStatementContext.class);
        when(sqlStatementContext.getSqlStatement()).thenReturn(mock(SQLStatement.class));
        when(queryContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        try (MockedConstruction<ProxyBackendTransactionManager> mocked = mockConstruction(ProxyBackendTransactionManager.class)) {
            ResponseHeader actual = databaseUnlockBackendHandler.execute();
            assertThat(actual, isA(UpdateResponseHeader.class));
            assertTrue(mocked.constructed().isEmpty());
            verify(connectionManager).releaseTableLocksOrThrow();
        }
    }
    
    @Test
    void assertExecuteInTransaction() throws SQLException {
        transactionStatus.setTableLocked(true);
        transactionStatus.setInTransaction(true);
        SQLStatementContext sqlStatementContext = mock(SQLStatementContext.class);
        when(sqlStatementContext.getSqlStatement()).thenReturn(mock(SQLStatement.class));
        when(queryContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        try (MockedConstruction<ProxyBackendTransactionManager> mocked = mockConstruction(ProxyBackendTransactionManager.class)) {
            databaseUnlockBackendHandler.execute();
            verify(mocked.constructed().get(0)).commit();
            verify(connectionManager).releaseTableLocksOrThrow();
        }
    }
    
    @Test
    void assertExecuteInTransactionWithoutTableLocks() throws SQLException {
        transactionStatus.setInTransaction(true);
        SQLStatementContext sqlStatementContext = mock(SQLStatementContext.class);
        when(sqlStatementContext.getSqlStatement()).thenReturn(mock(SQLStatement.class));
        when(queryContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        try (MockedConstruction<ProxyBackendTransactionManager> mocked = mockConstruction(ProxyBackendTransactionManager.class)) {
            databaseUnlockBackendHandler.execute();
            assertTrue(mocked.constructed().isEmpty());
            verify(connectionManager, never()).releaseTableLocksOrThrow();
        }
    }
    
    @Test
    void assertExecuteWithException() throws SQLException {
        transactionStatus.setTableLocked(true);
        SQLStatementContext sqlStatementContext = mock(SQLStatementContext.class);
        when(sqlStatementContext.getSqlStatement()).thenReturn(mock(SQLStatement.class));
        when(queryContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        SQLException expected = new SQLException("");
        doThrow(expected).when(connectionManager).releaseTableLocksOrThrow();
        SQLException actual = assertThrows(SQLException.class, () -> databaseUnlockBackendHandler.execute());
        assertThat(actual, sameInstance(expected));
    }
}
