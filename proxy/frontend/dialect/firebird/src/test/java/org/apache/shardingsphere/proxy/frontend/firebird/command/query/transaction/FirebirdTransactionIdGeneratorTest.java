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

package org.apache.shardingsphere.proxy.frontend.firebird.command.query.transaction;

import org.apache.shardingsphere.proxy.frontend.firebird.command.query.FirebirdLatestObjectRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FirebirdTransactionIdGeneratorTest {
    
    private static final int CONNECTION_ID = 1;
    
    @BeforeEach
    void setup() {
        FirebirdTransactionIdGenerator.getInstance().registerConnection(CONNECTION_ID);
    }
    
    @AfterEach
    void tearDown() {
        FirebirdTransactionIdGenerator.getInstance().unregisterConnection(CONNECTION_ID);
    }
    
    @Test
    void assertNextTransactionId() {
        assertThat(FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID), is(1));
        assertThat(FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID), is(2));
    }
    
    @Test
    void assertNextTransactionIdWrapsWithinWireRange() {
        for (int i = 0; i < 65533; i++) {
            FirebirdTransactionIdGenerator.getInstance().closeTransaction(CONNECTION_ID, FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID));
        }
        int actualLastTransactionId = FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID);
        assertThat(actualLastTransactionId, is(65534));
        FirebirdTransactionIdGenerator.getInstance().closeTransaction(CONNECTION_ID, actualLastTransactionId);
        int actual = FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID);
        assertThat(actual, is(1));
        assertTrue(FirebirdTransactionIdGenerator.getInstance().isTransactionActive(CONNECTION_ID, actual));
    }
    
    @Test
    void assertGetTransactionId() {
        assertThat(FirebirdTransactionIdGenerator.getInstance().getTransactionId(CONNECTION_ID), is(0));
    }
    
    @Test
    void assertGetTransactionIdWithoutRegisteredConnection() {
        FirebirdTransactionIdGenerator.getInstance().unregisterConnection(CONNECTION_ID);
        assertThrows(IllegalStateException.class, () -> FirebirdTransactionIdGenerator.getInstance().getTransactionId(CONNECTION_ID));
    }
    
    @Test
    void assertIsTransactionActiveWithClosedTransaction() {
        int transactionId = FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID);
        assertTrue(FirebirdTransactionIdGenerator.getInstance().isTransactionActive(CONNECTION_ID, transactionId));
        FirebirdTransactionIdGenerator.getInstance().closeTransaction(CONNECTION_ID, transactionId);
        assertFalse(FirebirdTransactionIdGenerator.getInstance().isTransactionActive(CONNECTION_ID, transactionId));
    }
    
    @Test
    void assertIsTransactionActiveResolvesLazyResponseSentinelToLatestTransaction() {
        FirebirdLatestObjectRegistry.getInstance().enableLazy(CONNECTION_ID);
        FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID);
        int transactionId = FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID);
        assertTrue(FirebirdTransactionIdGenerator.getInstance().isTransactionActive(CONNECTION_ID, 0xFFFF));
        FirebirdTransactionIdGenerator.getInstance().closeTransaction(CONNECTION_ID, transactionId);
        assertFalse(FirebirdTransactionIdGenerator.getInstance().isTransactionActive(CONNECTION_ID, 0xFFFF));
    }
    
    @Test
    void assertIsTransactionActiveRejectsLazyResponseSentinelWithoutLazyMode() {
        FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID);
        assertFalse(FirebirdTransactionIdGenerator.getInstance().isTransactionActive(CONNECTION_ID, 0xFFFF));
    }
    
    @Test
    void assertIsTransactionActiveRejectsLazyResponseSentinelWhenLatestObjectIsNotTransaction() {
        FirebirdLatestObjectRegistry.getInstance().enableLazy(CONNECTION_ID);
        FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID);
        FirebirdLatestObjectRegistry.getInstance().markNonTransactionAllocated(CONNECTION_ID);
        assertFalse(FirebirdTransactionIdGenerator.getInstance().isTransactionActive(CONNECTION_ID, 0xFFFF));
    }
    
    @Test
    void assertNextTransactionIdMarksTransactionAllocated() {
        FirebirdLatestObjectRegistry.getInstance().enableLazy(CONNECTION_ID);
        FirebirdLatestObjectRegistry.getInstance().markNonTransactionAllocated(CONNECTION_ID);
        FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID);
        assertTrue(FirebirdLatestObjectRegistry.getInstance().isLazyTransactionLatest(CONNECTION_ID));
    }
    
    @Test
    void assertResolveTransactionIdWithLazyResponseSentinel() {
        FirebirdLatestObjectRegistry.getInstance().enableLazy(CONNECTION_ID);
        FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID);
        int expectedTransactionId = FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID);
        assertThat(FirebirdTransactionIdGenerator.getInstance().resolveTransactionId(CONNECTION_ID, 0xFFFF), is(expectedTransactionId));
    }
    
    @Test
    void assertResolveTransactionIdWithSignExtendedLazyResponseSentinel() {
        FirebirdLatestObjectRegistry.getInstance().enableLazy(CONNECTION_ID);
        FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID);
        int expectedTransactionId = FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID);
        assertThat(FirebirdTransactionIdGenerator.getInstance().resolveTransactionId(CONNECTION_ID, -1), is(expectedTransactionId));
    }
    
    @Test
    void assertResolveTransactionIdWithSignExtendedConcreteHandle() {
        for (int i = 0; i < 32768; i++) {
            FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID);
        }
        assertThat(FirebirdTransactionIdGenerator.getInstance().resolveTransactionId(CONNECTION_ID, -32768), is(32768));
        assertTrue(FirebirdTransactionIdGenerator.getInstance().isTransactionActive(CONNECTION_ID, -32768));
    }
    
    @Test
    void assertResolveTransactionIdWithConcreteHandle() {
        FirebirdLatestObjectRegistry.getInstance().enableLazy(CONNECTION_ID);
        FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID);
        FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID);
        assertThat(FirebirdTransactionIdGenerator.getInstance().resolveTransactionId(CONNECTION_ID, 1), is(1));
    }
    
    @Test
    void assertResolveTransactionIdWithUnresolvableLazyResponseSentinel() {
        FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID);
        assertThat(FirebirdTransactionIdGenerator.getInstance().resolveTransactionId(CONNECTION_ID, 0xFFFF), is(0xFFFF));
    }
    
    @Test
    void assertIsTransactionActiveWithoutRegisteredConnection() {
        FirebirdTransactionIdGenerator.getInstance().unregisterConnection(CONNECTION_ID);
        assertThrows(IllegalStateException.class, () -> FirebirdTransactionIdGenerator.getInstance().isTransactionActive(CONNECTION_ID, 1));
    }
    
    @Test
    void assertHasActiveTransaction() {
        assertFalse(FirebirdTransactionIdGenerator.getInstance().hasActiveTransaction(CONNECTION_ID));
        int transactionId = FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID);
        assertTrue(FirebirdTransactionIdGenerator.getInstance().hasActiveTransaction(CONNECTION_ID));
        FirebirdTransactionIdGenerator.getInstance().closeTransaction(CONNECTION_ID, transactionId);
        assertFalse(FirebirdTransactionIdGenerator.getInstance().hasActiveTransaction(CONNECTION_ID));
    }
}
