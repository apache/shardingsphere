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

import org.apache.shardingsphere.database.connector.core.metadata.database.metadata.DialectDatabaseMetaData;
import org.apache.shardingsphere.database.connector.core.metadata.database.metadata.option.transaction.DDLCommitPolicy;
import org.apache.shardingsphere.database.connector.core.metadata.database.metadata.option.transaction.DialectTransactionOption;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.connector.core.type.DatabaseTypeRegistry;
import org.apache.shardingsphere.driver.jdbc.core.resultset.ShardingSphereResultSetMetaData;
import org.apache.shardingsphere.driver.jdbc.core.resultset.ShardingSphereResultSetUtils;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.binder.context.segment.insert.keygen.GeneratedKeyContext;
import org.apache.shardingsphere.infra.binder.context.segment.insert.keygen.GeneratedKeyRowResolver;
import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.ddl.CursorHeldSQLStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.ddl.CursorStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.InsertStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.SelectStatementContext;
import org.apache.shardingsphere.infra.config.props.ConfigurationPropertyKey;
import org.apache.shardingsphere.infra.connection.kernel.KernelProcessor;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.apache.shardingsphere.infra.exception.kernel.metadata.resource.storageunit.EmptyStorageUnitException;
import org.apache.shardingsphere.infra.exception.kernel.metadata.rule.EmptyRuleException;
import org.apache.shardingsphere.infra.executor.checker.PushDownSQLExecutionCheckEngine;
import org.apache.shardingsphere.infra.executor.sql.context.ExecutionContext;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.SQLExecutorExceptionHandler;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.driver.jdbc.JDBCExecutionUnit;
import org.apache.shardingsphere.infra.executor.sql.execute.result.ExecuteResult;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.QueryResult;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.impl.driver.jdbc.type.stream.JDBCStreamQueryResult;
import org.apache.shardingsphere.infra.executor.sql.execute.result.update.UpdateResult;
import org.apache.shardingsphere.infra.executor.sql.prepare.driver.DriverExecutionPrepareEngine;
import org.apache.shardingsphere.infra.executor.sql.prepare.driver.jdbc.JDBCDriverType;
import org.apache.shardingsphere.infra.executor.sql.prepare.driver.jdbc.StatementOption;
import org.apache.shardingsphere.infra.merge.MergeEngine;
import org.apache.shardingsphere.infra.merge.result.MergedResult;
import org.apache.shardingsphere.infra.merge.result.impl.stream.IteratorStreamMergedResult;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.schema.util.SystemSchemaUtils;
import org.apache.shardingsphere.infra.route.context.RouteContext;
import org.apache.shardingsphere.infra.route.context.RouteUnit;
import org.apache.shardingsphere.infra.rule.attribute.datanode.DataNodeRuleAttribute;
import org.apache.shardingsphere.infra.session.connection.cursor.CursorConnectionContext;
import org.apache.shardingsphere.infra.session.query.QueryContext;
import org.apache.shardingsphere.infra.spi.ShardingSphereServiceLoader;
import org.apache.shardingsphere.mode.manager.ContextManager;
import org.apache.shardingsphere.mode.metadata.MetaDataContexts;
import org.apache.shardingsphere.mode.metadata.refresher.federation.FederationMetaDataRefreshEngine;
import org.apache.shardingsphere.mode.metadata.refresher.pushdown.PushDownMetaDataRefreshEngine;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.executor.callback.ProxyJDBCExecutorCallback;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.executor.callback.ProxyJDBCExecutorCallbackFactory;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.statement.JDBCBackendStatement;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.transaction.ProxyBackendTransactionManager;
import org.apache.shardingsphere.proxy.backend.context.ProxyContext;
import org.apache.shardingsphere.proxy.backend.response.data.QueryResponseCell;
import org.apache.shardingsphere.proxy.backend.response.data.QueryResponseRow;
import org.apache.shardingsphere.proxy.backend.response.header.ResponseHeader;
import org.apache.shardingsphere.proxy.backend.response.header.query.QueryHeader;
import org.apache.shardingsphere.proxy.backend.response.header.query.QueryHeaderBuilderEngine;
import org.apache.shardingsphere.proxy.backend.response.header.query.QueryResponseHeader;
import org.apache.shardingsphere.proxy.backend.response.header.update.UpdateResponseHeader;
import org.apache.shardingsphere.sql.parser.statement.core.segment.ddl.cursor.CursorNameSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.attribute.type.CursorSQLStatementAttribute;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.ddl.CloseStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.ddl.DDLStatement;
import org.apache.shardingsphere.sqlfederation.context.SQLFederationContext;

import java.math.BigInteger;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Standard database proxy connector.
 */
public final class StandardDatabaseProxyConnector implements DatabaseProxyConnector {
    
    private final JDBCDriverType driverType;
    
    private final QueryContext queryContext;
    
    private final ProxyDatabaseConnectionManager databaseConnectionManager;
    
    private final ContextManager contextManager;
    
    private final ShardingSphereDatabase database;
    
    private final boolean containsDerivedProjections;
    
    private final ProxySQLExecutor proxySQLExecutor;
    
    private final Collection<Statement> cachedStatements = Collections.newSetFromMap(new ConcurrentHashMap<>());
    
    private final Collection<ResultSet> cachedResultSets = Collections.newSetFromMap(new ConcurrentHashMap<>());
    
    private List<QueryHeader> queryHeaders;
    
    private MergedResult mergedResult;
    
    public StandardDatabaseProxyConnector(final JDBCDriverType driverType, final QueryContext queryContext, final ProxyDatabaseConnectionManager databaseConnectionManager) {
        this.driverType = driverType;
        this.queryContext = queryContext;
        this.databaseConnectionManager = databaseConnectionManager;
        contextManager = ProxyContext.getInstance().getContextManager();
        database = queryContext.getUsedDatabase();
        SQLStatementContext sqlStatementContext = queryContext.getSqlStatementContext();
        checkBackendReady(sqlStatementContext);
        containsDerivedProjections = sqlStatementContext instanceof SelectStatementContext && ((SelectStatementContext) sqlStatementContext).containsDerivedProjections();
        if (sqlStatementContext.getSqlStatement().getAttributes().findAttribute(CursorSQLStatementAttribute.class).isPresent()) {
            prepareCursorStatementContext(sqlStatementContext);
        }
        proxySQLExecutor = new ProxySQLExecutor(driverType, databaseConnectionManager, this, sqlStatementContext);
    }
    
    private void checkBackendReady(final SQLStatementContext sqlStatementContext) {
        boolean isSystemSchema = SystemSchemaUtils.containsSystemSchema(sqlStatementContext.getSqlStatement().getDatabaseType(), sqlStatementContext.getTablesContext().getSchemaNames(), database);
        ShardingSpherePreconditions.checkState(isSystemSchema || database.containsDataSource(), () -> new EmptyStorageUnitException(database.getName()));
        ShardingSpherePreconditions.checkState(isSystemSchema || database.isComplete(), () -> new EmptyRuleException(database.getName()));
    }
    
    private void prepareCursorStatementContext(final SQLStatementContext sqlStatementContext) {
        Optional<CursorNameSegment> cursorName = sqlStatementContext.getSqlStatement().getAttributes().getAttribute(CursorSQLStatementAttribute.class).getCursorName();
        cursorName.ifPresent(optional -> prepareCursorStatementContext(sqlStatementContext, optional.getIdentifier().getValue().toLowerCase()));
        if (sqlStatementContext.getSqlStatement() instanceof CloseStatement && ((CloseStatement) sqlStatementContext.getSqlStatement()).isCloseAll()) {
            databaseConnectionManager.getConnectionSession().getConnectionContext().clearCursorContext();
        }
    }
    
    private void prepareCursorStatementContext(final SQLStatementContext sqlStatementContext, final String cursorName) {
        CursorConnectionContext cursorContext = databaseConnectionManager.getConnectionSession().getConnectionContext().getCursorContext();
        if (sqlStatementContext instanceof CursorStatementContext) {
            cursorContext.getCursorStatementContexts().put(cursorName, (CursorStatementContext) sqlStatementContext);
        }
        if (sqlStatementContext instanceof CursorHeldSQLStatementContext) {
            ShardingSpherePreconditions.checkContainsKey(
                    cursorContext.getCursorStatementContexts(), cursorName, () -> new IllegalArgumentException(String.format("Cursor %s does not exist.", cursorName)));
            ((CursorHeldSQLStatementContext) sqlStatementContext).setCursorStatementContext(cursorContext.getCursorStatementContexts().get(cursorName));
        }
        if (sqlStatementContext.getSqlStatement() instanceof CloseStatement) {
            cursorContext.removeCursor(cursorName);
        }
    }
    
    @Override
    public void add(final Statement statement) {
        cachedStatements.add(statement);
    }
    
    @Override
    public void add(final ResultSet resultSet) {
        cachedResultSets.add(resultSet);
    }
    
    @Override
    public ResponseHeader execute() throws SQLException {
        if (proxySQLExecutor.getSqlFederationEngine().decide(queryContext, contextManager.getMetaDataContexts().getMetaData().getGlobalRuleMetaData())) {
            return doExecuteFederation();
        }
        FederationMetaDataRefreshEngine federationMetaDataRefreshEngine = new FederationMetaDataRefreshEngine(queryContext.getSqlStatementContext());
        if (proxySQLExecutor.getSqlFederationEngine().isSQLFederationEnabled() && federationMetaDataRefreshEngine.isNeedRefresh()) {
            federationMetaDataRefreshEngine.refresh(contextManager.getPersistServiceFacade().getModeFacade().getMetaDataManagerService(), database);
            return new UpdateResponseHeader(queryContext.getSqlStatementContext().getSqlStatement());
        }
        ExecutionContext executionContext = generateExecutionContext();
        return ProxyBackendTransactionManager.isNeedImplicitCommitTransaction(databaseConnectionManager.getConnectionSession(),
                queryContext.getSqlStatementContext().getSqlStatement(), executionContext.getExecutionUnits().size() > 1)
                        ? ProxyBackendTransactionManager.executeWithImplicitCommitTransaction(databaseConnectionManager, database, () -> doExecute(executionContext))
                        : doExecute(executionContext);
    }
    
    private ExecutionContext generateExecutionContext() {
        ShardingSphereMetaData metaData = contextManager.getMetaDataContexts().getMetaData();
        return new KernelProcessor().generateExecutionContext(queryContext, metaData.getGlobalRuleMetaData(), metaData.getProps());
    }
    
    @HighFrequencyInvocation
    private ResponseHeader doExecute(final ExecutionContext executionContext) throws SQLException {
        if (executionContext.getExecutionUnits().isEmpty()) {
            return new UpdateResponseHeader(queryContext.getSqlStatementContext().getSqlStatement());
        }
        new PushDownSQLExecutionCheckEngine().check(database, executionContext);
        proxySQLExecutor.checkExecutePrerequisites(executionContext.getSqlStatementContext());
        Collection<AdvancedProxySQLExecutor> advancedExecutors = ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class);
        List<ExecuteResult> executeResults = advancedExecutors.isEmpty()
                ? proxySQLExecutor.execute(executionContext)
                : advancedExecutors.iterator().next().execute(executionContext, contextManager, database, this);
        if (isCurrentTransactionCommitRequired(queryContext.getSqlStatementContext().getSqlStatement())) {
            ProxyBackendTransactionManager transactionManager = new ProxyBackendTransactionManager(databaseConnectionManager);
            transactionManager.commit();
        }
        PushDownMetaDataRefreshEngine pushDownMetaDataRefreshEngine = new PushDownMetaDataRefreshEngine(queryContext.getSqlStatementContext());
        if (pushDownMetaDataRefreshEngine.isNeedRefresh()) {
            pushDownMetaDataRefreshEngine.refresh(contextManager.getPersistServiceFacade().getModeFacade().getMetaDataManagerService(),
                    database, contextManager.getMetaDataContexts().getMetaData().getProps(), executionContext.getRouteContext().getRouteUnits());
        }
        Object executeResultSample = executeResults.iterator().next();
        if (executeResultSample instanceof QueryResult) {
            List<QueryResult> queryResults = new ArrayList<>(executeResults.size());
            for (ExecuteResult each : executeResults) {
                queryResults.add((QueryResult) each);
            }
            return processExecuteQuery(queryContext.getSqlStatementContext(), queryResults, (QueryResult) executeResultSample);
        }
        Collection<UpdateResult> updateResults = new ArrayList<>(executeResults.size());
        for (ExecuteResult each : executeResults) {
            updateResults.add((UpdateResult) each);
        }
        return processExecuteUpdate(updateResults, executionContext.getRouteContext());
    }
    
    private boolean isCurrentTransactionCommitRequired(final SQLStatement sqlStatement) {
        DialectTransactionOption transactionOption = new DatabaseTypeRegistry(sqlStatement.getDatabaseType()).getDialectDatabaseMetaData().getTransactionOption();
        return !databaseConnectionManager.getConnectionSession().isAutoCommit() && sqlStatement instanceof DDLStatement
                && DDLCommitPolicy.COMMIT_CURRENT_TRANSACTION == transactionOption.getDDLCommitPolicy();
    }
    
    private ResponseHeader doExecuteFederation() throws SQLException {
        SQLStatement sqlStatement = queryContext.getSqlStatementContext().getSqlStatement();
        DialectDatabaseMetaData dialectDatabaseMetaData = new DatabaseTypeRegistry(sqlStatement.getDatabaseType()).getDialectDatabaseMetaData();
        boolean isReturnGeneratedKeys = ProxySQLExecutor.isReturnGeneratedKeys(queryContext.getSqlStatementContext(), dialectDatabaseMetaData, queryContext.getParameters());
        DatabaseType protocolType = database.getProtocolType();
        ProxyJDBCExecutorCallback callback = ProxyJDBCExecutorCallbackFactory.newInstance(driverType, protocolType, database.getResourceMetaData(),
                sqlStatement, this, isReturnGeneratedKeys, SQLExecutorExceptionHandler.isExceptionThrown(), true, ignored -> Optional.empty());
        DriverExecutionPrepareEngine<JDBCExecutionUnit, Connection> prepareEngine = createDriverExecutionPrepareEngine(isReturnGeneratedKeys, contextManager.getMetaDataContexts());
        SQLFederationContext context = new SQLFederationContext(false, queryContext, contextManager.getMetaDataContexts().getMetaData(),
                databaseConnectionManager.getConnectionSession().getProcessId());
        return processExecuteQueryFederation(proxySQLExecutor.getSqlFederationEngine().executeQuery(prepareEngine, callback, context));
    }
    
    private DriverExecutionPrepareEngine<JDBCExecutionUnit, Connection> createDriverExecutionPrepareEngine(final boolean isReturnGeneratedKeys, final MetaDataContexts metaData) {
        int maxConnectionsSizePerQuery = metaData.getMetaData().getProps().<Integer>getValue(ConfigurationPropertyKey.MAX_CONNECTIONS_SIZE_PER_QUERY);
        JDBCBackendStatement statementManager = (JDBCBackendStatement) databaseConnectionManager.getConnectionSession().getStatementManager();
        return new DriverExecutionPrepareEngine<>(driverType, maxConnectionsSizePerQuery, databaseConnectionManager, statementManager,
                new StatementOption(isReturnGeneratedKeys), database.getRuleMetaData().getRules(), metaData.getMetaData());
    }
    
    private ResponseHeader processExecuteQueryFederation(final ResultSet resultSet) throws SQLException {
        ShardingSphereResultSetMetaData resultSetMetaData = new ShardingSphereResultSetMetaData(resultSet.getMetaData(), database, queryContext.getSqlStatementContext());
        int columnCount = resultSetMetaData.getColumnCount();
        queryHeaders = new ArrayList<>(columnCount);
        QueryHeaderBuilderEngine queryHeaderBuilderEngine = new QueryHeaderBuilderEngine(null == database ? null : database.getProtocolType());
        for (int columnIndex = 1; columnIndex <= columnCount; columnIndex++) {
            queryHeaders.add(queryHeaderBuilderEngine.build(resultSetMetaData, database, columnIndex));
        }
        mergedResult = new IteratorStreamMergedResult(Collections.singletonList(new JDBCStreamQueryResult(resultSet)));
        return new QueryResponseHeader(queryHeaders);
    }
    
    private QueryResponseHeader processExecuteQuery(final SQLStatementContext sqlStatementContext, final List<QueryResult> queryResults, final QueryResult queryResultSample) throws SQLException {
        queryHeaders = createQueryHeaders(sqlStatementContext, queryResultSample);
        mergedResult = mergeQuery(queryResults);
        return new QueryResponseHeader(queryHeaders);
    }
    
    private List<QueryHeader> createQueryHeaders(final SQLStatementContext sqlStatementContext, final QueryResult queryResultSample) throws SQLException {
        int columnCount = getColumnCount(sqlStatementContext, queryResultSample);
        List<QueryHeader> result = new ArrayList<>(columnCount);
        QueryHeaderBuilderEngine queryHeaderBuilderEngine = new QueryHeaderBuilderEngine(database.getProtocolType());
        ShardingSphereResultSetMetaData resultSetMetaData = new ShardingSphereResultSetMetaData(queryResultSample.getMetaData().getResultSetMetaData(), database, sqlStatementContext);
        for (int columnIndex = 1; columnIndex <= columnCount; columnIndex++) {
            result.add(queryHeaderBuilderEngine.build(sqlStatementContext, resultSetMetaData, database, columnIndex));
        }
        Optional<ResultSet> jdbcResultSet = queryResultSample.getJDBCResultSet();
        if (jdbcResultSet.isPresent()) {
            queryHeaderBuilderEngine.appendProtocolAttributes(result, jdbcResultSet.get());
        }
        queryHeaderBuilderEngine.appendQueryResultProtocolAttributes(result, queryResultSample);
        return result;
    }
    
    private int getColumnCount(final SQLStatementContext sqlStatementContext, final QueryResult queryResultSample) throws SQLException {
        return containsDerivedProjections
                ? ShardingSphereResultSetUtils.getVisibleColumnCount((SelectStatementContext) sqlStatementContext, queryResultSample.getMetaData().getResultSetMetaData())
                : queryResultSample.getMetaData().getColumnCount();
    }
    
    private MergedResult mergeQuery(final List<QueryResult> queryResults) throws SQLException {
        MergeEngine mergeEngine = new MergeEngine(contextManager.getMetaDataContexts().getMetaData(),
                database, contextManager.getMetaDataContexts().getMetaData().getProps(), databaseConnectionManager.getConnectionSession().getConnectionContext());
        return mergeEngine.merge(queryResults, queryContext);
    }
    
    private UpdateResponseHeader processExecuteUpdate(final Collection<UpdateResult> updateResults, final RouteContext routeContext) {
        Optional<GeneratedKeyContext> generatedKeyContext = queryContext.getSqlStatementContext() instanceof InsertStatementContext
                ? ((InsertStatementContext) queryContext.getSqlStatementContext()).getGeneratedKeyContext()
                : Optional.empty();
        Collection<Comparable<?>> autoIncrementGeneratedValues = generatedKeyContext.filter(GeneratedKeyContext::isSupportAutoIncrement)
                .filter(GeneratedKeyContext::isGenerated)
                .map(GeneratedKeyContext::getGeneratedValues).orElseGet(Collections::emptyList);
        
        DatabaseType protocolType = database.getProtocolType();
        boolean insertValueSplit = !routeContext.getRouteUnitInsertValueIndexes().isEmpty();
        boolean isMySQL = "MySQL".equals(protocolType.getTrunkDatabaseType().orElse(protocolType).getType());
        UpdateResponseHeader result;
        if (isMySQL && insertValueSplit) {
            Set<Integer> autoIncrementRowIndexes = queryContext.getSqlStatementContext() instanceof InsertStatementContext
                    ? GeneratedKeyRowResolver.resolveAutoIncrementRowIndexes((InsertStatementContext) queryContext.getSqlStatementContext()).orElse(Collections.emptySet())
                    : Collections.emptySet();
            result = new UpdateResponseHeader(queryContext.getSqlStatementContext().getSqlStatement(), updateResults,
                    getSplitLastInsertId(updateResults, autoIncrementGeneratedValues, routeContext, autoIncrementRowIndexes));
        } else {
            Collection<Comparable<?>> generatedValues = isMySQL
                    ? Collections.singletonList(getLastInsertId(updateResults, autoIncrementGeneratedValues))
                    : autoIncrementGeneratedValues;
            result = new UpdateResponseHeader(queryContext.getSqlStatementContext().getSqlStatement(), updateResults, generatedValues);
        }
        if (isNeedAccumulate() || insertValueSplit) {
            result.mergeUpdateCount();
        }
        return result;
    }
    
    private long getSplitLastInsertId(final Collection<UpdateResult> updateResults, final Collection<Comparable<?>> generatedValues, final RouteContext routeContext,
                                      final Set<Integer> autoIncrementRowIndexes) {
        List<RouteUnit> orderedRouteUnits = getOrderedRouteUnits(routeContext);
        List<UpdateResult> orderedUpdateResults = new ArrayList<>(updateResults);
        if (orderedRouteUnits.size() != orderedUpdateResults.size()) {
            return getLastInsertId(updateResults, generatedValues);
        }
        Number[] generatedKeysByRow = getFirstGeneratedKeysByRow(orderedRouteUnits, orderedUpdateResults, routeContext, autoIncrementRowIndexes);
        for (Number each : generatedKeysByRow) {
            if (null != each) {
                return getLastInsertIdValue(each);
            }
        }
        return getLastInsertId(updateResults, generatedValues);
    }
    
    private Number[] getFirstGeneratedKeysByRow(final List<RouteUnit> orderedRouteUnits, final List<UpdateResult> updateResults, final RouteContext routeContext,
                                                final Set<Integer> autoIncrementRowIndexes) {
        Number[] result = new Number[getInsertValueCount(routeContext)];
        for (int routeIndex = 0; routeIndex < orderedRouteUnits.size() && routeIndex < updateResults.size(); routeIndex++) {
            Collection<Integer> insertValueIndexes = routeContext.getRouteUnitInsertValueIndexes().get(orderedRouteUnits.get(routeIndex));
            if (null == insertValueIndexes || insertValueIndexes.isEmpty()) {
                continue;
            }
            UpdateResult updateResult = updateResults.get(routeIndex);
            if (updateResult.getUpdateCount() != insertValueIndexes.size()) {
                continue;
            }
            Number lastInsertId = updateResult.getLastInsertIdValue();
            if (compareLastInsertIds(lastInsertId, 0L) > 0) {
                int generatedKeyRowIndex = getFirstGeneratedKeyRowIndex(insertValueIndexes, autoIncrementRowIndexes);
                if (generatedKeyRowIndex >= 0) {
                    result[generatedKeyRowIndex] = lastInsertId;
                }
            }
        }
        return result;
    }
    
    private int getFirstGeneratedKeyRowIndex(final Collection<Integer> insertValueIndexes, final Set<Integer> autoIncrementRowIndexes) {
        int result = Integer.MAX_VALUE;
        for (int each : insertValueIndexes) {
            if (autoIncrementRowIndexes.contains(each)) {
                result = Math.min(result, each);
            }
        }
        return Integer.MAX_VALUE == result ? -1 : result;
    }
    
    private List<RouteUnit> getOrderedRouteUnits(final RouteContext routeContext) {
        Map<String, List<RouteUnit>> routeUnitsByDataSource = new LinkedHashMap<>();
        for (RouteUnit each : routeContext.getRouteUnits()) {
            routeUnitsByDataSource.computeIfAbsent(each.getDataSourceMapper().getActualName(), unused -> new ArrayList<>()).add(each);
        }
        List<String> dataSourceNames = new ArrayList<>(routeUnitsByDataSource.keySet());
        dataSourceNames.sort(Comparator.nullsFirst(Comparator.naturalOrder()));
        List<RouteUnit> result = new ArrayList<>(routeContext.getRouteUnits().size());
        for (String each : dataSourceNames) {
            result.addAll(routeUnitsByDataSource.get(each));
        }
        return result;
    }
    
    private int getInsertValueCount(final RouteContext routeContext) {
        int result = 0;
        for (Collection<Integer> each : routeContext.getRouteUnitInsertValueIndexes().values()) {
            result = Math.max(result, getMaxInsertValueIndex(each) + 1);
        }
        return result;
    }
    
    private int getMaxInsertValueIndex(final Collection<Integer> indexes) {
        int result = -1;
        for (int each : indexes) {
            result = Math.max(result, each);
        }
        return result;
    }
    
    private long getLastInsertId(final Collection<UpdateResult> updateResults, final Collection<Comparable<?>> generatedValues) {
        Number result = null;
        for (UpdateResult each : updateResults) {
            Number value = each.getLastInsertIdValue();
            if (compareLastInsertIds(value, 0L) > 0 && (null == result || compareLastInsertIds(value, result) < 0)) {
                result = value;
            }
        }
        for (Comparable<?> each : generatedValues) {
            if (each instanceof Number) {
                Number value = each instanceof BigInteger ? (BigInteger) each : ((Number) each).longValue();
                if (null == result || compareLastInsertIds(value, result) < 0) {
                    result = value;
                }
            }
        }
        return getLastInsertIdValue(result);
    }
    
    private long getLastInsertIdValue(final Number value) {
        if (value instanceof BigInteger) {
            BigInteger generatedKey = (BigInteger) value;
            if (generatedKey.signum() < 0) {
                return generatedKey.longValueExact();
            }
            ShardingSpherePreconditions.checkState(generatedKey.bitLength() <= Long.SIZE, () -> new ArithmeticException("Generated key is outside the unsigned 64-bit range."));
        }
        return null == value ? 0L : value.longValue();
    }
    
    private int compareLastInsertIds(final Number left, final Number right) {
        if (left instanceof BigInteger || right instanceof BigInteger) {
            BigInteger leftValue = left instanceof BigInteger ? (BigInteger) left : BigInteger.valueOf(left.longValue());
            BigInteger rightValue = right instanceof BigInteger ? (BigInteger) right : BigInteger.valueOf(right.longValue());
            return leftValue.compareTo(rightValue);
        }
        return Long.compare(left.longValue(), right.longValue());
    }
    
    private boolean isNeedAccumulate() {
        Collection<String> tableNames = queryContext.getSqlStatementContext().getTablesContext().getTableNames();
        for (DataNodeRuleAttribute each : database.getRuleMetaData().getAttributes(DataNodeRuleAttribute.class)) {
            if (each.isNeedAccumulate(tableNames)) {
                return true;
            }
        }
        return false;
    }
    
    @Override
    public boolean next() throws SQLException {
        return null != mergedResult && mergedResult.next();
    }
    
    @Override
    public QueryResponseRow getRowData() throws SQLException {
        List<QueryResponseCell> cells = new ArrayList<>(queryHeaders.size());
        for (int columnIndex = 1; columnIndex <= queryHeaders.size(); columnIndex++) {
            Object data = mergedResult.getValue(columnIndex, Object.class);
            cells.add(new QueryResponseCell(queryHeaders.get(columnIndex - 1).getColumnType(), data, queryHeaders.get(columnIndex - 1).getColumnTypeName()));
        }
        return new QueryResponseRow(cells);
    }
    
    @Override
    public void close() throws SQLException {
        Collection<SQLException> result = new LinkedList<>();
        result.addAll(closeResultSets());
        result.addAll(closeStatements());
        closeSQLFederationEngine().ifPresent(result::add);
        if (result.isEmpty()) {
            return;
        }
        SQLException ex = new SQLException();
        result.forEach(ex::setNextException);
        throw ex;
    }
    
    private Collection<SQLException> closeResultSets() {
        Collection<SQLException> result = new LinkedList<>();
        for (ResultSet each : cachedResultSets) {
            try {
                each.close();
            } catch (final SQLException ex) {
                result.add(ex);
            }
        }
        cachedResultSets.clear();
        return result;
    }
    
    private Collection<SQLException> closeStatements() {
        Collection<SQLException> result = new LinkedList<>();
        for (Statement each : cachedStatements) {
            if (isCachedPreparedStatement(each)) {
                continue;
            }
            try {
                if (!isClosed(each)) {
                    each.cancel();
                }
                each.close();
            } catch (final SQLException ex) {
                result.add(ex);
            }
        }
        cachedStatements.clear();
        return result;
    }
    
    private boolean isCachedPreparedStatement(final Statement statement) {
        return statement instanceof PreparedStatement && databaseConnectionManager.getConnectionSession().getPreparedStatementCacheContext().contains(statement);
    }
    
    private boolean isClosed(final Statement statement) {
        try {
            return statement.isClosed();
        } catch (final SQLException ignored) {
            return false;
        }
    }
    
    private Optional<SQLException> closeSQLFederationEngine() {
        if (null != proxySQLExecutor.getSqlFederationEngine()) {
            try {
                proxySQLExecutor.getSqlFederationEngine().close();
            } catch (final SQLException ex) {
                return Optional.of(ex);
            }
        }
        return Optional.empty();
    }
}
