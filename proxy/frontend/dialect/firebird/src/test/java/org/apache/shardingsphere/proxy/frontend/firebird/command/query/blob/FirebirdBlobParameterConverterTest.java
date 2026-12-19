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

package org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.apache.shardingsphere.database.exception.core.exception.SQLDialectException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.BlobFilterNotFoundException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.BlobTruncationException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.ConversionErrorException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.DateTimeRangeExceededException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidTimeZoneException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.MalformedStringException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.NumericOutOfRangeException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.ParameterConversionException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.StringTruncationException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.TransliterationFailedException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.UnsupportedBlobFilterException;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdBatchColumnDescriptor;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdParseBatchBlr;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.prepare.FirebirdReturnColumnPacket;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereColumn;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.firebirdsql.gds.BlrConstants;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;

import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.sql.Types;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.MonthDay;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Collections;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

class FirebirdBlobParameterConverterTest {
    
    private static final int NONE = 0;
    
    private static final int UTF8 = 4;
    
    private static final int WIN1251 = 52;
    
    private static final Charset WIN1251_CHARSET = Charset.forName("windows-1251");
    
    @Test
    void assertIsReadOnMoveToOtherType() {
        assertTrue(new FirebirdBlobParameterConverter(UTF8).isReadOnMove(createField(0, NONE), createParameter(Types.VARCHAR, 20)));
    }
    
    @Test
    void assertIsReadOnMoveToOtherCharset() {
        assertTrue(new FirebirdBlobParameterConverter(UTF8).isReadOnMove(createField(1, WIN1251), createBlobParameter(1)));
    }
    
    @Test
    void assertIsReadOnMoveWithoutJavaCharset() {
        assertTrue(new FirebirdBlobParameterConverter(UTF8).isReadOnMove(createField(1, 19), createBlobParameter(1)));
    }
    
    @Test
    void assertIsReadOnMoveToTextSubtype() {
        assertTrue(new FirebirdBlobParameterConverter(UTF8).isReadOnMove(createField(2, UTF8), createBlobParameter(1)));
    }
    
    @Test
    void assertIsReadOnMoveToOtherSubtype() {
        assertTrue(new FirebirdBlobParameterConverter(UTF8).isReadOnMove(createField(1, UTF8), createBlobParameter(2)));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("blobValidationArguments")
    void assertIsReadOnMoveForValidation(final String name, final FirebirdBatchColumnDescriptor field) {
        assertTrue(new FirebirdBlobParameterConverter(UTF8).isReadOnMove(field, createBlobParameter(1)));
    }
    
    private static Stream<Arguments> blobValidationArguments() {
        return Stream.of(
                Arguments.of("none_charset", createField(1, NONE)),
                Arguments.of("binary_charset", createField(1, 1)),
                Arguments.of("untyped_blob", createField(0, NONE)),
                Arguments.of("untyped_blob_with_ignored_charset", createField(0, UTF8)));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("blobIdMoveArguments")
    void assertIsReadOnMoveWithBlobIdMove(final String name, final FirebirdBatchColumnDescriptor field, final FirebirdReturnColumnPacket parameter, final int connectionCharsetId) {
        assertFalse(new FirebirdBlobParameterConverter(connectionCharsetId).isReadOnMove(field, parameter));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("textBlobArguments")
    void assertConvertToTextBlob(final String name, final FirebirdBatchColumnDescriptor field, final byte[] content, final int connectionCharsetId, final Object expected) {
        assertThat(new FirebirdBlobParameterConverter(connectionCharsetId).convert(content, field, createBlobParameter(1)), is(expected));
    }
    
    @Test
    void assertConvertToBinaryBlob() {
        byte[] content = "Привет".getBytes(WIN1251_CHARSET);
        assertThat(new FirebirdBlobParameterConverter(UTF8).convert(content, createField(1, WIN1251), createBlobParameter(0)), sameInstance(content));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("textArguments")
    void assertConvertToText(final String name, final FirebirdBatchColumnDescriptor field, final byte[] content, @Nullable final Integer length, final String expected) {
        assertThat(new FirebirdBlobParameterConverter(UTF8).convert(content, field, createParameter(Types.VARCHAR, length)), is(expected));
    }
    
    @Test
    void assertConvertToTextWithoutConnectionCharset() {
        byte[] content = {(byte) 0xFF, 'a'};
        assertThat((byte[]) new FirebirdBlobParameterConverter(NONE).convert(content, createField(1, NONE), createParameter(Types.VARCHAR, 20)), is(content));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("octetsArguments")
    void assertConvertToOctets(final String name, final FirebirdBatchColumnDescriptor field, final byte[] content, final FirebirdReturnColumnPacket parameter, final byte[] expected) {
        assertThat(new FirebirdBlobParameterConverter(UTF8).convert(content, field, parameter), is(expected));
    }
    
    private static Stream<Arguments> octetsArguments() {
        return Stream.of(
                Arguments.of("varbinary_control_bytes", createField(0, NONE), new byte[]{'A', 0, '\n', 'B'}, createParameter(Types.VARBINARY, 10), new byte[]{'A', 0, '\n', 'B'}),
                Arguments.of("binary_non_utf8", createField(0, NONE), new byte[]{(byte) 0xFF, 0}, createParameter(Types.BINARY, 2), new byte[]{(byte) 0xFF, 0}),
                Arguments.of("text_blob_unknown_length", createField(1, WIN1251), new byte[]{(byte) 0xC0}, createParameter(Types.VARBINARY, null), new byte[]{(byte) 0xC0}),
                Arguments.of("excess_zero_padding", createField(0, NONE), new byte[]{'A', 0, 0}, createParameter(Types.BINARY, 2), new byte[]{'A', 0}));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource({"numberArguments", "dateTimeArguments"})
    void assertConvertToScalar(final String name, final int dataType, final String value, final Object expected) {
        assertThat(new FirebirdBlobParameterConverter(UTF8).convert(value.getBytes(StandardCharsets.US_ASCII), createField(1, UTF8), createParameter(dataType, null)), is(expected));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("scaledNumberArguments")
    void assertConvertToScaledNumber(final String scenario, final int dataType, final int precision, final String value, final String expected) {
        FirebirdReturnColumnPacket parameter = createScaledParameter(dataType, precision);
        Object actual = new FirebirdBlobParameterConverter(UTF8).convert(value.getBytes(StandardCharsets.US_ASCII), createField(1, UTF8), parameter);
        assertThat(actual, is(new BigDecimal(expected)));
    }
    
    private static FirebirdReturnColumnPacket createScaledParameter(final int dataType, final int precision) {
        ShardingSphereColumn column = new ShardingSphereColumn("foo_col", dataType, false, false, true, true, false, true);
        return new FirebirdReturnColumnPacket(Collections.emptyList(), 1, createTable(), column, null, null, null, precision, false, null, 2);
    }
    
    private static Stream<Arguments> scaledNumberArguments() {
        return Stream.of(
                Arguments.of("short_minimum", Types.NUMERIC, 4, "-327.68", "-327.68"),
                Arguments.of("short_zero_tail", Types.NUMERIC, 4, "327.6700", "327.67"),
                Arguments.of("short_hex", Types.NUMERIC, 4, "0xFFFF", "-1.00"),
                Arguments.of("short_rounding", Types.NUMERIC, 4, "-1.235", "-1.24"),
                Arguments.of("decimal_minimum_width", Types.DECIMAL, 4, "12.3456", "12.35"),
                Arguments.of("long_exponent", Types.NUMERIC, 9, "1.25e2", "125.00"),
                Arguments.of("int64", Types.NUMERIC, 18, "92233720368547758.07", "92233720368547758.07"),
                Arguments.of("int128", Types.DECIMAL, 38, "92233720368547758.085", "92233720368547758.09"));
    }
    
    private static Stream<Arguments> numberArguments() {
        return Stream.of(
                Arguments.of("integer", Types.INTEGER, "231", 231),
                Arguments.of("rounded_up", Types.INTEGER, "2.5", 3),
                Arguments.of("rounded_down_negative", Types.INTEGER, "-2.5", -3),
                Arguments.of("exponent", Types.INTEGER, "1.5e1", 15),
                Arguments.of("positive_exponent", Types.INTEGER, "1e3", 1000),
                Arguments.of("spaces", Types.INTEGER, " 12 ", 12),
                Arguments.of("signed", Types.INTEGER, "+7", 7),
                Arguments.of("fraction_zeros", Types.INTEGER, "1.00000000000", 1),
                Arguments.of("minimum", Types.INTEGER, "-2147483648", Integer.MIN_VALUE),
                Arguments.of("hex", Types.INTEGER, "0xFFFFFFFF", -1),
                Arguments.of("small_integer_hex", Types.SMALLINT, "0xFFFF", (short) -1),
                Arguments.of("small_integer", Types.SMALLINT, "32767", Short.MAX_VALUE),
                Arguments.of("big_integer_hex", Types.BIGINT, "0xFFFFFFFF", 4294967295L),
                Arguments.of("big_integer_minimum", Types.BIGINT, "-9223372036854775808", Long.MIN_VALUE),
                Arguments.of("double_exponent", Types.DOUBLE, "1.5e1", 15D),
                Arguments.of("signed_double", Types.DOUBLE, "  -.125E+2  ", -12.5D),
                Arguments.of("negative_exponent", Types.DOUBLE, "+12.e-2", 0.12D),
                Arguments.of("double_signed_zero", Types.DOUBLE, "-0 ", -0D),
                Arguments.of("double_exponent_limit", Types.DOUBLE, "1e308", 1e308D),
                Arguments.of("float_fraction", Types.FLOAT, ".125", 0.125F),
                Arguments.of("real", Types.REAL, "-3", -3F),
                Arguments.of("decimal_hex", Types.NUMERIC, "0xFF", BigDecimal.valueOf(255L)),
                Arguments.of("empty_hex", Types.NUMERIC, "0x ", BigDecimal.ZERO),
                Arguments.of("decimal_hex_negative", Types.DECIMAL, "0xFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF", BigDecimal.valueOf(-1L)),
                Arguments.of("wide_numeric", Types.NUMERIC, "10000000000000000000", new BigDecimal("10000000000000000000")),
                Arguments.of("wide_decimal", Types.DECIMAL, "9223372036854775808.05", new BigDecimal("9223372036854775808.05")),
                Arguments.of("wide_exponent", Types.DECIMAL, "1e38", new BigDecimal("1e38")),
                Arguments.of("decimal_max", Types.NUMERIC, "170141183460469231731687303715884105727.0", new BigDecimal("170141183460469231731687303715884105727")),
                Arguments.of("decimal_zero_tail", Types.NUMERIC, "99999999999999999999999999999999999999.0", new BigDecimal("99999999999999999999999999999999999999")),
                Arguments.of("decimal", Types.DECIMAL, " -123.450 ", new BigDecimal("-123.450")),
                Arguments.of("numeric", Types.NUMERIC, "2.75e-2", new BigDecimal("0.0275")));
    }
    
    private static Stream<Arguments> dateTimeArguments() {
        return Stream.of(
                Arguments.of("day_first", Types.DATE, "31.12.2024", LocalDate.of(2024, 12, 31)),
                Arguments.of("month_first", Types.DATE, "2/29/2024", LocalDate.of(2024, 2, 29)),
                Arguments.of("year_first", Types.DATE, "2024-01-02", LocalDate.of(2024, 1, 2)),
                Arguments.of("year_first_dotted", Types.DATE, "2024.1.2", LocalDate.of(2024, 1, 2)),
                Arguments.of("month_name", Types.DATE, " 31 - dec - 2024 ", LocalDate.of(2024, 12, 31)),
                Arguments.of("month_name_first", Types.DATE, "February 29 2024", LocalDate.of(2024, 2, 29)),
                Arguments.of("time", Types.TIME, "8:09", LocalTime.of(8, 9)),
                Arguments.of("time_precision", Types.TIME, "23:59:59.9999", LocalTime.of(23, 59, 59, 999900000)),
                Arguments.of("time_colon_fraction", Types.TIME, "12:34:56:7890", LocalTime.of(12, 34, 56, 789000000)),
                Arguments.of("empty_seconds", Types.TIME, "12:34:", LocalTime.of(12, 34)),
                Arguments.of("empty_fraction", Types.TIME, "12:34:56.", LocalTime.of(12, 34, 56)),
                Arguments.of("timestamp", Types.TIMESTAMP, "31.12.2024 12:01:02.321", LocalDateTime.of(2024, 12, 31, 12, 1, 2, 321000000)),
                Arguments.of("midnight", Types.TIMESTAMP, "2024-01-01", LocalDateTime.of(2024, 1, 1, 0, 0)),
                Arguments.of("midnight_offset", Types.TIMESTAMP_WITH_TIMEZONE, "2024-01-15 +02:00", OffsetDateTime.of(2024, 1, 15, 0, 0, 0, 0, ZoneOffset.ofHours(2))),
                Arguments.of("time_offset", Types.TIME_WITH_TIMEZONE, "08:05:01.2 +02:00", OffsetTime.of(8, 5, 1, 200000000, ZoneOffset.ofHours(2))),
                Arguments.of("short_offset", Types.TIME_WITH_TIMEZONE, "08:05 est", OffsetTime.of(8, 5, 0, 0, ZoneOffset.ofHours(-5))),
                Arguments.of("mountain_offset", Types.TIME_WITH_TIMEZONE, "08:05 MST", OffsetTime.of(8, 5, 0, 0, ZoneOffset.ofHours(-7))),
                Arguments.of("hawaii_offset", Types.TIME_WITH_TIMEZONE, "08:05 HST", OffsetTime.of(8, 5, 0, 0, ZoneOffset.ofHours(-10))),
                Arguments.of("short_region", Types.TIMESTAMP_WITH_TIMEZONE, "2024-01-15 12:00 PST", ZonedDateTime.of(2024, 1, 15, 12, 0, 0, 0, ZoneId.of("America/Los_Angeles"))),
                Arguments.of("region_alias", Types.TIMESTAMP_WITH_TIMEZONE, "2024-01-15 12:00 ROC", ZonedDateTime.of(2024, 1, 15, 12, 0, 0, 0, ZoneId.of("Asia/Taipei"))),
                Arguments.of("timestamp_region", Types.TIMESTAMP_WITH_TIMEZONE, "2024-01-15 12:00 Europe/Paris", ZonedDateTime.of(2024, 1, 15, 12, 0, 0, 0, ZoneId.of("Europe/Paris"))),
                Arguments.of("timestamp_offset", Types.TIMESTAMP_WITH_TIMEZONE, "2024-02-29 12:34:56 -03:30", OffsetDateTime.of(2024, 2, 29, 12, 34, 56, 0, ZoneOffset.ofHoursMinutes(-3, -30))));
    }
    
    /**
     * Only this case needs a summer date. AutoMockExtension would mock Clock for the entire class, including the other date and time literals.
     */
    @Test
    void assertConvertTimeInAnotherTimeZone() {
        Clock clock = Clock.fixed(Instant.parse("2024-07-01T12:00:00Z"), ZoneOffset.UTC);
        LocalTime expected = LocalDateTime.ofInstant(Instant.parse("2024-07-01T16:00:00Z"), ZoneId.systemDefault()).toLocalTime();
        try (MockedStatic<Clock> mockedClock = mockStatic(Clock.class, CALLS_REAL_METHODS)) {
            mockedClock.when(Clock::systemDefaultZone).thenReturn(clock);
            Object actual = new FirebirdBlobParameterConverter(UTF8).convert("12:00 America/New_York".getBytes(StandardCharsets.US_ASCII), createField(1, UTF8), createParameter(Types.TIME, null));
            assertThat(actual, is(expected));
        }
    }
    
    @Test
    void assertConvertDateWithOmittedYear() {
        Object actual = new FirebirdBlobParameterConverter(UTF8).convert("31.12.".getBytes(StandardCharsets.US_ASCII), createField(1, UTF8), createParameter(Types.DATE, null));
        assertThat(MonthDay.from((LocalDate) actual), is(MonthDay.of(12, 31)));
    }
    
    @Test
    void assertConvertTodayToTimestampWithTimeZone() {
        Object actual = new FirebirdBlobParameterConverter(UTF8).convert("TODAY".getBytes(StandardCharsets.US_ASCII), createField(1, UTF8), createParameter(Types.TIMESTAMP_WITH_TIMEZONE, null));
        assertThat(((ZonedDateTime) actual).withZoneSameInstant(ZoneOffset.UTC).toLocalTime(), is(LocalTime.MIDNIGHT));
    }
    
    @Test
    void assertConvertNowToTime() {
        Object actual = new FirebirdBlobParameterConverter(UTF8).convert("NOW".getBytes(StandardCharsets.US_ASCII), createField(1, UTF8), createParameter(Types.TIME, null));
        assertThat(((LocalTime) actual).getNano() % 1000000, is(0));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("booleanArguments")
    void assertConvertToBoolean(final String name, final String value, final boolean expected) {
        boolean actual = (boolean) new FirebirdBlobParameterConverter(UTF8).convert(value.getBytes(StandardCharsets.US_ASCII), createField(1, UTF8), createParameter(Types.BOOLEAN, null));
        if (expected) {
            assertTrue(actual);
        } else {
            assertFalse(actual);
        }
    }
    
    private static Stream<Arguments> booleanArguments() {
        return Stream.of(
                Arguments.of("true", "TRUE", true),
                Arguments.of("false", "FALSE", false),
                Arguments.of("mixed_case", "TrUe", true),
                Arguments.of("ascii_whitespace", " \t\n\013\f\rFaLsE\r\f\013\n\t ", false));
    }
    
    @ParameterizedTest
    @MethodSource("invalidBooleanArguments")
    void assertConvertWithInvalidBoolean(final String value, final String expectedValue) {
        ParameterConversionException actual = assertThrows(ParameterConversionException.class,
                () -> new FirebirdBlobParameterConverter(UTF8).convert(value.getBytes(StandardCharsets.US_ASCII), createField(1, UTF8), createParameter(Types.BOOLEAN, null)));
        assertThat(((ConversionErrorException) actual.getConversionError()).getValue(), is(expectedValue));
    }
    
    private static Stream<Arguments> invalidBooleanArguments() {
        return Stream.of(
                Arguments.of("garbage", "garbage"),
                Arguments.of("1", "1"),
                Arguments.of("0", "0"),
                Arguments.of("", ""),
                Arguments.of("TRUE\0", "TRUE#x00"),
                Arguments.of("\037FALSE", "#x1fFALSE"));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidScalarArguments")
    void assertConvertWithInvalidScalar(final String name, final int dataType, final String value) {
        ParameterConversionException actual = assertThrows(ParameterConversionException.class,
                () -> new FirebirdBlobParameterConverter(UTF8).convert(value.getBytes(StandardCharsets.US_ASCII), createField(1, UTF8), createParameter(dataType, null)));
        assertThat(((ConversionErrorException) actual.getConversionError()).getValue(), is(value));
    }
    
    private static Stream<Arguments> invalidScalarArguments() {
        return Stream.of(
                Arguments.of("double_suffix", Types.DOUBLE, "1d"),
                Arguments.of("empty_double", Types.DOUBLE, ""),
                Arguments.of("float_suffix", Types.FLOAT, "1f"),
                Arguments.of("not_a_number", Types.DOUBLE, "NaN"),
                Arguments.of("infinite", Types.DOUBLE, "Infinity"),
                Arguments.of("hex_float", Types.REAL, "0x1.0p0"),
                Arguments.of("empty_mantissa", Types.DOUBLE, "-.e1"),
                Arguments.of("second_point", Types.DOUBLE, "1.2.3"),
                Arguments.of("missing_exponent", Types.DOUBLE, "1e+"),
                Arguments.of("inner_space", Types.DOUBLE, "1 2"),
                Arguments.of("decimal_suffix", Types.DECIMAL, "1d"),
                Arguments.of("invalid_decimal_hex", Types.DECIMAL, "0xAFG"),
                Arguments.of("invalid_leap_day", Types.DATE, "2023-02-29"),
                Arguments.of("invalid_day", Types.DATE, "31.04.2024"),
                Arguments.of("mixed_separators", Types.DATE, "2024/01-31"),
                Arguments.of("day_first_slash", Types.DATE, "31/12/2024"),
                Arguments.of("invalid_month", Types.DATE, "10-Marchx-2024"),
                Arguments.of("year_without_day", Types.DATE, "2024-01"),
                Arguments.of("missing_year_before_zone", Types.TIMESTAMP, "12/31 +02:00"),
                Arguments.of("invalid_date_keyword", Types.DATE, "TODAYX"),
                Arguments.of("date_with_time", Types.DATE, "2024-01-01 12:00"),
                Arguments.of("invalid_hour", Types.TIME, "24:00"),
                Arguments.of("missing_minutes", Types.TIME, "12"),
                Arguments.of("invalid_seconds", Types.TIME, "12:34:xx"),
                Arguments.of("invalid_second", Types.TIMESTAMP, "2024-12-31 23:59:60"),
                Arguments.of("too_many_fractions", Types.TIME, "12:00:00.12345"));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidTimeZoneArguments")
    void assertConvertWithInvalidTimeZone(final String name, final int dataType, final String value, final String expectedTimeZone) {
        ParameterConversionException actual = assertThrows(ParameterConversionException.class,
                () -> new FirebirdBlobParameterConverter(UTF8).convert(value.getBytes(StandardCharsets.US_ASCII), createField(1, UTF8), createParameter(dataType, null)));
        assertThat(((InvalidTimeZoneException) actual.getConversionError()).getTimeZone(), is(expectedTimeZone));
    }
    
    private static Stream<Arguments> invalidTimeZoneArguments() {
        return Stream.of(
                Arguments.of("invalid_offset", Types.TIME_WITH_TIMEZONE, "08:05:01 +14:01", "+14:01"),
                Arguments.of("offset_before_hour", Types.TIME, "24:00 +15:00", "+15:00"),
                Arguments.of("region_before_day", Types.TIMESTAMP, "2024-02-31 12:00 Z", "Z"),
                Arguments.of("invalid_minutes", Types.TIMESTAMP_WITH_TIMEZONE, "2024-01-15 -1:60", "-01:60"),
                Arguments.of("missing_minutes", Types.TIME, "08:05 +03", "+03"),
                Arguments.of("unknown_region", Types.TIMESTAMP, "2024-01-15 12:00 Pacific/Foo", "Pacific/Foo"),
                Arguments.of("java_offset", Types.TIME, "08:05 UTC+01:00", "UTC+01:00"),
                Arguments.of("java_region", Types.TIMESTAMP_WITH_TIMEZONE, "2024-01-15 12:00 UT", "UT"),
                Arguments.of("java_utc", Types.TIME_WITH_TIMEZONE, "08:05 Z", "Z"));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("failedConversionArguments")
    void assertConvertWithUnconvertibleBlob(final String name, final FirebirdBatchColumnDescriptor field, final byte[] content, final FirebirdReturnColumnPacket parameter,
                                            final int connectionCharsetId, final Class<? extends SQLDialectException> expectedErrorType) {
        ParameterConversionException actual = assertThrows(ParameterConversionException.class, () -> new FirebirdBlobParameterConverter(connectionCharsetId).convert(content, field, parameter));
        assertThat(actual.getConversionError(), isA(expectedErrorType));
    }
    
    @Test
    void assertConvertWithStringTruncation() {
        byte[] content = "this-value-is-longer-than-twenty".getBytes(StandardCharsets.UTF_8);
        ParameterConversionException actual = assertThrows(ParameterConversionException.class,
                () -> new FirebirdBlobParameterConverter(UTF8).convert(content, createField(1, UTF8), createParameter(Types.VARCHAR, 20)));
        StringTruncationException actualError = (StringTruncationException) actual.getConversionError();
        assertThat(actualError.getExpectedLength(), is(20));
        assertThat(actualError.getActualLength(), is(32));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("conversionErrorArguments")
    void assertConvertWithConversionError(final String name, final byte[] content, final String expectedValue) {
        ParameterConversionException actual = assertThrows(ParameterConversionException.class,
                () -> new FirebirdBlobParameterConverter(UTF8).convert(content, createField(1, NONE), createParameter(Types.INTEGER, null)));
        assertThat(((ConversionErrorException) actual.getConversionError()).getValue(), is(expectedValue));
    }
    
    private static Stream<Arguments> blobIdMoveArguments() {
        return Stream.of(
                Arguments.of("text_blob_in_connection_charset", createField(1, UTF8), createBlobParameter(1), UTF8),
                Arguments.of("text_blob_in_dynamic_charset", createField(1, 127), createBlobParameter(1), UTF8),
                Arguments.of("text_blob_without_connection_charset", createField(1, WIN1251), createBlobParameter(1), NONE),
                Arguments.of("untyped_blob_without_connection_charset", createField(0, NONE), createBlobParameter(1), NONE),
                Arguments.of("same_non_text_subtype", createField(2, WIN1251), createBlobParameter(2), UTF8),
                Arguments.of("binary_blob_parameter", createField(1, WIN1251), createBlobParameter(0), UTF8));
    }
    
    private static FirebirdReturnColumnPacket createBlobParameter(final int subType) {
        ShardingSphereColumn column = new ShardingSphereColumn("foo_col", Types.BLOB, false, false, true, true, false, true);
        return new FirebirdReturnColumnPacket(Collections.emptyList(), 1, createTable(), column, null, null, null, null, true, subType);
    }
    
    private static Stream<Arguments> textBlobArguments() {
        String largeUtf8Text = String.join("", Collections.nCopies(65535, "a")) + "😀";
        return Stream.of(
                Arguments.of("transliterated", createField(1, WIN1251), "Привет".getBytes(WIN1251_CHARSET), UTF8, "Привет"),
                Arguments.of("validated_none_charset", createField(1, NONE), "é".getBytes(StandardCharsets.UTF_8), UTF8, "é".getBytes(StandardCharsets.UTF_8)),
                Arguments.of("validated_binary_charset", createField(1, 1), "é".getBytes(StandardCharsets.UTF_8), UTF8, "é".getBytes(StandardCharsets.UTF_8)),
                Arguments.of("validated_ascii", createField(1, NONE), new byte[]{'a'}, 2, new byte[]{'a'}),
                Arguments.of("sjis_native_single_byte", createField(1, NONE), new byte[]{(byte) 0xFF}, 5, new byte[]{(byte) 0xFF}),
                Arguments.of("big5_native_single_byte", createField(1, NONE), new byte[]{(byte) 0xFF}, 56, new byte[]{(byte) 0xFF}),
                Arguments.of("sjis_native_pair", createField(1, NONE), new byte[]{(byte) 0x81, 0x7F}, 5, new byte[]{(byte) 0x81, 0x7F}),
                Arguments.of("euc_native_pair", createField(1, NONE), new byte[]{(byte) 0x81, 0x7F}, 6, new byte[]{(byte) 0x81, 0x7F}),
                Arguments.of("ksc_native_pair", createField(1, NONE), new byte[]{(byte) 0x81, 0x7F}, 44, new byte[]{(byte) 0x81, 0x7F}),
                Arguments.of("big5_native_pair", createField(1, NONE), new byte[]{(byte) 0x81, 0x7F}, 56, new byte[]{(byte) 0x81, 0x7F}),
                Arguments.of("gb2312_native_pair", createField(1, NONE), new byte[]{(byte) 0xA1, (byte) 0xA1}, 57, new byte[]{(byte) 0xA1, (byte) 0xA1}),
                Arguments.of("large_validated_utf8", createField(1, NONE), largeUtf8Text.getBytes(StandardCharsets.UTF_8), UTF8, largeUtf8Text.getBytes(StandardCharsets.UTF_8)),
                Arguments.of("none_to_single_byte_charset", createField(1, NONE), new byte[]{(byte) 0x98}, WIN1251, new byte[]{(byte) 0x98}),
                Arguments.of("none_to_information_only_charset", createField(1, NONE), new byte[]{(byte) 0xFF}, 19, new byte[]{(byte) 0xFF}),
                Arguments.of("none_to_unchecked_ucs2", createField(1, NONE), new byte[]{(byte) 0xFF}, 8, new byte[]{(byte) 0xFF}),
                Arguments.of("other_subtype_binary_connection", createField(2, NONE), new byte[]{'a', 'b'}, 1, new byte[]{'a', 'b'}),
                Arguments.of("connection_charset", createField(1, UTF8), "Привет".getBytes(StandardCharsets.UTF_8), UTF8, "Привет".getBytes(StandardCharsets.UTF_8)),
                Arguments.of("malformed_connection_charset", createField(1, UTF8), new byte[]{(byte) 0xFF}, UTF8, new byte[]{(byte) 0xFF}),
                Arguments.of("malformed_dynamic_charset", createField(1, 127), new byte[]{(byte) 0xFF}, UTF8, new byte[]{(byte) 0xFF}),
                Arguments.of("unmappable_connection_charset", createField(1, WIN1251), new byte[]{(byte) 0x98}, WIN1251, new byte[]{(byte) 0x98}),
                Arguments.of("without_connection_charset", createField(1, WIN1251), "Привет".getBytes(WIN1251_CHARSET), NONE, "Привет".getBytes(WIN1251_CHARSET)),
                Arguments.of("malformed_none_connection", createField(1, UTF8), new byte[]{(byte) 0xFF}, NONE, new byte[]{(byte) 0xFF}),
                Arguments.of("malformed_binary_connection", createField(1, UTF8), new byte[]{(byte) 0xFF}, 1, new byte[]{(byte) 0xFF}),
                Arguments.of("unmappable_none_connection", createField(1, WIN1251), new byte[]{(byte) 0x98}, NONE, new byte[]{(byte) 0x98}),
                Arguments.of("information_only_connection_charset", createField(1, 19), new byte[]{(byte) 0xC3, (byte) 0xA9}, 19, new byte[]{(byte) 0xC3, (byte) 0xA9}));
    }
    
    private static Stream<Arguments> textArguments() {
        return Stream.of(
                Arguments.of("connection_charset", createField(1, UTF8), "short".getBytes(StandardCharsets.UTF_8), 20, "short"),
                Arguments.of("transliterated", createField(1, WIN1251), "Привет".getBytes(WIN1251_CHARSET), 20, "Привет"),
                Arguments.of("trailing_spaces", createField(1, UTF8), "abc   ".getBytes(StandardCharsets.UTF_8), 4, "abc "),
                Arguments.of("unknown_length", createField(1, UTF8), "this-value-is-longer-than-twenty".getBytes(StandardCharsets.UTF_8), null, "this-value-is-longer-than-twenty"),
                Arguments.of("empty", createField(1, UTF8), new byte[0], 20, ""),
                Arguments.of("untyped_blob_text_filter", createField(0, NONE), new byte[]{'a', '\n', 'b', (byte) 0xC3, (byte) 0xA9, 0x01, '\t', 0x7F, 'z'}, 20, "ab...\t.z"),
                Arguments.of("quad", createQuadField(), "quad".getBytes(StandardCharsets.US_ASCII), 20, "quad"));
    }
    
    private static FirebirdBatchColumnDescriptor createQuadField() {
        return parseField(Unpooled.buffer().writeByte(BlrConstants.blr_quad).writeByte(0));
    }
    
    private static Stream<Arguments> failedConversionArguments() {
        byte[] malformedLarge = (String.join("", Collections.nCopies(65535, "a")) + "😀x").getBytes(StandardCharsets.UTF_8);
        malformedLarge[malformedLarge.length - 1] = (byte) 0xFF;
        return Stream.of(
                Arguments.of("malformed_text", createField(1, UTF8), new byte[]{(byte) 0xFF, (byte) 0xFE}, createParameter(Types.VARCHAR, 20), UTF8, MalformedStringException.class),
                Arguments.of("transliteration", createField(1, UTF8), "中".getBytes(StandardCharsets.UTF_8), createParameter(Types.VARCHAR, 20), WIN1251, TransliterationFailedException.class),
                Arguments.of("unsupported_blob_charset", createField(1, 19), new byte[]{(byte) 0xC3, (byte) 0xA9}, createBlobParameter(1), UTF8, UnsupportedBlobFilterException.class),
                Arguments.of("malformed_none_charset", createField(1, NONE), new byte[]{(byte) 0xFF}, createBlobParameter(1), UTF8, MalformedStringException.class),
                Arguments.of("incomplete_binary_charset", createField(1, 1), new byte[]{'a', (byte) 0xD0}, createBlobParameter(1), UTF8, MalformedStringException.class),
                Arguments.of("malformed_untyped_blob", createField(0, NONE), new byte[]{(byte) 0xFF}, createBlobParameter(1), UTF8, MalformedStringException.class),
                Arguments.of("malformed_untyped_blob_with_ignored_charset", createField(0, UTF8), new byte[]{(byte) 0xFF}, createBlobParameter(1), UTF8, MalformedStringException.class),
                Arguments.of("malformed_ascii", createField(1, NONE), new byte[]{(byte) 0xFF}, createBlobParameter(1), 2, MalformedStringException.class),
                Arguments.of("sjis_truncated_lead", createField(1, NONE), new byte[]{(byte) 0x80}, createBlobParameter(1), 5, MalformedStringException.class),
                Arguments.of("euc_truncated_lead", createField(1, NONE), new byte[]{(byte) 0xFF}, createBlobParameter(1), 6, MalformedStringException.class),
                Arguments.of("ksc_truncated_lead", createField(1, NONE), new byte[]{(byte) 0xFF}, createBlobParameter(1), 44, MalformedStringException.class),
                Arguments.of("big5_truncated_lead", createField(1, NONE), new byte[]{(byte) 0xA1}, createBlobParameter(1), 56, MalformedStringException.class),
                Arguments.of("gb2312_truncated_lead", createField(1, NONE), new byte[]{(byte) 0xA1}, createBlobParameter(1), 57, MalformedStringException.class),
                Arguments.of("gb2312_bad_lead", createField(1, NONE), new byte[]{(byte) 0x81, 0x7F}, createBlobParameter(1), 57, MalformedStringException.class),
                Arguments.of("gb2312_bad_tail", createField(1, NONE), new byte[]{(byte) 0xA1, (byte) 0x80}, createBlobParameter(1), 57, MalformedStringException.class),
                Arguments.of("malformed_large_suffix", createField(1, NONE), malformedLarge, createBlobParameter(1), UTF8, MalformedStringException.class),
                Arguments.of("internal_blob_filter", createField(2, UTF8), new byte[]{'a', 'b'}, createBlobParameter(1), UTF8, UnsupportedBlobFilterException.class),
                Arguments.of("missing_blob_filter", createField(4, UTF8), new byte[]{'a', 'b'}, createBlobParameter(1), UTF8, BlobFilterNotFoundException.class),
                Arguments.of("non_text_blob_filter", createField(1, UTF8), new byte[]{'a', 'b'}, createBlobParameter(2), UTF8, BlobFilterNotFoundException.class),
                Arguments.of("malformed_blob_suffix", createField(1, UTF8), new byte[]{'a', (byte) 0xFF}, createBlobParameter(1), WIN1251, TransliterationFailedException.class),
                Arguments.of("incomplete_blob_suffix", createField(1, UTF8), new byte[]{'a', (byte) 0xD0}, createBlobParameter(1), WIN1251, TransliterationFailedException.class),
                Arguments.of("malformed_integer_suffix", createField(1, UTF8), new byte[]{'1', (byte) 0xFF}, createParameter(Types.INTEGER, null), UTF8, TransliterationFailedException.class),
                Arguments.of("integer_transliteration", createField(1, UTF8), "é".getBytes(StandardCharsets.UTF_8), createParameter(Types.INTEGER, null), UTF8, TransliterationFailedException.class),
                Arguments.of("blob_truncation", createField(1, UTF8), new byte[65536], createParameter(Types.VARCHAR, null), UTF8, BlobTruncationException.class),
                Arguments.of("octets_blob_truncation", createField(0, NONE), new byte[65536], createParameter(Types.VARBINARY, null), UTF8, BlobTruncationException.class),
                Arguments.of("octets_nonzero_overflow", createField(0, NONE), new byte[]{'A', ' ', 0}, createParameter(Types.VARBINARY, 1), UTF8, StringTruncationException.class),
                Arguments.of("internal_filter", createField(2, NONE), new byte[]{1}, createParameter(Types.VARCHAR, 20), UTF8, UnsupportedBlobFilterException.class),
                Arguments.of("missing_filter", createField(4, NONE), new byte[]{1}, createParameter(Types.VARCHAR, 20), UTF8, BlobFilterNotFoundException.class),
                Arguments.of("double_overflow", createField(1, UTF8), "2e308".getBytes(StandardCharsets.US_ASCII), createParameter(Types.DOUBLE, null), UTF8, NumericOutOfRangeException.class),
                Arguments.of("double_underflow", createField(1, UTF8), "1e-309".getBytes(StandardCharsets.US_ASCII), createParameter(Types.DOUBLE, null), UTF8, NumericOutOfRangeException.class),
                Arguments.of("float_overflow", createField(1, UTF8), "3.5e38".getBytes(StandardCharsets.US_ASCII), createParameter(Types.FLOAT, null), UTF8, NumericOutOfRangeException.class),
                Arguments.of("short_mantissa", createField(1, UTF8), "12.3456".getBytes(StandardCharsets.US_ASCII), createScaledParameter(Types.NUMERIC, 4), UTF8, NumericOutOfRangeException.class),
                Arguments.of("short_scale", createField(1, UTF8), "328".getBytes(StandardCharsets.US_ASCII), createScaledParameter(Types.NUMERIC, 4), UTF8, NumericOutOfRangeException.class),
                Arguments.of("decimal_scale", createField(1, UTF8), "21474837".getBytes(StandardCharsets.US_ASCII), createScaledParameter(Types.DECIMAL, 4), UTF8, NumericOutOfRangeException.class),
                Arguments.of("int64_scale", createField(1, UTF8), "1e17".getBytes(StandardCharsets.US_ASCII), createScaledParameter(Types.NUMERIC, 18), UTF8, NumericOutOfRangeException.class),
                Arguments.of("int128_scale", createField(1, UTF8), "2e36".getBytes(StandardCharsets.US_ASCII), createScaledParameter(Types.DECIMAL, 38), UTF8, NumericOutOfRangeException.class),
                Arguments.of("numeric_overflow", createField(1, UTF8), "1e100".getBytes(StandardCharsets.US_ASCII), createParameter(Types.NUMERIC, null), UTF8, NumericOutOfRangeException.class),
                Arguments.of("decimal_overflow", createField(1, UTF8), "2e38".getBytes(StandardCharsets.US_ASCII), createParameter(Types.DECIMAL, null), UTF8, NumericOutOfRangeException.class),
                Arguments.of("date_range", createField(1, UTF8), "0000-01-01".getBytes(StandardCharsets.US_ASCII), createParameter(Types.DATE, null), UTF8, DateTimeRangeExceededException.class),
                Arguments.of("date_underflow", createField(1, UTF8), "0001-01-00".getBytes(StandardCharsets.US_ASCII), createParameter(Types.DATE, null), UTF8, DateTimeRangeExceededException.class),
                Arguments.of("date_overflow", createField(1, UTF8), "9999-12-32".getBytes(StandardCharsets.US_ASCII), createParameter(Types.DATE, null), UTF8, DateTimeRangeExceededException.class),
                Arguments.of("timestamp_range", createField(1, UTF8), "0000-01-01".getBytes(StandardCharsets.US_ASCII), createParameter(Types.TIMESTAMP, null), UTF8,
                        DateTimeRangeExceededException.class),
                Arguments.of("mantissa_overflow", createField(1, UTF8), "170141183460469231731687303715884105728".getBytes(StandardCharsets.US_ASCII), createParameter(Types.NUMERIC, null), UTF8,
                        NumericOutOfRangeException.class),
                Arguments.of("integer_overflow", createField(1, UTF8), "2147483648".getBytes(StandardCharsets.US_ASCII), createParameter(Types.INTEGER, null), UTF8, NumericOutOfRangeException.class),
                Arguments.of("fraction_overflow", createField(1, UTF8), "1.23456789012".getBytes(StandardCharsets.US_ASCII), createParameter(Types.INTEGER, null), UTF8,
                        NumericOutOfRangeException.class),
                Arguments.of("exponent_overflow", createField(1, UTF8), "1e3276".getBytes(StandardCharsets.US_ASCII), createParameter(Types.BIGINT, null), UTF8, NumericOutOfRangeException.class),
                Arguments.of("scale_overflow", createField(1, UTF8), "400e2".getBytes(StandardCharsets.US_ASCII), createParameter(Types.SMALLINT, null), UTF8, NumericOutOfRangeException.class));
    }
    
    private static Stream<Arguments> conversionErrorArguments() {
        return Stream.of(
                Arguments.of("letters", "from-blobs".getBytes(StandardCharsets.US_ASCII), "from-blobs"),
                Arguments.of("empty", new byte[0], ""),
                Arguments.of("inner_space", "12 3".getBytes(StandardCharsets.US_ASCII), "12 3"),
                Arguments.of("hex_with_space", "0x7FFFFFFF ".getBytes(StandardCharsets.US_ASCII), "0x7FFFFFFF "),
                Arguments.of("hex_digit", "0x1G".getBytes(StandardCharsets.US_ASCII), "0x1G"),
                Arguments.of("exponent_without_digits", "1e".getBytes(StandardCharsets.US_ASCII), "1e"),
                Arguments.of("second_point", "1.2.3".getBytes(StandardCharsets.US_ASCII), "1.2.3"),
                Arguments.of("unprintable", new byte[]{'1', 0x01, (byte) 0xD0}, "1#x01#xd0"));
    }
    
    private static FirebirdBatchColumnDescriptor createField(final int subType, final int charsetId) {
        return parseField(Unpooled.buffer().writeByte(BlrConstants.blr_blob2).writeShortLE(subType).writeShortLE(charsetId));
    }
    
    private static FirebirdBatchColumnDescriptor parseField(final ByteBuf fieldBlr) {
        ByteBuf blr = Unpooled.buffer().writeByte(BlrConstants.blr_version5).writeByte(BlrConstants.blr_begin).writeByte(BlrConstants.blr_message).writeByte(0).writeShortLE(2)
                .writeBytes(fieldBlr).writeByte(BlrConstants.blr_short).writeByte(0).writeByte(BlrConstants.blr_end).writeByte(BlrConstants.blr_eoc);
        return FirebirdParseBatchBlr.parse(blr, blr.readableBytes()).getFields().get(0);
    }
    
    private static FirebirdReturnColumnPacket createParameter(final int dataType, @Nullable final Integer length) {
        ShardingSphereColumn column = new ShardingSphereColumn("foo_col", dataType, false, false, true, true, false, true);
        return new FirebirdReturnColumnPacket(Collections.emptyList(), 1, createTable(), column, null, null, null, length, false, null);
    }
    
    private static ShardingSphereTable createTable() {
        return new ShardingSphereTable("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
    }
}
