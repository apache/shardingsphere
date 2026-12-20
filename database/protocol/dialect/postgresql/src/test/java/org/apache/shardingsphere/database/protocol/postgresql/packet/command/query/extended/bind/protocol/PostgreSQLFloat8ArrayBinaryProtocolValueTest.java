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
import java.nio.charset.StandardCharsets;
import java.sql.Array;
import java.sql.SQLException;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PostgreSQLFloat8ArrayBinaryProtocolValueTest {
    
    @Test
    void assertGetColumnLengthWithPrimitiveArray() {
        assertThat(new PostgreSQLFloat8ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), new double[]{11.1D, 12.1D}), is(44));
    }
    
    @Test
    void assertGetColumnLengthWithEmptyArray() {
        assertThat(new PostgreSQLFloat8ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), new double[0]), is(12));
    }
    
    @Test
    void assertGetColumnLengthWithEmptyBoxedArray() {
        assertThat(new PostgreSQLFloat8ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), new Double[0]), is(12));
    }
    
    @Test
    void assertGetColumnLengthWithBoxedArrayContainingNull() {
        assertThat(new PostgreSQLFloat8ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), new Double[]{11.1D, null, -12.5D}), is(48));
    }
    
    @Test
    void assertGetColumnLengthWithSQLArray() throws SQLException {
        Array sqlArray = mock(Array.class);
        when(sqlArray.getArray()).thenReturn(new Double[]{11.1D, 12.1D});
        assertThat(new PostgreSQLFloat8ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), sqlArray), is(44));
    }
    
    @Test
    void assertGetColumnLengthWithTwoDimensionalPrimitiveArray() {
        assertThat(new PostgreSQLFloat8ArrayBinaryProtocolValue().getColumnLength(
                new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), new double[][]{{11.1D, 12.1D}, {13.1D, 14.1D}}), is(76));
    }
    
    @Test
    void assertGetColumnLengthWithTwoDimensionalBoxedArrayContainingNull() {
        assertThat(new PostgreSQLFloat8ArrayBinaryProtocolValue().getColumnLength(
                new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), new Double[][]{{11.1D, null}, {13.1D, -14.5D}}), is(68));
    }
    
    @Test
    void assertGetColumnLengthWithTextPgArrayCustomLowerBound() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.FLOAT8_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.FLOAT8_ARRAY)).thenReturn(Oid.FLOAT8);
        PgArray pgArray = new PgArray(connection, Oid.FLOAT8_ARRAY, "[0:1]={11.1,12.1}");
        assertThat(new PostgreSQLFloat8ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), pgArray), is(44));
    }
    
    @Test
    void assertGetColumnLengthWithTextPgArrayTwoDimensionalCustomLowerBounds() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.FLOAT8_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.FLOAT8_ARRAY)).thenReturn(Oid.FLOAT8);
        PgArray pgArray = new PgArray(connection, Oid.FLOAT8_ARRAY, "[0:1][-2:-1]={{11.1,12.1},{13.1,14.1}}");
        assertThat(new PostgreSQLFloat8ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), pgArray), is(76));
    }
    
    @Test
    void assertGetColumnLengthWithBinaryPgArrayCustomLowerBound() throws SQLException {
        ByteBuf sourceBuf = ByteBufTestUtils.createByteBuf(44);
        sourceBuf.writeInt(1);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(Oid.FLOAT8);
        sourceBuf.writeInt(2);
        sourceBuf.writeInt(-2);
        sourceBuf.writeInt(8);
        sourceBuf.writeDouble(11.1D);
        sourceBuf.writeInt(8);
        sourceBuf.writeDouble(12.1D);
        byte[] binaryBytes = new byte[44];
        sourceBuf.readBytes(binaryBytes);
        PgArray pgArray = new PgArray(mock(BaseConnection.class, RETURNS_DEEP_STUBS), Oid.FLOAT8_ARRAY, binaryBytes);
        assertThat(new PostgreSQLFloat8ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), pgArray), is(44));
    }
    
    @Test
    void assertGetColumnLengthWithBinaryZeroDimensionsPgArray() throws SQLException {
        ByteBuf sourceBuf = ByteBufTestUtils.createByteBuf(12);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(Oid.FLOAT8);
        byte[] binaryBytes = new byte[12];
        sourceBuf.readBytes(binaryBytes);
        PgArray pgArray = new PgArray(mock(BaseConnection.class, RETURNS_DEEP_STUBS), Oid.FLOAT8_ARRAY, binaryBytes);
        assertThat(new PostgreSQLFloat8ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), pgArray), is(12));
    }
    
    @Test
    void assertGetColumnLengthWithBinaryTwoDimensionalPgArray() throws SQLException {
        ByteBuf sourceBuf = ByteBufTestUtils.createByteBuf(76);
        sourceBuf.writeInt(2);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(Oid.FLOAT8);
        sourceBuf.writeInt(2);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(2);
        sourceBuf.writeInt(-2);
        sourceBuf.writeInt(8);
        sourceBuf.writeDouble(11.1D);
        sourceBuf.writeInt(8);
        sourceBuf.writeDouble(12.1D);
        sourceBuf.writeInt(8);
        sourceBuf.writeDouble(13.1D);
        sourceBuf.writeInt(8);
        sourceBuf.writeDouble(14.1D);
        byte[] binaryBytes = new byte[76];
        sourceBuf.readBytes(binaryBytes);
        PgArray pgArray = new PgArray(mock(BaseConnection.class, RETURNS_DEEP_STUBS), Oid.FLOAT8_ARRAY, binaryBytes);
        assertThat(new PostgreSQLFloat8ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), pgArray), is(76));
    }
    
    @Test
    void assertGetColumnLengthWhenSQLArrayThrowsSQLException() throws SQLException {
        Array sqlArray = mock(Array.class);
        when(sqlArray.getArray()).thenThrow(new SQLException("array error"));
        assertThrows(SQLWrapperException.class, () -> new PostgreSQLFloat8ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), sqlArray));
    }
    
    @Test
    void assertGetColumnLengthWithUnsupportedScalarType() {
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLFloat8ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), "val"));
    }
    
    @Test
    void assertGetColumnLengthWithUnsupportedPrimitiveArrayType() {
        assertThrows(UnsupportedSQLOperationException.class,
                () -> new PostgreSQLFloat8ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), new int[]{1, 2}));
    }
    
    @Test
    void assertGetColumnLengthWithNullValue() {
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLFloat8ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), null));
    }
    
    @Test
    void assertGetColumnLengthWithNullSQLArray() {
        Array nullSQLArray = mock(Array.class);
        assertThrows(UnsupportedSQLOperationException.class,
                () -> new PostgreSQLFloat8ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), nullSQLArray));
    }
    
    @Test
    void assertGetColumnLengthWithEmptyMultiDimensionalArray() {
        assertThrows(UnsupportedSQLOperationException.class,
                () -> new PostgreSQLFloat8ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), new Double[0][]));
    }
    
    @Test
    void assertGetColumnLengthWithNullNestedSlice() {
        assertThrows(UnsupportedSQLOperationException.class,
                () -> new PostgreSQLFloat8ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), new Double[][]{{11.1D}, null}));
    }
    
    @Test
    void assertGetColumnLengthWithJaggedMultiDimensionalArray() {
        assertThrows(UnsupportedSQLOperationException.class,
                () -> new PostgreSQLFloat8ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), new Double[][]{{11.1D, 12.1D}, {13.1D}}));
    }
    
    @Test
    void assertGetColumnLengthWithEmptyInnerArray() {
        assertThrows(UnsupportedSQLOperationException.class,
                () -> new PostgreSQLFloat8ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), new Double[][]{{}, {}}));
    }
    
    @Test
    void assertGetColumnLengthWithMixedDepthArray() {
        assertThrows(UnsupportedSQLOperationException.class,
                () -> new PostgreSQLFloat8ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), new Object[]{new Double[]{11.1D}, 12.1D}));
    }
    
    @Test
    void assertGetColumnLengthWithInvalidElement() {
        assertThrows(UnsupportedSQLOperationException.class,
                () -> new PostgreSQLFloat8ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), new Object[]{11.1D, "invalid"}));
    }
    
    @Test
    void assertRead() {
        String parameterValue = "{\"11.1\",\"12.1\"}";
        int expectedLength = 4 + parameterValue.length();
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(expectedLength);
        byteBuf.writeInt(parameterValue.length());
        byteBuf.writeCharSequence(parameterValue, StandardCharsets.ISO_8859_1);
        byteBuf.readInt();
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        Object actual = new PostgreSQLFloat8ArrayBinaryProtocolValue().read(payload, parameterValue.length());
        assertThat(actual, is(new double[]{11.1D, 12.1D}));
        assertThat(byteBuf.readerIndex(), is(expectedLength));
    }
    
    @Test
    void assertWriteWithPrimitiveArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(44);
        new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new double[]{11.1D, -12.5D});
        assertHeader(byteBuf, 0, 2, 1);
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(11.1D));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(-12.5D));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    private void assertHeader(final ByteBuf byteBuf, final int expectedHasNull, final int expectedLength, final int expectedLowerBound) {
        assertThat(byteBuf.readInt(), is(1));
        assertThat(byteBuf.readInt(), is(expectedHasNull));
        assertThat(byteBuf.readInt(), is(PostgreSQLBinaryColumnType.FLOAT8.getValue()));
        assertThat(byteBuf.readInt(), is(expectedLength));
        assertThat(byteBuf.readInt(), is(expectedLowerBound));
    }
    
    @Test
    void assertWriteWithEmptyArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(12);
        new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new double[0]);
        assertEmptyHeader(byteBuf);
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    private void assertEmptyHeader(final ByteBuf byteBuf) {
        assertThat(byteBuf.readInt(), is(0));
        assertThat(byteBuf.readInt(), is(0));
        assertThat(byteBuf.readInt(), is(PostgreSQLBinaryColumnType.FLOAT8.getValue()));
    }
    
    @Test
    void assertWriteWithEmptyBoxedArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(12);
        new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new Double[0]);
        assertEmptyHeader(byteBuf);
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithTextPgArrayEmpty() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.FLOAT8_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.FLOAT8_ARRAY)).thenReturn(Oid.FLOAT8);
        PgArray pgArray = new PgArray(connection, Oid.FLOAT8_ARRAY, "{}");
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(12);
        new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertEmptyHeader(byteBuf);
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithBinaryPgArrayZeroDimensions() throws SQLException {
        ByteBuf sourceBuf = ByteBufTestUtils.createByteBuf(12);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(Oid.FLOAT8);
        byte[] binaryBytes = new byte[12];
        sourceBuf.readBytes(binaryBytes);
        PgArray pgArray = new PgArray(mock(BaseConnection.class, RETURNS_DEEP_STUBS), Oid.FLOAT8_ARRAY, binaryBytes);
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(12);
        new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertEmptyHeader(byteBuf);
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithBoxedArrayContainingNull() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(48);
        new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new Double[]{11.1D, null, -12.5D});
        assertHeader(byteBuf, 1, 3, 1);
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(11.1D));
        assertThat(byteBuf.readInt(), is(-1));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(-12.5D));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithMixedNumberArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(56);
        new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new Number[]{11, 12.5F, BigDecimal.valueOf(13.25D)});
        assertHeader(byteBuf, 0, 3, 1);
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(11.0D));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(12.5D));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(13.25D));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithTwoDimensionalPrimitiveArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(76);
        new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new double[][]{{11.1D, 12.1D}, {13.1D, 14.1D}});
        assertTwoDimensionalHeader(byteBuf, 0, 2, 1, 2, 1);
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(11.1D));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(12.1D));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(13.1D));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(14.1D));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    private void assertTwoDimensionalHeader(final ByteBuf byteBuf, final int expectedHasNull, final int expectedFirstLength, final int expectedFirstLowerBound,
                                            final int expectedSecondLength, final int expectedSecondLowerBound) {
        assertThat(byteBuf.readInt(), is(2));
        assertThat(byteBuf.readInt(), is(expectedHasNull));
        assertThat(byteBuf.readInt(), is(PostgreSQLBinaryColumnType.FLOAT8.getValue()));
        assertThat(byteBuf.readInt(), is(expectedFirstLength));
        assertThat(byteBuf.readInt(), is(expectedFirstLowerBound));
        assertThat(byteBuf.readInt(), is(expectedSecondLength));
        assertThat(byteBuf.readInt(), is(expectedSecondLowerBound));
    }
    
    @Test
    void assertWriteWithTwoDimensionalBoxedArrayContainingNull() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(68);
        new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new Double[][]{{11.1D, null}, {13.1D, -14.5D}});
        assertTwoDimensionalHeader(byteBuf, 1, 2, 1, 2, 1);
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(11.1D));
        assertThat(byteBuf.readInt(), is(-1));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(13.1D));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(-14.5D));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithSQLArray() throws SQLException {
        Array sqlArray = mock(Array.class);
        when(sqlArray.getArray()).thenReturn(new Double[]{11.1D, null});
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(36);
        new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), sqlArray);
        assertHeader(byteBuf, 1, 2, 1);
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(11.1D));
        assertThat(byteBuf.readInt(), is(-1));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithTextPgArrayDefaultLowerBound() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.FLOAT8_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.FLOAT8_ARRAY)).thenReturn(Oid.FLOAT8);
        PgArray pgArray = new PgArray(connection, Oid.FLOAT8_ARRAY, "{11.1,12.1}");
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(44);
        new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertHeader(byteBuf, 0, 2, 1);
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(11.1D));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(12.1D));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithTextPgArrayCustomLowerBound() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.FLOAT8_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.FLOAT8_ARRAY)).thenReturn(Oid.FLOAT8);
        PgArray pgArray = new PgArray(connection, Oid.FLOAT8_ARRAY, "[0:1]={11.1,12.1}");
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(44);
        new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertHeader(byteBuf, 0, 2, 0);
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(11.1D));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(12.1D));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithTextPgArrayNegativeLowerBound() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.FLOAT8_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.FLOAT8_ARRAY)).thenReturn(Oid.FLOAT8);
        PgArray pgArray = new PgArray(connection, Oid.FLOAT8_ARRAY, "[-3:-1]={11.1,12.1,13.1}");
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(56);
        new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertHeader(byteBuf, 0, 3, -3);
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(11.1D));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(12.1D));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(13.1D));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithTextPgArrayTwoDimensional() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.FLOAT8_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.FLOAT8_ARRAY)).thenReturn(Oid.FLOAT8);
        PgArray pgArray = new PgArray(connection, Oid.FLOAT8_ARRAY, "{{11.1,12.1},{13.1,14.1}}");
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(76);
        new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertTwoDimensionalHeader(byteBuf, 0, 2, 1, 2, 1);
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(11.1D));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(12.1D));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(13.1D));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(14.1D));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithTextPgArrayTwoDimensionalCustomLowerBounds() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.FLOAT8_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.FLOAT8_ARRAY)).thenReturn(Oid.FLOAT8);
        PgArray pgArray = new PgArray(connection, Oid.FLOAT8_ARRAY, "[0:1][-2:-1]={{11.1,12.1},{13.1,14.1}}");
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(76);
        new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertTwoDimensionalHeader(byteBuf, 0, 2, 0, 2, -2);
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(11.1D));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(12.1D));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(13.1D));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(14.1D));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithBinaryPgArrayCustomLowerBound() throws SQLException {
        ByteBuf sourceBuf = ByteBufTestUtils.createByteBuf(44);
        sourceBuf.writeInt(1);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(Oid.FLOAT8);
        sourceBuf.writeInt(2);
        sourceBuf.writeInt(-2);
        sourceBuf.writeInt(8);
        sourceBuf.writeDouble(11.1D);
        sourceBuf.writeInt(8);
        sourceBuf.writeDouble(12.1D);
        byte[] binaryBytes = new byte[44];
        sourceBuf.readBytes(binaryBytes);
        PgArray pgArray = new PgArray(mock(BaseConnection.class, RETURNS_DEEP_STUBS), Oid.FLOAT8_ARRAY, binaryBytes);
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(44);
        new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertHeader(byteBuf, 0, 2, -2);
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(11.1D));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(12.1D));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithBinaryPgArrayTwoDimensionalCustomLowerBounds() throws SQLException {
        ByteBuf sourceBuf = ByteBufTestUtils.createByteBuf(76);
        sourceBuf.writeInt(2);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(Oid.FLOAT8);
        sourceBuf.writeInt(2);
        sourceBuf.writeInt(0);
        sourceBuf.writeInt(2);
        sourceBuf.writeInt(-2);
        sourceBuf.writeInt(8);
        sourceBuf.writeDouble(11.1D);
        sourceBuf.writeInt(8);
        sourceBuf.writeDouble(12.1D);
        sourceBuf.writeInt(8);
        sourceBuf.writeDouble(13.1D);
        sourceBuf.writeInt(8);
        sourceBuf.writeDouble(14.1D);
        byte[] binaryBytes = new byte[76];
        sourceBuf.readBytes(binaryBytes);
        PgArray pgArray = new PgArray(mock(BaseConnection.class, RETURNS_DEEP_STUBS), Oid.FLOAT8_ARRAY, binaryBytes);
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(76);
        new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertTwoDimensionalHeader(byteBuf, 0, 2, 0, 2, -2);
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(11.1D));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(12.1D));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(13.1D));
        assertThat(byteBuf.readInt(), is(8));
        assertThat(byteBuf.readDouble(), is(14.1D));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWhenSQLArrayThrowsSQLException() throws SQLException {
        Array sqlArray = mock(Array.class);
        when(sqlArray.getArray()).thenThrow(new SQLException("array error"));
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        assertThrows(SQLWrapperException.class, () -> new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), sqlArray));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithUnsupportedScalarType() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), "val"));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithUnsupportedPrimitiveArrayType() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new int[]{1, 2}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithNullValue() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), null));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithNullSQLArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        Array nullSQLArray = mock(Array.class);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), nullSQLArray));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithEmptyMultiDimensionalArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new Double[0][]));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithAllNullNestedArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        assertThrows(UnsupportedSQLOperationException.class,
                () -> new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new Double[][]{null, null}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithJaggedMultiDimensionalArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        assertThrows(UnsupportedSQLOperationException.class,
                () -> new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new Double[][]{{11.1D, 12.1D}, {13.1D}}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithEmptyInnerArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        assertThrows(UnsupportedSQLOperationException.class,
                () -> new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new Double[][]{{}, {}}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithMixedDepthArray() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        assertThrows(UnsupportedSQLOperationException.class,
                () -> new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new Object[]{new Double[]{11.1D}, 12.1D}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
    
    @Test
    void assertWriteWithInvalidElement() {
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(64);
        assertThrows(UnsupportedSQLOperationException.class,
                () -> new PostgreSQLFloat8ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), new Object[]{11.1D, "invalid"}));
        assertThat(byteBuf.readableBytes(), is(0));
    }
}
