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

package org.apache.shardingsphere.infra.executor.kernel;

import lombok.Getter;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.exception.generic.UnknownSQLException;
import org.apache.shardingsphere.infra.executor.kernel.model.ExecutionGroup;
import org.apache.shardingsphere.infra.executor.kernel.model.ExecutionGroupContext;
import org.apache.shardingsphere.infra.executor.kernel.model.ExecutorCallback;
import org.apache.shardingsphere.infra.executor.kernel.thread.ExecutorServiceManager;

import java.sql.SQLException;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;

/**
 * Executor engine.
 */
@Getter
public final class ExecutorEngine implements AutoCloseable {
    
    private final ExecutorServiceManager executorServiceManager;
    
    private ExecutorEngine(final int executorSize) {
        executorServiceManager = new ExecutorServiceManager(executorSize);
    }
    
    /**
     * Create executor engine with executor size.
     *
     * @param executorSize executor size
     * @return created executor engine
     */
    public static ExecutorEngine createExecutorEngineWithSize(final int executorSize) {
        return new ExecutorEngine(executorSize);
    }
    
    /**
     * Execute.
     *
     * @param executionGroupContext execution group context
     * @param firstCallback first executor callback
     * @param callback other executor callback
     * @param serial whether using multi thread execute or not
     * @param <I> type of input value
     * @param <O> type of return value
     * @return execute result
     * @throws SQLException throw if execute failure
     */
    @HighFrequencyInvocation
    public <I, O> List<O> execute(final ExecutionGroupContext<I> executionGroupContext,
                                  final ExecutorCallback<I, O> firstCallback, final ExecutorCallback<I, O> callback, final boolean serial) throws SQLException {
        if (executionGroupContext.getInputGroups().isEmpty()) {
            return Collections.emptyList();
        }
        return serial
                ? serialExecute(executionGroupContext.getInputGroups().iterator(), executionGroupContext.getReportContext().getProcessId(), firstCallback, callback)
                : parallelExecute(executionGroupContext.getInputGroups().iterator(), executionGroupContext.getReportContext().getProcessId(), firstCallback, callback);
    }
    
    private <I, O> List<O> serialExecute(final Iterator<ExecutionGroup<I>> executionGroups, final String processId, final ExecutorCallback<I, O> firstCallback,
                                         final ExecutorCallback<I, O> callback) throws SQLException {
        ExecutionGroup<I> firstInputs = executionGroups.next();
        List<O> result = new LinkedList<>(syncExecute(firstInputs, processId, null == firstCallback ? callback : firstCallback));
        while (executionGroups.hasNext()) {
            result.addAll(syncExecute(executionGroups.next(), processId, callback));
        }
        return result;
    }
    
    private <I, O> List<O> parallelExecute(final Iterator<ExecutionGroup<I>> executionGroups, final String processId, final ExecutorCallback<I, O> firstCallback,
                                           final ExecutorCallback<I, O> callback) throws SQLException {
        ExecutionGroup<I> firstInputs = executionGroups.next();
        Collection<AsyncTask<O>> asyncTasks = asyncExecute(executionGroups, processId, callback);
        Collection<Exception> exceptions = new LinkedList<>();
        List<O> result = new LinkedList<>();
        try {
            result.addAll(syncExecute(firstInputs, processId, null == firstCallback ? callback : firstCallback));
        } catch (final SQLException ex) {
            exceptions.add(ex);
            // CHECKSTYLE:OFF
        } catch (final RuntimeException ex) {
            // CHECKSTYLE:ON
            exceptions.add(ex);
        }
        getGroupResults(asyncTasks, result, exceptions);
        return result;
    }
    
    private <I, O> Collection<O> syncExecute(final ExecutionGroup<I> executionGroup, final String processId, final ExecutorCallback<I, O> callback) throws SQLException {
        return callback.execute(executionGroup.getInputs(), true, processId);
    }
    
    private <I, O> Collection<AsyncTask<O>> asyncExecute(final Iterator<ExecutionGroup<I>> executionGroups, final String processId, final ExecutorCallback<I, O> callback) {
        Collection<AsyncTask<O>> result = new LinkedList<>();
        while (executionGroups.hasNext()) {
            result.add(asyncExecute(executionGroups.next(), processId, callback));
        }
        return result;
    }
    
    private <I, O> AsyncTask<O> asyncExecute(final ExecutionGroup<I> executionGroup, final String processId, final ExecutorCallback<I, O> callback) {
        AsyncTask<O> result = new AsyncTask<>(() -> callback.execute(executionGroup.getInputs(), false, processId));
        result.setFuture(executorServiceManager.getExecutorService().submit(result));
        return result;
    }
    
    private <O> void getGroupResults(final Collection<AsyncTask<O>> asyncTasks, final Collection<O> groupResults, final Collection<Exception> exceptions) throws SQLException {
        for (AsyncTask<O> each : asyncTasks) {
            try {
                groupResults.addAll(each.getFuture().get());
            } catch (final InterruptedException ex) {
                exceptions.add(new UnknownSQLException(ex));
                cancelAndAwait(asyncTasks);
                Thread.currentThread().interrupt();
                break;
            } catch (final ExecutionException ex) {
                exceptions.add(toException(ex));
            } catch (final CancellationException ignored) {
                continue;
            }
        }
        throwIfNotEmpty(exceptions);
    }
    
    private <O> void cancelAndAwait(final Collection<AsyncTask<O>> asyncTasks) {
        boolean interrupted = Thread.interrupted();
        for (AsyncTask<O> each : asyncTasks) {
            if (each.cancel()) {
                interrupted |= awaitCompletion(each);
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }
    
    private <O> boolean awaitCompletion(final AsyncTask<O> asyncTask) {
        boolean result = false;
        while (true) {
            try {
                asyncTask.awaitCompletion();
                return result;
            } catch (final InterruptedException ignored) {
                result = true;
            }
        }
    }
    
    private Exception toException(final ExecutionException exception) {
        return exception.getCause() instanceof SQLException ? (SQLException) exception.getCause() : new UnknownSQLException(exception);
    }
    
    private void throwIfNotEmpty(final Collection<Exception> exceptions) throws SQLException {
        if (exceptions.isEmpty()) {
            return;
        }
        Iterator<Exception> iterator = exceptions.iterator();
        Exception primaryException = iterator.next();
        while (iterator.hasNext()) {
            Exception each = iterator.next();
            if (primaryException != each) {
                primaryException.addSuppressed(each);
            }
        }
        throwException(primaryException);
    }
    
    private void throwException(final Exception exception) throws SQLException {
        if (exception instanceof SQLException) {
            throw (SQLException) exception;
        }
        if (exception instanceof RuntimeException) {
            throw (RuntimeException) exception;
        }
        throw new UnknownSQLException(exception);
    }
    
    @Override
    public void close() {
        executorServiceManager.close();
    }
    
    private static final class AsyncTask<O> implements Callable<Collection<O>> {
        
        private final Callable<Collection<O>> delegate;
        
        private final CountDownLatch completionLatch = new CountDownLatch(1);
        
        private final Object startLock = new Object();
        
        private boolean started;
        
        private boolean cancelledBeforeStart;
        
        private Future<Collection<O>> future;
        
        AsyncTask(final Callable<Collection<O>> delegate) {
            this.delegate = delegate;
        }
        
        void setFuture(final Future<Collection<O>> future) {
            this.future = future;
        }
        
        Future<Collection<O>> getFuture() {
            return future;
        }
        
        @Override
        public Collection<O> call() throws Exception {
            synchronized (startLock) {
                if (cancelledBeforeStart) {
                    return Collections.emptyList();
                }
                started = true;
            }
            try {
                return delegate.call();
            } finally {
                completionLatch.countDown();
            }
        }
        
        boolean cancel() {
            synchronized (startLock) {
                if (!started) {
                    cancelledBeforeStart = true;
                    future.cancel(true);
                    return false;
                }
            }
            future.cancel(true);
            return true;
        }
        
        void awaitCompletion() throws InterruptedException {
            completionLatch.await();
        }
    }
}
