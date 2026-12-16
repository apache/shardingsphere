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
        assertThat(new PostgreSQLInt2ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), new short[0]), is(20));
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
        assertThat(new PostgreSQLInt2ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), pgArray), is(20));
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
        assertThrows(UnsupportedSQLOperationException.class,
                () -> new PostgreSQLInt2ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), pgArray));
    }
    
    @Test
    void assertGetColumnLengthWithInvalidTextBoundsPgArray() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.INT2_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT2_ARRAY)).thenReturn(Oid.INT2);
        PgArray pgArray = new PgArray(connection, Oid.INT2_ARRAY, "[bad]={11,12}");
        assertThrows(UnsupportedSQLOperationException.class,
                () -> new PostgreSQLInt2ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), pgArray));
    }
    
    @Test
    void assertGetColumnLengthWithMismatchedTextBoundsPgArray() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getArrayDelimiter(Oid.INT2_ARRAY)).thenReturn(',');
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT2_ARRAY)).thenReturn(Oid.INT2);
        PgArray pgArray = new PgArray(connection, Oid.INT2_ARRAY, "[0:5]={11,12}");
        assertThrows(UnsupportedSQLOperationException.class,
                () -> new PostgreSQLInt2ArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), pgArray));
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
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(20);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        new PostgreSQLInt2ArrayBinaryProtocolValue().write(payload, new short[0]);
        assertThat(byteBuf.readableBytes(), is(20));
        assertThat(byteBuf.readInt(), is(1));
        assertThat(byteBuf.readInt(), is(0));
        assertThat(byteBuf.readInt(), is(PostgreSQLBinaryColumnType.INT2.getValue()));
        assertThat(byteBuf.readInt(), is(0));
        assertThat(byteBuf.readInt(), is(1));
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
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(20);
        new PostgreSQLInt2ArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8), pgArray);
        assertThat(byteBuf.readableBytes(), is(20));
        assertThat(byteBuf.readInt(), is(1));
        assertThat(byteBuf.readInt(), is(0));
        assertThat(byteBuf.readInt(), is(PostgreSQLBinaryColumnType.INT2.getValue()));
        assertThat(byteBuf.readInt(), is(0));
        assertThat(byteBuf.readInt(), is(1));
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
    void assertWriteWithEmptyArrayExplicitBoundsPgArray() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getTypeInfo().getPGArrayElement(Oid.INT2_ARRAY)).thenReturn(Oid.INT2);
        PgArray pgArray = new PgArray(connection, Oid.INT2_ARRAY, "[1:0]={}");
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
}
