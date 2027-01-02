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

import com.google.common.collect.LinkedHashMultimap;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.datanode.DataNode;
import org.apache.shardingsphere.infra.exception.generic.UnsupportedSQLOperationException;
import org.apache.shardingsphere.infra.exception.kernel.metadata.resource.storageunit.EmptyStorageUnitException;
import org.apache.shardingsphere.infra.exception.kernel.syntax.hint.DataSourceHintNotExistsException;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.ConnectionMode;
import org.apache.shardingsphere.infra.hint.HintValueContext;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.resource.unit.StorageUnit;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.route.context.RouteContext;
import org.apache.shardingsphere.infra.route.context.RouteMapper;
import org.apache.shardingsphere.infra.route.context.RouteUnit;
import org.apache.shardingsphere.infra.route.engine.SQLRouteEngine;
import org.apache.shardingsphere.infra.rule.attribute.datanode.DataNodeRuleAttribute;
import org.apache.shardingsphere.infra.rule.attribute.datasource.DataSourceMapperRuleAttribute;
import org.apache.shardingsphere.infra.session.connection.ConnectionContext;
import org.apache.shardingsphere.infra.session.connection.transaction.TransactionManager;
import org.apache.shardingsphere.infra.session.query.QueryContext;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.proxy.backend.connector.ProxyDatabaseConnectionManager;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.transaction.ProxyBackendTransactionManager;
import org.apache.shardingsphere.proxy.backend.response.header.ResponseHeader;
import org.apache.shardingsphere.proxy.backend.response.header.update.UpdateResponseHeader;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.backend.session.transaction.TransactionStatus;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.AliasSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.OwnerSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.TableNameSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.lcl.LockStatement;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.apache.shardingsphere.test.infra.framework.extension.mock.AutoMockExtension;
import org.apache.shardingsphere.transaction.api.TransactionType;
import org.apache.shardingsphere.transaction.rule.TransactionRule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Map.Entry;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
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
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(AutoMockExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DatabaseLockBackendHandlerTest {
    
    private static final String DATABASE_NAME = "foo_db";
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "MySQL");
    
    private final TransactionStatus transactionStatus = new TransactionStatus();
    
    private final HintValueContext hintValueContext = new HintValueContext();
    
    @Mock
    private ConnectionSession connectionSession;
    
    @Mock
    private ProxyDatabaseConnectionManager connectionManager;
    
    @Mock
    private QueryContext queryContext;
    
    @Mock
    private Connection connection;
    
    @Mock
    private Statement statement;
    
    private ShardingSphereDatabase database;
    
    private RuleMetaData globalRuleMetaData;
    
    private DatabaseLockBackendHandler databaseLockBackendHandler;
    
    @BeforeEach
    void setUp() throws SQLException {
        when(connectionSession.getTransactionStatus()).thenReturn(transactionStatus);
        when(connectionSession.getConnectionContext()).thenReturn(new ConnectionContext(Collections::emptyList));
        when(connectionSession.getDatabaseConnectionManager()).thenReturn(connectionManager);
        when(connectionManager.getCachedConnections()).thenReturn(LinkedHashMultimap.create());
        when(connectionSession.getUsedDatabaseName()).thenReturn(DATABASE_NAME);
        when(connectionSession.isAutoCommit()).thenReturn(true);
        database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        when(database.getName()).thenReturn(DATABASE_NAME);
        when(database.containsDataSource()).thenReturn(true);
        Map<String, StorageUnit> storageUnits = createStorageUnits("ds_0", "ds_1");
        when(database.getResourceMetaData().getStorageUnits()).thenReturn(storageUnits);
        when(database.getRuleMetaData().getAttributes(DataNodeRuleAttribute.class)).thenReturn(Collections.emptyList());
        when(database.getRuleMetaData().getAttributes(DataSourceMapperRuleAttribute.class)).thenReturn(Collections.emptyList());
        when(database.getRuleMetaData().getRules()).thenReturn(Collections.emptyList());
        when(queryContext.getUsedDatabase()).thenReturn(database);
        when(queryContext.getHintValueContext()).thenReturn(hintValueContext);
        when(queryContext.getMetaData()).thenReturn(mock(ShardingSphereMetaData.class, RETURNS_DEEP_STUBS));
        globalRuleMetaData = mock(RuleMetaData.class);
        when(queryContext.getMetaData().getGlobalRuleMetaData()).thenReturn(globalRuleMetaData);
        TransactionRule transactionRule = mock(TransactionRule.class);
        when(transactionRule.getDefaultType()).thenReturn(TransactionType.LOCAL);
        when(globalRuleMetaData.getSingleRule(TransactionRule.class)).thenReturn(transactionRule);
        when(connection.createStatement()).thenReturn(statement);
        when(connectionManager.getConnections(eq(DATABASE_NAME), anyString(), eq(0), eq(1), eq(ConnectionMode.MEMORY_STRICTLY))).thenReturn(Collections.singletonList(connection));
        databaseLockBackendHandler = new DatabaseLockBackendHandler(queryContext, connectionSession);
    }
    
    private Map<String, StorageUnit> createStorageUnits(final String... dataSourceNames) {
        Map<String, StorageUnit> result = new LinkedHashMap<>(dataSourceNames.length, 1F);
        for (String each : dataSourceNames) {
            StorageUnit storageUnit = mock(StorageUnit.class);
            when(storageUnit.getStorageType()).thenReturn(databaseType);
            result.put(each, storageUnit);
        }
        return result;
    }
    
    private void mockLockStatement(final LockStatement lockStatement) {
        SQLStatementContext sqlStatementContext = mock(SQLStatementContext.class);
        when(sqlStatementContext.getSqlStatement()).thenReturn(lockStatement);
        when(queryContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
    }
    
    private SimpleTableSegment createTableSegment(final String tableName) {
        return new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue(tableName)));
    }
    
    private void mockDataNodes(final String tableName, final DataNode... dataNodes) {
        DataNodeRuleAttribute dataNodeRuleAttribute = mock(DataNodeRuleAttribute.class);
        when(dataNodeRuleAttribute.getDataNodesByTableName(tableName)).thenReturn(Arrays.asList(dataNodes));
        when(database.getRuleMetaData().getAttributes(DataNodeRuleAttribute.class)).thenReturn(Collections.singletonList(dataNodeRuleAttribute));
    }
    
    private void mockDataNodes(final Map<String, Collection<DataNode>> tableDataNodes) {
        DataNodeRuleAttribute dataNodeRuleAttribute = mock(DataNodeRuleAttribute.class);
        for (Entry<String, Collection<DataNode>> entry : tableDataNodes.entrySet()) {
            when(dataNodeRuleAttribute.getDataNodesByTableName(entry.getKey())).thenReturn(entry.getValue());
        }
        when(database.getRuleMetaData().getAttributes(DataNodeRuleAttribute.class)).thenReturn(Collections.singletonList(dataNodeRuleAttribute));
    }
    
    private Statement mockDataSourceConnection(final String dataSourceName) throws SQLException {
        Connection dataSourceConnection = mock(Connection.class);
        Statement result = mock(Statement.class);
        when(dataSourceConnection.createStatement()).thenReturn(result);
        when(connectionManager.getConnections(DATABASE_NAME, dataSourceName, 0, 1, ConnectionMode.MEMORY_STRICTLY)).thenReturn(Collections.singletonList(dataSourceConnection));
        return result;
    }
    
    @Test
    void assertExecute() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("READ")));
        mockDataNodes("t_order", new DataNode("ds_0.t_order_0"), new DataNode("ds_1.t_order_1"));
        Statement statementOfDs1 = mockDataSourceConnection("ds_1");
        ResponseHeader actual = databaseLockBackendHandler.execute();
        assertThat(actual, isA(UpdateResponseHeader.class));
        verify(connectionManager).releaseTableLocksOrThrow();
        verify(connectionManager).closeConnections(false);
        verify(statement).execute("LOCK TABLES t_order_0 READ");
        verify(statementOfDs1).execute("LOCK TABLES t_order_1 READ");
        assertTrue(transactionStatus.isTableLocked());
        assertThat(transactionStatus.getTableLockedDataSourceNames().size(), is(2));
    }
    
    @Test
    void assertExecuteWithSortedDataSourceLockOrder() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("READ")));
        mockDataNodes("t_order", new DataNode("ds_1.t_order_1"), new DataNode("ds_0.t_order_0"));
        Statement statementOfDs1 = mockDataSourceConnection("ds_1");
        databaseLockBackendHandler.execute();
        InOrder inOrder = inOrder(statement, statementOfDs1);
        inOrder.verify(statement).execute("LOCK TABLES t_order_0 READ");
        inOrder.verify(statementOfDs1).execute("LOCK TABLES t_order_1 READ");
    }
    
    @Test
    void assertExecuteWithMultipleTablesInOneDataSource() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Arrays.asList(createTableSegment("t_account"), createTableSegment("t_order")), Arrays.asList("WRITE", "READ")));
        Map<String, Collection<DataNode>> tableDataNodes = new LinkedHashMap<>(2, 1F);
        tableDataNodes.put("t_account", Arrays.asList(new DataNode("ds_0.t_account_0"), new DataNode("ds_1.t_account_1")));
        tableDataNodes.put("t_order", Collections.singletonList(new DataNode("ds_0.t_order_0")));
        mockDataNodes(tableDataNodes);
        Statement statementOfDs1 = mockDataSourceConnection("ds_1");
        databaseLockBackendHandler.execute();
        verify(statement).execute("LOCK TABLES t_account_0 WRITE, t_order_0 READ");
        verify(statementOfDs1).execute("LOCK TABLES t_account_1 WRITE");
    }
    
    @Test
    void assertExecuteWithMultipleDataNodesOfOneTableInOneDataSource() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("READ")));
        mockDataNodes("t_order", new DataNode("ds_0.t_order_0"), new DataNode("ds_0.t_order_1"));
        databaseLockBackendHandler.execute();
        verify(connectionManager).getConnections(DATABASE_NAME, "ds_0", 0, 1, ConnectionMode.MEMORY_STRICTLY);
        verify(statement).execute("LOCK TABLES t_order_0 READ, t_order_1 READ");
        assertTrue(transactionStatus.isTableLocked());
        assertThat(transactionStatus.getTableLockedDataSourceNames(), is(Collections.singleton("ds_0")));
    }
    
    @Test
    void assertExecuteWithReadwriteSplittingGroupDataSource() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_account")), Collections.singletonList("WRITE")));
        mockDataNodes("t_account", new DataNode("readwrite_ds_0.t_account_0"));
        DataSourceMapperRuleAttribute dataSourceMapperRuleAttribute = mock(DataSourceMapperRuleAttribute.class);
        when(dataSourceMapperRuleAttribute.getDataSourceMapper()).thenReturn(Collections.singletonMap("readwrite_ds_0", Arrays.asList("ds_0", "ds_0_read_replica")));
        when(database.getRuleMetaData().getAttributes(DataSourceMapperRuleAttribute.class)).thenReturn(Collections.singletonList(dataSourceMapperRuleAttribute));
        Statement statementOfDs0 = mockDataSourceConnection("ds_0");
        databaseLockBackendHandler.execute();
        verify(statementOfDs0).execute("LOCK TABLES t_account_0 WRITE");
        assertTrue(transactionStatus.isTableLocked());
    }
    
    @Test
    void assertExecuteWithAlias() throws SQLException {
        SimpleTableSegment table = createTableSegment("t_order");
        table.setAlias(new AliasSegment(0, 0, new IdentifierValue("o")));
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(table), Collections.singletonList("WRITE")));
        mockDataNodes("t_order", new DataNode("ds_0.t_order_0"));
        databaseLockBackendHandler.execute();
        verify(statement).execute("LOCK TABLES t_order_0 AS o WRITE");
    }
    
    @Test
    void assertExecuteWithQuotedAlias() throws SQLException {
        SimpleTableSegment table = createTableSegment("t_order");
        table.setAlias(new AliasSegment(0, 0, new IdentifierValue("`a``b`")));
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(table), Collections.singletonList("READ")));
        mockDataNodes("t_order", new DataNode("ds_0.t_order_0"));
        databaseLockBackendHandler.execute();
        verify(statement).execute("LOCK TABLES t_order_0 AS `a``b` READ");
    }
    
    @Test
    void assertExecuteWithQuotedUnroutedTableName() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("`t``x`")), Collections.singletonList("READ")));
        Statement statementOfDs1 = mockDataSourceConnection("ds_1");
        databaseLockBackendHandler.execute();
        verify(statement).execute("LOCK TABLES `t``x` READ");
        verify(statementOfDs1).execute("LOCK TABLES `t``x` READ");
    }
    
    @Test
    void assertExecuteWithRepeatedTableEntries() throws SQLException {
        SimpleTableSegment aliasedTable = createTableSegment("t_order");
        aliasedTable.setAlias(new AliasSegment(0, 0, new IdentifierValue("a")));
        mockLockStatement(new LockStatement(databaseType, Arrays.asList(createTableSegment("t_order"), aliasedTable), Arrays.asList("WRITE", "READ")));
        mockDataNodes("t_order", new DataNode("ds_0.t_order_0"));
        databaseLockBackendHandler.execute();
        verify(statement).execute("LOCK TABLES t_order_0 WRITE, t_order_0 AS a READ");
    }
    
    @Test
    void assertExecuteWithLowPriorityWrite() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("LOW_PRIORITY WRITE")));
        mockDataNodes("t_order", new DataNode("ds_0.t_order_0"));
        databaseLockBackendHandler.execute();
        verify(statement).execute("LOCK TABLES t_order_0 LOW_PRIORITY WRITE");
    }
    
    @Test
    void assertExecuteWithAliasAndMultipleDataNodesInOneDataSource() throws SQLException {
        SimpleTableSegment table = createTableSegment("t_order");
        table.setAlias(new AliasSegment(0, 0, new IdentifierValue("o")));
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(table), Collections.singletonList("READ")));
        mockDataNodes("t_order", new DataNode("ds_0.t_order_0"), new DataNode("ds_0.t_order_1"));
        assertThrows(UnsupportedSQLOperationException.class, () -> databaseLockBackendHandler.execute());
        verify(connectionManager, never()).releaseTableLocksOrThrow();
        assertFalse(transactionStatus.isTableLocked());
    }
    
    @Test
    void assertExecuteWithUnresolvableDataSource() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_account")), Collections.singletonList("READ")));
        mockDataNodes("t_account", new DataNode("unknown_group.t_account_0"));
        assertThrows(UnsupportedSQLOperationException.class, () -> databaseLockBackendHandler.execute());
        verify(connectionManager, never()).releaseTableLocksOrThrow();
        assertFalse(transactionStatus.isTableLocked());
    }
    
    @Test
    void assertExecuteWithoutStorageUnit() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("READ")));
        when(database.containsDataSource()).thenReturn(false);
        assertThrows(EmptyStorageUnitException.class, () -> databaseLockBackendHandler.execute());
        verify(connectionManager, never()).releaseTableLocksOrThrow();
    }
    
    @Test
    void assertExecuteWithException() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("READ")));
        mockDataNodes("t_order", new DataNode("ds_0.t_order_0"));
        SQLException expected = new SQLException("");
        doThrow(expected).when(statement).execute("LOCK TABLES t_order_0 READ");
        SQLException actual = assertThrows(SQLException.class, () -> databaseLockBackendHandler.execute());
        assertThat(actual, sameInstance(expected));
        verify(connectionManager).releaseTableLocks();
        assertFalse(transactionStatus.isTableLocked());
    }
    
    @Test
    void assertExecuteWithPreviousUnlockFailure() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("READ")));
        SQLException expected = new SQLException("");
        doThrow(expected).when(connectionManager).releaseTableLocksOrThrow();
        SQLException actual = assertThrows(SQLException.class, () -> databaseLockBackendHandler.execute());
        assertThat(actual, sameInstance(expected));
        verify(statement, never()).execute(anyString());
        assertFalse(transactionStatus.isTableLocked());
    }
    
    @Test
    void assertExecuteWithActiveTransaction() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("READ")));
        transactionStatus.setInTransaction(true);
        mockDataNodes("t_order", new DataNode("ds_0.t_order_0"));
        try (MockedConstruction<ProxyBackendTransactionManager> transactionManager = mockConstruction(ProxyBackendTransactionManager.class)) {
            databaseLockBackendHandler.execute();
            verify(transactionManager.constructed().get(0)).commit();
            verify(statement).execute("LOCK TABLES t_order_0 READ");
            assertTrue(transactionStatus.isTableLocked());
        }
    }
    
    @Test
    void assertExecuteWithAutoCommitDisabled() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("READ")));
        when(connectionSession.isAutoCommit()).thenReturn(false);
        mockDataNodes("t_order", new DataNode("ds_0.t_order_0"));
        databaseLockBackendHandler.execute();
        verify(connectionManager).handleAutoCommit();
        verify(statement).execute("LOCK TABLES t_order_0 READ");
    }
    
    @Test
    void assertExecuteWithAutoCommitDisabledAndNonLocalTransaction() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("READ")));
        when(connectionSession.isAutoCommit()).thenReturn(false);
        TransactionRule transactionRule = mock(TransactionRule.class);
        when(transactionRule.getDefaultType()).thenReturn(TransactionType.XA);
        when(globalRuleMetaData.getSingleRule(TransactionRule.class)).thenReturn(transactionRule);
        assertThrows(UnsupportedSQLOperationException.class, () -> databaseLockBackendHandler.execute());
        verify(connectionManager, never()).handleAutoCommit();
        verify(statement, never()).execute(anyString());
    }
    
    @Test
    void assertExecuteWithActiveTransactionAndNonLocalTransaction() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("READ")));
        transactionStatus.setInTransaction(true);
        TransactionRule transactionRule = mock(TransactionRule.class);
        when(transactionRule.getDefaultType()).thenReturn(TransactionType.XA);
        when(globalRuleMetaData.getSingleRule(TransactionRule.class)).thenReturn(transactionRule);
        try (MockedConstruction<ProxyBackendTransactionManager> transactionManager = mockConstruction(ProxyBackendTransactionManager.class)) {
            assertThrows(UnsupportedSQLOperationException.class, () -> databaseLockBackendHandler.execute());
            assertTrue(transactionManager.constructed().isEmpty());
            verify(connectionManager, never()).releaseTableLocksOrThrow();
            verify(statement, never()).execute(anyString());
        }
    }
    
    @Test
    void assertExecuteWithExplicitXATransaction() {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("READ")));
        connectionSession.getConnectionContext().getTransactionContext().beginTransaction("XA", mock(TransactionManager.class));
        assertThrows(UnsupportedSQLOperationException.class, () -> databaseLockBackendHandler.execute());
        assertFalse(transactionStatus.isTableLocked());
    }
    
    @Test
    void assertExecuteWithTableOwnerOfCurrentDatabase() throws SQLException {
        SimpleTableSegment table = createTableSegment("t_order");
        table.setOwner(new OwnerSegment(0, 0, new IdentifierValue(DATABASE_NAME)));
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(table), Collections.singletonList("READ")));
        mockDataNodes("t_order", new DataNode("ds_0.t_order_0"));
        ResponseHeader actual = databaseLockBackendHandler.execute();
        assertThat(actual, isA(UpdateResponseHeader.class));
        verify(statement).execute("LOCK TABLES t_order_0 READ");
    }
    
    @Test
    void assertExecuteWithTableOwnerOfOtherDatabase() throws SQLException {
        SimpleTableSegment table = createTableSegment("t_order");
        table.setOwner(new OwnerSegment(0, 0, new IdentifierValue("other_db")));
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(table), Collections.singletonList("READ")));
        assertThrows(UnsupportedSQLOperationException.class, () -> databaseLockBackendHandler.execute());
        verify(connectionManager, never()).releaseTableLocksOrThrow();
        verify(statement, never()).execute(anyString());
        assertFalse(transactionStatus.isTableLocked());
    }
    
    @Test
    void assertExecuteWithUnsupportedStorageType() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("READ")));
        StorageUnit dorisStorageUnit = mock(StorageUnit.class);
        when(dorisStorageUnit.getStorageType()).thenReturn(TypedSPILoader.getService(DatabaseType.class, "Doris"));
        when(database.getResourceMetaData().getStorageUnits()).thenReturn(Collections.singletonMap("ds_0", dorisStorageUnit));
        mockDataNodes("t_order", new DataNode("ds_0.t_order_0"));
        assertThrows(UnsupportedSQLOperationException.class, () -> databaseLockBackendHandler.execute());
        verify(statement, never()).execute(anyString());
        assertFalse(transactionStatus.isTableLocked());
    }
    
    @Test
    void assertExecuteWithHintDataSource() throws SQLException {
        hintValueContext.setDataSourceName("ds_0");
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("READ")));
        mockDataNodes("t_order", new DataNode("ds_1.t_order_1"));
        Statement statementOfDs1 = mockDataSourceConnection("ds_1");
        databaseLockBackendHandler.execute();
        verify(statement).execute("LOCK TABLES t_order READ");
        verify(statementOfDs1, never()).execute(anyString());
        assertThat(transactionStatus.getTableLockedDataSourceNames(), is(Collections.singleton("ds_0")));
    }
    
    @Test
    void assertExecuteWithNotExistedHintDataSource() throws SQLException {
        hintValueContext.setDataSourceName("ignored_ds");
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("READ")));
        assertThrows(DataSourceHintNotExistsException.class, () -> databaseLockBackendHandler.execute());
        verify(connectionManager, never()).releaseTableLocksOrThrow();
    }
    
    @Test
    void assertExecuteWithSkipSQLRewrite() throws SQLException {
        hintValueContext.setSkipSQLRewrite(true);
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("READ")));
        mockDataNodes("t_order", new DataNode("ds_0.t_order_0"), new DataNode("ds_0.t_order_1"), new DataNode("ds_1.t_order_1"));
        Statement statementOfDs1 = mockDataSourceConnection("ds_1");
        databaseLockBackendHandler.execute();
        verify(statement).execute("LOCK TABLES t_order READ");
        verify(statementOfDs1).execute("LOCK TABLES t_order READ");
    }
    
    @Test
    void assertExecuteWithSkipSQLRewriteAndAlias() throws SQLException {
        SimpleTableSegment table = createTableSegment("t_order");
        table.setAlias(new AliasSegment(0, 0, new IdentifierValue("o")));
        hintValueContext.setSkipSQLRewrite(true);
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(table), Collections.singletonList("READ")));
        mockDataNodes("t_order", new DataNode("ds_0.t_order_0"), new DataNode("ds_0.t_order_1"));
        databaseLockBackendHandler.execute();
        verify(statement).execute("LOCK TABLES t_order AS o READ");
    }
    
    @Test
    void assertExecuteWithMixedTablePlacement() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Arrays.asList(createTableSegment("t_account"), createTableSegment("t_order"), createTableSegment("t_config")),
                Arrays.asList("WRITE", "READ", "READ")));
        Map<String, Collection<DataNode>> tableDataNodes = new LinkedHashMap<>(2, 1F);
        tableDataNodes.put("t_account", Arrays.asList(new DataNode("ds_0.t_account_0"), new DataNode("ds_1.t_account_1")));
        tableDataNodes.put("t_order", Arrays.asList(new DataNode("ds_0.t_order_0"), new DataNode("ds_1.t_order_1")));
        mockDataNodes(tableDataNodes);
        Statement statementOfDs1 = mockDataSourceConnection("ds_1");
        databaseLockBackendHandler.execute();
        verify(statement).execute("LOCK TABLES t_account_0 WRITE, t_order_0 READ, t_config READ");
        verify(statementOfDs1).execute("LOCK TABLES t_account_1 WRITE, t_order_1 READ, t_config READ");
    }
    
    @Test
    void assertExecuteWithShadowHint() throws SQLException {
        hintValueContext.setShadow(true);
        Map<String, StorageUnit> storageUnits = createStorageUnits("ds_0", "ds_1", "shadow_db_0");
        when(database.getResourceMetaData().getStorageUnits()).thenReturn(storageUnits);
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("READ")));
        mockDataNodes("t_order", new DataNode("ds_0.t_order_0"));
        Statement statementOfShadow = mockDataSourceConnection("shadow_db_0");
        RouteContext routeContext = new RouteContext();
        routeContext.getRouteUnits().add(new RouteUnit(new RouteMapper("ds_0", "shadow_db_0"), Collections.singleton(new RouteMapper("t_order", "t_order_0"))));
        // TODO AutoMockExtension cannot scope the SQLRouteEngine construction mock to this test, use direct mockConstruction instead
        try (MockedConstruction<SQLRouteEngine> ignored = mockConstruction(SQLRouteEngine.class, (mock, context) -> when(mock.route(any(), any(), any())).thenReturn(routeContext))) {
            databaseLockBackendHandler.execute();
            verify(statementOfShadow).execute("LOCK TABLES t_order_0 READ");
            verify(statement, never()).execute(anyString());
            assertThat(transactionStatus.getTableLockedDataSourceNames(), is(Collections.singleton("shadow_db_0")));
        }
    }
    
    @Test
    void assertExecuteWithClosedConnectionManager() throws SQLException {
        when(connectionManager.isClosed()).thenReturn(true);
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("READ")));
        mockDataNodes("t_order", new DataNode("ds_0.t_order_0"));
        assertThrows(SQLException.class, () -> databaseLockBackendHandler.execute());
        verify(statement, never()).execute(anyString());
        assertFalse(transactionStatus.isTableLocked());
    }
}
