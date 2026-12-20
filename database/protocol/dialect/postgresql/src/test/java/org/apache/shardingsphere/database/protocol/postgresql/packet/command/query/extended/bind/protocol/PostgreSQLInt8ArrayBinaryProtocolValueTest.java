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
import org.postgresql.core.BaseConnection;
import org.postgresql.core.Oid;
import org.postgresql.jdbc.PgArray;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.sql.Array;
import java.sql.SQLException;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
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
        assertThat(new PostgreSQLInt8ArrayBinaryProtocolValue().getColumnLength(payload, new long[0]), is(12));
    }
    
    @Test
    void assertGetColumnLengthWithEmptyBoxedLongArray() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThat(new PostgreSQLInt8ArrayBinaryProtocolValue().getColumnLength(payload, new Long[0]), is(12));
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
    void assertGetColumnLengthWithUnsupportedScalarType() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().getColumnLength(payload, "val"));
    }
    
    @Test
    void assertGetColumnLengthWithNullValue() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().getColumnLength(payload, null));
    }
    
    @Test
    void assertGetColumnLengthWithNullSQLArray() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        Array nullSQLArray = mock(Array.class);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().getColumnLength(payload, nullSQLArray));
    }
    
    @Test
    void assertGetColumnLengthWithMultiDimensionalArray() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().getColumnLength(payload, new Long[][]{{1L}}));
    }
    
    @Test
    void assertGetColumnLengthWithAllNullNestedArray() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().getColumnLength(payload, new Long[][]{null, null}));
    }
    
    @Test
    void assertGetColumnLengthWithEmptyNestedArray() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().getColumnLength(payload, new Long[0][]));
    }
    
    @Test
    void assertGetColumnLengthWithInvalidElement() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().getColumnLength(payload, new Object[]{11L, "invalid"}));
    }
    
    @Test
    void assertGetColumnLengthWithOverflowBigIntegerElement() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().getColumnLength(payload, new Number[]{new BigInteger("9223372036854775808")}));
    }
    
    @Test
    void assertGetColumnLengthWithFractionalNumberElement() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().getColumnLength(payload, new Number[]{1.5D}));
    }
    
    @Test
    void assertGetColumnLengthWithBinaryZeroDimensionsPgArray() throws SQLException {
        ByteBuf sourceBuf = ByteBufTestUtils.createByteBuf(12);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(Oid.INT8);
        byte[] binaryBytes = new byte[12];
        sourceBuf.readBytes(binaryBytes);
        PgArray pgArray = new PgArray(mock(BaseConnection.class, RETURNS_DEEP_STUBS), Oid.INT8_ARRAY, binaryBytes);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThat(new PostgreSQLInt8ArrayBinaryProtocolValue().getColumnLength(payload, pgArray), is(12));
    }
    
    @Test
    void assertGetColumnLengthWithBinaryMultiDimensionalPgArray() throws SQLException {
        ByteBuf sourceBuf = ByteBufTestUtils.createByteBuf(28);
        sourceBuf.writeInt(2);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(Oid.INT8);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(1);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(1);
        byte[] binaryBytes = new byte[28];
        sourceBuf.readBytes(binaryBytes);
        PgArray pgArray = new PgArray(mock(BaseConnection.class, RETURNS_DEEP_STUBS), Oid.INT8_ARRAY, binaryBytes);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().getColumnLength(payload, pgArray));
    }
    
    @Test
    void assertGetColumnLengthWithInvalidTextBoundsPgArray() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.INT8_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT8_ARRAY)).thenReturn(Oid.INT8);
        PgArray pgArray = new PgArray(connection, Oid.INT8_ARRAY, "[bad]={11,12}");
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().getColumnLength(payload, pgArray));
    }
    
    @Test
    void assertGetColumnLengthWithMismatchedTextBoundsPgArray() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.INT8_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT8_ARRAY)).thenReturn(Oid.INT8);
        PgArray pgArray = new PgArray(connection, Oid.INT8_ARRAY, "[0:5]={11,12}");
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().getColumnLength(payload, pgArray));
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
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(56);
        new PostgreSQLInt8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new long[]{Long.MIN_VALUE, 0L, Long.MAX_VALUE});
        assertHeader(byteBuf, 0, 3, 1);
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readLong(), is(Long.MIN_VALUE));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readLong(), is(0L));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readLong(), is(Long.MAX_VALUE));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    private void assertHeader(final ByteBuf byteBuf, final int expectedHasNull, final int expectedLength, final int expectedLowerBound) {
        assertThat(byteBuf.readInt(), is(1));
        assertThat(byteBuf.readInt(), is(expectedHasNull));
        assertThat(byteBuf.readInt(), is(PostgreSQLBinaryColumnType.INT8.getValue()));
        assertThat(byteBuf.readInt(), is(expectedLength));
        assertThat(byteBuf.readInt(), is(expectedLowerBound));
    }
    
    @Test
    void assertWriteWithEmptyLongArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(12);
        new PostgreSQLInt8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new long[0]);
        assertEmptyHeader(byteBuf);
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    private void assertEmptyHeader(final ByteBuf byteBuf) {
        assertThat(byteBuf.readInt(), is(0));
        assertThat(byteBuf.readInt(), is(0));
        assertThat(byteBuf.readInt(), is(PostgreSQLBinaryColumnType.INT8.getValue()));
    }
    
    @Test
    void assertWriteWithEmptyBoxedLongArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(12);
        new PostgreSQLInt8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new Long[0]);
        assertEmptyHeader(byteBuf);
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithBoxedLongArrayAndNull() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(48);
        new PostgreSQLInt8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new Long[]{11L, null, -12L});
        assertHeader(byteBuf, 1, 3, 1);
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readLong(), is(11L));
        assertThat(byteBuf.readInt(), is(-1));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readLong(), is(-12L));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithMixedNumberArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(68);
        new PostgreSQLInt8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8),
                new Number[]{11, BigInteger.valueOf(Long.MAX_VALUE), new BigDecimal("12.00"), -9223372036854775808.0D});
        assertHeader(byteBuf, 0, 4, 1);
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readLong(), is(11L));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readLong(), is(Long.MAX_VALUE));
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
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(36);
        new PostgreSQLInt8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), sqlArray);
        assertHeader(byteBuf, 1, 2, 1);
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readLong(), is(11L));
        assertThat(byteBuf.readInt(), is(-1));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithTextPgArrayDefaultLowerBound() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.INT8_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT8_ARRAY)).thenReturn(Oid.INT8);
        PgArray pgArray = new PgArray(connection, Oid.INT8_ARRAY, "{11,12}");
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(44);
        new PostgreSQLInt8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertHeader(byteBuf, 0, 2, 1);
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readLong(), is(11L));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readLong(), is(12L));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithTextPgArrayCustomLowerBound() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.INT8_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT8_ARRAY)).thenReturn(Oid.INT8);
        PgArray pgArray = new PgArray(connection, Oid.INT8_ARRAY, "[0:1]={11,12}");
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(44);
        new PostgreSQLInt8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertHeader(byteBuf, 0, 2, 0);
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readLong(), is(11L));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readLong(), is(12L));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithTextPgArrayNegativeLowerBound() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.INT8_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT8_ARRAY)).thenReturn(Oid.INT8);
        PgArray pgArray = new PgArray(connection, Oid.INT8_ARRAY, "[-3:-1]={11,12,13}");
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(56);
        new PostgreSQLInt8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertHeader(byteBuf, 0, 3, -3);
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readLong(), is(11L));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readLong(), is(12L));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readLong(), is(13L));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithBinaryPgArrayZeroDimensions() throws SQLException {
        ByteBuf sourceBuf = ByteBufTestUtils.createByteBuf(12);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(Oid.INT8);
        byte[] binaryBytes = new byte[12];
        sourceBuf.readBytes(binaryBytes);
        PgArray pgArray = new PgArray(mock(BaseConnection.class, RETURNS_DEEP_STUBS), Oid.INT8_ARRAY, binaryBytes);
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(12);
        new PostgreSQLInt8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertEmptyHeader(byteBuf);
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithBinaryPgArrayCustomLowerBound() throws SQLException {
        ByteBuf sourceBuf = ByteBufTestUtils.createByteBuf(44);
        sourceBuf.writeInt(1);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(Oid.INT8);
        sourceBuf.writeInt(2);
        sourceBuf.writeInt(-2);
        sourceBuf.writeInt(8);
        sourceBuf.writeLong(11L);
        sourceBuf.writeInt(8);
        sourceBuf.writeLong(12L);
        byte[] binaryBytes = new byte[44];
        sourceBuf.readBytes(binaryBytes);
        PgArray pgArray = new PgArray(mock(BaseConnection.class, RETURNS_DEEP_STUBS), Oid.INT8_ARRAY, binaryBytes);
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(44);
        new PostgreSQLInt8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertHeader(byteBuf, 0, 2, -2);
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readLong(), is(11L));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readLong(), is(12L));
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
    void assertWriteWithUnsupportedScalarType() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().write(payload, "val"));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithNullValue() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().write(payload, null));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithNullSQLArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        Array nullSQLArray = mock(Array.class);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().write(payload, nullSQLArray));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithInvalidElement() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().write(payload, new Object[]{11L, "invalid"}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithOverflowBigIntegerElement() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().write(payload, new Number[]{new BigInteger("9223372036854775808")}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithUnderflowBigIntegerElement() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().write(payload, new Number[]{new BigInteger("-9223372036854775809")}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithFractionalBigDecimalElement() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().write(payload, new Number[]{new BigDecimal("1.5")}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithOverflowDoubleElement() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().write(payload, new Number[]{0x1.0p63}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithNaNDoubleElement() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().write(payload, new Number[]{Double.NaN}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithInvalidTextBoundsPgArray() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.INT8_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT8_ARRAY)).thenReturn(Oid.INT8);
        PgArray pgArray = new PgArray(connection, Oid.INT8_ARRAY, "[0:bad]={11,12}");
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().write(payload, pgArray));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithReversedTextBoundsPgArray() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.INT8_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT8_ARRAY)).thenReturn(Oid.INT8);
        PgArray pgArray = new PgArray(connection, Oid.INT8_ARRAY, "[5:2]={11,12}");
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().write(payload, pgArray));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithBinaryMultiDimensionalPgArray() throws SQLException {
        ByteBuf sourceBuf = ByteBufTestUtils.createByteBuf(28);
        sourceBuf.writeInt(2);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(Oid.INT8);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(1);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(1);
        byte[] binaryBytes = new byte[28];
        sourceBuf.readBytes(binaryBytes);
        PgArray pgArray = new PgArray(mock(BaseConnection.class, RETURNS_DEEP_STUBS), Oid.INT8_ARRAY, binaryBytes);
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().write(payload, pgArray));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithMultiDimensionalArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().write(payload, new Long[][]{{1L}, {2L}}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithAllNullNestedArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().write(payload, new Long[][]{null, null}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithEmptyNestedArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt8ArrayBinaryProtocolValue().write(payload, new Long[0][]));
        assertThat(byteBuf.readableBytes(), is(0));
    }
}
