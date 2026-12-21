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

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RedisTSOProviderTest {
    
    private static final String LOCK_KEY = "csn_lock";
    
    private static final List<String> ACQUIRE_KEYS = Arrays.asList(LOCK_KEY, "csn", "csn_advance_pending");
    
    private final Jedis jedis = mock(Jedis.class);
    
    private final ScheduledExecutorService lockRenewExecutor = mock(ScheduledExecutorService.class);
    
    private final ScheduledFuture<?> lockRenewFuture = mock(ScheduledFuture.class);
    
    private final ExecutorService anotherThreadExecutor = Executors.newSingleThreadExecutor();
    
    @AfterEach
    void tearDown() {
        anotherThreadExecutor.shutdownNow();
    }
    
    @Test
    void assertGetCurrentTimestamp() {
        when(jedis.get("csn")).thenReturn("100");
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            assertThat(createProvider().getCurrentTimestamp(), is(100L));
        }
    }
    
    /**
     * Mock JedisPool construction directly, because AutoMockExtension cannot stub JedisPool#getResource before TypedSPILoader initializes the provider with the pool.
     *
     * @return mocked JedisPool construction
     */
    private MockedConstruction<JedisPool> mockJedisPool() {
        return mockConstruction(JedisPool.class, (mock, context) -> when(mock.getResource()).thenReturn(jedis));
    }
    
    private GlobalClockProvider createProvider() {
        return TypedSPILoader.getService(GlobalClockProvider.class, "TSO.redis", new Properties());
    }
    
    @Test
    void assertGetCurrentTimestampWhileLocked() {
        when(jedis.eval(contains("'NX'"), anyList(), anyList())).thenReturn(1L);
        when(jedis.eval(contains("return nil"), eq(Arrays.asList(LOCK_KEY, "csn")), anyList())).thenReturn(100L);
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            GlobalClockProvider provider = createProvider();
            assertTrue(provider.tryLock(1000L));
            assertThat(provider.getCurrentTimestamp(), is(100L));
            provider.unlock();
        }
        verify(jedis).get("csn");
    }
    
    @Test
    void assertGetCurrentTimestampWhenLockLost() {
        when(jedis.eval(contains("'NX'"), anyList(), anyList())).thenReturn(1L);
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            GlobalClockProvider provider = createProvider();
            assertTrue(provider.tryLock(1000L));
            assertThrows(IllegalStateException.class, provider::getCurrentTimestamp);
            provider.unlock();
        }
    }
    
    @Test
    void assertGetNextTimestamp() {
        when(jedis.eval(contains("incr"), eq(Arrays.asList("csn", "csn_advance_pending", LOCK_KEY)), anyList())).thenReturn(101L);
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            assertThat(createProvider().getNextTimestamp(), is(101L));
        }
    }
    
    @Test
    void assertTryLock() {
        when(jedis.eval(contains("'NX'"), anyList(), anyList())).thenReturn(1L);
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            GlobalClockProvider provider = createProvider();
            assertTrue(provider.tryLock(1000L));
            provider.unlock();
        }
        verify(jedis).eval(contains("'NX'"), eq(ACQUIRE_KEYS), anyList());
    }
    
    @Test
    void assertTryLockWithLockPool() {
        Jedis lockJedis = mock(Jedis.class);
        when(lockJedis.eval(contains("'NX'"), anyList(), anyList())).thenReturn(1L);
        when(lockJedis.eval(contains("return nil"), eq(Arrays.asList(LOCK_KEY, "csn")), anyList())).thenReturn(100L);
        when(lockJedis.eval(contains("incr"), eq(Arrays.asList("csn", "csn_advance_pending", LOCK_KEY)), anyList())).thenReturn(101L);
        try (
                MockedConstruction<JedisPool> ignored = mockConstruction(JedisPool.class,
                        (mock, context) -> when(mock.getResource()).thenReturn(1 == context.getCount() ? jedis : lockJedis))) {
            GlobalClockProvider provider = createProvider();
            assertTrue(provider.tryLock(1000L));
            assertThat(provider.getCurrentTimestamp(), is(100L));
            assertThat(provider.getNextTimestamp(), is(101L));
            provider.unlock();
        }
        verify(jedis, never()).eval(anyString(), anyList(), anyList());
        verify(lockJedis).eval(contains("del"), eq(Collections.singletonList(LOCK_KEY)), anyList());
    }
    
    @Test
    void assertTryLockAfterRetry() {
        when(jedis.eval(contains("'NX'"), anyList(), anyList())).thenReturn(0L, 1L);
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            GlobalClockProvider provider = createProvider();
            assertTrue(provider.tryLock(1000L));
            provider.unlock();
        }
    }
    
    @Test
    void assertTryLockWhenRedisLockTimeout() throws ExecutionException, InterruptedException {
        when(jedis.eval(contains("'NX'"), anyList(), anyList())).thenReturn(0L, 1L);
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            GlobalClockProvider provider = createProvider();
            assertFalse(provider.tryLock(0L));
            assertTrue(anotherThreadExecutor.submit(() -> provider.tryLock(1000L)).get());
            anotherThreadExecutor.submit(provider::unlock).get();
        }
    }
    
    @Test
    void assertTryLockWhenAcquireReplyDelayed() throws ExecutionException, InterruptedException {
        when(jedis.eval(contains("'NX'"), anyList(), anyList())).thenAnswer(invocation -> {
            Thread.sleep(50L);
            return 1L;
        }).thenReturn(1L);
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            GlobalClockProvider provider = createProvider();
            assertFalse(provider.tryLock(10L));
            assertTrue(anotherThreadExecutor.submit(() -> provider.tryLock(1000L)).get());
            anotherThreadExecutor.submit(provider::unlock).get();
        }
        ArgumentCaptor<List<String>> lockArgs = ArgumentCaptor.forClass(List.class);
        verify(jedis, times(2)).eval(contains("'NX'"), eq(ACQUIRE_KEYS), lockArgs.capture());
        verify(jedis, times(2)).eval(contains("del"), eq(Collections.singletonList(LOCK_KEY)), eq(Collections.singletonList(lockArgs.getAllValues().get(0).get(0))));
    }
    
    @Test
    void assertTryLockWhenAcquireReplyDelayedAndLockDeletionFailed() {
        when(jedis.eval(contains("'NX'"), anyList(), anyList())).thenAnswer(invocation -> {
            Thread.sleep(50L);
            return 1L;
        });
        when(jedis.eval(contains("del"), eq(Collections.singletonList(LOCK_KEY)), anyList()))
                .thenThrow(new JedisConnectionException("foo_del_error"), new JedisConnectionException("foo_del_retry_error"));
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            GlobalClockProvider provider = createProvider();
            assertThat(assertThrows(JedisConnectionException.class, () -> provider.tryLock(10L)).getSuppressed().length, is(1));
        }
    }
    
    @Test
    void assertTryLockWhenRedisFailed() throws ExecutionException, InterruptedException {
        when(jedis.eval(contains("'NX'"), anyList(), anyList())).thenThrow(JedisConnectionException.class).thenReturn(1L);
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            GlobalClockProvider provider = createProvider();
            assertThrows(JedisConnectionException.class, () -> provider.tryLock(0L));
            verify(jedis).eval(contains("del"), eq(Collections.singletonList(LOCK_KEY)), anyList());
            assertTrue(anotherThreadExecutor.submit(() -> provider.tryLock(1000L)).get());
            anotherThreadExecutor.submit(provider::unlock).get();
        }
    }
    
    @Test
    void assertTryLockWhenRedisFailedAndLockDeletionFailed() {
        when(jedis.eval(contains("'NX'"), anyList(), anyList())).thenThrow(new JedisConnectionException("foo_set_error"));
        when(jedis.eval(contains("del"), eq(Collections.singletonList(LOCK_KEY)), anyList())).thenThrow(new JedisConnectionException("foo_del_error"));
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            GlobalClockProvider provider = createProvider();
            assertThat(assertThrows(JedisConnectionException.class, () -> provider.tryLock(0L)).getSuppressed().length, is(1));
        }
    }
    
    @Test
    void assertTryLockWhenLockedByAnotherThread() throws ExecutionException, InterruptedException {
        when(jedis.eval(contains("'NX'"), anyList(), anyList())).thenReturn(1L);
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            GlobalClockProvider provider = createProvider();
            assertTrue(anotherThreadExecutor.submit(() -> provider.tryLock(1000L)).get());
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
        when(jedis.eval(contains("'NX'"), anyList(), anyList())).thenReturn(1L);
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            GlobalClockProvider provider = createProvider();
            provider.tryLock(1000L);
            provider.unlock();
            assertTrue(anotherThreadExecutor.submit(() -> provider.tryLock(1000L)).get());
            anotherThreadExecutor.submit(provider::unlock).get();
        }
        ArgumentCaptor<List<String>> lockArgs = ArgumentCaptor.forClass(List.class);
        verify(jedis, times(2)).eval(contains("'NX'"), eq(ACQUIRE_KEYS), lockArgs.capture());
        verify(jedis, times(2)).eval(contains("del"), eq(Collections.singletonList(LOCK_KEY)), eq(Collections.singletonList(lockArgs.getAllValues().get(0).get(0))));
    }
    
    @Test
    void assertUnlockWithoutLock() {
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            assertDoesNotThrow(createProvider()::unlock);
        }
        verify(jedis, never()).eval(anyString(), anyList(), anyList());
    }
    
    @Test
    void assertRenewLockWhileLocked() throws ReflectiveOperationException {
        when(jedis.eval(contains("'NX'"), anyList(), anyList())).thenReturn(1L);
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            GlobalClockProvider provider = createProvider();
            mockLockRenewExecutor(provider);
            assertTrue(provider.tryLock(1000L));
            ArgumentCaptor<Runnable> lockRenewTask = ArgumentCaptor.forClass(Runnable.class);
            verify(lockRenewExecutor).scheduleWithFixedDelay(lockRenewTask.capture(), eq(10000L), eq(10000L), eq(TimeUnit.MILLISECONDS));
            lockRenewTask.getValue().run();
            provider.unlock();
            verify(lockRenewFuture).cancel(false);
        }
        ArgumentCaptor<List<String>> lockArgs = ArgumentCaptor.forClass(List.class);
        verify(jedis).eval(contains("'NX'"), eq(ACQUIRE_KEYS), lockArgs.capture());
        verify(jedis).eval(contains("pexpire"), eq(Collections.singletonList(LOCK_KEY)), eq(Arrays.asList(lockArgs.getValue().get(0), "30000")));
    }
    
    private void mockLockRenewExecutor(final GlobalClockProvider provider) throws ReflectiveOperationException {
        when(lockRenewExecutor.scheduleWithFixedDelay(any(), anyLong(), anyLong(), any())).thenAnswer(invocation -> lockRenewFuture);
        Plugins.getMemberAccessor().set(RedisTSOProvider.class.getDeclaredField("lockRenewExecutor"), provider, lockRenewExecutor);
    }
    
    @Test
    void assertRenewLockWhenRedisFailed() throws ReflectiveOperationException {
        when(jedis.eval(contains("'NX'"), anyList(), anyList())).thenReturn(1L);
        when(jedis.eval(contains("pexpire"), anyList(), anyList())).thenThrow(JedisConnectionException.class);
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            GlobalClockProvider provider = createProvider();
            mockLockRenewExecutor(provider);
            assertTrue(provider.tryLock(1000L));
            ArgumentCaptor<Runnable> lockRenewTask = ArgumentCaptor.forClass(Runnable.class);
            verify(lockRenewExecutor).scheduleWithFixedDelay(lockRenewTask.capture(), anyLong(), anyLong(), any());
            assertDoesNotThrow(lockRenewTask.getValue()::run);
            provider.unlock();
        }
    }
    
    @Test
    void assertRenewLockWhenLockExpired() throws ReflectiveOperationException {
        when(jedis.eval(contains("'NX'"), anyList(), anyList())).thenReturn(1L);
        when(jedis.eval(contains("pexpire"), anyList(), anyList())).thenReturn(0L);
        try (MockedConstruction<JedisPool> ignored = mockJedisPool()) {
            GlobalClockProvider provider = createProvider();
            mockLockRenewExecutor(provider);
            assertTrue(provider.tryLock(1000L));
            ArgumentCaptor<Runnable> lockRenewTask = ArgumentCaptor.forClass(Runnable.class);
            verify(lockRenewExecutor).scheduleWithFixedDelay(lockRenewTask.capture(), anyLong(), anyLong(), any());
            assertDoesNotThrow(lockRenewTask.getValue()::run);
            provider.unlock();
        }
    }
}
