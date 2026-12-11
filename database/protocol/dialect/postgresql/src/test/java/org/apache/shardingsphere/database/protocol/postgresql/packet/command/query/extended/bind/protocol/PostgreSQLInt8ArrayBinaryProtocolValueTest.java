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

package org.apache.shardingsphere.database.protocol.postgresql.packet.command.query.extended.bind.protocol;

import io.netty.buffer.ByteBuf;
import org.apache.shardingsphere.database.protocol.postgresql.packet.ByteBufTestUtils;
import org.apache.shardingsphere.database.protocol.postgresql.packet.command.query.extended.PostgreSQLBinaryColumnType;
import org.apache.shardingsphere.database.protocol.postgresql.payload.PostgreSQLPacketPayload;
import org.apache.shardingsphere.infra.exception.external.sql.type.wrapper.SQLWrapperException;
import org.apache.shardingsphere.infra.exception.generic.UnsupportedSQLOperationException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.sql.Array;
import java.sql.SQLException;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PostgreSQLInt8ArrayBinaryProtocolValueTest {
    
    @Test
    void assertGetColumnLengthWithPrimitiveLongArray() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThat(new PostgreSQLInt8ArrayBinaryProtocolValue().getColumnLength(payload, new long[]{11L, 12L}), is(44));
    }
    
    @Test
    void assertGetColumnLengthWithEmptyLongArray() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThat(new PostgreSQLInt8ArrayBinaryProtocolValue().getColumnLength(payload, new long[0]), is(20));
    }
    
    @Test
    void assertGetColumnLengthWithBoxedLongArrayAndNull() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThat(new PostgreSQLInt8ArrayBinaryProtocolValue().getColumnLength(payload, new Long[]{11L, null, -12L}), is(48));
    }
    
    @Test
    void assertGetColumnLengthWithSQLArray() throws SQLException {
        Array sqlArray = mock(Array.class);
        when(sqlArray.getArray()).thenReturn(new long[]{1L, 2L});
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThat(new PostgreSQLInt8ArrayBinaryProtocolValue().getColumnLength(payload, sqlArray), is(44));
    }
    
    @Test
    void assertGetColumnLengthWhenSQLArrayThrowsSQLException() throws SQLException {
        Array sqlArray = mock(Array.class);
        when(sqlArray.getArray()).thenThrow(new SQLException("array error"));
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(SQLWrapperException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().getColumnLength(payload, sqlArray));
    }
    
    @Test
    void assertGetColumnLengthWithUnsupportedType() throws SQLException {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        Array nullSQLArray = mock(Array.class);
        when(nullSQLArray.getArray()).thenReturn(null);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().getColumnLength(payload, "val"));
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().getColumnLength(payload, null));
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().getColumnLength(payload, nullSQLArray));
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().getColumnLength(payload, new Long[][]{{1L}}));
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().getColumnLength(payload, new Object[]{11L, "invalid"}));
    }
    
    @Test
    void assertRead() {
        String parameterValue = "{\"11\",\"12\"}";
        int expectedLength = 4 + parameterValue.length();
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(expectedLength);
        byteBuf.writeInt(parameterValue.length());
        byteBuf.writeCharSequence(parameterValue, StandardCharsets.ISO_8859_1);
        byteBuf.readInt();
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        Object actual = new PostgreSQLInt8ArrayBinaryProtocolValue().read(payload, parameterValue.length());
        assertThat(actual, is(new long[]{11L, 12L}));
        assertThat(byteBuf.readerIndex(), is(expectedLength));
    }
    
    @Test
    void assertWriteWithPrimitiveLongArray() {
        long[] values = {Long.MIN_VALUE, 0L, Long.MAX_VALUE};
        PostgreSQLInt8ArrayBinaryProtocolValue protocolValue = new PostgreSQLInt8ArrayBinaryProtocolValue();
        int expectedLength = protocolValue.getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), values);
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(expectedLength);
        protocolValue.write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), values);
        assertHeader(byteBuf, 0, 3);
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readLong(), is(Long.MIN_VALUE));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readLong(), is(0L));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readLong(), is(Long.MAX_VALUE));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithEmptyLongArray() {
        long[] values = new long[0];
        PostgreSQLInt8ArrayBinaryProtocolValue protocolValue = new PostgreSQLInt8ArrayBinaryProtocolValue();
        int expectedLength = protocolValue.getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), values);
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(expectedLength);
        protocolValue.write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), values);
        assertHeader(byteBuf, 0, 0);
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithEmptyBoxedLongArray() {
        Long[] values = new Long[0];
        PostgreSQLInt8ArrayBinaryProtocolValue protocolValue = new PostgreSQLInt8ArrayBinaryProtocolValue();
        int expectedLength = protocolValue.getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), values);
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(expectedLength);
        protocolValue.write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), values);
        assertHeader(byteBuf, 0, 0);
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithBoxedLongArrayAndNull() {
        Long[] values = {11L, null, -12L};
        PostgreSQLInt8ArrayBinaryProtocolValue protocolValue = new PostgreSQLInt8ArrayBinaryProtocolValue();
        int expectedLength = protocolValue.getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), values);
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(expectedLength);
        protocolValue.write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), values);
        assertHeader(byteBuf, 1, 3);
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readLong(), is(11L));
        assertThat(byteBuf.readInt(), is(-1));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readLong(), is(-12L));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithMixedNumberArray() {
        Number[] values = {11, BigInteger.valueOf(12L), BigDecimal.valueOf(Long.MIN_VALUE)};
        PostgreSQLInt8ArrayBinaryProtocolValue protocolValue = new PostgreSQLInt8ArrayBinaryProtocolValue();
        int expectedLength = protocolValue.getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), values);
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(expectedLength);
        protocolValue.write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), values);
        assertHeader(byteBuf, 0, 3);
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readLong(), is(11L));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readLong(), is(12L));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readLong(), is(Long.MIN_VALUE));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithSQLArray() throws SQLException {
        Array sqlArray = mock(Array.class);
        when(sqlArray.getArray()).thenReturn(new Long[]{11L, null});
        PostgreSQLInt8ArrayBinaryProtocolValue protocolValue = new PostgreSQLInt8ArrayBinaryProtocolValue();
        int expectedLength = protocolValue.getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), sqlArray);
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(expectedLength);
        protocolValue.write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), sqlArray);
        assertHeader(byteBuf, 1, 2);
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readLong(), is(11L));
        assertThat(byteBuf.readInt(), is(-1));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWhenSQLArrayThrowsSQLException() throws SQLException {
        Array sqlArray = mock(Array.class);
        when(sqlArray.getArray()).thenThrow(new SQLException("array error"));
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        assertThrows(SQLWrapperException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), sqlArray));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithUnsupportedType() throws SQLException {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        Array nullSQLArray = mock(Array.class);
        when(nullSQLArray.getArray()).thenReturn(null);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().write(payload, "val"));
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().write(payload, null));
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().write(payload, nullSQLArray));
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().write(payload, new Object[]{11L, "invalid"}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithMultiDimensionalArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().write(payload, new Long[][]{{1L}, {2L}}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    private void assertHeader(final ByteBuf byteBuf, final int expectedHasNull, final int expectedLength) {
        assertThat(byteBuf.readInt(), is(1));
        assertThat(byteBuf.readInt(), is(expectedHasNull));
        assertThat(byteBuf.readInt(), is(PostgreSQLBinaryColumnType.INT8.getValue()));
        assertThat(byteBuf.readInt(), is(expectedLength));
        assertThat(byteBuf.readInt(), is(1));
    }
}
