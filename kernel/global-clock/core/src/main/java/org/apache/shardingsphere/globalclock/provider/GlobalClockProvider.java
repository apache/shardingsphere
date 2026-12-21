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

package org.apache.shardingsphere.globalclock.provider;

import org.apache.shardingsphere.infra.spi.type.typed.TypedSPI;

/**
 * Global clock provider.
 */
public interface GlobalClockProvider extends TypedSPI {
    
    /**
     * Get current timestamp.
     *
     * @return current timestamp
     */
    long getCurrentTimestamp();
    
    /**
     * Get next timestamp.
     *
     * @return next timestamp
     */
    long getNextTimestamp();
    
    /**
     * Try to acquire the lock for committing transaction.
     *
     * @param timeoutMillis timeout milliseconds to wait for the lock
     * @return whether the lock is acquired by current thread
     */
    boolean tryLock(long timeoutMillis);
    
    /**
     * Release the lock for committing transaction if current thread holds it, otherwise do nothing.
     */
    void unlock();
}
