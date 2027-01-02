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

package org.apache.shardingsphere.proxy.frontend.firebird.command.query.statement;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.FirebirdLatestObjectRegistry;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Statement ID generator for Firebird.
 */
@NoArgsConstructor(access = AccessLevel.NONE)
public final class FirebirdStatementIdGenerator {
    
    private static final FirebirdStatementIdGenerator INSTANCE = new FirebirdStatementIdGenerator();
    
    private static final int INVALID_OBJECT_HANDLE = 0xFFFF;
    
    private final Map<Integer, AtomicInteger> connectionRegistry = new ConcurrentHashMap<>();
    
    private final Map<Integer, Set<Integer>> allocatedStatementRegistry = new ConcurrentHashMap<>();
    
    /**
     * Get prepared statement registry instance.
     *
     * @return prepared statement registry instance
     */
    public static FirebirdStatementIdGenerator getInstance() {
        return INSTANCE;
    }
    
    /**
     * Register connection.
     *
     * @param connectionId connection ID
     */
    public void registerConnection(final int connectionId) {
        connectionRegistry.put(connectionId, new AtomicInteger());
        allocatedStatementRegistry.put(connectionId, ConcurrentHashMap.newKeySet());
        FirebirdLatestObjectRegistry.getInstance().registerConnection(connectionId);
    }
    
    /**
     * Generate next statement ID for connection, skipping the invalid object handle {@code 0xFFFF} and the allocated statement IDs.
     *
     * @param connectionId connection ID
     * @return generated statement ID
     */
    @HighFrequencyInvocation
    public int nextStatementId(final int connectionId) {
        Set<Integer> allocatedStatements = getAllocatedStatements(connectionId);
        int result = getStatementCounter(connectionId).updateAndGet(each -> getNextAvailableStatementId(each, allocatedStatements));
        allocatedStatements.add(result);
        FirebirdLatestObjectRegistry.getInstance().markStatementAllocated(connectionId);
        return result;
    }
    
    private Set<Integer> getAllocatedStatements(final int connectionId) {
        Set<Integer> result = allocatedStatementRegistry.get(connectionId);
        ShardingSpherePreconditions.checkNotNull(result, () -> new IllegalStateException(String.format("No statement ID generator found for connectionId: %d", connectionId)));
        return result;
    }
    
    private AtomicInteger getStatementCounter(final int connectionId) {
        AtomicInteger result = connectionRegistry.get(connectionId);
        ShardingSpherePreconditions.checkNotNull(result, () -> new IllegalStateException(String.format("No statement ID generator found for connectionId: %d", connectionId)));
        return result;
    }
    
    private int getNextAvailableStatementId(final int statementId, final Set<Integer> allocatedStatements) {
        int result = statementId;
        do {
            result = Integer.MAX_VALUE == result ? 1 : result + 1;
        } while (INVALID_OBJECT_HANDLE == result || allocatedStatements.contains(result));
        return result;
    }
    
    /**
     * Resolve statement handle for connection, replacing the invalid object handle with the latest allocated statement on a lazy send connection.
     *
     * @param connectionId connection ID
     * @param statementHandle statement handle received from the client
     * @return resolved statement ID
     * @see <a href="https://github.com/FirebirdSQL/firebird/blob/v5.0.4/src/remote/remote.h#L1494-L1506">Firebird remote port getHandle</a>
     */
    @HighFrequencyInvocation
    public int resolveStatementId(final int connectionId, final int statementHandle) {
        return INVALID_OBJECT_HANDLE == statementHandle && FirebirdLatestObjectRegistry.getInstance().isLazyStatementLatest(connectionId) ? getStatementId(connectionId) : statementHandle;
    }
    
    /**
     * Judge whether statement is allocated for connection.
     *
     * @param connectionId connection ID
     * @param statementId statement ID
     * @return is statement allocated or not
     */
    @HighFrequencyInvocation
    public boolean isStatementAllocated(final int connectionId, final int statementId) {
        return getAllocatedStatements(connectionId).contains(statementId);
    }
    
    /**
     * Release statement ID for connection.
     *
     * @param connectionId connection ID
     * @param statementId statement ID
     */
    @HighFrequencyInvocation
    public void releaseStatementId(final int connectionId, final int statementId) {
        getAllocatedStatements(connectionId).remove(statementId);
    }
    
    /**
     * Get current statement ID for connection.
     *
     * @param connectionId connection ID
     * @return statement ID
     */
    public int getStatementId(final int connectionId) {
        return getStatementCounter(connectionId).get();
    }
    
    /**
     * Unregister connection.
     *
     * @param connectionId connection ID
     */
    public void unregisterConnection(final int connectionId) {
        connectionRegistry.remove(connectionId);
        allocatedStatementRegistry.remove(connectionId);
        FirebirdLatestObjectRegistry.getInstance().unregisterConnection(connectionId);
    }
}
