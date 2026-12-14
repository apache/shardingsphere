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

package org.apache.shardingsphere.database.protocol.firebird.packet.batches.messages;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.apache.shardingsphere.database.protocol.firebird.packet.statements.rowdata.FirebirdBinaryColumnType;
import org.apache.shardingsphere.database.protocol.firebird.payload.FirebirdPacketPayload;
import org.firebirdsql.gds.ISCConstants;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

class FirebirdBatchMessageCommandPacketTest {
    
    @Test
    void assertGetLengthWithColumnDescriptors() {
        ByteBuf packet = Unpooled.buffer().writeInt(0).writeInt(42).writeInt(1).writeByte(0).writeZero(3).writeInt(100);
        int actual = FirebirdBatchMessageCommandPacket.getLength(new FirebirdPacketPayload(packet, StandardCharsets.UTF_8),
                Collections.singletonList(new FirebirdBatchColumnDescriptor(FirebirdBinaryColumnType.LONG, Integer.BYTES, 0, 0)));
        assertThat(actual, is(20));
    }
    
    @Test
    void assertGetLengthWithIncompleteHeader() {
        ByteBuf packet = Unpooled.buffer().writeZero(11);
        packet.readerIndex(2);
        int actual = FirebirdBatchMessageCommandPacket.getLength(new FirebirdPacketPayload(packet, StandardCharsets.UTF_8), Collections.emptyList());
        assertThat(actual, is(-1));
        assertThat(packet.readerIndex(), is(2));
    }
    
    @Test
    void assertGetLengthWithNonzeroReaderIndex() {
        ByteBuf packet = Unpooled.buffer().writeZero(3).writeInt(0).writeInt(42).writeInt(1).writeByte(0).writeZero(3).writeInt(100);
        packet.readerIndex(3);
        int actual = FirebirdBatchMessageCommandPacket.getLength(new FirebirdPacketPayload(packet, StandardCharsets.UTF_8),
                Collections.singletonList(new FirebirdBatchColumnDescriptor(FirebirdBinaryColumnType.LONG, Integer.BYTES, 0, 0)));
        assertThat(actual, is(20));
        assertThat(packet.readerIndex(), is(23));
    }
    
    @Test
    void assertReadParameterValuesWithOctetsText() {
        ByteBuf data = Unpooled.buffer().writeByte(0).writeZero(3).writeBytes(new byte[]{0, (byte) 0xFF, (byte) 0x80}).writeZero(1);
        FirebirdBatchColumnDescriptor descriptor = new FirebirdBatchColumnDescriptor(FirebirdBinaryColumnType.TEXT, 3, ISCConstants.CS_BINARY, 0);
        List<List<Object>> actual = createPacket(data).readParameterValues(Collections.singletonList(descriptor));
        assertThat((byte[]) actual.get(0).get(0), is(new byte[]{0, (byte) 0xFF, (byte) 0x80}));
    }
    
    private FirebirdBatchMessageCommandPacket createPacket(final ByteBuf data) {
        return new FirebirdBatchMessageCommandPacket(new FirebirdPacketPayload(Unpooled.buffer().writeZero(4).writeInt(42).writeInt(1).writeBytes(data), StandardCharsets.UTF_8));
    }
    
    @Test
    void assertReadParameterValuesWithOctetsVarying() {
        ByteBuf data = Unpooled.buffer().writeByte(0).writeZero(3).writeInt(3).writeBytes(new byte[]{0, (byte) 0xFF, (byte) 0x80}).writeZero(1);
        FirebirdBatchColumnDescriptor descriptor = new FirebirdBatchColumnDescriptor(FirebirdBinaryColumnType.VARYING, 5, ISCConstants.CS_BINARY, 0);
        List<List<Object>> actual = createPacket(data).readParameterValues(Collections.singletonList(descriptor));
        assertThat((byte[]) actual.get(0).get(0), is(new byte[]{0, (byte) 0xFF, (byte) 0x80}));
    }
}
