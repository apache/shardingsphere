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

package org.apache.shardingsphere.proxy.frontend.postgresql.command.query.extended;

import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.protocol.postgresql.packet.command.query.extended.bind.PostgreSQLTypeUnspecifiedSQLParameter;
import org.apache.shardingsphere.infra.binder.context.aware.ParameterAware;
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
import org.apache.shardingsphere.infra.executor.sql.execute.engine.ConnectionMode;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.SQLExecutorExceptionHandler;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.driver.jdbc.JDBCExecutionUnit;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.driver.jdbc.JDBCExecutor;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.driver.jdbc.JDBCExecutorCallback;
import org.apache.shardingsphere.infra.executor.sql.prepare.driver.DriverExecutionPrepareEngine;
import org.apache.shardingsphere.infra.executor.sql.prepare.driver.jdbc.JDBCDriverType;
import org.apache.shardingsphere.infra.executor.sql.prepare.driver.jdbc.StatementOption;
import org.apache.shardingsphere.infra.hint.HintValueContext;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.resource.ResourceMetaData;
import org.apache.shardingsphere.infra.rule.ShardingSphereRule;
import org.apache.shardingsphere.infra.session.query.QueryContext;
import org.apache.shardingsphere.mode.metadata.MetaDataContexts;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.statement.JDBCBackendStatement;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.transaction.ProxyBackendTransactionManager;
import org.apache.shardingsphere.proxy.backend.context.BackendExecutorContext;
import org.apache.shardingsphere.proxy.backend.context.ProxyContext;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.ListIterator;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.Set;

/**
 * Batched statements executor for PostgreSQL.
 */
public final class PostgreSQLBatchedStatementsExecutor {
    
    private final KernelProcessor kernelProcessor = new KernelProcessor();
    
    private final JDBCExecutor jdbcExecutor;
    
    private final ConnectionSession connectionSession;
    
    private final MetaDataContexts metaDataContexts;
    
    private final PostgreSQLServerPreparedStatement preparedStatement;
    
    private final Map<ExecutionUnit, List<List<Object>>> executionUnitParams = new LinkedHashMap<>();
    
    private final Map<ExecutionUnit, List<Integer>> executionUnitBindIndexes = new LinkedHashMap<>();
    
    private final List<ExecutionContext> batchExecutionContexts = new ArrayList<>();
    
    private final ExecutionContext anyExecutionContext;
    
    private ExecutionGroupContext<JDBCExecutionUnit> executionGroupContext;
    
    private DriverExecutionPrepareEngine<JDBCExecutionUnit, Connection> prepareEngine;
    
    private boolean multiExecutionUnits;
    
    public PostgreSQLBatchedStatementsExecutor(final ConnectionSession connectionSession, final PostgreSQLServerPreparedStatement preparedStatement, final List<List<Object>> parameterSets) {
        jdbcExecutor = new JDBCExecutor(BackendExecutorContext.getInstance().getExecutorEngine(), connectionSession.getConnectionContext());
        this.connectionSession = connectionSession;
        metaDataContexts = ProxyContext.getInstance().getContextManager().getMetaDataContexts();
        this.preparedStatement = preparedStatement;
        Iterator<List<Object>> parameterSetsIterator = parameterSets.iterator();
        SQLStatementContext sqlStatementContext = null;
        ExecutionContext firstExecutionContext = null;
        int bindIndex = 0;
        while (parameterSetsIterator.hasNext()) {
            List<Object> eachGroupOfParam = parameterSetsIterator.next();
            if (0 == bindIndex) {
                sqlStatementContext = createSQLStatementContext(eachGroupOfParam, preparedStatement.getHintValueContext());
            } else if (sqlStatementContext instanceof ParameterAware) {
                ((ParameterAware) sqlStatementContext).bindParameters(eachGroupOfParam);
            }
            ExecutionContext eachExecutionContext = createExecutionContext(createQueryContext(sqlStatementContext, eachGroupOfParam, preparedStatement.getHintValueContext()));
            if (0 == bindIndex) {
                firstExecutionContext = eachExecutionContext;
            }
            batchExecutionContexts.add(eachExecutionContext);
            multiExecutionUnits = multiExecutionUnits || eachExecutionContext.getExecutionUnits().size() > 1;
            addExecutionUnitParams(eachExecutionContext, bindIndex);
            bindIndex++;
        }
        anyExecutionContext = firstExecutionContext;
    }
    
    private void addExecutionUnitParams(final ExecutionContext executionContext, final int bindIndex) {
        for (ExecutionUnit each : executionContext.getExecutionUnits()) {
            executionUnitParams.computeIfAbsent(each, unused -> new LinkedList<>()).add(each.getSqlUnit().getParameters());
            executionUnitBindIndexes.computeIfAbsent(each, unused -> new ArrayList<>()).add(bindIndex);
        }
    }
    
    private SQLStatementContext createSQLStatementContext(final List<Object> params, final HintValueContext hintValueContext) {
        SQLStatementContext result = new SQLBindEngine(
                metaDataContexts.getMetaData(), connectionSession.getCurrentDatabaseName(), hintValueContext).bind(preparedStatement.getSqlStatementContext().getSqlStatement());
        if (result instanceof ParameterAware) {
            ((ParameterAware) result).bindParameters(params);
        }
        return result;
    }
    
    private QueryContext createQueryContext(final SQLStatementContext sqlStatementContext, final List<Object> params, final HintValueContext hintValueContext) {
        return new QueryContext(sqlStatementContext, preparedStatement.getSql(), params, hintValueContext, connectionSession.getConnectionContext(), metaDataContexts.getMetaData());
    }
    
    private ExecutionContext createExecutionContext(final QueryContext queryContext) {
        ShardingSphereDatabase currentDatabase = metaDataContexts.getMetaData().getDatabase(connectionSession.getCurrentDatabaseName());
        SQLAuditEngine.audit(queryContext, currentDatabase);
        return kernelProcessor.generateExecutionContext(queryContext, metaDataContexts.getMetaData().getGlobalRuleMetaData(), metaDataContexts.getMetaData().getProps());
    }
    
    /**
     * Execute batch.
     *
     * @return inserted rows
     * @throws SQLException SQL exception
     */
    public int executeBatch() throws SQLException {
        int result = 0;
        for (int each : executeBatchWithCounts()) {
            result += each;
        }
        return result;
    }
    
    /**
     * Execute batch and return update count for each bound execution.
     *
     * @return update counts ordered by bind
     * @throws SQLException SQL exception
     */
    public int[] executeBatchWithCounts() throws SQLException {
        connectionSession.getDatabaseConnectionManager().handleAutoCommit();
        ShardingSphereDatabase database = metaDataContexts.getMetaData().getDatabase(connectionSession.getUsedDatabaseName());
        return ProxyBackendTransactionManager.isNeedImplicitCommitTransaction(connectionSession, preparedStatement.getSqlStatementContext().getSqlStatement(), multiExecutionUnits)
                ? ProxyBackendTransactionManager.executeWithImplicitCommitTransaction(connectionSession.getDatabaseConnectionManager(), database, this::doExecuteBatch)
                : doExecuteBatch();
    }
    
    private int[] doExecuteBatch() throws SQLException {
        if (batchExecutionContexts.isEmpty()) {
            return new int[0];
        }
        prepareEngine = createPrepareEngine();
        return hasInterleavedSQLShape() ? executeBatchEntries() : executeBatchedPreparedStatements();
    }
    
    private void addBatchedParametersToPreparedStatements() throws SQLException {
        executionGroupContext = prepareEngine.prepare(connectionSession.getUsedDatabaseName(), anyExecutionContext, executionUnitParams.keySet(),
                new ExecutionGroupReportContext(connectionSession.getProcessId(), connectionSession.getUsedDatabaseName(), connectionSession.getConnectionContext().getGrantee()));
        prepareJDBCExecutionUnits(executionUnitParams);
    }
    
    private DriverExecutionPrepareEngine<JDBCExecutionUnit, Connection> createPrepareEngine() {
        Collection<ShardingSphereRule> rules = metaDataContexts.getMetaData().getDatabase(connectionSession.getUsedDatabaseName()).getRuleMetaData().getRules();
        int maxConnectionsSizePerQuery = metaDataContexts.getMetaData().getProps().<Integer>getValue(ConfigurationPropertyKey.MAX_CONNECTIONS_SIZE_PER_QUERY);
        return new DriverExecutionPrepareEngine<>(JDBCDriverType.PREPARED_STATEMENT, maxConnectionsSizePerQuery,
                connectionSession.getDatabaseConnectionManager(), (JDBCBackendStatement) connectionSession.getStatementManager(), new StatementOption(false), rules, metaDataContexts.getMetaData());
    }
    
    private void prepareJDBCExecutionUnits(final Map<ExecutionUnit, List<List<Object>>> unitParams) throws SQLException {
        for (ExecutionGroup<JDBCExecutionUnit> eachGroup : executionGroupContext.getInputGroups()) {
            for (JDBCExecutionUnit each : eachGroup.getInputs()) {
                prepareJDBCExecutionUnit(each, unitParams.getOrDefault(each.getExecutionUnit(), Collections.emptyList()));
            }
        }
    }
    
    private void prepareJDBCExecutionUnit(final JDBCExecutionUnit jdbcExecutionUnit, final Collection<List<Object>> parameterGroups) throws SQLException {
        PreparedStatement preparedStatement = (PreparedStatement) jdbcExecutionUnit.getStorageResource();
        for (List<Object> eachGroupParam : parameterGroups) {
            ListIterator<Object> params = eachGroupParam.listIterator();
            while (params.hasNext()) {
                int paramIndex = params.nextIndex() + 1;
                Object value = params.next();
                if (value instanceof PostgreSQLTypeUnspecifiedSQLParameter) {
                    value = value.toString();
                }
                preparedStatement.setObject(paramIndex, value);
            }
            preparedStatement.addBatch();
        }
    }
    
    private int[] executeBatchedPreparedStatements() throws SQLException {
        addBatchedParametersToPreparedStatements();
        List<int[]> executeResults = jdbcExecutor.execute(executionGroupContext, createCallback());
        int[] result = new int[batchExecutionContexts.size()];
        int resultIndex = 0;
        for (ExecutionGroup<JDBCExecutionUnit> eachGroup : executionGroupContext.getInputGroups()) {
            for (JDBCExecutionUnit each : eachGroup.getInputs()) {
                if (resultIndex < executeResults.size()) {
                    accumulateExecuteResult(each.getExecutionUnit(), executeResults.get(resultIndex), result);
                }
                resultIndex++;
            }
        }
        return result;
    }
    
    private void accumulateExecuteResult(final ExecutionUnit executionUnit, final int[] executeResult, final int[] result) {
        List<Integer> bindIndexes = executionUnitBindIndexes.getOrDefault(executionUnit, Collections.emptyList());
        for (int i = 0; i < bindIndexes.size() && i < executeResult.length; i++) {
            result[bindIndexes.get(i)] += executeResult[i];
        }
    }
    
    private int[] executeBatchEntries() throws SQLException {
        int[] result = new int[batchExecutionContexts.size()];
        for (int i = 0; i < batchExecutionContexts.size(); i++) {
            ExecutionContext eachExecutionContext = batchExecutionContexts.get(i);
            Map<ExecutionUnit, List<List<Object>>> unitParams = groupExecutionUnitParams(eachExecutionContext);
            executionGroupContext = prepareEngine.prepare(connectionSession.getUsedDatabaseName(), eachExecutionContext, unitParams.keySet(),
                    new ExecutionGroupReportContext(connectionSession.getProcessId(), connectionSession.getUsedDatabaseName(), connectionSession.getConnectionContext().getGrantee()));
            prepareJDBCExecutionUnits(unitParams);
            for (int[] eachResult : jdbcExecutor.execute(executionGroupContext, createCallback())) {
                for (int each : eachResult) {
                    result[i] += each;
                }
            }
        }
        return result;
    }
    
    private Map<ExecutionUnit, List<List<Object>>> groupExecutionUnitParams(final ExecutionContext executionContext) {
        Map<ExecutionUnit, List<List<Object>>> result = new LinkedHashMap<>();
        for (ExecutionUnit each : executionContext.getExecutionUnits()) {
            result.computeIfAbsent(each, unused -> new LinkedList<>()).add(each.getSqlUnit().getParameters());
        }
        return result;
    }
    
    private boolean hasInterleavedSQLShape() {
        Map<String, Set<List<String>>> seenSignaturesByDataSource = new HashMap<>();
        Map<String, List<String>> lastSignatureByDataSource = new HashMap<>();
        for (ExecutionContext each : batchExecutionContexts) {
            if (hasInterleavedSQLShape(createSQLSignatures(each), seenSignaturesByDataSource, lastSignatureByDataSource)) {
                return true;
            }
        }
        return hasMultipleSQLUnitsPerDataSource();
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
    
    private boolean hasMultipleSQLUnitsPerDataSource() {
        for (ExecutionContext each : batchExecutionContexts) {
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
    
    private BatchedStatementsJDBCExecutorCallback createCallback() {
        boolean isExceptionThrown = SQLExecutorExceptionHandler.isExceptionThrown();
        ShardingSphereDatabase database = metaDataContexts.getMetaData().getDatabase(connectionSession.getUsedDatabaseName());
        DatabaseType protocolType = database.getProtocolType();
        return new BatchedStatementsJDBCExecutorCallback(protocolType, database.getResourceMetaData(), preparedStatement.getSqlStatementContext().getSqlStatement(), isExceptionThrown);
    }
    
    private static final class BatchedStatementsJDBCExecutorCallback extends JDBCExecutorCallback<int[]> {
        
        private BatchedStatementsJDBCExecutorCallback(final DatabaseType protocolType, final ResourceMetaData resourceMetaData, final SQLStatement sqlStatement,
                                                      final boolean isExceptionThrown) {
            super(protocolType, resourceMetaData, sqlStatement, isExceptionThrown);
        }
        
        @Override
        protected int[] executeSQL(final String sql, final Statement statement, final ConnectionMode connectionMode, final DatabaseType storageType) throws SQLException {
            try {
                return statement.executeBatch();
            } finally {
                statement.close();
            }
        }
        
        @SuppressWarnings("OptionalContainsCollection")
        @Override
        protected Optional<int[]> getSaneResult(final SQLStatement sqlStatement, final SQLException ex) {
            return Optional.empty();
        }
    }
}
