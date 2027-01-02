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
import java.sql.SQLRecoverableException;
import java.sql.SQLTransientException;
import java.sql.Statement;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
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
    
    private static final int MAX_CANCEL_RETRY_COUNT = 10;
    
    private static final ExecutorService CANCEL_RETRY_EXECUTOR = Executors.newCachedThreadPool(ExecutorThreadFactoryBuilder.build("pipeline-query-cancel-%d"));
    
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
            checkNotCanceling(table);
            ResultSet result = preparedStatement.executeQuery();
            checkNotCanceling(table);
            return result;
        } finally {
            executingStatement.set(null);
        }
    }
    
    private void checkNotCanceling(final QualifiedTable table) {
        ShardingSpherePreconditions.checkState(!isCanceling(), () -> new PipelineJobCancelingException("Query canceled, qualified table: %s", table));
    }
    
    @Override
    public void cancel() {
        canceling.set(true);
        Statement statement = currentStatement.get();
        if (null == statement) {
            log.info("cancel, statement is null");
            return;
        }
        if (cancel(statement) && isExecuting(statement)) {
            CANCEL_RETRY_EXECUTOR.execute(() -> retryCancel(statement));
        }
    }
    
    private boolean cancel(final Statement statement) {
        try {
            statement.cancel();
            return true;
        } catch (final SQLFeatureNotSupportedException ex) {
            log.info("cancel is not supported: {}", ex.getMessage());
            return false;
        } catch (final SQLTransientException | SQLRecoverableException ex) {
            log.info("cancel failed, recoverable: {}", ex.getMessage());
            return true;
            // CHECKSTYLE:OFF
        } catch (final SQLException | RuntimeException ex) {
            // CHECKSTYLE:ON
            log.info("cancel failed: {}", ex.getMessage());
            return false;
        }
    }
    
    private boolean isExecuting(final Statement statement) {
        return statement == executingStatement.get();
    }
    
    private void retryCancel(final Statement statement) {
        for (int i = 0; i < MAX_CANCEL_RETRY_COUNT; i++) {
            if (!waitForRetryInterval() || !isExecuting(statement) || !cancel(statement)) {
                return;
            }
        }
    }
    
    private boolean waitForRetryInterval() {
        try {
            TimeUnit.MILLISECONDS.sleep(CANCEL_RETRY_INTERVAL_MILLIS);
            return true;
        } catch (final InterruptedException ignored) {
            Thread.currentThread().interrupt();
            return false;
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
