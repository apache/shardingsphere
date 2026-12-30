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
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidTransactionHandleException;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdCommandPacketType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.blob.FirebirdCreateBlobCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.generic.FirebirdGenericResponsePacket;
import org.apache.shardingsphere.database.protocol.firebird.payload.FirebirdPacketPayload;
import org.apache.shardingsphere.database.protocol.packet.DatabasePacket;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.FirebirdLatestObjectRegistry;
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
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.util.Collection;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FirebirdCreateBlobCommandExecutorTest {
    
    private static final int CONNECTION_ID = 1;
    
    @Mock
    private FirebirdCreateBlobCommandPacket packet;
    
    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ConnectionSession connectionSession;
    
    private int transactionId;
    
    @BeforeEach
    void setup() {
        FirebirdBlobIdGenerator.getInstance().registerConnection(CONNECTION_ID);
        FirebirdBlobHandleGenerator.getInstance().registerConnection(CONNECTION_ID);
        FirebirdBlobWriteCache.getInstance().registerConnection(CONNECTION_ID);
        FirebirdTransactionIdGenerator.getInstance().registerConnection(CONNECTION_ID);
        transactionId = FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID);
        when(connectionSession.getConnectionId()).thenReturn(CONNECTION_ID);
        lenient().when(packet.getTransactionId()).thenReturn(transactionId);
    }
    
    @AfterEach
    void tearDown() {
        FirebirdBlobIdGenerator.getInstance().unregisterConnection(CONNECTION_ID);
        FirebirdBlobHandleGenerator.getInstance().unregisterConnection(CONNECTION_ID);
        FirebirdBlobWriteCache.getInstance().unregisterConnection(CONNECTION_ID);
        FirebirdTransactionIdGenerator.getInstance().unregisterConnection(CONNECTION_ID);
    }
    
    @Test
    void assertExecute() {
        FirebirdCreateBlobCommandExecutor executor = new FirebirdCreateBlobCommandExecutor(packet, connectionSession);
        Collection<DatabasePacket> actual = executor.execute();
        assertThat(actual.size(), is(1));
        DatabasePacket response = actual.iterator().next();
        assertThat(response, isA(FirebirdGenericResponsePacket.class));
        assertThat(((FirebirdGenericResponsePacket) response).getHandle(), is(1));
        assertThat(((FirebirdGenericResponsePacket) response).getId(), is(1L));
    }
    
    @Test
    void assertExecuteWithStreamBlob() {
        when(packet.isStreamBlob()).thenReturn(true);
        FirebirdCreateBlobCommandExecutor executor = new FirebirdCreateBlobCommandExecutor(packet, connectionSession);
        FirebirdGenericResponsePacket actual = (FirebirdGenericResponsePacket) executor.execute().iterator().next();
        assertTrue(FirebirdBlobWriteCache.getInstance().isStreamBlob(CONNECTION_ID, actual.getId()));
    }
    
    @Test
    void assertExecuteWithUnknownTransactionHandle() {
        when(packet.getTransactionId()).thenReturn(transactionId + 1);
        FirebirdCreateBlobCommandExecutor executor = new FirebirdCreateBlobCommandExecutor(packet, connectionSession);
        assertThrows(InvalidTransactionHandleException.class, executor::execute);
    }
    
    @Test
    void assertExecuteWithLazyResponseSentinel() {
        FirebirdLatestObjectRegistry.getInstance().enableLazy(CONNECTION_ID);
        FirebirdCreateBlobCommandExecutor executor = new FirebirdCreateBlobCommandExecutor(createPacket(-1), connectionSession);
        assertThat(((FirebirdGenericResponsePacket) executor.execute().iterator().next()).getHandle(), is(1));
    }
    
    private FirebirdCreateBlobCommandPacket createPacket(final int transactionHandle) {
        ByteBuf byteBuf = Unpooled.buffer();
        byteBuf.writeInt(0);
        byteBuf.writeInt(transactionHandle);
        byteBuf.writeLong(0L);
        return new FirebirdCreateBlobCommandPacket(FirebirdCommandPacketType.CREATE_BLOB, new FirebirdPacketPayload(byteBuf, StandardCharsets.UTF_8));
    }
    
    @Test
    void assertExecuteWithLazyResponseSentinelWithoutLazyMode() {
        FirebirdCreateBlobCommandExecutor executor = new FirebirdCreateBlobCommandExecutor(createPacket(0xFFFF), connectionSession);
        assertThrows(InvalidTransactionHandleException.class, executor::execute);
    }
    
    @Test
    void assertExecuteWithLazyResponseSentinelWhenLatestObjectIsNotTransaction() {
        FirebirdLatestObjectRegistry.getInstance().enableLazy(CONNECTION_ID);
        FirebirdLatestObjectRegistry.getInstance().markNonTransactionAllocated(CONNECTION_ID);
        FirebirdCreateBlobCommandExecutor executor = new FirebirdCreateBlobCommandExecutor(createPacket(0xFFFF), connectionSession);
        assertThrows(InvalidTransactionHandleException.class, executor::execute);
    }
    
    @Test
    void assertExecuteWithTransliteration() {
        byte[] bpb = {1, 1, 1, 1, 2, 1, 1, 4, 1, 52, 5, 1, 4};
        ByteBuf byteBuf = Unpooled.buffer();
        byteBuf.writeInt(0);
        FirebirdPacketPayload payload = new FirebirdPacketPayload(byteBuf, StandardCharsets.UTF_8);
        payload.writeBuffer(bpb);
        byteBuf.writeInt(transactionId);
        byteBuf.writeLong(0L);
        FirebirdCreateBlobCommandExecutor executor = new FirebirdCreateBlobCommandExecutor(
                new FirebirdCreateBlobCommandPacket(FirebirdCommandPacketType.CREATE_BLOB2, payload), connectionSession);
        FirebirdGenericResponsePacket response = (FirebirdGenericResponsePacket) executor.execute().iterator().next();
        FirebirdBlobWriteCache cache = FirebirdBlobWriteCache.getInstance();
        cache.appendSegment(CONNECTION_ID, response.getHandle(), new byte[]{(byte) 0xD2, (byte) 0xE5, (byte) 0xEA, (byte) 0xF1, (byte) 0xF2});
        cache.closeWrite(CONNECTION_ID, response.getHandle());
        assertThat(new String(cache.getBlobData(CONNECTION_ID, response.getId()).get(), StandardCharsets.UTF_8), is("Текст"));
    }
    
    @Test
    void assertExecuteWithSignExtendedConcreteTransactionHandle() {
        for (int i = transactionId; i < 32768; i++) {
            transactionId = FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID);
        }
        FirebirdCreateBlobCommandExecutor executor = new FirebirdCreateBlobCommandExecutor(createPacket(-32768), connectionSession);
        assertThat(((FirebirdGenericResponsePacket) executor.execute().iterator().next()).getHandle(), is(1));
    }
}
