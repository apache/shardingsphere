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

package org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.execute;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.apache.shardingsphere.database.protocol.firebird.constant.protocol.FirebirdProtocolVersion;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdCommandPacketType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.FirebirdBinaryColumnType;
import org.apache.shardingsphere.database.protocol.firebird.payload.FirebirdPacketPayload;
import org.apache.shardingsphere.database.protocol.payload.PacketPayload;
import org.firebirdsql.gds.BlrConstants;
import org.firebirdsql.gds.ISCConstants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FirebirdExecuteStatementPacketTest {
    
    @Mock
    private FirebirdPacketPayload payload;
    
    @Mock
    private ByteBuf byteBuf;
    
    @BeforeEach
    void setUp() {
        lenient().when(byteBuf.duplicate()).thenReturn(byteBuf);
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("assertExecuteStatementPacketArguments")
    void assertExecuteStatementPacket(final String name, final short blrType, final FirebirdBinaryColumnType expectedParameterType, final Object expectedParameterValue) {
        when(payload.readInt4()).thenReturn(FirebirdCommandPacketType.EXECUTE.getValue(), 1, 2, 0, 1, 123);
        when(payload.readInt1()).thenReturn(0);
        if (FirebirdBinaryColumnType.BLOB == expectedParameterType) {
            when(payload.readInt8()).thenReturn(123L);
        } else if (FirebirdBinaryColumnType.BOOLEAN == expectedParameterType) {
            when(payload.readInt1Unsigned()).thenReturn(1);
        }
        when(payload.readBuffer()).thenReturn(byteBuf);
        when(byteBuf.isReadable()).thenReturn(true);
        when(byteBuf.readUnsignedByte()).thenReturn((short) 5, (short) 0, blrType, (short) BlrConstants.blr_end);
        FirebirdExecuteStatementPacket packet = new FirebirdExecuteStatementPacket(payload, FirebirdProtocolVersion.PROTOCOL_VERSION13);
        assertThat(packet.getStatementId(), is(1));
        assertThat(packet.getTransactionId(), is(2));
        assertThat(packet.getParameterTypes(), is(Collections.singletonList(expectedParameterType)));
        assertThat(packet.getParameterValues(), is(Collections.singletonList(expectedParameterValue)));
        assertNull(packet.getOutputMetadata());
    }
    
    @Test
    void assertExecuteStatementPacketWithTimestampWithTimeZoneParameter() {
        when(payload.readInt4()).thenReturn(FirebirdCommandPacketType.EXECUTE.getValue(), 1, 2, 0, 1, 60310, 801301234, 1559);
        when(payload.readBuffer()).thenReturn(byteBuf);
        when(byteBuf.isReadable()).thenReturn(true);
        when(byteBuf.readUnsignedByte()).thenReturn((short) 5, (short) 0, (short) BlrConstants.blr_timestamp_tz, (short) BlrConstants.blr_end);
        when(byteBuf.skipBytes(anyInt())).thenReturn(byteBuf);
        FirebirdExecuteStatementPacket actual = new FirebirdExecuteStatementPacket(payload, FirebirdProtocolVersion.PROTOCOL_VERSION13);
        assertThat(actual.getParameterTypes(), is(Collections.singletonList(FirebirdBinaryColumnType.TIMESTAMP_TZ)));
        assertThat(actual.getParameterValues(), is(Collections.singletonList(OffsetDateTime.parse("2024-01-02T00:15:30.123400+02:00"))));
    }
    
    @Test
    void assertExecuteStatementPacketWithOctetsParameters() {
        ByteBuf blr = Unpooled.buffer().writeZero(4).writeByte(4).writeByte(0).writeByte(BlrConstants.blr_text2).writeShortLE(ISCConstants.CS_BINARY).writeShortLE(4).writeZero(2)
                .writeByte(BlrConstants.blr_varying2).writeShortLE(ISCConstants.CS_BINARY).writeShortLE(10).writeZero(2).writeByte(BlrConstants.blr_end);
        FirebirdPacketPayload packetPayload = createExecutePayload(blr, 0);
        packetPayload.writeBytes(new byte[]{(byte) 0xab, 0x00, 0x01, 0x02});
        packetPayload.writeBuffer(new byte[]{0x00, (byte) 0xff, (byte) 0x80});
        FirebirdExecuteStatementPacket actual = new FirebirdExecuteStatementPacket(packetPayload, FirebirdProtocolVersion.PROTOCOL_VERSION13);
        assertThat(actual.getParameterTypes(), is(Arrays.asList(FirebirdBinaryColumnType.TEXT, FirebirdBinaryColumnType.VARYING)));
        assertThat((byte[]) actual.getParameterValues().get(0), is(new byte[]{(byte) 0xab, 0x00, 0x01, 0x02}));
        assertThat((byte[]) actual.getParameterValues().get(1), is(new byte[]{0x00, (byte) 0xff, (byte) 0x80}));
    }
    
    private FirebirdPacketPayload createExecutePayload(final ByteBuf blr, final int nullBits) {
        FirebirdPacketPayload result = new FirebirdPacketPayload(Unpooled.buffer(), StandardCharsets.UTF_8);
        result.writeInt4(FirebirdCommandPacketType.EXECUTE.getValue());
        result.writeInt4(1);
        result.writeInt4(2);
        result.writeBuffer(blr);
        result.writeInt4(0);
        result.writeInt4(1);
        result.writeInt1(nullBits);
        result.writePadding(1);
        return result;
    }
    
    @Test
    void assertExecuteStatementPacketWithNullOctetsParameters() {
        ByteBuf blr = Unpooled.buffer().writeZero(4).writeByte(6).writeByte(0).writeByte(BlrConstants.blr_text2).writeShortLE(ISCConstants.CS_BINARY).writeShortLE(4).writeZero(2)
                .writeByte(BlrConstants.blr_varying2).writeShortLE(ISCConstants.CS_BINARY).writeShortLE(10).writeZero(2).writeByte(BlrConstants.blr_varying2).writeShortLE(ISCConstants.CS_BINARY)
                .writeShortLE(10).writeZero(2).writeByte(BlrConstants.blr_end);
        FirebirdPacketPayload packetPayload = createExecutePayload(blr, 0b101);
        packetPayload.writeBuffer(new byte[]{0x01, 0x02});
        FirebirdExecuteStatementPacket actual = new FirebirdExecuteStatementPacket(packetPayload, FirebirdProtocolVersion.PROTOCOL_VERSION13);
        assertThat(actual.getParameterValues().size(), is(3));
        assertNull(actual.getParameterValues().get(0));
        assertThat((byte[]) actual.getParameterValues().get(1), is(new byte[]{0x01, 0x02}));
        assertNull(actual.getParameterValues().get(2));
    }
    
    @Test
    void assertExecuteStatementPacketWithTextParameter() {
        ByteBuf blr = Unpooled.buffer().writeZero(4).writeByte(2).writeByte(0).writeByte(BlrConstants.blr_text2).writeShortLE(4).writeShortLE(3).writeZero(2).writeByte(BlrConstants.blr_end);
        FirebirdPacketPayload packetPayload = createExecutePayload(blr, 0);
        packetPayload.writeBytes("foo".getBytes(StandardCharsets.UTF_8));
        packetPayload.writePadding(3);
        packetPayload.writeInt4(123);
        FirebirdExecuteStatementPacket actual = new FirebirdExecuteStatementPacket(packetPayload, FirebirdProtocolVersion.PROTOCOL_VERSION13);
        assertThat(actual.getParameterValues(), is(Collections.singletonList("foo")));
        assertThat(packetPayload.readInt4(), is(123));
    }
    
    @Test
    void assertExecuteStatementPacketWithMalformedVaryingTextParameter() {
        ByteBuf blr = Unpooled.buffer().writeZero(4).writeByte(2).writeByte(0).writeByte(BlrConstants.blr_varying2).writeShortLE(4).writeShortLE(20).writeZero(2)
                .writeByte(BlrConstants.blr_end);
        FirebirdPacketPayload packetPayload = createExecutePayload(blr, 0);
        packetPayload.writeBuffer(new byte[]{(byte) 0xff, 0x41});
        packetPayload.writeInt4(123);
        FirebirdExecuteStatementPacket actual = new FirebirdExecuteStatementPacket(packetPayload, FirebirdProtocolVersion.PROTOCOL_VERSION13);
        assertThat(actual.getParameterValues(), is(Collections.singletonList(null)));
        assertNotNull(actual.getMalformedStringException());
        assertThat(actual.getMalformedStringException().getErrorCode(), is(ISCConstants.isc_malformed_string));
        assertThat(actual.getMalformedStringException().getSQLState(), is("22000"));
        assertThat(actual.getMalformedStringException().getMessage(), is("Malformed string"));
        assertThat(packetPayload.readInt4(), is(123));
    }
    
    @Test
    void assertExecuteStatementPacketWithMalformedFixedTextParameter() {
        ByteBuf blr = Unpooled.buffer().writeZero(4).writeByte(2).writeByte(0).writeByte(BlrConstants.blr_text2).writeShortLE(4).writeShortLE(3).writeZero(2)
                .writeByte(BlrConstants.blr_end);
        FirebirdPacketPayload packetPayload = createExecutePayload(blr, 0);
        packetPayload.writeBytes(new byte[]{(byte) 0xff, 0x41, 0x42});
        packetPayload.writePadding(3);
        packetPayload.writeInt4(123);
        FirebirdExecuteStatementPacket actual = new FirebirdExecuteStatementPacket(packetPayload, FirebirdProtocolVersion.PROTOCOL_VERSION13);
        assertThat(actual.getParameterValues(), is(Collections.singletonList(null)));
        assertNotNull(actual.getMalformedStringException());
        assertThat(actual.getMalformedStringException().getErrorCode(), is(ISCConstants.isc_malformed_string));
        assertThat(packetPayload.readInt4(), is(123));
    }
    
    @Test
    void assertExecuteStatementPacketWithValidMultibyteTextParameter() {
        ByteBuf blr = Unpooled.buffer().writeZero(4).writeByte(2).writeByte(0).writeByte(BlrConstants.blr_varying2).writeShortLE(4).writeShortLE(20).writeZero(2)
                .writeByte(BlrConstants.blr_end);
        FirebirdPacketPayload packetPayload = createExecutePayload(blr, 0);
        packetPayload.writeBuffer("Ж".getBytes(StandardCharsets.UTF_8));
        packetPayload.writeInt4(123);
        FirebirdExecuteStatementPacket actual = new FirebirdExecuteStatementPacket(packetPayload, FirebirdProtocolVersion.PROTOCOL_VERSION13);
        assertThat(actual.getParameterValues(), is(Collections.singletonList("Ж")));
        assertNull(actual.getMalformedStringException());
        assertThat(packetPayload.readInt4(), is(123));
    }
    
    @Test
    void assertExecuteStatementPacketWithNullParameterValue() {
        when(payload.readInt1()).thenReturn(1);
        when(payload.readInt4()).thenReturn(FirebirdCommandPacketType.EXECUTE.getValue(), 1, 2, 0, 1);
        when(payload.readBuffer()).thenReturn(byteBuf);
        when(byteBuf.isReadable()).thenReturn(true);
        when(byteBuf.readUnsignedByte()).thenReturn((short) 5, (short) 0, (short) BlrConstants.blr_long, (short) BlrConstants.blr_end);
        FirebirdExecuteStatementPacket packet = new FirebirdExecuteStatementPacket(payload, FirebirdProtocolVersion.PROTOCOL_VERSION13);
        assertThat(packet.getParameterTypes(), is(Collections.singletonList(FirebirdBinaryColumnType.LONG)));
        assertThat(packet.getParameterValues(), is(Collections.singletonList(null)));
    }
    
    @Test
    void assertExecuteStatementPacketWhenBLRIsNotReadable() {
        when(payload.readBuffer()).thenReturn(byteBuf);
        when(payload.readInt4()).thenReturn(FirebirdCommandPacketType.EXECUTE.getValue(), 1, 2, 0, 0);
        FirebirdExecuteStatementPacket packet = new FirebirdExecuteStatementPacket(payload, FirebirdProtocolVersion.PROTOCOL_VERSION13);
        assertThat(packet.getParameterTypes(), is(Collections.emptyList()));
        assertThat(packet.getParameterValues(), is(Collections.emptyList()));
    }
    
    @Test
    void assertExecuteStatementPacketWithOutputMetadata() {
        ByteBuf blr = Unpooled.buffer().writeZero(4).writeShortLE(4).writeByte(BlrConstants.blr_varying).writeShortLE(300).writeZero(2).writeByte(BlrConstants.blr_text2).writeShortLE(4)
                .writeShortLE(4).writeZero(2).writeByte(BlrConstants.blr_end);
        when(payload.readInt4()).thenReturn(FirebirdCommandPacketType.EXECUTE2.getValue(), 1, 2, 0, 0, 9);
        when(payload.readBuffer()).thenReturn(byteBuf, blr);
        try {
            FirebirdExecuteStatementPacket actual = new FirebirdExecuteStatementPacket(payload, FirebirdProtocolVersion.PROTOCOL_VERSION13);
            assertNotNull(actual.getOutputMetadata());
            assertThat(actual.getOutputMetadata().getLength(), is(19));
            assertThat(actual.getOutputMetadata().getColumnTypes(), is(Arrays.asList(FirebirdBinaryColumnType.LEGACY_VARYING, FirebirdBinaryColumnType.TEXT)));
            assertThat(actual.getOutputMetadata().getColumnCharsets(), is(Arrays.asList(0, 4)));
            assertThat(actual.getOutputMetadata().getColumnLengths(), is(Arrays.asList(300, 4)));
            assertThat(actual.getReturnColumns(), is(Arrays.asList(FirebirdBinaryColumnType.LEGACY_VARYING, FirebirdBinaryColumnType.TEXT)));
            assertThat(actual.getOutputMessageNumber(), is(9));
            assertTrue(actual.getParameterTypes().isEmpty());
            assertTrue(actual.getParameterValues().isEmpty());
        } finally {
            blr.release();
        }
    }
    
    @Test
    void assertExecuteStatementPacketWithEmptyOutputBLR() {
        when(payload.readInt4()).thenReturn(FirebirdCommandPacketType.EXECUTE2.getValue(), 1, 2, 0, 0, 9);
        when(payload.readBuffer()).thenReturn(byteBuf);
        when(payload.readInt4Unsigned()).thenReturn(30L, 1L, 1024L);
        FirebirdExecuteStatementPacket actual = new FirebirdExecuteStatementPacket(payload, FirebirdProtocolVersion.PROTOCOL_VERSION19);
        assertNotNull(actual.getOutputMetadata());
        assertThat(actual.getOutputMetadata().getLength(), is(0));
        assertTrue(actual.getOutputMetadata().getColumnTypes().isEmpty());
        assertTrue(actual.getOutputMetadata().getColumnCharsets().isEmpty());
        assertTrue(actual.getOutputMetadata().getColumnLengths().isEmpty());
        assertTrue(actual.getReturnColumns().isEmpty());
        assertThat(actual.getOutputMessageNumber(), is(9));
        assertThat(actual.getStatementTimeout(), is(30L));
        assertThat(actual.getCursorFlags(), is(1L));
        assertThat(actual.getMaxBlobSize(), is(1024L));
    }
    
    @Test
    void assertExecuteStatementPacketForStoredProcedure() {
        when(payload.readInt1()).thenReturn(0);
        when(payload.readInt4()).thenReturn(FirebirdCommandPacketType.EXECUTE2.getValue(), 1, 2, 0, 1, 123, 9);
        ByteBuf returnBlr = mock(ByteBuf.class);
        when(payload.readBuffer()).thenReturn(byteBuf, returnBlr);
        when(byteBuf.isReadable()).thenReturn(true);
        when(byteBuf.readUnsignedByte()).thenReturn((short) 5, (short) 0, (short) BlrConstants.blr_long, (short) BlrConstants.blr_end);
        when(returnBlr.isReadable()).thenReturn(true);
        when(returnBlr.duplicate()).thenReturn(returnBlr);
        when(returnBlr.readUnsignedByte()).thenReturn((short) 5, (short) 0, (short) BlrConstants.blr_long, (short) BlrConstants.blr_end);
        when(payload.readInt4Unsigned()).thenReturn(30L, 1L, 1024L);
        FirebirdExecuteStatementPacket packet = new FirebirdExecuteStatementPacket(payload, FirebirdProtocolVersion.PROTOCOL_VERSION19);
        assertThat(packet.getReturnColumns(), is(Collections.singletonList(FirebirdBinaryColumnType.LONG)));
        assertThat(packet.getOutputMessageNumber(), is(9));
        assertThat(packet.getParameterValues(), is(Collections.singletonList(123)));
        assertThat(packet.getStatementTimeout(), is(30L));
        assertThat(packet.getCursorFlags(), is(1L));
        assertThat(packet.getMaxBlobSize(), is(1024L));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("assertIsStoredProcedureArguments")
    void assertIsStoredProcedure(final String name, final FirebirdCommandPacketType commandPacketType, final boolean expectedStoredProcedure) {
        when(payload.readInt4()).thenReturn(commandPacketType.getValue(), 1, 2, 0, 0);
        when(payload.readBuffer()).thenReturn(byteBuf);
        FirebirdExecuteStatementPacket packet = new FirebirdExecuteStatementPacket(payload, FirebirdProtocolVersion.PROTOCOL_VERSION13);
        assertThat(packet.isStoredProcedure(), is(expectedStoredProcedure));
    }
    
    @Test
    void assertWrite() {
        when(payload.readBuffer()).thenReturn(byteBuf);
        when(payload.readInt4()).thenReturn(FirebirdCommandPacketType.EXECUTE.getValue(), 1, 2, 0, 0);
        FirebirdExecuteStatementPacket packet = new FirebirdExecuteStatementPacket(payload, FirebirdProtocolVersion.PROTOCOL_VERSION13);
        FirebirdPacketPayload writePayload = mock(FirebirdPacketPayload.class);
        packet.write((PacketPayload) writePayload);
        verifyNoInteractions(writePayload);
    }
    
    @Test
    void assertGetLength() {
        when(payload.getByteBuf()).thenReturn(byteBuf);
        when(payload.readInt4()).thenReturn(FirebirdCommandPacketType.EXECUTE.getValue(), 1, 2, 0, 1, 123);
        when(payload.readInt1()).thenReturn(0);
        when(payload.readBuffer()).thenReturn(byteBuf);
        when(byteBuf.isReadable()).thenReturn(true);
        when(byteBuf.readUnsignedByte()).thenReturn((short) 5, (short) 0, (short) BlrConstants.blr_long, (short) BlrConstants.blr_end);
        when(byteBuf.readerIndex()).thenReturn(42);
        assertThat(FirebirdExecuteStatementPacket.getLength(payload, FirebirdProtocolVersion.PROTOCOL_VERSION13), is(42));
        verify(byteBuf).resetReaderIndex();
    }
    
    private static Stream<Arguments> assertExecuteStatementPacketArguments() {
        return Stream.of(
                Arguments.of("skip_count_4", (short) BlrConstants.blr_varying2, FirebirdBinaryColumnType.VARYING, null),
                Arguments.of("skip_count_2", (short) BlrConstants.blr_text, FirebirdBinaryColumnType.LEGACY_TEXT, null),
                Arguments.of("skip_count_1", (short) BlrConstants.blr_long, FirebirdBinaryColumnType.LONG, 123),
                Arguments.of("skip_count_0", (short) BlrConstants.blr_bool, FirebirdBinaryColumnType.BOOLEAN, true),
                Arguments.of("blob_parameter", (short) BlrConstants.blr_quad, FirebirdBinaryColumnType.BLOB, 123L));
    }
    
    private static Stream<Arguments> assertIsStoredProcedureArguments() {
        return Stream.of(
                Arguments.of("execute", FirebirdCommandPacketType.EXECUTE, false),
                Arguments.of("execute2", FirebirdCommandPacketType.EXECUTE2, true),
                Arguments.of("fetch", FirebirdCommandPacketType.FETCH, false));
    }
}
