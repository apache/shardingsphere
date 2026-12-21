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

import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.datanode.DataNode;
import org.apache.shardingsphere.infra.exception.generic.UnsupportedSQLOperationException;
import org.apache.shardingsphere.infra.exception.kernel.metadata.resource.storageunit.EmptyStorageUnitException;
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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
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
    
    private static final String DATA_SOURCE_NAME = "ds_0";
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "MySQL");
    
    private final TransactionStatus transactionStatus = new TransactionStatus();
    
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
        when(connectionSession.getDatabaseConnectionManager()).thenReturn(connectionManager);
        when(connectionSession.getUsedDatabaseName()).thenReturn(DATABASE_NAME);
        when(connectionSession.isAutoCommit()).thenReturn(true);
        database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        when(database.getName()).thenReturn(DATABASE_NAME);
        when(database.containsDataSource()).thenReturn(true);
        Map<String, StorageUnit> storageUnits = new LinkedHashMap<>(2, 1F);
        for (String each : Arrays.asList("ds_0", "ds_1")) {
            StorageUnit storageUnit = mock(StorageUnit.class);
            when(storageUnit.getStorageType()).thenReturn(databaseType);
            storageUnits.put(each, storageUnit);
        }
        when(database.getResourceMetaData().getStorageUnits()).thenReturn(storageUnits);
        when(database.getRuleMetaData().getAttributes(DataSourceMapperRuleAttribute.class)).thenReturn(Collections.emptyList());
        when(queryContext.getUsedDatabase()).thenReturn(database);
        when(queryContext.getHintValueContext()).thenReturn(new HintValueContext());
        when(queryContext.getMetaData()).thenReturn(mock(ShardingSphereMetaData.class, RETURNS_DEEP_STUBS));
        globalRuleMetaData = mock(RuleMetaData.class);
        when(queryContext.getMetaData().getGlobalRuleMetaData()).thenReturn(globalRuleMetaData);
        TransactionRule transactionRule = mock(TransactionRule.class);
        when(transactionRule.getDefaultType()).thenReturn(TransactionType.LOCAL);
        when(globalRuleMetaData.getSingleRule(TransactionRule.class)).thenReturn(transactionRule);
        when(connection.createStatement()).thenReturn(statement);
        when(connectionManager.getConnections(eq(DATABASE_NAME), any(String.class), eq(0), eq(1), eq(ConnectionMode.MEMORY_STRICTLY))).thenReturn(Collections.singletonList(connection));
        databaseLockBackendHandler = new DatabaseLockBackendHandler(queryContext, connectionSession);
    }
    
    private void mockLockStatement(final LockStatement lockStatement) {
        SQLStatementContext sqlStatementContext = mock(SQLStatementContext.class);
        when(sqlStatementContext.getSqlStatement()).thenReturn(lockStatement);
        when(queryContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
    }
    
    private SimpleTableSegment createTableSegment(final String tableName) {
        return new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue(tableName)));
    }
    
    private MockedConstruction<SQLRouteEngine> mockRouteContext(final RouteContext routeContext) {
        return mockConstruction(SQLRouteEngine.class, (mock, context) -> when(mock.route(any(), any(), any())).thenReturn(routeContext));
    }
    
    @Test
    void assertExecute() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("READ")));
        RouteContext routeContext = new RouteContext();
        routeContext.getRouteUnits().add(new RouteUnit(new RouteMapper(DATA_SOURCE_NAME, DATA_SOURCE_NAME),
                Arrays.asList(new RouteMapper("t_order", "t_order_0"), new RouteMapper("t_order_item", "t_order_item_0"))));
        routeContext.getRouteUnits().add(new RouteUnit(new RouteMapper(DATA_SOURCE_NAME, DATA_SOURCE_NAME), Collections.singleton(new RouteMapper("t_order", "t_order_1"))));
        try (MockedConstruction<SQLRouteEngine> ignored = mockRouteContext(routeContext)) {
            ResponseHeader actual = databaseLockBackendHandler.execute();
            assertThat(actual, isA(UpdateResponseHeader.class));
            verify(connectionManager).releaseTableLocksOrThrow();
            verify(connectionManager).closeConnections(false);
            verify(statement).execute("LOCK TABLES t_order_0 READ, t_order_1 READ");
            assertTrue(transactionStatus.isTableLocked());
            assertThat(transactionStatus.getTableLockedDataSourceNames(), is(Collections.singleton(DATA_SOURCE_NAME)));
        }
    }
    
    @Test
    void assertExecuteWithSortedDataSourceLockOrder() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("READ")));
        RouteContext routeContext = new RouteContext();
        routeContext.getRouteUnits().add(new RouteUnit(new RouteMapper("ds_1", "ds_1"), Collections.singleton(new RouteMapper("t_order", "t_order_1"))));
        routeContext.getRouteUnits().add(new RouteUnit(new RouteMapper("ds_0", "ds_0"), Collections.singleton(new RouteMapper("t_order", "t_order_0"))));
        Connection connectionOfDs1 = mock(Connection.class);
        Statement statementOfDs1 = mock(Statement.class);
        when(connectionOfDs1.createStatement()).thenReturn(statementOfDs1);
        when(connectionManager.getConnections(DATABASE_NAME, "ds_0", 0, 1, ConnectionMode.MEMORY_STRICTLY)).thenReturn(Collections.singletonList(connection));
        when(connectionManager.getConnections(DATABASE_NAME, "ds_1", 0, 1, ConnectionMode.MEMORY_STRICTLY)).thenReturn(Collections.singletonList(connectionOfDs1));
        try (MockedConstruction<SQLRouteEngine> ignored = mockRouteContext(routeContext)) {
            databaseLockBackendHandler.execute();
            InOrder inOrder = inOrder(statement, statementOfDs1);
            inOrder.verify(statement).execute("LOCK TABLES t_order_0 READ");
            inOrder.verify(statementOfDs1).execute("LOCK TABLES t_order_1 READ");
        }
    }
    
    @Test
    void assertExecuteWithRuleDataNodesIndependentOfRoutedUnits() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Arrays.asList(createTableSegment("t_account"), createTableSegment("t_order")), Arrays.asList("WRITE", "READ")));
        DataNodeRuleAttribute dataNodeRuleAttribute = mock(DataNodeRuleAttribute.class);
        when(dataNodeRuleAttribute.getDataNodesByTableName("t_account")).thenReturn(Arrays.asList(new DataNode("ds_0.t_account_0"), new DataNode("ds_1.t_account_1")));
        when(database.getRuleMetaData().getAttributes(DataNodeRuleAttribute.class)).thenReturn(Collections.singletonList(dataNodeRuleAttribute));
        RouteContext routeContext = new RouteContext();
        routeContext.getRouteUnits().add(new RouteUnit(new RouteMapper("ds_0", "ds_0"), Collections.singleton(new RouteMapper("t_order", "t_order_0"))));
        Connection connectionOfDs1 = mock(Connection.class);
        Statement statementOfDs1 = mock(Statement.class);
        when(connectionOfDs1.createStatement()).thenReturn(statementOfDs1);
        when(connectionManager.getConnections(DATABASE_NAME, "ds_0", 0, 1, ConnectionMode.MEMORY_STRICTLY)).thenReturn(Collections.singletonList(connection));
        when(connectionManager.getConnections(DATABASE_NAME, "ds_1", 0, 1, ConnectionMode.MEMORY_STRICTLY)).thenReturn(Collections.singletonList(connectionOfDs1));
        try (MockedConstruction<SQLRouteEngine> ignored = mockRouteContext(routeContext)) {
            databaseLockBackendHandler.execute();
            verify(statement).execute("LOCK TABLES t_account_0 WRITE, t_order_0 READ");
            verify(statementOfDs1).execute("LOCK TABLES t_account_1 WRITE");
            assertTrue(transactionStatus.isTableLocked());
        }
    }
    
    @Test
    void assertExecuteWithReadwriteSplittingGroupDataSource() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_account")), Collections.singletonList("WRITE")));
        DataNodeRuleAttribute dataNodeRuleAttribute = mock(DataNodeRuleAttribute.class);
        when(dataNodeRuleAttribute.getDataNodesByTableName("t_account")).thenReturn(Collections.singletonList(new DataNode("readwrite_ds_0.t_account_0")));
        when(database.getRuleMetaData().getAttributes(DataNodeRuleAttribute.class)).thenReturn(Collections.singletonList(dataNodeRuleAttribute));
        DataSourceMapperRuleAttribute dataSourceMapperRuleAttribute = mock(DataSourceMapperRuleAttribute.class);
        when(dataSourceMapperRuleAttribute.getDataSourceMapper()).thenReturn(Collections.singletonMap("readwrite_ds_0", Arrays.asList("ds_0", "ds_0_read_replica")));
        when(database.getRuleMetaData().getAttributes(DataSourceMapperRuleAttribute.class)).thenReturn(Collections.singletonList(dataSourceMapperRuleAttribute));
        Connection connectionOfDs0 = mock(Connection.class);
        Statement statementOfDs0 = mock(Statement.class);
        when(connectionOfDs0.createStatement()).thenReturn(statementOfDs0);
        when(connectionManager.getConnections(DATABASE_NAME, "ds_0", 0, 1, ConnectionMode.MEMORY_STRICTLY)).thenReturn(Collections.singletonList(connectionOfDs0));
        try (MockedConstruction<SQLRouteEngine> ignored = mockRouteContext(new RouteContext())) {
            databaseLockBackendHandler.execute();
            verify(statementOfDs0).execute("LOCK TABLES t_account_0 WRITE");
            assertTrue(transactionStatus.isTableLocked());
        }
    }
    
    @Test
    void assertExecuteWithUnresolvableDataSource() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_account")), Collections.singletonList("READ")));
        DataNodeRuleAttribute dataNodeRuleAttribute = mock(DataNodeRuleAttribute.class);
        when(dataNodeRuleAttribute.getDataNodesByTableName("t_account")).thenReturn(Collections.singletonList(new DataNode("unknown_group.t_account_0")));
        when(database.getRuleMetaData().getAttributes(DataNodeRuleAttribute.class)).thenReturn(Collections.singletonList(dataNodeRuleAttribute));
        try (MockedConstruction<SQLRouteEngine> ignored = mockRouteContext(new RouteContext())) {
            assertThrows(UnsupportedSQLOperationException.class, () -> databaseLockBackendHandler.execute());
            verify(connectionManager).releaseTableLocksOrThrow();
            assertFalse(transactionStatus.isTableLocked());
        }
    }
    
    @Test
    void assertExecuteWithoutStorageUnit() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("READ")));
        when(database.containsDataSource()).thenReturn(false);
        assertThrows(EmptyStorageUnitException.class, () -> databaseLockBackendHandler.execute());
        verify(connectionManager, never()).releaseTableLocksOrThrow();
    }
    
    @Test
    void assertExecuteWithAlias() throws SQLException {
        SimpleTableSegment table = createTableSegment("t_order");
        table.setAlias(new AliasSegment(0, 0, new IdentifierValue("o")));
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(table), Collections.singletonList("WRITE")));
        RouteContext routeContext = new RouteContext();
        routeContext.getRouteUnits().add(new RouteUnit(new RouteMapper(DATA_SOURCE_NAME, DATA_SOURCE_NAME), Collections.singleton(new RouteMapper("t_order", "t_order_0"))));
        try (MockedConstruction<SQLRouteEngine> ignored = mockRouteContext(routeContext)) {
            databaseLockBackendHandler.execute();
            verify(statement).execute("LOCK TABLES t_order_0 AS o WRITE");
        }
    }
    
    @Test
    void assertExecuteWithQuotedAlias() throws SQLException {
        SimpleTableSegment table = createTableSegment("t_order");
        table.setAlias(new AliasSegment(0, 0, new IdentifierValue("`a``b`")));
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(table), Collections.singletonList("READ")));
        RouteContext routeContext = new RouteContext();
        routeContext.getRouteUnits().add(new RouteUnit(new RouteMapper(DATA_SOURCE_NAME, DATA_SOURCE_NAME), Collections.singleton(new RouteMapper("t_order", "t_order_0"))));
        try (MockedConstruction<SQLRouteEngine> ignored = mockRouteContext(routeContext)) {
            databaseLockBackendHandler.execute();
            verify(statement).execute("LOCK TABLES t_order_0 AS `a``b` READ");
        }
    }
    
    @Test
    void assertExecuteWithQuotedUnroutedTableName() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("`t``x`")), Collections.singletonList("READ")));
        Connection connectionOfDs1 = mock(Connection.class);
        Statement statementOfDs1 = mock(Statement.class);
        when(connectionOfDs1.createStatement()).thenReturn(statementOfDs1);
        when(connectionManager.getConnections(DATABASE_NAME, "ds_0", 0, 1, ConnectionMode.MEMORY_STRICTLY)).thenReturn(Collections.singletonList(connection));
        when(connectionManager.getConnections(DATABASE_NAME, "ds_1", 0, 1, ConnectionMode.MEMORY_STRICTLY)).thenReturn(Collections.singletonList(connectionOfDs1));
        try (MockedConstruction<SQLRouteEngine> ignored = mockRouteContext(new RouteContext())) {
            databaseLockBackendHandler.execute();
            verify(statement).execute("LOCK TABLES `t``x` READ");
            verify(statementOfDs1).execute("LOCK TABLES `t``x` READ");
        }
    }
    
    @Test
    void assertExecuteWithLowPriorityWrite() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("LOW_PRIORITY WRITE")));
        RouteContext routeContext = new RouteContext();
        routeContext.getRouteUnits().add(new RouteUnit(new RouteMapper(DATA_SOURCE_NAME, DATA_SOURCE_NAME), Collections.singleton(new RouteMapper("t_order", "t_order_0"))));
        try (MockedConstruction<SQLRouteEngine> ignored = mockRouteContext(routeContext)) {
            databaseLockBackendHandler.execute();
            verify(statement).execute("LOCK TABLES t_order_0 LOW_PRIORITY WRITE");
        }
    }
    
    @Test
    void assertExecuteWithAliasAndMultipleDataNodesInOneDataSource() throws SQLException {
        SimpleTableSegment table = createTableSegment("t_order");
        table.setAlias(new AliasSegment(0, 0, new IdentifierValue("o")));
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(table), Collections.singletonList("READ")));
        RouteContext routeContext = new RouteContext();
        routeContext.getRouteUnits().add(new RouteUnit(new RouteMapper(DATA_SOURCE_NAME, DATA_SOURCE_NAME), Collections.singleton(new RouteMapper("t_order", "t_order_0"))));
        routeContext.getRouteUnits().add(new RouteUnit(new RouteMapper(DATA_SOURCE_NAME, DATA_SOURCE_NAME), Collections.singleton(new RouteMapper("t_order", "t_order_1"))));
        try (MockedConstruction<SQLRouteEngine> ignored = mockRouteContext(routeContext)) {
            assertThrows(UnsupportedSQLOperationException.class, () -> databaseLockBackendHandler.execute());
            verify(connectionManager).releaseTableLocksOrThrow();
            assertFalse(transactionStatus.isTableLocked());
        }
    }
    
    @Test
    void assertExecuteWithRepeatedTableEntries() throws SQLException {
        SimpleTableSegment aliasedTable = createTableSegment("t_order");
        aliasedTable.setAlias(new AliasSegment(0, 0, new IdentifierValue("a")));
        mockLockStatement(new LockStatement(databaseType, Arrays.asList(createTableSegment("t_order"), aliasedTable), Arrays.asList("WRITE", "READ")));
        RouteContext routeContext = new RouteContext();
        routeContext.getRouteUnits().add(new RouteUnit(new RouteMapper(DATA_SOURCE_NAME, DATA_SOURCE_NAME), Collections.singleton(new RouteMapper("t_order", "t_order_0"))));
        try (MockedConstruction<SQLRouteEngine> ignored = mockRouteContext(routeContext)) {
            databaseLockBackendHandler.execute();
            verify(statement).execute("LOCK TABLES t_order_0 WRITE, t_order_0 AS a READ");
        }
    }
    
    @Test
    void assertExecuteWithMultipleDataSources() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("READ")));
        RouteContext routeContext = new RouteContext();
        routeContext.getRouteUnits().add(new RouteUnit(new RouteMapper("ds_0", "ds_0"), Collections.singleton(new RouteMapper("t_order", "t_order_0"))));
        routeContext.getRouteUnits().add(new RouteUnit(new RouteMapper("ds_1", "ds_1"), Collections.singleton(new RouteMapper("t_order", "t_order_1"))));
        Connection connectionOfDs1 = mock(Connection.class);
        Statement statementOfDs1 = mock(Statement.class);
        when(connectionOfDs1.createStatement()).thenReturn(statementOfDs1);
        when(connectionManager.getConnections(DATABASE_NAME, "ds_0", 0, 1, ConnectionMode.MEMORY_STRICTLY)).thenReturn(Collections.singletonList(connection));
        when(connectionManager.getConnections(DATABASE_NAME, "ds_1", 0, 1, ConnectionMode.MEMORY_STRICTLY)).thenReturn(Collections.singletonList(connectionOfDs1));
        try (MockedConstruction<SQLRouteEngine> ignored = mockRouteContext(routeContext)) {
            databaseLockBackendHandler.execute();
            verify(connectionManager).releaseTableLocksOrThrow();
            verify(statement).execute("LOCK TABLES t_order_0 READ");
            verify(statementOfDs1).execute("LOCK TABLES t_order_1 READ");
            assertTrue(transactionStatus.isTableLocked());
        }
    }
    
    @Test
    void assertExecuteWithRoutedAndUnroutedTables() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Arrays.asList(createTableSegment("t_order"), createTableSegment("t_config")), Arrays.asList("READ", "WRITE")));
        RouteContext routeContext = new RouteContext();
        routeContext.getRouteUnits().add(new RouteUnit(new RouteMapper("ds_0", "ds_0"), Collections.singleton(new RouteMapper("t_order", "t_order_0"))));
        Connection connectionOfDs1 = mock(Connection.class);
        Statement statementOfDs1 = mock(Statement.class);
        when(connectionOfDs1.createStatement()).thenReturn(statementOfDs1);
        when(connectionManager.getConnections(DATABASE_NAME, "ds_0", 0, 1, ConnectionMode.MEMORY_STRICTLY)).thenReturn(Collections.singletonList(connection));
        when(connectionManager.getConnections(DATABASE_NAME, "ds_1", 0, 1, ConnectionMode.MEMORY_STRICTLY)).thenReturn(Collections.singletonList(connectionOfDs1));
        try (MockedConstruction<SQLRouteEngine> ignored = mockRouteContext(routeContext)) {
            databaseLockBackendHandler.execute();
            verify(statement).execute("LOCK TABLES t_order_0 READ, t_config WRITE");
            verify(statementOfDs1).execute("LOCK TABLES t_config WRITE");
            assertTrue(transactionStatus.isTableLocked());
        }
    }
    
    @Test
    void assertExecuteWithUnroutedTables() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("READ")));
        Connection connectionOfDs1 = mock(Connection.class);
        Statement statementOfDs1 = mock(Statement.class);
        when(connectionOfDs1.createStatement()).thenReturn(statementOfDs1);
        when(connectionManager.getConnections(DATABASE_NAME, "ds_0", 0, 1, ConnectionMode.MEMORY_STRICTLY)).thenReturn(Collections.singletonList(connection));
        when(connectionManager.getConnections(DATABASE_NAME, "ds_1", 0, 1, ConnectionMode.MEMORY_STRICTLY)).thenReturn(Collections.singletonList(connectionOfDs1));
        try (MockedConstruction<SQLRouteEngine> ignored = mockRouteContext(new RouteContext())) {
            databaseLockBackendHandler.execute();
            verify(connectionManager).releaseTableLocksOrThrow();
            verify(statement).execute("LOCK TABLES t_order READ");
            verify(statementOfDs1).execute("LOCK TABLES t_order READ");
            assertTrue(transactionStatus.isTableLocked());
        }
    }
    
    @Test
    void assertExecuteWithUnroutedMixedCaseTable() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("MyTable")), Collections.singletonList("READ")));
        Connection connectionOfDs1 = mock(Connection.class);
        Statement statementOfDs1 = mock(Statement.class);
        when(connectionOfDs1.createStatement()).thenReturn(statementOfDs1);
        when(connectionManager.getConnections(DATABASE_NAME, "ds_0", 0, 1, ConnectionMode.MEMORY_STRICTLY)).thenReturn(Collections.singletonList(connection));
        when(connectionManager.getConnections(DATABASE_NAME, "ds_1", 0, 1, ConnectionMode.MEMORY_STRICTLY)).thenReturn(Collections.singletonList(connectionOfDs1));
        try (MockedConstruction<SQLRouteEngine> ignored = mockRouteContext(new RouteContext())) {
            databaseLockBackendHandler.execute();
            verify(statement).execute("LOCK TABLES MyTable READ");
            verify(statementOfDs1).execute("LOCK TABLES MyTable READ");
        }
    }
    
    @Test
    void assertExecuteWithException() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("READ")));
        SQLException expected = new SQLException("");
        doThrow(expected).when(statement).execute("LOCK TABLES t_order READ");
        try (MockedConstruction<SQLRouteEngine> ignored = mockRouteContext(new RouteContext())) {
            SQLException actual = assertThrows(SQLException.class, () -> databaseLockBackendHandler.execute());
            assertThat(actual, sameInstance(expected));
            verify(connectionManager).releaseTableLocksOrThrow();
            verify(connectionManager).releaseTableLocks();
            assertFalse(transactionStatus.isTableLocked());
        }
    }
    
    @Test
    void assertExecuteWithPreviousUnlockFailure() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("READ")));
        SQLException expected = new SQLException("");
        doThrow(expected).when(connectionManager).releaseTableLocksOrThrow();
        SQLException actual = assertThrows(SQLException.class, () -> databaseLockBackendHandler.execute());
        assertThat(actual, sameInstance(expected));
        verify(statement, never()).execute(any());
        assertFalse(transactionStatus.isTableLocked());
    }
    
    @Test
    void assertExecuteWithActiveTransaction() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("READ")));
        transactionStatus.setInTransaction(true);
        RouteContext routeContext = new RouteContext();
        routeContext.getRouteUnits().add(new RouteUnit(new RouteMapper(DATA_SOURCE_NAME, DATA_SOURCE_NAME), Collections.singleton(new RouteMapper("t_order", "t_order_0"))));
        try (
                MockedConstruction<SQLRouteEngine> ignored = mockRouteContext(routeContext);
                MockedConstruction<ProxyBackendTransactionManager> transactionManager = mockConstruction(ProxyBackendTransactionManager.class)) {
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
        RouteContext routeContext = new RouteContext();
        routeContext.getRouteUnits().add(new RouteUnit(new RouteMapper(DATA_SOURCE_NAME, DATA_SOURCE_NAME), Collections.singleton(new RouteMapper("t_order", "t_order_0"))));
        try (MockedConstruction<SQLRouteEngine> ignored = mockRouteContext(routeContext)) {
            databaseLockBackendHandler.execute();
            verify(connectionManager).handleAutoCommit();
            verify(statement).execute("LOCK TABLES t_order_0 READ");
        }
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
        verify(statement, never()).execute(any());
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
            verify(statement, never()).execute(any());
        }
    }
    
    @Test
    void assertExecuteWithTableOwnerOfCurrentDatabase() throws SQLException {
        SimpleTableSegment table = createTableSegment("t_order");
        table.setOwner(new OwnerSegment(0, 0, new IdentifierValue(DATABASE_NAME)));
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(table), Collections.singletonList("READ")));
        RouteContext routeContext = new RouteContext();
        routeContext.getRouteUnits().add(new RouteUnit(new RouteMapper(DATA_SOURCE_NAME, DATA_SOURCE_NAME), Collections.singleton(new RouteMapper("t_order", "t_order_0"))));
        try (MockedConstruction<SQLRouteEngine> ignored = mockRouteContext(routeContext)) {
            ResponseHeader actual = databaseLockBackendHandler.execute();
            assertThat(actual, isA(UpdateResponseHeader.class));
            verify(statement).execute("LOCK TABLES t_order_0 READ");
        }
    }
    
    @Test
    void assertExecuteWithTableOwnerOfOtherDatabase() throws SQLException {
        SimpleTableSegment table = createTableSegment("t_order");
        table.setOwner(new OwnerSegment(0, 0, new IdentifierValue("other_db")));
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(table), Collections.singletonList("READ")));
        assertThrows(UnsupportedSQLOperationException.class, () -> databaseLockBackendHandler.execute());
        verify(connectionManager, never()).releaseTableLocksOrThrow();
        verify(statement, never()).execute(any());
        assertFalse(transactionStatus.isTableLocked());
    }
    
    @Test
    void assertExecuteWithUnsupportedStorageType() throws SQLException {
        mockLockStatement(new LockStatement(databaseType, Collections.singletonList(createTableSegment("t_order")), Collections.singletonList("READ")));
        StorageUnit dorisStorageUnit = mock(StorageUnit.class);
        when(dorisStorageUnit.getStorageType()).thenReturn(TypedSPILoader.getService(DatabaseType.class, "Doris"));
        when(database.getResourceMetaData().getStorageUnits()).thenReturn(Collections.singletonMap(DATA_SOURCE_NAME, dorisStorageUnit));
        RouteContext routeContext = new RouteContext();
        routeContext.getRouteUnits().add(new RouteUnit(new RouteMapper(DATA_SOURCE_NAME, DATA_SOURCE_NAME), Collections.singleton(new RouteMapper("t_order", "t_order_0"))));
        try (MockedConstruction<SQLRouteEngine> ignored = mockRouteContext(routeContext)) {
            assertThrows(UnsupportedSQLOperationException.class, () -> databaseLockBackendHandler.execute());
            verify(statement, never()).execute(any());
            assertFalse(transactionStatus.isTableLocked());
        }
    }
}
