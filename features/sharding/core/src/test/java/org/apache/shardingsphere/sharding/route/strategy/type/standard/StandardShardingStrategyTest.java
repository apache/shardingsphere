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

package org.apache.shardingsphere.sharding.route.strategy.type.standard;

import com.google.common.collect.Range;
import org.apache.shardingsphere.infra.config.props.ConfigurationProperties;
import org.apache.shardingsphere.infra.datanode.DataNodeInfo;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.infra.util.props.PropertiesBuilder;
import org.apache.shardingsphere.infra.util.props.PropertiesBuilder.Property;
import org.apache.shardingsphere.sharding.api.sharding.standard.StandardShardingAlgorithm;
import org.apache.shardingsphere.sharding.fixture.CoreStandardShardingAlgorithmFixture;
import org.apache.shardingsphere.sharding.route.engine.condition.value.ListShardingConditionValue;
import org.apache.shardingsphere.sharding.route.engine.condition.value.RangeShardingConditionValue;
import org.apache.shardingsphere.sharding.spi.ShardingAlgorithm;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Properties;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

class StandardShardingStrategyTest {
    
    private static final Collection<String> INLINE_TARGETS = new HashSet<>(Arrays.asList("foo_tbl_0", "foo_tbl_1", "foo_tbl_2", "foo_tbl_3"));
    
    private final Collection<String> targets = new HashSet<>(Arrays.asList("1", "2", "3"));
    
    private StandardShardingStrategy standardShardingStrategy;
    
    private DataNodeInfo dataNodeSegment;
    
    @BeforeEach
    void setUp() {
        standardShardingStrategy = new StandardShardingStrategy("column", new CoreStandardShardingAlgorithmFixture());
        dataNodeSegment = new DataNodeInfo("logicTable_", 1, '0');
    }
    
    @Test
    void assertDoShardingForRangeSharding() {
        Collection<String> actualRangeSharding = standardShardingStrategy.doSharding(targets, Collections.singletonList(
                new RangeShardingConditionValue<>("column", "logicTable", Range.open(1, 3))), dataNodeSegment, new ConfigurationProperties(new Properties()));
        assertThat(actualRangeSharding.size(), is(1));
        assertThat(actualRangeSharding.iterator().next(), is("1"));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("inlineRangeShardingArguments")
    void assertDoShardingForInlineRangeSharding(final String name, final Range<?> valueRange, final boolean integerColumnPredicate, final Collection<String> expected) {
        StandardShardingAlgorithm<?> shardingAlgorithm = (StandardShardingAlgorithm<?>) TypedSPILoader.getService(ShardingAlgorithm.class, "INLINE", PropertiesBuilder.build(
                new Property("algorithm-expression", "foo_tbl_${foo_id % 4}"), new Property("allow-range-query-with-inline-sharding", Boolean.TRUE.toString())));
        RangeShardingConditionValue<?> shardingConditionValue = new RangeShardingConditionValue<>("foo_id", "foo_tbl", valueRange);
        shardingConditionValue.setIntegerColumnPredicate(integerColumnPredicate);
        Collection<String> actual = new StandardShardingStrategy("foo_id", shardingAlgorithm).doSharding(
                INLINE_TARGETS, Collections.singleton(shardingConditionValue), new DataNodeInfo("foo_tbl_", 1, '0'), new ConfigurationProperties(new Properties()));
        assertThat(actual, is(expected));
    }
    
    private static Stream<Arguments> inlineRangeShardingArguments() {
        return Stream.of(
                Arguments.of("Integer singleton", Range.closed(5, 5), true, Collections.singleton("foo_tbl_1")),
                Arguments.of("Long singleton", Range.closed(3000000001L, 3000000001L), true, Collections.singleton("foo_tbl_1")),
                Arguments.of("BigInteger singleton", Range.closed(new BigInteger("18446744073709551613"), new BigInteger("18446744073709551613")), true, Collections.singleton("foo_tbl_1")),
                Arguments.of("Decimal singleton", Range.closed(new BigDecimal("2.0"), new BigDecimal("2.0")), true, INLINE_TARGETS),
                Arguments.of("Integer singleton without integer column predicate", Range.closed(5, 5), false, INLINE_TARGETS),
                Arguments.of("Integer singleton with unavailable target", Range.closed(-1, -1), true, INLINE_TARGETS),
                Arguments.of("Multiple integers", Range.closed(1, 2), true, INLINE_TARGETS),
                Arguments.of("Without lower bound", Range.atMost(5), true, INLINE_TARGETS));
    }
    
    @Test
    void assertDoShardingForListSharding() {
        Collection<String> actualListSharding = standardShardingStrategy.doSharding(targets, Collections.singletonList(
                new ListShardingConditionValue<>("column", "logicTable", Collections.singletonList(1))), dataNodeSegment, new ConfigurationProperties(new Properties()));
        assertThat(actualListSharding.size(), is(1));
        assertThat(actualListSharding.iterator().next(), is("1"));
    }
    
    @Test
    void assertGetShardingColumns() {
        Collection<String> actualShardingColumns = standardShardingStrategy.getShardingColumns();
        assertThat(actualShardingColumns.size(), is(1));
        assertThat(actualShardingColumns.iterator().next(), is("column"));
    }
}
