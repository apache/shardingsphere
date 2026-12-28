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

package org.apache.shardingsphere.sharding.algorithm.sharding.datetime;

import com.google.common.collect.Range;
import org.apache.shardingsphere.infra.algorithm.core.exception.AlgorithmInitializationException;
import org.apache.shardingsphere.infra.datanode.DataNodeInfo;
import org.apache.shardingsphere.infra.exception.generic.UnsupportedSQLOperationException;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.infra.util.datetime.DateTimeFormatterFactory;
import org.apache.shardingsphere.infra.util.props.PropertiesBuilder;
import org.apache.shardingsphere.infra.util.props.PropertiesBuilder.Property;
import org.apache.shardingsphere.sharding.api.sharding.standard.PreciseShardingValue;
import org.apache.shardingsphere.sharding.api.sharding.standard.RangeShardingValue;
import org.apache.shardingsphere.sharding.exception.data.InvalidDatetimeFormatException;
import org.apache.shardingsphere.sharding.spi.ShardingAlgorithm;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Month;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.Year;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.UnsupportedTemporalTypeException;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedList;
import java.util.Properties;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IntervalShardingAlgorithmTest {
    
    private static final DataNodeInfo DATA_NODE_INFO = new DataNodeInfo("t_order_", 6, '0');
    
    private final Collection<String> availableTablesForQuarterDataSources = new LinkedList<>();
    
    private final Collection<String> availableTablesForMonthDataSources = new LinkedList<>();
    
    private final Collection<String> availableTablesForDayDataSources = new LinkedList<>();
    
    private IntervalShardingAlgorithm shardingAlgorithmByQuarter;
    
    private IntervalShardingAlgorithm shardingAlgorithmByMonth;
    
    private IntervalShardingAlgorithm shardingAlgorithmByDay;
    
    @BeforeEach
    void setup() {
        initShardStrategyByMonth();
        initShardStrategyByQuarter();
        initShardingStrategyByDay();
    }
    
    private void initShardStrategyByMonth() {
        shardingAlgorithmByMonth = createAlgorithm("yyyy-MM-dd HH:mm:ss", "2016-01-01 00:00:00", "2021-12-31 00:00:00", "yyyyMM", 1, "Months");
        for (int i = 2016; i <= 2020; i++) {
            addTablesForYear(availableTablesForMonthDataSources, i, 12);
        }
    }
    
    private void initShardStrategyByQuarter() {
        shardingAlgorithmByQuarter = createAlgorithm("yyyy-MM-dd HH:mm:ss", "2016-01-01 00:00:00", "2021-12-31 00:00:00", "yyyyQQ", 3, "Months");
        for (int i = 2016; i <= 2020; i++) {
            addTablesForYear(availableTablesForQuarterDataSources, i, 4);
        }
    }
    
    private void addTablesForYear(final Collection<String> tables, final int year, final int periods) {
        for (int j = 1; j <= periods; j++) {
            tables.add(String.format("t_order_%04d%02d", year, j));
        }
    }
    
    private void initShardingStrategyByDay() {
        int stepAmount = 2;
        shardingAlgorithmByDay = createAlgorithm("yyyy-MM-dd HH:mm:ss", "2021-06-01 00:00:00", "2021-07-31 00:00:00", "yyyyMMdd", stepAmount, null);
        for (int j = 6; j <= 7; j++) {
            addTablesForMonth(availableTablesForDayDataSources, j, stepAmount);
        }
    }
    
    private void addTablesForMonth(final Collection<String> tables, final int month, final int stepAmount) {
        for (int i = 1; 6 == month ? i <= 30 : i <= 31; i = i + stepAmount) {
            tables.add(String.format("t_order_%04d%02d%02d", 2021, month, i));
        }
    }
    
    @Test
    void assertInitFailedWithInvalidDatetimeFormat() {
        assertThrows(InvalidDatetimeFormatException.class,
                () -> TypedSPILoader.getService(ShardingAlgorithm.class, "INTERVAL", PropertiesBuilder.build(new Property("datetime-pattern", "yyyy"), new Property("datetime-lower", "invalid"))));
    }
    
    @Test
    void assertInitFailedWithInvalidStepUnit() {
        assertThrows(UnsupportedSQLOperationException.class, () -> TypedSPILoader.getService(ShardingAlgorithm.class, "INTERVAL", PropertiesBuilder.build(
                new Property("datetime-pattern", "yy"), new Property("datetime-lower", "16"), new Property("sharding-suffix-pattern", "yy"), new Property("datetime-interval-unit", "invalid"))));
    }
    
    @ParameterizedTest(name = "{0}")
    @ValueSource(ints = {0, -1, -12})
    void assertInitFailedWithNonPositiveIntervalAmount(final int intervalAmount) {
        assertThrows(AlgorithmInitializationException.class, () -> createAlgorithm("yyyy-MM-dd", "2025-01-01", "2025-01-31", "yyyyMMdd", intervalAmount, "Days"));
    }
    
    @Test
    void assertPreciseDoShardingByQuarter() {
        assertThat(shardingAlgorithmByQuarter.doSharding(availableTablesForQuarterDataSources,
                new PreciseShardingValue<>("t_order", "create_time", DATA_NODE_INFO, "2020-01-01 00:00:01")), is("t_order_202001"));
        assertThat(shardingAlgorithmByQuarter.doSharding(availableTablesForQuarterDataSources,
                new PreciseShardingValue<>("t_order", "create_time", DATA_NODE_INFO, "2020-02-01 00:00:01")), is("t_order_202001"));
    }
    
    @Test
    void assertRangeDoShardingByQuarter() {
        Collection<String> actual = shardingAlgorithmByQuarter.doSharding(availableTablesForQuarterDataSources, createShardingValue("2019-10-15 10:59:08", "2020-04-08 10:59:08"));
        assertThat(actual.size(), is(3));
    }
    
    @Test
    void assertPreciseDoShardingByMonth() {
        assertThat(shardingAlgorithmByMonth.doSharding(availableTablesForMonthDataSources,
                new PreciseShardingValue<>("t_order", "create_time", DATA_NODE_INFO, "2020-01-01 00:00:01")), is("t_order_202001"));
        assertNull(shardingAlgorithmByMonth.doSharding(availableTablesForMonthDataSources, new PreciseShardingValue<>("t_order", "create_time", DATA_NODE_INFO, "2030-01-01 00:00:01")));
    }
    
    @Test
    void assertLowerHalfRangeDoSharding() {
        Collection<String> actual = shardingAlgorithmByQuarter.doSharding(availableTablesForQuarterDataSources,
                new RangeShardingValue<>("t_order", "create_time", DATA_NODE_INFO, Range.atLeast("2018-10-15 10:59:08")));
        assertThat(actual.size(), is(9));
    }
    
    @Test
    void assertUpperHalfRangeDoSharding() {
        Collection<String> actual = shardingAlgorithmByQuarter.doSharding(availableTablesForQuarterDataSources,
                new RangeShardingValue<>("t_order", "create_time", DATA_NODE_INFO, Range.atMost("2019-09-01 00:00:00")));
        assertThat(actual.size(), is(15));
    }
    
    @Test
    void assertLowerHalfRangeDoShardingByDay() {
        Collection<String> actual = shardingAlgorithmByDay.doSharding(availableTablesForDayDataSources,
                new RangeShardingValue<>("t_order", "create_time", DATA_NODE_INFO, Range.atLeast("2021-01-01 00:00:00")));
        assertThat(actual.size(), is(31));
    }
    
    @Test
    void assertUpperHalfRangeDoShardingByDay() {
        Collection<String> actual = shardingAlgorithmByDay.doSharding(availableTablesForDayDataSources,
                new RangeShardingValue<>("t_order", "create_time", DATA_NODE_INFO, Range.atMost("2021-07-31 01:00:00")));
        assertThat(actual.size(), is(31));
    }
    
    @Test
    void assertUpperHalfRangeDoShardingBeforeDateTimeLower() {
        Collection<String> actual = shardingAlgorithmByDay.doSharding(availableTablesForDayDataSources,
                new RangeShardingValue<>("t_order", "create_time", DATA_NODE_INFO, Range.atMost("2021-05-01 00:00:00")));
        assertTrue(actual.isEmpty());
    }
    
    @Test
    void assertLowerHalfRangeDoShardingAfterDateTimeUpper() {
        Collection<String> actual = shardingAlgorithmByDay.doSharding(availableTablesForDayDataSources,
                new RangeShardingValue<>("t_order", "create_time", DATA_NODE_INFO, Range.atLeast("2021-08-02 00:00:00")));
        assertTrue(actual.isEmpty());
    }
    
    @Test
    void assertLowerHalfRangeDoShardingFromDateTimeUpper() {
        Collection<String> actual = shardingAlgorithmByDay.doSharding(availableTablesForDayDataSources,
                new RangeShardingValue<>("t_order", "create_time", DATA_NODE_INFO, Range.greaterThan("2021-07-31 00:00:00")));
        assertThat(actual, is(Collections.singleton("t_order_20210731")));
    }
    
    @Test
    void assertPreciseDoShardingByDay() {
        assertThat(shardingAlgorithmByDay.doSharding(availableTablesForDayDataSources,
                new PreciseShardingValue<>("t_order", "create_time", DATA_NODE_INFO, "2021-07-01 00:00:01")), is("t_order_20210701"));
        assertThat(shardingAlgorithmByDay.doSharding(availableTablesForDayDataSources,
                new PreciseShardingValue<>("t_order", "create_time", DATA_NODE_INFO, "2021-07-02 00:00:01")), is("t_order_20210701"));
    }
    
    @Test
    void assertFormat() {
        String inputFormat = "yyyy-MM-dd HH:mm:ss.SSS";
        String tableFormatByQuarter = "yyyyQQ";
        String tableFormatByMonth = "yyyyMM";
        String value = "2020-10-11 00:00:00.000000";
        LocalDateTime localDateTime = LocalDateTime.parse(value.substring(0, inputFormat.length()), DateTimeFormatter.ofPattern(inputFormat));
        String tableNameShardedByQuarter = localDateTime.format(DateTimeFormatter.ofPattern(tableFormatByQuarter));
        String tableNameShardedByMonth = localDateTime.format(DateTimeFormatter.ofPattern(tableFormatByMonth));
        assertThat(tableNameShardedByQuarter, is("202004"));
        assertThat(tableNameShardedByMonth, is("202010"));
    }
    
    @Test
    void assertRangeDoShardingByDays() {
        int expectSize = 24;
        int stepAmount = 2;
        IntervalShardingAlgorithm algorithm = createAlgorithm("yyyy-MM-dd HH:mm:ss.SSS", "2021-06-01 00:00:00.000", "2021-07-31 00:00:00.000", "yyyyMMdd", stepAmount, "DAYS");
        Collection<String> availableTargetNames = new LinkedList<>();
        for (int j = 6; j <= 7; j++) {
            addTablesForMonth(availableTargetNames, j, stepAmount);
        }
        LocalDateTime lower = LocalDateTime.of(2021, 6, 15, 2, 25, 27, 0);
        LocalDateTime upper = LocalDateTime.of(2021, 7, 31, 2, 25, 27, 0);
        RangeShardingValue<Comparable<?>> shardingValueAsLocalDateTime = createShardingValue(lower, upper);
        assertThat(algorithm.doSharding(availableTargetNames, shardingValueAsLocalDateTime).size(), is(expectSize));
        RangeShardingValue<Comparable<?>> shardingValueAsInstant = createShardingValue(lower.atZone(ZoneId.systemDefault()).toInstant(), upper.atZone(ZoneId.systemDefault()).toInstant());
        assertThat(algorithm.doSharding(availableTargetNames, shardingValueAsInstant).size(), is(expectSize));
        RangeShardingValue<Comparable<?>> shardingValueAsTimestamp = createShardingValue(Timestamp.valueOf(lower), Timestamp.valueOf(upper));
        assertThat(algorithm.doSharding(availableTargetNames, shardingValueAsTimestamp).size(), is(expectSize));
        RangeShardingValue<Comparable<?>> shardingValueAsOffsetDateTime = createShardingValue(OffsetDateTime.of(lower, OffsetDateTime.now().getOffset()),
                OffsetDateTime.of(upper, OffsetDateTime.now().getOffset()));
        assertThat(algorithm.doSharding(availableTargetNames, shardingValueAsOffsetDateTime).size(), is(expectSize));
        RangeShardingValue<Comparable<?>> shardingValueAsZonedDateTime = createShardingValue(ZonedDateTime.of(lower, ZoneId.systemDefault()), ZonedDateTime.of(upper, ZoneId.systemDefault()));
        assertThat(algorithm.doSharding(availableTargetNames, shardingValueAsZonedDateTime).size(), is(expectSize));
        RangeShardingValue<Comparable<?>> shardingValueAsUtilDate = createShardingValue(Date.from(lower.atZone(ZoneId.systemDefault()).toInstant()),
                Date.from(upper.atZone(ZoneId.systemDefault()).toInstant()));
        assertThat(algorithm.doSharding(availableTargetNames, shardingValueAsUtilDate).size(), is(expectSize));
        RangeShardingValue<Comparable<?>> shardingValueAsSqlDate = createShardingValue(new java.sql.Date(lower.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()),
                new java.sql.Date(upper.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()));
        assertThrows(UnsupportedTemporalTypeException.class, () -> algorithm.doSharding(availableTargetNames, shardingValueAsSqlDate), "SQL Date values do not have a time component.");
        assertThat(createAlgorithm("yyyy-MM-dd", "2021-06-01", "2021-07-31", "yyyyMMdd", stepAmount, null).doSharding(availableTargetNames, shardingValueAsSqlDate).size(), is(expectSize));
        RangeShardingValue<Comparable<?>> shardingValueAsString = createShardingValue(DateTimeFormatterFactory.getDatetimeFormatter().format(lower),
                DateTimeFormatterFactory.getDatetimeFormatter().format(upper));
        assertThat(algorithm.doSharding(availableTargetNames, shardingValueAsString).size(), is(expectSize));
        assertThat(shardingAlgorithmByDay.doSharding(availableTablesForDayDataSources, shardingValueAsString).size(), is(expectSize));
    }
    
    @Test
    void assertRangeDoShardingByDaysInLocalDate() {
        int stepAmount = 2;
        Collection<String> availableTargetNames = new LinkedList<>();
        for (int j = 6; j <= 7; j++) {
            addTablesForMonth(availableTargetNames, j, stepAmount);
        }
        Collection<String> actualAsLocalDate = createAlgorithm("yyyy-MM-dd", "2021-06-01", "2021-07-31", "yyyyMMdd", stepAmount, null)
                .doSharding(availableTargetNames, createShardingValue(LocalDate.of(2021, 6, 15), LocalDate.of(2021, 7, 31)));
        assertThat(actualAsLocalDate.size(), is(24));
    }
    
    @Test
    void assertRangeDoShardingByHours() {
        int stepAmount = 2;
        IntervalShardingAlgorithm algorithm = createAlgorithm("HH:mm:ss.SSS", "02:00:00.000", "13:00:00.000", "HHmm", stepAmount, "Hours");
        Collection<String> availableTablesForJDBCTimeDataSources = new LinkedList<>();
        for (int i = 2; i < 13; i++) {
            availableTablesForJDBCTimeDataSources.add(String.format("t_order_%02d%02d", i, 0));
        }
        Collection<String> actualAsLocalTime = algorithm.doSharding(availableTablesForJDBCTimeDataSources, createShardingValue(LocalTime.of(2, 25, 27), LocalTime.of(12, 25, 27)));
        assertThat(actualAsLocalTime.size(), is(6));
        Collection<String> actualAsOffsetTime = algorithm.doSharding(availableTablesForJDBCTimeDataSources,
                createShardingValue(OffsetTime.of(2, 25, 27, 0, OffsetDateTime.now().getOffset()), OffsetTime.of(12, 25, 27, 0, OffsetDateTime.now().getOffset())));
        assertThat(actualAsOffsetTime.size(), is(6));
    }
    
    @Test
    void assertRangeDoShardingByYears() {
        Collection<String> availableTargetNames = new LinkedList<>();
        for (int i = 2000; i < 2023; i++) {
            availableTargetNames.add(String.format("t_order_%04d", i));
        }
        Collection<String> actual = createAlgorithm("yyyy", "2000", "2022", "yyyy", 2, "Years").doSharding(availableTargetNames, createShardingValue(Year.of(2001), Year.of(2013)));
        assertThat(actual.size(), is(7));
    }
    
    @Test
    void assertRangeDoShardingByYearsInYearMonth() {
        Collection<String> availableTargetNames = new LinkedList<>();
        for (int i = 2016; i <= 2021; i++) {
            addTablesForYear(availableTargetNames, i, 12);
        }
        Collection<String> actualAsYearMonth = createAlgorithm("yyyy-MM", "2016-01", "2021-12", "yyyyMM", 2, "Years")
                .doSharding(availableTargetNames, createShardingValue(YearMonth.of(2016, 1), YearMonth.of(2020, 1)));
        assertThat(actualAsYearMonth.size(), is(3));
    }
    
    @Test
    void assertRangeDoShardingByMonths() {
        IntervalShardingAlgorithm algorithm = createAlgorithm("MM", "02", "12", "MM", 2, "Months");
        Collection<String> availableTargetNames = new LinkedList<>();
        for (int i = 2; i < 13; i++) {
            availableTargetNames.add(String.format("t_order_%02d", i));
        }
        Collection<String> actual = algorithm.doSharding(availableTargetNames, createShardingValue(Month.of(4), Month.of(10)));
        assertThat(actual.size(), is(4));
        Collection<String> actualAsMonthString = algorithm.doSharding(availableTargetNames, createShardingValue("04", "10"));
        assertThat(actualAsMonthString.size(), is(4));
        Collection<String> actualAsString = shardingAlgorithmByMonth.doSharding(availableTablesForMonthDataSources, createShardingValue("2019-10-15 10:59:08", "2020-04-08 10:59:08"));
        assertThat(actualAsString.size(), is(7));
    }
    
    @Test
    void assertPreciseDoShardingWithLastMonth() {
        IntervalShardingAlgorithm algorithm = createAlgorithm("MM", "01", "12", "MM", 1, "Months");
        assertThat(algorithm.doSharding(Collections.singleton("t_order_12"), new PreciseShardingValue<>("t_order", "create_time", DATA_NODE_INFO, "12")), is("t_order_12"));
    }
    
    @Test
    void assertRangeDoShardingWithLastMonth() {
        IntervalShardingAlgorithm algorithm = createAlgorithm("MM", "01", "12", "MM", 1, "Months");
        Collection<String> actual = algorithm.doSharding(Arrays.asList("t_order_09", "t_order_10", "t_order_11", "t_order_12"), createShardingValue("10", "12"));
        assertThat(actual, containsInAnyOrder("t_order_10", "t_order_11", "t_order_12"));
    }
    
    @Test
    void assertPreciseDoShardingWithLastMonthStep() {
        IntervalShardingAlgorithm algorithm = createAlgorithm("MM", "01", "12", "MM", 3, "Months");
        assertThat(algorithm.doSharding(Collections.singleton("t_order_10"), new PreciseShardingValue<>("t_order", "create_time", DATA_NODE_INFO, "10")), is("t_order_10"));
    }
    
    @Test
    void assertPreciseDoShardingWithLastHourOfDay() {
        IntervalShardingAlgorithm algorithm = createAlgorithm("HH:mm:ss", "00:00:00", "23:59:59", "HH", 1, "Hours");
        assertThat(algorithm.doSharding(Collections.singleton("t_order_23"), new PreciseShardingValue<>("t_order", "create_time", DATA_NODE_INFO, "23:30:00")), is("t_order_23"));
    }
    
    @Test
    void assertRangeDoShardingWithLastHourOfDay() {
        IntervalShardingAlgorithm algorithm = createAlgorithm("HH:mm:ss", "00:00:00", "23:59:59", "HH", 1, "Hours");
        Collection<String> actual = algorithm.doSharding(Arrays.asList("t_order_21", "t_order_22", "t_order_23"), createShardingValue("22:00:00", "23:59:59"));
        assertThat(actual, containsInAnyOrder("t_order_22", "t_order_23"));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("completeCycleIntervalArguments")
    void assertPreciseDoShardingWithCompleteCycleInterval(final String name, final String pattern, final String lower, final String upper, final String suffixPattern, final int amount,
                                                          final String unit) {
        IntervalShardingAlgorithm algorithm = createAlgorithm(pattern, lower, upper, suffixPattern, amount, unit);
        assertThat(algorithm.doSharding(Arrays.asList("t_order_00", "t_order_01", "t_order_12", "t_order_23"), new PreciseShardingValue<>("t_order", "create_time", DATA_NODE_INFO, upper)),
                is("t_order_" + lower.substring(0, 2)));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("completeCycleIntervalArguments")
    void assertRangeDoShardingWithCompleteCycleInterval(final String name, final String pattern, final String lower, final String upper, final String suffixPattern, final int amount,
                                                        final String unit) {
        IntervalShardingAlgorithm algorithm = createAlgorithm(pattern, lower, upper, suffixPattern, amount, unit);
        Collection<String> actual = algorithm.doSharding(Arrays.asList("t_order_00", "t_order_01", "t_order_12", "t_order_23"), createShardingValue(lower, upper));
        assertThat(actual, is(Collections.singleton("t_order_" + lower.substring(0, 2))));
    }
    
    private static Stream<Arguments> completeCycleIntervalArguments() {
        return Stream.of(
                Arguments.of("exactly one year", "MM", "01", "12", "MM", 12, "Months"),
                Arguments.of("more than one year", "MM", "01", "12", "MM", 13, "Months"),
                Arguments.of("more than two years", "MM", "01", "12", "MM", 25, "Months"),
                Arguments.of("exactly one day", "HH:mm:ss", "00:00:00", "23:59:59", "HH", 24, "Hours"),
                Arguments.of("more than one day", "HH:mm:ss", "00:00:00", "23:59:59", "HH", 25, "Hours"),
                Arguments.of("more than one day in minutes", "HH:mm:ss", "00:00:00", "23:59:59", "HH", 1500, "Minutes"));
    }
    
    @Test
    void assertPreciseDoShardingWithUnsupportedIntervalUnit() {
        IntervalShardingAlgorithm algorithm = createAlgorithm("HH:mm:ss", "00:00:00", "23:59:59", "HH", 2, "Forever");
        assertThrows(UnsupportedTemporalTypeException.class,
                () -> algorithm.doSharding(Collections.singleton("t_order_00"), new PreciseShardingValue<>("t_order", "create_time", DATA_NODE_INFO, "00:00:00")));
    }
    
    private IntervalShardingAlgorithm createAlgorithm(final String datetimePattern, final String datetimeLower, final String datetimeUpper, final String shardingSuffixPattern,
                                                      final Integer datetimeIntervalAmount, final String datetimeIntervalUnit) {
        Properties props = PropertiesBuilder.build(
                new Property("datetime-pattern", datetimePattern),
                new Property("datetime-lower", datetimeLower),
                new Property("datetime-upper", datetimeUpper),
                new Property("sharding-suffix-pattern", shardingSuffixPattern),
                new Property("datetime-interval-amount", Integer.toString(datetimeIntervalAmount)));
        if (null != datetimeIntervalUnit) {
            props.setProperty("datetime-interval-unit", datetimeIntervalUnit);
        }
        return (IntervalShardingAlgorithm) TypedSPILoader.getService(ShardingAlgorithm.class, "INTERVAL", props);
    }
    
    private RangeShardingValue<Comparable<?>> createShardingValue(final Comparable<?> lower, final Comparable<?> upper) {
        return new RangeShardingValue<>("t_order", "create_time", DATA_NODE_INFO, Range.closed(lower, upper));
    }
}
