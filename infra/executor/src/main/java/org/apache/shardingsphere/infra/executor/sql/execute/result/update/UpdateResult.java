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

package org.apache.shardingsphere.infra.executor.sql.execute.result.update;

import lombok.Getter;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.apache.shardingsphere.infra.executor.sql.execute.result.ExecuteResult;

import java.math.BigInteger;

/**
 * Update result.
 */
@HighFrequencyInvocation
@Getter
public final class UpdateResult implements ExecuteResult {
    
    private final int updateCount;
    
    private final Number lastInsertIdValue;
    
    public UpdateResult(final int updateCount, final long lastInsertId) {
        this.updateCount = updateCount;
        lastInsertIdValue = lastInsertId;
    }
    
    /**
     * Create an update result with an unsigned 64-bit generated key.
     *
     * @param updateCount updated count
     * @param lastInsertId unsigned 64-bit generated key
     * @throws ArithmeticException if the generated key is outside the unsigned 64-bit range
     */
    public UpdateResult(final int updateCount, final BigInteger lastInsertId) {
        ShardingSpherePreconditions.checkState(lastInsertId.signum() >= 0 && lastInsertId.bitLength() <= Long.SIZE,
                () -> new ArithmeticException("Generated key is outside the unsigned 64-bit range."));
        this.updateCount = updateCount;
        lastInsertIdValue = lastInsertId.bitLength() < Long.SIZE ? lastInsertId.longValue() : lastInsertId;
    }
    
    /**
     * Get last insert ID as a 64-bit value.
     *
     * @return last insert ID, using its bit pattern for unsigned values
     */
    public long getLastInsertId() {
        return lastInsertIdValue.longValue();
    }
}
