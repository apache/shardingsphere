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

package org.apache.shardingsphere.mcp.core.session;

import org.apache.shardingsphere.mcp.api.session.MCPSessionIdentity;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MCPSessionExecutionCoordinatorTest {
    
    @Test
    void assertExecuteWithSessionLock() {
        MCPSessionManager sessionManager = new MCPSessionManager(Collections.emptyMap());
        sessionManager.createSession(new MCPSessionIdentity("session-1", "", "", Map.of()));
        MCPSessionExecutionCoordinator coordinator = new MCPSessionExecutionCoordinator(sessionManager);
        String actual = coordinator.executeWithSessionLock("session-1", () -> "done");
        assertThat(actual, is("done"));
    }
    
    @Test
    void assertExecuteWithSessionLockAndMissingSession() {
        MCPSessionExecutionCoordinator coordinator = new MCPSessionExecutionCoordinator(new MCPSessionManager(Collections.emptyMap()));
        MCPSessionNotExistedException actual = assertThrows(MCPSessionNotExistedException.class, () -> coordinator.executeWithSessionLock("session-1", () -> "done"));
        assertThat(actual.getMessage(), is("Session does not exist."));
    }
    
    @Test
    void assertExecuteSerializesSameSession() throws InterruptedException, ExecutionException {
        MCPSessionManager sessionManager = new MCPSessionManager(Collections.emptyMap());
        sessionManager.createSession(new MCPSessionIdentity("session-1", "", "", Map.of()));
        MCPSessionExecutionCoordinator coordinator = new MCPSessionExecutionCoordinator(sessionManager);
        CountDownLatch firstExecutionStarted = new CountDownLatch(1);
        CountDownLatch releaseFirstExecution = new CountDownLatch(1);
        CountDownLatch secondExecutionAttempted = new CountDownLatch(1);
        CountDownLatch secondExecutionStarted = new CountDownLatch(1);
        ExecutorService executorService = Executors.newFixedThreadPool(2);
        try {
            Future<String> firstFuture = executorService.submit(() -> coordinator.executeWithSessionLock("session-1", () -> {
                firstExecutionStarted.countDown();
                awaitLatch(releaseFirstExecution);
                return "first";
            }));
            assertTrue(firstExecutionStarted.await(1, TimeUnit.SECONDS));
            assertFalse(firstFuture.isDone());
            Future<String> secondFuture = executorService.submit(() -> {
                secondExecutionAttempted.countDown();
                return coordinator.executeWithSessionLock("session-1", () -> recordExecutionStarted(secondExecutionStarted, "second"));
            });
            assertFalse(secondFuture.isDone());
            assertTrue(secondExecutionAttempted.await(1, TimeUnit.SECONDS));
            assertFalse(secondExecutionStarted.await(200, TimeUnit.MILLISECONDS));
            releaseFirstExecution.countDown();
            assertThat(firstFuture.get(), is("first"));
            assertThat(secondFuture.get(), is("second"));
        } finally {
            releaseFirstExecution.countDown();
            executorService.shutdownNow();
        }
    }
    
    private String recordExecutionStarted(final CountDownLatch executionStarted, final String response) {
        executionStarted.countDown();
        return response;
    }
    
    @Test
    void assertExecuteAllowsDifferentSessionsConcurrently() throws InterruptedException, ExecutionException {
        MCPSessionManager sessionManager = new MCPSessionManager(Collections.emptyMap());
        sessionManager.createSession(new MCPSessionIdentity("session-1", "", "", Map.of()));
        sessionManager.createSession(new MCPSessionIdentity("session-2", "", "", Map.of()));
        MCPSessionExecutionCoordinator coordinator = new MCPSessionExecutionCoordinator(sessionManager);
        CountDownLatch executionsStarted = new CountDownLatch(2);
        CountDownLatch releaseExecutions = new CountDownLatch(1);
        ExecutorService executorService = Executors.newFixedThreadPool(2);
        try {
            Future<String> firstFuture = executorService.submit(() -> coordinator.executeWithSessionLock("session-1", () -> executeConcurrently(executionsStarted, releaseExecutions, "first")));
            Future<String> secondFuture = executorService.submit(() -> coordinator.executeWithSessionLock("session-2", () -> executeConcurrently(executionsStarted, releaseExecutions, "second")));
            assertTrue(executionsStarted.await(1, TimeUnit.SECONDS));
            assertFalse(firstFuture.isDone());
            assertFalse(secondFuture.isDone());
            releaseExecutions.countDown();
            assertThat(firstFuture.get(), is("first"));
            assertThat(secondFuture.get(), is("second"));
        } finally {
            releaseExecutions.countDown();
            executorService.shutdownNow();
        }
    }
    
    private String executeConcurrently(final CountDownLatch executionsStarted, final CountDownLatch releaseExecutions, final String response) {
        executionsStarted.countDown();
        awaitLatch(releaseExecutions);
        return response;
    }
    
    @Test
    void assertCloseSessionWaitsForGuardedExecution() throws InterruptedException, ExecutionException {
        MCPSessionManager sessionManager = new MCPSessionManager(Collections.emptyMap());
        sessionManager.createSession(new MCPSessionIdentity("session-1", "", "", Map.of()));
        MCPSessionExecutionCoordinator coordinator = new MCPSessionExecutionCoordinator(sessionManager);
        CountDownLatch executionStarted = new CountDownLatch(1);
        CountDownLatch releaseExecution = new CountDownLatch(1);
        CountDownLatch closeCompleted = new CountDownLatch(1);
        ExecutorService executorService = Executors.newFixedThreadPool(2);
        try {
            Future<String> executionFuture = executorService.submit(() -> coordinator.executeWithSessionLock("session-1", () -> {
                executionStarted.countDown();
                awaitLatch(releaseExecution);
                return "done";
            }));
            assertTrue(executionStarted.await(1, TimeUnit.SECONDS));
            assertFalse(executionFuture.isDone());
            Future<Void> closeFuture = executorService.submit(() -> {
                coordinator.closeSession("session-1");
                closeCompleted.countDown();
                return null;
            });
            assertFalse(closeFuture.isDone());
            assertFalse(closeCompleted.await(200, TimeUnit.MILLISECONDS));
            releaseExecution.countDown();
            assertThat(executionFuture.get(), is("done"));
            closeFuture.get();
            assertFalse(sessionManager.hasSession("session-1"));
        } finally {
            executorService.shutdownNow();
        }
    }
    
    @Test
    void assertCloseAllSessions() {
        MCPSessionManager sessionManager = new MCPSessionManager(Collections.emptyMap());
        sessionManager.createSession(new MCPSessionIdentity("session-1", "", "", Map.of()));
        sessionManager.createSession(new MCPSessionIdentity("session-2", "", "", Map.of()));
        MCPSessionExecutionCoordinator coordinator = new MCPSessionExecutionCoordinator(sessionManager);
        coordinator.closeAllSessions();
        assertFalse(sessionManager.hasSession("session-1"));
        assertFalse(sessionManager.hasSession("session-2"));
    }
    
    private void awaitLatch(final CountDownLatch latch) {
        try {
            if (!latch.await(1, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out while waiting for test coordination.");
            }
        } catch (final InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }
}
