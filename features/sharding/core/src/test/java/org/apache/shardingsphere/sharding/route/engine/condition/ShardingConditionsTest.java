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

package org.apache.shardingsphere.sharding.route.engine.condition;

import org.apache.shardingsphere.infra.algorithm.core.config.AlgorithmConfiguration;
import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.SelectStatementContext;
import org.apache.shardingsphere.infra.config.props.ConfigurationProperties;
import org.apache.shardingsphere.infra.hint.HintValueContext;
import org.apache.shardingsphere.infra.instance.ComputeNodeInstanceContext;
import org.apache.shardingsphere.infra.route.context.RouteContext;
import org.apache.shardingsphere.infra.util.props.PropertiesBuilder;
import org.apache.shardingsphere.infra.util.props.PropertiesBuilder.Property;
import org.apache.shardingsphere.sharding.api.config.ShardingRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.rule.ShardingAutoTableRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.rule.ShardingTableReferenceRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.strategy.sharding.StandardShardingStrategyConfiguration;
import org.apache.shardingsphere.sharding.route.engine.condition.value.ListShardingConditionValue;
import org.apache.shardingsphere.sharding.route.engine.condition.value.ShardingConditionValue;
import org.apache.shardingsphere.sharding.route.engine.type.standard.ShardingStandardRouteEngine;
import org.apache.shardingsphere.sharding.rule.BindingTableRule;
import org.apache.shardingsphere.sharding.rule.ShardingRule;
import org.apache.shardingsphere.sharding.rule.ShardingTable;
import org.apache.shardingsphere.test.infra.fixture.jdbc.MockedDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ShardingConditionsTest {
    
    @Test
    void assertIsAlwaysFalse() {
        ShardingConditions shardingConditions = new ShardingConditions(Collections.emptyList(), mock(SQLStatementContext.class), mock(ShardingRule.class));
        assertFalse(shardingConditions.isAlwaysFalse());
    }
    
    @Test
    void assertIsAlwaysFalseTrue() {
        ShardingConditions shardingConditions = createSingleShardingConditions();
        assertTrue(shardingConditions.isAlwaysFalse());
    }
    
    @Test
    void assertIsNeedMerge() {
        assertFalse(createSingleShardingConditions().isNeedMerge());
    }
    
    @Test
    void assertIsSameShardingConditionTrue() {
        ShardingConditions shardingConditions = createSingleShardingConditions();
        assertTrue(shardingConditions.isSameShardingCondition());
    }
    
    @Test
    void assertIsSameShardingConditionFalse() {
        ShardingConditions shardingConditions = createMultipleShardingConditions();
        assertFalse(shardingConditions.isSameShardingCondition());
    }
    
    @Test
    void assertMerge() {
        ShardingConditions multipleShardingConditions = createMultipleShardingConditions();
        multipleShardingConditions.merge();
        assertThat(multipleShardingConditions.getConditions().size(), is(2));
    }
    
    @Test
    void assertMergeWithBindingTables() {
        ShardingRule shardingRule = mock(ShardingRule.class);
        BindingTableRule bindingShardingRule = new BindingTableRule();
        bindingShardingRule.getShardingTables().put("t_order", mock(ShardingTable.class));
        bindingShardingRule.getShardingTables().put("t_order_item", mock(ShardingTable.class));
        when(shardingRule.findBindingTableRule("t_order")).thenReturn(Optional.of(bindingShardingRule));
        ShardingConditions multipleShardingConditions = createMultipleShardingConditions(shardingRule);
        multipleShardingConditions.merge();
        assertThat(multipleShardingConditions.getConditions().size(), is(2));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("bindingTableValueArguments")
    void assertMergeWithBindingTableValues(final String name, final Comparable<?> orderId, @Nullable final Comparable<?> orderItemOrderId, final int expectedConditionCount) {
        Collection<ShardingConditionValue> orderValues = Collections.singletonList(createShardingValue("t_order", "order_id", orderId));
        Collection<ShardingConditionValue> orderItemValues = Collections.singletonList(createShardingValue("t_order_item", "order_id", orderItemOrderId));
        ShardingConditions shardingConditions = createBindingShardingConditions(orderValues, orderItemValues);
        shardingConditions.merge();
        assertThat(shardingConditions.getConditions().size(), is(expectedConditionCount));
    }
    
    private static ShardingConditionValue createShardingValue(final String tableName, final String columnName, @Nullable final Comparable<?> value) {
        return new ListShardingConditionValue<>(columnName, tableName, Collections.singleton(value));
    }
    
    private ShardingConditions createBindingShardingConditions(final Collection<ShardingConditionValue> shardingValues1, final Collection<ShardingConditionValue> shardingValues2) {
        BindingTableRule bindingTableRule = new BindingTableRule();
        bindingTableRule.getShardingTables().put("t_order", mock(ShardingTable.class));
        bindingTableRule.getShardingTables().put("t_order_item", mock(ShardingTable.class));
        ShardingRule shardingRule = mock(ShardingRule.class);
        when(shardingRule.findBindingTableRule(anyString())).thenReturn(Optional.of(bindingTableRule));
        when(shardingRule.isSameStrategyShardingColumn(anyString(), anyString(), anyString(), anyString())).thenAnswer(invocation -> invocation.getArgument(1).equals(invocation.getArgument(3)));
        ShardingCondition shardingCondition1 = new ShardingCondition();
        shardingCondition1.getValues().addAll(shardingValues1);
        ShardingCondition shardingCondition2 = new ShardingCondition();
        shardingCondition2.getValues().addAll(shardingValues2);
        return new ShardingConditions(new LinkedList<>(Arrays.asList(shardingCondition1, shardingCondition2)), mock(SelectStatementContext.class, RETURNS_DEEP_STUBS), shardingRule);
    }
    
    private static Stream<Arguments> bindingTableValueArguments() {
        return Stream.of(
                Arguments.of("same values", 1L, 1L, 1),
                Arguments.of("same values with different integer types", 1, 1L, 2),
                Arguments.of("different values", 1L, 2L, 2),
                Arguments.of("integer and string exceeding integer range", 1, "2147483649", 2),
                Arguments.of("integer and non-numeric string", 1, "US", 2),
                Arguments.of("float and integer not representable as float", 16777216F, 16777217, 2),
                Arguments.of("integer and null", 1, null, 2));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("bindingTableMultipleColumnArguments")
    void assertMergeWithBindingTablesAndMultipleColumns(final String name, final Collection<ShardingConditionValue> shardingValues1, final Collection<ShardingConditionValue> shardingValues2,
                                                        final int expectedConditionCount) {
        ShardingConditions shardingConditions = createBindingShardingConditions(shardingValues1, shardingValues2);
        shardingConditions.merge();
        assertThat(shardingConditions.getConditions().size(), is(expectedConditionCount));
    }
    
    private static Stream<Arguments> bindingTableMultipleColumnArguments() {
        Collection<ShardingConditionValue> orderValues = Arrays.asList(createShardingValue("t_order", "id", 1), createShardingValue("t_order", "country_code", "US"));
        Collection<ShardingConditionValue> numericOrderValues = Arrays.asList(createShardingValue("t_order", "id", 1), createShardingValue("t_order", "user_id", 2));
        Collection<ShardingConditionValue> joinedValues = Arrays.asList(createShardingValue("t_order", "id", 1), createShardingValue("t_order_item", "id", 2));
        return Stream.of(
                Arguments.of("same values in different order", orderValues, Arrays.asList(createShardingValue("t_order_item", "country_code", "US"), createShardingValue("t_order_item", "id", 1)), 1),
                Arguments.of("different values in different order", orderValues,
                        Arrays.asList(createShardingValue("t_order_item", "country_code", "CN"), createShardingValue("t_order_item", "id", 1)), 2),
                Arguments.of("exchanged values of different columns", numericOrderValues,
                        Arrays.asList(createShardingValue("t_order_item", "user_id", 1), createShardingValue("t_order_item", "id", 2)), 2),
                Arguments.of("joined tables in different order", joinedValues, Arrays.asList(createShardingValue("t_order_item", "id", 2), createShardingValue("t_order", "id", 1)), 1),
                Arguments.of("exchanged values of joined tables", joinedValues, Arrays.asList(createShardingValue("t_order", "id", 2), createShardingValue("t_order_item", "id", 1)), 2));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("hashModValueArguments")
    void assertMergeWithHashModShardingAlgorithm(final String name, final Comparable<?> orderId, final Comparable<?> orderItemOrderId, final int expectedRouteUnitCount) {
        ShardingRule shardingRule = createHashModShardingRule();
        ShardingCondition orderCondition = new ShardingCondition();
        orderCondition.getValues().add(createShardingValue("t_order", "order_id", orderId));
        ShardingCondition orderItemCondition = new ShardingCondition();
        orderItemCondition.getValues().add(createShardingValue("t_order_item", "order_id", orderItemOrderId));
        SelectStatementContext sqlStatementContext = mock(SelectStatementContext.class, RETURNS_DEEP_STUBS);
        ShardingConditions shardingConditions = new ShardingConditions(new LinkedList<>(Arrays.asList(orderCondition, orderItemCondition)), sqlStatementContext, shardingRule);
        shardingConditions.merge();
        RouteContext actual =
                new ShardingStandardRouteEngine("t_order", shardingConditions, sqlStatementContext, new HintValueContext(), new ConfigurationProperties(new Properties())).route(shardingRule);
        assertThat(actual.getRouteUnits().size(), is(expectedRouteUnitCount));
    }
    
    private ShardingRule createHashModShardingRule() {
        ShardingRuleConfiguration ruleConfig = new ShardingRuleConfiguration();
        ruleConfig.getAutoTables().add(createHashModTableRuleConfiguration("t_order"));
        ruleConfig.getAutoTables().add(createHashModTableRuleConfiguration("t_order_item"));
        ruleConfig.getBindingTableGroups().add(new ShardingTableReferenceRuleConfiguration("foo_group", "t_order,t_order_item"));
        ruleConfig.getShardingAlgorithms().put("foo_hash_mod", new AlgorithmConfiguration("HASH_MOD", PropertiesBuilder.build(new Property("sharding-count", "4"))));
        return new ShardingRule(ruleConfig, Collections.singletonMap("foo_ds", new MockedDataSource()), mock(ComputeNodeInstanceContext.class), Collections.emptyList());
    }
    
    private ShardingAutoTableRuleConfiguration createHashModTableRuleConfiguration(final String logicTableName) {
        ShardingAutoTableRuleConfiguration result = new ShardingAutoTableRuleConfiguration(logicTableName, "foo_ds");
        result.setShardingStrategy(new StandardShardingStrategyConfiguration("order_id", "foo_hash_mod"));
        return result;
    }
    
    private static Stream<Arguments> hashModValueArguments() {
        return Stream.of(
                Arguments.of("positive integer and long", 1, 1L, 1),
                Arguments.of("negative integer and long", -1, -1L, 2),
                Arguments.of("float and double", 0.7F, 0.7D, 2));
    }
    
    @Test
    void assertIsContainsDifferentBindingTableConditionsWithDifferentTables() {
        ShardingConditions shardingConditions = createBindingShardingConditions(
                Collections.singletonList(createShardingValue("t_order", "order_id", 1)), Collections.singletonList(createShardingValue("t_order_item", "order_id", 2)));
        assertTrue(shardingConditions.isContainsDifferentBindingTableConditions());
    }
    
    @Test
    void assertIsContainsDifferentBindingTableConditionsWithSameTables() {
        ShardingConditions shardingConditions = createBindingShardingConditions(Arrays.asList(createShardingValue("t_order", "order_id", 1), createShardingValue("t_order_item", "order_id", 1)),
                Arrays.asList(createShardingValue("t_order_item", "order_id", 2), createShardingValue("t_order", "order_id", 2)));
        assertFalse(shardingConditions.isContainsDifferentBindingTableConditions());
    }
    
    private ShardingConditions createSingleShardingConditions() {
        List<ShardingCondition> result = new LinkedList<>();
        ShardingConditionValue shardingConditionValue = new ListShardingConditionValue<>("order_id", "t_order", Collections.singleton(1L));
        AlwaysFalseShardingCondition shardingCondition = new AlwaysFalseShardingCondition();
        shardingCondition.getValues().add(shardingConditionValue);
        result.add(shardingCondition);
        SelectStatementContext sqlStatementContext = mock(SelectStatementContext.class, RETURNS_DEEP_STUBS);
        return new ShardingConditions(result, sqlStatementContext, mock(ShardingRule.class));
    }
    
    private ShardingConditions createMultipleShardingConditions() {
        return createMultipleShardingConditions(mock(ShardingRule.class));
    }
    
    private ShardingConditions createMultipleShardingConditions(final ShardingRule shardingRule) {
        List<ShardingCondition> result = new LinkedList<>();
        ShardingConditionValue shardingConditionValue1 = new ListShardingConditionValue<>("user_id", "t_order", Collections.singleton(1L));
        ShardingConditionValue shardingConditionValue2 = new ListShardingConditionValue<>("order_id", "t_order", Collections.singleton(1L));
        ShardingCondition shardingCondition = new ShardingCondition();
        shardingCondition.getValues().add(shardingConditionValue1);
        ShardingCondition shardingCondition2 = new ShardingCondition();
        shardingCondition2.getValues().add(shardingConditionValue2);
        result.add(shardingCondition);
        result.add(shardingCondition2);
        SelectStatementContext sqlStatementContext = mock(SelectStatementContext.class, RETURNS_DEEP_STUBS);
        return new ShardingConditions(result, sqlStatementContext, shardingRule);
    }
}
