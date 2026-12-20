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
import org.apache.shardingsphere.driver.executor.engine.batch.preparedstatement.BatchExecutionUnit;
import org.apache.shardingsphere.driver.executor.engine.batch.preparedstatement.BatchPreparedStatementExecutor;
import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.binder.engine.SQLBindEngine;
import org.apache.shardingsphere.infra.config.props.ConfigurationPropertyKey;
import org.apache.shardingsphere.infra.connection.kernel.KernelProcessor;
import org.apache.shardingsphere.infra.executor.audit.SQLAuditEngine;
import org.apache.shardingsphere.infra.executor.kernel.model.ExecutionGroup;
import org.apache.shardingsphere.infra.executor.kernel.model.ExecutionGroupContext;
import org.apache.shardingsphere.infra.executor.kernel.model.ExecutionGroupReportContext;
import org.apache.shardingsphere.infra.executor.sql.context.ExecutionContext;
import org.apache.shardingsphere.infra.executor.sql.context.ExecutionUnit;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.driver.jdbc.JDBCExecutionUnit;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.driver.jdbc.JDBCExecutor;
import org.apache.shardingsphere.infra.executor.sql.execute.result.update.UpdateResult;
import org.apache.shardingsphere.infra.executor.sql.prepare.driver.DriverExecutionPrepareEngine;
import org.apache.shardingsphere.infra.executor.sql.prepare.driver.jdbc.JDBCDriverType;
import org.apache.shardingsphere.infra.executor.sql.prepare.driver.jdbc.StatementOption;
import org.apache.shardingsphere.infra.hint.HintValueContext;
import org.apache.shardingsphere.infra.hint.SQLHintUtils;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.parser.SQLParserEngine;
import org.apache.shardingsphere.infra.rule.ShardingSphereRule;
import org.apache.shardingsphere.infra.session.query.QueryContext;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.mode.metadata.MetaDataContexts;
import org.apache.shardingsphere.parser.rule.SQLParserRule;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.statement.JDBCBackendStatement;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.transaction.ProxyBackendTransactionManager;
import org.apache.shardingsphere.proxy.backend.context.BackendExecutorContext;
import org.apache.shardingsphere.proxy.backend.context.ProxyContext;
import org.apache.shardingsphere.proxy.backend.handler.ProxyBackendHandler;
import org.apache.shardingsphere.proxy.backend.response.header.ResponseHeader;
import org.apache.shardingsphere.proxy.backend.response.header.update.MultiStatementsUpdateResponseHeader;
import org.apache.shardingsphere.proxy.backend.response.header.update.UpdateResponseHeader;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;
import org.apache.shardingsphere.sql.parser.statement.core.util.MultiSQLSplitter;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;

/**
 * MySQL multi-statements proxy backend handler.
 */
public final class MySQLMultiStatementsProxyBackendHandler implements ProxyBackendHandler {
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "MySQL");
    
    private final MetaDataContexts metaDataContexts = ProxyContext.getInstance().getContextManager().getMetaDataContexts();
    
    private final Collection<QueryContext> multiSQLQueryContexts = new LinkedList<>();
    
    private final ConnectionSession connectionSession;
    
    private final SQLStatement sqlStatementSample;
    
    private final BatchPreparedStatementExecutor batchExecutor;
    
    public MySQLMultiStatementsProxyBackendHandler(final ConnectionSession connectionSession, final SQLStatement sqlStatementSample, final String sql) {
        connectionSession.getDatabaseConnectionManager().handleAutoCommit();
        this.connectionSession = connectionSession;
        this.sqlStatementSample = sqlStatementSample;
        JDBCExecutor jdbcExecutor = new JDBCExecutor(BackendExecutorContext.getInstance().getExecutorEngine(), connectionSession.getConnectionContext());
        batchExecutor = new BatchPreparedStatementExecutor(metaDataContexts.getMetaData().getDatabase(connectionSession.getUsedDatabaseName()), jdbcExecutor, connectionSession.getProcessId());
        SQLParserEngine sqlParserEngine = getSQLParserEngine();
        for (String each : MultiSQLSplitter.split(sql)) {
            SQLStatement eachSQLStatement = sqlParserEngine.parse(each, false);
            multiSQLQueryContexts.add(createQueryContext(each, eachSQLStatement));
        }
    }
    
    private SQLParserEngine getSQLParserEngine() {
        MetaDataContexts metaDataContexts = ProxyContext.getInstance().getContextManager().getMetaDataContexts();
        SQLParserRule sqlParserRule = metaDataContexts.getMetaData().getGlobalRuleMetaData().getSingleRule(SQLParserRule.class);
        return sqlParserRule.getSQLParserEngine(databaseType);
    }
    
    private QueryContext createQueryContext(final String sql, final SQLStatement sqlStatement) {
        HintValueContext hintValueContext = SQLHintUtils.extractHint(sql);
        SQLStatementContext sqlStatementContext = new SQLBindEngine(
                metaDataContexts.getMetaData(), connectionSession.getCurrentDatabaseName(), hintValueContext).bind(sqlStatement);
        return new QueryContext(sqlStatementContext, sql, Collections.emptyList(), hintValueContext, connectionSession.getConnectionContext(), metaDataContexts.getMetaData());
    }
    
    @Override
    public ResponseHeader execute() throws SQLException {
        Collection<ShardingSphereRule> rules = metaDataContexts.getMetaData().getDatabase(connectionSession.getUsedDatabaseName()).getRuleMetaData().getRules();
        int maxConnectionsSizePerQuery = metaDataContexts.getMetaData().getProps().<Integer>getValue(ConfigurationPropertyKey.MAX_CONNECTIONS_SIZE_PER_QUERY);
        DriverExecutionPrepareEngine<JDBCExecutionUnit, Connection> prepareEngine =
                new DriverExecutionPrepareEngine<>(JDBCDriverType.STATEMENT, maxConnectionsSizePerQuery, connectionSession.getDatabaseConnectionManager(),
                        (JDBCBackendStatement) connectionSession.getStatementManager(), new StatementOption(false), rules, metaDataContexts.getMetaData());
        return executeMultiStatements(prepareEngine);
    }
    
    private ResponseHeader executeMultiStatements(final DriverExecutionPrepareEngine<JDBCExecutionUnit, Connection> prepareEngine) throws SQLException {
        Collection<ExecutionContext> executionContexts = createExecutionContexts();
        List<SQLStatementContext> sqlStatementContexts = new ArrayList<>(executionContexts.size());
        List<Boolean> insertValueSplits = new ArrayList<>(executionContexts.size());
        List<Boolean> implicitCommitTransactions = new ArrayList<>(executionContexts.size());
        for (ExecutionContext each : executionContexts) {
            sqlStatementContexts.add(each.getSqlStatementContext());
            insertValueSplits.add(!each.getRouteContext().getRouteUnitInsertValueIndexes().isEmpty());
            implicitCommitTransactions.add(ProxyBackendTransactionManager.isNeedImplicitCommitTransaction(
                    connectionSession, each.getSqlStatementContext().getSqlStatement(), each.getExecutionUnits().size() > 1));
        }
        return isIndividualExecutionRequired(executionContexts, implicitCommitTransactions)
                ? executeStatementsIndividually(prepareEngine, executionContexts, sqlStatementContexts, insertValueSplits, implicitCommitTransactions)
                : doExecuteMultiStatements(prepareEngine, executionContexts, sqlStatementContexts, insertValueSplits);
    }
    
    private boolean isIndividualExecutionRequired(final Collection<ExecutionContext> executionContexts, final List<Boolean> implicitCommitTransactions) {
        if (implicitCommitTransactions.contains(Boolean.TRUE)) {
            return true;
        }
        if (executionContexts.size() <= 1) {
            return false;
        }
        return hasInterleavedSQLShape(executionContexts) || hasMultipleSQLUnitsPerDataSource(executionContexts);
    }
    
    private boolean hasInterleavedSQLShape(final Collection<ExecutionContext> executionContexts) {
        Map<String, Set<List<String>>> seenSignaturesByDataSource = new HashMap<>();
        Map<String, List<String>> lastSignatureByDataSource = new HashMap<>();
        for (ExecutionContext each : executionContexts) {
            if (hasInterleavedSQLShape(createSQLSignatures(each), seenSignaturesByDataSource, lastSignatureByDataSource)) {
                return true;
            }
        }
        return false;
    }
    
    private boolean hasInterleavedSQLShape(final Map<String, List<String>> currentSignatures, final Map<String, Set<List<String>>> seenSignaturesByDataSource,
                                           final Map<String, List<String>> lastSignatureByDataSource) {
        for (Entry<String, List<String>> entry : currentSignatures.entrySet()) {
            if (isInterleavedSQLShape(entry.getKey(), entry.getValue(), seenSignaturesByDataSource, lastSignatureByDataSource)) {
                return true;
            }
        }
        return false;
    }
    
    private Map<String, List<String>> createSQLSignatures(final ExecutionContext executionContext) {
        Map<String, List<String>> result = new HashMap<>();
        for (ExecutionUnit each : executionContext.getExecutionUnits()) {
            result.computeIfAbsent(each.getDataSourceName(), unused -> new ArrayList<>()).add(each.getSqlUnit().getSql());
        }
        return result;
    }
    
    private boolean isInterleavedSQLShape(final String dataSourceName, final List<String> currentSignature, final Map<String, Set<List<String>>> seenSignaturesByDataSource,
                                          final Map<String, List<String>> lastSignatureByDataSource) {
        Set<List<String>> seenSignatures = seenSignaturesByDataSource.computeIfAbsent(dataSourceName, unused -> new LinkedHashSet<>());
        List<String> lastSignature = lastSignatureByDataSource.get(dataSourceName);
        if (null != lastSignature && !lastSignature.equals(currentSignature) && seenSignatures.contains(currentSignature)) {
            return true;
        }
        seenSignatures.add(currentSignature);
        lastSignatureByDataSource.put(dataSourceName, currentSignature);
        return false;
    }
    
    private boolean hasMultipleSQLUnitsPerDataSource(final Collection<ExecutionContext> executionContexts) {
        for (ExecutionContext each : executionContexts) {
            if (hasMultipleSQLUnitsPerDataSource(each)) {
                return true;
            }
        }
        return false;
    }
    
    private boolean hasMultipleSQLUnitsPerDataSource(final ExecutionContext executionContext) {
        Map<String, Integer> unitCountsByDataSource = new HashMap<>();
        for (ExecutionUnit each : executionContext.getExecutionUnits()) {
            if (unitCountsByDataSource.merge(each.getDataSourceName(), 1, Integer::sum) > 1) {
                return true;
            }
        }
        return false;
    }
    
    private ResponseHeader executeStatementsIndividually(final DriverExecutionPrepareEngine<JDBCExecutionUnit, Connection> prepareEngine, final Collection<ExecutionContext> executionContexts,
                                                         final List<SQLStatementContext> sqlStatementContexts, final List<Boolean> insertValueSplits,
                                                         final List<Boolean> implicitCommitTransactions) throws SQLException {
        List<Integer> updateCounts = new ArrayList<>(executionContexts.size());
        int index = 0;
        for (ExecutionContext each : executionContexts) {
            updateCounts.add(executeStatement(prepareEngine, each, sqlStatementContexts.get(index), insertValueSplits.get(index), implicitCommitTransactions.get(index)));
            index++;
        }
        return new MultiStatementsUpdateResponseHeader(buildUpdateResponseHeaders(updateCounts));
    }
    
    private int executeStatement(final DriverExecutionPrepareEngine<JDBCExecutionUnit, Connection> prepareEngine, final ExecutionContext executionContext,
                                 final SQLStatementContext sqlStatementContext, final boolean insertValueSplit, final boolean implicitCommitTransaction) throws SQLException {
        return implicitCommitTransaction
                ? ProxyBackendTransactionManager.executeWithImplicitCommitTransaction(connectionSession.getDatabaseConnectionManager(),
                        metaDataContexts.getMetaData().getDatabase(connectionSession.getUsedDatabaseName()),
                        () -> doExecuteStatement(prepareEngine, executionContext, sqlStatementContext, insertValueSplit))
                : doExecuteStatement(prepareEngine, executionContext, sqlStatementContext, insertValueSplit);
    }
    
    private int doExecuteStatement(final DriverExecutionPrepareEngine<JDBCExecutionUnit, Connection> prepareEngine, final ExecutionContext executionContext,
                                   final SQLStatementContext sqlStatementContext, final boolean insertValueSplit) throws SQLException {
        batchExecutor.clear();
        batchExecutor.addBatchForExecutionUnits(executionContext.getExecutionUnits());
        ExecutionGroupContext<JDBCExecutionUnit> executionGroupContext = prepareEngine.prepare(connectionSession.getUsedDatabaseName(), executionContext, createExecutionUnits(),
                new ExecutionGroupReportContext(connectionSession.getProcessId(), connectionSession.getUsedDatabaseName(), connectionSession.getConnectionContext().getGrantee()));
        batchExecutor.init(executionGroupContext);
        executeAddBatch(executionGroupContext);
        int[] updateCounts = batchExecutor.executeBatch(Collections.singletonList(sqlStatementContext), Collections.singletonList(insertValueSplit));
        return 0 == updateCounts.length ? 0 : updateCounts[0];
    }
    
    private ResponseHeader doExecuteMultiStatements(final DriverExecutionPrepareEngine<JDBCExecutionUnit, Connection> prepareEngine, final Collection<ExecutionContext> executionContexts,
                                                    final List<SQLStatementContext> sqlStatementContexts, final List<Boolean> insertValueSplits) throws SQLException {
        for (ExecutionContext each : executionContexts) {
            batchExecutor.addBatchForExecutionUnits(each.getExecutionUnits());
        }
        ExecutionGroupContext<JDBCExecutionUnit> executionGroupContext =
                prepareEngine.prepare(connectionSession.getUsedDatabaseName(), executionContexts.iterator().next(), createExecutionUnits(),
                        new ExecutionGroupReportContext(connectionSession.getProcessId(), connectionSession.getUsedDatabaseName(), connectionSession.getConnectionContext().getGrantee()));
        batchExecutor.init(executionGroupContext);
        executeAddBatch(executionGroupContext);
        int[] updateCounts = batchExecutor.executeBatch(sqlStatementContexts, insertValueSplits);
        List<Integer> result = new ArrayList<>(updateCounts.length);
        for (int each : updateCounts) {
            result.add(each);
        }
        return new MultiStatementsUpdateResponseHeader(buildUpdateResponseHeaders(result));
    }
    
    private List<ExecutionUnit> createExecutionUnits() {
        List<ExecutionUnit> result = new ArrayList<>(batchExecutor.getBatchExecutionUnits().size());
        for (BatchExecutionUnit each : batchExecutor.getBatchExecutionUnits()) {
            ExecutionUnit executionUnit = each.getExecutionUnit();
            result.add(executionUnit);
        }
        return result;
    }
    
    private Collection<ExecutionContext> createExecutionContexts() {
        Collection<ExecutionContext> result = new LinkedList<>();
        for (QueryContext each : multiSQLQueryContexts) {
            result.add(createExecutionContext(each));
        }
        return result;
    }
    
    private ExecutionContext createExecutionContext(final QueryContext queryContext) {
        ShardingSphereDatabase currentDatabase = metaDataContexts.getMetaData().getDatabase(connectionSession.getCurrentDatabaseName());
        SQLAuditEngine.audit(queryContext, currentDatabase);
        return new KernelProcessor().generateExecutionContext(queryContext, metaDataContexts.getMetaData().getGlobalRuleMetaData(), metaDataContexts.getMetaData().getProps());
    }
    
    private void executeAddBatch(final ExecutionGroupContext<JDBCExecutionUnit> executionGroupContext) throws SQLException {
        for (ExecutionGroup<JDBCExecutionUnit> each : executionGroupContext.getInputGroups()) {
            for (JDBCExecutionUnit unit : each.getInputs()) {
                for (int i = 0; i < batchExecutor.getAddBatchCount(unit); i++) {
                    unit.getStorageResource().addBatch(unit.getExecutionUnit().getSqlUnit().getSql());
                }
            }
        }
    }
    
    private Collection<UpdateResponseHeader> buildUpdateResponseHeaders(final Collection<Integer> updateCounts) {
        Collection<UpdateResponseHeader> result = new LinkedList<>();
        for (int each : updateCounts) {
            result.add(new UpdateResponseHeader(sqlStatementSample, Collections.singletonList(new UpdateResult(each, 0L))));
        }
        return result;
    }
}
