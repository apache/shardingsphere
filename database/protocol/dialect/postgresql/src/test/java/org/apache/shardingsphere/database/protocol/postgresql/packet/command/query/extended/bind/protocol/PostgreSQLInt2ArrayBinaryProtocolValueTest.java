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

class PostgreSQLInt2ArrayBinaryProtocolValueTest {
    
    @Test
    void assertGetColumnLengthWithPrimitiveArray() {
        assertThat(new PostgreSQLInt2ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), new short[]{11, 12}), is(32));
    }
    
    @Test
    void assertGetColumnLengthWithBoxedArrayContainingNull() {
        assertThat(new PostgreSQLInt2ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), new Short[]{11, null, 12}), is(36));
    }
    
    @Test
    void assertGetColumnLengthWithEmptyArray() {
        assertThat(new PostgreSQLInt2ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), new short[0]), is(12));
    }
    
    @Test
    void assertGetColumnLengthWithEmptyBoxedArray() {
        assertThat(new PostgreSQLInt2ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), new Short[0]), is(12));
    }
    
    @Test
    void assertGetColumnLengthWithSQLArray() throws SQLException {
        Array array = mock(Array.class);
        when(array.getArray()).thenReturn(new Short[]{11, 12});
        assertThat(new PostgreSQLInt2ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), array), is(32));
    }
    
    @Test
    void assertGetColumnLengthWithSQLException() throws SQLException {
        Array array = mock(Array.class);
        when(array.getArray()).thenThrow(new SQLException("mock"));
        assertThrows(SQLWrapperException.class, () -> new PostgreSQLInt2ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), array));
    }
    
    @Test
    void assertGetColumnLengthWithUnsupportedType() {
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt2ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), "val"));
    }
    
    @Test
    void assertGetColumnLengthWithMultiDimensionalArray() {
        assertThrows(UnsupportedSQLOperationException.class,
                () -> new PostgreSQLInt2ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), new Short[][]{{11, 12}}));
    }
    
    @Test
    void assertGetColumnLengthWithTextPgArrayCustomLowerBound() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.INT2_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT2_ARRAY)).thenReturn(Oid.INT2);
        PgArray pgArray = new PgArray(connection, Oid.INT2_ARRAY, "[0:1]={11,12}");
        assertThat(new PostgreSQLInt2ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), pgArray), is(32));
    }
    
    @Test
    void assertGetColumnLengthWithBinaryPgArrayCustomLowerBound() throws SQLException {
        ByteBuf sourceBuf = ByteBufTestUtils.createByteBuf(32);
        sourceBuf.writeInt(1);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(Oid.INT2);
        sourceBuf.writeInt(2);
        sourceBuf.writeInt(-2);
        sourceBuf.writeInt(2);
        sourceBuf.writeShort(11);
        sourceBuf.writeInt(2);
        sourceBuf.writeShort(12);
        byte[] binaryBytes = new byte[32];
        sourceBuf.readBytes(binaryBytes);
        PgArray pgArray = new PgArray(mock(BaseConnection.class, RETURNS_DEEP_STUBS), Oid.INT2_ARRAY, binaryBytes);
        assertThat(new PostgreSQLInt2ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), pgArray), is(32));
    }
    
    @Test
    void assertGetColumnLengthWithBinaryZeroDimensionsPgArray() throws SQLException {
        ByteBuf sourceBuf = ByteBufTestUtils.createByteBuf(12);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(Oid.INT2);
        byte[] binaryBytes = new byte[12];
        sourceBuf.readBytes(binaryBytes);
        PgArray pgArray = new PgArray(mock(BaseConnection.class, RETURNS_DEEP_STUBS), Oid.INT2_ARRAY, binaryBytes);
        assertThat(new PostgreSQLInt2ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), pgArray), is(12));
    }
    
    @Test
    void assertGetColumnLengthWithBinaryMultiDimensionalPgArray() throws SQLException {
        ByteBuf sourceBuf = ByteBufTestUtils.createByteBuf(28);
        sourceBuf.writeInt(2);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(Oid.INT2);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(1);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(1);
        byte[] binaryBytes = new byte[28];
        sourceBuf.readBytes(binaryBytes);
        PgArray pgArray = new PgArray(mock(BaseConnection.class, RETURNS_DEEP_STUBS), Oid.INT2_ARRAY, binaryBytes);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt2ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), pgArray));
    }
    
    @Test
    void assertGetColumnLengthWithInvalidTextBoundsPgArray() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.INT2_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT2_ARRAY)).thenReturn(Oid.INT2);
        PgArray pgArray = new PgArray(connection, Oid.INT2_ARRAY, "[bad]={11,12}");
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt2ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), pgArray));
    }
    
    @Test
    void assertGetColumnLengthWithMismatchedTextBoundsPgArray() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.INT2_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT2_ARRAY)).thenReturn(Oid.INT2);
        PgArray pgArray = new PgArray(connection, Oid.INT2_ARRAY, "[0:5]={11,12}");
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt2ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), pgArray));
    }
    
    @Test
    void assertGetColumnLengthWithNestedArray() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt2ArrayBinaryProtocolValue().getColumnLength(payload, new Short[][]{{11}}));
    }
    
    @Test
    void assertGetColumnLengthWithAllNullNestedArray() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt2ArrayBinaryProtocolValue().getColumnLength(payload, new Short[][]{null, null}));
    }
    
    @Test
    void assertGetColumnLengthWithEmptyNestedArray() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt2ArrayBinaryProtocolValue().getColumnLength(payload, new Short[0][]));
    }
    
    @Test
    void assertGetColumnLengthWithOverflowLongElement() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt2ArrayBinaryProtocolValue().getColumnLength(payload, new Number[]{32768L}));
    }
    
    @Test
    void assertGetColumnLengthWithOverflowBigIntegerElement() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt2ArrayBinaryProtocolValue().getColumnLength(payload, new Number[]{new BigInteger("32768")}));
    }
    
    @Test
    void assertGetColumnLengthWithFractionalNumberElement() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt2ArrayBinaryProtocolValue().getColumnLength(payload, new Number[]{1.5D}));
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
        Object actual = new PostgreSQLInt2ArrayBinaryProtocolValue().read(payload, parameterValue.length());
        assertThat(actual, is(new short[]{11, 12}));
        assertThat(byteBuf.readerIndex(), is(expectedLength));
    }
    
    @Test
    void assertWriteWithPrimitiveArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(32);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        new PostgreSQLInt2ArrayBinaryProtocolValue().write(payload, new short[]{11, 12});
        assertThat(byteBuf.readableBytes(), is(32));
        assertThat(byteBuf.readInt(), is(1));
        assertThat(byteBuf.readInt(), is(0));
        assertThat(byteBuf.readInt(), is(PostgreSQLBinaryColumnType.INT2.getValue()));
        assertThat(byteBuf.readInt(), is(2));
        assertThat(byteBuf.readInt(), is(1));
        assertThat(byteBuf.readInt(), is(2));
        assertThat(byteBuf.readShort(), is((short) 11));
        assertThat(byteBuf.readInt(), is(2));
        assertThat(byteBuf.readShort(), is((short) 12));
    }
    
    @Test
    void assertWriteWithBoxedArrayContainingNull() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(36);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        new PostgreSQLInt2ArrayBinaryProtocolValue().write(payload, new Short[]{11, null, 12});
        assertThat(byteBuf.readableBytes(), is(36));
        assertThat(byteBuf.readInt(), is(1));
        assertThat(byteBuf.readInt(), is(1));
        assertThat(byteBuf.readInt(), is(PostgreSQLBinaryColumnType.INT2.getValue()));
        assertThat(byteBuf.readInt(), is(3));
        assertThat(byteBuf.readInt(), is(1));
        assertThat(byteBuf.readInt(), is(2));
        assertThat(byteBuf.readShort(), is((short) 11));
        assertThat(byteBuf.readInt(), is(-1));
        assertThat(byteBuf.readInt(), is(2));
        assertThat(byteBuf.readShort(), is((short) 12));
    }
    
    @Test
    void assertWriteWithEmptyArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(12);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        new PostgreSQLInt2ArrayBinaryProtocolValue().write(payload, new short[0]);
        assertThat(byteBuf.readableBytes(), is(12));
        assertEmptyHeader(byteBuf);
    }
    
    private void assertEmptyHeader(final ByteBuf byteBuf) {
        assertThat(byteBuf.readInt(), is(0));
        assertThat(byteBuf.readInt(), is(0));
        assertThat(byteBuf.readInt(), is(PostgreSQLBinaryColumnType.INT2.getValue()));
    }
    
    @Test
    void assertWriteWithExactBoundaryNumberArray() {
        Number[] values = {(byte) -1, Short.MIN_VALUE, 0, Short.MAX_VALUE, 12L, new BigInteger("7"), new BigDecimal("12.00"), 5.0D};
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(68);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        new PostgreSQLInt2ArrayBinaryProtocolValue().write(payload, values);
        assertThat(byteBuf.readableBytes(), is(68));
        assertThat(byteBuf.readInt(), is(1));
        assertThat(byteBuf.readInt(), is(0));
        assertThat(byteBuf.readInt(), is(PostgreSQLBinaryColumnType.INT2.getValue()));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readInt(), is(1));
        short[] expected = {-1, Short.MIN_VALUE, 0, Short.MAX_VALUE, 12, 7, 12, 5};
        for (short each : expected) {
            assertThat(byteBuf.readInt(), is(2));
            assertThat(byteBuf.readShort(), is(each));
        }
    }
    
    @Test
    void assertWriteWithSQLArray() throws SQLException {
        Array array = mock(Array.class);
        when(array.getArray()).thenReturn(new Short[]{11, 12});
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(32);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        new PostgreSQLInt2ArrayBinaryProtocolValue().write(payload, array);
        assertThat(byteBuf.readableBytes(), is(32));
        assertThat(byteBuf.readInt(), is(1));
        assertThat(byteBuf.readInt(), is(0));
        assertThat(byteBuf.readInt(), is(PostgreSQLBinaryColumnType.INT2.getValue()));
        assertThat(byteBuf.readInt(), is(2));
        assertThat(byteBuf.readInt(), is(1));
        assertThat(byteBuf.readInt(), is(2));
        assertThat(byteBuf.readShort(), is((short) 11));
        assertThat(byteBuf.readInt(), is(2));
        assertThat(byteBuf.readShort(), is((short) 12));
    }
    
    @Test
    void assertWriteWithTextPgArrayDefaultLowerBound() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.INT2_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT2_ARRAY)).thenReturn(Oid.INT2);
        PgArray pgArray = new PgArray(connection, Oid.INT2_ARRAY, "{11,12}");
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(32);
        new PostgreSQLInt2ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertThat(byteBuf.readableBytes(), is(32));
        assertThat(byteBuf.readInt(), is(1));
        assertThat(byteBuf.readInt(), is(0));
        assertThat(byteBuf.readInt(), is(PostgreSQLBinaryColumnType.INT2.getValue()));
        assertThat(byteBuf.readInt(), is(2));
        assertThat(byteBuf.readInt(), is(1));
        assertThat(byteBuf.readInt(), is(2));
        assertThat(byteBuf.readShort(), is((short) 11));
        assertThat(byteBuf.readInt(), is(2));
        assertThat(byteBuf.readShort(), is((short) 12));
    }
    
    @Test
    void assertWriteWithTextPgArrayCustomLowerBound() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.INT2_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT2_ARRAY)).thenReturn(Oid.INT2);
        PgArray pgArray = new PgArray(connection, Oid.INT2_ARRAY, "[0:1]={11,12}");
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(32);
        new PostgreSQLInt2ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertThat(byteBuf.readableBytes(), is(32));
        assertThat(byteBuf.readInt(), is(1));
        assertThat(byteBuf.readInt(), is(0));
        assertThat(byteBuf.readInt(), is(PostgreSQLBinaryColumnType.INT2.getValue()));
        assertThat(byteBuf.readInt(), is(2));
        assertThat(byteBuf.readInt(), is(0));
        assertThat(byteBuf.readInt(), is(2));
        assertThat(byteBuf.readShort(), is((short) 11));
        assertThat(byteBuf.readInt(), is(2));
        assertThat(byteBuf.readShort(), is((short) 12));
    }
    
    @Test
    void assertWriteWithTextPgArrayNegativeLowerBound() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.INT2_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT2_ARRAY)).thenReturn(Oid.INT2);
        PgArray pgArray = new PgArray(connection, Oid.INT2_ARRAY, "[-3:-1]={11,12,13}");
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(38);
        new PostgreSQLInt2ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertThat(byteBuf.readableBytes(), is(38));
        assertThat(byteBuf.readInt(), is(1));
        assertThat(byteBuf.readInt(), is(0));
        assertThat(byteBuf.readInt(), is(PostgreSQLBinaryColumnType.INT2.getValue()));
        assertThat(byteBuf.readInt(), is(3));
        assertThat(byteBuf.readInt(), is(-3));
        assertThat(byteBuf.readInt(), is(2));
        assertThat(byteBuf.readShort(), is((short) 11));
        assertThat(byteBuf.readInt(), is(2));
        assertThat(byteBuf.readShort(), is((short) 12));
        assertThat(byteBuf.readInt(), is(2));
        assertThat(byteBuf.readShort(), is((short) 13));
    }
    
    @Test
    void assertWriteWithBinaryPgArrayZeroDimensions() throws SQLException {
        ByteBuf sourceBuf = ByteBufTestUtils.createByteBuf(12);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(Oid.INT2);
        byte[] binaryBytes = new byte[12];
        sourceBuf.readBytes(binaryBytes);
        PgArray pgArray = new PgArray(mock(BaseConnection.class, RETURNS_DEEP_STUBS), Oid.INT2_ARRAY, binaryBytes);
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(12);
        new PostgreSQLInt2ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertThat(byteBuf.readableBytes(), is(12));
        assertEmptyHeader(byteBuf);
    }
    
    @Test
    void assertWriteWithBinaryPgArrayCustomLowerBound() throws SQLException {
        ByteBuf sourceBuf = ByteBufTestUtils.createByteBuf(32);
        sourceBuf.writeInt(1);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(Oid.INT2);
        sourceBuf.writeInt(2);
        sourceBuf.writeInt(-2);
        sourceBuf.writeInt(2);
        sourceBuf.writeShort(11);
        sourceBuf.writeInt(2);
        sourceBuf.writeShort(12);
        byte[] binaryBytes = new byte[32];
        sourceBuf.readBytes(binaryBytes);
        PgArray pgArray = new PgArray(mock(BaseConnection.class, RETURNS_DEEP_STUBS), Oid.INT2_ARRAY, binaryBytes);
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(32);
        new PostgreSQLInt2ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertThat(byteBuf.readableBytes(), is(32));
        assertThat(byteBuf.readInt(), is(1));
        assertThat(byteBuf.readInt(), is(0));
        assertThat(byteBuf.readInt(), is(PostgreSQLBinaryColumnType.INT2.getValue()));
        assertThat(byteBuf.readInt(), is(2));
        assertThat(byteBuf.readInt(), is(-2));
        assertThat(byteBuf.readInt(), is(2));
        assertThat(byteBuf.readShort(), is((short) 11));
        assertThat(byteBuf.readInt(), is(2));
        assertThat(byteBuf.readShort(), is((short) 12));
    }
    
    @Test
    void assertWriteWithSQLException() throws SQLException {
        Array array = mock(Array.class);
        when(array.getArray()).thenThrow(new SQLException("mock"));
        assertThrows(SQLWrapperException.class, () -> new PostgreSQLInt2ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), array));
    }
    
    @Test
    void assertWriteWithUnsupportedType() {
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt2ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), "val"));
    }
    
    @Test
    void assertWriteWithMultiDimensionalArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(20);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt2ArrayBinaryProtocolValue().write(payload, new Short[][]{{11, 12}}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithInvalidTextBoundsPgArray() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.INT2_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT2_ARRAY)).thenReturn(Oid.INT2);
        PgArray pgArray = new PgArray(connection, Oid.INT2_ARRAY, "[0:bad]={11,12}");
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt2ArrayBinaryProtocolValue().write(payload, pgArray));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithReversedTextBoundsPgArray() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.INT2_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT2_ARRAY)).thenReturn(Oid.INT2);
        PgArray pgArray = new PgArray(connection, Oid.INT2_ARRAY, "[5:2]={11,12}");
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt2ArrayBinaryProtocolValue().write(payload, pgArray));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithBinaryMultiDimensionalPgArray() throws SQLException {
        ByteBuf sourceBuf = ByteBufTestUtils.createByteBuf(28);
        sourceBuf.writeInt(2);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(Oid.INT2);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(1);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(1);
        byte[] binaryBytes = new byte[28];
        sourceBuf.readBytes(binaryBytes);
        PgArray pgArray = new PgArray(mock(BaseConnection.class, RETURNS_DEEP_STUBS), Oid.INT2_ARRAY, binaryBytes);
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt2ArrayBinaryProtocolValue().write(payload, pgArray));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithNestedArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt2ArrayBinaryProtocolValue().write(payload, new Short[][]{{11}}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithAllNullNestedArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt2ArrayBinaryProtocolValue().write(payload, new Short[][]{null, null}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithEmptyNestedArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt2ArrayBinaryProtocolValue().write(payload, new Short[0][]));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithOverflowLongElement() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt2ArrayBinaryProtocolValue().write(payload, new Number[]{32768L}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithUnderflowIntElement() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt2ArrayBinaryProtocolValue().write(payload, new Number[]{-32769}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithOverflowBigIntegerElement() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt2ArrayBinaryProtocolValue().write(payload, new Number[]{new BigInteger("32768")}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithFractionalBigDecimalElement() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt2ArrayBinaryProtocolValue().write(payload, new Number[]{new BigDecimal("1.5")}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithFractionalDoubleElement() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt2ArrayBinaryProtocolValue().write(payload, new Number[]{1.5D}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithNaNDoubleElement() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt2ArrayBinaryProtocolValue().write(payload, new Number[]{Double.NaN}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
}
