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

package org.apache.shardingsphere.database.protocol.firebird.packet.generic;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.apache.shardingsphere.database.protocol.binary.BinaryCell;
import org.apache.shardingsphere.database.protocol.binary.BinaryRow;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdCommandPacketType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.FirebirdBinaryColumnType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.execute.protocol.FirebirdBinaryProtocolValue;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.execute.protocol.FirebirdBinaryProtocolValueFactory;
import org.apache.shardingsphere.database.protocol.firebird.payload.FirebirdPacketPayload;
import org.apache.shardingsphere.database.protocol.payload.PacketPayload;
import org.firebirdsql.gds.ISCConstants;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.util.Collections;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FirebirdFetchResponsePacketTest {
    
    @Mock
    private FirebirdPacketPayload payload;
    
    @Mock
    private ByteBuf byteBuf;
    
    @Mock
    private FirebirdBinaryProtocolValue protocolValue;
    
    @Test
    void assertGetFetchRowPacket() {
        BinaryRow row = new BinaryRow(Collections.singleton(new BinaryCell(FirebirdBinaryColumnType.LONG, 123)));
        FirebirdFetchResponsePacket actual = FirebirdFetchResponsePacket.getFetchRowPacket(row);
        assertThat(actual.getStatus(), is(ISCConstants.FETCH_OK));
        assertThat(actual.getCount(), is(1));
        assertThat(actual.getRow(), is(row));
    }
    
    @Test
    void assertGetFetchNoMoreRowsPacket() {
        FirebirdFetchResponsePacket actual = FirebirdFetchResponsePacket.getFetchNoMoreRowsPacket();
        assertThat(actual.getStatus(), is(ISCConstants.FETCH_NO_MORE_ROWS));
        assertThat(actual.getCount(), is(0));
        assertNull(actual.getRow());
    }
    
    @Test
    void assertGetFetchEndPacket() {
        FirebirdFetchResponsePacket actual = FirebirdFetchResponsePacket.getFetchEndPacket();
        assertThat(actual.getStatus(), is(ISCConstants.FETCH_OK));
        assertThat(actual.getCount(), is(0));
        assertNull(actual.getRow());
    }
    
    @Test
    void assertWriteWithNonNullCellData() {
        when(payload.getByteBuf()).thenReturn(byteBuf);
        BinaryRow row = new BinaryRow(Collections.singleton(new BinaryCell(FirebirdBinaryColumnType.LONG, 123)));
        try (MockedStatic<FirebirdBinaryProtocolValueFactory> mocked = mockStatic(FirebirdBinaryProtocolValueFactory.class)) {
            mocked.when(() -> FirebirdBinaryProtocolValueFactory.getBinaryProtocolValue(FirebirdBinaryColumnType.LONG)).thenReturn(protocolValue);
            FirebirdFetchResponsePacket.getFetchRowPacket(row).write(payload);
            verify(payload).writeInt4(FirebirdCommandPacketType.FETCH_RESPONSE.getValue());
            verify(payload).writeInt4(ISCConstants.FETCH_OK);
            verify(payload).writeInt4(1);
            verify(byteBuf).writeZero(1);
            verify(payload).writePadding(1);
            verify(protocolValue).write(payload, 123);
        }
    }
    
    @Test
    void assertWriteWithBooleanCellData() {
        ByteBuf byteBuf = Unpooled.buffer();
        FirebirdPacketPayload payload = new FirebirdPacketPayload(byteBuf, StandardCharsets.UTF_8);
        FirebirdFetchResponsePacket.getFetchRowPacket(new BinaryRow(Collections.singleton(new BinaryCell(FirebirdBinaryColumnType.BOOLEAN, true)))).write(payload);
        byteBuf.skipBytes(16);
        assertThat(byteBuf.readByte(), is((byte) 1));
        assertThat(byteBuf.readByte(), is((byte) 0));
        assertThat(byteBuf.readByte(), is((byte) 0));
        assertThat(byteBuf.readByte(), is((byte) 0));
    }
    
    @Test
    void assertWriteWithTimestampWithTimeZoneCellData() {
        ByteBuf actual = Unpooled.buffer();
        try {
            FirebirdPacketPayload packetPayload = new FirebirdPacketPayload(actual, StandardCharsets.UTF_8);
            BinaryRow row = new BinaryRow(Collections.singleton(new BinaryCell(FirebirdBinaryColumnType.TIMESTAMP_TZ, OffsetDateTime.parse("2024-01-02T00:15:30.123400+02:00"))));
            FirebirdFetchResponsePacket.getFetchRowPacket(row).write(packetPayload);
            assertThat(actual.readableBytes(), is(28));
            assertThat(actual.readInt(), is(66));
            assertThat(actual.readInt(), is(0));
            assertThat(actual.readInt(), is(1));
            assertThat(actual.readInt(), is(0));
            assertThat(actual.readInt(), is(60310));
            assertThat(actual.readInt(), is(801301234));
            assertThat(actual.readInt(), is(1559));
        } finally {
            actual.release();
        }
    }
    
    @Test
    void assertWriteWithTimeWithTimeZoneCellData() {
        ByteBuf actual = Unpooled.buffer();
        try {
            FirebirdPacketPayload packetPayload = new FirebirdPacketPayload(actual, StandardCharsets.UTF_8);
            BinaryRow row = new BinaryRow(Collections.singleton(new BinaryCell(FirebirdBinaryColumnType.TIME_TZ, OffsetTime.parse("10:11:12.345600+03:00"))));
            FirebirdFetchResponsePacket.getFetchRowPacket(row).write(packetPayload);
            assertThat(actual.readableBytes(), is(24));
            assertThat(actual.readInt(), is(66));
            assertThat(actual.readInt(), is(0));
            assertThat(actual.readInt(), is(1));
            assertThat(actual.readInt(), is(0));
            assertThat(actual.readInt(), is(258723456));
            assertThat(actual.readInt(), is(1619));
        } finally {
            actual.release();
        }
    }
    
    @Test
    void assertWriteWithTextCellData() {
        ByteBuf actual = Unpooled.buffer();
        try {
            FirebirdPacketPayload packetPayload = new FirebirdPacketPayload(actual, StandardCharsets.UTF_8);
            BinaryRow row = new BinaryRow(Collections.singleton(new BinaryCell(FirebirdBinaryColumnType.TEXT, new byte[]{0x01, 0x02, (byte) 0xff})));
            FirebirdFetchResponsePacket.getFetchRowPacket(row).write((PacketPayload) packetPayload);
            assertThat(actual.readableBytes(), is(20));
            actual.skipBytes(16);
            assertThat(actual.readByte(), is((byte) 0x01));
            assertThat(actual.readByte(), is((byte) 0x02));
            assertThat(actual.readByte(), is((byte) 0xff));
            assertThat(actual.readByte(), is((byte) 0x00));
        } finally {
            actual.release();
        }
    }
    
    @Test
    void assertWriteWithNullCellData() {
        when(payload.getByteBuf()).thenReturn(byteBuf);
        FirebirdFetchResponsePacket.getFetchRowPacket(new BinaryRow(Collections.singleton(new BinaryCell(FirebirdBinaryColumnType.LONG, null)))).write(payload);
        verify(payload).writeInt4(FirebirdCommandPacketType.FETCH_RESPONSE.getValue());
        verify(payload).writeInt4(ISCConstants.FETCH_OK);
        verify(payload).writePadding(1);
        verify(byteBuf).setByte(0, 1);
    }
    
    @Test
    void assertWriteWithNullRowData() {
        FirebirdFetchResponsePacket.getFetchNoMoreRowsPacket().write(payload);
        verify(payload).writeInt4(FirebirdCommandPacketType.FETCH_RESPONSE.getValue());
        verify(payload).writeInt4(ISCConstants.FETCH_NO_MORE_ROWS);
        verify(payload).writeInt4(0);
        verify(payload, never()).getByteBuf();
    }
}
