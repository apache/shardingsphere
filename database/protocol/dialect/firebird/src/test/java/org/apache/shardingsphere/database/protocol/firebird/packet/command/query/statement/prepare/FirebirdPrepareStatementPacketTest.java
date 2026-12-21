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

package org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.prepare;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdCommandPacketType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.info.type.sql.FirebirdSQLInfoPacketType;
import org.apache.shardingsphere.database.protocol.firebird.payload.FirebirdPacketPayload;
import org.apache.shardingsphere.database.protocol.payload.PacketPayload;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CoderResult;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FirebirdPrepareStatementPacketTest {
    
    @Mock
    private FirebirdPacketPayload payload;
    
    @Mock
    private ByteBuf byteBuf;
    
    @Test
    void assertConstructor() {
        FirebirdPrepareStatementPacket packet = createPacket(2, Arrays.asList(FirebirdSQLInfoPacketType.STMT_TYPE, FirebirdSQLInfoPacketType.DESCRIBE_VARS));
        verify(payload).skipReserved(4);
        assertThat(packet.getTransactionId(), is(1));
        assertThat(packet.getStatementId(), is(2));
        assertThat(packet.getSqlDialect(), is(3));
        assertThat(packet.getInfoItems(), is(Arrays.asList(FirebirdSQLInfoPacketType.STMT_TYPE, FirebirdSQLInfoPacketType.DESCRIBE_VARS)));
        assertThat(packet.getMaxLength(), is(10));
    }
    
    @Test
    void assertIsValidStatementHandle() {
        assertTrue(createPacket(2, Collections.emptyList()).isValidStatementHandle());
    }
    
    @Test
    void assertIsValidStatementHandleWhenInvalid() {
        assertFalse(createPacket(0xFFFF, Collections.emptyList()).isValidStatementHandle());
    }
    
    @Test
    void assertNextItem() {
        assertTrue(createPacket(2, Collections.singletonList(FirebirdSQLInfoPacketType.STMT_TYPE)).nextItem());
    }
    
    @Test
    void assertNextItemWhenNoItem() {
        assertFalse(createPacket(2, Collections.emptyList()).nextItem());
    }
    
    @Test
    void assertGetCurrentItem() {
        FirebirdPrepareStatementPacket packet = createPacket(2, Collections.singletonList(FirebirdSQLInfoPacketType.STMT_TYPE));
        packet.nextItem();
        assertThat(packet.getCurrentItem(), is(FirebirdSQLInfoPacketType.STMT_TYPE));
    }
    
    @Test
    void assertGetSQL() {
        assertThat(createPacket(2, Collections.emptyList()).getSQL(), is("SELECT 1"));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("singleByteYenOverlineSQLArguments")
    void assertGetSQLWithSingleByteYenOverlineCharset(final String name, final String rawAsciiSQL, final String expectedSQL) {
        ByteBuf buffer = Unpooled.buffer();
        try {
            FirebirdPacketPayload packetPayload = new FirebirdPacketPayload(buffer, new SingleByteYenOverlineCharset());
            packetPayload.writeInt4(FirebirdCommandPacketType.PREPARE_STATEMENT.getValue());
            packetPayload.writeInt4(1);
            packetPayload.writeInt4(2);
            packetPayload.writeInt4(3);
            packetPayload.writeBuffer(rawAsciiSQL.getBytes(StandardCharsets.US_ASCII));
            packetPayload.writeBuffer(new byte[0]);
            packetPayload.writeInt4(0);
            FirebirdPrepareStatementPacket actual = new FirebirdPrepareStatementPacket(packetPayload);
            assertThat(actual.getSQL(), is(expectedSQL));
        } finally {
            buffer.release();
        }
    }
    
    private static Stream<Arguments> singleByteYenOverlineSQLArguments() {
        char yen = 0x00A5;
        char overline = 0x203E;
        return Stream.of(
                Arguments.of("ASCII SQL without yen or overline", "SELECT 1 FROM t", "SELECT 1 FROM t"),
                Arguments.of("tilde operators and backslash outside literals", "SELECT ~col, \\ FROM t WHERE a ~= 1 AND b ~< 2 AND c ~> 3",
                        "SELECT ~col, \\ FROM t WHERE a ~= 1 AND b ~< 2 AND c ~> 3"),
                Arguments.of("single-quoted string with doubled quote and trailing literal", "SELECT 'foo''\\~''bar' FROM t WHERE a ~= '\\'",
                        "SELECT 'foo''" + yen + overline + "''bar' FROM t WHERE a ~= '" + yen + "'"),
                Arguments.of("Q-string with tilde and backslash delimiters", "Q'~foo\\~bar~' || q'\\foo~\\bar\\' || fooQ'~\\~' || _Q'~\\~' || $Q'~\\~'",
                        "Q'~foo" + yen + overline + "bar~' || q'\\foo" + overline + yen + "bar\\' || fooQ'" + overline + yen + overline + "' || _Q'" + overline + yen + overline + "' || $Q'"
                                + overline + yen + overline + "'"),
                Arguments.of("paired bracket Q-strings preserving literal body", "SELECT Q'[a'\\~]', Q'(b'\\~)', Q'{c'\\~}', Q'<d'\\~>' FROM t WHERE a ~= 1",
                        "SELECT Q'[a'" + yen + overline + "]', Q'(b'" + yen + overline + ")', Q'{c'" + yen + overline + "}', Q'<d'" + yen + overline + ">' FROM t WHERE a ~= 1"),
                Arguments.of("double-quoted identifier with doubled quote", "SELECT \"col\"\"\\~\" FROM t WHERE a ~= 1", "SELECT \"col\"\"" + yen + overline + "\" FROM t WHERE a ~= 1"),
                Arguments.of("line and block comments with quotes inside", "-- don't break ~\r\n-- second ~\nSELECT /* don't break \\~ */ '\\~' FROM t -- trailing ~",
                        "-- don't break ~\r\n-- second ~\nSELECT /* don't break \\~ */ '" + yen + overline + "' FROM t -- trailing ~"),
                Arguments.of("unmatched Q prefix falls back to regular literal", "SELECT Q'z1' || Q'z2' || '\\' FROM t WHERE a ~= 1 || Q'a'",
                        "SELECT Q'z1' || Q'z2' || '" + yen + "' FROM t WHERE a ~= 1 || Q'a'"),
                Arguments.of("unterminated block comment and literal do not fail", "SELECT '\\~' /* unclosed ~\nSELECT '\\~", "SELECT '" + yen + overline + "' /* unclosed ~\nSELECT '\\~"),
                Arguments.of("unterminated quoted literal preserves body", "SELECT '\\~", "SELECT '" + yen + overline));
    }
    
    @Test
    void assertGetSQLWithHintAndSingleByteYenOverlineCharset() {
        ByteBuf buffer = Unpooled.buffer();
        try {
            FirebirdPacketPayload packetPayload = new FirebirdPacketPayload(buffer, new SingleByteYenOverlineCharset());
            packetPayload.writeInt4(FirebirdCommandPacketType.PREPARE_STATEMENT.getValue());
            packetPayload.writeInt4(1);
            packetPayload.writeInt4(2);
            packetPayload.writeInt4(3);
            packetPayload.writeBuffer("/* SHARDINGSPHERE_HINT: DATA_SOURCE_NAME=ds_0 */ SELECT '\\~' FROM t WHERE a ~= 1".getBytes(StandardCharsets.US_ASCII));
            packetPayload.writeBuffer(new byte[0]);
            packetPayload.writeInt4(0);
            FirebirdPrepareStatementPacket actual = new FirebirdPrepareStatementPacket(packetPayload);
            assertThat(actual.getHintValueContext().getDataSourceName(), is("ds_0"));
            assertThat(actual.getSQL(), is("SELECT '" + (char) 0x00A5 + (char) 0x203E + "' FROM t WHERE a ~= 1"));
        } finally {
            buffer.release();
        }
    }
    
    @Test
    void assertGetSQLWithUTF8PreservesYenAndOverline() {
        ByteBuf buffer = Unpooled.buffer();
        try {
            String expectedSQL = "SELECT " + (char) 0x00A5 + ", " + (char) 0x203E + " FROM t";
            FirebirdPacketPayload packetPayload = new FirebirdPacketPayload(buffer, StandardCharsets.UTF_8);
            packetPayload.writeInt4(FirebirdCommandPacketType.PREPARE_STATEMENT.getValue());
            packetPayload.writeInt4(1);
            packetPayload.writeInt4(2);
            packetPayload.writeInt4(3);
            packetPayload.writeBuffer(expectedSQL.getBytes(StandardCharsets.UTF_8));
            packetPayload.writeBuffer(new byte[0]);
            packetPayload.writeInt4(0);
            FirebirdPrepareStatementPacket actual = new FirebirdPrepareStatementPacket(packetPayload);
            assertThat(actual.getSQL(), is(expectedSQL));
        } finally {
            buffer.release();
        }
    }
    
    @Test
    void assertWrite() {
        FirebirdPacketPayload writePayload = mock(FirebirdPacketPayload.class);
        createPacket(2, Collections.emptyList()).write((PacketPayload) writePayload);
        verifyNoInteractions(writePayload);
    }
    
    @Test
    void assertGetLength() {
        when(payload.getBufferLength(16)).thenReturn(12);
        when(payload.getBufferLength(28)).thenReturn(8);
        assertThat(FirebirdPrepareStatementPacket.getLength(payload), is(40));
        verify(payload).getBufferLength(16);
        verify(payload).getBufferLength(28);
    }
    
    private FirebirdPrepareStatementPacket createPacket(final int statementId, final List<FirebirdSQLInfoPacketType> infoItems) {
        when(payload.readInt4()).thenReturn(1, statementId, 3, 10);
        when(payload.readString()).thenReturn("SELECT 1");
        when(payload.readBuffer()).thenReturn(byteBuf);
        int[] idx = new int[1];
        when(byteBuf.isReadable()).thenAnswer(invocation -> idx[0] < infoItems.size());
        if (!infoItems.isEmpty()) {
            when(byteBuf.readByte()).thenAnswer(invocation -> (byte) infoItems.get(idx[0]++).getCode());
        }
        return new FirebirdPrepareStatementPacket(payload);
    }
    
    private static final class SingleByteYenOverlineCharset extends Charset {
        
        private SingleByteYenOverlineCharset() {
            super("X-TEST-YEN-OVERLINE", new String[0]);
        }
        
        @Override
        public boolean contains(final Charset cs) {
            return equals(cs);
        }
        
        @Override
        public CharsetDecoder newDecoder() {
            return new CharsetDecoder(this, 1F, 1F) {
                
                @Override
                protected CoderResult decodeLoop(final ByteBuffer in, final CharBuffer out) {
                    while (in.hasRemaining()) {
                        if (!out.hasRemaining()) {
                            return CoderResult.OVERFLOW;
                        }
                        int current = in.get() & 0xFF;
                        if (0x5C == current) {
                            out.put((char) 0x00A5);
                        } else if (0x7E == current) {
                            out.put((char) 0x203E);
                        } else {
                            out.put((char) current);
                        }
                    }
                    return CoderResult.UNDERFLOW;
                }
            };
        }
        
        @Override
        public CharsetEncoder newEncoder() {
            return StandardCharsets.ISO_8859_1.newEncoder();
        }
    }
}
