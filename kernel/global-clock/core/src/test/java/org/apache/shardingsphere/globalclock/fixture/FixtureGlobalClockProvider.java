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

package org.apache.shardingsphere.globalclock.fixture;

import org.apache.shardingsphere.globalclock.provider.GlobalClockProvider;

/**
 * Global clock provider fixture.
 */
public final class FixtureGlobalClockProvider implements GlobalClockProvider {
    
    @Override
    public long getCurrentTimestamp() {
        return 0;
    }
    
    @Override
    public long getNextTimestamp() {
        return 0;
    }
    
    @Override
    public boolean tryLock(final long timeoutMillis) {
        return true;
    }
    
    @Override
    public void unlock() {
    }
    
    @Override
    public Object getType() {
        return "FIXTURE.FIXTURE";
    }
}
