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

package org.apache.shardingsphere.driver.executor.engine.batch.preparedstatement;

import org.apache.shardingsphere.driver.executor.callback.add.StatementAddCallback;
import org.apache.shardingsphere.driver.executor.callback.keygen.GeneratedKeyCallback;
import org.apache.shardingsphere.driver.executor.callback.replay.PreparedStatementParametersReplayCallback;
import org.apache.shardingsphere.driver.executor.engine.transaction.DriverTransactionalExecutor;
import org.apache.shardingsphere.driver.jdbc.core.connection.ShardingSphereConnection;
import org.apache.shardingsphere.driver.jdbc.core.statement.StatementManager;
import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.config.props.ConfigurationPropertyKey;
import org.apache.shardingsphere.infra.connection.kernel.KernelProcessor;
import org.apache.shardingsphere.infra.executor.audit.SQLAuditEngine;
import org.apache.shardingsphere.infra.executor.checker.PushDownSQLExecutionCheckEngine;
import org.apache.shardingsphere.infra.executor.kernel.model.ExecutionGroupReportContext;
import org.apache.shardingsphere.infra.executor.sql.context.ExecutionContext;
import org.apache.shardingsphere.infra.executor.sql.context.ExecutionUnit;
import org.apache.shardingsphere.infra.executor.sql.context.SQLUnit;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.driver.jdbc.JDBCExecutionUnit;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.driver.jdbc.JDBCExecutor;
import org.apache.shardingsphere.infra.executor.sql.prepare.driver.DriverExecutionPrepareEngine;
import org.apache.shardingsphere.infra.executor.sql.prepare.driver.jdbc.JDBCDriverType;
import org.apache.shardingsphere.infra.executor.sql.prepare.driver.jdbc.StatementOption;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.session.query.QueryContext;

import java.sql.BatchUpdateException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;

/**
 * Driver execute batch executor.
 */
public final class DriverExecuteBatchExecutor {
    
    private final ShardingSphereConnection connection;
    
    private final ShardingSphereMetaData metaData;
    
    private final BatchPreparedStatementExecutor batchPreparedStatementExecutor;
    
    private final DriverExecutionPrepareEngine<JDBCExecutionUnit, Connection> prepareEngine;
    
    private ExecutionContext executionContext;
    
    private final List<ExecutionContext> batchExecutionContexts = new ArrayList<>();
    
    private final List<Boolean> insertValueSplits = new ArrayList<>();
    
    public DriverExecuteBatchExecutor(final ShardingSphereConnection connection, final ShardingSphereMetaData metaData, final StatementOption statementOption, final StatementManager statementManager,
                                      final ShardingSphereDatabase usedDatabase) {
        this.connection = connection;
        this.metaData = metaData;
        JDBCExecutor jdbcExecutor = new JDBCExecutor(connection.getContextManager().getExecutorEngine(), connection.getDatabaseConnectionManager().getConnectionContext());
        batchPreparedStatementExecutor = new BatchPreparedStatementExecutor(usedDatabase, jdbcExecutor, connection.getProcessId());
        prepareEngine = createDriverExecutionPrepareEngine(statementOption, statementManager, usedDatabase, metaData);
    }
    
    private DriverExecutionPrepareEngine<JDBCExecutionUnit, Connection> createDriverExecutionPrepareEngine(final StatementOption statementOption, final StatementManager statementManager,
                                                                                                           final ShardingSphereDatabase database, final ShardingSphereMetaData metaData) {
        int maxConnectionsSizePerQuery = connection.getContextManager().getMetaDataContexts().getMetaData().getProps().<Integer>getValue(ConfigurationPropertyKey.MAX_CONNECTIONS_SIZE_PER_QUERY);
        return new DriverExecutionPrepareEngine<>(JDBCDriverType.PREPARED_STATEMENT, maxConnectionsSizePerQuery, connection.getDatabaseConnectionManager(), statementManager, statementOption,
                database.getRuleMetaData().getRules(), metaData);
    }
    
    /**
     * Add batch.
     *
     * @param queryContext query context
     * @param database database
     */
    public void addBatch(final QueryContext queryContext, final ShardingSphereDatabase database) {
        executionContext = createExecutionContext(queryContext, database);
        batchExecutionContexts.add(copyExecutionContext(executionContext));
        insertValueSplits.add(!executionContext.getRouteContext().getRouteUnitInsertValueIndexes().isEmpty());
        batchPreparedStatementExecutor.addBatchForExecutionUnits(executionContext.getExecutionUnits());
    }
    
    private ExecutionContext copyExecutionContext(final ExecutionContext executionContext) {
        Collection<ExecutionUnit> executionUnits = new ArrayList<>(executionContext.getExecutionUnits().size());
        for (ExecutionUnit each : executionContext.getExecutionUnits()) {
            executionUnits.add(new ExecutionUnit(each.getDataSourceName(),
                    new SQLUnit(each.getSqlUnit().getSql(), new ArrayList<>(each.getSqlUnit().getParameters()), each.getSqlUnit().getTableRouteMappers())));
        }
        return new ExecutionContext(executionContext.getQueryContext(), executionUnits, executionContext.getRouteContext());
    }
    
    private ExecutionContext createExecutionContext(final QueryContext queryContext, final ShardingSphereDatabase database) {
        SQLAuditEngine.audit(queryContext, database);
        return new KernelProcessor().generateExecutionContext(queryContext, metaData.getGlobalRuleMetaData(), metaData.getProps());
    }
    
    /**
     * Execute batch.
     *
     * @param database database
     * @param sqlStatementContext SQL statement context
     * @param generatedValues generated values
     * @param statementOption statement option
     * @param addCallback statement add callback
     * @param replayCallback prepared statement parameters replay callback
     * @param generatedKeyCallback generated key callback
     * @return generated keys
     * @throws SQLException SQL exception
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public int[] executeBatch(final ShardingSphereDatabase database, final SQLStatementContext sqlStatementContext, final Collection<Comparable<?>> generatedValues,
                              final StatementOption statementOption, final StatementAddCallback addCallback, final PreparedStatementParametersReplayCallback replayCallback,
                              final GeneratedKeyCallback generatedKeyCallback) throws SQLException {
        if (null == executionContext || insertValueSplits.isEmpty()) {
            return new int[0];
        }
        Collection<SQLStatementContext> sqlStatementContexts = new ArrayList<>(insertValueSplits.size());
        for (int i = 0; i < insertValueSplits.size(); i++) {
            sqlStatementContexts.add(sqlStatementContext);
        }
        return new DriverTransactionalExecutor(connection).execute(database, sqlStatementContext.getSqlStatement(), batchPreparedStatementExecutor.getBatchExecutionUnits().size() > 1,
                () -> doExecuteBatch(database, statementOption, generatedValues, addCallback, replayCallback, generatedKeyCallback, sqlStatementContexts));
    }
    
    private int[] doExecuteBatch(final ShardingSphereDatabase database, final StatementOption statementOption, final Collection<Comparable<?>> generatedValues,
                                 final StatementAddCallback addCallback, final PreparedStatementParametersReplayCallback replayCallback,
                                 final GeneratedKeyCallback generatedKeyCallback, final Collection<SQLStatementContext> sqlStatementContexts) throws SQLException {
        if (hasInterleavedSQLShape()) {
            return doExecuteBatchEntries(database, sqlStatementContexts.iterator().next(), statementOption, generatedValues, addCallback, replayCallback, generatedKeyCallback);
        }
        // TODO add raw SQL executor
        initBatchPreparedStatementExecutor(database, batchPreparedStatementExecutor, executionContext, replayCallback);
        int[] result = batchPreparedStatementExecutor.executeBatch(sqlStatementContexts, insertValueSplits);
        if (statementOption.isReturnGeneratedKeys() && generatedValues.isEmpty()) {
            addCallback.add(batchPreparedStatementExecutor.getStatements(), Collections.emptyList());
            generatedKeyCallback.generateKeys();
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
    
    private int[] doExecuteBatchEntries(final ShardingSphereDatabase database, final SQLStatementContext sqlStatementContext, final StatementOption statementOption,
                                        final Collection<Comparable<?>> generatedValues, final StatementAddCallback addCallback,
                                        final PreparedStatementParametersReplayCallback replayCallback, final GeneratedKeyCallback generatedKeyCallback) throws SQLException {
        int[] result = new int[batchExecutionContexts.size()];
        boolean captureGeneratedKeys = statementOption.isReturnGeneratedKeys() && generatedValues.isEmpty();
        for (int i = 0; i < batchExecutionContexts.size(); i++) {
            try {
                result[i] = executeBatchEntry(database, sqlStatementContext, replayCallback, i);
            } catch (final BatchUpdateException ex) {
                throw createLogicalBatchUpdateException(ex, result, i);
            }
            if (captureGeneratedKeys) {
                generateBatchGeneratedKeys(addCallback, generatedKeyCallback);
            }
        }
        return result;
    }
    
    private int executeBatchEntry(final ShardingSphereDatabase database, final SQLStatementContext sqlStatementContext,
                                  final PreparedStatementParametersReplayCallback replayCallback, final int batchIndex) throws SQLException {
        ExecutionContext executionContext = batchExecutionContexts.get(batchIndex);
        batchPreparedStatementExecutor.clear();
        batchPreparedStatementExecutor.addBatchForExecutionUnits(executionContext.getExecutionUnits());
        initBatchPreparedStatementExecutor(database, batchPreparedStatementExecutor, executionContext, replayCallback);
        int[] eachResult = batchPreparedStatementExecutor.executeBatch(Collections.singletonList(sqlStatementContext), Collections.singletonList(insertValueSplits.get(batchIndex)));
        return 0 == eachResult.length ? 0 : eachResult[0];
    }
    
    private void generateBatchGeneratedKeys(final StatementAddCallback addCallback, final GeneratedKeyCallback generatedKeyCallback) throws SQLException {
        addCallback.add(batchPreparedStatementExecutor.getStatements(), Collections.emptyList());
        generatedKeyCallback.generateKeys();
    }
    
    private BatchUpdateException createLogicalBatchUpdateException(final BatchUpdateException ex, final int[] completedResults, final int failedIndex) {
        int[] physicalCounts = null == ex.getUpdateCounts() ? new int[0] : ex.getUpdateCounts();
        int[] logicalCounts = new int[failedIndex + Math.max(1, physicalCounts.length)];
        System.arraycopy(completedResults, 0, logicalCounts, 0, failedIndex);
        if (0 == physicalCounts.length) {
            logicalCounts[failedIndex] = Statement.EXECUTE_FAILED;
        } else {
            System.arraycopy(physicalCounts, 0, logicalCounts, failedIndex, physicalCounts.length);
        }
        return new BatchUpdateException(ex.getMessage(), ex.getSQLState(), ex.getErrorCode(), logicalCounts, ex);
    }
    
    private void initBatchPreparedStatementExecutor(final ShardingSphereDatabase database, final BatchPreparedStatementExecutor batchExecutor,
                                                    final ExecutionContext executionContext, final PreparedStatementParametersReplayCallback replayCallback) throws SQLException {
        List<ExecutionUnit> executionUnits = new ArrayList<>(batchExecutor.getBatchExecutionUnits().size());
        for (BatchExecutionUnit each : batchExecutor.getBatchExecutionUnits()) {
            ExecutionUnit executionUnit = each.getExecutionUnit();
            executionUnits.add(executionUnit);
        }
        new PushDownSQLExecutionCheckEngine().check(database, new ExecutionContext(executionContext.getQueryContext(), executionUnits, executionContext.getRouteContext()));
        batchExecutor.init(prepareEngine
                .prepare(database.getName(), executionContext, executionUnits, new ExecutionGroupReportContext(connection.getProcessId(), database.getName())));
        setBatchParameters(replayCallback);
    }
    
    private void setBatchParameters(final PreparedStatementParametersReplayCallback replayCallback) throws SQLException {
        for (Statement each : batchPreparedStatementExecutor.getStatements()) {
            for (List<Object> eachParams : batchPreparedStatementExecutor.getParameterSet(each)) {
                replayCallback.replay((PreparedStatement) each, eachParams);
                ((PreparedStatement) each).addBatch();
            }
        }
    }
    
    /**
     * Clear.
     */
    public void clear() {
        batchPreparedStatementExecutor.clear();
        batchExecutionContexts.clear();
        insertValueSplits.clear();
    }
}
