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

package org.apache.shardingsphere.proxy.frontend.firebird.resource;

import org.apache.shardingsphere.database.protocol.firebird.constant.protocol.FirebirdConnectionProtocolVersion;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.execute.protocol.FirebirdBlobBinaryProtocolValue;
import org.apache.shardingsphere.database.protocol.firebird.payload.FirebirdPacketPayload;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.batch.FirebirdBatchStatementManager;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob.cache.FirebirdBlobReadCache;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob.cache.FirebirdBlobWriteCache;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob.generator.FirebirdBlobHandleGenerator;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob.generator.FirebirdBlobIdGenerator;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.statement.FirebirdStatementIdGenerator;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.statement.fetch.FirebirdFetchStatementCache;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.transaction.FirebirdTransactionIdGenerator;
import org.apache.shardingsphere.test.infra.framework.extension.mock.AutoMockExtension;
import org.apache.shardingsphere.test.infra.framework.extension.mock.StaticMockSettings;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedStatic;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Resource cleanup with scoped Files mocks because AutoMockExtension also intercepts real file deletion.
 */
@ExtendWith(AutoMockExtension.class)
@StaticMockSettings({
        FirebirdTransactionIdGenerator.class, FirebirdStatementIdGenerator.class, FirebirdBlobIdGenerator.class, FirebirdBlobHandleGenerator.class,
        FirebirdBlobWriteCache.class, FirebirdBlobReadCache.class, FirebirdConnectionProtocolVersion.class, FirebirdFetchStatementCache.class,
        FirebirdBatchStatementManager.class
})
class FirebirdConnectionResourceManagerTest {
    
    private static final int CONNECTION_ID = 1;
    
    @Mock
    private FirebirdTransactionIdGenerator transactionIdGenerator;
    
    @Mock
    private FirebirdStatementIdGenerator statementIdGenerator;
    
    @Mock
    private FirebirdBlobIdGenerator blobIdGenerator;
    
    @Mock
    private FirebirdBlobHandleGenerator blobHandleGenerator;
    
    @Mock
    private FirebirdBlobWriteCache blobWriteCache;
    
    @Mock
    private FirebirdBlobReadCache blobReadCache;
    
    @Mock
    private FirebirdConnectionProtocolVersion connectionProtocolVersion;
    
    @Mock
    private FirebirdFetchStatementCache fetchStatementCache;
    
    @Mock
    private FirebirdBatchStatementManager batchStatementManager;
    
    @BeforeEach
    void setUp() {
        when(FirebirdTransactionIdGenerator.getInstance()).thenReturn(transactionIdGenerator);
        when(FirebirdStatementIdGenerator.getInstance()).thenReturn(statementIdGenerator);
        when(FirebirdBlobIdGenerator.getInstance()).thenReturn(blobIdGenerator);
        when(FirebirdBlobHandleGenerator.getInstance()).thenReturn(blobHandleGenerator);
        when(FirebirdBlobWriteCache.getInstance()).thenReturn(blobWriteCache);
        when(FirebirdBlobReadCache.getInstance()).thenReturn(blobReadCache);
        when(FirebirdConnectionProtocolVersion.getInstance()).thenReturn(connectionProtocolVersion);
        when(FirebirdFetchStatementCache.getInstance()).thenReturn(fetchStatementCache);
        when(FirebirdBatchStatementManager.getInstance()).thenReturn(batchStatementManager);
    }
    
    @Test
    void assertRegisterConnection() {
        FirebirdConnectionResourceManager.getInstance().registerConnection(CONNECTION_ID);
        InOrder inOrder = inOrder(transactionIdGenerator, statementIdGenerator, blobIdGenerator, blobHandleGenerator, blobWriteCache, blobReadCache,
                fetchStatementCache, batchStatementManager);
        inOrder.verify(transactionIdGenerator).registerConnection(CONNECTION_ID);
        inOrder.verify(statementIdGenerator).registerConnection(CONNECTION_ID);
        inOrder.verify(blobIdGenerator).registerConnection(CONNECTION_ID);
        inOrder.verify(blobHandleGenerator).registerConnection(CONNECTION_ID);
        inOrder.verify(blobWriteCache).registerConnection(CONNECTION_ID);
        inOrder.verify(blobReadCache).registerConnection(CONNECTION_ID);
        inOrder.verify(fetchStatementCache).registerConnection(CONNECTION_ID);
        inOrder.verify(batchStatementManager).registerConnection(CONNECTION_ID);
    }
    
    @Test
    void assertUnregisterConnection() {
        byte[] expectedBlobContent = new byte[]{1};
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        when(payload.getConnectionId()).thenReturn(CONNECTION_ID);
        new FirebirdBlobBinaryProtocolValue().write(payload, expectedBlobContent);
        ArgumentCaptor<Long> blobIdCaptor = ArgumentCaptor.forClass(Long.class);
        verify(payload).writeInt8(blobIdCaptor.capture());
        assertThat(FirebirdBlobBinaryProtocolValue.getBlobContent(CONNECTION_ID, blobIdCaptor.getValue()), is(expectedBlobContent));
        FirebirdConnectionResourceManager.getInstance().unregisterConnection(CONNECTION_ID);
        InOrder inOrder = inOrder(statementIdGenerator, transactionIdGenerator, blobIdGenerator, blobHandleGenerator, blobWriteCache, blobReadCache,
                connectionProtocolVersion, fetchStatementCache, batchStatementManager);
        inOrder.verify(statementIdGenerator).unregisterConnection(CONNECTION_ID);
        inOrder.verify(transactionIdGenerator).unregisterConnection(CONNECTION_ID);
        inOrder.verify(blobIdGenerator).unregisterConnection(CONNECTION_ID);
        inOrder.verify(blobHandleGenerator).unregisterConnection(CONNECTION_ID);
        inOrder.verify(blobWriteCache).unregisterConnection(CONNECTION_ID);
        inOrder.verify(blobReadCache).unregisterConnection(CONNECTION_ID);
        inOrder.verify(connectionProtocolVersion).unsetProtocolVersion(CONNECTION_ID);
        inOrder.verify(fetchStatementCache).unregisterConnection(CONNECTION_ID);
        inOrder.verify(batchStatementManager).unregisterConnection(CONNECTION_ID);
        assertNull(FirebirdBlobBinaryProtocolValue.getBlobContent(CONNECTION_ID, blobIdCaptor.getValue()));
    }
    
    @Test
    void assertUnregisterConnectionWhenWriteReleaseFails() throws IOException {
        when(FirebirdBlobWriteCache.getInstance()).thenCallRealMethod();
        when(FirebirdBlobReadCache.getInstance()).thenCallRealMethod();
        FirebirdBlobWriteCache writes = FirebirdBlobWriteCache.getInstance();
        FirebirdBlobReadCache reads = FirebirdBlobReadCache.getInstance();
        FirebirdConnectionResourceManager resources = FirebirdConnectionResourceManager.getInstance();
        resources.registerConnection(CONNECTION_ID);
        byte[] expectedBlobContent = new byte[]{1, 2, 3};
        writes.registerBlob(CONNECTION_ID, 11, 21L, 31, false);
        writes.appendSegment(CONNECTION_ID, 11, expectedBlobContent);
        writes.closeWrite(CONNECTION_ID, 11);
        writes.useBlobData(CONNECTION_ID, 21L, 31);
        reads.registerBlob(CONNECTION_ID, 12, expectedBlobContent, false);
        reads.registerBlob(2, 12, expectedBlobContent, false);
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        when(payload.getConnectionId()).thenReturn(CONNECTION_ID);
        new FirebirdBlobBinaryProtocolValue().write(payload, expectedBlobContent);
        ArgumentCaptor<Long> blobIdCaptor = ArgumentCaptor.forClass(Long.class);
        verify(payload).writeInt8(blobIdCaptor.capture());
        ArgumentCaptor<Path> backingFileCaptor = ArgumentCaptor.forClass(Path.class);
        IOException expected = new IOException("foo_delete_failure");
        try {
            try (MockedStatic<Files> mocked = mockStatic(Files.class)) {
                mocked.when(() -> Files.deleteIfExists(any(Path.class))).thenThrow(expected);
                assertThat(assertThrows(IOException.class, () -> resources.unregisterConnection(CONNECTION_ID)), sameInstance(expected));
                mocked.verify(() -> Files.deleteIfExists(backingFileCaptor.capture()));
                assertFalse(reads.getTotalSize(CONNECTION_ID, 12).isPresent());
                assertTrue(reads.getTotalSize(2, 12).isPresent());
                assertNull(FirebirdBlobBinaryProtocolValue.getBlobContent(CONNECTION_ID, blobIdCaptor.getValue()));
                verify(connectionProtocolVersion).unsetProtocolVersion(CONNECTION_ID);
                verify(fetchStatementCache).unregisterConnection(CONNECTION_ID);
                verify(batchStatementManager).unregisterConnection(CONNECTION_ID);
            }
            assertTrue(Files.exists(backingFileCaptor.getValue()));
            assertFalse(writes.getBlobData(CONNECTION_ID, 21L).isPresent());
        } finally {
            resources.unregisterConnection(CONNECTION_ID);
            reads.unregisterConnection(2);
            for (Path each : backingFileCaptor.getAllValues()) {
                Files.deleteIfExists(each);
            }
        }
    }
}
