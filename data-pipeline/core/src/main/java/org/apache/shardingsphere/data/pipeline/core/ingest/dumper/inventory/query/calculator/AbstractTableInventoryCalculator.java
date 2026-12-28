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

package org.apache.shardingsphere.data.pipeline.core.ingest.dumper.inventory.query.calculator;

import lombok.extern.slf4j.Slf4j;
import org.apache.shardingsphere.data.pipeline.core.exception.PipelineJobCancelingException;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.apache.shardingsphere.infra.executor.kernel.thread.ExecutorThreadFactoryBuilder;
import org.apache.shardingsphere.infra.metadata.database.schema.QualifiedTable;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.Statement;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Abstract table inventory calculator.
 *
 * @param <S> the type of result
 */
@Slf4j
public abstract class AbstractTableInventoryCalculator<S> implements TableInventoryCalculator<S> {
    
    private static final long CANCEL_RETRY_INTERVAL_MILLIS = 500L;
    
    private static final ScheduledExecutorService CANCEL_RETRY_EXECUTOR = Executors.newSingleThreadScheduledExecutor(ExecutorThreadFactoryBuilder.build("pipeline-query-cancel-%d"));
    
    private final AtomicBoolean canceling = new AtomicBoolean(false);
    
    private final AtomicReference<Statement> currentStatement = new AtomicReference<>();
    
    private final AtomicReference<Statement> executingStatement = new AtomicReference<>();
    
    protected final void setCurrentStatement(final Statement statement) {
        currentStatement.set(statement);
    }
    
    protected final ResultSet executeCancelableQuery(final PreparedStatement preparedStatement, final QualifiedTable table) throws SQLException {
        currentStatement.set(preparedStatement);
        executingStatement.set(preparedStatement);
        try {
            ShardingSpherePreconditions.checkState(!isCanceling(), () -> new PipelineJobCancelingException("Query canceled, qualified table: %s", table));
            return preparedStatement.executeQuery();
        } finally {
            executingStatement.set(null);
        }
    }
    
    @Override
    public void cancel() {
        canceling.set(true);
        Statement statement = currentStatement.get();
        if (null == statement) {
            log.info("cancel, statement is null");
            return;
        }
        cancel(statement);
    }
    
    private void cancel(final Statement statement) {
        try {
            statement.cancel();
        } catch (final SQLFeatureNotSupportedException ex) {
            log.info("cancel is not supported: {}", ex.getMessage());
            return;
            // CHECKSTYLE:OFF
        } catch (final SQLException | RuntimeException ex) {
            // CHECKSTYLE:ON
            log.info("cancel failed: {}", ex.getMessage());
        }
        if (isExecuting(statement)) {
            CANCEL_RETRY_EXECUTOR.schedule(() -> retryCancel(statement), CANCEL_RETRY_INTERVAL_MILLIS, TimeUnit.MILLISECONDS);
        }
    }
    
    private boolean isExecuting(final Statement statement) {
        return statement == executingStatement.get();
    }
    
    private void retryCancel(final Statement statement) {
        if (isExecuting(statement)) {
            cancel(statement);
        }
    }
    
    /**
     * Is canceling.
     *
     * @return is canceling or not
     */
    public final boolean isCanceling() {
        return canceling.get();
    }
}
