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

package org.apache.shardingsphere.proxy.frontend.firebird.command.blobs.segments;

import org.apache.shardingsphere.database.exception.firebird.exception.protocol.CannotUpdateOldBlobException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidSegstrHandleException;
import org.apache.shardingsphere.database.protocol.firebird.packet.blobs.segments.FirebirdSegmentCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.commonresponses.generic.FirebirdGenericResponsePacket;
import org.apache.shardingsphere.database.protocol.packet.DatabasePacket;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.frontend.firebird.command.blobs.FirebirdBlobHandleGenerator;
import org.apache.shardingsphere.proxy.frontend.firebird.command.blobs.FirebirdBlobReadCache;
import org.apache.shardingsphere.proxy.frontend.firebird.command.blobs.FirebirdBlobWriteCache;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collection;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FirebirdPutSegmentCommandExecutorTest {
    
    private static final int CONNECTION_ID = 1;
    
    @Mock
    private FirebirdSegmentCommandPacket packet;
    
    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ConnectionSession connectionSession;
    
    @BeforeEach
    void setup() {
        FirebirdBlobHandleGenerator.getInstance().registerConnection(CONNECTION_ID);
        FirebirdBlobWriteCache.getInstance().registerConnection(CONNECTION_ID);
        FirebirdBlobReadCache.getInstance().registerConnection(CONNECTION_ID);
        when(connectionSession.getConnectionId()).thenReturn(CONNECTION_ID);
    }
    
    @AfterEach
    void tearDown() {
        FirebirdBlobHandleGenerator.getInstance().unregisterConnection(CONNECTION_ID);
        FirebirdBlobWriteCache.getInstance().unregisterConnection(CONNECTION_ID);
        FirebirdBlobReadCache.getInstance().unregisterConnection(CONNECTION_ID);
    }
    
    @Test
    void assertExecute() {
        int blobHandle = 4;
        long blobId = 12L;
        byte[] segment = new byte[]{1, 2};
        FirebirdBlobWriteCache.getInstance().registerBlob(CONNECTION_ID, blobHandle, blobId, 1, false);
        when(packet.getBlobHandle()).thenReturn(blobHandle);
        when(packet.getSegmentCount()).thenReturn(1);
        when(packet.getSegment(0)).thenReturn(segment);
        FirebirdPutSegmentCommandExecutor executor = new FirebirdPutSegmentCommandExecutor(packet, connectionSession);
        Collection<DatabasePacket> actual = executor.execute();
        assertThat(actual.size(), is(1));
        DatabasePacket response = actual.iterator().next();
        assertThat(response, isA(FirebirdGenericResponsePacket.class));
        assertThat(((FirebirdGenericResponsePacket) response).getHandle(), is(0));
        assertThat(((FirebirdGenericResponsePacket) response).getId(), is(blobId));
        assertThat(FirebirdBlobWriteCache.getInstance().getBlobData(CONNECTION_ID, blobId).orElse(new byte[0]), is(segment));
    }
    
    @Test
    void assertExecuteWithBatchSegments() {
        int blobHandle = 4;
        long blobId = 12L;
        FirebirdBlobWriteCache.getInstance().registerBlob(CONNECTION_ID, blobHandle, blobId, 1, false);
        when(packet.getBlobHandle()).thenReturn(blobHandle);
        when(packet.getSegmentCount()).thenReturn(2);
        when(packet.getSegment(0)).thenReturn(new byte[]{1, 2});
        when(packet.getSegment(1)).thenReturn(new byte[]{3, 4, 5});
        FirebirdPutSegmentCommandExecutor executor = new FirebirdPutSegmentCommandExecutor(packet, connectionSession);
        Collection<DatabasePacket> actual = executor.execute();
        assertThat(actual.size(), is(1));
        DatabasePacket response = actual.iterator().next();
        assertThat(response, isA(FirebirdGenericResponsePacket.class));
        assertThat(((FirebirdGenericResponsePacket) response).getId(), is(blobId));
        assertThat(FirebirdBlobWriteCache.getInstance().getBlobData(CONNECTION_ID, blobId).orElse(new byte[0]), is(new byte[]{1, 2, 3, 4, 5}));
    }
    
    @Test
    void assertExecuteWithDeferredPlaceholderHandle() {
        int blobHandle = FirebirdBlobHandleGenerator.getInstance().nextBlobHandle(CONNECTION_ID);
        long blobId = 21L;
        byte[] segment = new byte[]{1, 2, 3};
        FirebirdBlobWriteCache.getInstance().registerBlob(CONNECTION_ID, blobHandle, blobId, 1, false);
        when(packet.getBlobHandle()).thenReturn(0xFFFF);
        when(packet.getSegmentCount()).thenReturn(1);
        when(packet.getSegment(0)).thenReturn(segment);
        FirebirdPutSegmentCommandExecutor executor = new FirebirdPutSegmentCommandExecutor(packet, connectionSession);
        Collection<DatabasePacket> actual = executor.execute();
        assertThat(actual.size(), is(1));
        assertThat(((FirebirdGenericResponsePacket) actual.iterator().next()).getId(), is(blobId));
        assertThat(FirebirdBlobWriteCache.getInstance().getBlobData(CONNECTION_ID, blobId).orElse(new byte[0]), is(segment));
    }
    
    @Test
    void assertExecuteWithUnknownBlobHandle() {
        when(packet.getBlobHandle()).thenReturn(4);
        FirebirdPutSegmentCommandExecutor executor = new FirebirdPutSegmentCommandExecutor(packet, connectionSession);
        assertThrows(InvalidSegstrHandleException.class, executor::execute);
    }
    
    @Test
    void assertExecuteAfterClose() {
        int blobHandle = 4;
        long blobId = 12L;
        FirebirdBlobWriteCache.getInstance().registerBlob(CONNECTION_ID, blobHandle, blobId, 1, false);
        FirebirdBlobWriteCache.getInstance().closeWrite(CONNECTION_ID, blobHandle);
        when(packet.getBlobHandle()).thenReturn(blobHandle);
        FirebirdPutSegmentCommandExecutor executor = new FirebirdPutSegmentCommandExecutor(packet, connectionSession);
        assertThrows(InvalidSegstrHandleException.class, executor::execute);
    }
    
    @Test
    void assertExecuteWithReadHandle() {
        int blobHandle = FirebirdBlobHandleGenerator.getInstance().nextBlobHandle(CONNECTION_ID);
        FirebirdBlobReadCache.getInstance().registerBlob(CONNECTION_ID, blobHandle, new byte[]{1, 2}, false);
        when(packet.getBlobHandle()).thenReturn(blobHandle);
        FirebirdPutSegmentCommandExecutor executor = new FirebirdPutSegmentCommandExecutor(packet, connectionSession);
        assertThrows(CannotUpdateOldBlobException.class, executor::execute);
    }
    
    @Test
    void assertExecuteWithFullyReadHandle() {
        int blobHandle = FirebirdBlobHandleGenerator.getInstance().nextBlobHandle(CONNECTION_ID);
        FirebirdBlobReadCache.getInstance().registerBlob(CONNECTION_ID, blobHandle, new byte[]{1, 2}, false);
        FirebirdBlobReadCache.getInstance().readSegment(CONNECTION_ID, blobHandle, 2);
        when(packet.getBlobHandle()).thenReturn(blobHandle);
        FirebirdPutSegmentCommandExecutor executor = new FirebirdPutSegmentCommandExecutor(packet, connectionSession);
        assertThrows(CannotUpdateOldBlobException.class, executor::execute);
    }
}
