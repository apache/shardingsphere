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

package org.apache.shardingsphere.data.pipeline.core.consistencycheck;

import com.google.common.collect.ImmutableMap;
import org.apache.commons.lang3.builder.EqualsBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DataConsistencyCheckUtilsTest {
    
    private static final List<String> UNIQUE_KEYS_NAMES = Arrays.asList("order_id", "user_id");
    
    @Test
    void assertIsIntegerEquals() {
        EqualsBuilder equalsBuilder = new EqualsBuilder();
        String value = "123";
        Long longValue = Long.parseLong(value);
        assertTrue(DataConsistencyCheckUtils.isMatched(equalsBuilder, longValue, Integer.parseInt(value)));
        assertTrue(DataConsistencyCheckUtils.isMatched(equalsBuilder, longValue, Short.parseShort(value)));
        assertTrue(DataConsistencyCheckUtils.isMatched(equalsBuilder, longValue, Byte.parseByte(value)));
    }
    
    @Test
    void assertIsBigDecimalEquals() {
        BigDecimal one = BigDecimal.valueOf(3322L, 1);
        BigDecimal another = BigDecimal.valueOf(33220L, 2);
        assertTrue(DataConsistencyCheckUtils.isBigDecimalEquals(one, another));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("matchedNonFiniteNumberCases")
    void assertIsMatchedWithNonFiniteNumbers(final String scenario, final Number thisValue, final Number thatValue) {
        assertTrue(DataConsistencyCheckUtils.isMatched(new EqualsBuilder(), thisValue, thatValue));
    }
    
    private static Stream<Arguments> matchedNonFiniteNumberCases() {
        return Stream.of(
                Arguments.of("float NaN", Float.NaN, Float.NaN),
                Arguments.of("double NaN", Double.NaN, Double.NaN),
                Arguments.of("float positive infinity", Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
                Arguments.of("double positive infinity", Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY),
                Arguments.of("float negative infinity", Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY),
                Arguments.of("double negative infinity", Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("notMatchedNonFiniteNumberCases")
    void assertIsNotMatchedWithNonFiniteNumbers(final String scenario, final Number thisValue, final Number thatValue) {
        assertFalse(DataConsistencyCheckUtils.isMatched(new EqualsBuilder(), thisValue, thatValue));
    }
    
    private static Stream<Arguments> notMatchedNonFiniteNumberCases() {
        return Stream.of(
                Arguments.of("NaN and finite value", Double.NaN, 1D),
                Arguments.of("finite value and NaN", 1F, Float.NaN),
                Arguments.of("positive and negative infinity", Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY),
                Arguments.of("infinity and integer", Float.POSITIVE_INFINITY, 1),
                Arguments.of("infinity and decimal beyond double range", Double.POSITIVE_INFINITY, new BigDecimal("1E400")));
    }
    
    @Test
    void assertTimestampEquals() {
        EqualsBuilder equalsBuilder = new EqualsBuilder();
        long time = System.currentTimeMillis();
        assertTrue(DataConsistencyCheckUtils.isMatched(equalsBuilder, new Timestamp(time), new Timestamp(time / 10L * 10L + 1L)));
        assertFalse(DataConsistencyCheckUtils.isMatched(equalsBuilder, new Timestamp(time), new Timestamp(time + 1000L)));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("matchedPreEpochTimestampCases")
    void assertTimestampMatchedBeforeEpoch(final String scenario, final long thisMillis, final long thatMillis) {
        assertTrue(DataConsistencyCheckUtils.isMatched(new EqualsBuilder(), new Timestamp(thisMillis), new Timestamp(thatMillis)));
    }
    
    private static Stream<Arguments> matchedPreEpochTimestampCases() {
        return Stream.of(
                Arguments.of("same second before epoch", -1000L, -999L),
                Arguments.of("sub second tolerance before epoch", -1999L, -1001L),
                Arguments.of("last millisecond of the same second", -2000L, -1001L));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("notMatchedPreEpochTimestampCases")
    void assertTimestampNotMatchedBeforeEpoch(final String scenario, final long thisMillis, final long thatMillis) {
        assertFalse(DataConsistencyCheckUtils.isMatched(new EqualsBuilder(), new Timestamp(thisMillis), new Timestamp(thatMillis)));
    }
    
    private static Stream<Arguments> notMatchedPreEpochTimestampCases() {
        return Stream.of(
                Arguments.of("different seconds before epoch", -1500L, -1000L),
                Arguments.of("different seconds across epoch", -500L, 400L),
                Arguments.of("adjacent milliseconds across a second boundary", -1001L, -1000L));
    }
    
    @Test
    void assertIsFirstUniqueKeysValueMatched() {
        Map<String, Object> record1 = ImmutableMap.of("order_id", 101, "user_id", 1, "status", "ok");
        Map<String, Object> record2 = ImmutableMap.of("order_id", 102, "user_id", 2, "status", "ok");
        EqualsBuilder equalsBuilder = new EqualsBuilder();
        assertTrue(DataConsistencyCheckUtils.isFirstUniqueKeyValueMatched(record1, record1, UNIQUE_KEYS_NAMES.get(0), equalsBuilder));
        assertFalse(DataConsistencyCheckUtils.isFirstUniqueKeyValueMatched(record1, record2, UNIQUE_KEYS_NAMES.get(0), equalsBuilder));
    }
}
