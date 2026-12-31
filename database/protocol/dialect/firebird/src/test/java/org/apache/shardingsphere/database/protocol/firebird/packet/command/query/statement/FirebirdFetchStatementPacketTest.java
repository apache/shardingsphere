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

package org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.FirebirdBinaryColumnType;
import org.apache.shardingsphere.database.protocol.firebird.payload.FirebirdPacketPayload;
import org.apache.shardingsphere.database.protocol.payload.PacketPayload;
import org.firebirdsql.gds.BlrConstants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FirebirdFetchStatementPacketTest {
    
    @Mock
    private FirebirdPacketPayload payload;
    
    @Mock
    private ByteBuf byteBuf;
    
    @BeforeEach
    void setUp() {
        lenient().when(byteBuf.duplicate()).thenReturn(byteBuf);
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("assertFetchStatementPacketArguments")
    void assertFetchStatementPacket(final String name, final short blrType, final FirebirdBinaryColumnType expectedParameterType) {
        when(payload.readObjectHandle()).thenReturn(3);
        when(payload.readInt4()).thenReturn(7, 10);
        when(payload.readBuffer()).thenReturn(byteBuf);
        when(byteBuf.isReadable()).thenReturn(true);
        when(byteBuf.readUnsignedByte()).thenReturn((short) 2, (short) 0, blrType, (short) BlrConstants.blr_end);
        FirebirdFetchStatementPacket packet = new FirebirdFetchStatementPacket(payload);
        verify(payload).skipReserved(4);
        assertThat(packet.getStatementId(), is(3));
        assertThat(packet.getMessage(), is(7));
        assertThat(packet.getFetchSize(), is(10));
        assertThat(packet.getParameterTypes().size(), is(1));
        assertThat(packet.getParameterTypes().get(0), is(expectedParameterType));
    }
    
    @Test
    void assertFetchStatementPacketWithOutputMetadata() {
        ByteBuf blr = Unpooled.buffer().writeZero(4).writeShortLE(4).writeByte(BlrConstants.blr_text2).writeShortLE(4).writeShortLE(300).writeZero(2).writeByte(BlrConstants.blr_long).writeZero(3)
                .writeByte(BlrConstants.blr_end);
        when(payload.readObjectHandle()).thenReturn(3);
        when(payload.readInt4()).thenReturn(7, 10);
        when(payload.readBuffer()).thenReturn(blr);
        try {
            FirebirdFetchStatementPacket actual = new FirebirdFetchStatementPacket(payload);
            assertNotNull(actual.getOutputMetadata());
            assertThat(actual.getOutputMetadata().getLength(), is(18));
            assertThat(actual.getOutputMetadata().getColumnTypes(), is(Arrays.asList(FirebirdBinaryColumnType.TEXT, FirebirdBinaryColumnType.LONG)));
            assertThat(actual.getOutputMetadata().getColumnCharsets(), is(Arrays.asList(4, 0)));
            assertThat(actual.getOutputMetadata().getColumnLengths(), is(Arrays.asList(300, 0)));
            assertThat(actual.getParameterTypes(), is(Arrays.asList(FirebirdBinaryColumnType.TEXT, FirebirdBinaryColumnType.LONG)));
            assertThat(actual.getStatementId(), is(3));
            assertThat(actual.getMessage(), is(7));
            assertThat(actual.getFetchSize(), is(10));
        } finally {
            blr.release();
        }
    }
    
    @Test
    void assertFetchStatementPacketWhenBLRIsNotReadable() {
        when(payload.readObjectHandle()).thenReturn(3);
        when(payload.readInt4()).thenReturn(7, 10);
        when(payload.readBuffer()).thenReturn(byteBuf);
        FirebirdFetchStatementPacket packet = new FirebirdFetchStatementPacket(payload);
        verify(payload).skipReserved(4);
        assertThat(packet.getStatementId(), is(3));
        assertThat(packet.getMessage(), is(7));
        assertThat(packet.getFetchSize(), is(10));
        assertTrue(packet.getParameterTypes().isEmpty());
        assertNotNull(packet.getOutputMetadata());
        assertThat(packet.getOutputMetadata().getLength(), is(0));
        assertTrue(packet.getOutputMetadata().getColumnTypes().isEmpty());
        assertTrue(packet.getOutputMetadata().getColumnCharsets().isEmpty());
        assertTrue(packet.getOutputMetadata().getColumnLengths().isEmpty());
    }
    
    @Test
    void assertGetLength() {
        when(payload.getBufferLength(8)).thenReturn(20);
        assertThat(FirebirdFetchStatementPacket.getLength(payload), is(36));
        verify(payload).getBufferLength(8);
    }
    
    @Test
    void assertWrite() {
        when(payload.readInt4()).thenReturn(7, 10);
        when(payload.readBuffer()).thenReturn(byteBuf);
        FirebirdFetchStatementPacket packet = new FirebirdFetchStatementPacket(payload);
        FirebirdPacketPayload writePayload = mock(FirebirdPacketPayload.class);
        packet.write((PacketPayload) writePayload);
        verifyNoInteractions(writePayload);
    }
    
    private static Stream<Arguments> assertFetchStatementPacketArguments() {
        return Stream.of(
                Arguments.of("skip_count_4", (short) BlrConstants.blr_varying2, FirebirdBinaryColumnType.VARYING),
                Arguments.of("skip_count_2", (short) BlrConstants.blr_text, FirebirdBinaryColumnType.LEGACY_TEXT),
                Arguments.of("skip_count_1", (short) BlrConstants.blr_long, FirebirdBinaryColumnType.LONG),
                Arguments.of("skip_count_0", (short) BlrConstants.blr_double, FirebirdBinaryColumnType.DOUBLE));
    }
}
