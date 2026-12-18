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
import org.firebirdsql.gds.BlrConstants;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FirebirdBlrRowMetadataTest {
    
    @Test
    void assertParseBLRWhenEmpty() {
        FirebirdBlrRowMetadata actual = FirebirdBlrRowMetadata.parseBLR(Unpooled.EMPTY_BUFFER);
        assertThat(actual.getLength(), is(0));
        assertTrue(actual.getColumnTypes().isEmpty());
        assertTrue(actual.getColumnCharsets().isEmpty());
        assertTrue(actual.getColumnLengths().isEmpty());
    }
    
    @Test
    void assertParseBLRWithMultipleTypes() {
        FirebirdBlrRowMetadata actual = FirebirdBlrRowMetadata.parseBLR(createBlr());
        assertThat(actual.getLength(), is(21));
        assertThat(actual.getColumnTypes(), is(Arrays.asList(FirebirdBinaryColumnType.LONG, FirebirdBinaryColumnType.VARYING, FirebirdBinaryColumnType.DOUBLE)));
        assertThat(actual.getScale(0), is(0));
    }
    
    @Test
    void assertParseBLRWithSignedScales() {
        ByteBuf blr = Unpooled.buffer().writeZero(4).writeShortLE(8);
        blr.writeByte(BlrConstants.blr_short).writeByte(-2).writeZero(2);
        blr.writeByte(BlrConstants.blr_quad).writeByte(1).writeZero(2);
        blr.writeByte(BlrConstants.blr_text).writeShortLE(10).writeZero(2);
        blr.writeByte(BlrConstants.blr_int128).writeByte(-20).writeZero(2);
        FirebirdBlrRowMetadata actual = FirebirdBlrRowMetadata.parseBLR(blr.writeByte(BlrConstants.blr_end));
        assertThat(actual.getScale(0), is(-2));
        assertThat(actual.getScale(1), is(0));
        assertThat(actual.getScale(2), is(0));
        assertThat(actual.getScale(3), is(-20));
    }
    
    @Test
    void assertParseStringLengths() {
        ByteBuf blr = Unpooled.buffer().writeByte(BlrConstants.blr_version5).writeByte(BlrConstants.blr_begin).writeByte(BlrConstants.blr_message).writeByte(0).writeShortLE(4)
                .writeByte(BlrConstants.blr_varying2).writeShortLE(4).writeShortLE(1025).writeByte(BlrConstants.blr_short).writeByte(0).writeByte(BlrConstants.blr_text).writeShortLE(513)
                .writeByte(BlrConstants.blr_short).writeByte(0).writeByte(BlrConstants.blr_end).writeByte(BlrConstants.blr_eoc);
        try {
            FirebirdBlrRowMetadata actual = FirebirdBlrRowMetadata.parseBLR(blr);
            assertThat(actual.getColumnTypes(), is(Arrays.asList(FirebirdBinaryColumnType.VARYING, FirebirdBinaryColumnType.LEGACY_TEXT)));
            assertThat(actual.getColumnLengths(), is(Arrays.asList(1025, 513)));
        } finally {
            blr.release();
        }
    }
    
    @Test
    void assertParseBLRWithTextCharsetsAndLengths() {
        ByteBuf blr = Unpooled.buffer().writeZero(4).writeByte(8).writeByte(0).writeByte(BlrConstants.blr_text2).writeShortLE(1).writeShortLE(4).writeZero(2).writeByte(BlrConstants.blr_varying2)
                .writeShortLE(4).writeShortLE(300).writeZero(2).writeByte(BlrConstants.blr_varying).writeShortLE(65535).writeZero(2).writeByte(BlrConstants.blr_long).writeZero(3)
                .writeByte(BlrConstants.blr_end);
        FirebirdBlrRowMetadata actual = FirebirdBlrRowMetadata.parseBLR(blr);
        assertThat(actual.getColumnTypes(), is(Arrays.asList(FirebirdBinaryColumnType.TEXT, FirebirdBinaryColumnType.VARYING, FirebirdBinaryColumnType.LEGACY_VARYING, FirebirdBinaryColumnType.LONG)));
        assertThat(actual.getColumnCharsets(), is(Arrays.asList(1, 4, 0, 0)));
        assertThat(actual.getColumnLengths(), is(Arrays.asList(4, 300, 65535, 0)));
    }
    
    @Test
    void assertParseBLRKeepsReaderIndex() {
        ByteBuf blr = Unpooled.buffer().writeByte(99);
        blr.writeBytes(createBlr());
        blr.readerIndex(1);
        FirebirdBlrRowMetadata actual = FirebirdBlrRowMetadata.parseBLR(blr);
        assertThat(actual.getLength(), is(21));
        assertThat(blr.readerIndex(), is(1));
        assertThat(blr.writerIndex(), is(22));
        assertThat(blr.refCnt(), is(1));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("assertParseBLRWhenTruncatedArguments")
    void assertParseBLRWhenTruncated(final String name, final byte[] bytes) {
        ByteBuf blr = Unpooled.wrappedBuffer(bytes);
        try {
            assertThrows(IndexOutOfBoundsException.class, () -> FirebirdBlrRowMetadata.parseBLR(blr));
            assertThat(blr.readerIndex(), is(0));
            assertThat(blr.writerIndex(), is(bytes.length));
            assertThat(blr.refCnt(), is(1));
        } finally {
            blr.release();
        }
    }
    
    private static Stream<Arguments> assertParseBLRWhenTruncatedArguments() {
        return Stream.of(
                Arguments.of("header", new byte[4]),
                Arguments.of("text2_length", new byte[]{0, 0, 0, 0, 2, 0, BlrConstants.blr_text2, 4, 0, 1}),
                Arguments.of("varying2_length", new byte[]{0, 0, 0, 0, 2, 0, BlrConstants.blr_varying2, 4, 0, 1}),
                Arguments.of("text_length", new byte[]{0, 0, 0, 0, 2, 0, BlrConstants.blr_text, 1}),
                Arguments.of("varying_length", new byte[]{0, 0, 0, 0, 2, 0, BlrConstants.blr_varying, 1}));
    }
    
    private ByteBuf createBlr() {
        return Unpooled.buffer()
                .writeZero(4)
                .writeByte(6)
                .writeByte(0)
                .writeByte(BlrConstants.blr_long)
                .writeZero(3)
                .writeByte(BlrConstants.blr_varying2)
                .writeZero(6)
                .writeByte(BlrConstants.blr_double)
                .writeZero(2)
                .writeByte(BlrConstants.blr_end);
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("readParameterValueArguments")
    void assertReadParameterValue(final String name, final FirebirdBinaryColumnType type, final int scale, final ByteBuf bytes, final Object expected) {
        FirebirdPacketPayload payload = new FirebirdPacketPayload(bytes, StandardCharsets.UTF_8);
        assertThat(FirebirdBlrRowMetadata.readParameterValue(payload, type, scale), is(expected));
    }
    
    private static Stream<Arguments> readParameterValueArguments() {
        return Stream.of(
                Arguments.of("short", FirebirdBinaryColumnType.SHORT, -2, Unpooled.buffer().writeInt(1234), new BigDecimal("12.34")),
                Arguments.of("long", FirebirdBinaryColumnType.LONG, -3, Unpooled.buffer().writeInt(-1230), new BigDecimal("-1.230")),
                Arguments.of("int64", FirebirdBinaryColumnType.INT64, -4, Unpooled.buffer().writeLong(999999999999999999L), new BigDecimal("99999999999999.9999")),
                Arguments.of("int128", FirebirdBinaryColumnType.INT128, -4, Unpooled.buffer().writeLong(-1L).writeLong(0L), new BigDecimal("-1844674407370955.1616")),
                Arguments.of("unscaled integer", FirebirdBinaryColumnType.INT64, 0, Unpooled.buffer().writeLong(1234L), 1234L),
                Arguments.of("varying with character set", FirebirdBinaryColumnType.VARYING, 4, Unpooled.buffer().writeInt(3).writeBytes(new byte[]{'f', 'o', 'o', 0}), "foo"));
    }
}
