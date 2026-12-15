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

package org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import lombok.SneakyThrows;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidSegstrIdException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidTransactionHandleException;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdCommandPacketType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.blob.FirebirdCloseBlobCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.blob.FirebirdCreateBlobCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.blob.FirebirdOpenBlobCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.blob.FirebirdPutBlobSegmentCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.execute.protocol.FirebirdBlobBinaryProtocolValue;
import org.apache.shardingsphere.database.protocol.firebird.packet.generic.FirebirdGenericResponsePacket;
import org.apache.shardingsphere.database.protocol.firebird.payload.FirebirdPacketPayload;
import org.apache.shardingsphere.database.protocol.packet.DatabasePacket;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.FirebirdLatestObjectRegistry;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob.cache.FirebirdBlobReadCache;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob.cache.FirebirdBlobReadCache.BlobSegment;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob.cache.FirebirdBlobWrite;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob.cache.FirebirdBlobWriteCache;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob.generator.FirebirdBlobHandleGenerator;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob.generator.FirebirdBlobIdGenerator;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.transaction.FirebirdTransactionIdGenerator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.internal.configuration.plugins.Plugins;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.ref.Reference;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Test of {@link FirebirdOpenBlobCommandExecutor}.
 *
 * <p>{@link FirebirdBlobWriteCache} is mocked with a direct {@code mockStatic} in one test only, because the other tests use the real cache instance,
 * so {@code StaticMockSettings} of {@code AutoMockExtension} cannot be applied to the whole class.</p>
 */
@ExtendWith(MockitoExtension.class)
class FirebirdOpenBlobCommandExecutorTest {
    
    private static final int CONNECTION_ID = 1;
    
    @Mock
    private FirebirdOpenBlobCommandPacket packet;
    
    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ConnectionSession connectionSession;
    
    private int transactionId;
    
    @BeforeEach
    void setup() {
        FirebirdBlobHandleGenerator.getInstance().registerConnection(CONNECTION_ID);
        FirebirdBlobReadCache.getInstance().registerConnection(CONNECTION_ID);
        FirebirdBlobWriteCache.getInstance().registerConnection(CONNECTION_ID);
        FirebirdBlobIdGenerator.getInstance().registerConnection(CONNECTION_ID);
        FirebirdTransactionIdGenerator.getInstance().registerConnection(CONNECTION_ID);
        transactionId = FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID);
        when(connectionSession.getConnectionId()).thenReturn(CONNECTION_ID);
        lenient().when(packet.getTransactionId()).thenReturn(transactionId);
    }
    
    @AfterEach
    void tearDown() {
        FirebirdBlobHandleGenerator.getInstance().unregisterConnection(CONNECTION_ID);
        FirebirdBlobReadCache.getInstance().unregisterConnection(CONNECTION_ID);
        FirebirdBlobWriteCache.getInstance().unregisterConnection(CONNECTION_ID);
        FirebirdBlobIdGenerator.getInstance().unregisterConnection(CONNECTION_ID);
        FirebirdBlobBinaryProtocolValue.unregisterConnection(CONNECTION_ID);
        FirebirdTransactionIdGenerator.getInstance().unregisterConnection(CONNECTION_ID);
    }
    
    @Test
    void assertExecute() {
        long blobId = registerBlobContent(new byte[]{1, 2});
        when(packet.getBlobId()).thenReturn(blobId);
        FirebirdOpenBlobCommandExecutor executor = new FirebirdOpenBlobCommandExecutor(packet, connectionSession);
        Collection<DatabasePacket> actual = executor.execute();
        assertThat(actual.size(), is(1));
        DatabasePacket response = actual.iterator().next();
        assertThat(response, isA(FirebirdGenericResponsePacket.class));
        assertThat(((FirebirdGenericResponsePacket) response).getHandle(), is(1));
        assertThat(((FirebirdGenericResponsePacket) response).getId(), is(blobId));
    }
    
    @Test
    void assertExecuteWithUnknownBlobId() {
        when(packet.getBlobId()).thenReturn(99L);
        FirebirdOpenBlobCommandExecutor executor = new FirebirdOpenBlobCommandExecutor(packet, connectionSession);
        assertThrows(InvalidSegstrIdException.class, executor::execute);
    }
    
    @Test
    void assertExecuteWithZeroBlobId() {
        FirebirdOpenBlobCommandExecutor executor = new FirebirdOpenBlobCommandExecutor(packet, connectionSession);
        Collection<DatabasePacket> actual = executor.execute();
        assertThat(actual.size(), is(1));
        DatabasePacket response = actual.iterator().next();
        assertThat(response, isA(FirebirdGenericResponsePacket.class));
        assertThat(((FirebirdGenericResponsePacket) response).getHandle(), is(1));
        assertThat(((FirebirdGenericResponsePacket) response).getId(), is(0L));
    }
    
    @Test
    void assertExecuteAfterCreatedBlobIsClosed() {
        FirebirdGenericResponsePacket createdResponse = createBlobWithSegment(new byte[]{1, 2, 3}, false);
        FirebirdCloseBlobCommandPacket closePacket = mock(FirebirdCloseBlobCommandPacket.class);
        when(closePacket.getBlobHandle()).thenReturn(createdResponse.getHandle());
        new FirebirdCloseBlobCommandExecutor(closePacket, connectionSession).execute();
        when(packet.getBlobId()).thenReturn(createdResponse.getId());
        Collection<DatabasePacket> actual = new FirebirdOpenBlobCommandExecutor(packet, connectionSession).execute();
        FirebirdGenericResponsePacket actualResponse = (FirebirdGenericResponsePacket) actual.iterator().next();
        assertThat(actualResponse.getId(), is(createdResponse.getId()));
        Optional<BlobSegment> actualSegment = FirebirdBlobReadCache.getInstance().readSegment(CONNECTION_ID, actualResponse.getHandle(), 3);
        assertTrue(actualSegment.isPresent());
        assertThat(actualSegment.get().getData(), is(new byte[]{1, 2, 3}));
    }
    
    @Test
    void assertExecuteAfterCreatedBlobIsUsed() {
        FirebirdBlobWriteCache.getInstance().registerBlob(CONNECTION_ID, 11, 21L, transactionId, false);
        FirebirdBlobWriteCache.getInstance().appendSegment(CONNECTION_ID, 11, new byte[]{1, 2, 3});
        FirebirdBlobWriteCache.getInstance().closeWrite(CONNECTION_ID, 11);
        FirebirdBlobWriteCache.getInstance().useBlobData(CONNECTION_ID, 21L, transactionId);
        releaseSoftlyReachableData(21L);
        when(packet.getBlobId()).thenReturn(21L);
        FirebirdGenericResponsePacket actual = (FirebirdGenericResponsePacket) new FirebirdOpenBlobCommandExecutor(packet, connectionSession).execute().iterator().next();
        assertThat(FirebirdBlobReadCache.getInstance().readSegment(CONNECTION_ID, actual.getHandle(), 3).get().getData(), is(new byte[]{1, 2, 3}));
        FirebirdCloseBlobCommandPacket closePacket = mock(FirebirdCloseBlobCommandPacket.class);
        when(closePacket.getBlobHandle()).thenReturn(actual.getHandle());
        new FirebirdCloseBlobCommandExecutor(closePacket, connectionSession).execute();
        releaseSoftlyReachableData(21L);
        FirebirdGenericResponsePacket actualReopened = (FirebirdGenericResponsePacket) new FirebirdOpenBlobCommandExecutor(packet, connectionSession).execute().iterator().next();
        assertThat(FirebirdBlobReadCache.getInstance().readSegment(CONNECTION_ID, actualReopened.getHandle(), 3).get().getData(), is(new byte[]{1, 2, 3}));
    }
    
    @SuppressWarnings("unchecked")
    @SneakyThrows(ReflectiveOperationException.class)
    private void releaseSoftlyReachableData(final long blobId) {
        Map<Integer, Map<Long, FirebirdBlobWrite>> writes = (Map<Integer, Map<Long, FirebirdBlobWrite>>) Plugins.getMemberAccessor().get(FirebirdBlobWriteCache.class.getDeclaredField("writesById"),
                FirebirdBlobWriteCache.getInstance());
        FirebirdBlobWrite write = writes.get(CONNECTION_ID).get(blobId);
        for (Field each : FirebirdBlobWrite.class.getDeclaredFields()) {
            Object value = Plugins.getMemberAccessor().get(each, write);
            if (value instanceof Reference) {
                ((Reference<?>) value).clear();
            }
        }
    }
    
    @Test
    void assertExecuteWhenCreatedBlobIsNotClosed() {
        FirebirdGenericResponsePacket createdResponse = createBlobWithSegment(new byte[]{1, 2, 3}, false);
        when(packet.getBlobId()).thenReturn(createdResponse.getId());
        FirebirdOpenBlobCommandExecutor executor = new FirebirdOpenBlobCommandExecutor(packet, connectionSession);
        assertThrows(InvalidSegstrIdException.class, executor::execute);
    }
    
    @Test
    void assertExecuteWhenCreatedBlobDataIsReleased() {
        FirebirdBlobWriteCache blobWriteCache = mock(FirebirdBlobWriteCache.class);
        when(blobWriteCache.isClosedInTransaction(CONNECTION_ID, transactionId, 5L)).thenReturn(true);
        when(packet.getBlobId()).thenReturn(5L);
        try (MockedStatic<FirebirdBlobWriteCache> mockedBlobWriteCache = mockStatic(FirebirdBlobWriteCache.class)) {
            mockedBlobWriteCache.when(FirebirdBlobWriteCache::getInstance).thenReturn(blobWriteCache);
            FirebirdOpenBlobCommandExecutor executor = new FirebirdOpenBlobCommandExecutor(packet, connectionSession);
            assertThrows(InvalidSegstrIdException.class, executor::execute);
        }
    }
    
    @Test
    void assertExecuteWithBlobOfOtherTransaction() {
        FirebirdGenericResponsePacket createdResponse = createBlobWithSegment(new byte[]{1, 2, 3}, false);
        FirebirdCloseBlobCommandPacket closePacket = mock(FirebirdCloseBlobCommandPacket.class);
        when(closePacket.getBlobHandle()).thenReturn(createdResponse.getHandle());
        new FirebirdCloseBlobCommandExecutor(closePacket, connectionSession).execute();
        when(packet.getTransactionId()).thenReturn(FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID));
        when(packet.getBlobId()).thenReturn(createdResponse.getId());
        FirebirdOpenBlobCommandExecutor executor = new FirebirdOpenBlobCommandExecutor(packet, connectionSession);
        assertThrows(InvalidSegstrIdException.class, executor::execute);
    }
    
    @Test
    void assertExecuteWithResultBlobId() {
        when(packet.getBlobId()).thenReturn(registerBlobContent(new byte[]{1, 2}));
        FirebirdGenericResponsePacket actual = (FirebirdGenericResponsePacket) new FirebirdOpenBlobCommandExecutor(packet, connectionSession).execute().iterator().next();
        assertThat(FirebirdBlobReadCache.getInstance().isStreamBlob(CONNECTION_ID, actual.getHandle()), is(Optional.of(true)));
    }
    
    @Test
    void assertExecuteWithZeroBlobIdOpensSegmentedBlob() {
        FirebirdGenericResponsePacket actual = (FirebirdGenericResponsePacket) new FirebirdOpenBlobCommandExecutor(packet, connectionSession).execute().iterator().next();
        assertThat(FirebirdBlobReadCache.getInstance().isStreamBlob(CONNECTION_ID, actual.getHandle()), is(Optional.of(false)));
    }
    
    @Test
    void assertExecuteRestoresCreatedStreamBlobType() {
        FirebirdGenericResponsePacket createdResponse = createBlobWithSegment(new byte[]{1, 2, 3}, true);
        FirebirdCloseBlobCommandPacket closePacket = mock(FirebirdCloseBlobCommandPacket.class);
        when(closePacket.getBlobHandle()).thenReturn(createdResponse.getHandle());
        new FirebirdCloseBlobCommandExecutor(closePacket, connectionSession).execute();
        when(packet.getBlobId()).thenReturn(createdResponse.getId());
        FirebirdGenericResponsePacket actual = (FirebirdGenericResponsePacket) new FirebirdOpenBlobCommandExecutor(packet, connectionSession).execute().iterator().next();
        assertThat(FirebirdBlobReadCache.getInstance().isStreamBlob(CONNECTION_ID, actual.getHandle()), is(Optional.of(true)));
    }
    
    @Test
    void assertExecuteWithUnknownResultBlobId() {
        when(packet.getBlobId()).thenReturn(-99L);
        FirebirdOpenBlobCommandExecutor executor = new FirebirdOpenBlobCommandExecutor(packet, connectionSession);
        assertThrows(InvalidSegstrIdException.class, executor::execute);
    }
    
    @Test
    void assertExecuteWithUnknownTransactionHandle() {
        when(packet.getTransactionId()).thenReturn(transactionId + 1);
        FirebirdOpenBlobCommandExecutor executor = new FirebirdOpenBlobCommandExecutor(packet, connectionSession);
        assertThrows(InvalidTransactionHandleException.class, executor::execute);
    }
    
    @Test
    void assertExecuteWithLazyResponseSentinel() {
        FirebirdLatestObjectRegistry.getInstance().enableLazy(CONNECTION_ID);
        FirebirdOpenBlobCommandExecutor executor = new FirebirdOpenBlobCommandExecutor(createPacket(-1), connectionSession);
        assertThat(((FirebirdGenericResponsePacket) executor.execute().iterator().next()).getHandle(), is(1));
    }
    
    private FirebirdOpenBlobCommandPacket createPacket(final int transactionHandle) {
        ByteBuf byteBuf = Unpooled.buffer();
        byteBuf.writeInt(0);
        byteBuf.writeInt(transactionHandle);
        byteBuf.writeLong(0L);
        return new FirebirdOpenBlobCommandPacket(FirebirdCommandPacketType.OPEN_BLOB, new FirebirdPacketPayload(byteBuf, StandardCharsets.UTF_8));
    }
    
    @Test
    void assertExecuteWithLazyResponseSentinelWithoutLazyMode() {
        FirebirdOpenBlobCommandExecutor executor = new FirebirdOpenBlobCommandExecutor(createPacket(0xFFFF), connectionSession);
        assertThrows(InvalidTransactionHandleException.class, executor::execute);
    }
    
    @Test
    void assertExecuteWithLazyResponseSentinelWhenLatestObjectIsNotTransaction() {
        FirebirdLatestObjectRegistry.getInstance().enableLazy(CONNECTION_ID);
        FirebirdLatestObjectRegistry.getInstance().markNonTransactionAllocated(CONNECTION_ID);
        FirebirdOpenBlobCommandExecutor executor = new FirebirdOpenBlobCommandExecutor(createPacket(0xFFFF), connectionSession);
        assertThrows(InvalidTransactionHandleException.class, executor::execute);
    }
    
    @Test
    void assertExecuteWithSignExtendedConcreteTransactionHandle() {
        for (int i = transactionId; i < 32768; i++) {
            transactionId = FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID);
        }
        FirebirdOpenBlobCommandExecutor executor = new FirebirdOpenBlobCommandExecutor(createPacket(-32768), connectionSession);
        assertThat(((FirebirdGenericResponsePacket) executor.execute().iterator().next()).getHandle(), is(1));
    }
    
    private FirebirdGenericResponsePacket createBlobWithSegment(final byte[] segment, final boolean streamBlob) {
        FirebirdCreateBlobCommandPacket createPacket = mock(FirebirdCreateBlobCommandPacket.class);
        when(createPacket.isStreamBlob()).thenReturn(streamBlob);
        when(createPacket.getTransactionId()).thenReturn(transactionId);
        FirebirdGenericResponsePacket result = (FirebirdGenericResponsePacket) new FirebirdCreateBlobCommandExecutor(createPacket, connectionSession).execute().iterator().next();
        FirebirdPutBlobSegmentCommandPacket putPacket = mock(FirebirdPutBlobSegmentCommandPacket.class);
        when(putPacket.getBlobHandle()).thenReturn(result.getHandle());
        when(putPacket.getSegment()).thenReturn(segment);
        new FirebirdPutBlobSegmentCommandExecutor(putPacket, connectionSession).execute();
        return result;
    }
    
    private long registerBlobContent(final byte[] content) {
        ByteBuf byteBuf = Unpooled.buffer();
        FirebirdPacketPayload payload = new FirebirdPacketPayload(byteBuf, StandardCharsets.UTF_8);
        payload.setConnectionId(CONNECTION_ID);
        new FirebirdBlobBinaryProtocolValue().write(payload, content);
        return byteBuf.getLong(0);
    }
}
