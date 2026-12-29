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
        assertThat(new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), new int[0]), is(12));
    }
    
    @Test
    void assertGetColumnLengthWithEmptyBoxedArray() {
        assertThat(new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), new Integer[0]), is(12));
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
        assertThat(new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), pgArray), is(12));
    }
    
    @Test
    void assertGetColumnLengthWithMultiDimensionalArray() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThat(new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(payload, new int[][]{{11, 12}, {13, 14}}), is(60));
    }
    
    @Test
    void assertGetColumnLengthWithMultiDimensionalBoxedArrayContainingNull() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThat(new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(payload, new Integer[][]{{11, null}, {13, 14}}), is(56));
    }
    
    @Test
    void assertGetColumnLengthWithBinaryMultiDimensionalPgArray() throws SQLException {
        ByteBuf sourceBuf = ByteBufTestUtils.createByteBuf(60);
        sourceBuf.writeInt(2);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(Oid.INT4);
        sourceBuf.writeInt(2);
        sourceBuf.writeInt(-2);
        sourceBuf.writeInt(2);
        sourceBuf.writeInt(5);
        sourceBuf.writeInt(4);
        sourceBuf.writeInt(11);
        sourceBuf.writeInt(4);
        sourceBuf.writeInt(12);
        sourceBuf.writeInt(4);
        sourceBuf.writeInt(13);
        sourceBuf.writeInt(4);
        sourceBuf.writeInt(14);
        byte[] binaryBytes = new byte[60];
        sourceBuf.readBytes(binaryBytes);
        PgArray pgArray = new PgArray(mock(BaseConnection.class, RETURNS_DEEP_STUBS), Oid.INT4_ARRAY, binaryBytes);
        assertThat(new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), pgArray), is(60));
    }
    
    @Test
    void assertGetColumnLengthWithBinaryEmptyMultiDimensionalPgArray() throws SQLException {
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
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(payload, nullSQLArray));
    }
    
    @Test
    void assertGetColumnLengthWithUnsupportedPrimitiveArray() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(payload, new long[][]{{1L}}));
    }
    
    @Test
    void assertGetColumnLengthWithAllNullNestedArray() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(payload, new Integer[][]{null, null}));
    }
    
    @Test
    void assertGetColumnLengthWithEmptyNestedArray() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(payload, new Integer[0][]));
    }
    
    @Test
    void assertGetColumnLengthWithEmptyInnerArray() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(payload, new Integer[][]{{11}, {}}));
    }
    
    @Test
    void assertGetColumnLengthWithJaggedArray() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(payload, new Integer[][]{{11, 12}, {13}}));
    }
    
    @Test
    void assertGetColumnLengthWithInvalidElement() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(payload, new Object[]{11, "invalid"}));
    }
    
    @Test
    void assertGetColumnLengthWithOverflowLongElement() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(payload, new Number[]{2147483648L}));
    }
    
    @Test
    void assertGetColumnLengthWithOverflowBigIntegerElement() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(payload, new Number[]{new BigInteger("2147483648")}));
    }
    
    @Test
    void assertGetColumnLengthWithFractionalNumberElement() {
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().getColumnLength(payload, new Number[]{1.5D}));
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
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(12);
        new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new int[0]);
        assertEmptyHeader(byteBuf);
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    private void assertEmptyHeader(final ByteBuf byteBuf) {
        assertThat(byteBuf.readInt(), is(0));
        assertThat(byteBuf.readInt(), is(0));
        assertThat(byteBuf.readInt(), is(PostgreSQLBinaryColumnType.INT4.getValue()));
    }
    
    @Test
    void assertWriteWithEmptyBoxedArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(12);
        new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new Integer[0]);
        assertEmptyHeader(byteBuf);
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
        Number[] values = {(byte) -1, (short) 11, 12L, BigInteger.valueOf(13L), new BigDecimal("14.00"), 5.0D, BigDecimal.valueOf(Integer.MIN_VALUE)};
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(76);
        new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), values);
        assertHeader(byteBuf, 0, 7, 1);
        int[] expected = {-1, 11, 12, 13, 14, 5, Integer.MIN_VALUE};
        for (int each : expected) {
            assertThat(byteBuf.readInt(), is(4));
            assertThat(byteBuf.readInt(), is(each));
        }
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithMultiDimensionalArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(60);
        new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new int[][]{{11, 12}, {13, 14}});
        assertMultiDimensionalHeader(byteBuf, 0, new int[]{2, 2}, new int[]{1, 1});
        for (int each : new int[]{11, 12, 13, 14}) {
            assertThat(byteBuf.readInt(), is(4));
            assertThat(byteBuf.readInt(), is(each));
        }
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    private void assertMultiDimensionalHeader(final ByteBuf byteBuf, final int expectedHasNull, final int[] expectedDimensions, final int[] expectedLowerBounds) {
        assertThat(byteBuf.readInt(), is(expectedDimensions.length));
        assertThat(byteBuf.readInt(), is(expectedHasNull));
        assertThat(byteBuf.readInt(), is(PostgreSQLBinaryColumnType.INT4.getValue()));
        for (int i = 0; i < expectedDimensions.length; i++) {
            assertThat(byteBuf.readInt(), is(expectedDimensions[i]));
            assertThat(byteBuf.readInt(), is(expectedLowerBounds[i]));
        }
    }
    
    @Test
    void assertWriteWithMultiDimensionalBoxedArrayContainingNull() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(56);
        new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new Integer[][]{{11, null}, {13, 14}});
        assertMultiDimensionalHeader(byteBuf, 1, new int[]{2, 2}, new int[]{1, 1});
        assertThat(byteBuf.readInt(), is(4));
        assertThat(byteBuf.readInt(), is(11));
        assertThat(byteBuf.readInt(), is(-1));
        assertThat(byteBuf.readInt(), is(4));
        assertThat(byteBuf.readInt(), is(13));
        assertThat(byteBuf.readInt(), is(4));
        assertThat(byteBuf.readInt(), is(14));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithTextMultiDimensionalCustomLowerBoundsPgArray() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.INT4_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT4_ARRAY)).thenReturn(Oid.INT4);
        PgArray pgArray = new PgArray(connection, Oid.INT4_ARRAY, "[0:1][-2:-1]={{11,12},{13,14}}");
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(60);
        new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertMultiDimensionalHeader(byteBuf, 0, new int[]{2, 2}, new int[]{0, -2});
        for (int each : new int[]{11, 12, 13, 14}) {
            assertThat(byteBuf.readInt(), is(4));
            assertThat(byteBuf.readInt(), is(each));
        }
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithBinaryMultiDimensionalPgArray() throws SQLException {
        ByteBuf sourceBuf = ByteBufTestUtils.createByteBuf(60);
        sourceBuf.writeInt(2);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(Oid.INT4);
        sourceBuf.writeInt(2);
        sourceBuf.writeInt(-2);
        sourceBuf.writeInt(2);
        sourceBuf.writeInt(5);
        for (int each : new int[]{11, 12, 13, 14}) {
            sourceBuf.writeInt(4);
            sourceBuf.writeInt(each);
        }
        byte[] binaryBytes = new byte[60];
        sourceBuf.readBytes(binaryBytes);
        PgArray pgArray = new PgArray(mock(BaseConnection.class, RETURNS_DEEP_STUBS), Oid.INT4_ARRAY, binaryBytes);
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(60);
        new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertMultiDimensionalHeader(byteBuf, 0, new int[]{2, 2}, new int[]{-2, 5});
        for (int each : new int[]{11, 12, 13, 14}) {
            assertThat(byteBuf.readInt(), is(4));
            assertThat(byteBuf.readInt(), is(each));
        }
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
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(12);
        new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertEmptyHeader(byteBuf);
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
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().write(payload, new Object[]{11, "invalid"}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithUnsupportedPrimitiveArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().write(payload, new long[][]{{1L}}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithAllNullNestedArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().write(payload, new Integer[][]{null, null}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithEmptyNestedArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new Integer[0][]));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithEmptyInnerArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().write(payload, new Integer[][]{{11}, {}}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithJaggedArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().write(payload, new Integer[][]{{11, 12}, {13}}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithMixedDepthArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().write(payload, new Object[]{new Integer[]{11}, 12}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithOverflowLongElement() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().write(payload, new Number[]{2147483648L}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithUnderflowLongElement() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().write(payload, new Number[]{-2147483649L}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithOverflowBigIntegerElement() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().write(payload, new Number[]{new BigInteger("2147483648")}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithFractionalBigDecimalElement() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().write(payload, new Number[]{new BigDecimal("1.5")}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithFractionalDoubleElement() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().write(payload, new Number[]{1.5D}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithOverflowFloatElement() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().write(payload, new Number[]{(float) Integer.MAX_VALUE}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithNaNDoubleElement() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLInt4ArrayBinaryProtocolValue().write(payload, new Number[]{Double.NaN}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithBinaryEmptyMultiDimensionalPgArray() throws SQLException {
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
