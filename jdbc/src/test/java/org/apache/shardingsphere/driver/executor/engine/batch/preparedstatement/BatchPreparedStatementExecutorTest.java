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

import lombok.SneakyThrows;
import org.apache.shardingsphere.infra.binder.context.segment.table.TablesContext;
import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.executor.kernel.ExecutorEngine;
import org.apache.shardingsphere.infra.executor.kernel.model.ExecutionGroup;
import org.apache.shardingsphere.infra.executor.kernel.model.ExecutionGroupContext;
import org.apache.shardingsphere.infra.executor.kernel.model.ExecutionGroupReportContext;
import org.apache.shardingsphere.infra.executor.sql.context.ExecutionUnit;
import org.apache.shardingsphere.infra.executor.sql.context.SQLUnit;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.ConnectionMode;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.SQLExecutorExceptionHandler;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.driver.jdbc.JDBCExecutionUnit;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.driver.jdbc.JDBCExecutor;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.rule.attribute.RuleAttributes;
import org.apache.shardingsphere.infra.rule.attribute.datanode.DataNodeRuleAttribute;
import org.apache.shardingsphere.infra.session.connection.ConnectionContext;
import org.apache.shardingsphere.sharding.rule.ShardingRule;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.internal.configuration.plugins.Plugins;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BatchPreparedStatementExecutorTest {
    
    private static final String SQL = "DELETE FROM table_x WHERE id=?";
    
    private final ExecutorEngine executorEngine = ExecutorEngine.createExecutorEngineWithSize(Runtime.getRuntime().availableProcessors() * 2 - 1);
    
    private BatchPreparedStatementExecutor executor;
    
    @Mock
    private SQLStatementContext sqlStatementContext;
    
    @BeforeEach
    void setUp() {
        SQLExecutorExceptionHandler.setExceptionThrown(true);
        String processId = new UUID(ThreadLocalRandom.current().nextLong(), ThreadLocalRandom.current().nextLong()).toString().replace("-", "");
        executor = new BatchPreparedStatementExecutor(mockDatabase(), new JDBCExecutor(executorEngine, mock(ConnectionContext.class, RETURNS_DEEP_STUBS)), processId);
        when(sqlStatementContext.getTablesContext()).thenReturn(mock(TablesContext.class));
    }
    
    private ShardingSphereDatabase mockDatabase() {
        return mockDatabase(true);
    }
    
    private ShardingSphereDatabase mockDatabase(final boolean needAccumulate) {
        ShardingSphereDatabase result = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        when(result.getName()).thenReturn("foo_db");
        RuleMetaData ruleMetaData = new RuleMetaData(Collections.singleton(mockShardingRule(needAccumulate)));
        when(result.getRuleMetaData()).thenReturn(ruleMetaData);
        return result;
    }
    
    private ShardingRule mockShardingRule(final boolean needAccumulate) {
        ShardingRule result = mock(ShardingRule.class, RETURNS_DEEP_STUBS);
        DataNodeRuleAttribute ruleAttribute = mock(DataNodeRuleAttribute.class);
        when(ruleAttribute.isNeedAccumulate(any())).thenReturn(needAccumulate);
        when(result.getAttributes()).thenReturn(new RuleAttributes(ruleAttribute));
        return result;
    }
    
    @AfterEach
    void tearDown() {
        executorEngine.close();
    }
    
    @Test
    void assertNoPreparedStatement() throws SQLException {
        PreparedStatement preparedStatement = getPreparedStatement();
        when(preparedStatement.executeBatch()).thenReturn(new int[]{0, 0});
        setExecutionGroups(Collections.singleton(preparedStatement));
        assertThat(executor.executeBatch(Arrays.asList(sqlStatementContext, sqlStatementContext), Arrays.asList(false, false)), is(new int[]{0, 0}));
    }
    
    @Test
    void assertExecuteBatchForSinglePreparedStatementSuccess() throws SQLException {
        PreparedStatement preparedStatement = getPreparedStatement();
        when(preparedStatement.executeBatch()).thenReturn(new int[]{10, 20});
        setExecutionGroups(Collections.singleton(preparedStatement));
        assertThat(executor.executeBatch(Arrays.asList(sqlStatementContext, sqlStatementContext), Arrays.asList(false, false)), is(new int[]{10, 20}));
        verify(preparedStatement).executeBatch();
    }
    
    @Test
    void assertExecuteBatchForMultiplePreparedStatementsSuccess() throws SQLException {
        PreparedStatement preparedStatement1 = getPreparedStatement();
        PreparedStatement preparedStatement2 = getPreparedStatement();
        when(preparedStatement1.executeBatch()).thenReturn(new int[]{10, 20});
        when(preparedStatement2.executeBatch()).thenReturn(new int[]{20, 40});
        setExecutionGroups(Arrays.asList(preparedStatement1, preparedStatement2));
        assertThat(executor.executeBatch(Arrays.asList(sqlStatementContext, sqlStatementContext), Arrays.asList(false, false)), is(new int[]{30, 60}));
        verify(preparedStatement1).executeBatch();
        verify(preparedStatement2).executeBatch();
    }
    
    @Test
    void assertExecuteBatchWithSuccessNoInfo() throws SQLException {
        PreparedStatement preparedStatement1 = getPreparedStatement();
        PreparedStatement preparedStatement2 = getPreparedStatement();
        when(preparedStatement1.executeBatch()).thenReturn(new int[]{Statement.SUCCESS_NO_INFO, Statement.SUCCESS_NO_INFO});
        when(preparedStatement2.executeBatch()).thenReturn(new int[]{Statement.SUCCESS_NO_INFO, Statement.SUCCESS_NO_INFO});
        setExecutionGroups(Arrays.asList(preparedStatement1, preparedStatement2));
        assertThat(executor.executeBatch(Arrays.asList(sqlStatementContext, sqlStatementContext), Arrays.asList(false, false)),
                is(new int[]{Statement.SUCCESS_NO_INFO, Statement.SUCCESS_NO_INFO}));
    }
    
    @Test
    void assertExecuteBatchWithMixedKnownAndUnknownResult() throws SQLException {
        PreparedStatement preparedStatement1 = getPreparedStatement();
        PreparedStatement preparedStatement2 = getPreparedStatement();
        when(preparedStatement1.executeBatch()).thenReturn(new int[]{1, 1});
        when(preparedStatement2.executeBatch()).thenReturn(new int[]{Statement.SUCCESS_NO_INFO, Statement.SUCCESS_NO_INFO});
        setExecutionGroups(Arrays.asList(preparedStatement1, preparedStatement2));
        assertThat(executor.executeBatch(Arrays.asList(sqlStatementContext, sqlStatementContext), Arrays.asList(false, false)),
                is(new int[]{Statement.SUCCESS_NO_INFO, Statement.SUCCESS_NO_INFO}));
    }
    
    @Test
    void assertExecuteBatchWithExecutionFailedResult() throws SQLException {
        PreparedStatement preparedStatement1 = getPreparedStatement();
        PreparedStatement preparedStatement2 = getPreparedStatement();
        when(preparedStatement1.executeBatch()).thenReturn(new int[]{1, 1});
        when(preparedStatement2.executeBatch()).thenReturn(new int[]{Statement.EXECUTE_FAILED, Statement.EXECUTE_FAILED});
        setExecutionGroups(Arrays.asList(preparedStatement1, preparedStatement2));
        assertThat(executor.executeBatch(Arrays.asList(sqlStatementContext, sqlStatementContext), Arrays.asList(false, false)),
                is(new int[]{Statement.EXECUTE_FAILED, Statement.EXECUTE_FAILED}));
    }
    
    @Test
    void assertExecuteBatchWithPerStatementAccumulation() throws SQLException {
        BatchPreparedStatementExecutor noAccumulateExecutor = new BatchPreparedStatementExecutor(mockDatabase(false),
                new JDBCExecutor(executorEngine, mock(ConnectionContext.class, RETURNS_DEEP_STUBS)), UUID.randomUUID().toString());
        PreparedStatement preparedStatement1 = getPreparedStatement();
        PreparedStatement preparedStatement2 = getPreparedStatement();
        when(preparedStatement1.executeBatch()).thenReturn(new int[]{1, 1});
        when(preparedStatement2.executeBatch()).thenReturn(new int[]{2, 2});
        setExecutionGroups(noAccumulateExecutor, Arrays.asList(preparedStatement1, preparedStatement2));
        assertThat(noAccumulateExecutor.executeBatch(Arrays.asList(sqlStatementContext, sqlStatementContext), Arrays.asList(false, true)), is(new int[]{1, 3}));
    }
    
    @Test
    void assertExecuteBatchWithMixedSplitAndNonSplitEntries() throws SQLException {
        BatchPreparedStatementExecutor noAccumulateExecutor = new BatchPreparedStatementExecutor(mockDatabase(false),
                new JDBCExecutor(executorEngine, mock(ConnectionContext.class, RETURNS_DEEP_STUBS)), UUID.randomUUID().toString());
        PreparedStatement shadowPreparedStatement = getPreparedStatement();
        PreparedStatement productionPreparedStatement = getPreparedStatement();
        PreparedStatement nonSplitPreparedStatement = getPreparedStatement();
        when(shadowPreparedStatement.executeBatch()).thenReturn(new int[]{1});
        when(productionPreparedStatement.executeBatch()).thenReturn(new int[]{1});
        when(nonSplitPreparedStatement.executeBatch()).thenReturn(new int[]{2});
        setMixedExecutionGroups(noAccumulateExecutor, shadowPreparedStatement, productionPreparedStatement, nonSplitPreparedStatement);
        assertThat(noAccumulateExecutor.executeBatch(Arrays.asList(sqlStatementContext, sqlStatementContext), Arrays.asList(true, false)), is(new int[]{2, 2}));
    }
    
    @Test
    void assertExecuteBatchForSinglePreparedStatementFailure() throws SQLException {
        PreparedStatement preparedStatement = getPreparedStatement();
        SQLException ex = new SQLException("");
        when(preparedStatement.executeBatch()).thenThrow(ex);
        setExecutionGroups(Collections.singleton(preparedStatement));
        assertThrows(SQLException.class, () -> executor.executeBatch(Arrays.asList(sqlStatementContext, sqlStatementContext), Arrays.asList(false, false)));
        verify(preparedStatement).executeBatch();
    }
    
    @Test
    void assertExecuteBatchForMultiplePreparedStatementsFailure() throws SQLException {
        PreparedStatement preparedStatement1 = getPreparedStatement();
        PreparedStatement preparedStatement2 = getPreparedStatement();
        SQLException ex = new SQLException("");
        when(preparedStatement1.executeBatch()).thenThrow(ex);
        setExecutionGroups(Arrays.asList(preparedStatement1, preparedStatement2));
        assertThrows(SQLException.class, () -> executor.executeBatch(Arrays.asList(sqlStatementContext, sqlStatementContext), Arrays.asList(false, false)));
    }
    
    private PreparedStatement getPreparedStatement() throws SQLException {
        PreparedStatement result = mock(PreparedStatement.class, RETURNS_DEEP_STUBS);
        when(result.getConnection().getMetaData().getURL()).thenReturn("jdbc:h2:mem:primary_ds;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false;MODE=MYSQL");
        return result;
    }
    
    private void setExecutionGroups(final Collection<PreparedStatement> preparedStatements) {
        setExecutionGroups(executor, preparedStatements);
    }
    
    private void setExecutionGroups(final BatchPreparedStatementExecutor target, final Collection<PreparedStatement> preparedStatements) {
        Collection<ExecutionGroup<JDBCExecutionUnit>> executionGroups = new LinkedList<>();
        List<JDBCExecutionUnit> executionUnits = new LinkedList<>();
        executionGroups.add(new ExecutionGroup<>(executionUnits));
        Collection<BatchExecutionUnit> batchExecutionUnits = new LinkedList<>();
        for (PreparedStatement each : preparedStatements) {
            BatchExecutionUnit batchExecutionUnit = new BatchExecutionUnit(new ExecutionUnit("ds_0", new SQLUnit(SQL, Collections.singletonList(1))));
            batchExecutionUnit.mapAddBatchCount(0);
            batchExecutionUnit.mapAddBatchCount(1);
            batchExecutionUnits.add(batchExecutionUnit);
            executionUnits.add(new JDBCExecutionUnit(new ExecutionUnit("ds_0", new SQLUnit(SQL, Collections.singletonList(1))), ConnectionMode.MEMORY_STRICTLY, each));
        }
        setFields(target, executionGroups, batchExecutionUnits);
    }
    
    private void setMixedExecutionGroups(final BatchPreparedStatementExecutor target, final PreparedStatement shadowPreparedStatement,
                                         final PreparedStatement productionPreparedStatement, final PreparedStatement nonSplitPreparedStatement) {
        Collection<ExecutionGroup<JDBCExecutionUnit>> executionGroups = new LinkedList<>();
        List<JDBCExecutionUnit> executionUnits = new LinkedList<>();
        Collection<BatchExecutionUnit> batchExecutionUnits = new LinkedList<>();
        addBatchExecutionUnit(executionUnits, batchExecutionUnits, shadowPreparedStatement, "shadow_sql", 0);
        addBatchExecutionUnit(executionUnits, batchExecutionUnits, productionPreparedStatement, "production_sql", 0);
        addBatchExecutionUnit(executionUnits, batchExecutionUnits, nonSplitPreparedStatement, "non_split_sql", 1);
        executionGroups.add(new ExecutionGroup<>(executionUnits));
        setFields(target, executionGroups, batchExecutionUnits);
    }
    
    private void addBatchExecutionUnit(final List<JDBCExecutionUnit> executionUnits, final Collection<BatchExecutionUnit> batchExecutionUnits,
                                       final PreparedStatement preparedStatement, final String sql, final int batchCount) {
        ExecutionUnit executionUnit = new ExecutionUnit("ds_0", new SQLUnit(sql, Collections.singletonList(1)));
        BatchExecutionUnit batchExecutionUnit = new BatchExecutionUnit(executionUnit);
        batchExecutionUnit.mapAddBatchCount(batchCount);
        batchExecutionUnits.add(batchExecutionUnit);
        executionUnits.add(new JDBCExecutionUnit(executionUnit, ConnectionMode.MEMORY_STRICTLY, preparedStatement));
    }
    
    @SneakyThrows(ReflectiveOperationException.class)
    private void setFields(final BatchPreparedStatementExecutor target, final Collection<ExecutionGroup<JDBCExecutionUnit>> executionGroups, final Collection<BatchExecutionUnit> batchExecutionUnits) {
        String processId = new UUID(ThreadLocalRandom.current().nextLong(), ThreadLocalRandom.current().nextLong()).toString().replace("-", "");
        Plugins.getMemberAccessor().set(BatchPreparedStatementExecutor.class.getDeclaredField("executionGroupContext"), target,
                new ExecutionGroupContext<>(executionGroups, new ExecutionGroupReportContext(processId, "logic_db")));
        Plugins.getMemberAccessor().set(BatchPreparedStatementExecutor.class.getDeclaredField("batchExecutionUnits"), target, batchExecutionUnits);
        Plugins.getMemberAccessor().set(BatchPreparedStatementExecutor.class.getDeclaredField("batchCount"), target, 2);
    }
}
