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

package org.apache.shardingsphere.proxy.backend.connector.jdbc.executor.callback;

import org.apache.shardingsphere.database.connector.core.spi.DatabaseTypedSPILoader;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.config.props.ConfigurationPropertyKey;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.ConnectionMode;
import org.apache.shardingsphere.infra.executor.sql.execute.result.ExecuteResult;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.QueryResult;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.impl.driver.jdbc.type.memory.JDBCMemoryQueryResult;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.impl.driver.jdbc.type.stream.JDBCStreamQueryResult;
import org.apache.shardingsphere.infra.executor.sql.execute.result.update.UpdateResult;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.resource.ResourceMetaData;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.mode.manager.ContextManager;
import org.apache.shardingsphere.proxy.backend.connector.DatabaseProxyConnector;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.executor.DialectJdbcQueryResultFactory;
import org.apache.shardingsphere.proxy.backend.connector.records.DialectExecutionRecordCounts;
import org.apache.shardingsphere.proxy.backend.connector.records.ExecutionRecordCounts;
import org.apache.shardingsphere.proxy.backend.connector.sane.DialectSaneQueryResultEngine;
import org.apache.shardingsphere.proxy.backend.context.ProxyContext;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.InsertStatement;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.internal.configuration.plugins.Plugins;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collections;
import java.util.Optional;
import java.util.Queue;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

@ExtendWith(MockitoExtension.class)
class ProxyJDBCExecutorCallbackTest {
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "FIXTURE");
    
    private Object originalContextManager;
    
    @Mock
    private DatabaseProxyConnector databaseProxyConnector;
    
    @Mock
    private ResourceMetaData resourceMetaData;
    
    @Mock
    private SQLStatement sqlStatement;
    
    @Mock
    private Function<DatabaseType, Optional<DialectJdbcQueryResultFactory>> queryResultFactorySelector;
    
    @Mock
    private SQLException sqlException;
    
    @AfterEach
    void resetContextManager() throws ReflectiveOperationException {
        Plugins.getMemberAccessor().set(ProxyContext.class.getDeclaredField("contextManager"), ProxyContext.getInstance(), originalContextManager);
    }
    
    @Test
    void assertExecuteSQLCoversQueryModesAndFetchMetaDataToggle() throws ReflectiveOperationException, SQLException {
        setContextManager(mock(ContextManager.class));
        Statement streamStatement = mock(Statement.class);
        ResultSet streamResultSet = mock(ResultSet.class);
        ResultSetMetaData streamMetaData = mock(ResultSetMetaData.class);
        when(streamStatement.getResultSet()).thenReturn(streamResultSet);
        when(streamResultSet.getMetaData()).thenReturn(streamMetaData);
        Statement memoryStatement = mock(Statement.class);
        ResultSet memoryResultSet = mock(ResultSet.class);
        ResultSetMetaData memoryMetaData = mock(ResultSetMetaData.class);
        when(memoryStatement.getResultSet()).thenReturn(memoryResultSet);
        when(memoryResultSet.getMetaData()).thenReturn(memoryMetaData);
        when(memoryMetaData.getColumnCount()).thenReturn(0);
        ProxyJDBCExecutorCallback callback = mockCallback(databaseType, ignored -> Optional.empty(), true, true, true, true);
        QueryResult actualStreamResult = (QueryResult) callback.executeSQL("foo_sql", streamStatement, ConnectionMode.MEMORY_STRICTLY, databaseType);
        QueryResult actualMemoryResult = (QueryResult) callback.executeSQL("bar_sql", memoryStatement, ConnectionMode.CONNECTION_STRICTLY, databaseType);
        assertThat(actualStreamResult, isA(JDBCStreamQueryResult.class));
        assertThat(actualMemoryResult, isA(JDBCMemoryQueryResult.class));
        assertThat(actualStreamResult.getJDBCResultSet().get(), sameInstance(streamResultSet));
        assertThat(actualMemoryResult.getJDBCResultSet().get(), sameInstance(memoryResultSet));
        verify(databaseProxyConnector).add(streamStatement);
        verify(databaseProxyConnector).add(streamResultSet);
        verify(databaseProxyConnector).add(memoryStatement);
        verify(databaseProxyConnector).add(memoryResultSet);
    }
    
    @Test
    void assertExecuteSQLWithCachedQueryResultFactory() throws ReflectiveOperationException, SQLException {
        setContextManager(mock(ContextManager.class));
        Statement statement = mock(Statement.class);
        ResultSet resultSet = mock(ResultSet.class);
        when(statement.getResultSet()).thenReturn(resultSet);
        DialectJdbcQueryResultFactory factory = mock(DialectJdbcQueryResultFactory.class);
        QueryResult expected = mock(QueryResult.class);
        when(factory.create(resultSet, ConnectionMode.MEMORY_STRICTLY, databaseType)).thenReturn(Optional.of(expected));
        DatabaseType protocolType = mock(DatabaseType.class);
        when(queryResultFactorySelector.apply(protocolType)).thenReturn(Optional.of(factory));
        ProxyJDBCExecutorCallback callback = mockCallback(protocolType, queryResultFactorySelector, false, false, true, true);
        QueryResult actualFirst = (QueryResult) callback.executeSQL("foo_sql", statement, ConnectionMode.MEMORY_STRICTLY, databaseType);
        QueryResult actualSecond = (QueryResult) callback.executeSQL("bar_sql", statement, ConnectionMode.MEMORY_STRICTLY, databaseType);
        assertThat(actualFirst, sameInstance(expected));
        assertThat(actualSecond, sameInstance(expected));
        verify(queryResultFactorySelector).apply(protocolType);
        InOrder order = inOrder(databaseProxyConnector, factory);
        order.verify(databaseProxyConnector).add(statement);
        order.verify(databaseProxyConnector).add(resultSet);
        order.verify(factory).create(resultSet, ConnectionMode.MEMORY_STRICTLY, databaseType);
        order.verify(databaseProxyConnector).add(statement);
        order.verify(databaseProxyConnector).add(resultSet);
        order.verify(factory).create(resultSet, ConnectionMode.MEMORY_STRICTLY, databaseType);
        verify(resultSet, never()).next();
    }
    
    @Test
    void assertExecuteSQLWithDecliningQueryResultFactory() throws ReflectiveOperationException, SQLException {
        setContextManager(mock(ContextManager.class));
        Statement statement = mock(Statement.class);
        ResultSet resultSet = mock(ResultSet.class, RETURNS_DEEP_STUBS);
        when(statement.getResultSet()).thenReturn(resultSet);
        when(resultSet.getMetaData().getColumnCount()).thenReturn(1);
        when(resultSet.getMetaData().getColumnType(1)).thenReturn(Types.INTEGER);
        when(resultSet.getMetaData().isSigned(1)).thenReturn(true);
        when(resultSet.next()).thenReturn(true, false);
        when(resultSet.getInt(1)).thenReturn(42);
        DialectJdbcQueryResultFactory factory = mock(DialectJdbcQueryResultFactory.class);
        when(factory.create(resultSet, ConnectionMode.CONNECTION_STRICTLY, databaseType)).thenAnswer(invocation -> {
            verify(resultSet, never()).next();
            return Optional.empty();
        });
        when(queryResultFactorySelector.apply(databaseType)).thenReturn(Optional.of(factory));
        ProxyJDBCExecutorCallback callback = mockCallback(databaseType, queryResultFactorySelector, false, false, true);
        QueryResult actual = (QueryResult) callback.executeSQL("foo_sql", statement, ConnectionMode.CONNECTION_STRICTLY, databaseType);
        assertThat(actual, isA(JDBCMemoryQueryResult.class));
        assertTrue(actual.next());
        assertThat(actual.getValue(1, Object.class), is(42));
        assertFalse(actual.next());
        assertThat(actual.getJDBCResultSet().get(), sameInstance(resultSet));
    }
    
    @Test
    void assertExecuteSQLWithoutQueryResultFactory() throws ReflectiveOperationException, SQLException {
        setContextManager(mock(ContextManager.class));
        Statement statement = mock(Statement.class);
        ResultSet resultSet = mock(ResultSet.class, RETURNS_DEEP_STUBS);
        when(statement.getResultSet()).thenReturn(resultSet);
        Object expected = new Object();
        when(resultSet.getObject(1)).thenReturn(expected);
        ProxyJDBCExecutorCallback callback = mockCallback(databaseType, ignored -> Optional.empty(), false, false, true);
        QueryResult actual = (QueryResult) callback.executeSQL("foo_sql", statement, ConnectionMode.MEMORY_STRICTLY, databaseType);
        assertThat(actual, isA(JDBCStreamQueryResult.class));
        assertThat(actual.getValue(1, Object.class), sameInstance(expected));
        assertThat(actual.getJDBCResultSet().get(), sameInstance(resultSet));
        verify(resultSet, never()).next();
    }
    
    @Test
    void assertExecuteSQLWithQueryResultFactoryFailure() throws ReflectiveOperationException, SQLException {
        setContextManager(mock(ContextManager.class));
        Statement statement = mock(Statement.class);
        ResultSet resultSet = mock(ResultSet.class);
        when(statement.getResultSet()).thenReturn(resultSet);
        DialectJdbcQueryResultFactory factory = mock(DialectJdbcQueryResultFactory.class);
        SQLException expected = new SQLException("foo_query_result_failure");
        when(factory.create(resultSet, ConnectionMode.CONNECTION_STRICTLY, databaseType)).thenThrow(expected);
        when(queryResultFactorySelector.apply(databaseType)).thenReturn(Optional.of(factory));
        ProxyJDBCExecutorCallback callback = mockCallback(databaseType, queryResultFactorySelector, false, false, true);
        assertThat(assertThrows(SQLException.class, () -> callback.executeSQL("foo_sql", statement, ConnectionMode.CONNECTION_STRICTLY, databaseType)), sameInstance(expected));
        verify(databaseProxyConnector).add(resultSet);
        verify(resultSet, never()).next();
        verify(resultSet, never()).getMetaData();
    }
    
    @Test
    void assertExecuteSQLUpdateCoversGeneratedKeyBranches() throws ReflectiveOperationException, SQLException {
        setContextManager(mock(ContextManager.class));
        Statement integerStatement = mock(Statement.class);
        ResultSet integerResultSet = mock(ResultSet.class);
        ResultSetMetaData integerMetaData = mock(ResultSetMetaData.class);
        when(integerStatement.getUpdateCount()).thenReturn(3);
        when(integerStatement.getGeneratedKeys()).thenReturn(integerResultSet);
        when(integerResultSet.next()).thenReturn(true);
        when(integerResultSet.getMetaData()).thenReturn(integerMetaData);
        when(integerMetaData.getColumnType(1)).thenReturn(Types.INTEGER);
        when(integerResultSet.getLong(1)).thenReturn(99L);
        Statement nonIntegerStatement = mock(Statement.class);
        ResultSet nonIntegerResultSet = mock(ResultSet.class);
        ResultSetMetaData nonIntegerMetaData = mock(ResultSetMetaData.class);
        when(nonIntegerStatement.getUpdateCount()).thenReturn(4);
        when(nonIntegerStatement.getGeneratedKeys()).thenReturn(nonIntegerResultSet);
        when(nonIntegerResultSet.next()).thenReturn(true);
        when(nonIntegerResultSet.getMetaData()).thenReturn(nonIntegerMetaData);
        when(nonIntegerMetaData.getColumnType(1)).thenReturn(Types.VARCHAR);
        Statement noRowStatement = mock(Statement.class);
        ResultSet emptyResultSet = mock(ResultSet.class);
        when(noRowStatement.getUpdateCount()).thenReturn(5);
        when(noRowStatement.getGeneratedKeys()).thenReturn(emptyResultSet);
        Statement unsupportedStatement = mock(Statement.class);
        when(unsupportedStatement.getUpdateCount()).thenReturn(6);
        when(unsupportedStatement.getGeneratedKeys()).thenThrow(new SQLFeatureNotSupportedException());
        ProxyJDBCExecutorCallback callback = mockCallback(databaseType, ignored -> Optional.empty(), true, false, false, false, false, false);
        UpdateResult integerUpdate = (UpdateResult) callback.executeSQL("int_sql", integerStatement, ConnectionMode.MEMORY_STRICTLY, databaseType);
        assertThat(integerUpdate.getUpdateCount(), is(3));
        assertThat(integerUpdate.getLastInsertId(), is(99L));
        UpdateResult nonIntegerUpdate = (UpdateResult) callback.executeSQL("varchar_sql", nonIntegerStatement, ConnectionMode.MEMORY_STRICTLY, databaseType);
        assertThat(nonIntegerUpdate.getUpdateCount(), is(4));
        assertThat(nonIntegerUpdate.getLastInsertId(), is(0L));
        UpdateResult emptyUpdate = (UpdateResult) callback.executeSQL("empty_sql", noRowStatement, ConnectionMode.MEMORY_STRICTLY, databaseType);
        assertThat(emptyUpdate.getUpdateCount(), is(5));
        assertThat(emptyUpdate.getLastInsertId(), is(0L));
        UpdateResult unsupportedUpdate = (UpdateResult) callback.executeSQL("unsupported_sql", unsupportedStatement, ConnectionMode.MEMORY_STRICTLY, databaseType);
        assertThat(unsupportedUpdate.getUpdateCount(), is(6));
        assertThat(unsupportedUpdate.getLastInsertId(), is(0L));
        verify(databaseProxyConnector, times(4)).add(any(Statement.class));
    }
    
    @Test
    void assertExecuteSQLUpdateWithoutGeneratedKeys() throws ReflectiveOperationException, SQLException {
        setContextManager(mock(ContextManager.class));
        Statement statement = mock(Statement.class);
        when(statement.getUpdateCount()).thenReturn(7);
        ProxyJDBCExecutorCallback callback = mockCallback(databaseType, ignored -> Optional.empty(), false, false, false);
        UpdateResult updateResult = (UpdateResult) callback.executeSQL("no_key_sql", statement, ConnectionMode.CONNECTION_STRICTLY, databaseType);
        assertThat(updateResult.getUpdateCount(), is(7));
        assertThat(updateResult.getLastInsertId(), is(0L));
        verify(databaseProxyConnector).add(statement);
    }
    
    @Test
    void assertExecuteSQLUpdateOrInsertAddsExecutionRecordCounts() throws ReflectiveOperationException, SQLException {
        setContextManager(mock(ContextManager.class));
        Statement statement = mock(Statement.class);
        when(statement.getUpdateCount()).thenReturn(1);
        ExecutionRecordCounts expected = new ExecutionRecordCounts(0L, 1L);
        DialectExecutionRecordCounts dialectRecordCounts = mock(DialectExecutionRecordCounts.class);
        when(dialectRecordCounts.getRecordCounts(statement)).thenReturn(expected);
        SQLStatement updateOrInsertStatement = InsertStatement.builder().databaseType(databaseType).updateOrInsert(true).build();
        ProxyJDBCExecutorCallback callback = mockCallback(updateOrInsertStatement, databaseType, ignored -> Optional.empty(), false, false, false);
        try (MockedStatic<DatabaseTypedSPILoader> spiLoader = mockStatic(DatabaseTypedSPILoader.class)) {
            spiLoader.when(() -> DatabaseTypedSPILoader.findService(DialectExecutionRecordCounts.class, databaseType)).thenReturn(Optional.of(dialectRecordCounts));
            UpdateResult actual = (UpdateResult) callback.executeSQL("update_or_insert_sql", statement, ConnectionMode.CONNECTION_STRICTLY, databaseType);
            assertThat(actual.getUpdateCount(), is(1));
            verify(databaseProxyConnector).add(actual, expected);
        }
    }
    
    @Test
    void assertExecuteSQLInsertDoesNotAddExecutionRecordCounts() throws ReflectiveOperationException, SQLException {
        setContextManager(mock(ContextManager.class));
        Statement statement = mock(Statement.class);
        when(statement.getUpdateCount()).thenReturn(1);
        SQLStatement insertStatement = InsertStatement.builder().databaseType(databaseType).build();
        ProxyJDBCExecutorCallback callback = mockCallback(insertStatement, databaseType, ignored -> Optional.empty(), false, false, false);
        try (MockedStatic<DatabaseTypedSPILoader> spiLoader = mockStatic(DatabaseTypedSPILoader.class)) {
            callback.executeSQL("insert_sql", statement, ConnectionMode.CONNECTION_STRICTLY, databaseType);
            spiLoader.verifyNoInteractions();
        }
        verify(databaseProxyConnector, never()).add(any(UpdateResult.class), any(ExecutionRecordCounts.class));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("getUnsignedGeneratedKeys")
    void assertExecuteSQLWithUnsignedGeneratedKey(final String scenario, final BigDecimal generatedKey, final Number expected) throws ReflectiveOperationException, SQLException {
        setContextManager(mock(ContextManager.class));
        Statement statement = mock(Statement.class);
        ResultSet resultSet = mock(ResultSet.class, RETURNS_DEEP_STUBS);
        when(statement.getUpdateCount()).thenReturn(3);
        when(statement.getGeneratedKeys()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true);
        when(resultSet.getMetaData().getColumnType(1)).thenReturn(Types.BIGINT);
        when(resultSet.getBigDecimal(1)).thenReturn(generatedKey);
        ProxyJDBCExecutorCallback callback = mockCallback(databaseType, ignored -> Optional.empty(), true, false, false);
        UpdateResult actual = (UpdateResult) callback.executeSQL("insert_sql", statement, ConnectionMode.MEMORY_STRICTLY, databaseType);
        assertThat(actual.getLastInsertIdValue(), is(expected));
        assertThat(actual.getLastInsertId(), is(expected.longValue()));
        assertThat(actual.getUpdateCount(), is(3));
        verify(resultSet).next();
        verify(resultSet, never()).getLong(1);
        verify(resultSet, never()).close();
    }
    
    private static Stream<Arguments> getUnsignedGeneratedKeys() {
        return Stream.of(
                Arguments.of("ordinary integer", new BigDecimal("99"), 99L),
                Arguments.of("signed long maximum", new BigDecimal("9223372036854775807"), Long.MAX_VALUE),
                Arguments.of("unsigned high bit", new BigDecimal("9223372036854775808"), new BigInteger("9223372036854775808")),
                Arguments.of("unsigned maximum", new BigDecimal("18446744073709551615"), new BigInteger("18446744073709551615")),
                Arguments.of("SQL NULL", null, 0L));
    }
    
    @ParameterizedTest(name = "type={0}, key={1}")
    @MethodSource("getSignedGeneratedKeys")
    void assertExecuteSQLWithSignedGeneratedKey(final int sqlType, final long generatedKey) throws ReflectiveOperationException, SQLException {
        setContextManager(mock(ContextManager.class));
        Statement statement = mock(Statement.class);
        ResultSet resultSet = mock(ResultSet.class, RETURNS_DEEP_STUBS);
        when(statement.getGeneratedKeys()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true);
        when(resultSet.getMetaData().getColumnType(1)).thenReturn(sqlType);
        if (Types.BIGINT == sqlType) {
            when(resultSet.getMetaData().isSigned(1)).thenReturn(true);
        }
        when(resultSet.getLong(1)).thenReturn(generatedKey);
        ProxyJDBCExecutorCallback callback = mockCallback(databaseType, ignored -> Optional.empty(), true, false, false);
        UpdateResult actual = (UpdateResult) callback.executeSQL("insert_sql", statement, ConnectionMode.MEMORY_STRICTLY, databaseType);
        assertThat(actual.getLastInsertIdValue(), is(generatedKey));
        assertThat(actual.getLastInsertId(), is(generatedKey));
        verify(resultSet, never()).getBigDecimal(1);
    }
    
    private static Stream<Arguments> getSignedGeneratedKeys() {
        return Stream.of(
                Arguments.of(Types.SMALLINT, 7L),
                Arguments.of(Types.INTEGER, 99L),
                Arguments.of(Types.BIGINT, Long.MAX_VALUE),
                Arguments.of(Types.BIGINT, -1L));
    }
    
    @Test
    void assertGetSaneResultReturnsEngineResult() throws ReflectiveOperationException, SQLException {
        ShardingSphereMetaData metaData = mock(ShardingSphereMetaData.class, RETURNS_DEEP_STUBS);
        when(metaData.getProps().<DatabaseType>getValue(ConfigurationPropertyKey.PROXY_FRONTEND_DATABASE_PROTOCOL_TYPE)).thenReturn(databaseType);
        ContextManager contextManager = mock(ContextManager.class, RETURNS_DEEP_STUBS);
        when(contextManager.getMetaDataContexts().getMetaData()).thenReturn(metaData);
        setContextManager(contextManager);
        ProxyJDBCExecutorCallback callback = mockCallback(databaseType, ignored -> Optional.empty(), false, false);
        try (MockedStatic<DatabaseTypedSPILoader> spiLoader = mockStatic(DatabaseTypedSPILoader.class)) {
            DialectSaneQueryResultEngine saneQueryResultEngine = mock(DialectSaneQueryResultEngine.class);
            ExecuteResult executeResult = mock(ExecuteResult.class);
            spiLoader.when(() -> DatabaseTypedSPILoader.findService(DialectSaneQueryResultEngine.class, databaseType)).thenReturn(Optional.of(saneQueryResultEngine));
            when(saneQueryResultEngine.getSaneQueryResult(sqlStatement, sqlException)).thenReturn(Optional.of(executeResult));
            Optional<ExecuteResult> actual = callback.getSaneResult(sqlStatement, sqlException);
            assertTrue(actual.isPresent());
            assertThat(actual.get(), is(executeResult));
        }
    }
    
    @Test
    void assertGetSaneResultReturnsEmptyWhenNoDatabaseConfigured() throws ReflectiveOperationException, SQLException {
        ShardingSphereMetaData metaData = mock(ShardingSphereMetaData.class, RETURNS_DEEP_STUBS);
        ContextManager contextManager = mock(ContextManager.class, RETURNS_DEEP_STUBS);
        when(contextManager.getMetaDataContexts().getMetaData()).thenReturn(metaData);
        setContextManager(contextManager);
        ProxyJDBCExecutorCallback callback = mockCallback(databaseType, ignored -> Optional.empty(), false, false);
        try (MockedStatic<DatabaseTypedSPILoader> databaseTypedSPILoader = mockStatic(DatabaseTypedSPILoader.class)) {
            databaseTypedSPILoader.when(() -> DatabaseTypedSPILoader.findService(DialectSaneQueryResultEngine.class, databaseType)).thenReturn(Optional.empty());
            assertFalse(callback.getSaneResult(sqlStatement, sqlException).isPresent());
        }
    }
    
    @Test
    void assertGetSaneResultUsesExistingDatabaseProtocolType() throws ReflectiveOperationException, SQLException {
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class);
        ShardingSphereMetaData metaData = mock(ShardingSphereMetaData.class, RETURNS_DEEP_STUBS);
        when(metaData.getAllDatabases()).thenReturn(Collections.singletonList(database));
        ContextManager contextManager = mock(ContextManager.class, RETURNS_DEEP_STUBS);
        when(contextManager.getMetaDataContexts().getMetaData()).thenReturn(metaData);
        setContextManager(contextManager);
        ProxyJDBCExecutorCallback callback = mockCallback(databaseType, ignored -> Optional.empty(), false, false);
        try (MockedStatic<DatabaseTypedSPILoader> spiLoader = mockStatic(DatabaseTypedSPILoader.class)) {
            spiLoader.when(() -> DatabaseTypedSPILoader.findService(DialectSaneQueryResultEngine.class, databaseType)).thenReturn(Optional.empty());
            Optional<ExecuteResult> actual = callback.getSaneResult(sqlStatement, sqlException);
            assertFalse(actual.isPresent());
        }
    }
    
    @Test
    void assertExecuteInsertWithExplicitAutoIncrementValueDoesNotCallGetGeneratedKeys() throws ReflectiveOperationException, SQLException {
        setContextManager(mock(ContextManager.class));
        Statement statement = mock(Statement.class);
        when(statement.getUpdateCount()).thenReturn(1);
        ProxyJDBCExecutorCallback callback = mockCallback(databaseType, ignored -> Optional.empty(), false, false, false);
        callback.executeSQL("insert_sql", statement, ConnectionMode.MEMORY_STRICTLY, databaseType);
        verify(statement, never()).getGeneratedKeys();
    }
    
    @Test
    void assertExecuteInsertWithGeneratedKeysCallsGetGeneratedKeys() throws ReflectiveOperationException, SQLException {
        setContextManager(mock(ContextManager.class));
        Statement statement = mock(Statement.class);
        when(statement.getUpdateCount()).thenReturn(1);
        
        ResultSet resultSet = mock(ResultSet.class);
        ResultSetMetaData metaData = mock(ResultSetMetaData.class);
        when(statement.getGeneratedKeys()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true);
        when(resultSet.getMetaData()).thenReturn(metaData);
        when(metaData.getColumnType(1)).thenReturn(Types.INTEGER);
        when(resultSet.getLong(1)).thenReturn(99L);
        
        ProxyJDBCExecutorCallback callback = mockCallback(databaseType, ignored -> Optional.empty(), true, false, false);
        callback.executeSQL("insert_sql", statement, ConnectionMode.MEMORY_STRICTLY, databaseType);
        verify(statement).getGeneratedKeys();
    }
    
    private void setContextManager(final ContextManager contextManager) throws ReflectiveOperationException {
        Field contextManagerField = ProxyContext.class.getDeclaredField("contextManager");
        if (null == originalContextManager) {
            originalContextManager = Plugins.getMemberAccessor().get(contextManagerField, ProxyContext.getInstance());
        }
        Plugins.getMemberAccessor().set(contextManagerField, ProxyContext.getInstance(), contextManager);
    }
    
    private ProxyJDBCExecutorCallback mockCallback(final DatabaseType protocolType, final Function<DatabaseType, Optional<DialectJdbcQueryResultFactory>> queryResultFactorySelector,
                                                   final boolean isReturnGeneratedKeys, final boolean fetchMetaData, final Boolean... executeResults) throws SQLException {
        return mockCallback(sqlStatement, protocolType, queryResultFactorySelector, isReturnGeneratedKeys, fetchMetaData, executeResults);
    }
    
    private ProxyJDBCExecutorCallback mockCallback(final SQLStatement sqlStatement, final DatabaseType protocolType,
                                                   final Function<DatabaseType, Optional<DialectJdbcQueryResultFactory>> queryResultFactorySelector,
                                                   final boolean isReturnGeneratedKeys, final boolean fetchMetaData, final Boolean... executeResults) throws SQLException {
        ProxyJDBCExecutorCallback result = mock(ProxyJDBCExecutorCallback.class, withSettings().useConstructor(protocolType, resourceMetaData, sqlStatement, databaseProxyConnector,
                isReturnGeneratedKeys, false, fetchMetaData, queryResultFactorySelector).defaultAnswer(CALLS_REAL_METHODS));
        Queue<Boolean> executeResultQueue = new ArrayDeque<>(Arrays.asList(executeResults));
        lenient().when(result.execute(anyString(), any(Statement.class), anyBoolean())).thenAnswer(invocation -> !executeResultQueue.isEmpty() && executeResultQueue.remove());
        return result;
    }
}
