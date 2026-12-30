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

import org.apache.shardingsphere.infra.exception.generic.UnknownSQLException;
import org.apache.shardingsphere.infra.executor.kernel.fixture.ExecutorCallbackFixture;
import org.apache.shardingsphere.infra.executor.kernel.model.ExecutionGroup;
import org.apache.shardingsphere.infra.executor.kernel.model.ExecutionGroupContext;
import org.apache.shardingsphere.infra.executor.kernel.model.ExecutionGroupReportContext;
import org.apache.shardingsphere.infra.executor.kernel.model.ExecutorCallback;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.Mockito.mock;

class ExecutorEngineTest {
    
    private final ExecutorEngine executorEngine = ExecutorEngine.createExecutorEngineWithSize(10);
    
    private final CountDownLatch latch = new CountDownLatch(4);
    
    private ExecutionGroupContext<Object> executionGroupContext;
    
    private ExecutorCallbackFixture firstCallback;
    
    private ExecutorCallbackFixture callback;
    
    @BeforeEach
    void setUp() {
        executionGroupContext = createMockedExecutionGroups(2, 2);
        firstCallback = new ExecutorCallbackFixture(latch);
        callback = new ExecutorCallbackFixture(latch);
    }
    
    @AfterEach
    void tearDown() {
        executorEngine.close();
    }
    
    private ExecutionGroupContext<Object> createMockedExecutionGroups(final int groupSize, final int unitSize) {
        Collection<ExecutionGroup<Object>> result = new LinkedList<>();
        for (int i = 0; i < groupSize; i++) {
            result.add(new ExecutionGroup<>(createMockedInputs(unitSize)));
        }
        return new ExecutionGroupContext<>(result, mock(ExecutionGroupReportContext.class));
    }
    
    private List<Object> createMockedInputs(final int size) {
        List<Object> result = new LinkedList<>();
        for (int j = 0; j < size; j++) {
            result.add(mock(Object.class));
        }
        return result;
    }
    
    @Test
    void assertParallelExecuteWithFirstCallback() throws SQLException, InterruptedException {
        List<String> actual = executorEngine.execute(executionGroupContext, firstCallback, callback, false);
        latch.await();
        assertThat(actual.size(), is(4));
    }
    
    @Test
    void assertSerialExecute() throws SQLException, InterruptedException {
        List<String> actual = executorEngine.execute(executionGroupContext, firstCallback, callback, true);
        latch.await();
        assertThat(actual.size(), is(4));
    }
    
    @Test
    void assertParallelExecuteThrowsWhenInterrupted() throws InterruptedException {
        CountDownLatch neverReleased = new CountDownLatch(1);
        CountDownLatch asyncStarted = new CountDownLatch(1);
        // The trunk thread interrupts itself while the async group is still running, so the
        // Future.get() that follows throws InterruptedException. A future that has already
        // completed hands back its value even with the flag set, hence the block.
        ExecutorCallback<Object, String> interruptingFirstCallback = (inputs, isTrunkThread, processId) -> {
            try {
                asyncStarted.await(30L, TimeUnit.SECONDS);
            } catch (final InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            Thread.currentThread().interrupt();
            return Collections.singletonList("succeed");
        };
        ExecutorCallback<Object, String> blockingCallback = (inputs, isTrunkThread, processId) -> {
            asyncStarted.countDown();
            try {
                neverReleased.await(30L, TimeUnit.SECONDS);
            } catch (final InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            return Collections.singletonList("succeed");
        };
        try {
            assertThrows(UnknownSQLException.class,
                    () -> executorEngine.execute(executionGroupContext, interruptingFirstCallback, blockingCallback, false));
        } finally {
            Thread.interrupted();
            neverReleased.countDown();
            asyncStarted.await(30L, TimeUnit.SECONDS);
        }
    }
    
    @Test
    void assertParallelExecuteAwaitsAsyncGroupsWhenSyncFails() throws Exception {
        CountDownLatch asyncStarted = new CountDownLatch(1);
        CountDownLatch asyncRelease = new CountDownLatch(1);
        CountDownLatch syncThrown = new CountDownLatch(1);
        AtomicBoolean asyncCompleted = new AtomicBoolean(false);
        AtomicReference<Thread> trunkThread = new AtomicReference<>();
        SQLException expected = new SQLException("sync");
        ExecutorCallback<Object, String> throwingFirstCallback = (inputs, isTrunkThread, processId) -> {
            try {
                asyncStarted.await(30L, TimeUnit.SECONDS);
            } catch (final InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            syncThrown.countDown();
            throw expected;
        };
        ExecutorCallback<Object, String> blockingCallback = (inputs, isTrunkThread, processId) -> {
            asyncStarted.countDown();
            try {
                asyncRelease.await(30L, TimeUnit.SECONDS);
            } catch (final InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            asyncCompleted.set(true);
            return Collections.singletonList("succeed");
        };
        ExecutorService executorService = Executors.newSingleThreadExecutor();
        try {
            Future<List<String>> future = executorService.submit(() -> {
                trunkThread.set(Thread.currentThread());
                return executorEngine.execute(executionGroupContext, throwingFirstCallback, blockingCallback, false);
            });
            assertTrue(asyncStarted.await(30L, TimeUnit.SECONDS));
            assertTrue(syncThrown.await(30L, TimeUnit.SECONDS));
            awaitJoinPoint(trunkThread.get(), future);
            assertFalse(future.isDone());
            asyncRelease.countDown();
            ExecutionException actual = assertThrows(ExecutionException.class, future::get);
            assertThat(actual.getCause(), sameInstance(expected));
            assertTrue(asyncCompleted.get());
        } finally {
            executorService.shutdownNow();
            asyncRelease.countDown();
        }
    }
    
    private void awaitJoinPoint(final Thread thread, final Future<?> future) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30L);
        while (!future.isDone() && System.nanoTime() < deadline) {
            Thread.State state = thread.getState();
            if (Thread.State.WAITING == state || Thread.State.TIMED_WAITING == state) {
                return;
            }
            TimeUnit.MILLISECONDS.sleep(10L);
        }
        fail("The trunk thread did not reach the async join point");
    }
    
    @Test
    void assertParallelExecutePropagatesReusedExceptionInstance() throws SQLException, InterruptedException {
        CountDownLatch asyncStarted = new CountDownLatch(1);
        CountDownLatch syncThrown = new CountDownLatch(1);
        SQLException expected = new SQLException("shared");
        ExecutorCallback<Object, String> throwingFirstCallback = (inputs, isTrunkThread, processId) -> {
            try {
                asyncStarted.await(30L, TimeUnit.SECONDS);
            } catch (final InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            syncThrown.countDown();
            throw expected;
        };
        ExecutorCallback<Object, String> throwingCallback = (inputs, isTrunkThread, processId) -> {
            asyncStarted.countDown();
            try {
                syncThrown.await(30L, TimeUnit.SECONDS);
            } catch (final InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            throw expected;
        };
        SQLException actual = assertThrows(SQLException.class, () -> executorEngine.execute(executionGroupContext, throwingFirstCallback, throwingCallback, false));
        assertThat(actual, sameInstance(expected));
    }
    
    @Test
    void assertParallelExecuteAwaitsWorkerExitWhenInterrupted() throws Exception {
        CountDownLatch asyncStarted = new CountDownLatch(1);
        CountDownLatch workerInterrupted = new CountDownLatch(1);
        CountDownLatch exitRelease = new CountDownLatch(1);
        AtomicBoolean workerCompleted = new AtomicBoolean(false);
        AtomicBoolean interruptPreserved = new AtomicBoolean(false);
        AtomicReference<Thread> trunkThread = new AtomicReference<>();
        ExecutorCallback<Object, String> interruptingFirstCallback = (inputs, isTrunkThread, processId) -> {
            try {
                asyncStarted.await(30L, TimeUnit.SECONDS);
            } catch (final InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            Thread.currentThread().interrupt();
            return Collections.singletonList("succeed");
        };
        ExecutorCallback<Object, String> delayingCallback = (inputs, isTrunkThread, processId) -> {
            asyncStarted.countDown();
            try {
                exitRelease.await(30L, TimeUnit.SECONDS);
            } catch (final InterruptedException ignored) {
                workerInterrupted.countDown();
            }
            awaitUninterruptibly(exitRelease);
            workerCompleted.set(true);
            return Collections.singletonList("succeed");
        };
        ExecutorService executorService = Executors.newSingleThreadExecutor();
        try {
            Future<List<String>> future = executorService.submit(() -> {
                trunkThread.set(Thread.currentThread());
                try {
                    return executorEngine.execute(executionGroupContext, interruptingFirstCallback, delayingCallback, false);
                } finally {
                    interruptPreserved.set(Thread.currentThread().isInterrupted());
                }
            });
            assertTrue(workerInterrupted.await(30L, TimeUnit.SECONDS));
            awaitJoinPoint(trunkThread.get(), future);
            assertFalse(future.isDone());
            exitRelease.countDown();
            ExecutionException actual = assertThrows(ExecutionException.class, future::get);
            assertThat(actual.getCause(), isA(UnknownSQLException.class));
            assertTrue(workerCompleted.get());
            assertTrue(interruptPreserved.get());
        } finally {
            executorService.shutdownNow();
            exitRelease.countDown();
        }
    }
    
    private void awaitUninterruptibly(final CountDownLatch latch) {
        while (true) {
            try {
                latch.await();
                return;
            } catch (final InterruptedException ignored) {
                continue;
            }
        }
    }
    
    @Test
    void assertParallelExecuteCompletesWhenExecutorShutDown() throws Exception {
        ExecutorEngine shutdownEngine = ExecutorEngine.createExecutorEngineWithSize(1);
        CountDownLatch asyncStarted = new CountDownLatch(1);
        CountDownLatch workerBlocked = new CountDownLatch(1);
        SQLException expected = new SQLException("sync");
        ExecutorCallback<Object, String> throwingFirstCallback = (inputs, isTrunkThread, processId) -> {
            try {
                asyncStarted.await(30L, TimeUnit.SECONDS);
            } catch (final InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            throw expected;
        };
        ExecutorCallback<Object, String> blockingCallback = (inputs, isTrunkThread, processId) -> {
            asyncStarted.countDown();
            try {
                workerBlocked.await(30L, TimeUnit.SECONDS);
            } catch (final InterruptedException ignored) {
                return Collections.singletonList("interrupted");
            }
            return Collections.singletonList("succeed");
        };
        ExecutorService executorService = Executors.newSingleThreadExecutor();
        try {
            ExecutionGroupContext<Object> context = createMockedExecutionGroups(3, 2);
            Future<List<String>> future = executorService.submit(() -> shutdownEngine.execute(context, throwingFirstCallback, blockingCallback, false));
            assertTrue(asyncStarted.await(30L, TimeUnit.SECONDS));
            shutdownEngine.close();
            ExecutionException actual = assertThrows(ExecutionException.class, () -> future.get(30L, TimeUnit.SECONDS));
            assertThat(actual.getCause(), sameInstance(expected));
        } finally {
            executorService.shutdownNow();
            workerBlocked.countDown();
            shutdownEngine.close();
        }
    }
}
