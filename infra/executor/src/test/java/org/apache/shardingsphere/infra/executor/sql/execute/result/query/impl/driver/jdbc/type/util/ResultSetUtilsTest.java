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

package org.apache.shardingsphere.infra.executor.sql.execute.result.query.impl.driver.jdbc.type.util;

import com.google.common.primitives.Ints;
import com.google.common.primitives.Longs;
import com.google.common.primitives.Shorts;
import org.apache.shardingsphere.infra.exception.kernel.data.UnsupportedDataTypeConversionException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.Serializable;
import java.math.BigDecimal;
import java.net.MalformedURLException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.Time;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Month;
import java.time.OffsetDateTime;
import java.time.temporal.TemporalAccessor;
import java.util.Date;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResultSetUtilsTest {
    
    @Test
    void assertConvertNullType() {
        assertThrows(SQLException.class, () -> ResultSetUtils.convertValue(null, null));
    }
    
    @Test
    void assertConvertObjectValue() throws SQLException {
        Object object = new Object();
        assertThat(ResultSetUtils.convertValue(object, String.class), is(object.toString()));
    }
    
    @Test
    void assertConvertNullValue() throws SQLException {
        assertFalse((boolean) ResultSetUtils.convertValue(null, boolean.class));
        assertThat(ResultSetUtils.convertValue(null, byte.class), is((byte) 0));
        assertThat(ResultSetUtils.convertValue(null, short.class), is((short) 0));
        assertThat(ResultSetUtils.convertValue(null, int.class), is(0));
        assertThat(ResultSetUtils.convertValue(null, long.class), is(0L));
        assertThat(ResultSetUtils.convertValue(null, double.class), is(0.0D));
        assertThat(ResultSetUtils.convertValue(null, float.class), is(0.0F));
        assertThat(ResultSetUtils.convertValue(null, String.class), is((Object) null));
        assertThat(ResultSetUtils.convertValue(null, Object.class), is((Object) null));
        assertThat(ResultSetUtils.convertValue(null, BigDecimal.class), is((Object) null));
        assertThat(ResultSetUtils.convertValue(null, Date.class), is((Object) null));
    }
    
    @Test
    void assertConvertLocalDateTimeValue() throws SQLException {
        LocalDateTime localDateTime = LocalDateTime.of(2021, Month.DECEMBER, 23, 19, 30);
        assertThat(ResultSetUtils.convertValue(localDateTime, Object.class), is(localDateTime));
        assertThat(ResultSetUtils.convertValue(localDateTime, Timestamp.class), is(Timestamp.valueOf(localDateTime)));
        assertThat(ResultSetUtils.convertValue(localDateTime, String.class), is("2021-12-23T19:30"));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("dateTimeArguments")
    void assertConvertDateTimeValue(final String name, final Object value, final Class<?> type, final Object expected) throws SQLException {
        assertThat(ResultSetUtils.convertValue(value, type), is(expected));
    }
    
    private static Stream<Arguments> dateTimeArguments() {
        LocalDateTime localDateTime = LocalDateTime.of(2021, Month.DECEMBER, 23, 19, 30, 45, 123456000);
        Timestamp timestamp = Timestamp.valueOf(localDateTime);
        java.sql.Date expectedDate = java.sql.Date.valueOf("2021-12-23");
        Time expectedTime = new Time(Time.valueOf("19:30:45").getTime() + 123);
        return Stream.of(
                Arguments.of("local-date-time-to-sql-date", localDateTime, java.sql.Date.class, expectedDate),
                Arguments.of("local-date-time-to-time", localDateTime, Time.class, expectedTime),
                Arguments.of("local-date-time-to-local-date", localDateTime, LocalDate.class, localDateTime.toLocalDate()),
                Arguments.of("local-date-time-to-local-time", localDateTime, LocalTime.class, localDateTime.toLocalTime()),
                Arguments.of("timestamp-to-sql-date", timestamp, java.sql.Date.class, expectedDate),
                Arguments.of("timestamp-to-time", timestamp, Time.class, expectedTime));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("localTimeArguments")
    void assertConvertTimeValue(final String name, final LocalTime value, final Class<?> type, final Object expected) throws SQLException {
        Object actual = ResultSetUtils.convertTimeValue(value, type);
        assertThat(actual, isA(expected.getClass()));
        assertThat(actual, is(expected));
    }
    
    private static Stream<Arguments> localTimeArguments() {
        LocalTime value = LocalTime.of(12, 34, 56, 123456000);
        return Stream.of(
                Arguments.of("local-time", value, LocalTime.class, value),
                Arguments.of("time", value, Time.class, new Time(Time.valueOf("12:34:56").getTime() + 123)),
                Arguments.of("timestamp", value, Timestamp.class, Timestamp.valueOf("1970-01-01 12:34:56.123456")),
                Arguments.of("sql-date", value, java.sql.Date.class, new java.sql.Date(Time.valueOf("12:34:56").getTime() + 123)),
                Arguments.of("local-date", value, LocalDate.class, LocalDate.of(1970, 1, 1)),
                Arguments.of("string", value, String.class, "12:34:56.123456"),
                Arguments.of("string-minutes", LocalTime.of(12, 34), String.class, "12:34:00"),
                Arguments.of("string-midnight", LocalTime.MIDNIGHT, String.class, "00:00:00"),
                Arguments.of("string-trailing-zero", LocalTime.of(12, 34, 56, 123450000), String.class, "12:34:56.12345"));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("unsupportedLocalTimeArguments")
    void assertConvertLocalTimeWithUnsupportedType(final String name, final Class<?> type) {
        assertThrows(SQLFeatureNotSupportedException.class, () -> ResultSetUtils.convertValue(LocalTime.NOON, type));
    }
    
    private static Stream<Arguments> unsupportedLocalTimeArguments() {
        return Stream.of(Arguments.of("integer", Integer.class), Arguments.of("boolean-wrapper", Boolean.class), Arguments.of("bytes", byte[].class));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("assignableLocalTimeArguments")
    void assertConvertLocalTimeWithAssignableType(final String name, final Class<?> type) throws SQLException {
        LocalTime expected = LocalTime.of(12, 34);
        assertThat(ResultSetUtils.convertValue(expected, type), sameInstance(expected));
    }
    
    private static Stream<Arguments> assignableLocalTimeArguments() {
        return Stream.of(Arguments.of("serializable", Serializable.class), Arguments.of("temporal-accessor", TemporalAccessor.class), Arguments.of("comparable", Comparable.class));
    }
    
    @Test
    void assertConvertLocalTimeToBooleanAtNoon() throws SQLException {
        assertTrue((Boolean) ResultSetUtils.convertValue(LocalTime.NOON, boolean.class));
    }
    
    @Test
    void assertConvertLocalTimeToBooleanAtMidnight() throws SQLException {
        assertFalse((Boolean) ResultSetUtils.convertValue(LocalTime.MIDNIGHT, boolean.class));
    }
    
    @Test
    void assertConvertValueWithLegacyTimeToLocalTime() {
        assertThrows(UnsupportedDataTypeConversionException.class, () -> ResultSetUtils.convertValue(Time.valueOf("12:34:56"), LocalTime.class));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("unsupportedSqlTimeArguments")
    void assertConvertTimeValueWithUnsupportedType(final String name, final Class<?> type) {
        assertThrows(UnsupportedDataTypeConversionException.class, () -> ResultSetUtils.convertTimeValue(LocalTime.NOON, type));
    }
    
    private static Stream<Arguments> unsupportedSqlTimeArguments() {
        return Stream.of(
                Arguments.of("object", Object.class),
                Arguments.of("integer", Integer.class),
                Arguments.of("primitive-boolean", boolean.class),
                Arguments.of("temporal-accessor", TemporalAccessor.class));
    }
    
    @Test
    void assertConvertTimeToTimestamp() throws SQLException {
        Time value = new Time(Time.valueOf("12:34:56").getTime() + 123);
        Object actual = ResultSetUtils.convertValue(value, Timestamp.class);
        assertThat(actual, isA(Timestamp.class));
        assertThat(actual, is(Timestamp.valueOf("1970-01-01 12:34:56.123")));
    }
    
    @Test
    void assertConvertTimestampValue() throws SQLException {
        LocalDateTime localDateTime = LocalDateTime.of(2021, Month.DECEMBER, 23, 19, 30);
        Timestamp timestamp = Timestamp.valueOf(localDateTime);
        assertThat(ResultSetUtils.convertValue(timestamp, LocalDateTime.class), is(localDateTime));
        assertThat(ResultSetUtils.convertValue(timestamp, LocalDate.class), is(LocalDate.of(2021, Month.DECEMBER, 23)));
        assertThat(ResultSetUtils.convertValue(timestamp, LocalTime.class), is(LocalTime.of(19, 30)));
        assertThat(ResultSetUtils.convertValue(timestamp, OffsetDateTime.class), isA(OffsetDateTime.class));
        assertThat(ResultSetUtils.convertValue(timestamp, String.class), isA(String.class));
        assertThat(ResultSetUtils.convertValue(timestamp, Object.class), is(timestamp));
    }
    
    @Test
    void assertConvertURLValue() throws SQLException, MalformedURLException {
        assertThat(ResultSetUtils.convertValue("https://shardingsphere.apache.org/", URL.class), is(new URL("https://shardingsphere.apache.org/")));
        assertThrows(UnsupportedDataTypeConversionException.class, () -> ResultSetUtils.convertValue("no-exist:shardingsphere.apache.org/", URL.class));
    }
    
    @Test
    void assertConvertNumberValue() throws SQLException {
        assertThat(ResultSetUtils.convertValue("1", String.class), is("1"));
        assertTrue((boolean) ResultSetUtils.convertValue(-1, boolean.class));
        assertTrue((boolean) ResultSetUtils.convertValue(1, boolean.class));
        assertFalse((boolean) ResultSetUtils.convertValue(-2, boolean.class));
        assertThat(ResultSetUtils.convertValue((byte) 1, byte.class), is((byte) 1));
        assertThat(ResultSetUtils.convertValue((short) 1, short.class), is((short) 1));
        assertThat(ResultSetUtils.convertValue(new BigDecimal("1"), int.class), is(1));
        assertThat(ResultSetUtils.convertValue(new BigDecimal("1"), long.class), is(1L));
        assertThat(ResultSetUtils.convertValue(new BigDecimal("1"), double.class), is(1.0D));
        assertThat(ResultSetUtils.convertValue(new BigDecimal("1"), float.class), is(1.0F));
        assertThat(ResultSetUtils.convertValue(new BigDecimal("1"), BigDecimal.class), is(new BigDecimal("1")));
        assertThat(ResultSetUtils.convertValue((short) 1, BigDecimal.class), is(new BigDecimal("1")));
        assertThat(ResultSetUtils.convertValue(new Date(0L), Date.class), is(new Date(0L)));
        assertThat(ResultSetUtils.convertValue((short) 1, Object.class), is(Short.valueOf("1")));
        assertThat(ResultSetUtils.convertValue((short) 1, String.class), is("1"));
        assertThat(ResultSetUtils.convertValue(1, Byte.class), is(Byte.valueOf("1")));
        assertThat(ResultSetUtils.convertValue(1, Short.class), is(Short.valueOf("1")));
        assertThat(ResultSetUtils.convertValue(1, Long.class), is(Long.valueOf("1")));
        assertThat(ResultSetUtils.convertValue(1, Double.class), is(Double.valueOf("1")));
        assertThat(ResultSetUtils.convertValue(1, Float.class), is(Float.valueOf("1")));
        assertThrows(UnsupportedDataTypeConversionException.class, () -> ResultSetUtils.convertValue(1, Date.class));
    }
    
    @Test
    void assertConvertStringToInteger() {
        assertThrows(SQLFeatureNotSupportedException.class, () -> ResultSetUtils.convertValue("123", Integer.class));
    }
    
    @Test
    void assertConvertDateValue() throws SQLException {
        Date now = new Date();
        assertThat(ResultSetUtils.convertValue(now, Date.class), is(now));
        assertThat(ResultSetUtils.convertValue(now, java.sql.Date.class), is(now));
        assertThat(ResultSetUtils.convertValue(now, Time.class), is(now));
        assertThat(ResultSetUtils.convertValue(now, Timestamp.class), is(new Timestamp(now.getTime())));
        assertThat(ResultSetUtils.convertValue(now, String.class), is(now.toString()));
        assertThrows(UnsupportedDataTypeConversionException.class, () -> ResultSetUtils.convertValue(new Date(), int.class));
    }
    
    @Test
    void assertConvertByteArrayValueSuccess() throws SQLException {
        byte[] bytesValue = {};
        assertThat(ResultSetUtils.convertValue(bytesValue, byte.class), is(bytesValue));
        assertThat(ResultSetUtils.convertValue(new byte[]{(byte) 1}, byte.class), is((byte) 1));
        assertThat(ResultSetUtils.convertValue(Shorts.toByteArray((short) 1), short.class), is((short) 1));
        assertThat(ResultSetUtils.convertValue(Ints.toByteArray(1), int.class), is(1));
        assertThat(ResultSetUtils.convertValue(Longs.toByteArray(1L), long.class), is(1L));
        assertThat(ResultSetUtils.convertValue(Longs.toByteArray(1L), double.class), is(1.0D));
        assertThat(ResultSetUtils.convertValue(Longs.toByteArray(1L), float.class), is(1.0F));
        assertThat(ResultSetUtils.convertValue(Longs.toByteArray(1L), BigDecimal.class), is(new BigDecimal("1")));
    }
    
    @Test
    void assertConvertBooleanValue() throws SQLException {
        assertTrue((boolean) ResultSetUtils.convertValue(true, boolean.class));
        assertFalse((boolean) ResultSetUtils.convertValue("", boolean.class));
        assertFalse((boolean) ResultSetUtils.convertValue("-2", boolean.class));
        assertTrue((boolean) ResultSetUtils.convertValue("1", boolean.class));
        assertTrue((boolean) ResultSetUtils.convertValue("t", boolean.class));
        assertTrue((boolean) ResultSetUtils.convertValue("y", boolean.class));
    }
    
    @Test
    void assertConvertValueWithMismatchedValueAndConvertType() {
        assertThrows(SQLFeatureNotSupportedException.class, () -> ResultSetUtils.convertValue(new ResultSetUtilsTest(), Date.class));
    }
    
    @Test
    void assertConvertBigDecimalValue() {
        assertThat(ResultSetUtils.convertBigDecimalValue(12, false, 0), is(BigDecimal.valueOf(12L)));
        assertThat(ResultSetUtils.convertBigDecimalValue("12", false, 0), is(BigDecimal.valueOf(12L)));
        assertThat(ResultSetUtils.convertBigDecimalValue(BigDecimal.valueOf(12), false, 0), is(BigDecimal.valueOf(12)));
        assertNull(ResultSetUtils.convertBigDecimalValue(null, false, 0));
        assertThat(ResultSetUtils.convertBigDecimalValue("12.243", true, 2), is(BigDecimal.valueOf(12.24)));
        assertThrows(UnsupportedDataTypeConversionException.class, () -> ResultSetUtils.convertBigDecimalValue(new Date(), true, 2));
    }
    
    @Test
    void assertConvertDateValueToLocalDate() throws SQLException {
        Date date = new Date(1609459200000L);
        LocalDate actual = (LocalDate) ResultSetUtils.convertValue(date, LocalDate.class);
        assertThat(actual, isA(LocalDate.class));
        java.sql.Date sqlDate = new java.sql.Date(date.getTime());
        assertThat(actual, is(sqlDate.toLocalDate()));
    }
    
    @Test
    void assertConvertDateValueToLocalDateWithDifferentTimestamps() throws SQLException {
        Date epochDate = new Date(0L);
        LocalDate actualEpoch = (LocalDate) ResultSetUtils.convertValue(epochDate, LocalDate.class);
        assertThat(actualEpoch, is(LocalDate.of(1970, 1, 1)));
        Date christmasDate = new Date(1703462400000L);
        LocalDate actualChristmas = (LocalDate) ResultSetUtils.convertValue(christmasDate, LocalDate.class);
        assertThat(actualChristmas, is(new java.sql.Date(christmasDate.getTime()).toLocalDate()));
    }
    
    @Test
    void assertConvertDateValueToLocalDateWithCurrentDate() throws SQLException {
        Date now = new Date();
        LocalDate actual = (LocalDate) ResultSetUtils.convertValue(now, LocalDate.class);
        java.sql.Date sqlDate = new java.sql.Date(now.getTime());
        assertThat(actual, is(sqlDate.toLocalDate()));
    }
    
    @Test
    void assertConvertStringValueToTimestamp() throws SQLException {
        String dateTimeStr = "2021-12-23 19:30:45";
        Timestamp actual = (Timestamp) ResultSetUtils.convertValue(dateTimeStr, Timestamp.class);
        assertThat(actual, is(Timestamp.valueOf(LocalDateTime.of(2021, 12, 23, 19, 30, 45))));
    }
    
    @Test
    void assertConvertStringValueToTimestampWithISOFormat() throws SQLException {
        String dateTimeStr = "2021-12-23T19:30:45";
        Timestamp actual = (Timestamp) ResultSetUtils.convertValue(dateTimeStr, Timestamp.class);
        assertThat(actual, is(Timestamp.valueOf(LocalDateTime.of(2021, 12, 23, 19, 30, 45))));
    }
    
    @Test
    void assertConvertStringValueToTimestampWithMilliseconds() throws SQLException {
        String dateTimeStr = "2021-12-23 19:30:45.123";
        Timestamp actual = (Timestamp) ResultSetUtils.convertValue(dateTimeStr, Timestamp.class);
        Timestamp expected = Timestamp.valueOf(LocalDateTime.of(2021, 12, 23, 19, 30, 45, 123000000));
        assertThat(actual, is(expected));
    }
    
    @Test
    void assertConvertStringValueToTimestampWithDateOnly() throws SQLException {
        String dateStr = "2021-12-23";
        Timestamp actual = (Timestamp) ResultSetUtils.convertValue(dateStr, Timestamp.class);
        assertThat(actual, is(Timestamp.valueOf(LocalDateTime.of(2021, 12, 23, 0, 0, 0))));
    }
    
    @Test
    void assertConvertStringValueToTimestampWithCompactFormat() throws SQLException {
        String dateTimeStr = "20211223 193045";
        Timestamp actual = (Timestamp) ResultSetUtils.convertValue(dateTimeStr, Timestamp.class);
        assertThat(actual, is(Timestamp.valueOf(LocalDateTime.of(2021, 12, 23, 19, 30, 45))));
    }
    
    @Test
    void assertConvertStringValueToTimestampWithUnderscoreFormat() throws SQLException {
        String dateTimeStr = "2021_12_23 19:30:45";
        Timestamp actual = (Timestamp) ResultSetUtils.convertValue(dateTimeStr, Timestamp.class);
        assertThat(actual, is(Timestamp.valueOf(LocalDateTime.of(2021, 12, 23, 19, 30, 45))));
    }
    
    @Test
    void assertConvertStringValueToSqlDate() throws SQLException {
        String dateStr = "2021-12-23";
        java.sql.Date actual = (java.sql.Date) ResultSetUtils.convertValue(dateStr, java.sql.Date.class);
        assertThat(actual, is(java.sql.Date.valueOf(LocalDate.of(2021, 12, 23))));
    }
    
    @Test
    void assertConvertStringValueToSqlDateWithCompactFormat() throws SQLException {
        String dateStr = "20211223";
        java.sql.Date actual = (java.sql.Date) ResultSetUtils.convertValue(dateStr, java.sql.Date.class);
        assertThat(actual, is(java.sql.Date.valueOf(LocalDate.of(2021, 12, 23))));
    }
    
    @Test
    void assertConvertStringValueToSqlDateWithUnderscoreFormat() throws SQLException {
        String dateStr = "2021_12_23";
        java.sql.Date actual = (java.sql.Date) ResultSetUtils.convertValue(dateStr, java.sql.Date.class);
        assertThat(actual, is(java.sql.Date.valueOf(LocalDate.of(2021, 12, 23))));
    }
    
    @Test
    void assertConvertStringValueToSqlDateWithSlashFormat() throws SQLException {
        String dateStr = "12/23/21";
        java.sql.Date actual = (java.sql.Date) ResultSetUtils.convertValue(dateStr, java.sql.Date.class);
        assertThat(actual, is(java.sql.Date.valueOf(LocalDate.of(2021, 12, 23))));
    }
    
    @Test
    void assertConvertStringValueToSqlDateWithSingleDigitMonth() throws SQLException {
        String dateStr = "2021-1-5";
        java.sql.Date actual = (java.sql.Date) ResultSetUtils.convertValue(dateStr, java.sql.Date.class);
        assertThat(actual, is(java.sql.Date.valueOf(LocalDate.of(2021, 1, 5))));
    }
    
    @Test
    void assertConvertStringValueToSqlTime() throws SQLException {
        String timeStr = "19:30:45";
        Time actual = (Time) ResultSetUtils.convertValue(timeStr, Time.class);
        assertThat(actual, is(Time.valueOf(LocalTime.of(19, 30, 45))));
    }
    
    @Test
    void assertConvertStringValueToSqlTimeWithMilliseconds() throws SQLException {
        String timeStr = "19:30:45.123";
        Time actual = (Time) ResultSetUtils.convertValue(timeStr, Time.class);
        LocalTime localTime = LocalTime.of(19, 30, 45, 123000000);
        assertThat(actual, is(Time.valueOf(localTime)));
    }
    
    @Test
    void assertConvertStringValueToSqlTimeWithShortFormat() throws SQLException {
        String timeStr = "19:30";
        Time actual = (Time) ResultSetUtils.convertValue(timeStr, Time.class);
        assertThat(actual, is(Time.valueOf(LocalTime.of(19, 30, 0))));
    }
    
    @Test
    void assertConvertStringValueWithUnsupportedTypeReturnsString() throws SQLException {
        String value = "test string";
        String actual = (String) ResultSetUtils.convertValue(value, String.class);
        assertThat(actual, is("test string"));
    }
    
    @Test
    void assertConvertStringValueToBytes() throws SQLException {
        byte[] actualBytes = (byte[]) ResultSetUtils.convertValue("张三", byte[].class);
        assertThat(actualBytes, is("张三".getBytes(StandardCharsets.UTF_8)));
    }
    
    @Test
    void assertConvertStringValueWithInvalidTimestampFormat() {
        String invalidDateStr = "invalid-date-time";
        assertThrows(Exception.class, () -> ResultSetUtils.convertValue(invalidDateStr, Timestamp.class));
    }
    
    @Test
    void assertConvertStringValueWithInvalidDateFormat() {
        String invalidDateStr = "not-a-date";
        assertThrows(Exception.class, () -> ResultSetUtils.convertValue(invalidDateStr, java.sql.Date.class));
    }
    
    @Test
    void assertConvertStringValueWithInvalidTimeFormat() {
        String invalidTimeStr = "not-a-time";
        assertThrows(Exception.class, () -> ResultSetUtils.convertValue(invalidTimeStr, Time.class));
    }
    
    @Test
    void assertConvertStringValueToTimestampWithEpoch() throws SQLException {
        String dateTimeStr = "1970-01-01 00:00:00";
        Timestamp actual = (Timestamp) ResultSetUtils.convertValue(dateTimeStr, Timestamp.class);
        assertThat(actual, is(Timestamp.valueOf(LocalDateTime.of(1970, 1, 1, 0, 0, 0))));
    }
    
    @Test
    void assertConvertStringValueToTimestampWithNanoseconds() throws SQLException {
        String dateTimeStr = "2021-12-23 19:30:45.123456789";
        Timestamp actual = (Timestamp) ResultSetUtils.convertValue(dateTimeStr, Timestamp.class);
        Timestamp expected = Timestamp.valueOf(LocalDateTime.of(2021, 12, 23, 19, 30, 45, 123456789));
        assertThat(actual, is(expected));
    }
    
    @Test
    void assertConvertStringValueToSqlDateWithEpoch() throws SQLException {
        String dateStr = "1970-01-01";
        java.sql.Date actual = (java.sql.Date) ResultSetUtils.convertValue(dateStr, java.sql.Date.class);
        assertThat(actual, is(java.sql.Date.valueOf(LocalDate.of(1970, 1, 1))));
    }
    
    @Test
    void assertConvertStringValueToSqlTimeMidnight() throws SQLException {
        String timeStr = "00:00:00";
        Time actual = (Time) ResultSetUtils.convertValue(timeStr, Time.class);
        assertThat(actual, is(Time.valueOf(LocalTime.of(0, 0, 0))));
    }
    
    @Test
    void assertConvertStringValueToSqlTimeEndOfDay() throws SQLException {
        String timeStr = "23:59:59";
        Time actual = (Time) ResultSetUtils.convertValue(timeStr, Time.class);
        assertThat(actual, is(Time.valueOf(LocalTime.of(23, 59, 59))));
    }
}
