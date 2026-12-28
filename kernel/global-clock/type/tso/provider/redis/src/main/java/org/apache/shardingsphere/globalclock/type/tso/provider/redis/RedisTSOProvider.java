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

import com.google.common.base.Preconditions;
import com.google.common.base.Strings;
import com.google.common.util.concurrent.ThreadFactoryBuilder;
import lombok.extern.slf4j.Slf4j;
import org.apache.shardingsphere.globalclock.type.tso.provider.TSOProvider;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.JedisPoolConfig;
import redis.clients.jedis.exceptions.JedisException;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Redis TSO provider.
 * The commit lock is a Redis lease. A holder that stops for longer than the lease between reading the commit timestamp and committing
 * can commit with that timestamp after the next holder committed with a later one.
 * Redis calls on the commit path use a separate connection pool and are bounded by {@code timeoutInterval}, not by the lock timeout.
 */
@Slf4j
public final class RedisTSOProvider implements TSOProvider {
    
    private static final String CSN_KEY = "csn";
    
    private static final long ERROR_CSN = 0L;
    
    private static final long INIT_CSN = Integer.MAX_VALUE;
    
    private static final String LOCK_KEY = "csn_lock";
    
    private static final String ADVANCE_PENDING_KEY = "csn_advance_pending";
    
    private static final List<String> LOCK_KEYS = Collections.singletonList(LOCK_KEY);
    
    private static final List<String> ACQUIRE_KEYS = Arrays.asList(LOCK_KEY, CSN_KEY, ADVANCE_PENDING_KEY);
    
    private static final List<String> ADVANCE_KEYS = Arrays.asList(CSN_KEY, ADVANCE_PENDING_KEY, LOCK_KEY);
    
    private static final List<String> COMMIT_TIMESTAMP_KEYS = Arrays.asList(LOCK_KEY, CSN_KEY);
    
    private static final String ACQUIRE_SCRIPT = "if not redis.call('set', KEYS[1], ARGV[1], 'NX', 'PX', ARGV[2]) then return 0 end "
            + "if redis.call('exists', KEYS[3]) == 1 then redis.call('incr', KEYS[2]) end redis.call('set', KEYS[3], '1') return 1";
    
    private static final String ADVANCE_SCRIPT = "local owner = redis.call('get', KEYS[3]) if owner and owner ~= ARGV[1] then return tonumber(redis.call('get', KEYS[1])) end "
            + "local result = redis.call('incr', KEYS[1]) redis.call('del', KEYS[2]) return result";
    
    private static final String COMMIT_TIMESTAMP_SCRIPT = "if redis.call('get', KEYS[1]) ~= ARGV[1] then return nil end return tonumber(redis.call('get', KEYS[2]))";
    
    private static final String UNLOCK_SCRIPT = "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end";
    
    private static final String RENEW_SCRIPT = "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('pexpire', KEYS[1], ARGV[2]) else return 0 end";
    
    private static final long LOCK_EXPIRE_MILLIS = 30000L;
    
    private static final long LOCK_RENEW_INTERVAL_MILLIS = LOCK_EXPIRE_MILLIS / 3L;
    
    private static final long LOCK_RENEW_INTERVAL_NANOS = TimeUnit.MILLISECONDS.toNanos(LOCK_RENEW_INTERVAL_MILLIS);
    
    private static final ScheduledThreadPoolExecutor LOCK_RENEW_EXECUTOR = createLockRenewExecutor();
    
    private static final long LOCK_RETRY_INTERVAL_MILLIS = 10L;
    
    private static final int LOCK_POOL_SIZE = 2;
    
    private final AtomicBoolean initialized = new AtomicBoolean(false);
    
    private final String lockToken = UUID.randomUUID().toString();
    
    private final List<String> tokenArgs = Collections.singletonList(lockToken);
    
    private final List<String> lockArgs = Arrays.asList(lockToken, String.valueOf(LOCK_EXPIRE_MILLIS));
    
    private final ReentrantLock localLock = new ReentrantLock();
    
    private JedisPool jedisPool;
    
    private JedisPool lockJedisPool;
    
    private final ScheduledExecutorService lockRenewExecutor = LOCK_RENEW_EXECUTOR;
    
    private final Runnable lockRenewTask = this::renewLock;
    
    private ScheduledFuture<?> lockRenewFuture;
    
    private static ScheduledThreadPoolExecutor createLockRenewExecutor() {
        ScheduledThreadPoolExecutor result = new ScheduledThreadPoolExecutor(1, new ThreadFactoryBuilder().setDaemon(true).setNameFormat("redis-tso-lock-renew").build());
        result.setRemoveOnCancelPolicy(true);
        return result;
    }
    
    @Override
    public void init(final Properties props) {
        if (initialized.compareAndSet(false, true)) {
            createJedisPools(props);
            checkJedisPool();
            initCSN();
        }
    }
    
    private void createJedisPools(final Properties props) {
        JedisPoolConfig config = new JedisPoolConfig();
        config.setMaxIdle(Integer.parseInt(getValue(props, RedisTSOPropertyKey.MAX_IDLE)));
        config.setMaxTotal(Integer.parseInt(getValue(props, RedisTSOPropertyKey.MAX_TOTAL)));
        jedisPool = createJedisPool(props, config);
        JedisPoolConfig lockConfig = new JedisPoolConfig();
        lockConfig.setMaxIdle(LOCK_POOL_SIZE);
        lockConfig.setMaxTotal(LOCK_POOL_SIZE);
        lockJedisPool = createJedisPool(props, lockConfig);
    }
    
    private String getValue(final Properties props, final RedisTSOPropertyKey propertyKey) {
        return props.containsKey(propertyKey.getKey()) ? props.getProperty(propertyKey.getKey()) : propertyKey.getDefaultValue();
    }
    
    private JedisPool createJedisPool(final Properties props, final JedisPoolConfig config) {
        return new JedisPool(config, getValue(props, RedisTSOPropertyKey.HOST), Integer.parseInt(getValue(props, RedisTSOPropertyKey.PORT)),
                Integer.parseInt(getValue(props, RedisTSOPropertyKey.TIMEOUT_INTERVAL)), getValue(props, RedisTSOPropertyKey.PASSWORD));
    }
    
    private void checkJedisPool() {
        try (Jedis jedis = jedisPool.getResource()) {
            jedis.ping();
        }
    }
    
    private void initCSN() {
        try (Jedis jedis = jedisPool.getResource()) {
            String originalCSN = jedis.get(CSN_KEY);
            if (Strings.isNullOrEmpty(originalCSN) || String.valueOf(ERROR_CSN).equals(originalCSN)) {
                jedis.set(CSN_KEY, String.valueOf(INIT_CSN));
            }
        }
    }
    
    @HighFrequencyInvocation
    @Override
    public long getCurrentTimestamp() {
        if (localLock.isHeldByCurrentThread()) {
            return getCommitTimestamp();
        }
        try (Jedis jedis = jedisPool.getResource()) {
            return Long.parseLong(jedis.get(CSN_KEY));
        }
    }
    
    private long getCommitTimestamp() {
        try (Jedis jedis = lockJedisPool.getResource()) {
            Object result = jedis.eval(COMMIT_TIMESTAMP_SCRIPT, COMMIT_TIMESTAMP_KEYS, tokenArgs);
            Preconditions.checkState(null != result, "Global clock commit lock is no longer held by this instance.");
            return (Long) result;
        }
    }
    
    @HighFrequencyInvocation
    @Override
    public long getNextTimestamp() {
        try (Jedis jedis = lockJedisPool.getResource()) {
            return (Long) jedis.eval(ADVANCE_SCRIPT, ADVANCE_KEYS, tokenArgs);
        }
    }
    
    @HighFrequencyInvocation
    @Override
    public boolean tryLock(final long timeoutMillis) {
        long deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        boolean result = false;
        try {
            result = localLock.tryLock(timeoutMillis, TimeUnit.MILLISECONDS) && tryLockRedis(deadlineNanos);
            if (result) {
                lockRenewFuture = lockRenewExecutor.scheduleWithFixedDelay(lockRenewTask, LOCK_RENEW_INTERVAL_MILLIS, LOCK_RENEW_INTERVAL_MILLIS, TimeUnit.MILLISECONDS);
            }
        } catch (final InterruptedException ex) {
            Thread.currentThread().interrupt();
        } finally {
            if (!result) {
                unlockLocalLock();
            }
        }
        return result;
    }
    
    private boolean tryLockRedis(final long deadlineNanos) throws InterruptedException {
        try (Jedis jedis = lockJedisPool.getResource()) {
            while (true) {
                long attemptStartNanos = System.nanoTime();
                boolean acquired = Long.valueOf(1L).equals(jedis.eval(ACQUIRE_SCRIPT, ACQUIRE_KEYS, lockArgs));
                long attemptEndNanos = System.nanoTime();
                if (acquired) {
                    return isAcquiredInTime(jedis, attemptStartNanos, attemptEndNanos, deadlineNanos);
                }
                if (attemptEndNanos - deadlineNanos >= 0L) {
                    return false;
                }
                Thread.sleep(LOCK_RETRY_INTERVAL_MILLIS);
            }
        } catch (final JedisException ex) {
            deleteLockAfterFailedAcquire(ex);
            throw ex;
        }
    }
    
    private boolean isAcquiredInTime(final Jedis jedis, final long attemptStartNanos, final long attemptEndNanos, final long deadlineNanos) {
        if (attemptEndNanos - Math.min(deadlineNanos, attemptStartNanos + LOCK_RENEW_INTERVAL_NANOS) < 0L) {
            return true;
        }
        jedis.eval(UNLOCK_SCRIPT, LOCK_KEYS, tokenArgs);
        return false;
    }
    
    private void deleteLockAfterFailedAcquire(final JedisException cause) {
        try (Jedis jedis = lockJedisPool.getResource()) {
            jedis.eval(UNLOCK_SCRIPT, LOCK_KEYS, tokenArgs);
        } catch (final JedisException ex) {
            cause.addSuppressed(ex);
        }
    }
    
    private void unlockLocalLock() {
        if (localLock.isHeldByCurrentThread()) {
            localLock.unlock();
        }
    }
    
    private void renewLock() {
        try (Jedis jedis = lockJedisPool.getResource()) {
            if (Long.valueOf(0L).equals(jedis.eval(RENEW_SCRIPT, LOCK_KEYS, lockArgs))) {
                log.warn("Global clock commit lock expired before renewal.");
            }
        } catch (final JedisException ex) {
            log.warn("Renew global clock commit lock failed.", ex);
        }
    }
    
    @HighFrequencyInvocation
    @Override
    public void unlock() {
        if (!localLock.isHeldByCurrentThread()) {
            return;
        }
        lockRenewFuture.cancel(false);
        try (Jedis jedis = lockJedisPool.getResource()) {
            jedis.eval(UNLOCK_SCRIPT, LOCK_KEYS, tokenArgs);
        } finally {
            localLock.unlock();
        }
    }
    
    @Override
    public String getType() {
        return "TSO.redis";
    }
}
