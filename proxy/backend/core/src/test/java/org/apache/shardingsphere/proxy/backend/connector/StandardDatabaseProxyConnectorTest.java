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

import lombok.SneakyThrows;
import org.apache.shardingsphere.database.connector.core.metadata.database.metadata.DialectDatabaseMetaData;
import org.apache.shardingsphere.database.connector.core.metadata.database.metadata.option.transaction.DDLCommitPolicy;
import org.apache.shardingsphere.database.connector.core.metadata.database.metadata.option.transaction.DialectTransactionOption;
import org.apache.shardingsphere.database.connector.core.spi.DatabaseTypedSPILoader;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.connector.core.type.DatabaseTypeRegistry;
import org.apache.shardingsphere.driver.jdbc.core.resultset.ShardingSphereResultSetMetaData;
import org.apache.shardingsphere.infra.binder.context.segment.insert.keygen.GeneratedKeyContext;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.Projection;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.ProjectionsContext;
import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.CommonSQLStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.ddl.CursorHeldSQLStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.ddl.CursorStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.InsertStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.SelectStatementContext;
import org.apache.shardingsphere.infra.config.props.ConfigurationProperties;
import org.apache.shardingsphere.infra.connection.kernel.KernelProcessor;
import org.apache.shardingsphere.infra.datanode.DataNode;
import org.apache.shardingsphere.infra.exception.generic.UnsupportedSQLOperationException;
import org.apache.shardingsphere.infra.exception.kernel.metadata.resource.storageunit.EmptyStorageUnitException;
import org.apache.shardingsphere.infra.exception.kernel.metadata.rule.EmptyRuleException;
import org.apache.shardingsphere.infra.executor.sql.context.ExecutionContext;
import org.apache.shardingsphere.infra.executor.sql.context.ExecutionUnit;
import org.apache.shardingsphere.infra.executor.sql.context.SQLUnit;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.ConnectionMode;
import org.apache.shardingsphere.infra.executor.sql.execute.result.ExecuteResult;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.QueryResult;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.QueryResultMetaData;
import org.apache.shardingsphere.infra.executor.sql.execute.result.update.UpdateResult;
import org.apache.shardingsphere.infra.executor.sql.prepare.driver.jdbc.JDBCDriverType;
import org.apache.shardingsphere.infra.hint.HintValueContext;
import org.apache.shardingsphere.infra.merge.MergeEngine;
import org.apache.shardingsphere.infra.merge.result.MergedResult;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.resource.ResourceMetaData;
import org.apache.shardingsphere.infra.metadata.database.resource.unit.StorageUnit;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.metadata.database.schema.util.SystemSchemaUtils;
import org.apache.shardingsphere.infra.metadata.statistics.ShardingSphereStatistics;
import org.apache.shardingsphere.infra.metadata.statistics.builder.ShardingSphereStatisticsFactory;
import org.apache.shardingsphere.infra.route.context.RouteContext;
import org.apache.shardingsphere.infra.route.context.RouteMapper;
import org.apache.shardingsphere.infra.route.context.RouteUnit;
import org.apache.shardingsphere.infra.rule.attribute.datanode.DataNodeRuleAttribute;
import org.apache.shardingsphere.infra.rule.attribute.datanode.MutableDataNodeRuleAttribute;
import org.apache.shardingsphere.infra.session.connection.ConnectionContext;
import org.apache.shardingsphere.infra.session.connection.cursor.CursorConnectionContext;
import org.apache.shardingsphere.infra.session.query.QueryContext;
import org.apache.shardingsphere.infra.spi.ShardingSphereServiceLoader;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.mode.manager.ContextManager;
import org.apache.shardingsphere.mode.metadata.MetaDataContexts;
import org.apache.shardingsphere.mode.metadata.refresher.federation.FederationMetaDataRefreshEngine;
import org.apache.shardingsphere.mode.metadata.refresher.pushdown.PushDownMetaDataRefreshEngine;
import org.apache.shardingsphere.parser.config.SQLParserRuleConfiguration;
import org.apache.shardingsphere.parser.rule.SQLParserRule;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.executor.callback.ProxyJDBCExecutorCallback;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.fixture.QueryHeaderBuilderFixture;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.statement.JDBCBackendStatement;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.transaction.ProxyBackendTransactionManager;
import org.apache.shardingsphere.proxy.backend.context.BackendExecutorContext;
import org.apache.shardingsphere.proxy.backend.context.ProxyContext;
import org.apache.shardingsphere.proxy.backend.response.data.QueryResponseCell;
import org.apache.shardingsphere.proxy.backend.response.header.ResponseHeader;
import org.apache.shardingsphere.proxy.backend.response.header.query.QueryHeader;
import org.apache.shardingsphere.proxy.backend.response.header.query.QueryHeaderBuilder;
import org.apache.shardingsphere.proxy.backend.response.header.query.QueryResponseHeader;
import org.apache.shardingsphere.proxy.backend.response.header.update.UpdateResponseHeader;
import org.apache.shardingsphere.sharding.rule.ShardingRule;
import org.apache.shardingsphere.sql.parser.engine.api.CacheOption;
import org.apache.shardingsphere.sql.parser.statement.core.segment.ddl.constraint.ConstraintDefinitionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.ddl.constraint.alter.AddConstraintDefinitionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.ddl.cursor.CursorNameSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.ddl.table.SetSchemaDefinitionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.bound.TableSegmentBoundInfo;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.TableNameSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dal.AnalyzeTableStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.ddl.CloseStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.ddl.CursorStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.ddl.table.AlterTableStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.ddl.table.CreateTableStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.ddl.table.DropTableStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.InsertStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.apache.shardingsphere.sqlfederation.engine.SQLFederationEngine;
import org.apache.shardingsphere.sqlfederation.rule.SQLFederationRule;
import org.apache.shardingsphere.test.infra.framework.extension.mock.AutoMockExtension;
import org.apache.shardingsphere.test.infra.framework.extension.mock.StaticMockSettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.mockito.internal.configuration.plugins.Plugins;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigInteger;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(AutoMockExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@StaticMockSettings({ProxyContext.class, SystemSchemaUtils.class})
class StandardDatabaseProxyConnectorTest {
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "FIXTURE");
    
    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ProxyDatabaseConnectionManager databaseConnectionManager;
    
    @Mock
    private Statement statement;
    
    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ResultSet resultSet;
    
    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private SQLFederationRule sqlFederationRule;
    
    @BeforeEach
    void setUp() {
        when(databaseConnectionManager.getConnectionSession().getCurrentDatabaseName()).thenReturn("foo_db");
        when(databaseConnectionManager.getConnectionSession().getUsedDatabaseName()).thenReturn("foo_db");
        ContextManager contextManager = mockContextManager();
        when(ProxyContext.getInstance().getContextManager()).thenReturn(contextManager);
        BackendExecutorContext.getInstance().init();
    }
    
    @AfterEach
    void tearDown() {
        BackendExecutorContext.getInstance().shutdown();
    }
    
    private ContextManager mockContextManager() {
        RuleMetaData globalRuleMetaData = new RuleMetaData(Arrays.asList(new SQLParserRule(new SQLParserRuleConfiguration(mock(CacheOption.class), mock(CacheOption.class))), sqlFederationRule));
        ShardingSphereDatabase database = mockDatabase();
        ShardingSphereMetaData metaData = new ShardingSphereMetaData(Collections.singleton(database), mock(ResourceMetaData.class), globalRuleMetaData, new ConfigurationProperties(new Properties()));
        MetaDataContexts metaDataContexts = new MetaDataContexts(metaData, ShardingSphereStatisticsFactory.create(metaData, new ShardingSphereStatistics()));
        ContextManager result = mock(ContextManager.class, RETURNS_DEEP_STUBS);
        when(result.getMetaDataContexts()).thenReturn(metaDataContexts);
        when(result.getDatabase("foo_db")).thenReturn(database);
        return result;
    }
    
    private ShardingSphereDatabase mockDatabase() {
        ShardingSphereDatabase result = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        when(result.getName()).thenReturn("foo_db");
        when(result.containsDataSource()).thenReturn(true);
        when(result.isComplete()).thenReturn(true);
        when(result.getProtocolType()).thenReturn(databaseType);
        when(result.getRuleMetaData().getRules()).thenReturn(Collections.singleton(mock(ShardingRule.class)));
        when(result.getRuleMetaData().getAttributes(DataNodeRuleAttribute.class)).thenReturn(Collections.emptyList());
        return result;
    }
    
    @Test
    void assertExecuteWithFederationMetaDataRefresh() throws SQLException {
        SQLStatementContext sqlStatementContext = createSQLStatementContext(new SQLStatement(databaseType));
        QueryContext queryContext = createQueryContext(sqlStatementContext, mockDatabase());
        ProxySQLExecutor proxySQLExecutor = mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS);
        when(proxySQLExecutor.getSqlFederationEngine().isSQLFederationEnabled()).thenReturn(true);
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, queryContext);
        setField(engine, "proxySQLExecutor", proxySQLExecutor);
        try (
                MockedConstruction<FederationMetaDataRefreshEngine> mockedConstruction = mockConstruction(FederationMetaDataRefreshEngine.class,
                        (mock, context) -> when(mock.isNeedRefresh()).thenReturn(true))) {
            assertThat(engine.execute(), isA(UpdateResponseHeader.class));
            FederationMetaDataRefreshEngine federationMetaDataRefreshEngine = mockedConstruction.constructed().iterator().next();
            verify(federationMetaDataRefreshEngine).refresh(any(), any(ShardingSphereDatabase.class));
        }
    }
    
    @Test
    void assertExecuteWithImplicitCommitTransaction() throws SQLException {
        when(databaseConnectionManager.getConnectionSession().isAutoCommit()).thenReturn(true);
        when(databaseConnectionManager.getConnectionSession().getConnectionContext().getTransactionContext().getTransactionType()).thenReturn(Optional.of("XA"));
        SQLStatementContext sqlStatementContext = createSQLStatementContext(InsertStatement.builder().databaseType(databaseType).build());
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(sqlStatementContext, mockDatabase()));
        ProxySQLExecutor proxySQLExecutor = mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS);
        setField(engine, "proxySQLExecutor", proxySQLExecutor);
        ExecutionContext executionContext = mock(ExecutionContext.class, RETURNS_DEEP_STUBS);
        when(executionContext.getExecutionUnits()).thenReturn(Arrays.asList(mock(ExecutionUnit.class), mock(ExecutionUnit.class)));
        when(executionContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        when(proxySQLExecutor.execute(executionContext)).thenReturn(Collections.singletonList(new UpdateResult(1, 0L)));
        try (
                MockedConstruction<KernelProcessor> mockedKernelProcessor = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class))).thenReturn(executionContext));
                MockedConstruction<DatabaseTypeRegistry> mockedDatabaseTypeRegistry = mockConstruction(DatabaseTypeRegistry.class,
                        (mock, context) -> when(mock.getDialectDatabaseMetaData()).thenReturn(mock(DialectDatabaseMetaData.class)));
                MockedConstruction<ProxyBackendTransactionManager> mockedTransactionManager = mockConstruction(ProxyBackendTransactionManager.class);
                MockedStatic<ShardingSphereServiceLoader> serviceLoader = mockStatic(ShardingSphereServiceLoader.class)) {
            serviceLoader.when(() -> ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class)).thenReturn(Collections.emptyList());
            assertThat(engine.execute(), isA(UpdateResponseHeader.class));
            assertThat(mockedKernelProcessor.constructed().size(), is(1));
            assertThat(mockedDatabaseTypeRegistry.constructed().size(), is(1));
            ProxyBackendTransactionManager transactionManager = mockedTransactionManager.constructed().iterator().next();
            verify(transactionManager).begin();
            verify(transactionManager).commit();
        }
    }
    
    @Test
    void assertExecuteWithImplicitCommitTransactionAndException() throws SQLException {
        when(databaseConnectionManager.getConnectionSession().isAutoCommit()).thenReturn(true);
        when(databaseConnectionManager.getConnectionSession().getConnectionContext().getTransactionContext().getTransactionType()).thenReturn(Optional.of("XA"));
        SQLStatementContext sqlStatementContext = createSQLStatementContext(InsertStatement.builder().databaseType(databaseType).build());
        ProxySQLExecutor proxySQLExecutor = mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS);
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(sqlStatementContext, mockDatabase()));
        setField(engine, "proxySQLExecutor", proxySQLExecutor);
        ExecutionContext executionContext = mock(ExecutionContext.class, RETURNS_DEEP_STUBS);
        when(executionContext.getExecutionUnits()).thenReturn(Arrays.asList(mock(ExecutionUnit.class), mock(ExecutionUnit.class)));
        when(executionContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        when(proxySQLExecutor.execute(executionContext)).thenThrow(RuntimeException.class);
        try (
                MockedConstruction<KernelProcessor> mockedKernelProcessor = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class))).thenReturn(executionContext));
                MockedConstruction<DatabaseTypeRegistry> ignoredDatabaseTypeRegistry = mockConstruction(DatabaseTypeRegistry.class,
                        (mock, context) -> when(mock.getDialectDatabaseMetaData()).thenReturn(mock(DialectDatabaseMetaData.class)));
                MockedConstruction<ProxyBackendTransactionManager> mockedTransactionManager = mockConstruction(ProxyBackendTransactionManager.class);
                MockedStatic<ShardingSphereServiceLoader> serviceLoader = mockStatic(ShardingSphereServiceLoader.class)) {
            serviceLoader.when(() -> ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class)).thenReturn(Collections.emptyList());
            assertThrows(SQLException.class, engine::execute);
            assertThat(mockedKernelProcessor.constructed().size(), is(1));
            ProxyBackendTransactionManager transactionManager = mockedTransactionManager.constructed().iterator().next();
            verify(transactionManager).begin();
            verify(transactionManager).rollback();
        }
    }
    
    @Test
    void assertExecuteWithUpdateResultAndAccumulate() throws SQLException {
        InsertStatementContext sqlStatementContext = mock(InsertStatementContext.class, RETURNS_DEEP_STUBS);
        InsertStatement insertStatement = InsertStatement.builder().databaseType(databaseType).build();
        when(sqlStatementContext.getSqlStatement()).thenReturn(insertStatement);
        when(sqlStatementContext.getTablesContext().getDatabaseNames()).thenReturn(Collections.emptyList());
        when(sqlStatementContext.getTablesContext().getSchemaNames()).thenReturn(Collections.emptyList());
        when(sqlStatementContext.getTablesContext().getTableNames()).thenReturn(Collections.singleton("t_order"));
        GeneratedKeyContext generatedKeyContext = new GeneratedKeyContext("order_id", true);
        generatedKeyContext.setSupportAutoIncrement(true);
        generatedKeyContext.getGeneratedValues().add(2L);
        when(sqlStatementContext.getGeneratedKeyContext()).thenReturn(Optional.of(generatedKeyContext));
        DataNodeRuleAttribute dataNodeRuleAttribute = mock(DataNodeRuleAttribute.class);
        when(dataNodeRuleAttribute.isNeedAccumulate(any(Collection.class))).thenReturn(true);
        ShardingSphereDatabase database = mockDatabase();
        when(database.getRuleMetaData().getAttributes(DataNodeRuleAttribute.class)).thenReturn(Collections.singleton(dataNodeRuleAttribute));
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(sqlStatementContext, database));
        setField(engine, "proxySQLExecutor", mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS));
        ExecutionContext executionContext = mock(ExecutionContext.class, RETURNS_DEEP_STUBS);
        when(executionContext.getExecutionUnits()).thenReturn(Collections.singletonList(mock(ExecutionUnit.class)));
        when(executionContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        when(executionContext.getRouteContext().getRouteUnits()).thenReturn(Collections.emptyList());
        AdvancedProxySQLExecutor advancedProxySQLExecutor = mock(AdvancedProxySQLExecutor.class);
        when(advancedProxySQLExecutor.execute(any(ExecutionContext.class), any(ContextManager.class), any(ShardingSphereDatabase.class), any(DatabaseProxyConnector.class)))
                .thenReturn(Arrays.asList(new UpdateResult(1, 4L), new UpdateResult(2, 5L)));
        try (
                MockedConstruction<KernelProcessor> mockedKernelProcessor = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class))).thenReturn(executionContext));
                MockedConstruction<DatabaseTypeRegistry> mockedDatabaseTypeRegistry = mockConstruction(DatabaseTypeRegistry.class,
                        (mock, context) -> when(mock.getDialectDatabaseMetaData()).thenReturn(mock(DialectDatabaseMetaData.class)));
                MockedConstruction<PushDownMetaDataRefreshEngine> mockedPushDownMetaDataRefreshEngine = mockConstruction(PushDownMetaDataRefreshEngine.class,
                        (mock, context) -> when(mock.isNeedRefresh()).thenReturn(true));
                MockedStatic<ShardingSphereServiceLoader> serviceLoader = mockStatic(ShardingSphereServiceLoader.class)) {
            serviceLoader.when(() -> ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class)).thenReturn(Collections.singleton(advancedProxySQLExecutor));
            UpdateResponseHeader actual = (UpdateResponseHeader) engine.execute();
            assertThat(actual.getUpdateCount(), is(3L));
            assertThat(actual.getLastInsertId(), is(2L));
            assertThat(mockedKernelProcessor.constructed().size(), is(1));
            assertThat(mockedDatabaseTypeRegistry.constructed().size(), is(1));
            PushDownMetaDataRefreshEngine pushDownMetaDataRefreshEngine = mockedPushDownMetaDataRefreshEngine.constructed().iterator().next();
            verify(pushDownMetaDataRefreshEngine).refresh(any(), eq(database), any(ConfigurationProperties.class), any(Collection.class));
        }
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("getGeneratedKeyExecutions")
    void assertExecuteWithGeneratedKeys(final String scenario, final DatabaseType protocolType, final List<ExecuteResult> updateResults, final Collection<Comparable<?>> generatedValues,
                                        final boolean supportAutoIncrement, final boolean generated, final boolean accumulate, final long expected) throws SQLException {
        InsertStatementContext sqlStatementContext = mock(InsertStatementContext.class, RETURNS_DEEP_STUBS);
        when(sqlStatementContext.getSqlStatement()).thenReturn(InsertStatement.builder().databaseType(databaseType).build());
        when(sqlStatementContext.getTablesContext().getDatabaseNames()).thenReturn(Collections.emptyList());
        GeneratedKeyContext generatedKeyContext = new GeneratedKeyContext("order_id", generated);
        generatedKeyContext.setSupportAutoIncrement(supportAutoIncrement);
        generatedKeyContext.getGeneratedValues().addAll(generatedValues);
        when(sqlStatementContext.getGeneratedKeyContext()).thenReturn(Optional.of(generatedKeyContext));
        ShardingSphereDatabase database = mockDatabase();
        when(database.getProtocolType()).thenReturn(protocolType);
        DataNodeRuleAttribute dataNodeRuleAttribute = mock(DataNodeRuleAttribute.class);
        when(dataNodeRuleAttribute.isNeedAccumulate(any(Collection.class))).thenReturn(accumulate);
        when(database.getRuleMetaData().getAttributes(DataNodeRuleAttribute.class)).thenReturn(Collections.singleton(dataNodeRuleAttribute));
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(sqlStatementContext, database));
        ProxySQLExecutor proxySQLExecutor = mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS);
        setField(engine, "proxySQLExecutor", proxySQLExecutor);
        ExecutionContext executionContext = mock(ExecutionContext.class, RETURNS_DEEP_STUBS);
        when(executionContext.getExecutionUnits()).thenReturn(Collections.singletonList(mock(ExecutionUnit.class)));
        when(executionContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        when(proxySQLExecutor.execute(executionContext)).thenReturn(updateResults);
        try (
                MockedConstruction<KernelProcessor> ignoredKernelProcessor = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class))).thenReturn(executionContext));
                MockedConstruction<DatabaseTypeRegistry> ignoredDatabaseTypeRegistry = mockConstruction(DatabaseTypeRegistry.class,
                        (mock, context) -> when(mock.getDialectDatabaseMetaData()).thenReturn(mock(DialectDatabaseMetaData.class)));
                MockedStatic<ShardingSphereServiceLoader> serviceLoader = mockStatic(ShardingSphereServiceLoader.class)) {
            serviceLoader.when(() -> ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class)).thenReturn(Collections.emptyList());
            UpdateResponseHeader actual = (UpdateResponseHeader) engine.execute();
            assertThat(actual.getLastInsertId(), is(expected));
            assertThat(actual.getUpdateCount(), is(accumulate ? 3L : 1L));
        }
    }
    
    private static Stream<Arguments> getGeneratedKeyExecutions() {
        DatabaseType mysql = TypedSPILoader.getService(DatabaseType.class, "MySQL");
        DatabaseType mysqlTrunk = mock(DatabaseType.class);
        when(mysqlTrunk.getTrunkDatabaseType()).thenReturn(Optional.of(mysql));
        BigInteger high = new BigInteger("9223372036854775808");
        BigInteger maximum = new BigInteger("18446744073709551615");
        return Stream.of(
                Arguments.of("ordinary physical minimum", mysql, Arrays.asList(new UpdateResult(1, Long.MAX_VALUE), new UpdateResult(2, 7L)), Collections.emptyList(), true, true, false, 7L),
                Arguments.of("unsigned physical minimum and accumulation", mysql, Arrays.asList(new UpdateResult(1, maximum), new UpdateResult(2, high)),
                        Collections.emptyList(), true, true, true, Long.MIN_VALUE),
                Arguments.of("unsigned physical maximum", mysql, Arrays.asList(new UpdateResult(1, maximum), new UpdateResult(2, 0L)), Collections.emptyList(), true, true, false, -1L),
                Arguments.of("signed negative physical key ignored", mysql, Arrays.asList(new UpdateResult(1, -1L), new UpdateResult(2, 7L)), Collections.emptyList(), true, true, false, 7L),
                Arguments.of("logical unsigned minimum", mysql, Arrays.asList(new UpdateResult(1, 0L), new UpdateResult(2, 0L)), Arrays.asList(maximum, high), true, true, true, Long.MIN_VALUE),
                Arguments.of("physical long before logical unsigned keys", mysql, Arrays.asList(new UpdateResult(1, Long.MAX_VALUE), new UpdateResult(2, 0L)),
                        Arrays.asList(maximum, high), true, true, false, Long.MAX_VALUE),
                Arguments.of("logical long before physical unsigned keys", mysql, Arrays.asList(new UpdateResult(1, maximum), new UpdateResult(2, high)),
                        Collections.singletonList(4L), true, true, false, 4L),
                Arguments.of("auto increment unsupported", mysql, Arrays.asList(new UpdateResult(1, 7L), new UpdateResult(2, 9L)), Collections.singletonList(5L), false, true, false, 7L),
                Arguments.of("explicit value", mysql, Arrays.asList(new UpdateResult(1, 7L), new UpdateResult(2, 9L)), Collections.singletonList(5L), true, false, false, 7L),
                Arguments.of("logical nonnumbers and signed values", mysql, Arrays.asList(new UpdateResult(1, 7L), new UpdateResult(2, 9L)), Arrays.asList("foo_key", -3L, 0L), true, true, false, -3L),
                Arguments.of("logical signed BigInteger", mysql, Arrays.asList(new UpdateResult(1, 7L), new UpdateResult(2, 9L)),
                        Collections.singletonList(new BigInteger("-3")), true, true, false, -3L),
                Arguments.of("logical zero", mysql, Arrays.asList(new UpdateResult(1, 7L), new UpdateResult(2, 9L)), Collections.singletonList(0L), true, true, false, 0L),
                Arguments.of("empty candidates", mysql, Arrays.asList(new UpdateResult(1, 0L), new UpdateResult(2, 0L)), Collections.emptyList(), true, true, false, 0L),
                Arguments.of("MySQL trunk", mysqlTrunk, Arrays.asList(new UpdateResult(1, maximum), new UpdateResult(2, high)), Collections.emptyList(), true, true, false, Long.MIN_VALUE),
                Arguments.of("other protocol retains existing selection", TypedSPILoader.getService(DatabaseType.class, "FIXTURE"),
                        Arrays.asList(new UpdateResult(1, 7L), new UpdateResult(2, 9L)), Collections.singletonList(maximum), true, true, false, -1L));
    }
    
    @Test
    void assertExecuteWithGeneratedKeyOutsideUnsignedRange() throws SQLException {
        InsertStatementContext sqlStatementContext = mock(InsertStatementContext.class, RETURNS_DEEP_STUBS);
        when(sqlStatementContext.getSqlStatement()).thenReturn(InsertStatement.builder().databaseType(databaseType).build());
        when(sqlStatementContext.getTablesContext().getDatabaseNames()).thenReturn(Collections.emptyList());
        GeneratedKeyContext generatedKeyContext = new GeneratedKeyContext("order_id", true);
        generatedKeyContext.setSupportAutoIncrement(true);
        generatedKeyContext.getGeneratedValues().add(new BigInteger("18446744073709551617"));
        when(sqlStatementContext.getGeneratedKeyContext()).thenReturn(Optional.of(generatedKeyContext));
        ShardingSphereDatabase database = mockDatabase();
        when(database.getProtocolType()).thenReturn(TypedSPILoader.getService(DatabaseType.class, "MySQL"));
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(sqlStatementContext, database));
        ProxySQLExecutor proxySQLExecutor = mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS);
        setField(engine, "proxySQLExecutor", proxySQLExecutor);
        ExecutionContext executionContext = mock(ExecutionContext.class, RETURNS_DEEP_STUBS);
        when(executionContext.getExecutionUnits()).thenReturn(Collections.singletonList(mock(ExecutionUnit.class)));
        when(executionContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        when(proxySQLExecutor.execute(executionContext)).thenReturn(Collections.singletonList(new UpdateResult(1, 0L)));
        try (
                MockedConstruction<KernelProcessor> ignoredKernelProcessor = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class))).thenReturn(executionContext));
                MockedConstruction<DatabaseTypeRegistry> ignoredDatabaseTypeRegistry = mockConstruction(DatabaseTypeRegistry.class,
                        (mock, context) -> when(mock.getDialectDatabaseMetaData()).thenReturn(mock(DialectDatabaseMetaData.class)));
                MockedStatic<ShardingSphereServiceLoader> serviceLoader = mockStatic(ShardingSphereServiceLoader.class)) {
            serviceLoader.when(() -> ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class)).thenReturn(Collections.emptyList());
            assertThrows(ArithmeticException.class, engine::execute);
        }
    }
    
    @Test
    void assertExecuteDefersMetaDataRefreshForTransactionalDDLDialect() throws SQLException {
        IdentifierValue tableName = new IdentifierValue("\"MixedCase\"");
        SQLStatementContext sqlStatementContext = new CommonSQLStatementContext(AlterTableStatement.builder()
                .databaseType(TypedSPILoader.getService(DatabaseType.class, "PostgreSQL")).table(new SimpleTableSegment(new TableNameSegment(0, 0, tableName))).build());
        when(databaseConnectionManager.getConnectionSession().getTransactionStatus().isInTransaction()).thenReturn(true);
        when(databaseConnectionManager.getConnectionSession().getConnectionContext().getTransactionContext().getTransactionType()).thenReturn(Optional.of("LOCAL"));
        ShardingSphereDatabase database = mockDatabase();
        when(database.getAllSchemas()).thenReturn(Collections.emptyList());
        when(database.getIdentifierContext().normalizeProtocol(any(), any())).thenReturn("foo_schema");
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(sqlStatementContext, database));
        setField(engine, "proxySQLExecutor", mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS));
        ExecutionContext executionContext = mock(ExecutionContext.class, RETURNS_DEEP_STUBS);
        when(executionContext.getExecutionUnits()).thenReturn(Collections.singletonList(mock(ExecutionUnit.class)));
        when(executionContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        when(executionContext.getRouteContext().getRouteUnits())
                .thenReturn(Collections.singletonList(new RouteUnit(new RouteMapper("ds_0", "ds_0"), Collections.singletonList(new RouteMapper("MixedCase", "MixedCase")))));
        AdvancedProxySQLExecutor advancedProxySQLExecutor = mock(AdvancedProxySQLExecutor.class);
        when(advancedProxySQLExecutor.execute(any(ExecutionContext.class), any(ContextManager.class), any(ShardingSphereDatabase.class), any(DatabaseProxyConnector.class)))
                .thenReturn(Collections.singletonList(new UpdateResult(1, 0L)));
        DialectDatabaseMetaData dialectDatabaseMetaData = mock(DialectDatabaseMetaData.class);
        when(dialectDatabaseMetaData.getTransactionOption())
                .thenReturn(new DialectTransactionOption(false, DDLCommitPolicy.NO_ADDITIONAL_COMMIT, false, false, false, false, false, true, Collections.emptyList()));
        try (
                MockedConstruction<KernelProcessor> ignoredKernelProcessor = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class))).thenReturn(executionContext));
                MockedConstruction<DatabaseTypeRegistry> ignoredDatabaseTypeRegistry = mockConstruction(DatabaseTypeRegistry.class,
                        (mock, context) -> when(mock.getDialectDatabaseMetaData()).thenReturn(dialectDatabaseMetaData));
                MockedStatic<ShardingSphereServiceLoader> serviceLoader = mockStatic(ShardingSphereServiceLoader.class)) {
            serviceLoader.when(() -> ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class)).thenReturn(Collections.singleton(advancedProxySQLExecutor));
            engine.execute();
            verify(databaseConnectionManager.getDeferredMetaDataRefreshContext()).add("foo_db", "foo_schema", "ds_0", tableName);
        }
    }
    
    @Test
    void assertExecuteDoesNotDeferMetaDataRefreshForSetSchema() throws SQLException {
        IdentifierValue tableName = new IdentifierValue("foo");
        AlterTableStatement alterTableStatement = AlterTableStatement.builder().databaseType(TypedSPILoader.getService(DatabaseType.class, "PostgreSQL"))
                .table(new SimpleTableSegment(new TableNameSegment(0, 0, tableName))).setSchemaDefinition(new SetSchemaDefinitionSegment(16, 29)).build();
        SQLStatementContext sqlStatementContext = new CommonSQLStatementContext(alterTableStatement);
        when(databaseConnectionManager.getConnectionSession().getTransactionStatus().isInTransaction()).thenReturn(true);
        when(databaseConnectionManager.getConnectionSession().getConnectionContext().getTransactionContext().getTransactionType()).thenReturn(Optional.of("LOCAL"));
        ShardingSphereDatabase database = mockDatabase();
        when(database.getAllSchemas()).thenReturn(Collections.emptyList());
        when(database.getIdentifierContext().normalizeProtocol(any(), any())).thenReturn("foo_schema");
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(sqlStatementContext, database));
        ProxySQLExecutor proxySQLExecutor = mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS);
        setField(engine, "proxySQLExecutor", proxySQLExecutor);
        ExecutionContext executionContext = mock(ExecutionContext.class, RETURNS_DEEP_STUBS);
        when(executionContext.getExecutionUnits()).thenReturn(Collections.singletonList(mock(ExecutionUnit.class)));
        when(executionContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        when(executionContext.getRouteContext().getRouteUnits())
                .thenReturn(Collections.singletonList(new RouteUnit(new RouteMapper("ds_0", "ds_0"), Collections.singletonList(new RouteMapper("foo", "foo")))));
        AdvancedProxySQLExecutor advancedProxySQLExecutor = mock(AdvancedProxySQLExecutor.class);
        when(advancedProxySQLExecutor.execute(any(ExecutionContext.class), any(ContextManager.class), any(ShardingSphereDatabase.class), any(DatabaseProxyConnector.class)))
                .thenReturn(Collections.singletonList(new UpdateResult(1, 0L)));
        DialectDatabaseMetaData dialectDatabaseMetaData = mock(DialectDatabaseMetaData.class);
        when(dialectDatabaseMetaData.getTransactionOption())
                .thenReturn(new DialectTransactionOption(false, DDLCommitPolicy.NO_ADDITIONAL_COMMIT, false, false, false, false, false, true, Collections.emptyList()));
        try (
                MockedConstruction<KernelProcessor> ignoredKernelProcessor = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class))).thenReturn(executionContext));
                MockedConstruction<DatabaseTypeRegistry> ignoredDatabaseTypeRegistry = mockConstruction(DatabaseTypeRegistry.class,
                        (mock, context) -> when(mock.getDialectDatabaseMetaData()).thenReturn(dialectDatabaseMetaData));
                MockedStatic<ShardingSphereServiceLoader> serviceLoader = mockStatic(ShardingSphereServiceLoader.class)) {
            serviceLoader.when(() -> ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class)).thenReturn(Collections.singleton(advancedProxySQLExecutor));
            engine.execute();
            verify(proxySQLExecutor).checkExecutePrerequisites(sqlStatementContext, false);
            verify(databaseConnectionManager.getDeferredMetaDataRefreshContext(), never()).add(any(), any(), any(), any());
        }
    }
    
    @Test
    void assertExecuteDoesNotDeferMetaDataRefreshWhenProtocolDoesNotSupportTransactionalDDL() throws SQLException {
        IdentifierValue tableName = new IdentifierValue("foo");
        DatabaseType protocolType = TypedSPILoader.getService(DatabaseType.class, "MySQL");
        DatabaseType storageType = TypedSPILoader.getService(DatabaseType.class, "PostgreSQL");
        AlterTableStatement alterTableStatement = AlterTableStatement.builder().databaseType(protocolType).table(new SimpleTableSegment(new TableNameSegment(0, 0, tableName))).build();
        SQLStatementContext sqlStatementContext = new CommonSQLStatementContext(alterTableStatement);
        when(databaseConnectionManager.getConnectionSession().getTransactionStatus().isInTransaction()).thenReturn(true);
        when(databaseConnectionManager.getConnectionSession().getConnectionContext().getTransactionContext().getTransactionType()).thenReturn(Optional.of("LOCAL"));
        ShardingSphereDatabase database = mockDatabase();
        when(database.getAllSchemas()).thenReturn(Collections.emptyList());
        when(database.getIdentifierContext().normalizeProtocol(any(), any())).thenReturn("foo_schema");
        when(database.getResourceMetaData().getStorageUnits().get("ds_0").getStorageType()).thenReturn(storageType);
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(sqlStatementContext, database));
        ProxySQLExecutor proxySQLExecutor = mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS);
        setField(engine, "proxySQLExecutor", proxySQLExecutor);
        ExecutionContext executionContext = mock(ExecutionContext.class, RETURNS_DEEP_STUBS);
        when(executionContext.getExecutionUnits()).thenReturn(Collections.singletonList(mock(ExecutionUnit.class)));
        when(executionContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        when(executionContext.getRouteContext().getRouteUnits())
                .thenReturn(Collections.singletonList(new RouteUnit(new RouteMapper("ds_0", "ds_0"), Collections.singletonList(new RouteMapper("foo", "foo")))));
        AdvancedProxySQLExecutor advancedProxySQLExecutor = mock(AdvancedProxySQLExecutor.class);
        when(advancedProxySQLExecutor.execute(any(ExecutionContext.class), any(ContextManager.class), any(ShardingSphereDatabase.class), any(DatabaseProxyConnector.class)))
                .thenReturn(Collections.singletonList(new UpdateResult(1, 0L)));
        try (
                MockedConstruction<KernelProcessor> ignoredKernelProcessor = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class))).thenReturn(executionContext));
                MockedConstruction<DatabaseTypeRegistry> ignoredDatabaseTypeRegistry = mockConstruction(DatabaseTypeRegistry.class, (mock, context) -> {
                    DialectDatabaseMetaData dialectDatabaseMetaData = mock(DialectDatabaseMetaData.class);
                    boolean isTransactionalDDLStorage = storageType.equals(context.arguments().get(0));
                    when(dialectDatabaseMetaData.getTransactionOption()).thenReturn(
                            new DialectTransactionOption(false, DDLCommitPolicy.NO_ADDITIONAL_COMMIT, false, false, false, false, false, isTransactionalDDLStorage, Collections.emptyList()));
                    when(mock.getDialectDatabaseMetaData()).thenReturn(dialectDatabaseMetaData);
                });
                MockedStatic<ShardingSphereServiceLoader> serviceLoader = mockStatic(ShardingSphereServiceLoader.class)) {
            serviceLoader.when(() -> ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class)).thenReturn(Collections.singleton(advancedProxySQLExecutor));
            engine.execute();
            verify(proxySQLExecutor).checkExecutePrerequisites(sqlStatementContext, false);
            verify(databaseConnectionManager.getDeferredMetaDataRefreshContext(), never()).add(any(), any(), any(), any());
        }
    }
    
    @Test
    void assertExecuteDefersMetaDataRefreshUsingEachTableOwnRouteUnit() throws SQLException {
        IdentifierValue firstTable = new IdentifierValue("a");
        IdentifierValue secondTable = new IdentifierValue("b");
        DropTableStatement dropTableStatement = new DropTableStatement(TypedSPILoader.getService(DatabaseType.class, "PostgreSQL"),
                Arrays.asList(new SimpleTableSegment(new TableNameSegment(0, 0, firstTable)), new SimpleTableSegment(new TableNameSegment(0, 0, secondTable))), false, false);
        SQLStatementContext sqlStatementContext = new CommonSQLStatementContext(dropTableStatement);
        when(databaseConnectionManager.getConnectionSession().getTransactionStatus().isInTransaction()).thenReturn(true);
        when(databaseConnectionManager.getConnectionSession().getConnectionContext().getTransactionContext().getTransactionType()).thenReturn(Optional.of("LOCAL"));
        ShardingSphereDatabase database = mockDatabase();
        when(database.getAllSchemas()).thenReturn(Collections.emptyList());
        when(database.getIdentifierContext().normalizeProtocol(any(), any())).thenReturn("foo_schema");
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(sqlStatementContext, database));
        setField(engine, "proxySQLExecutor", mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS));
        ExecutionContext executionContext = mock(ExecutionContext.class, RETURNS_DEEP_STUBS);
        when(executionContext.getExecutionUnits()).thenReturn(Collections.singletonList(mock(ExecutionUnit.class)));
        when(executionContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        RouteUnit firstRouteUnit = new RouteUnit(new RouteMapper("ds_1", "ds_1"), Collections.singletonList(new RouteMapper("a", "a")));
        RouteUnit secondRouteUnit = new RouteUnit(new RouteMapper("ds_0", "ds_0"), Collections.singletonList(new RouteMapper("b", "b")));
        when(executionContext.getRouteContext().getRouteUnits()).thenReturn(Arrays.asList(firstRouteUnit, secondRouteUnit));
        AdvancedProxySQLExecutor advancedProxySQLExecutor = mock(AdvancedProxySQLExecutor.class);
        when(advancedProxySQLExecutor.execute(any(ExecutionContext.class), any(ContextManager.class), any(ShardingSphereDatabase.class), any(DatabaseProxyConnector.class)))
                .thenReturn(Collections.singletonList(new UpdateResult(1, 0L)));
        DialectDatabaseMetaData dialectDatabaseMetaData = mock(DialectDatabaseMetaData.class);
        when(dialectDatabaseMetaData.getTransactionOption())
                .thenReturn(new DialectTransactionOption(false, DDLCommitPolicy.NO_ADDITIONAL_COMMIT, false, false, false, false, false, true, Collections.emptyList()));
        try (
                MockedConstruction<KernelProcessor> ignoredKernelProcessor = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class))).thenReturn(executionContext));
                MockedConstruction<DatabaseTypeRegistry> ignoredDatabaseTypeRegistry = mockConstruction(DatabaseTypeRegistry.class,
                        (mock, context) -> when(mock.getDialectDatabaseMetaData()).thenReturn(dialectDatabaseMetaData));
                MockedStatic<ShardingSphereServiceLoader> serviceLoader = mockStatic(ShardingSphereServiceLoader.class)) {
            serviceLoader.when(() -> ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class)).thenReturn(Collections.singleton(advancedProxySQLExecutor));
            engine.execute();
            verify(databaseConnectionManager.getDeferredMetaDataRefreshContext()).add("foo_db", "foo_schema", "ds_1", firstTable);
            verify(databaseConnectionManager.getDeferredMetaDataRefreshContext()).add("foo_db", "foo_schema", "ds_0", secondTable);
        }
    }
    
    @Test
    void assertExecuteDoesNotDeferMetaDataRefreshForBaseTransaction() throws SQLException {
        IdentifierValue tableName = new IdentifierValue("\"MixedCase\"");
        SQLStatementContext sqlStatementContext = new CommonSQLStatementContext(AlterTableStatement.builder()
                .databaseType(TypedSPILoader.getService(DatabaseType.class, "PostgreSQL")).table(new SimpleTableSegment(new TableNameSegment(0, 0, tableName))).build());
        when(databaseConnectionManager.getConnectionSession().getTransactionStatus().isInTransaction()).thenReturn(true);
        when(databaseConnectionManager.getConnectionSession().getConnectionContext().getTransactionContext().getTransactionType()).thenReturn(Optional.of("BASE"));
        ShardingSphereDatabase database = mockDatabase();
        when(database.getAllSchemas()).thenReturn(Collections.emptyList());
        when(database.getIdentifierContext().normalizeProtocol(any(), any())).thenReturn("foo_schema");
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(sqlStatementContext, database));
        setField(engine, "proxySQLExecutor", mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS));
        ExecutionContext executionContext = mock(ExecutionContext.class, RETURNS_DEEP_STUBS);
        when(executionContext.getExecutionUnits()).thenReturn(Collections.singletonList(mock(ExecutionUnit.class)));
        when(executionContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        when(executionContext.getRouteContext().getRouteUnits())
                .thenReturn(Collections.singletonList(new RouteUnit(new RouteMapper("ds_0", "ds_0"), Collections.singletonList(new RouteMapper("MixedCase", "MixedCase")))));
        AdvancedProxySQLExecutor advancedProxySQLExecutor = mock(AdvancedProxySQLExecutor.class);
        when(advancedProxySQLExecutor.execute(any(ExecutionContext.class), any(ContextManager.class), any(ShardingSphereDatabase.class), any(DatabaseProxyConnector.class)))
                .thenReturn(Collections.singletonList(new UpdateResult(1, 0L)));
        DialectDatabaseMetaData dialectDatabaseMetaData = mock(DialectDatabaseMetaData.class);
        when(dialectDatabaseMetaData.getTransactionOption())
                .thenReturn(new DialectTransactionOption(false, DDLCommitPolicy.NO_ADDITIONAL_COMMIT, false, false, false, false, false, true, Collections.emptyList()));
        try (
                MockedConstruction<KernelProcessor> ignoredKernelProcessor = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class))).thenReturn(executionContext));
                MockedConstruction<DatabaseTypeRegistry> ignoredDatabaseTypeRegistry = mockConstruction(DatabaseTypeRegistry.class,
                        (mock, context) -> when(mock.getDialectDatabaseMetaData()).thenReturn(dialectDatabaseMetaData));
                MockedConstruction<PushDownMetaDataRefreshEngine> mockedPushDownMetaDataRefreshEngine = mockConstruction(PushDownMetaDataRefreshEngine.class,
                        (mock, context) -> when(mock.isNeedRefresh()).thenReturn(true));
                MockedStatic<ShardingSphereServiceLoader> serviceLoader = mockStatic(ShardingSphereServiceLoader.class)) {
            serviceLoader.when(() -> ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class)).thenReturn(Collections.singleton(advancedProxySQLExecutor));
            engine.execute();
            verify(databaseConnectionManager.getDeferredMetaDataRefreshContext(), never()).add(any(), any(), any(), any());
            PushDownMetaDataRefreshEngine pushDownMetaDataRefreshEngine = mockedPushDownMetaDataRefreshEngine.constructed().iterator().next();
            verify(pushDownMetaDataRefreshEngine).refresh(any(), eq(database), any(ConfigurationProperties.class), any(Collection.class));
        }
    }
    
    @Test
    void assertExecuteDefersMetaDataRefreshUsingEachTableOwnSchema() throws SQLException {
        IdentifierValue firstTable = new IdentifierValue("a");
        IdentifierValue secondTable = new IdentifierValue("b");
        TableNameSegment firstTableNameSegment = new TableNameSegment(0, 0, firstTable);
        firstTableNameSegment.setTableBoundInfo(new TableSegmentBoundInfo(null, new IdentifierValue("schema_a")));
        TableNameSegment secondTableNameSegment = new TableNameSegment(0, 0, secondTable);
        secondTableNameSegment.setTableBoundInfo(new TableSegmentBoundInfo(null, new IdentifierValue("schema_b")));
        DropTableStatement dropTableStatement = new DropTableStatement(TypedSPILoader.getService(DatabaseType.class, "PostgreSQL"),
                Arrays.asList(new SimpleTableSegment(firstTableNameSegment), new SimpleTableSegment(secondTableNameSegment)), false, false);
        SQLStatementContext sqlStatementContext = new CommonSQLStatementContext(dropTableStatement);
        when(databaseConnectionManager.getConnectionSession().getTransactionStatus().isInTransaction()).thenReturn(true);
        when(databaseConnectionManager.getConnectionSession().getConnectionContext().getTransactionContext().getTransactionType()).thenReturn(Optional.of("LOCAL"));
        ShardingSphereDatabase database = mockDatabase();
        when(database.getAllSchemas()).thenReturn(Collections.emptyList());
        when(database.getIdentifierContext().normalizeProtocol(any(), eq(new IdentifierValue("schema_a")))).thenReturn("schema_a");
        when(database.getIdentifierContext().normalizeProtocol(any(), eq(new IdentifierValue("schema_b")))).thenReturn("schema_b");
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(sqlStatementContext, database));
        setField(engine, "proxySQLExecutor", mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS));
        ExecutionContext executionContext = mock(ExecutionContext.class, RETURNS_DEEP_STUBS);
        when(executionContext.getExecutionUnits()).thenReturn(Collections.singletonList(mock(ExecutionUnit.class)));
        when(executionContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        RouteUnit routeUnit = new RouteUnit(new RouteMapper("ds_0", "ds_0"), Arrays.asList(new RouteMapper("a", "a"), new RouteMapper("b", "b")));
        when(executionContext.getRouteContext().getRouteUnits()).thenReturn(Collections.singletonList(routeUnit));
        AdvancedProxySQLExecutor advancedProxySQLExecutor = mock(AdvancedProxySQLExecutor.class);
        when(advancedProxySQLExecutor.execute(any(ExecutionContext.class), any(ContextManager.class), any(ShardingSphereDatabase.class), any(DatabaseProxyConnector.class)))
                .thenReturn(Collections.singletonList(new UpdateResult(1, 0L)));
        DialectDatabaseMetaData dialectDatabaseMetaData = mock(DialectDatabaseMetaData.class);
        when(dialectDatabaseMetaData.getTransactionOption())
                .thenReturn(new DialectTransactionOption(false, DDLCommitPolicy.NO_ADDITIONAL_COMMIT, false, false, false, false, false, true, Collections.emptyList()));
        try (
                MockedConstruction<KernelProcessor> ignoredKernelProcessor = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class))).thenReturn(executionContext));
                MockedConstruction<DatabaseTypeRegistry> ignoredDatabaseTypeRegistry = mockConstruction(DatabaseTypeRegistry.class,
                        (mock, context) -> when(mock.getDialectDatabaseMetaData()).thenReturn(dialectDatabaseMetaData));
                MockedStatic<ShardingSphereServiceLoader> serviceLoader = mockStatic(ShardingSphereServiceLoader.class)) {
            serviceLoader.when(() -> ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class)).thenReturn(Collections.singleton(advancedProxySQLExecutor));
            engine.execute();
            verify(databaseConnectionManager.getDeferredMetaDataRefreshContext()).add("foo_db", "schema_a", "ds_0", firstTable);
            verify(databaseConnectionManager.getDeferredMetaDataRefreshContext()).add("foo_db", "schema_b", "ds_0", secondTable);
        }
    }
    
    @Test
    void assertExecuteDefersMetaDataRefreshWithUnqualifiedTableFallingBackToDatabaseDefault() throws SQLException {
        IdentifierValue qualifiedTable = new IdentifierValue("a");
        IdentifierValue unqualifiedTable = new IdentifierValue("b");
        TableNameSegment qualifiedTableNameSegment = new TableNameSegment(0, 0, qualifiedTable);
        qualifiedTableNameSegment.setTableBoundInfo(new TableSegmentBoundInfo(null, new IdentifierValue("schema_a")));
        TableNameSegment unqualifiedTableNameSegment = new TableNameSegment(0, 0, unqualifiedTable);
        DropTableStatement dropTableStatement = new DropTableStatement(TypedSPILoader.getService(DatabaseType.class, "PostgreSQL"),
                Arrays.asList(new SimpleTableSegment(qualifiedTableNameSegment), new SimpleTableSegment(unqualifiedTableNameSegment)), false, false);
        SQLStatementContext sqlStatementContext = new CommonSQLStatementContext(dropTableStatement);
        when(databaseConnectionManager.getConnectionSession().getTransactionStatus().isInTransaction()).thenReturn(true);
        when(databaseConnectionManager.getConnectionSession().getConnectionContext().getTransactionContext().getTransactionType()).thenReturn(Optional.of("LOCAL"));
        ShardingSphereDatabase database = mockDatabase();
        when(database.getAllSchemas()).thenReturn(Collections.emptyList());
        when(database.getDefaultSchemaName()).thenReturn("public");
        when(database.getIdentifierContext().normalizeProtocol(any(), eq(new IdentifierValue("schema_a")))).thenReturn("schema_a");
        when(database.getIdentifierContext().normalizeProtocol(any(), eq(new IdentifierValue("public")))).thenReturn("public");
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(sqlStatementContext, database));
        setField(engine, "proxySQLExecutor", mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS));
        ExecutionContext executionContext = mock(ExecutionContext.class, RETURNS_DEEP_STUBS);
        when(executionContext.getExecutionUnits()).thenReturn(Collections.singletonList(mock(ExecutionUnit.class)));
        when(executionContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        RouteUnit routeUnit = new RouteUnit(new RouteMapper("ds_0", "ds_0"), Arrays.asList(new RouteMapper("a", "a"), new RouteMapper("b", "b")));
        when(executionContext.getRouteContext().getRouteUnits()).thenReturn(Collections.singletonList(routeUnit));
        AdvancedProxySQLExecutor advancedProxySQLExecutor = mock(AdvancedProxySQLExecutor.class);
        when(advancedProxySQLExecutor.execute(any(ExecutionContext.class), any(ContextManager.class), any(ShardingSphereDatabase.class), any(DatabaseProxyConnector.class)))
                .thenReturn(Collections.singletonList(new UpdateResult(1, 0L)));
        DialectDatabaseMetaData dialectDatabaseMetaData = mock(DialectDatabaseMetaData.class);
        when(dialectDatabaseMetaData.getTransactionOption())
                .thenReturn(new DialectTransactionOption(false, DDLCommitPolicy.NO_ADDITIONAL_COMMIT, false, false, false, false, false, true, Collections.emptyList()));
        try (
                MockedConstruction<KernelProcessor> ignoredKernelProcessor = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class))).thenReturn(executionContext));
                MockedConstruction<DatabaseTypeRegistry> ignoredDatabaseTypeRegistry = mockConstruction(DatabaseTypeRegistry.class,
                        (mock, context) -> when(mock.getDialectDatabaseMetaData()).thenReturn(dialectDatabaseMetaData));
                MockedStatic<ShardingSphereServiceLoader> serviceLoader = mockStatic(ShardingSphereServiceLoader.class)) {
            serviceLoader.when(() -> ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class)).thenReturn(Collections.singleton(advancedProxySQLExecutor));
            engine.execute();
            verify(databaseConnectionManager.getDeferredMetaDataRefreshContext()).add("foo_db", "schema_a", "ds_0", qualifiedTable);
            verify(databaseConnectionManager.getDeferredMetaDataRefreshContext()).add("foo_db", "public", "ds_0", unqualifiedTable);
        }
    }
    
    @Test
    void assertExecuteDefersMetaDataRefreshForRenameDestinationUsingSourceTableSchema() throws SQLException {
        IdentifierValue sourceTable = new IdentifierValue("old_t");
        IdentifierValue destinationTable = new IdentifierValue("new_t");
        TableNameSegment sourceTableNameSegment = new TableNameSegment(0, 0, sourceTable);
        sourceTableNameSegment.setTableBoundInfo(new TableSegmentBoundInfo(null, new IdentifierValue("schema_a")));
        TableNameSegment destinationTableNameSegment = new TableNameSegment(0, 0, destinationTable);
        destinationTableNameSegment.setTableBoundInfo(new TableSegmentBoundInfo(null, new IdentifierValue("public")));
        SQLStatementContext sqlStatementContext = new CommonSQLStatementContext(AlterTableStatement.builder()
                .databaseType(TypedSPILoader.getService(DatabaseType.class, "PostgreSQL"))
                .table(new SimpleTableSegment(sourceTableNameSegment)).renameTable(new SimpleTableSegment(destinationTableNameSegment)).build());
        when(databaseConnectionManager.getConnectionSession().getTransactionStatus().isInTransaction()).thenReturn(true);
        when(databaseConnectionManager.getConnectionSession().getConnectionContext().getTransactionContext().getTransactionType()).thenReturn(Optional.of("LOCAL"));
        ShardingSphereDatabase database = mockDatabase();
        when(database.getAllSchemas()).thenReturn(Collections.emptyList());
        when(database.getDefaultSchemaName()).thenReturn("public");
        when(database.getIdentifierContext().normalizeProtocol(any(), eq(new IdentifierValue("schema_a")))).thenReturn("schema_a");
        when(database.getIdentifierContext().normalizeProtocol(any(), eq(new IdentifierValue("public")))).thenReturn("public");
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(sqlStatementContext, database));
        setField(engine, "proxySQLExecutor", mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS));
        ExecutionContext executionContext = mock(ExecutionContext.class, RETURNS_DEEP_STUBS);
        when(executionContext.getExecutionUnits()).thenReturn(Collections.singletonList(mock(ExecutionUnit.class)));
        when(executionContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        RouteUnit routeUnit = new RouteUnit(new RouteMapper("ds_0", "ds_0"), Arrays.asList(new RouteMapper("old_t", "old_t"), new RouteMapper("new_t", "new_t")));
        when(executionContext.getRouteContext().getRouteUnits()).thenReturn(Collections.singletonList(routeUnit));
        AdvancedProxySQLExecutor advancedProxySQLExecutor = mock(AdvancedProxySQLExecutor.class);
        when(advancedProxySQLExecutor.execute(any(ExecutionContext.class), any(ContextManager.class), any(ShardingSphereDatabase.class), any(DatabaseProxyConnector.class)))
                .thenReturn(Collections.singletonList(new UpdateResult(1, 0L)));
        DialectDatabaseMetaData dialectDatabaseMetaData = mock(DialectDatabaseMetaData.class);
        when(dialectDatabaseMetaData.getTransactionOption())
                .thenReturn(new DialectTransactionOption(false, DDLCommitPolicy.NO_ADDITIONAL_COMMIT, false, false, false, false, false, true, Collections.emptyList()));
        try (
                MockedConstruction<KernelProcessor> ignoredKernelProcessor = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class))).thenReturn(executionContext));
                MockedConstruction<DatabaseTypeRegistry> ignoredDatabaseTypeRegistry = mockConstruction(DatabaseTypeRegistry.class,
                        (mock, context) -> when(mock.getDialectDatabaseMetaData()).thenReturn(dialectDatabaseMetaData));
                MockedStatic<ShardingSphereServiceLoader> serviceLoader = mockStatic(ShardingSphereServiceLoader.class)) {
            serviceLoader.when(() -> ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class)).thenReturn(Collections.singleton(advancedProxySQLExecutor));
            engine.execute();
            verify(databaseConnectionManager.getDeferredMetaDataRefreshContext()).add("foo_db", "schema_a", "ds_0", sourceTable);
            verify(databaseConnectionManager.getDeferredMetaDataRefreshContext()).add("foo_db", "schema_a", "ds_0", destinationTable);
        }
    }
    
    @Test
    void assertExecuteDefersMetaDataRefreshForRenameDestinationNamedDual() throws SQLException {
        IdentifierValue sourceTable = new IdentifierValue("foo");
        IdentifierValue destinationTable = new IdentifierValue("dual");
        TableNameSegment sourceTableNameSegment = new TableNameSegment(0, 0, sourceTable);
        sourceTableNameSegment.setTableBoundInfo(new TableSegmentBoundInfo(null, new IdentifierValue("schema_a")));
        TableNameSegment destinationTableNameSegment = new TableNameSegment(0, 0, destinationTable);
        SQLStatementContext sqlStatementContext = new CommonSQLStatementContext(AlterTableStatement.builder()
                .databaseType(TypedSPILoader.getService(DatabaseType.class, "PostgreSQL"))
                .table(new SimpleTableSegment(sourceTableNameSegment)).renameTable(new SimpleTableSegment(destinationTableNameSegment)).build());
        when(databaseConnectionManager.getConnectionSession().getTransactionStatus().isInTransaction()).thenReturn(true);
        when(databaseConnectionManager.getConnectionSession().getConnectionContext().getTransactionContext().getTransactionType()).thenReturn(Optional.of("LOCAL"));
        ShardingSphereDatabase database = mockDatabase();
        when(database.getAllSchemas()).thenReturn(Collections.emptyList());
        when(database.getDefaultSchemaName()).thenReturn("schema_a");
        when(database.getIdentifierContext().normalizeProtocol(any(), eq(new IdentifierValue("schema_a")))).thenReturn("schema_a");
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(sqlStatementContext, database));
        setField(engine, "proxySQLExecutor", mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS));
        ExecutionContext executionContext = mock(ExecutionContext.class, RETURNS_DEEP_STUBS);
        when(executionContext.getExecutionUnits()).thenReturn(Collections.singletonList(mock(ExecutionUnit.class)));
        when(executionContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        RouteUnit routeUnit = new RouteUnit(new RouteMapper("ds_0", "ds_0"), Arrays.asList(new RouteMapper("foo", "foo"), new RouteMapper("dual", "dual")));
        when(executionContext.getRouteContext().getRouteUnits()).thenReturn(Collections.singletonList(routeUnit));
        AdvancedProxySQLExecutor advancedProxySQLExecutor = mock(AdvancedProxySQLExecutor.class);
        when(advancedProxySQLExecutor.execute(any(ExecutionContext.class), any(ContextManager.class), any(ShardingSphereDatabase.class), any(DatabaseProxyConnector.class)))
                .thenReturn(Collections.singletonList(new UpdateResult(1, 0L)));
        DialectDatabaseMetaData dialectDatabaseMetaData = mock(DialectDatabaseMetaData.class);
        when(dialectDatabaseMetaData.getTransactionOption())
                .thenReturn(new DialectTransactionOption(false, DDLCommitPolicy.NO_ADDITIONAL_COMMIT, false, false, false, false, false, true, Collections.emptyList()));
        try (
                MockedConstruction<KernelProcessor> ignoredKernelProcessor = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class))).thenReturn(executionContext));
                MockedConstruction<DatabaseTypeRegistry> ignoredDatabaseTypeRegistry = mockConstruction(DatabaseTypeRegistry.class,
                        (mock, context) -> when(mock.getDialectDatabaseMetaData()).thenReturn(dialectDatabaseMetaData));
                MockedStatic<ShardingSphereServiceLoader> serviceLoader = mockStatic(ShardingSphereServiceLoader.class)) {
            serviceLoader.when(() -> ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class)).thenReturn(Collections.singleton(advancedProxySQLExecutor));
            engine.execute();
            verify(databaseConnectionManager.getDeferredMetaDataRefreshContext()).add("foo_db", "schema_a", "ds_0", sourceTable);
            verify(databaseConnectionManager.getDeferredMetaDataRefreshContext()).add("foo_db", "schema_a", "ds_0", destinationTable);
        }
    }
    
    @Test
    void assertExecuteDoesNotDeferMetaDataRefreshForForeignKeyReferencedTable() throws SQLException {
        IdentifierValue alteredTable = new IdentifierValue("orders");
        IdentifierValue referencedTable = new IdentifierValue("customers");
        ConstraintDefinitionSegment constraintDefinition = new ConstraintDefinitionSegment(0, 0);
        constraintDefinition.setReferencedTable(new SimpleTableSegment(new TableNameSegment(0, 0, referencedTable)));
        SQLStatementContext sqlStatementContext = new CommonSQLStatementContext(AlterTableStatement.builder()
                .databaseType(TypedSPILoader.getService(DatabaseType.class, "PostgreSQL"))
                .table(new SimpleTableSegment(new TableNameSegment(0, 0, alteredTable))).addConstraintDefinition(new AddConstraintDefinitionSegment(0, 0, constraintDefinition)).build());
        when(databaseConnectionManager.getConnectionSession().getTransactionStatus().isInTransaction()).thenReturn(true);
        when(databaseConnectionManager.getConnectionSession().getConnectionContext().getTransactionContext().getTransactionType()).thenReturn(Optional.of("LOCAL"));
        ShardingSphereDatabase database = mockDatabase();
        when(database.getAllSchemas()).thenReturn(Collections.emptyList());
        when(database.getIdentifierContext().normalizeProtocol(any(), any())).thenReturn("foo_schema");
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(sqlStatementContext, database));
        setField(engine, "proxySQLExecutor", mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS));
        ExecutionContext executionContext = mock(ExecutionContext.class, RETURNS_DEEP_STUBS);
        when(executionContext.getExecutionUnits()).thenReturn(Collections.singletonList(mock(ExecutionUnit.class)));
        when(executionContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        when(executionContext.getRouteContext().getRouteUnits())
                .thenReturn(Collections.singletonList(new RouteUnit(new RouteMapper("ds_0", "ds_0"), Collections.singletonList(new RouteMapper("orders", "orders")))));
        AdvancedProxySQLExecutor advancedProxySQLExecutor = mock(AdvancedProxySQLExecutor.class);
        when(advancedProxySQLExecutor.execute(any(ExecutionContext.class), any(ContextManager.class), any(ShardingSphereDatabase.class), any(DatabaseProxyConnector.class)))
                .thenReturn(Collections.singletonList(new UpdateResult(1, 0L)));
        DialectDatabaseMetaData dialectDatabaseMetaData = mock(DialectDatabaseMetaData.class);
        when(dialectDatabaseMetaData.getTransactionOption())
                .thenReturn(new DialectTransactionOption(false, DDLCommitPolicy.NO_ADDITIONAL_COMMIT, false, false, false, false, false, true, Collections.emptyList()));
        try (
                MockedConstruction<KernelProcessor> ignoredKernelProcessor = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class))).thenReturn(executionContext));
                MockedConstruction<DatabaseTypeRegistry> ignoredDatabaseTypeRegistry = mockConstruction(DatabaseTypeRegistry.class,
                        (mock, context) -> when(mock.getDialectDatabaseMetaData()).thenReturn(dialectDatabaseMetaData));
                MockedStatic<ShardingSphereServiceLoader> serviceLoader = mockStatic(ShardingSphereServiceLoader.class)) {
            serviceLoader.when(() -> ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class)).thenReturn(Collections.singleton(advancedProxySQLExecutor));
            engine.execute();
            verify(databaseConnectionManager.getDeferredMetaDataRefreshContext()).add("foo_db", "foo_schema", "ds_0", alteredTable);
            verify(databaseConnectionManager.getDeferredMetaDataRefreshContext(), never()).add(any(), any(), any(), eq(referencedTable));
        }
    }
    
    @Test
    void assertExecuteDefersMetaDataRefreshUsingDataNodeForSameNamedTablesAcrossSchemas() throws SQLException {
        IdentifierValue tableName = new IdentifierValue("t");
        TableNameSegment firstTableNameSegment = new TableNameSegment(0, 0, tableName);
        firstTableNameSegment.setTableBoundInfo(new TableSegmentBoundInfo(null, new IdentifierValue("schema_a")));
        TableNameSegment secondTableNameSegment = new TableNameSegment(0, 0, tableName);
        secondTableNameSegment.setTableBoundInfo(new TableSegmentBoundInfo(null, new IdentifierValue("schema_b")));
        DropTableStatement dropTableStatement = new DropTableStatement(TypedSPILoader.getService(DatabaseType.class, "PostgreSQL"),
                Arrays.asList(new SimpleTableSegment(firstTableNameSegment), new SimpleTableSegment(secondTableNameSegment)), false, false);
        SQLStatementContext sqlStatementContext = new CommonSQLStatementContext(dropTableStatement);
        when(databaseConnectionManager.getConnectionSession().getTransactionStatus().isInTransaction()).thenReturn(true);
        when(databaseConnectionManager.getConnectionSession().getConnectionContext().getTransactionContext().getTransactionType()).thenReturn(Optional.of("LOCAL"));
        ShardingSphereDatabase database = mockDatabase();
        when(database.getAllSchemas()).thenReturn(Collections.emptyList());
        when(database.getIdentifierContext().normalizeProtocol(any(), eq(new IdentifierValue("schema_a")))).thenReturn("schema_a");
        when(database.getIdentifierContext().normalizeProtocol(any(), eq(new IdentifierValue("schema_b")))).thenReturn("schema_b");
        when(database.getIdentifierContext().normalizeStorage(any(), eq(tableName))).thenReturn("t");
        MutableDataNodeRuleAttribute dataNodeRuleAttribute = mock(MutableDataNodeRuleAttribute.class);
        when(dataNodeRuleAttribute.findTableDataNode("schema_a", "t")).thenReturn(Optional.of(new DataNode("ds_0.t")));
        when(dataNodeRuleAttribute.findTableDataNode("schema_b", "t")).thenReturn(Optional.of(new DataNode("ds_1.t")));
        when(database.getRuleMetaData().getAttributes(MutableDataNodeRuleAttribute.class)).thenReturn(Collections.singleton(dataNodeRuleAttribute));
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(sqlStatementContext, database));
        setField(engine, "proxySQLExecutor", mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS));
        ExecutionContext executionContext = mock(ExecutionContext.class, RETURNS_DEEP_STUBS);
        when(executionContext.getExecutionUnits()).thenReturn(Collections.singletonList(mock(ExecutionUnit.class)));
        when(executionContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        RouteUnit routeUnit = new RouteUnit(new RouteMapper("ds_0", "ds_0"), Collections.singletonList(new RouteMapper("t", "t")));
        when(executionContext.getRouteContext().getRouteUnits()).thenReturn(Collections.singletonList(routeUnit));
        AdvancedProxySQLExecutor advancedProxySQLExecutor = mock(AdvancedProxySQLExecutor.class);
        when(advancedProxySQLExecutor.execute(any(ExecutionContext.class), any(ContextManager.class), any(ShardingSphereDatabase.class), any(DatabaseProxyConnector.class)))
                .thenReturn(Collections.singletonList(new UpdateResult(1, 0L)));
        DialectDatabaseMetaData dialectDatabaseMetaData = mock(DialectDatabaseMetaData.class);
        when(dialectDatabaseMetaData.getTransactionOption())
                .thenReturn(new DialectTransactionOption(false, DDLCommitPolicy.NO_ADDITIONAL_COMMIT, false, false, false, false, false, true, Collections.emptyList()));
        try (
                MockedConstruction<KernelProcessor> ignoredKernelProcessor = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class))).thenReturn(executionContext));
                MockedConstruction<DatabaseTypeRegistry> ignoredDatabaseTypeRegistry = mockConstruction(DatabaseTypeRegistry.class,
                        (mock, context) -> when(mock.getDialectDatabaseMetaData()).thenReturn(dialectDatabaseMetaData));
                MockedStatic<ShardingSphereServiceLoader> serviceLoader = mockStatic(ShardingSphereServiceLoader.class)) {
            serviceLoader.when(() -> ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class)).thenReturn(Collections.singleton(advancedProxySQLExecutor));
            engine.execute();
            verify(databaseConnectionManager.getDeferredMetaDataRefreshContext()).add("foo_db", "schema_a", "ds_0", tableName);
            verify(databaseConnectionManager.getDeferredMetaDataRefreshContext()).add("foo_db", "schema_b", "ds_1", tableName);
        }
    }
    
    @Test
    void assertExecuteWithUnsupportedTemporaryTableDDL() {
        SQLStatementContext sqlStatementContext = createSQLStatementContext(CreateTableStatement.builder()
                .databaseType(TypedSPILoader.getService(DatabaseType.class, "MySQL"))
                .table(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_order"))))
                .temporary(true)
                .build());
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(sqlStatementContext, mockDatabase()));
        try (
                MockedConstruction<KernelProcessor> mockedKernelProcessor = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class)))
                                .thenThrow(new UnsupportedSQLOperationException("CREATE TEMPORARY TABLE")));
                MockedConstruction<PushDownMetaDataRefreshEngine> mockedPushDownMetaDataRefreshEngine = mockConstruction(PushDownMetaDataRefreshEngine.class)) {
            assertThrows(UnsupportedSQLOperationException.class, engine::execute);
            assertThat(mockedKernelProcessor.constructed().size(), is(1));
            assertTrue(mockedPushDownMetaDataRefreshEngine.constructed().isEmpty());
        }
    }
    
    @Test
    void assertConstructWithSystemSchema() {
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        when(database.getName()).thenReturn("foo_db");
        when(SystemSchemaUtils.containsSystemSchema(any(DatabaseType.class), any(Collection.class), any(ShardingSphereDatabase.class))).thenReturn(true);
        assertNotNull(createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(createSQLStatementContext(new SQLStatement(databaseType)), database)));
    }
    
    @Test
    void assertConstructWithEmptyStorageUnitException() {
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        when(database.getName()).thenReturn("foo_db");
        when(database.isComplete()).thenReturn(true);
        QueryContext queryContext = createQueryContext(createSQLStatementContext(new SQLStatement(databaseType)), database);
        assertNotNull(assertThrows(EmptyStorageUnitException.class, () -> createDatabaseProxyConnector(JDBCDriverType.STATEMENT, queryContext)));
    }
    
    @Test
    void assertConstructWithEmptyRuleException() {
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        when(database.getName()).thenReturn("foo_db");
        when(database.containsDataSource()).thenReturn(true);
        QueryContext queryContext = createQueryContext(createSQLStatementContext(new SQLStatement(databaseType)), database);
        assertNotNull(assertThrows(EmptyRuleException.class, () -> createDatabaseProxyConnector(JDBCDriverType.STATEMENT, queryContext)));
    }
    
    @Test
    void assertConstructWithCloseAllCursorStatement() {
        CloseStatement closeStatement = new CloseStatement(databaseType, null, true);
        SQLStatementContext sqlStatementContext = createSQLStatementContext(closeStatement);
        ConnectionContext connectionContext = mock(ConnectionContext.class, RETURNS_DEEP_STUBS);
        when(databaseConnectionManager.getConnectionSession().getConnectionContext()).thenReturn(connectionContext);
        createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(sqlStatementContext, mockDatabase()));
        verify(connectionContext).clearCursorContext();
    }
    
    @Test
    void assertConstructWithNotExistedCursorHeldSQLStatementContext() {
        CursorNameSegment cursorNameSegment = new CursorNameSegment(0, 0, new IdentifierValue("foo_cursor"));
        CloseStatement closeStatement = new CloseStatement(databaseType, cursorNameSegment, false);
        CursorHeldSQLStatementContext sqlStatementContext = new CursorHeldSQLStatementContext(closeStatement);
        when(databaseConnectionManager.getConnectionSession().getConnectionContext().getCursorContext()).thenReturn(new CursorConnectionContext());
        assertNotNull(assertThrows(IllegalArgumentException.class, () -> createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(sqlStatementContext, mockDatabase()))));
    }
    
    @Test
    void assertConstructWithCursorHeldSQLStatementContext() {
        CursorNameSegment cursorNameSegment = new CursorNameSegment(0, 0, new IdentifierValue("foo_cursor"));
        CloseStatement closeStatement = new CloseStatement(databaseType, cursorNameSegment, false);
        CursorHeldSQLStatementContext sqlStatementContext = new CursorHeldSQLStatementContext(closeStatement);
        CursorConnectionContext cursorConnectionContext = new CursorConnectionContext();
        CursorStatementContext cursorStatementContext = mock(CursorStatementContext.class, RETURNS_DEEP_STUBS);
        cursorConnectionContext.getCursorStatementContexts().put("foo_cursor", cursorStatementContext);
        when(databaseConnectionManager.getConnectionSession().getConnectionContext().getCursorContext()).thenReturn(cursorConnectionContext);
        createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(sqlStatementContext, mockDatabase()));
        assertThat(sqlStatementContext.getCursorStatementContext(), is(cursorStatementContext));
        assertFalse(cursorConnectionContext.getCursorStatementContexts().containsKey("foo_cursor"));
    }
    
    @Test
    void assertConstructWithCursorStatementContext() {
        CursorNameSegment cursorNameSegment = new CursorNameSegment(0, 0, new IdentifierValue("foo_cursor"));
        CursorStatement cursorStatement = new CursorStatement(databaseType, cursorNameSegment, mock(SelectStatement.class));
        CursorStatementContext sqlStatementContext = mock(CursorStatementContext.class, RETURNS_DEEP_STUBS);
        when(sqlStatementContext.getSqlStatement()).thenReturn(cursorStatement);
        when(sqlStatementContext.getTablesContext().getDatabaseNames()).thenReturn(Collections.emptyList());
        when(sqlStatementContext.getTablesContext().getSchemaNames()).thenReturn(Collections.emptyList());
        CursorConnectionContext cursorConnectionContext = new CursorConnectionContext();
        when(databaseConnectionManager.getConnectionSession().getConnectionContext().getCursorContext()).thenReturn(cursorConnectionContext);
        createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(sqlStatementContext, mockDatabase()));
        assertThat(cursorConnectionContext.getCursorStatementContexts().get("foo_cursor"), is(sqlStatementContext));
    }
    
    @Test
    void assertConstructWithSelectStatementContextWithoutDerivedProjections() {
        SelectStatementContext sqlStatementContext = mock(SelectStatementContext.class, RETURNS_DEEP_STUBS);
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).build();
        when(sqlStatementContext.getSqlStatement()).thenReturn(selectStatement);
        when(sqlStatementContext.getTablesContext().getDatabaseNames()).thenReturn(Collections.emptyList());
        when(sqlStatementContext.getTablesContext().getSchemaNames()).thenReturn(Collections.emptyList());
        assertNotNull(createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(sqlStatementContext, mockDatabase())));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("getFederationQueryExecutions")
    void assertExecuteWithFederation(final FederationQueryFixture fixture) throws SQLException {
        ShardingSphereDatabase database = mockDatabase();
        SQLStatementContext sqlStatementContext = createSQLStatementContext(SelectStatement.builder().databaseType(databaseType).build());
        QueryContext queryContext = createQueryContext(sqlStatementContext, database);
        ProxySQLExecutor proxySQLExecutor = mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS);
        SQLFederationEngine sqlFederationEngine = mock(SQLFederationEngine.class);
        when(proxySQLExecutor.getSqlFederationEngine()).thenReturn(sqlFederationEngine);
        when(sqlFederationEngine.isSQLFederationEnabled()).thenReturn(true);
        when(sqlFederationEngine.decide(any(QueryContext.class), any(RuleMetaData.class))).thenReturn(true);
        when(sqlFederationEngine.executeQuery(any(), any(), any())).thenReturn(resultSet);
        when(databaseConnectionManager.getConnectionSession().getStatementManager()).thenReturn(mock(JDBCBackendStatement.class));
        when(resultSet.getMetaData().getColumnCount()).thenReturn(1);
        when(resultSet.getMetaData().getColumnName(1)).thenReturn("order_id");
        when(resultSet.getMetaData().getColumnLabel(1)).thenReturn("order_id");
        DatabaseProxyConnector engine = createDatabaseProxyConnector(fixture.driverType, queryContext);
        setField(engine, "proxySQLExecutor", proxySQLExecutor);
        try (MockedStatic<DatabaseTypedSPILoader> spiLoader = mockStatic(DatabaseTypedSPILoader.class)) {
            spiLoader.when(() -> DatabaseTypedSPILoader.getService(eq(QueryHeaderBuilder.class), any(DatabaseType.class))).thenReturn(new QueryHeaderBuilderFixture());
            assertThat(engine.execute(), isA(QueryResponseHeader.class));
        }
        verify(sqlFederationEngine).executeQuery(any(), fixture.callbackCaptor.capture(), any());
        QueryResult actual = (QueryResult) fixture.callbackCaptor.getValue().executeSQL(fixture.sql, fixture.statement, fixture.connectionMode, databaseType);
        assertTrue(actual.next());
        assertThat(actual.getValue(1, Object.class), is(fixture.expected));
    }
    
    private static Stream<Arguments> getFederationQueryExecutions() throws SQLException {
        return FederationQueryFixture.getExecutions();
    }
    
    @ParameterizedTest(name = "{0}, Federation enabled: {1}, SELECT: {2}")
    @MethodSource("getMixedStorageExecutions")
    void assertExecuteWithMixedStorageTypes(final JDBCDriverType driverType, final boolean federationEnabled, final boolean select) throws SQLException {
        ShardingSphereDatabase database = mockDatabase();
        StorageUnit mysqlStorageUnit = mock(StorageUnit.class, RETURNS_DEEP_STUBS);
        StorageUnit postgresqlStorageUnit = mock(StorageUnit.class, RETURNS_DEEP_STUBS);
        when(mysqlStorageUnit.getStorageType().getType()).thenReturn("MySQL");
        when(postgresqlStorageUnit.getStorageType().getType()).thenReturn("PostgreSQL");
        when(database.getResourceMetaData().getStorageUnits().get("foo_mysql")).thenReturn(mysqlStorageUnit);
        when(database.getResourceMetaData().getStorageUnits().get("foo_postgresql")).thenReturn(postgresqlStorageUnit);
        SQLStatementContext sqlStatementContext =
                createSQLStatementContext(select ? SelectStatement.builder().databaseType(databaseType).build() : new AnalyzeTableStatement(databaseType, Collections.emptyList()));
        QueryContext queryContext = createQueryContext(sqlStatementContext, database);
        ProxySQLExecutor proxySQLExecutor = mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS);
        when(proxySQLExecutor.getSqlFederationEngine().isSQLFederationEnabled()).thenReturn(federationEnabled);
        DatabaseProxyConnector engine = createDatabaseProxyConnector(driverType, queryContext);
        setField(engine, "proxySQLExecutor", proxySQLExecutor);
        ExecutionContext executionContext = new ExecutionContext(queryContext, Arrays.asList(
                new ExecutionUnit("foo_mysql", new SQLUnit("SELECT id FROM foo_table", Collections.emptyList())),
                new ExecutionUnit("foo_postgresql", new SQLUnit("SELECT id FROM foo_table", Collections.emptyList()))), new RouteContext());
        try (
                MockedConstruction<KernelProcessor> ignored = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(), any(), any())).thenReturn(executionContext))) {
            assertThrows(SQLException.class, engine::execute);
            verify(proxySQLExecutor, never()).execute(any());
            verify(proxySQLExecutor, never()).checkExecutePrerequisites(any(), anyBoolean());
        }
    }
    
    private static Stream<Arguments> getMixedStorageExecutions() {
        return Stream.of(
                Arguments.of(JDBCDriverType.STATEMENT, false, true),
                Arguments.of(JDBCDriverType.PREPARED_STATEMENT, false, true),
                Arguments.of(JDBCDriverType.STATEMENT, true, true),
                Arguments.of(JDBCDriverType.PREPARED_STATEMENT, true, true),
                Arguments.of(JDBCDriverType.STATEMENT, false, false),
                Arguments.of(JDBCDriverType.PREPARED_STATEMENT, false, false),
                Arguments.of(JDBCDriverType.STATEMENT, true, false),
                Arguments.of(JDBCDriverType.PREPARED_STATEMENT, true, false));
    }
    
    @Test
    void assertExecuteWithFederationEnabledAndNoRefresh() throws SQLException {
        SQLStatementContext sqlStatementContext = createSQLStatementContext(new SQLStatement(databaseType));
        QueryContext queryContext = createQueryContext(sqlStatementContext, mockDatabase());
        ProxySQLExecutor proxySQLExecutor = mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS);
        SQLFederationEngine sqlFederationEngine = mock(SQLFederationEngine.class);
        when(proxySQLExecutor.getSqlFederationEngine()).thenReturn(sqlFederationEngine);
        when(sqlFederationEngine.decide(any(QueryContext.class), any(RuleMetaData.class))).thenReturn(false);
        when(sqlFederationEngine.isSQLFederationEnabled()).thenReturn(true);
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, queryContext);
        setField(engine, "proxySQLExecutor", proxySQLExecutor);
        ExecutionContext executionContext = mock(ExecutionContext.class);
        when(executionContext.getExecutionUnits()).thenReturn(Collections.emptyList());
        try (
                MockedConstruction<FederationMetaDataRefreshEngine> mockedRefreshEngine = mockConstruction(FederationMetaDataRefreshEngine.class,
                        (mock, context) -> when(mock.isNeedRefresh()).thenReturn(false));
                MockedConstruction<KernelProcessor> mockedKernelProcessor = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class))).thenReturn(executionContext))) {
            assertThat(engine.execute(), isA(UpdateResponseHeader.class));
            assertThat(mockedRefreshEngine.constructed().size(), is(1));
            assertThat(mockedKernelProcessor.constructed().size(), is(1));
        }
    }
    
    @Test
    void assertExecuteWithPreparedStatement() throws SQLException {
        SQLStatementContext sqlStatementContext = createSQLStatementContext(new SQLStatement(databaseType));
        ProxySQLExecutor proxySQLExecutor = mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS);
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.PREPARED_STATEMENT, createQueryContext(sqlStatementContext, mockDatabase()));
        setField(engine, "proxySQLExecutor", proxySQLExecutor);
        ExecutionContext executionContext = mock(ExecutionContext.class);
        when(executionContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        when(executionContext.getExecutionUnits()).thenReturn(Collections.singletonList(mock(ExecutionUnit.class)));
        when(proxySQLExecutor.execute(executionContext)).thenReturn(Collections.singletonList(new UpdateResult(1, 0L)));
        try (
                MockedConstruction<KernelProcessor> mockedKernelProcessor = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class))).thenReturn(executionContext));
                MockedConstruction<DatabaseTypeRegistry> mockedDatabaseTypeRegistry = mockConstruction(DatabaseTypeRegistry.class,
                        (mock, context) -> when(mock.getDialectDatabaseMetaData()).thenReturn(mock(DialectDatabaseMetaData.class, RETURNS_DEEP_STUBS)));
                MockedStatic<ShardingSphereServiceLoader> serviceLoader = mockStatic(ShardingSphereServiceLoader.class)) {
            serviceLoader.when(() -> ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class)).thenReturn(Collections.emptyList());
            assertThat(engine.execute(), isA(UpdateResponseHeader.class));
            assertThat(mockedKernelProcessor.constructed().size(), is(1));
            assertThat(mockedDatabaseTypeRegistry.constructed().size(), is(1));
            verify(proxySQLExecutor).execute(executionContext);
        }
    }
    
    @Test
    void assertExecuteWithQueryResult() throws SQLException {
        SQLStatementContext sqlStatementContext = createSQLStatementContext(new SQLStatement(databaseType));
        QueryContext queryContext = createQueryContext(sqlStatementContext, mockDatabase());
        ProxySQLExecutor proxySQLExecutor = mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS);
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, queryContext);
        setField(engine, "proxySQLExecutor", proxySQLExecutor);
        ExecutionContext executionContext = mock(ExecutionContext.class, RETURNS_DEEP_STUBS);
        when(executionContext.getExecutionUnits()).thenReturn(Collections.singletonList(mock(ExecutionUnit.class)));
        when(executionContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        QueryResult queryResult = mock(QueryResult.class, RETURNS_DEEP_STUBS);
        when(queryResult.getMetaData().getColumnCount()).thenReturn(2);
        when(queryResult.getMetaData().getResultSetMetaData().getColumnName(1)).thenReturn("order_id");
        when(queryResult.getMetaData().getResultSetMetaData().getColumnLabel(1)).thenReturn("order_id");
        when(queryResult.getMetaData().getResultSetMetaData().getColumnName(2)).thenReturn("foo_text");
        when(queryResult.getMetaData().getResultSetMetaData().getColumnLabel(2)).thenReturn("foo_text");
        when(queryResult.getJDBCResultSet()).thenReturn(Optional.of(resultSet));
        when(proxySQLExecutor.execute(executionContext)).thenReturn(Arrays.asList(queryResult, mock(QueryResult.class)));
        ResultSet otherResultSet = mock(ResultSet.class);
        setField(engine, "cachedResultSets", Arrays.asList(otherResultSet, resultSet));
        MergedResult mergedResult = mock(MergedResult.class);
        when(mergedResult.next()).thenReturn(true);
        when(mergedResult.getValue(1, Object.class)).thenReturn(1);
        DialectDatabaseMetaData dialectDatabaseMetaData = mock(DialectDatabaseMetaData.class);
        DialectTransactionOption dialectTransactionOption = mock(DialectTransactionOption.class);
        when(dialectDatabaseMetaData.getTransactionOption()).thenReturn(dialectTransactionOption);
        QueryHeaderBuilder queryHeaderBuilder = mock(QueryHeaderBuilder.class);
        QueryHeader queryHeader = new QueryHeader("", "", "order_id", "order_id", Types.INTEGER, "int4", 4, 0, true, false, false, false);
        QueryHeader textQueryHeader = new QueryHeader("", "", "foo_text", "foo_text", Types.VARCHAR, "varchar", 32, 0, false, false, false, false);
        when(queryHeaderBuilder.build(any(ShardingSphereResultSetMetaData.class), any(), eq("order_id"), eq("order_id"), eq(1))).thenReturn(queryHeader);
        when(queryHeaderBuilder.build(any(ShardingSphereResultSetMetaData.class), any(), eq("foo_text"), eq("foo_text"), eq(2))).thenReturn(textQueryHeader);
        doAnswer(invocation -> {
            verify(queryHeaderBuilder).appendProtocolAttributes(Arrays.asList(queryHeader, textQueryHeader), resultSet);
            return null;
        }).when(queryHeaderBuilder).appendQueryResultProtocolAttributes(Arrays.asList(queryHeader, textQueryHeader), queryResult);
        try (
                MockedConstruction<KernelProcessor> mockedKernelProcessor = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class))).thenReturn(executionContext));
                MockedConstruction<DatabaseTypeRegistry> mockedDatabaseTypeRegistry = mockConstruction(DatabaseTypeRegistry.class,
                        (mock, context) -> when(mock.getDialectDatabaseMetaData()).thenReturn(dialectDatabaseMetaData));
                MockedConstruction<MergeEngine> mockedMergeEngine =
                        mockConstruction(MergeEngine.class, (mock, context) -> when(mock.merge(anyList(), any(QueryContext.class))).thenReturn(mergedResult));
                MockedStatic<DatabaseTypedSPILoader> spiLoader = mockStatic(DatabaseTypedSPILoader.class);
                MockedStatic<ShardingSphereServiceLoader> serviceLoader = mockStatic(ShardingSphereServiceLoader.class)) {
            spiLoader.when(() -> DatabaseTypedSPILoader.getService(eq(QueryHeaderBuilder.class), any(DatabaseType.class))).thenReturn(queryHeaderBuilder);
            serviceLoader.when(() -> ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class)).thenReturn(Collections.emptyList());
            assertThat(engine.execute(), isA(QueryResponseHeader.class));
            assertThat(mockedKernelProcessor.constructed().size(), is(1));
            assertThat(mockedDatabaseTypeRegistry.constructed().size(), is(1));
            assertThat(mockedMergeEngine.constructed().size(), is(1));
            assertTrue(engine.next());
            assertNotNull(engine.getRowData());
            verify(queryHeaderBuilder).build(any(ShardingSphereResultSetMetaData.class), any(), eq("order_id"), eq("order_id"), eq(1));
            verify(queryHeaderBuilder).build(any(ShardingSphereResultSetMetaData.class), any(), eq("foo_text"), eq("foo_text"), eq(2));
            verify(queryHeaderBuilder).appendProtocolAttributes(Arrays.asList(queryHeader, textQueryHeader), resultSet);
            verify(queryHeaderBuilder).appendQueryResultProtocolAttributes(Arrays.asList(queryHeader, textQueryHeader), queryResult);
        }
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("getQueryResultProtocolAttributeExecutions")
    void assertExecuteWithQueryResultProtocolAttributes(final String name, final boolean federationEnabled, final boolean advanced) throws SQLException {
        ShardingSphereDatabase database = mockDatabase();
        SQLStatementContext sqlStatementContext = createSQLStatementContext(new SQLStatement(databaseType));
        QueryContext queryContext = createQueryContext(sqlStatementContext, database);
        ProxySQLExecutor proxySQLExecutor = mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS);
        SQLFederationEngine federationEngine = mock(SQLFederationEngine.class);
        when(federationEngine.isSQLFederationEnabled()).thenReturn(federationEnabled);
        when(proxySQLExecutor.getSqlFederationEngine()).thenReturn(federationEngine);
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, queryContext);
        setField(engine, "proxySQLExecutor", proxySQLExecutor);
        ExecutionContext executionContext = mock(ExecutionContext.class, RETURNS_DEEP_STUBS);
        when(executionContext.getExecutionUnits()).thenReturn(Collections.singletonList(mock(ExecutionUnit.class)));
        when(executionContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        QueryResult queryResult = mock(QueryResult.class, RETURNS_DEEP_STUBS);
        when(queryResult.getMetaData().getColumnCount()).thenReturn(1);
        when(queryResult.getMetaData().getResultSetMetaData().getColumnName(1)).thenReturn("foo_col");
        when(queryResult.getMetaData().getResultSetMetaData().getColumnLabel(1)).thenReturn("foo_label");
        AdvancedProxySQLExecutor advancedExecutor = mock(AdvancedProxySQLExecutor.class);
        if (advanced) {
            when(advancedExecutor.execute(eq(executionContext), any(ContextManager.class), eq(database), any(DatabaseProxyConnector.class))).thenReturn(Collections.singletonList(queryResult));
        } else {
            when(proxySQLExecutor.execute(executionContext)).thenReturn(Collections.singletonList(queryResult));
        }
        MergedResult mergedResult = mock(MergedResult.class);
        Object expected = new Object();
        when(mergedResult.getValue(1, Object.class)).thenReturn(expected);
        DialectDatabaseMetaData dialectDatabaseMetaData = mock(DialectDatabaseMetaData.class);
        when(dialectDatabaseMetaData.getTransactionOption()).thenReturn(mock(DialectTransactionOption.class));
        QueryHeaderBuilder queryHeaderBuilder = mock(QueryHeaderBuilder.class);
        QueryHeader expectedHeader = new QueryHeader("foo_schema", "foo_table", "foo_label", "foo_col", Types.DATE, "DATE", 4, 0, false, true, true, true);
        expectedHeader.getProtocolAttributes().put("foo_attribute", "foo_value");
        when(queryHeaderBuilder.build(any(ShardingSphereResultSetMetaData.class), any(), eq("foo_col"), eq("foo_label"), eq(1))).thenReturn(expectedHeader);
        try (
                MockedConstruction<KernelProcessor> ignoredKernel = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class))).thenReturn(executionContext));
                MockedConstruction<DatabaseTypeRegistry> ignoredRegistry = mockConstruction(DatabaseTypeRegistry.class,
                        (mock, context) -> when(mock.getDialectDatabaseMetaData()).thenReturn(dialectDatabaseMetaData));
                MockedConstruction<MergeEngine> ignoredMerge = mockConstruction(MergeEngine.class, (mock, context) -> when(mock.merge(anyList(), any(QueryContext.class))).thenReturn(mergedResult));
                MockedStatic<DatabaseTypedSPILoader> spiLoader = mockStatic(DatabaseTypedSPILoader.class);
                MockedStatic<ShardingSphereServiceLoader> serviceLoader = mockStatic(ShardingSphereServiceLoader.class)) {
            spiLoader.when(() -> DatabaseTypedSPILoader.getService(eq(QueryHeaderBuilder.class), any(DatabaseType.class))).thenReturn(queryHeaderBuilder);
            serviceLoader.when(() -> ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class))
                    .thenReturn(advanced ? Collections.singletonList(advancedExecutor) : Collections.emptyList());
            QueryResponseHeader actual = (QueryResponseHeader) engine.execute();
            assertThat(actual.getQueryHeaders().get(0), sameInstance(expectedHeader));
            verify(queryHeaderBuilder, never()).appendProtocolAttributes(any(), any());
            verify(queryHeaderBuilder).appendQueryResultProtocolAttributes(actual.getQueryHeaders(), queryResult);
            QueryResponseCell actualCell = engine.getRowData().getCells().iterator().next();
            assertThat(actualCell.getJdbcType(), is(Types.DATE));
            assertThat(actualCell.getColumnTypeName(), is(Optional.of("DATE")));
            assertThat(actualCell.getData(), sameInstance(expected));
            verify(proxySQLExecutor, times(advanced ? 0 : 1)).execute(executionContext);
        }
    }
    
    private static Stream<Arguments> getQueryResultProtocolAttributeExecutions() {
        return Stream.of(
                Arguments.of("ordinary-disabled", false, false),
                Arguments.of("ordinary-federation-pushdown", true, false),
                Arguments.of("advanced-disabled", false, true));
    }
    
    @Test
    void assertExecuteWithDerivedQueryResult() throws SQLException {
        SelectStatementContext sqlStatementContext = mock(SelectStatementContext.class, RETURNS_DEEP_STUBS);
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).build();
        when(sqlStatementContext.getSqlStatement()).thenReturn(selectStatement);
        when(sqlStatementContext.getTablesContext().getDatabaseNames()).thenReturn(Collections.emptyList());
        when(sqlStatementContext.getTablesContext().getSchemaNames()).thenReturn(Collections.emptyList());
        when(sqlStatementContext.containsDerivedProjections()).thenReturn(true);
        Projection projection = mock(Projection.class);
        when(projection.getColumnName()).thenReturn("order_id");
        when(projection.getColumnLabel()).thenReturn("order_id");
        ProjectionsContext projectionsContext = new ProjectionsContext(0, 0, false, Collections.singleton(projection));
        when(sqlStatementContext.getProjectionsContext()).thenReturn(projectionsContext);
        QueryContext queryContext = createQueryContext(sqlStatementContext, mockDatabase());
        ProxySQLExecutor proxySQLExecutor = mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS);
        SQLFederationEngine sqlFederationEngine = mock(SQLFederationEngine.class);
        when(proxySQLExecutor.getSqlFederationEngine()).thenReturn(sqlFederationEngine);
        when(sqlFederationEngine.decide(any(QueryContext.class), any(RuleMetaData.class))).thenReturn(false);
        when(sqlFederationEngine.isSQLFederationEnabled()).thenReturn(false);
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, queryContext);
        setField(engine, "proxySQLExecutor", proxySQLExecutor);
        ExecutionContext executionContext = mock(ExecutionContext.class, RETURNS_DEEP_STUBS);
        when(executionContext.getExecutionUnits()).thenReturn(Collections.singletonList(mock(ExecutionUnit.class)));
        when(executionContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        QueryResult queryResult = mock(QueryResult.class);
        when(queryResult.getMetaData()).thenReturn(mock(QueryResultMetaData.class));
        when(proxySQLExecutor.execute(executionContext)).thenReturn(Collections.singletonList(queryResult));
        MergedResult mergedResult = mock(MergedResult.class);
        try (
                MockedConstruction<KernelProcessor> mockedKernelProcessor = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class))).thenReturn(executionContext));
                MockedConstruction<DatabaseTypeRegistry> mockedDatabaseTypeRegistry = mockConstruction(DatabaseTypeRegistry.class,
                        (mock, context) -> when(mock.getDialectDatabaseMetaData()).thenReturn(mock(DialectDatabaseMetaData.class)));
                MockedConstruction<MergeEngine> mockedMergeEngine =
                        mockConstruction(MergeEngine.class, (mock, context) -> when(mock.merge(anyList(), any(QueryContext.class))).thenReturn(mergedResult));
                MockedStatic<DatabaseTypedSPILoader> spiLoader = mockStatic(DatabaseTypedSPILoader.class);
                MockedStatic<ShardingSphereServiceLoader> serviceLoader = mockStatic(ShardingSphereServiceLoader.class)) {
            spiLoader.when(() -> DatabaseTypedSPILoader.getService(eq(QueryHeaderBuilder.class), any(DatabaseType.class))).thenReturn(new QueryHeaderBuilderFixture());
            serviceLoader.when(() -> ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class)).thenReturn(Collections.emptyList());
            assertThat(engine.execute(), isA(QueryResponseHeader.class));
            assertThat(mockedKernelProcessor.constructed().size(), is(1));
            assertThat(mockedDatabaseTypeRegistry.constructed().size(), is(1));
            assertThat(mockedMergeEngine.constructed().size(), is(1));
        }
    }
    
    @Test
    void assertExecuteWithImplicitCommit() throws SQLException {
        CloseStatement closeStatement = new CloseStatement(databaseType, null, false);
        SQLStatementContext sqlStatementContext = createSQLStatementContext(closeStatement);
        QueryContext queryContext = createQueryContext(sqlStatementContext, mockDatabase());
        ProxySQLExecutor proxySQLExecutor = mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS);
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, queryContext);
        setField(engine, "proxySQLExecutor", proxySQLExecutor);
        ExecutionContext executionContext = mock(ExecutionContext.class, RETURNS_DEEP_STUBS);
        when(executionContext.getExecutionUnits()).thenReturn(Collections.singletonList(mock(ExecutionUnit.class)));
        when(executionContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        when(proxySQLExecutor.execute(executionContext)).thenReturn(Collections.singletonList(new UpdateResult(1, 0L)));
        DialectDatabaseMetaData dialectDatabaseMetaData = mock(DialectDatabaseMetaData.class);
        DialectTransactionOption dialectTransactionOption = mock(DialectTransactionOption.class);
        when(dialectDatabaseMetaData.getTransactionOption()).thenReturn(dialectTransactionOption);
        when(dialectTransactionOption.getDDLCommitPolicy()).thenReturn(DDLCommitPolicy.COMMIT_CURRENT_TRANSACTION);
        try (
                MockedConstruction<KernelProcessor> mockedKernelProcessor = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class))).thenReturn(executionContext));
                MockedConstruction<DatabaseTypeRegistry> mockedDatabaseTypeRegistry = mockConstruction(DatabaseTypeRegistry.class,
                        (mock, context) -> when(mock.getDialectDatabaseMetaData()).thenReturn(dialectDatabaseMetaData));
                MockedConstruction<ProxyBackendTransactionManager> mockedTransactionManager = mockConstruction(ProxyBackendTransactionManager.class);
                MockedStatic<ShardingSphereServiceLoader> serviceLoader = mockStatic(ShardingSphereServiceLoader.class)) {
            serviceLoader.when(() -> ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class)).thenReturn(Collections.emptyList());
            assertThat(engine.execute(), isA(UpdateResponseHeader.class));
            assertThat(mockedKernelProcessor.constructed().size(), is(1));
            assertThat(mockedDatabaseTypeRegistry.constructed().size(), is(1));
            verify(mockedTransactionManager.constructed().iterator().next()).commit();
        }
    }
    
    @Test
    void assertExecuteWithUpdateResultAndNoAccumulate() throws SQLException {
        SQLStatementContext sqlStatementContext = createSQLStatementContext(InsertStatement.builder().databaseType(databaseType).build());
        when(sqlStatementContext.getTablesContext().getTableNames()).thenReturn(Collections.singleton("t_order"));
        ShardingSphereDatabase database = mockDatabase();
        when(database.getRuleMetaData().getAttributes(DataNodeRuleAttribute.class)).thenReturn(Collections.singleton(mock(DataNodeRuleAttribute.class)));
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(sqlStatementContext, database));
        ProxySQLExecutor proxySQLExecutor = mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS);
        setField(engine, "proxySQLExecutor", proxySQLExecutor);
        ExecutionContext executionContext = mock(ExecutionContext.class, RETURNS_DEEP_STUBS);
        when(executionContext.getExecutionUnits()).thenReturn(Collections.singletonList(mock(ExecutionUnit.class)));
        when(executionContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        when(proxySQLExecutor.execute(executionContext)).thenReturn(Arrays.asList(new UpdateResult(1, 4L), new UpdateResult(2, 5L)));
        try (
                MockedConstruction<KernelProcessor> mockedKernelProcessor = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class))).thenReturn(executionContext));
                MockedConstruction<DatabaseTypeRegistry> mockedDatabaseTypeRegistry = mockConstruction(DatabaseTypeRegistry.class,
                        (mock, context) -> when(mock.getDialectDatabaseMetaData()).thenReturn(mock(DialectDatabaseMetaData.class)));
                MockedStatic<ShardingSphereServiceLoader> serviceLoader = mockStatic(ShardingSphereServiceLoader.class)) {
            serviceLoader.when(() -> ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class)).thenReturn(Collections.emptyList());
            UpdateResponseHeader actual = (UpdateResponseHeader) engine.execute();
            assertThat(actual.getUpdateCount(), is(1L));
            assertThat(mockedKernelProcessor.constructed().size(), is(1));
            assertThat(mockedDatabaseTypeRegistry.constructed().size(), is(1));
        }
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("implicitCommitSkippedCases")
    void assertExecuteWithoutImplicitCommit(final String scenario, final SQLStatement sqlStatement, final String transactionType, final boolean inTransaction,
                                            final int executionUnitCount) throws SQLException {
        assertThat(executeWithImplicitCommitCondition(sqlStatement, transactionType, inTransaction, executionUnitCount), isA(UpdateResponseHeader.class));
    }
    
    private static Collection<Arguments> implicitCommitSkippedCases() {
        DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "FIXTURE");
        return Arrays.asList(
                Arguments.of("singleExecutionUnit", InsertStatement.builder().databaseType(databaseType).build(), "XA", false, 1),
                Arguments.of("localTransaction", InsertStatement.builder().databaseType(databaseType).build(), "LOCAL", false, 2),
                Arguments.of("alreadyInTransaction", InsertStatement.builder().databaseType(databaseType).build(), "XA", true, 2),
                Arguments.of("selectStatement", SelectStatement.builder().databaseType(databaseType).build(), "XA", false, 2),
                Arguments.of("notDMLStatement", new SQLStatement(databaseType), "XA", false, 2));
    }
    
    @Test
    void assertExecuteWithoutImplicitCommitForDDLWhenOptionDisabled() throws SQLException {
        CloseStatement closeStatement = new CloseStatement(databaseType, null, false);
        SQLStatementContext sqlStatementContext = createSQLStatementContext(closeStatement);
        ProxySQLExecutor proxySQLExecutor = mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS);
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(sqlStatementContext, mockDatabase()));
        setField(engine, "proxySQLExecutor", proxySQLExecutor);
        ExecutionContext executionContext = mock(ExecutionContext.class);
        when(executionContext.getExecutionUnits()).thenReturn(Collections.singletonList(mock(ExecutionUnit.class)));
        when(executionContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        when(executionContext.getRouteContext()).thenReturn(new RouteContext());
        when(proxySQLExecutor.execute(executionContext)).thenReturn(Collections.singletonList(new UpdateResult(1, 0L)));
        try (
                MockedConstruction<KernelProcessor> mockedKernelProcessor = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class))).thenReturn(executionContext));
                MockedConstruction<DatabaseTypeRegistry> mockedDatabaseTypeRegistry = mockConstruction(DatabaseTypeRegistry.class,
                        (mock, context) -> when(mock.getDialectDatabaseMetaData()).thenReturn(mock(DialectDatabaseMetaData.class, RETURNS_DEEP_STUBS)));
                MockedConstruction<ProxyBackendTransactionManager> mockedTransactionManager = mockConstruction(ProxyBackendTransactionManager.class);
                MockedStatic<ShardingSphereServiceLoader> serviceLoader = mockStatic(ShardingSphereServiceLoader.class)) {
            serviceLoader.when(() -> ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class)).thenReturn(Collections.emptyList());
            assertThat(engine.execute(), isA(UpdateResponseHeader.class));
            assertThat(mockedKernelProcessor.constructed().size(), is(1));
            assertThat(mockedDatabaseTypeRegistry.constructed().size(), is(1));
            assertTrue(mockedTransactionManager.constructed().isEmpty());
        }
    }
    
    private DatabaseProxyConnector createDatabaseProxyConnector(final JDBCDriverType driverType, final QueryContext queryContext) {
        DatabaseProxyConnector result = new StandardDatabaseProxyConnector(driverType, queryContext, databaseConnectionManager);
        databaseConnectionManager.add(result);
        return result;
    }
    
    private QueryContext createQueryContext(final SQLStatementContext sqlStatementContext, final ShardingSphereDatabase database) {
        ConnectionContext connectionContext = mock(ConnectionContext.class);
        when(connectionContext.getCurrentDatabaseName()).thenReturn(Optional.of("foo_db"));
        ShardingSphereMetaData metaData = mock(ShardingSphereMetaData.class);
        when(metaData.containsDatabase("foo_db")).thenReturn(true);
        when(metaData.getDatabase("foo_db")).thenReturn(database);
        return new QueryContext(sqlStatementContext, "schemaName", Collections.emptyList(), new HintValueContext(), connectionContext, metaData);
    }
    
    private ResponseHeader executeWithImplicitCommitCondition(final SQLStatement sqlStatement, final String transactionType, final boolean inTransaction,
                                                              final int executionUnitCount) throws SQLException {
        when(databaseConnectionManager.getConnectionSession().isAutoCommit()).thenReturn(true);
        when(databaseConnectionManager.getConnectionSession().getConnectionContext().getTransactionContext().getTransactionType()).thenReturn(Optional.of(transactionType));
        when(databaseConnectionManager.getConnectionSession().getTransactionStatus().isInTransaction()).thenReturn(inTransaction);
        SQLStatementContext sqlStatementContext = createSQLStatementContext(sqlStatement);
        ShardingSphereDatabase database = mockDatabase();
        when(database.getResourceMetaData().getStorageUnits().get("foo_ds").getStorageType()).thenReturn(databaseType);
        QueryContext queryContext = createQueryContext(sqlStatementContext, database);
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, queryContext);
        ProxySQLExecutor proxySQLExecutor = mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS);
        setField(engine, "proxySQLExecutor", proxySQLExecutor);
        ExecutionContext executionContext = mock(ExecutionContext.class);
        when(executionContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        when(executionContext.getExecutionUnits()).thenReturn(IntStream.range(0, executionUnitCount)
                .mapToObj(index -> new ExecutionUnit("foo_ds", new SQLUnit("SELECT id FROM foo_table", Collections.emptyList()))).collect(Collectors.toList()));
        when(proxySQLExecutor.execute(executionContext)).thenReturn(Collections.singletonList(new UpdateResult(1, 0L)));
        try (
                MockedConstruction<KernelProcessor> ignoredKernelProcessor = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class))).thenReturn(executionContext));
                MockedConstruction<DatabaseTypeRegistry> ignoredDatabaseTypeRegistry = mockConstruction(DatabaseTypeRegistry.class,
                        (mock, context) -> when(mock.getDialectDatabaseMetaData()).thenReturn(mock(DialectDatabaseMetaData.class)));
                MockedConstruction<ProxyBackendTransactionManager> mockedTransactionManager = mockConstruction(ProxyBackendTransactionManager.class);
                MockedStatic<ShardingSphereServiceLoader> serviceLoader = mockStatic(ShardingSphereServiceLoader.class)) {
            serviceLoader.when(() -> ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class)).thenReturn(Collections.emptyList());
            ResponseHeader result = engine.execute();
            assertTrue(mockedTransactionManager.constructed().isEmpty());
            return result;
        }
    }
    
    @Test
    void assertAddStatementCorrectly() throws SQLException {
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(createSQLStatementContext(new SQLStatement(databaseType)), mockDatabase()));
        engine.add(statement);
        engine.close();
        verify(statement).cancel();
        verify(statement).close();
    }
    
    @Test
    void assertAddResultSetCorrectly() throws SQLException {
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(createSQLStatementContext(new SQLStatement(databaseType)), mockDatabase()));
        engine.add(resultSet);
        engine.close();
        verify(resultSet).close();
    }
    
    @Test
    void assertCloseCorrectly() throws SQLException {
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(createSQLStatementContext(new SQLStatement(databaseType)), mockDatabase()));
        engine.add(resultSet);
        engine.add(statement);
        engine.close();
        engine.close();
        verify(resultSet).close();
        verify(statement).cancel();
        verify(statement).close();
    }
    
    @Test
    void assertCloseWithClosedStatement() throws SQLException {
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(createSQLStatementContext(new SQLStatement(databaseType)), mockDatabase()));
        when(statement.isClosed()).thenReturn(true);
        doThrow(new SQLException("Statement is closed")).when(statement).cancel();
        engine.add(statement);
        engine.close();
        verify(statement, never()).cancel();
        verify(statement).close();
    }
    
    @Test
    void assertCloseWithStatementClosedCheckFailure() throws SQLException {
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(createSQLStatementContext(new SQLStatement(databaseType)), mockDatabase()));
        when(statement.isClosed()).thenThrow(new SQLException("Statement state"));
        SQLException expected = new SQLException("Statement");
        doThrow(expected).when(statement).close();
        engine.add(statement);
        SQLException actual = assertThrows(SQLException.class, engine::close);
        verify(statement).cancel();
        verify(statement).close();
        assertThat(actual.getNextException(), sameInstance(expected));
        assertNull(actual.getNextException().getNextException());
    }
    
    @Test
    void assertCloseSkipCachedPreparedStatement() throws SQLException {
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(createSQLStatementContext(new SQLStatement(databaseType)), mockDatabase()));
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        engine.add(preparedStatement);
        when(databaseConnectionManager.getConnectionSession().getPreparedStatementCacheContext().contains(preparedStatement)).thenReturn(true, false);
        engine.close();
        engine.close();
        verify(preparedStatement, never()).cancel();
        verify(preparedStatement, never()).close();
    }
    
    @Test
    void assertCloseResultSetsWithExceptionThrown() throws SQLException {
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(createSQLStatementContext(new SQLStatement(databaseType)), mockDatabase()));
        SQLException sqlExceptionByResultSet = new SQLException("ResultSet");
        doThrow(sqlExceptionByResultSet).when(resultSet).close();
        engine.add(resultSet);
        SQLException sqlExceptionByStatement = new SQLException("Statement");
        doThrow(sqlExceptionByStatement).when(statement).close();
        engine.add(statement);
        SQLException actual = null;
        try {
            engine.close();
        } catch (final SQLException ex) {
            actual = ex;
        }
        verify(resultSet).close();
        verify(statement).close();
        assertNotNull(actual);
        assertThat(actual.getNextException(), is(sqlExceptionByResultSet));
        assertThat(actual.getNextException().getNextException(), is(sqlExceptionByStatement));
    }
    
    @Test
    void assertNext() throws SQLException {
        assertFalse(createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(createSQLStatementContext(new SQLStatement(databaseType)), mockDatabase())).next());
    }
    
    @Test
    void assertNextWithMergedResult() throws SQLException {
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(createSQLStatementContext(new SQLStatement(databaseType)), mockDatabase()));
        MergedResult mergedResult = mock(MergedResult.class);
        when(mergedResult.next()).thenReturn(true);
        setField(engine, "mergedResult", mergedResult);
        assertTrue(engine.next());
        verify(mergedResult).next();
    }
    
    @Test
    void assertNextWithMergedResultNoMoreData() throws SQLException {
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(createSQLStatementContext(new SQLStatement(databaseType)), mockDatabase()));
        MergedResult mergedResult = mock(MergedResult.class);
        when(mergedResult.next()).thenReturn(false);
        setField(engine, "mergedResult", mergedResult);
        assertFalse(engine.next());
        verify(mergedResult).next();
    }
    
    @Test
    void assertCloseWithSQLExceptionThrownBySQLFederationEngine() throws SQLException {
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(createSQLStatementContext(new SQLStatement(databaseType)), mockDatabase()));
        ProxySQLExecutor proxySQLExecutor = mock(ProxySQLExecutor.class);
        SQLFederationEngine sqlFederationEngine = mock(SQLFederationEngine.class);
        when(proxySQLExecutor.getSqlFederationEngine()).thenReturn(sqlFederationEngine);
        SQLException expected = new SQLException("SQLFederationEngine");
        doThrow(expected).when(sqlFederationEngine).close();
        setField(engine, "proxySQLExecutor", proxySQLExecutor);
        SQLException actual = null;
        try {
            engine.close();
        } catch (final SQLException ex) {
            actual = ex;
        }
        assertNotNull(actual);
        assertThat(actual.getNextException(), is(expected));
        verify(sqlFederationEngine).close();
    }
    
    @Test
    void assertCloseWithNullSQLFederationEngine() throws SQLException {
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(createSQLStatementContext(new SQLStatement(databaseType)), mockDatabase()));
        ProxySQLExecutor proxySQLExecutor = mock(ProxySQLExecutor.class);
        when(proxySQLExecutor.getSqlFederationEngine()).thenReturn(null);
        setField(engine, "proxySQLExecutor", proxySQLExecutor);
        engine.close();
        verify(proxySQLExecutor).getSqlFederationEngine();
    }
    
    @Test
    void assertExecuteWithExplicitAutoIncrementValueShouldNotReturnGeneratedKey() throws SQLException {
        InsertStatementContext sqlStatementContext = mock(InsertStatementContext.class, RETURNS_DEEP_STUBS);
        InsertStatement insertStatement = InsertStatement.builder().databaseType(databaseType).build();
        when(sqlStatementContext.getSqlStatement()).thenReturn(insertStatement);
        when(sqlStatementContext.getTablesContext().getDatabaseNames()).thenReturn(Collections.emptyList());
        when(sqlStatementContext.getTablesContext().getSchemaNames()).thenReturn(Collections.emptyList());
        when(sqlStatementContext.getTablesContext().getTableNames()).thenReturn(Collections.singleton("t_order"));
        
        GeneratedKeyContext generatedKeyContext = new GeneratedKeyContext("order_id", false);
        generatedKeyContext.setSupportAutoIncrement(true);
        generatedKeyContext.getGeneratedValues().add(-3L);
        when(sqlStatementContext.getGeneratedKeyContext()).thenReturn(Optional.of(generatedKeyContext));
        
        DataNodeRuleAttribute dataNodeRuleAttribute = mock(DataNodeRuleAttribute.class);
        when(dataNodeRuleAttribute.isNeedAccumulate(any())).thenReturn(true);
        
        ShardingSphereDatabase database = mockDatabase();
        when(database.getRuleMetaData().getAttributes(DataNodeRuleAttribute.class)).thenReturn(Collections.singleton(dataNodeRuleAttribute));
        
        DatabaseProxyConnector engine = createDatabaseProxyConnector(JDBCDriverType.STATEMENT, createQueryContext(sqlStatementContext, database));
        setField(engine, "proxySQLExecutor", mock(ProxySQLExecutor.class, RETURNS_DEEP_STUBS));
        
        ExecutionContext executionContext = mock(ExecutionContext.class, RETURNS_DEEP_STUBS);
        when(executionContext.getExecutionUnits()).thenReturn(Collections.singletonList(mock(ExecutionUnit.class)));
        when(executionContext.getSqlStatementContext()).thenReturn(sqlStatementContext);
        when(executionContext.getRouteContext().getRouteUnits()).thenReturn(Collections.emptyList());
        
        AdvancedProxySQLExecutor advancedProxySQLExecutor = mock(AdvancedProxySQLExecutor.class);
        when(advancedProxySQLExecutor.execute(any(ExecutionContext.class), any(ContextManager.class), any(ShardingSphereDatabase.class), any(DatabaseProxyConnector.class)))
                .thenReturn(Collections.singletonList(new UpdateResult(1, 0L)));
        
        try (
                MockedConstruction<KernelProcessor> mockedKernelProcessor = mockConstruction(KernelProcessor.class,
                        (mock, context) -> when(mock.generateExecutionContext(any(QueryContext.class), any(RuleMetaData.class), any(ConfigurationProperties.class))).thenReturn(executionContext));
                MockedConstruction<DatabaseTypeRegistry> mockedDatabaseTypeRegistry = mockConstruction(DatabaseTypeRegistry.class,
                        (mock, context) -> when(mock.getDialectDatabaseMetaData()).thenReturn(mock(DialectDatabaseMetaData.class)));
                MockedConstruction<PushDownMetaDataRefreshEngine> mockedPushDownMetaDataRefreshEngine = mockConstruction(PushDownMetaDataRefreshEngine.class,
                        (mock, context) -> when(mock.isNeedRefresh()).thenReturn(true));
                MockedStatic<ShardingSphereServiceLoader> serviceLoader = mockStatic(ShardingSphereServiceLoader.class)) {
            serviceLoader.when(() -> ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class))
                    .thenReturn(Collections.singleton(advancedProxySQLExecutor));
            
            UpdateResponseHeader actual = (UpdateResponseHeader) engine.execute();
            assertThat(actual.getUpdateCount(), is(1L));
            assertThat(actual.getLastInsertId(), is(0L));
            assertThat(mockedKernelProcessor.constructed().size(), is(1));
            assertThat(mockedDatabaseTypeRegistry.constructed().size(), is(1));
            assertThat(mockedPushDownMetaDataRefreshEngine.constructed().size(), is(1));
        }
    }
    
    private SQLStatementContext createSQLStatementContext(final SQLStatement sqlStatement) {
        SQLStatementContext result = mock(SQLStatementContext.class, RETURNS_DEEP_STUBS);
        when(result.getSqlStatement()).thenReturn(sqlStatement);
        when(result.getTablesContext().getDatabaseNames()).thenReturn(Collections.emptyList());
        when(result.getTablesContext().getSchemaNames()).thenReturn(Collections.emptyList());
        when(result.getTablesContext().getTableNames()).thenReturn(Collections.emptyList());
        return result;
    }
    
    @SneakyThrows(ReflectiveOperationException.class)
    private void setField(final DatabaseProxyConnector target, final String fieldName, final Object value) {
        Plugins.getMemberAccessor().set(StandardDatabaseProxyConnector.class.getDeclaredField(fieldName), target, value);
    }
    
    private static final class FederationQueryFixture {
        
        private final JDBCDriverType driverType;
        
        private final ConnectionMode connectionMode;
        
        private final ArgumentCaptor<ProxyJDBCExecutorCallback> callbackCaptor = ArgumentCaptor.forClass(ProxyJDBCExecutorCallback.class);
        
        private final Date expected = Date.valueOf("2000-01-01");
        
        private final String sql = "SELECT foo_date FROM foo_table";
        
        private final Statement statement;
        
        private FederationQueryFixture(final JDBCDriverType driverType, final ConnectionMode connectionMode) throws SQLException {
            this.driverType = driverType;
            this.connectionMode = connectionMode;
            ResultSet resultSet = mock(ResultSet.class, RETURNS_DEEP_STUBS);
            when(resultSet.getMetaData().getColumnCount()).thenReturn(1);
            when(resultSet.getMetaData().getColumnType(1)).thenReturn(Types.DATE);
            when(resultSet.getMetaData().getColumnTypeName(1)).thenReturn("DATE");
            if (ConnectionMode.MEMORY_STRICTLY == connectionMode) {
                when(resultSet.getObject(1)).thenReturn(expected);
            } else {
                when(resultSet.getDate(1)).thenReturn(expected);
            }
            when(resultSet.next()).thenReturn(true, false);
            statement = JDBCDriverType.STATEMENT == driverType ? mock(Statement.class) : mock(PreparedStatement.class);
            if (JDBCDriverType.STATEMENT == driverType) {
                when(statement.execute(sql, Statement.NO_GENERATED_KEYS)).thenReturn(true);
            } else {
                when(((PreparedStatement) statement).execute()).thenReturn(true);
            }
            when(statement.getResultSet()).thenReturn(resultSet);
        }
        
        private static Stream<Arguments> getExecutions() throws SQLException {
            return Stream.of(
                    Arguments.of(new FederationQueryFixture(JDBCDriverType.STATEMENT, ConnectionMode.MEMORY_STRICTLY)),
                    Arguments.of(new FederationQueryFixture(JDBCDriverType.STATEMENT, ConnectionMode.CONNECTION_STRICTLY)),
                    Arguments.of(new FederationQueryFixture(JDBCDriverType.PREPARED_STATEMENT, ConnectionMode.MEMORY_STRICTLY)),
                    Arguments.of(new FederationQueryFixture(JDBCDriverType.PREPARED_STATEMENT, ConnectionMode.CONNECTION_STRICTLY)));
        }
        
        @Override
        public String toString() {
            return driverType + ", " + connectionMode;
        }
    }
}
