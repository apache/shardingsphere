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

package org.apache.shardingsphere.proxy.frontend.firebird.command.query;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Latest object registry for Firebird.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class FirebirdLatestObjectRegistry {
    
    private static final FirebirdLatestObjectRegistry INSTANCE = new FirebirdLatestObjectRegistry();
    
    private final Map<Integer, ConnectionObjects> connectionRegistry = new ConcurrentHashMap<>();
    
    /**
     * Get latest object registry instance.
     *
     * @return latest object registry instance
     */
    public static FirebirdLatestObjectRegistry getInstance() {
        return INSTANCE;
    }
    
    /**
     * Register connection.
     *
     * @param connectionId connection ID
     */
    public void registerConnection(final int connectionId) {
        connectionRegistry.putIfAbsent(connectionId, new ConnectionObjects());
    }
    
    /**
     * Enable lazy mode for connection.
     *
     * @param connectionId connection ID
     */
    public void enableLazy(final int connectionId) {
        getConnectionObjects(connectionId).lazy = true;
    }
    
    private ConnectionObjects getConnectionObjects(final int connectionId) {
        ConnectionObjects result = connectionRegistry.get(connectionId);
        ShardingSpherePreconditions.checkNotNull(result, () -> new IllegalStateException(String.format("No latest object registry found for connectionId: %d", connectionId)));
        return result;
    }
    
    /**
     * Mark that the latest allocated object of connection is a transaction.
     *
     * @param connectionId connection ID
     */
    @HighFrequencyInvocation
    public void markTransactionAllocated(final int connectionId) {
        setLatestObjectTransaction(connectionId, true);
    }
    
    private void setLatestObjectTransaction(final int connectionId, final boolean transaction) {
        getConnectionObjects(connectionId).latestObjectTransaction = transaction;
    }
    
    /**
     * Mark that the latest allocated object of connection is not a transaction.
     *
     * @param connectionId connection ID
     */
    @HighFrequencyInvocation
    public void markNonTransactionAllocated(final int connectionId) {
        setLatestObjectTransaction(connectionId, false);
    }
    
    /**
     * Judge whether a lazy placeholder handle of connection refers to a transaction.
     *
     * @param connectionId connection ID
     * @return whether connection is in lazy mode and its latest allocated object is a transaction
     */
    @HighFrequencyInvocation
    public boolean isLazyTransactionLatest(final int connectionId) {
        ConnectionObjects connectionObjects = connectionRegistry.get(connectionId);
        return null != connectionObjects && connectionObjects.lazy && connectionObjects.latestObjectTransaction;
    }
    
    /**
     * Unregister connection.
     *
     * @param connectionId connection ID
     */
    public void unregisterConnection(final int connectionId) {
        connectionRegistry.remove(connectionId);
    }
    
    private static final class ConnectionObjects {
        
        private volatile boolean lazy;
        
        private volatile boolean latestObjectTransaction;
    }
}
