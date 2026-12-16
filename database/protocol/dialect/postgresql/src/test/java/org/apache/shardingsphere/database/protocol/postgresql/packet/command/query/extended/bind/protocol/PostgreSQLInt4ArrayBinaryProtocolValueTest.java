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

class PostgreSQLInt4ArrayBinaryProtocolValueTest {
    
    @Test
    void assertGetColumnLengthWithPrimitiveArray() {
        assertThat(new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), new int[]{11, 12}), is(36));
    }
    
    @Test
    void assertGetColumnLengthWithEmptyArray() {
        assertThat(new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), new int[0]), is(20));
    }
    
    @Test
    void assertGetColumnLengthWithBoxedArrayContainingNull() {
        assertThat(new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), new Integer[]{11, null, -12}), is(40));
    }
    
    @Test
    void assertGetColumnLengthWithSQLArray() throws SQLException {
        Array sqlArray = mock(Array.class);
        when(sqlArray.getArray()).thenReturn(new Integer[]{11, 12});
        assertThat(new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), sqlArray), is(36));
    }
    
    @Test
    void assertGetColumnLengthWithTextPgArrayCustomLowerBound() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.INT4_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT4_ARRAY)).thenReturn(Oid.INT4);
        PgArray pgArray = new PgArray(connection, Oid.INT4_ARRAY, "[0:1]={11,12}");
        assertThat(new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), pgArray), is(36));
    }
    
    @Test
    void assertGetColumnLengthWithBinaryPgArrayCustomLowerBound() throws SQLException {
        ByteBuf sourceBuf = ByteBufTestUtils.createByteBuf(36);
        sourceBuf.writeInt(1);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(Oid.INT4);
        sourceBuf.writeInt(2);
        sourceBuf.writeInt(-2);
        sourceBuf.writeInt(4);
        sourceBuf.writeInt(11);
        sourceBuf.writeInt(4);
        sourceBuf.writeInt(12);
        byte[] binaryBytes = new byte[36];
        sourceBuf.readBytes(binaryBytes);
        PgArray pgArray = new PgArray(mock(BaseConnection.class, RETURNS_DEEP_STUBS), Oid.INT4_ARRAY, binaryBytes);
        assertThat(new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), pgArray), is(36));
    }
    
    @Test
    void assertGetColumnLengthWithBinaryZeroDimensionsPgArray() throws SQLException {
        ByteBuf sourceBuf = ByteBufTestUtils.createByteBuf(12);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(Oid.INT4);
        byte[] binaryBytes = new byte[12];
        sourceBuf.readBytes(binaryBytes);
        PgArray pgArray = new PgArray(mock(BaseConnection.class, RETURNS_DEEP_STUBS), Oid.INT4_ARRAY, binaryBytes);
        assertThat(new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), pgArray), is(20));
    }
    
    @Test
    void assertGetColumnLengthWithBinaryMultiDimensionalPgArray() throws SQLException {
        ByteBuf sourceBuf = ByteBufTestUtils.createByteBuf(28);
        sourceBuf.writeInt(2);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(Oid.INT4);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(1);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(1);
        byte[] binaryBytes = new byte[28];
        sourceBuf.readBytes(binaryBytes);
        PgArray pgArray = new PgArray(mock(BaseConnection.class, RETURNS_DEEP_STUBS), Oid.INT4_ARRAY, binaryBytes);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), pgArray));
    }
    
    @Test
    void assertGetColumnLengthWhenSQLArrayThrowsSQLException() throws SQLException {
        Array sqlArray = mock(Array.class);
        when(sqlArray.getArray()).thenThrow(new SQLException("array error"));
        assertThrows(SQLWrapperException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), sqlArray));
    }
    
    @Test
    void assertGetColumnLengthWithUnsupportedScalarType() {
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), "val"));
    }
    
    @Test
    void assertGetColumnLengthWithNullValue() {
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), null));
    }
    
    @Test
    void assertGetColumnLengthWithNullSQLArray() {
        Array nullSQLArray = mock(Array.class);
        assertThrows(UnsupportedSQLOperationException.class,
                () -> new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), nullSQLArray));
    }
    
    @Test
    void assertGetColumnLengthWithMultiDimensionalArray() {
        assertThrows(UnsupportedSQLOperationException.class,
                () -> new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), new Integer[][]{{11, 12}}));
    }
    
    @Test
    void assertGetColumnLengthWithInvalidElement() {
        assertThrows(UnsupportedSQLOperationException.class,
                () -> new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), new Object[]{11, "invalid"}));
    }
    
    @Test
    void assertGetColumnLengthWithInvalidTextBoundsPgArray() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.INT4_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT4_ARRAY)).thenReturn(Oid.INT4);
        PgArray pgArray = new PgArray(connection, Oid.INT4_ARRAY, "[bad]={11,12}");
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), pgArray));
    }
    
    @Test
    void assertGetColumnLengthWithMismatchedTextBoundsPgArray() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.INT4_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT4_ARRAY)).thenReturn(Oid.INT4);
        PgArray pgArray = new PgArray(connection, Oid.INT4_ARRAY, "[0:5]={11,12}");
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), pgArray));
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
        Object actual = new PostgreSQLInt4ArrayBinaryProtocolValue().read(payload, parameterValue.length());
        assertThat(actual, is(new int[]{11, 12}));
        assertThat(byteBuf.readerIndex(), is(expectedLength));
    }
    
    @Test
    void assertWriteWithPrimitiveArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(44);
        new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new int[]{Integer.MIN_VALUE, 0, Integer.MAX_VALUE});
        assertHeader(byteBuf, 0, 3, 1);
        assertThat(byteBuf.readInt(), is(4));
        assertThat(byteBuf.readInt(), is(Integer.MIN_VALUE));
        assertThat(byteBuf.readInt(), is(4));
        assertThat(byteBuf.readInt(), is(0));
        assertThat(byteBuf.readInt(), is(4));
        assertThat(byteBuf.readInt(), is(Integer.MAX_VALUE));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    private void assertHeader(final ByteBuf byteBuf, final int expectedHasNull, final int expectedLength, final int expectedLowerBound) {
        assertThat(byteBuf.readInt(), is(1));
        assertThat(byteBuf.readInt(), is(expectedHasNull));
        assertThat(byteBuf.readInt(), is(PostgreSQLBinaryColumnType.INT4.getValue()));
        assertThat(byteBuf.readInt(), is(expectedLength));
        assertThat(byteBuf.readInt(), is(expectedLowerBound));
    }
    
    @Test
    void assertWriteWithEmptyArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(20);
        new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new int[0]);
        assertHeader(byteBuf, 0, 0, 1);
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithEmptyBoxedArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(20);
        new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new Integer[0]);
        assertHeader(byteBuf, 0, 0, 1);
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithBoxedArrayContainingNull() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(40);
        new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new Integer[]{11, null, -12});
        assertHeader(byteBuf, 1, 3, 1);
        assertThat(byteBuf.readInt(), is(4));
        assertThat(byteBuf.readInt(), is(11));
        assertThat(byteBuf.readInt(), is(-1));
        assertThat(byteBuf.readInt(), is(4));
        assertThat(byteBuf.readInt(), is(-12));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithMixedNumberArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(52);
        new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8),
                new Number[]{(short) 11, 12L, BigInteger.valueOf(13L), BigDecimal.valueOf(Integer.MIN_VALUE)});
        assertHeader(byteBuf, 0, 4, 1);
        assertThat(byteBuf.readInt(), is(4));
        assertThat(byteBuf.readInt(), is(11));
        assertThat(byteBuf.readInt(), is(4));
        assertThat(byteBuf.readInt(), is(12));
        assertThat(byteBuf.readInt(), is(4));
        assertThat(byteBuf.readInt(), is(13));
        assertThat(byteBuf.readInt(), is(4));
        assertThat(byteBuf.readInt(), is(Integer.MIN_VALUE));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithSQLArray() throws SQLException {
        Array sqlArray = mock(Array.class);
        when(sqlArray.getArray()).thenReturn(new Integer[]{11, null});
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(32);
        new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), sqlArray);
        assertHeader(byteBuf, 1, 2, 1);
        assertThat(byteBuf.readInt(), is(4));
        assertThat(byteBuf.readInt(), is(11));
        assertThat(byteBuf.readInt(), is(-1));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithTextPgArrayDefaultLowerBound() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.INT4_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT4_ARRAY)).thenReturn(Oid.INT4);
        PgArray pgArray = new PgArray(connection, Oid.INT4_ARRAY, "{11,12}");
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(36);
        new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertHeader(byteBuf, 0, 2, 1);
        assertThat(byteBuf.readInt(), is(4));
        assertThat(byteBuf.readInt(), is(11));
        assertThat(byteBuf.readInt(), is(4));
        assertThat(byteBuf.readInt(), is(12));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithTextPgArrayCustomLowerBound() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.INT4_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT4_ARRAY)).thenReturn(Oid.INT4);
        PgArray pgArray = new PgArray(connection, Oid.INT4_ARRAY, "[0:1]={11,12}");
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(36);
        new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertHeader(byteBuf, 0, 2, 0);
        assertThat(byteBuf.readInt(), is(4));
        assertThat(byteBuf.readInt(), is(11));
        assertThat(byteBuf.readInt(), is(4));
        assertThat(byteBuf.readInt(), is(12));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithTextPgArrayNegativeLowerBound() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.INT4_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT4_ARRAY)).thenReturn(Oid.INT4);
        PgArray pgArray = new PgArray(connection, Oid.INT4_ARRAY, "[-3:-1]={11,12,13}");
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(44);
        new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertHeader(byteBuf, 0, 3, -3);
        assertThat(byteBuf.readInt(), is(4));
        assertThat(byteBuf.readInt(), is(11));
        assertThat(byteBuf.readInt(), is(4));
        assertThat(byteBuf.readInt(), is(12));
        assertThat(byteBuf.readInt(), is(4));
        assertThat(byteBuf.readInt(), is(13));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithBinaryPgArrayZeroDimensions() throws SQLException {
        ByteBuf sourceBuf = ByteBufTestUtils.createByteBuf(12);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(Oid.INT4);
        byte[] binaryBytes = new byte[12];
        sourceBuf.readBytes(binaryBytes);
        PgArray pgArray = new PgArray(mock(BaseConnection.class, RETURNS_DEEP_STUBS), Oid.INT4_ARRAY, binaryBytes);
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(20);
        new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertHeader(byteBuf, 0, 0, 1);
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithBinaryPgArrayCustomLowerBound() throws SQLException {
        ByteBuf sourceBuf = ByteBufTestUtils.createByteBuf(36);
        sourceBuf.writeInt(1);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(Oid.INT4);
        sourceBuf.writeInt(2);
        sourceBuf.writeInt(-2);
        sourceBuf.writeInt(4);
        sourceBuf.writeInt(11);
        sourceBuf.writeInt(4);
        sourceBuf.writeInt(12);
        byte[] binaryBytes = new byte[36];
        sourceBuf.readBytes(binaryBytes);
        PgArray pgArray = new PgArray(mock(BaseConnection.class, RETURNS_DEEP_STUBS), Oid.INT4_ARRAY, binaryBytes);
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(36);
        new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertHeader(byteBuf, 0, 2, -2);
        assertThat(byteBuf.readInt(), is(4));
        assertThat(byteBuf.readInt(), is(11));
        assertThat(byteBuf.readInt(), is(4));
        assertThat(byteBuf.readInt(), is(12));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWhenSQLArrayThrowsSQLException() throws SQLException {
        Array sqlArray = mock(Array.class);
        when(sqlArray.getArray()).thenThrow(new SQLException("array error"));
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        assertThrows(SQLWrapperException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), sqlArray));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithUnsupportedScalarType() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), "val"));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithNullValue() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), null));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithNullSQLArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        Array nullSQLArray = mock(Array.class);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), nullSQLArray));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithInvalidElement() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        assertThrows(UnsupportedSQLOperationException.class,
                () -> new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new Object[]{11, "invalid"}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithMultiDimensionalArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        assertThrows(UnsupportedSQLOperationException.class,
                () -> new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new Integer[][]{{11, 12}}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithInvalidTextBoundsPgArray() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.INT4_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT4_ARRAY)).thenReturn(Oid.INT4);
        PgArray pgArray = new PgArray(connection, Oid.INT4_ARRAY, "[0:bad]={11,12}");
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithReversedTextBoundsPgArray() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.INT4_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT4_ARRAY)).thenReturn(Oid.INT4);
        PgArray pgArray = new PgArray(connection, Oid.INT4_ARRAY, "[5:2]={11,12}");
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithEmptyArrayExplicitBoundsPgArray() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT4_ARRAY)).thenReturn(Oid.INT4);
        PgArray pgArray = new PgArray(connection, Oid.INT4_ARRAY, "[1:0]={}");
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithBinaryMultiDimensionalPgArray() throws SQLException {
        ByteBuf sourceBuf = ByteBufTestUtils.createByteBuf(28);
        sourceBuf.writeInt(2);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(Oid.INT4);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(1);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(1);
        byte[] binaryBytes = new byte[28];
        sourceBuf.readBytes(binaryBytes);
        PgArray pgArray = new PgArray(mock(BaseConnection.class, RETURNS_DEEP_STUBS), Oid.INT4_ARRAY, binaryBytes);
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray));
        assertThat(byteBuf.readableBytes(), is(0));
    }
}
