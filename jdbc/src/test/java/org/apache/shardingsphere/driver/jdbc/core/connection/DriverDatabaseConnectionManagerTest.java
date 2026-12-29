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

package org.apache.shardingsphere.driver.jdbc.core.connection;

import com.zaxxer.hikari.HikariDataSource;
import org.apache.shardingsphere.infra.datasource.pool.props.domain.DataSourcePoolProperties;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.ConnectionMode;
import org.apache.shardingsphere.infra.metadata.database.resource.unit.StorageUnit;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.session.connection.transaction.TransactionOptionReplayCallback;
import org.apache.shardingsphere.mode.manager.ContextManager;
import org.apache.shardingsphere.mode.metadata.persist.MetaDataPersistFacade;
import org.apache.shardingsphere.test.infra.fixture.jdbc.MockedDataSource;
import org.apache.shardingsphere.transaction.api.TransactionType;
import org.apache.shardingsphere.transaction.rule.TransactionRule;
import org.apache.shardingsphere.transaction.savepoint.ConnectionSavepointManager;
import org.apache.shardingsphere.transaction.spi.ShardingSphereDistributedTransactionManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DriverDatabaseConnectionManagerTest {
    
    private ContextManager contextManager;
    
    private DriverDatabaseConnectionManager databaseConnectionManager;
    
    @BeforeEach
    void setUp() throws SQLException {
        contextManager = mockContextManager();
        databaseConnectionManager = new DriverDatabaseConnectionManager("foo_db", contextManager);
    }
    
    @AfterEach
    void tearDown() throws SQLException {
        databaseConnectionManager.close();
    }
    
    private ContextManager mockContextManager() throws SQLException {
        ContextManager result = mock(ContextManager.class, RETURNS_DEEP_STUBS);
        Map<String, StorageUnit> storageUnits = mockStorageUnits();
        when(result.getStorageUnits("foo_db")).thenReturn(storageUnits);
        MetaDataPersistFacade persistFacade = mockMetaDataPersistFacade();
        when(result.getPersistServiceFacade().getMetaDataFacade()).thenReturn(persistFacade);
        when(result.getMetaDataContexts().getMetaData().getGlobalRuleMetaData()).thenReturn(new RuleMetaData(Collections.singleton(mock(TransactionRule.class, RETURNS_DEEP_STUBS))));
        return result;
    }
    
    private Map<String, StorageUnit> mockStorageUnits() throws SQLException {
        Map<String, StorageUnit> result = new HashMap<>(2, 1F);
        result.put("ds", mockStorageUnit(new MockedDataSource()));
        DataSource invalidDataSource = mock(DataSource.class);
        when(invalidDataSource.getConnection()).thenThrow(new SQLException("Mock invalid data source"));
        result.put("invalid_ds", mockStorageUnit(invalidDataSource));
        return result;
    }
    
    private StorageUnit mockStorageUnit(final DataSource dataSource) {
        StorageUnit result = mock(StorageUnit.class, RETURNS_DEEP_STUBS);
        when(result.getDataSource()).thenReturn(dataSource);
        return result;
    }
    
    private MetaDataPersistFacade mockMetaDataPersistFacade() {
        MetaDataPersistFacade result = mock(MetaDataPersistFacade.class, RETURNS_DEEP_STUBS);
        when(result.getDataSourceUnitService().load("foo_db")).thenReturn(Collections.singletonMap("foo_db", new DataSourcePoolProperties(HikariDataSource.class.getName(), createProperties())));
        return result;
    }
    
    private Map<String, Object> createProperties() {
        Map<String, Object> result = new LinkedHashMap<>(3, 1F);
        result.put("jdbcUrl", "jdbc:mysql://127.0.0.1:3306/demo_ds_0?useSSL=false");
        result.put("username", "root");
        result.put("password", "123456");
        return result;
    }
    
    @Test
    void assertGetRandomPhysicalDataSourceNameFromContextManager() {
        String actual = databaseConnectionManager.getRandomPhysicalDataSourceName();
        assertTrue(Arrays.asList("foo_db", "ds", "invalid_ds").contains(actual));
    }
    
    @Test
    void assertGetRandomPhysicalDataSourceNameFromCache() throws SQLException {
        databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY);
        assertThat(databaseConnectionManager.getRandomPhysicalDataSourceName(), is("ds"));
        assertThat(databaseConnectionManager.getRandomPhysicalDataSourceName(), is("ds"));
        assertThat(databaseConnectionManager.getRandomPhysicalDataSourceName(), is("ds"));
    }
    
    @Test
    void assertGetRandomConnectionAfterDataSourceReplacement() throws SQLException {
        databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY);
        Connection expectedConnection = mock(Connection.class);
        contextManager.getStorageUnits("foo_db").put("ds", mockStorageUnit(new MockedDataSource(expectedConnection)));
        Connection actual = databaseConnectionManager.getRandomConnection();
        assertThat(actual, sameInstance(expectedConnection));
    }
    
    @Test
    void assertGetConnection() throws SQLException {
        assertThat(databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY),
                is(databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY)));
    }
    
    @Test
    void assertGetConnectionWithConnectionOffset() throws SQLException {
        assertThat(databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY),
                is(databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY)));
        assertThat(databaseConnectionManager.getConnections("foo_db", "ds", 1, 1, ConnectionMode.MEMORY_STRICTLY),
                is(databaseConnectionManager.getConnections("foo_db", "ds", 1, 1, ConnectionMode.MEMORY_STRICTLY)));
        assertThat(databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY),
                not(databaseConnectionManager.getConnections("foo_db", "ds", 1, 1, ConnectionMode.MEMORY_STRICTLY)));
    }
    
    @Test
    void assertGetConnectionsWhenAllInCache() throws SQLException {
        Connection expected = databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY).get(0);
        List<Connection> actual = databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.CONNECTION_STRICTLY);
        assertThat(actual.size(), is(1));
        assertThat(actual.get(0), is(expected));
    }
    
    @Test
    void assertGetConnectionsWhenEmptyCache() throws SQLException {
        Collection<Connection> actual = databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY);
        assertThat(actual.size(), is(1));
    }
    
    @Test
    void assertGetConnectionsAfterDataSourceReplacement() throws SQLException {
        Connection expectedConnection = mock(Connection.class);
        contextManager.getStorageUnits("foo_db").put("ds", mockStorageUnit(new MockedDataSource(expectedConnection)));
        Connection actual = databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY).get(0);
        assertThat(actual, sameInstance(expectedConnection));
    }
    
    @Test
    void assertGetConnectionsAfterCachedDataSourceReplacement() throws SQLException {
        Map<String, StorageUnit> storageUnits = contextManager.getStorageUnits("foo_db");
        Connection expectedOtherConnection = mock(Connection.class);
        storageUnits.put("other_ds", mockStorageUnit(new MockedDataSource(expectedOtherConnection)));
        databaseConnectionManager = new DriverDatabaseConnectionManager("foo_db", contextManager);
        Connection oldConnection = databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY).get(0);
        databaseConnectionManager.getConnections("foo_db", "other_ds", 0, 1, ConnectionMode.MEMORY_STRICTLY);
        Connection expectedConnection = mock(Connection.class);
        storageUnits.put("ds", mockStorageUnit(new MockedDataSource(expectedConnection)));
        Connection actual = databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY).get(0);
        assertThat(actual, sameInstance(expectedConnection));
        assertThat(databaseConnectionManager.getConnections("foo_db", "other_ds", 0, 1, ConnectionMode.MEMORY_STRICTLY).get(0), sameInstance(expectedOtherConnection));
        verify(oldConnection).close();
        verify(expectedOtherConnection, never()).close();
    }
    
    @Test
    void assertGetConnectionsDuringLocalTransactionAfterDataSourceReplacement() throws SQLException {
        MockedDataSource originalDataSource = (MockedDataSource) contextManager.getStorageUnits("foo_db").get("ds").getDataSource();
        Connection expectedConnection = databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY).get(0);
        databaseConnectionManager.getConnectionContext().getTransactionContext().beginTransaction(TransactionType.LOCAL.name(), null);
        Connection expectedReplacementConnection = mock(Connection.class);
        contextManager.getStorageUnits("foo_db").put("ds", mockStorageUnit(new MockedDataSource(expectedReplacementConnection)));
        List<Connection> actual = databaseConnectionManager.getConnections("foo_db", "ds", 0, 2, ConnectionMode.MEMORY_STRICTLY);
        assertThat(actual.get(0), sameInstance(expectedConnection));
        assertTrue(originalDataSource.getOpenedConnections().contains(actual.get(1)));
        verify(expectedConnection, never()).close();
        databaseConnectionManager.getConnectionContext().getTransactionContext().close();
        Connection actualReplacementConnection = databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY).get(0);
        assertThat(actualReplacementConnection, sameInstance(expectedReplacementConnection));
        verify(expectedConnection).close();
        verify(actual.get(1)).close();
    }
    
    @Test
    void assertGetConnectionsDuringDistributedTransactionAfterDataSourceReplacement() throws SQLException {
        Connection expectedConnection = mock(Connection.class);
        Connection expectedAdditionalConnection = mock(Connection.class);
        ShardingSphereDistributedTransactionManager transactionManager = mock(ShardingSphereDistributedTransactionManager.class);
        when(transactionManager.isInTransaction()).thenReturn(true);
        when(transactionManager.getConnection(eq("foo_db"), eq("ds"), any(TransactionOptionReplayCallback.class))).thenReturn(expectedConnection, expectedAdditionalConnection);
        databaseConnectionManager.getConnectionContext().getTransactionContext().beginTransaction(TransactionType.XA.name(), transactionManager);
        databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY);
        Connection expectedReplacementConnection = mock(Connection.class);
        contextManager.getStorageUnits("foo_db").put("ds", mockStorageUnit(new MockedDataSource(expectedReplacementConnection)));
        List<Connection> actual = databaseConnectionManager.getConnections("foo_db", "ds", 0, 2, ConnectionMode.MEMORY_STRICTLY);
        assertThat(actual.get(0), sameInstance(expectedConnection));
        assertThat(actual.get(1), sameInstance(expectedAdditionalConnection));
        verify(expectedConnection, never()).close();
        verify(expectedAdditionalConnection, never()).close();
        databaseConnectionManager.getConnectionContext().getTransactionContext().close();
        Connection actualReplacementConnection = databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY).get(0);
        assertThat(actualReplacementConnection, sameInstance(expectedReplacementConnection));
        verify(expectedConnection).close();
        verify(expectedAdditionalConnection).close();
    }
    
    @Test
    void assertGetConnectionsFromAnotherDatabase() throws SQLException {
        Connection expectedConnection = mock(Connection.class);
        StorageUnit storageUnit = mockStorageUnit(new MockedDataSource(expectedConnection));
        when(contextManager.getStorageUnits("bar_db")).thenReturn(Collections.singletonMap("ds", storageUnit));
        Connection actual = databaseConnectionManager.getConnections("bar_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY).get(0);
        assertThat(actual, sameInstance(expectedConnection));
    }
    
    @Test
    void assertGetConnectionsWithMissingStorageUnit() {
        when(contextManager.getStorageUnits("foo_db")).thenReturn(Collections.emptyMap());
        NullPointerException actual = assertThrows(NullPointerException.class, () -> databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY));
        assertThat(actual.getMessage(), is("Missing the data source name: 'ds'"));
    }
    
    @Test
    void assertReplayTransactionOptionInDistributedTransaction() throws SQLException {
        Connection expectedConnection = mock(Connection.class);
        ShardingSphereDistributedTransactionManager transactionManager = mock(ShardingSphereDistributedTransactionManager.class);
        when(transactionManager.isInTransaction()).thenReturn(true);
        when(transactionManager.getConnection(eq("foo_db"), eq("ds"), any(TransactionOptionReplayCallback.class))).thenAnswer(invocation -> {
            invocation.getArgument(2, TransactionOptionReplayCallback.class).replay(expectedConnection);
            return expectedConnection;
        });
        databaseConnectionManager.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE);
        databaseConnectionManager.setReadOnly(true);
        databaseConnectionManager.getConnectionContext().getTransactionContext().beginTransaction(TransactionType.XA.name(), transactionManager);
        List<Connection> actual = databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY);
        assertThat(actual, is(Collections.singletonList(expectedConnection)));
        verify(expectedConnection).setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE);
        verify(expectedConnection).setReadOnly(true);
    }
    
    @Test
    void assertCloseConnectionWhenTransactionOptionReplayFailed() throws SQLException {
        Connection connection = mock(Connection.class);
        SQLException expectedException = new SQLException("replay transaction option failed");
        doThrow(expectedException).when(connection).setReadOnly(true);
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenReturn(connection);
        ContextManager contextManager = mockContextManager();
        StorageUnit storageUnit = mockStorageUnit(dataSource);
        when(contextManager.getStorageUnits("foo_db")).thenReturn(Collections.singletonMap("ds", storageUnit));
        DriverDatabaseConnectionManager connectionManager = new DriverDatabaseConnectionManager("foo_db", contextManager);
        connectionManager.setReadOnly(true);
        assertThat(assertThrows(SQLException.class, () -> connectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY)), is(expectedException));
        verify(connection).close();
    }
    
    @Test
    void assertGetConnectionsWhenPartInCacheWithMemoryStrictlyMode() throws SQLException {
        databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY);
        Collection<Connection> actual = databaseConnectionManager.getConnections("foo_db", "ds", 0, 3, ConnectionMode.MEMORY_STRICTLY);
        assertThat(actual.size(), is(3));
    }
    
    @Test
    void assertGetConnectionsWhenPartInCacheWithConnectionStrictlyMode() throws SQLException {
        databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY);
        Collection<Connection> actual = databaseConnectionManager.getConnections("foo_db", "ds", 0, 3, ConnectionMode.CONNECTION_STRICTLY);
        assertThat(actual.size(), is(3));
    }
    
    @Test
    void assertGetConnectionsWhenConnectionCreateFailed() {
        SQLException ex = assertThrows(SQLException.class, () -> databaseConnectionManager.getConnections("foo_db", "invalid_ds", 0, 3, ConnectionMode.CONNECTION_STRICTLY));
        assertThat(ex.getMessage(), is("Can not get 3 connections one time, partition succeed connection(0) have released. "
                + "Please consider increasing the 'maxPoolSize' of the data sources or decreasing the 'max-connections-size-per-query' in properties." + System.lineSeparator()
                + "More details: java.sql.SQLException: Mock invalid data source"));
    }
    
    @Test
    void assertBeginTransaction() throws SQLException {
        databaseConnectionManager.begin();
        assertTrue(databaseConnectionManager.getConnectionContext().getTransactionContext().isInTransaction());
    }
    
    @Test
    void assertRollbackToSavepointClearsExceptionState() throws SQLException {
        Connection physicalConnection = databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY).get(0);
        Savepoint physicalSavepoint = mock(Savepoint.class);
        when(physicalConnection.setSavepoint("foo_savepoint")).thenReturn(physicalSavepoint);
        Savepoint savepoint = databaseConnectionManager.setSavepoint("foo_savepoint");
        databaseConnectionManager.getConnectionContext().getTransactionContext().setExceptionOccur(true);
        databaseConnectionManager.rollback(savepoint);
        assertFalse(databaseConnectionManager.getConnectionContext().getTransactionContext().isExceptionOccur());
        verify(physicalConnection).rollback(physicalSavepoint);
    }
    
    @Test
    void assertRollbackToSavepointFailurePreservesExceptionState() throws SQLException {
        Connection physicalConnection = databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY).get(0);
        Savepoint physicalSavepoint = mock(Savepoint.class);
        when(physicalConnection.setSavepoint("foo_savepoint")).thenReturn(physicalSavepoint);
        doThrow(SQLException.class).when(physicalConnection).rollback(physicalSavepoint);
        Savepoint savepoint = databaseConnectionManager.setSavepoint("foo_savepoint");
        databaseConnectionManager.getConnectionContext().getTransactionContext().setExceptionOccur(true);
        assertThrows(SQLException.class, () -> databaseConnectionManager.rollback(savepoint));
        assertTrue(databaseConnectionManager.getConnectionContext().getTransactionContext().isExceptionOccur());
    }
    
    @Test
    void assertSetSavepointsInOrderOnConnectionCreatedLater() throws SQLException {
        databaseConnectionManager.setSavepoint("foo_savepoint");
        Savepoint innerSavepoint = databaseConnectionManager.setSavepoint();
        Connection actual = databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY).get(0);
        InOrder inOrder = inOrder(actual);
        inOrder.verify(actual).setSavepoint("foo_savepoint");
        inOrder.verify(actual).setSavepoint(innerSavepoint.getSavepointName());
    }
    
    @Test
    void assertSetOnlyUnreleasedSavepointOnConnectionCreatedLater() throws SQLException {
        databaseConnectionManager.setSavepoint("foo_savepoint");
        databaseConnectionManager.releaseSavepoint(databaseConnectionManager.setSavepoint("bar_savepoint"));
        Connection actual = databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY).get(0);
        verify(actual).setSavepoint("foo_savepoint");
        verify(actual, never()).setSavepoint("bar_savepoint");
    }
    
    @Test
    void assertSetNoSavepointOnConnectionCreatedAfterCommit() throws SQLException {
        databaseConnectionManager.begin();
        databaseConnectionManager.setSavepoint("foo_savepoint");
        databaseConnectionManager.commit();
        Connection actual = databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY).get(0);
        verify(actual, never()).setSavepoint("foo_savepoint");
    }
    
    @Test
    void assertSetNoSavepointOnConnectionCreatedAfterAutoCommitEnabled() throws SQLException {
        Connection connection = databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY).get(0);
        databaseConnectionManager.setAutoCommit(false);
        databaseConnectionManager.setSavepoint("foo_savepoint");
        databaseConnectionManager.releaseSavepoint(databaseConnectionManager.setSavepoint("bar_savepoint"));
        databaseConnectionManager.setAutoCommit(true);
        assertSavepointUnregistered(connection);
        Connection actual = databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY).get(0);
        verify(actual, never()).setSavepoint(anyString());
    }
    
    private void assertSavepointUnregistered(final Connection connection) throws SQLException {
        ConnectionSavepointManager.getInstance().rollbackToSavepoint(connection, "foo_savepoint");
        verify(connection, never()).rollback(any(Savepoint.class));
    }
    
    @Test
    void assertSetNoSavepointOnConnectionCreatedAfterOuterSavepointReleased() throws SQLException {
        Savepoint outerSavepoint = databaseConnectionManager.setSavepoint("foo_savepoint");
        databaseConnectionManager.setSavepoint("bar_savepoint");
        databaseConnectionManager.releaseSavepoint(outerSavepoint);
        Connection actual = databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY).get(0);
        verify(actual, never()).setSavepoint(anyString());
    }
    
    @Test
    void assertSetSavepointsOnConnectionCreatedAfterRollbackToSavepoint() throws SQLException {
        Savepoint outerSavepoint = databaseConnectionManager.setSavepoint("foo_savepoint");
        databaseConnectionManager.setSavepoint("discarded_savepoint");
        databaseConnectionManager.rollback(outerSavepoint);
        databaseConnectionManager.setSavepoint("bar_savepoint");
        Connection actual = databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY).get(0);
        InOrder inOrder = inOrder(actual);
        inOrder.verify(actual).setSavepoint("foo_savepoint");
        inOrder.verify(actual).setSavepoint("bar_savepoint");
        verify(actual, never()).setSavepoint("discarded_savepoint");
    }
    
    @Test
    void assertGetConnectionWhenSavepointReplayFailed() throws SQLException {
        Connection connection = mock(Connection.class);
        SQLException expected = mockSavepointReplayFailure(connection);
        contextManager.getStorageUnits("foo_db").put("ds", mockStorageUnit(new MockedDataSource(connection)));
        databaseConnectionManager.setSavepoint("foo_savepoint");
        databaseConnectionManager.setSavepoint("bar_savepoint");
        SQLException actual = assertThrows(SQLException.class, () -> databaseConnectionManager.getConnections("foo_db", "ds", 0, 1, ConnectionMode.MEMORY_STRICTLY));
        assertThat(actual, sameInstance(expected));
        verify(connection).close();
        assertSavepointUnregistered(connection);
    }
    
    private SQLException mockSavepointReplayFailure(final Connection connection) throws SQLException {
        SQLException result = new SQLException("Set savepoint failed");
        when(connection.setSavepoint("foo_savepoint")).thenReturn(mock(Savepoint.class));
        when(connection.setSavepoint("bar_savepoint")).thenThrow(result);
        return result;
    }
    
    @Test
    void assertGetConnectionsWhenSavepointReplayFailedOnLastConnection() throws SQLException {
        Connection createdConnection = mock(Connection.class);
        when(createdConnection.setSavepoint(anyString())).thenReturn(mock(Savepoint.class));
        doThrow(SQLException.class).when(createdConnection).close();
        Connection failedConnection = mock(Connection.class);
        mockSavepointReplayFailure(failedConnection);
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenReturn(createdConnection, failedConnection);
        contextManager.getStorageUnits("foo_db").put("ds", mockStorageUnit(dataSource));
        databaseConnectionManager.setSavepoint("foo_savepoint");
        databaseConnectionManager.setSavepoint("bar_savepoint");
        assertThrows(SQLException.class, () -> databaseConnectionManager.getConnections("foo_db", "ds", 0, 2, ConnectionMode.MEMORY_STRICTLY));
        verify(createdConnection).close();
        verify(failedConnection).close();
        assertSavepointUnregistered(createdConnection);
        assertSavepointUnregistered(failedConnection);
    }
}
