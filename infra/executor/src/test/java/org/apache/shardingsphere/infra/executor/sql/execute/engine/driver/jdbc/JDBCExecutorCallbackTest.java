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

package org.apache.shardingsphere.infra.executor.sql.execute.engine.driver.jdbc;

import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.executor.sql.context.ExecutionUnit;
import org.apache.shardingsphere.infra.executor.sql.context.SQLUnit;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.ConnectionMode;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.SQLExecutorExceptionHandler;
import org.apache.shardingsphere.infra.executor.sql.hook.SPISQLExecutionHook;
import org.apache.shardingsphere.infra.metadata.database.resource.ResourceMetaData;
import org.apache.shardingsphere.infra.parameter.NationalCharacterString;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.junit.jupiter.MockitoExtension;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JDBCExecutorCallbackTest {
    
    @Mock
    private PreparedStatement preparedStatement;
    
    private Collection<JDBCExecutionUnit> units;
    
    @BeforeEach
    void setUp() {
        units = Collections.singletonList(new JDBCExecutionUnit(new ExecutionUnit("ds", new SQLUnit("SELECT now()", Collections.emptyList())), ConnectionMode.CONNECTION_STRICTLY, preparedStatement));
        SQLExecutorExceptionHandler.setExceptionThrown(true);
    }
    
    @Test
    void assertExecuteWithSaneResultOnTrunkThread() throws SQLException {
        Object expected = new Object();
        SQLException expectedException = new SQLException("foo_failure");
        ResourceMetaData resourceMetaData = mock(ResourceMetaData.class, RETURNS_DEEP_STUBS);
        JDBCExecutorCallback<Object> callback = createFailingCallback(resourceMetaData, expectedException, expected);
        try (MockedConstruction<SPISQLExecutionHook> mocked = mockConstruction(SPISQLExecutionHook.class)) {
            assertThat(callback.execute(units, true, "foo_process"), is(Collections.singletonList(expected)));
            verifyFailure(mocked, resourceMetaData, true, expectedException);
        }
    }
    
    private JDBCExecutorCallback<Object> createFailingCallback(final ResourceMetaData resourceMetaData, final SQLException expectedException, final Object saneResult) {
        when(resourceMetaData.getStorageUnits().containsKey("ds")).thenReturn(true);
        when(resourceMetaData.getStorageUnits().get("ds").getStorageType()).thenReturn(TypedSPILoader.getService(DatabaseType.class, "PostgreSQL"));
        return new JDBCExecutorCallback<Object>(mock(DatabaseType.class), resourceMetaData, mock(SelectStatement.class), true) {
            
            @Override
            protected Object executeSQL(final String sql, final Statement statement, final ConnectionMode connectionMode, final DatabaseType storageType) throws SQLException {
                throw expectedException;
            }
            
            @Override
            protected Optional<Object> getSaneResult(final SQLStatement sqlStatement, final SQLException ex) {
                return Optional.of(saneResult);
            }
        };
    }
    
    private void verifyFailure(final MockedConstruction<SPISQLExecutionHook> mocked, final ResourceMetaData resourceMetaData, final boolean isTrunkThread, final SQLException expectedException) {
        assertThat(mocked.constructed().size(), is(1));
        SPISQLExecutionHook sqlExecutionHook = mocked.constructed().get(0);
        InOrder inOrder = inOrder(sqlExecutionHook);
        inOrder.verify(sqlExecutionHook).start("ds", "SELECT now()", Collections.emptyList(), resourceMetaData.getStorageUnits().get("ds").getConnectionProperties(), isTrunkThread);
        inOrder.verify(sqlExecutionHook).finishFailure(expectedException);
        verifyNoMoreInteractions(sqlExecutionHook);
    }
    
    @Test
    void assertExecuteWithSaneResultOnWorkerThread() throws SQLException {
        SQLException expectedException = new SQLException("foo_failure");
        ResourceMetaData resourceMetaData = mock(ResourceMetaData.class, RETURNS_DEEP_STUBS);
        JDBCExecutorCallback<Object> callback = createFailingCallback(resourceMetaData, expectedException, new Object());
        try (MockedConstruction<SPISQLExecutionHook> mocked = mockConstruction(SPISQLExecutionHook.class)) {
            assertTrue(callback.execute(units, false, "foo_process").isEmpty());
            verifyFailure(mocked, resourceMetaData, false, expectedException);
        }
    }
    
    @Test
    void assertExecuteWithNationalCharacterStringParameters() throws SQLException {
        Collection<JDBCExecutionUnit> executionUnits = Collections.singletonList(new JDBCExecutionUnit(
                new ExecutionUnit("ds", new SQLUnit("SELECT ?", Arrays.asList(new NationalCharacterString("foo"), new NationalCharacterString(null), "bar"))),
                ConnectionMode.CONNECTION_STRICTLY, preparedStatement));
        ResourceMetaData resourceMetaData = mock(ResourceMetaData.class, RETURNS_DEEP_STUBS);
        when(resourceMetaData.getStorageUnits().containsKey("ds")).thenReturn(true);
        when(resourceMetaData.getStorageUnits().get("ds").getStorageType()).thenReturn(TypedSPILoader.getService(DatabaseType.class, "PostgreSQL"));
        JDBCExecutorCallback<Object> callback = new JDBCExecutorCallback<Object>(mock(DatabaseType.class), resourceMetaData, mock(SelectStatement.class), true) {
            
            @Override
            protected Object executeSQL(final String sql, final Statement statement, final ConnectionMode connectionMode, final DatabaseType storageType) {
                return null;
            }
            
            @Override
            protected Optional<Object> getSaneResult(final SQLStatement sqlStatement, final SQLException ex) {
                return Optional.empty();
            }
        };
        try (MockedConstruction<SPISQLExecutionHook> mocked = mockConstruction(SPISQLExecutionHook.class)) {
            callback.execute(executionUnits, true, "foo_process");
            SPISQLExecutionHook sqlExecutionHook = mocked.constructed().get(0);
            verify(sqlExecutionHook).start("ds", "SELECT ?", Arrays.asList("foo", null, "bar"), resourceMetaData.getStorageUnits().get("ds").getConnectionProperties(), true);
        }
    }
    
    @Test
    void assertExecuteSQLExceptionOccurredAndProtocolTypeSameAsDatabaseType() {
        ResourceMetaData resourceMetaData = mock(ResourceMetaData.class, RETURNS_DEEP_STUBS);
        when(resourceMetaData.getStorageUnits().get("ds").getStorageType()).thenReturn(TypedSPILoader.getService(DatabaseType.class, "PostgreSQL"));
        JDBCExecutorCallback<Object> callback =
                new JDBCExecutorCallback<Object>(TypedSPILoader.getService(DatabaseType.class, "MySQL"), resourceMetaData, mock(SelectStatement.class), true) {
                    
                    @Override
                    protected Object executeSQL(final String sql, final Statement statement, final ConnectionMode connectionMode, final DatabaseType storageType) throws SQLException {
                        throw new SQLException("");
                    }
                    
                    @Override
                    protected Optional<Object> getSaneResult(final SQLStatement sqlStatement, final SQLException ex) {
                        return Optional.empty();
                    }
                };
        String processId = new UUID(ThreadLocalRandom.current().nextLong(), ThreadLocalRandom.current().nextLong()).toString().replace("-", "");
        assertThrows(SQLException.class, () -> callback.execute(units, true, processId));
    }
}
