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

import com.google.common.base.Strings;
import lombok.extern.slf4j.Slf4j;
import org.apache.shardingsphere.globalclock.type.tso.provider.TSOProvider;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.JedisPoolConfig;
import redis.clients.jedis.exceptions.JedisException;
import redis.clients.jedis.params.SetParams;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Redis TSO provider.
 */
@Slf4j
public final class RedisTSOProvider implements TSOProvider {
    
    private static final String CSN_KEY = "csn";
    
    private static final long ERROR_CSN = 0L;
    
    private static final long INIT_CSN = Integer.MAX_VALUE;
    
    private static final String LOCK_KEY = "csn_lock";
    
    private static final List<String> LOCK_KEYS = Collections.singletonList(LOCK_KEY);
    
    private static final String UNLOCK_SCRIPT = "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end";
    
    private static final String RENEW_SCRIPT = "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('pexpire', KEYS[1], ARGV[2]) else return 0 end";
    
    private static final long LOCK_EXPIRE_MILLIS = 30000L;
    
    private static final long LOCK_RENEW_INTERVAL_MILLIS = LOCK_EXPIRE_MILLIS / 3L;
    
    private static final SetParams LOCK_PARAMS = SetParams.setParams().nx().px(LOCK_EXPIRE_MILLIS);
    
    private static final ScheduledThreadPoolExecutor LOCK_RENEW_EXECUTOR = createLockRenewExecutor();
    
    private static final long LOCK_RETRY_INTERVAL_MILLIS = 10L;
    
    private final AtomicBoolean initialized = new AtomicBoolean(false);
    
    private final String lockToken = UUID.randomUUID().toString();
    
    private final List<String> unlockArgs = Collections.singletonList(lockToken);
    
    private final List<String> renewArgs = Arrays.asList(lockToken, String.valueOf(LOCK_EXPIRE_MILLIS));
    
    private final ReentrantLock localLock = new ReentrantLock();
    
    private JedisPool jedisPool;
    
    private final Runnable lockRenewTask = this::renewLock;
    
    private ScheduledFuture<?> lockRenewFuture;
    
    private static ScheduledThreadPoolExecutor createLockRenewExecutor() {
        ScheduledThreadPoolExecutor result = new ScheduledThreadPoolExecutor(1, runnable -> {
            Thread thread = new Thread(runnable, "redis-tso-lock-renew");
            thread.setDaemon(true);
            return thread;
        });
        result.setRemoveOnCancelPolicy(true);
        return result;
    }
    
    @Override
    public void init(final Properties props) {
        if (initialized.compareAndSet(false, true)) {
            createJedisPool(props);
            checkJedisPool();
            initCSN();
        }
    }
    
    private void createJedisPool(final Properties props) {
        JedisPoolConfig config = new JedisPoolConfig();
        config.setMaxIdle(Integer.parseInt(getValue(props, RedisTSOPropertyKey.MAX_IDLE)));
        config.setMaxTotal(Integer.parseInt(getValue(props, RedisTSOPropertyKey.MAX_TOTAL)));
        jedisPool = new JedisPool(config, getValue(props, RedisTSOPropertyKey.HOST), Integer.parseInt(getValue(props, RedisTSOPropertyKey.PORT)),
                Integer.parseInt(getValue(props, RedisTSOPropertyKey.TIMEOUT_INTERVAL)), getValue(props, RedisTSOPropertyKey.PASSWORD));
    }
    
    private String getValue(final Properties props, final RedisTSOPropertyKey propertyKey) {
        return props.containsKey(propertyKey.getKey()) ? props.getProperty(propertyKey.getKey()) : propertyKey.getDefaultValue();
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
    
    @Override
    public long getCurrentTimestamp() {
        try (Jedis jedis = jedisPool.getResource()) {
            return Long.parseLong(jedis.get(CSN_KEY));
        }
    }
    
    @Override
    public long getNextTimestamp() {
        try (Jedis jedis = jedisPool.getResource()) {
            return jedis.incr(CSN_KEY);
        }
    }
    
    @HighFrequencyInvocation
    @Override
    public boolean tryLock(final long timeoutMillis) {
        long deadlineMillis = System.currentTimeMillis() + timeoutMillis;
        boolean result = false;
        try {
            result = localLock.tryLock(timeoutMillis, TimeUnit.MILLISECONDS) && tryLockRedis(deadlineMillis);
            if (result) {
                lockRenewFuture = LOCK_RENEW_EXECUTOR.scheduleWithFixedDelay(lockRenewTask, LOCK_RENEW_INTERVAL_MILLIS, LOCK_RENEW_INTERVAL_MILLIS, TimeUnit.MILLISECONDS);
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
    
    private boolean tryLockRedis(final long deadlineMillis) throws InterruptedException {
        try (Jedis jedis = jedisPool.getResource()) {
            while (null == jedis.set(LOCK_KEY, lockToken, LOCK_PARAMS)) {
                if (System.currentTimeMillis() >= deadlineMillis) {
                    return false;
                }
                Thread.sleep(LOCK_RETRY_INTERVAL_MILLIS);
            }
            return true;
        } catch (final JedisException ex) {
            deleteLockAfterFailedAcquire(ex);
            throw ex;
        }
    }
    
    private void deleteLockAfterFailedAcquire(final JedisException cause) {
        try (Jedis jedis = jedisPool.getResource()) {
            jedis.eval(UNLOCK_SCRIPT, LOCK_KEYS, unlockArgs);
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
        try (Jedis jedis = jedisPool.getResource()) {
            if (Long.valueOf(0L).equals(jedis.eval(RENEW_SCRIPT, LOCK_KEYS, renewArgs))) {
                log.warn("Global clock commit lock expired before renewal.");
            }
        } catch (final JedisException ex) {
            log.warn("Renew global clock commit lock failed.", ex);
        }
    }
    
    @HighFrequencyInvocation
    @Override
    public void unlock() {
        lockRenewFuture.cancel(false);
        try (Jedis jedis = jedisPool.getResource()) {
            jedis.eval(UNLOCK_SCRIPT, LOCK_KEYS, unlockArgs);
        } finally {
            localLock.unlock();
        }
    }
    
    @Override
    public String getType() {
        return "TSO.redis";
    }
}
