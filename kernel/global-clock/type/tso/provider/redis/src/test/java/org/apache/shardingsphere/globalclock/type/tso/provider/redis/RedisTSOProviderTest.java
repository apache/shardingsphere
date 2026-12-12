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

package org.apache.shardingsphere.globalclock.type.tso.provider.redis;

import org.apache.shardingsphere.globalclock.provider.GlobalClockProvider;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.mockito.internal.configuration.plugins.Plugins;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.exceptions.JedisConnectionException;
import redis.clients.jedis.params.SetParams;

import java.util.Arrays;
import java.util.Collections;
import java.util.Properties;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledFuture;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RedisTSOProviderTest {
    
    private static final String LOCK_KEY = "csn_lock";
    
    private final Jedis jedis = mock(Jedis.class);
    
    private final ExecutorService anotherThreadExecutor = Executors.newSingleThreadExecutor();
    
    @AfterEach
    void tearDown() {
        anotherThreadExecutor.shutdownNow();
    }
    
    @Test
    void assertTryLock() {
        when(jedis.set(eq(LOCK_KEY), anyString(), any(SetParams.class))).thenReturn("OK");
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            GlobalClockProvider provider = createProvider();
            assertTrue(provider.tryLock(0L));
            provider.unlock();
        }
    }
    
    @Test
    void assertTryLockAfterRetry() {
        when(jedis.set(eq(LOCK_KEY), anyString(), any(SetParams.class))).thenReturn(null, "OK");
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            GlobalClockProvider provider = createProvider();
            assertTrue(provider.tryLock(1000L));
            provider.unlock();
        }
    }
    
    @Test
    void assertTryLockWhenRedisLockTimeout() throws ExecutionException, InterruptedException {
        when(jedis.set(eq(LOCK_KEY), anyString(), any(SetParams.class))).thenReturn(null, "OK");
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            GlobalClockProvider provider = createProvider();
            assertFalse(provider.tryLock(0L));
            assertTrue(anotherThreadExecutor.submit(() -> provider.tryLock(0L)).get());
            anotherThreadExecutor.submit(provider::unlock).get();
        }
    }
    
    @Test
    void assertTryLockWhenRedisFailed() throws ExecutionException, InterruptedException {
        when(jedis.set(eq(LOCK_KEY), anyString(), any(SetParams.class))).thenThrow(JedisConnectionException.class).thenReturn("OK");
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            GlobalClockProvider provider = createProvider();
            assertThrows(JedisConnectionException.class, () -> provider.tryLock(0L));
            verify(jedis).eval(contains("del"), eq(Collections.singletonList(LOCK_KEY)), anyList());
            assertTrue(anotherThreadExecutor.submit(() -> provider.tryLock(0L)).get());
            anotherThreadExecutor.submit(provider::unlock).get();
        }
    }
    
    @Test
    void assertTryLockWhenRedisFailedAndLockDeletionFailed() {
        when(jedis.set(eq(LOCK_KEY), anyString(), any(SetParams.class))).thenThrow(new JedisConnectionException("foo_set_error"));
        when(jedis.eval(contains("del"), anyList(), anyList())).thenThrow(new JedisConnectionException("foo_del_error"));
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            GlobalClockProvider provider = createProvider();
            assertThat(assertThrows(JedisConnectionException.class, () -> provider.tryLock(0L)).getSuppressed().length, is(1));
        }
    }
    
    @Test
    void assertTryLockWhenLockedByAnotherThread() throws ExecutionException, InterruptedException {
        when(jedis.set(eq(LOCK_KEY), anyString(), any(SetParams.class))).thenReturn("OK");
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            GlobalClockProvider provider = createProvider();
            assertTrue(anotherThreadExecutor.submit(() -> provider.tryLock(0L)).get());
            assertFalse(provider.tryLock(0L));
            anotherThreadExecutor.submit(provider::unlock).get();
        }
    }
    
    @Test
    void assertTryLockWhenInterrupted() {
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            GlobalClockProvider provider = createProvider();
            Thread.currentThread().interrupt();
            assertFalse(provider.tryLock(0L));
            assertTrue(Thread.interrupted());
        }
    }
    
    @Test
    void assertUnlock() throws ExecutionException, InterruptedException {
        when(jedis.set(eq(LOCK_KEY), anyString(), any(SetParams.class))).thenReturn("OK");
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            GlobalClockProvider provider = createProvider();
            provider.tryLock(0L);
            provider.unlock();
            assertTrue(anotherThreadExecutor.submit(() -> provider.tryLock(0L)).get());
            anotherThreadExecutor.submit(provider::unlock).get();
        }
        ArgumentCaptor<String> lockToken = ArgumentCaptor.forClass(String.class);
        verify(jedis, times(2)).set(eq(LOCK_KEY), lockToken.capture(), any(SetParams.class));
        verify(jedis, times(2)).eval(contains("del"), eq(Collections.singletonList(LOCK_KEY)), eq(Collections.singletonList(lockToken.getAllValues().get(0))));
    }
    
    @Test
    void assertRenewLockWhileLocked() throws ReflectiveOperationException {
        when(jedis.set(eq(LOCK_KEY), anyString(), any(SetParams.class))).thenReturn("OK");
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            GlobalClockProvider provider = createProvider();
            assertTrue(provider.tryLock(0L));
            ScheduledFuture<?> lockRenewFuture = (ScheduledFuture<?>) Plugins.getMemberAccessor().get(RedisTSOProvider.class.getDeclaredField("lockRenewFuture"), provider);
            assertFalse(lockRenewFuture.isDone());
            getLockRenewTask(provider).run();
            provider.unlock();
            assertTrue(lockRenewFuture.isCancelled());
        }
        ArgumentCaptor<String> lockToken = ArgumentCaptor.forClass(String.class);
        verify(jedis).set(eq(LOCK_KEY), lockToken.capture(), any(SetParams.class));
        verify(jedis).eval(contains("pexpire"), eq(Collections.singletonList(LOCK_KEY)), eq(Arrays.asList(lockToken.getValue(), "30000")));
    }
    
    @Test
    void assertRenewLockWhenRedisFailed() throws ReflectiveOperationException {
        when(jedis.set(eq(LOCK_KEY), anyString(), any(SetParams.class))).thenReturn("OK");
        when(jedis.eval(contains("pexpire"), anyList(), anyList())).thenThrow(JedisConnectionException.class);
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            GlobalClockProvider provider = createProvider();
            assertTrue(provider.tryLock(0L));
            assertDoesNotThrow(getLockRenewTask(provider)::run);
            provider.unlock();
        }
    }
    
    @Test
    void assertRenewLockWhenLockExpired() throws ReflectiveOperationException {
        when(jedis.set(eq(LOCK_KEY), anyString(), any(SetParams.class))).thenReturn("OK");
        when(jedis.eval(contains("pexpire"), anyList(), anyList())).thenReturn(0L);
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            GlobalClockProvider provider = createProvider();
            assertTrue(provider.tryLock(0L));
            assertDoesNotThrow(getLockRenewTask(provider)::run);
            provider.unlock();
        }
    }
    
    private Runnable getLockRenewTask(final GlobalClockProvider provider) throws ReflectiveOperationException {
        return (Runnable) Plugins.getMemberAccessor().get(RedisTSOProvider.class.getDeclaredField("lockRenewTask"), provider);
    }
    
    // AutoMockExtension cannot stub JedisPool#getResource before TypedSPILoader initializes the provider with the pool, so construction is mocked directly.
    private MockedConstruction<JedisPool> mockJedisPool() {
        return mockConstruction(JedisPool.class, (mock, context) -> when(mock.getResource()).thenReturn(jedis));
    }
    
    private GlobalClockProvider createProvider() {
        return TypedSPILoader.getService(GlobalClockProvider.class, "TSO.redis", new Properties());
    }
}
