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
import io.netty.buffer.ByteBufUtil;
import org.apache.shardingsphere.database.protocol.postgresql.packet.ByteBufTestUtils;
import org.apache.shardingsphere.database.protocol.postgresql.payload.PostgreSQLPacketPayload;
import org.apache.shardingsphere.infra.exception.external.sql.type.wrapper.SQLWrapperException;
import org.apache.shardingsphere.infra.exception.generic.UnsupportedSQLOperationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedConstruction;
import org.postgresql.core.BaseConnection;
import org.postgresql.core.Encoding;
import org.postgresql.core.Oid;
import org.postgresql.jdbc.PgArray;
import org.postgresql.util.PGobject;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.sql.Array;
import java.sql.SQLException;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PostgreSQLTextArrayBinaryProtocolValueTest {
    
    @Test
    void assertGetColumnLength() {
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLTextArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), "val"));
    }
    
    @Test
    void assertReadEmptyArray() throws SQLException {
        PGobject expected = new PGobject();
        expected.setType("text[]");
        expected.setValue("{}");
        assertThat(new PostgreSQLTextArrayBinaryProtocolValue().read(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), 20), is(expected));
    }
    
    @Test
    void assertReadWithElements() throws SQLException {
        int parameterValueLength = 30;
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(parameterValueLength, parameterValueLength + 10);
        byteBuf.writeZero(20);
        byteBuf.writeInt(1);
        byteBuf.writeCharSequence("a", StandardCharsets.UTF_8);
        byteBuf.writeInt(1);
        byteBuf.writeCharSequence("b", StandardCharsets.UTF_8);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        PGobject expected = new PGobject();
        expected.setType("text[]");
        expected.setValue("{\"a\",\"b\"}");
        assertThat(new PostgreSQLTextArrayBinaryProtocolValue().read(payload, parameterValueLength), is(expected));
        assertThat(byteBuf.readerIndex(), is(parameterValueLength));
    }
    
    @Test
    void assertReadWithNullElement() throws SQLException {
        int parameterValueLength = 34;
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(parameterValueLength, parameterValueLength + 10);
        byteBuf.writeZero(20);
        byteBuf.writeInt(1);
        byteBuf.writeCharSequence("a", StandardCharsets.UTF_8);
        byteBuf.writeInt(-1);
        byteBuf.writeInt(1);
        byteBuf.writeCharSequence("b", StandardCharsets.UTF_8);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        PGobject expected = new PGobject();
        expected.setType("text[]");
        expected.setValue("{\"a\",NULL,\"b\"}");
        assertThat(new PostgreSQLTextArrayBinaryProtocolValue().read(payload, parameterValueLength), is(expected));
        assertThat(byteBuf.readerIndex(), is(parameterValueLength));
    }
    
    @Test
    void assertReadWithLiteralNullElement() throws SQLException {
        int parameterValueLength = 28;
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(parameterValueLength, parameterValueLength + 10);
        byteBuf.writeZero(20);
        byteBuf.writeInt(4);
        byteBuf.writeCharSequence("NULL", StandardCharsets.UTF_8);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        PGobject expected = new PGobject();
        expected.setType("text[]");
        expected.setValue("{\"NULL\"}");
        assertThat(new PostgreSQLTextArrayBinaryProtocolValue().read(payload, parameterValueLength), is(expected));
        assertThat(byteBuf.readerIndex(), is(parameterValueLength));
    }
    
    @Test
    void assertReadWithEscapedElements() throws SQLException {
        int parameterValueLength = 34;
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(parameterValueLength, parameterValueLength + 10);
        byteBuf.writeZero(20);
        byteBuf.writeInt(3);
        byteBuf.writeCharSequence("a\\b", StandardCharsets.UTF_8);
        byteBuf.writeInt(3);
        byteBuf.writeCharSequence("a\"b", StandardCharsets.UTF_8);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        PGobject expected = new PGobject();
        expected.setType("text[]");
        expected.setValue("{\"a\\\\b\",\"a\\\"b\"}");
        assertThat(new PostgreSQLTextArrayBinaryProtocolValue().read(payload, parameterValueLength), is(expected));
        assertThat(byteBuf.readerIndex(), is(parameterValueLength));
    }
    
    @Test
    void assertReadWithIncompleteElement() throws SQLException {
        int parameterValueLength = 29;
        ByteBuf byteBuf = ByteBufTestUtils.createByteBuf(parameterValueLength, parameterValueLength + 10);
        byteBuf.writeZero(20);
        byteBuf.writeInt(1);
        byteBuf.writeCharSequence("a", StandardCharsets.UTF_8);
        byteBuf.writeInt(5);
        PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(byteBuf, StandardCharsets.UTF_8);
        Object actual = new PostgreSQLTextArrayBinaryProtocolValue().read(payload, parameterValueLength);
        PGobject expected = new PGobject();
        expected.setType("text[]");
        expected.setValue("{\"a\"}");
        assertThat(actual, is(expected));
        assertThat(byteBuf.readerIndex(), is(parameterValueLength));
    }
    
    @Test
    void assertReadWhenSetValueThrowSQLException() {
        try (MockedConstruction<PGobject> ignored = mockConstruction(PGobject.class, (mock, context) -> doThrow(new SQLException("failed")).when(mock).setValue(anyString()))) {
            PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8);
            assertThrows(SQLWrapperException.class, () -> new PostgreSQLTextArrayBinaryProtocolValue().read(payload, 20));
        }
    }
    
    @Test
    void assertWrite() {
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLTextArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), "val"));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("encodedArrays")
    void assertGetColumnLengthWithElements(final String name, final Object[] value, final Charset charset, final String expectedHex) {
        int actual = new PostgreSQLTextArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, charset), value);
        assertThat(actual, is(expectedHex.length() / 2));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("encodedArrays")
    void assertWriteWithElements(final String name, final Object[] value, final Charset charset, final String expectedHex) {
        ByteBuf actual = ByteBufTestUtils.createByteBuf(128);
        try {
            new PostgreSQLTextArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(actual, charset), value);
            assertThat(ByteBufUtil.hexDump(actual), is(expectedHex));
        } finally {
            actual.release();
        }
    }
    
    private static Stream<Arguments> encodedArrays() {
        return Stream.of(
                Arguments.of("empty", new String[0], StandardCharsets.UTF_8, "000000000000000000000019"),
                Arguments.of("text", new String[]{"a", "b"}, StandardCharsets.UTF_8, "000000010000000000000019000000020000000100000001610000000162"),
                Arguments.of("null_and_empty", new String[]{null, "NULL", ""}, StandardCharsets.UTF_8, "0000000100000001000000190000000300000001ffffffff000000044e554c4c00000000"),
                Arguments.of("unicode", new String[]{"中", "😀"}, StandardCharsets.UTF_8, "000000010000000000000019000000020000000100000003e4b8ad00000004f09f9880"),
                Arguments.of("client_encoding", new String[]{"é"}, StandardCharsets.ISO_8859_1, "000000010000000000000019000000010000000100000001e9"),
                Arguments.of("object_array", new Object[]{"x", null}, StandardCharsets.UTF_8, "00000001000000010000001900000002000000010000000178ffffffff"),
                Arguments.of("literal_delimiters", new String[]{"a\\b", "a\"b", "{x}", "a,b"}, StandardCharsets.UTF_8,
                        "000000010000000000000019000000040000000100000003615c6200000003612262000000037b787d00000003612c62"));
    }
    
    @Test
    void assertWriteWithJdbcArray() throws SQLException {
        Array value = mock(Array.class);
        when(value.getBaseTypeName()).thenReturn("text");
        when(value.getArray()).thenReturn(new String[]{"a"});
        ByteBuf actual = ByteBufTestUtils.createByteBuf(25);
        try {
            new PostgreSQLTextArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(actual, StandardCharsets.UTF_8), value);
            assertThat(ByteBufUtil.hexDump(actual), is("00000001000000000000001900000001000000010000000161"));
            verify(value, never()).free();
        } finally {
            actual.release();
        }
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("textArrayBounds")
    void assertWriteWithTextArrayBounds(final String text, final int expectedLowerBound) throws SQLException {
        BaseConnection connection = mockTextArrayConnection();
        when(connection.getTypeInfo().getArrayDelimiter(Oid.TEXT_ARRAY)).thenReturn(',');
        PgArray value = new PgArray(connection, Oid.TEXT_ARRAY, text);
        ByteBuf actual = ByteBufTestUtils.createByteBuf(30);
        try {
            new PostgreSQLTextArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(actual, StandardCharsets.UTF_8), value);
            assertThat(actual.getInt(16), is(expectedLowerBound));
            assertThat(actual.getInt(12), is(2));
            assertThat(ByteBufUtil.hexDump(actual, 20, 10), is("00000001610000000162"));
        } finally {
            actual.release();
        }
    }
    
    private static Stream<Arguments> textArrayBounds() {
        return Stream.of(Arguments.of("{a,b}", 1), Arguments.of("[0:1]={a,b}", 0), Arguments.of("[-2:-1]={a,b}", -2));
    }
    
    @Test
    void assertWriteWithBinaryArrayBounds() throws SQLException {
        BaseConnection connection = mockTextArrayConnection();
        when(connection.getEncoding()).thenReturn(Encoding.getJVMEncoding("UTF-8"));
        byte[] expected = ByteBufUtil.decodeHexDump("00000001000000000000001900000002fffffffd00000001610000000162");
        PgArray value = new PgArray(connection, Oid.TEXT_ARRAY, expected);
        ByteBuf actual = ByteBufTestUtils.createByteBuf(expected.length);
        try {
            new PostgreSQLTextArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(actual, StandardCharsets.UTF_8), value);
            assertThat(ByteBufUtil.hexDump(actual), is(ByteBufUtil.hexDump(expected)));
        } finally {
            actual.release();
        }
    }
    
    @Test
    void assertWriteWithEmptyPgArray() throws SQLException {
        byte[] expected = ByteBufUtil.decodeHexDump("000000000000000000000019");
        PgArray value = new PgArray(mockTextArrayConnection(), Oid.TEXT_ARRAY, expected);
        ByteBuf actual = ByteBufTestUtils.createByteBuf(expected.length);
        try {
            new PostgreSQLTextArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(actual, StandardCharsets.UTF_8), value);
            assertThat(ByteBufUtil.hexDump(actual), is(ByteBufUtil.hexDump(expected)));
        } finally {
            actual.release();
        }
    }
    
    private BaseConnection mockTextArrayConnection() throws SQLException {
        BaseConnection result = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(result.getTypeInfo().getPGArrayElement(Oid.TEXT_ARRAY)).thenReturn(Oid.TEXT);
        when(result.getTypeInfo().getPGType(Oid.TEXT)).thenReturn("text");
        return result;
    }
    
    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("nonTextArrays")
    void assertRejectNonTextJdbcArray(final String type, final Object[] elements) throws SQLException {
        Array value = mock(Array.class);
        when(value.getBaseTypeName()).thenReturn(type);
        when(value.getArray()).thenReturn(elements);
        PostgreSQLTextArrayBinaryProtocolValue codec = new PostgreSQLTextArrayBinaryProtocolValue();
        ByteBuf buffer = ByteBufTestUtils.createByteBuf(32);
        try {
            PostgreSQLPacketPayload payload = new PostgreSQLPacketPayload(buffer, StandardCharsets.UTF_8);
            assertThrows(UnsupportedSQLOperationException.class, () -> codec.getColumnLength(payload, value));
            assertThrows(UnsupportedSQLOperationException.class, () -> codec.write(payload, value));
            assertThrows(UnsupportedSQLOperationException.class, () -> codec.writeWithLength(payload, value));
            assertThat(buffer.writerIndex(), is(0));
            verify(value, never()).getArray();
        } finally {
            buffer.release();
        }
    }
    
    private static Stream<Arguments> nonTextArrays() {
        return Stream.of(Arguments.of("varchar", new String[]{"a"}), Arguments.of("jsonb", new String[]{"1"}),
                Arguments.of("int4", new Integer[0]), Arguments.of("int4", new Integer[]{null}));
    }
    
    @ParameterizedTest(name = "unsupported_{index}")
    @MethodSource("unsupportedArrays")
    void assertGetColumnLengthWithUnsupportedArray(final Object value) {
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLTextArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), value));
    }
    
    @ParameterizedTest(name = "unsupported_{index}")
    @MethodSource("unsupportedArrays")
    void assertWriteWithUnsupportedArray(final Object value) {
        ByteBuf actual = ByteBufTestUtils.createByteBuf(32);
        try {
            assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLTextArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(actual, StandardCharsets.UTF_8), value));
            assertThat(actual.writerIndex(), is(0));
        } finally {
            actual.release();
        }
    }
    
    private static Stream<Arguments> unsupportedArrays() {
        return Stream.of(
                Arguments.of((Object) new int[]{1}),
                Arguments.of((Object) new Object[]{1}),
                Arguments.of((Object) new String[][]{{"a"}}),
                Arguments.of((Object) new String[][]{null}),
                Arguments.of((Object) new String[0][]),
                Arguments.of((Object) new Object[]{new String[]{"a"}}));
    }
    
    @Test
    void assertGetColumnLengthWithJdbcFailure() throws SQLException {
        Array value = mock(Array.class);
        when(value.getBaseTypeName()).thenReturn("text");
        SQLException expected = new SQLException("array unavailable");
        when(value.getArray()).thenThrow(expected);
        SQLWrapperException actual = assertThrows(SQLWrapperException.class,
                () -> new PostgreSQLTextArrayBinaryProtocolValue().getColumnLength(new PostgreSQLPacketPayload(null, StandardCharsets.UTF_8), value));
        assertThat(actual.getCause(), sameInstance(expected));
    }
    
    @Test
    void assertWriteWithJdbcFailure() throws SQLException {
        Array value = mock(Array.class);
        when(value.getBaseTypeName()).thenReturn("text");
        SQLException expected = new SQLException("array unavailable");
        when(value.getArray()).thenThrow(expected);
        ByteBuf buffer = ByteBufTestUtils.createByteBuf(32);
        try {
            SQLWrapperException actual = assertThrows(SQLWrapperException.class,
                    () -> new PostgreSQLTextArrayBinaryProtocolValue().write(new PostgreSQLPacketPayload(buffer, StandardCharsets.UTF_8), value));
            assertThat(actual.getCause(), sameInstance(expected));
            assertThat(buffer.writerIndex(), is(0));
        } finally {
            buffer.release();
        }
    }
}
