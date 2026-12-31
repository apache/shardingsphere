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

package org.apache.shardingsphere.database.protocol.mysql.packet.command.query.text;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.apache.shardingsphere.database.protocol.mysql.payload.MySQLPacketPayload;
import org.apache.shardingsphere.database.protocol.payload.PacketPayload;
import org.apache.shardingsphere.infra.exception.generic.UnknownSQLException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Blob;
import java.sql.Clob;
import java.sql.SQLException;
import java.sql.Time;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MySQLTextResultSetRowPacketTest {
    
    @Mock
    private MySQLPacketPayload payload;
    
    @Test
    void assertNewWithColumnCount() {
        when(payload.getByteBuf()).thenReturn(mock(ByteBuf.class));
        when(payload.readStringLenenc()).thenReturn("value_a", null, "value_c");
        assertThat(new MySQLTextResultSetRowPacket(payload, 3).getData(), is(Arrays.asList("value_a", null, "value_c")));
        verify(payload, times(3)).readStringLenenc();
    }
    
    @Test
    void assertNewWithNullMarker() {
        ByteBuf byteBuf = Unpooled.wrappedBuffer(new byte[]{1, 'a', (byte) 0xfb, 0, 1, 'b'});
        try {
            MySQLTextResultSetRowPacket actual = new MySQLTextResultSetRowPacket(new MySQLPacketPayload(byteBuf, StandardCharsets.UTF_8), 4);
            assertThat(actual.getData(), is(Arrays.asList("a", null, "", "b")));
            assertThat(byteBuf.readableBytes(), is(0));
        } finally {
            byteBuf.release();
        }
    }
    
    @Test
    void assertNewWithZeroColumnCount() {
        assertTrue(new MySQLTextResultSetRowPacket(payload, 0).getData().isEmpty());
        verify(payload, never()).readStringLenenc();
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("writeBasicValueArguments")
    void assertWriteBasicValue(final String name, final Object value, final boolean writeNullMarker, final String expectedStringValue, final byte[] expectedBytesValue) {
        new MySQLTextResultSetRowPacket(Collections.singletonList(value)).write((PacketPayload) payload);
        if (writeNullMarker) {
            verify(payload).writeInt1(0xfb);
        }
        if (null != expectedStringValue) {
            verify(payload).writeStringLenenc(expectedStringValue);
        }
        if (null != expectedBytesValue) {
            verify(payload).writeBytesLenenc(argThat(actual -> Arrays.equals(actual, expectedBytesValue)));
        }
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("writeTimestampArguments")
    void assertWriteTimestamp(final String name, final Timestamp value, final String expectedValue) {
        new MySQLTextResultSetRowPacket(Collections.singletonList(value)).write((PacketPayload) payload);
        verify(payload).writeStringLenenc(expectedValue);
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("writeLocalDateTimeArguments")
    void assertWriteLocalDateTime(final String name, final LocalDateTime value, final Locale locale, final String expectedValue) {
        ByteBuf byteBuf = Unpooled.buffer();
        Locale originalLocale = Locale.getDefault(Locale.Category.FORMAT);
        try {
            Locale.setDefault(Locale.Category.FORMAT, locale);
            new MySQLTextResultSetRowPacket(Collections.singletonList(value)).write((PacketPayload) new MySQLPacketPayload(byteBuf, StandardCharsets.UTF_8));
            byte[] expected = expectedValue.getBytes(StandardCharsets.UTF_8);
            assertThat((int) byteBuf.readUnsignedByte(), is(expected.length));
            byte[] actual = new byte[byteBuf.readableBytes()];
            byteBuf.readBytes(actual);
            assertThat(actual, is(expected));
        } finally {
            Locale.setDefault(Locale.Category.FORMAT, originalLocale);
            byteBuf.release();
        }
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("writeLocalTimeArguments")
    void assertWriteLocalTime(final String name, final LocalTime value, final String expectedValue) {
        new MySQLTextResultSetRowPacket(Collections.singletonList(value)).write((PacketPayload) payload);
        verify(payload).writeStringLenenc(expectedValue);
    }
    
    @Test
    void assertWriteBlob() throws SQLException, IOException {
        byte[] expected = {0x00, (byte) 0x80, (byte) 0xff, 0x41};
        InputStream inputStream = spy(new ByteArrayInputStream(expected));
        Blob blob = mock(Blob.class);
        when(blob.getBinaryStream()).thenReturn(inputStream);
        new MySQLTextResultSetRowPacket(Collections.singletonList(blob)).write((PacketPayload) payload);
        verify(payload).writeBytesLenenc(argThat(actual -> Arrays.equals(actual, expected)));
        verify(inputStream).close();
    }
    
    @Test
    void assertWriteBlobWithIOException() throws SQLException, IOException {
        IOException expectedCause = new IOException("read error");
        InputStream inputStream = spy(new InputStream() {
            
            @Override
            public int read() throws IOException {
                throw expectedCause;
            }
        });
        Blob blob = mock(Blob.class);
        when(blob.getBinaryStream()).thenReturn(inputStream);
        MySQLTextResultSetRowPacket packet = new MySQLTextResultSetRowPacket(Collections.singletonList(blob));
        UnknownSQLException actual = assertThrows(UnknownSQLException.class, () -> packet.write((PacketPayload) payload));
        assertThat(actual.getCause(), is(expectedCause));
        verify(inputStream).close();
        verify(payload, never()).writeBytesLenenc(any());
    }
    
    @Test
    void assertWriteBlobWithSQLException() throws SQLException {
        SQLException expectedCause = new SQLException("sql error");
        Blob blob = mock(Blob.class);
        when(blob.getBinaryStream()).thenThrow(expectedCause);
        UnknownSQLException actual = assertThrows(UnknownSQLException.class, () -> new MySQLTextResultSetRowPacket(Collections.singletonList(blob)).write((PacketPayload) payload));
        assertThat(actual.getCause(), is(expectedCause));
    }
    
    @Test
    void assertWriteClob() throws SQLException, IOException {
        String expected = "ASCII|中文|🙂|é|𝄞";
        Reader reader = spy(new StringReader(expected));
        Clob clob = mock(Clob.class);
        when(clob.getCharacterStream()).thenReturn(reader);
        new MySQLTextResultSetRowPacket(Collections.singletonList(clob)).write((PacketPayload) payload);
        verify(payload).writeStringLenenc(expected);
        verify(reader).close();
    }
    
    @Test
    void assertWriteClobWithIOException() throws SQLException, IOException {
        IOException expectedCause = new IOException("read error");
        Reader reader = spy(new StringReader("") {
            
            @Override
            public int read(final char[] chars, final int offset, final int length) throws IOException {
                throw expectedCause;
            }
        });
        Clob clob = mock(Clob.class);
        when(clob.getCharacterStream()).thenReturn(reader);
        MySQLTextResultSetRowPacket packet = new MySQLTextResultSetRowPacket(Collections.singletonList(clob));
        UnknownSQLException actual = assertThrows(UnknownSQLException.class, () -> packet.write((PacketPayload) payload));
        assertThat(actual.getCause(), is(expectedCause));
        verify(reader).close();
        verify(payload, never()).writeStringLenenc(anyString());
    }
    
    @Test
    void assertWriteClobWithSQLException() throws SQLException {
        SQLException expectedCause = new SQLException("sql error");
        Clob clob = mock(Clob.class);
        when(clob.getCharacterStream()).thenThrow(expectedCause);
        UnknownSQLException actual = assertThrows(UnknownSQLException.class, () -> new MySQLTextResultSetRowPacket(Collections.singletonList(clob)).write((PacketPayload) payload));
        assertThat(actual.getCause(), is(expectedCause));
    }
    
    private static Stream<Arguments> writeBasicValueArguments() {
        byte[] binary = new byte[]{1, 2, 3};
        Time withMilliseconds = Time.valueOf("11:22:33");
        withMilliseconds.setTime(withMilliseconds.getTime() + 123L);
        Time withTrailingMillisecondZero = Time.valueOf("11:22:33");
        withTrailingMillisecondZero.setTime(withTrailingMillisecondZero.getTime() + 120L);
        return Stream.of(
                Arguments.of("Null", null, true, null, null),
                Arguments.of("ByteArray", binary, false, null, binary),
                Arguments.of("BigDecimal", new BigDecimal("123.4500"), false, "123.4500", null),
                Arguments.of("BooleanTrue", Boolean.TRUE, false, null, new byte[]{1}),
                Arguments.of("BooleanFalse", Boolean.FALSE, false, null, new byte[]{0}),
                Arguments.of("TimeWithoutMilliseconds", Time.valueOf("11:22:33"), false, "11:22:33", null),
                Arguments.of("TimeWithoutTrailingMillisecondZero", withMilliseconds, false, "11:22:33.123", null),
                Arguments.of("TimeWithTrailingMillisecondZero", withTrailingMillisecondZero, false, "11:22:33.12", null),
                Arguments.of("DefaultToString", "value_a", false, "value_a", null));
    }
    
    private static Stream<Arguments> writeTimestampArguments() {
        Timestamp noNanos = Timestamp.valueOf("2024-05-01 11:22:33");
        Timestamp withMicros = Timestamp.valueOf("2024-05-01 11:22:33.123456");
        Timestamp withNanos = Timestamp.valueOf("2024-05-01 11:22:33.123456789");
        return Stream.of(
                Arguments.of("WithoutNanos", noNanos, noNanos.toString().split("\\.")[0]),
                Arguments.of("WithMicros", withMicros, withMicros.toString()),
                Arguments.of("WithNanos", withNanos, withNanos.toString()));
    }
    
    private static Stream<Arguments> writeLocalDateTimeArguments() {
        return Stream.of(
                Arguments.of("WithoutNanos", LocalDateTime.of(2024, 5, 1, 11, 22, 33), Locale.US, "2024-05-01 11:22:33"),
                Arguments.of("NoTrailingMicrosecondZero", LocalDateTime.of(2024, 5, 1, 11, 22, 33, 123456000), Locale.US, "2024-05-01 11:22:33.123456"),
                Arguments.of("WithTrailingMicrosecondZero", LocalDateTime.of(2024, 5, 1, 11, 22, 33, 123450000), Locale.US, "2024-05-01 11:22:33.12345"),
                Arguments.of("AllMicrosecondsZero", LocalDateTime.of(2024, 5, 1, 11, 22, 33, 1), Locale.US, "2024-05-01 11:22:33"),
                Arguments.of("FirstYearLeadingZeros", LocalDateTime.of(1, 1, 2, 3, 4, 5), Locale.US, "0001-01-02 03:04:05"),
                Arguments.of("LeadingMicrosecondZeros", LocalDateTime.of(2024, 5, 1, 11, 22, 33, 1000), Locale.US, "2024-05-01 11:22:33.000001"),
                Arguments.of("MaximumYearAndTruncatedNanos", LocalDateTime.of(9999, 12, 31, 23, 59, 59, 999999999), Locale.US, "9999-12-31 23:59:59.999999"),
                Arguments.of("ProlepticYearZero", LocalDateTime.of(0, 5, 1, 11, 22, 33, 123450000), Locale.US, "0001-05-01 11:22:33.12345"),
                Arguments.of("ArabicFractionFallback", LocalDateTime.of(0, 5, 1, 11, 22, 33, 123450000), Locale.forLanguageTag("ar-EG"), "0001-05-01 11:22:33.12345"),
                Arguments.of("NegativeYearSubmicrosecond", LocalDateTime.of(-1, 5, 1, 11, 22, 33, 1), Locale.US, "0002-05-01 11:22:33"),
                Arguments.of("ExtendedYearWithoutNanos", LocalDateTime.of(10000, 5, 1, 11, 22, 33), Locale.US, "+10000-05-01 11:22:33"),
                Arguments.of("ArabicFractionDigits", LocalDateTime.of(2024, 5, 1, 11, 22, 33, 123450000), Locale.forLanguageTag("ar-EG"), "2024-05-01 11:22:33.12345"),
                Arguments.of("PersianFractionDigits", LocalDateTime.of(2024, 5, 1, 11, 22, 33, 1000), Locale.forLanguageTag("fa-IR"), "2024-05-01 11:22:33.000001"),
                Arguments.of("ThaiSubmicrosecondDigits", LocalDateTime.of(2024, 5, 1, 11, 22, 33, 1), Locale.forLanguageTag("th-TH-u-nu-thai"), "2024-05-01 11:22:33"));
    }
    
    private static Stream<Arguments> writeLocalTimeArguments() {
        return Stream.of(
                Arguments.of("WithoutNanos", LocalTime.of(11, 22, 33), "11:22:33"),
                Arguments.of("NoTrailingMicrosecondZero", LocalTime.of(11, 22, 33, 123456000), "11:22:33.123456"),
                Arguments.of("WithTrailingMicrosecondZero", LocalTime.of(11, 22, 33, 123450000), "11:22:33.12345"),
                Arguments.of("AllMicrosecondsZero", LocalTime.of(11, 22, 33, 1), "11:22:33"));
    }
}
