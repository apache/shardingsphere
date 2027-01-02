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

package org.apache.shardingsphere.sharding.route.engine.condition.engine;

import com.google.common.collect.ImmutableMap;
import org.apache.shardingsphere.database.connector.core.metadata.database.enums.TableType;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.algorithm.core.config.AlgorithmConfiguration;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.SelectStatementContext;
import org.apache.shardingsphere.infra.binder.engine.SQLBindEngine;
import org.apache.shardingsphere.infra.config.props.ConfigurationProperties;
import org.apache.shardingsphere.infra.hint.HintValueContext;
import org.apache.shardingsphere.infra.instance.ComputeNodeInstanceContext;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.resource.ResourceMetaData;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereColumn;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.apache.shardingsphere.infra.parser.sql.SQLStatementParserEngine;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.infra.util.props.PropertiesBuilder;
import org.apache.shardingsphere.infra.util.props.PropertiesBuilder.Property;
import org.apache.shardingsphere.sharding.api.config.ShardingRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.rule.ShardingTableReferenceRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.rule.ShardingTableRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.strategy.sharding.StandardShardingStrategyConfiguration;
import org.apache.shardingsphere.sharding.rule.ShardingRule;
import org.apache.shardingsphere.sql.parser.engine.api.CacheOption;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;
import org.apache.shardingsphere.test.infra.fixture.jdbc.MockedDataSource;
import org.apache.shardingsphere.timeservice.core.rule.TimestampServiceRule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import javax.sql.DataSource;
import java.sql.Types;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedList;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class CombineShardingConditionCheckerTest {
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "MySQL");
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("isNeedFullRouteArguments")
    void assertIsNeedFullRoute(final String name, final String sql, final boolean expected) {
        assertThat(isNeedFullRoute("foo_ds_0", sql), is(expected));
    }
    
    private boolean isNeedFullRoute(final String dataSourceNameExpression, final String sql) {
        ShardingRule rule = createShardingRule(dataSourceNameExpression);
        CacheOption cacheOption = new CacheOption(0, 0L);
        SQLStatement sqlStatement = new SQLStatementParserEngine(databaseType, cacheOption, cacheOption).parse(sql, false);
        SelectStatementContext sqlStatementContext = (SelectStatementContext) new SQLBindEngine(createMetaData(rule), "foo_db", new HintValueContext()).bind(sqlStatement);
        return new CombineShardingConditionChecker(rule, mock(TimestampServiceRule.class), Collections.emptyList()).isNeedFullRoute(sqlStatementContext);
    }
    
    private ShardingRule createShardingRule(final String dataSourceNameExpression) {
        ShardingRuleConfiguration ruleConfig = new ShardingRuleConfiguration();
        for (String each : Arrays.asList("t_order", "t_order_item", "t_user")) {
            ShardingTableRuleConfiguration tableRuleConfig = new ShardingTableRuleConfiguration(each, String.format("%s.%s_${0..1}", dataSourceNameExpression, each));
            tableRuleConfig.setTableShardingStrategy(new StandardShardingStrategyConfiguration("order_id", each));
            ruleConfig.getTables().add(tableRuleConfig);
            ruleConfig.getShardingAlgorithms().put(each,
                    new AlgorithmConfiguration("INLINE", PropertiesBuilder.build(new Property("algorithm-expression", String.format("%s_${order_id %% 2}", each)))));
        }
        ruleConfig.getBindingTableGroups().add(new ShardingTableReferenceRuleConfiguration("foo", "t_order,t_order_item"));
        Map<String, DataSource> dataSources = ImmutableMap.of("foo_ds_0", new MockedDataSource(), "foo_ds_1", new MockedDataSource());
        return new ShardingRule(ruleConfig, dataSources, mock(ComputeNodeInstanceContext.class), Collections.emptyList());
    }
    
    private ShardingSphereMetaData createMetaData(final ShardingRule rule) {
        Collection<ShardingSphereTable> tables = new LinkedList<>();
        for (String each : Arrays.asList("t_order", "t_order_item", "t_user", "t_config")) {
            tables.add(new ShardingSphereTable(each, Arrays.asList(createColumn("order_id"), createColumn("user_id")), Collections.emptyList(), Collections.emptyList(), TableType.TABLE));
        }
        ConfigurationProperties props = new ConfigurationProperties(new Properties());
        ShardingSphereDatabase database = new ShardingSphereDatabase("foo_db", databaseType, mock(ResourceMetaData.class), new RuleMetaData(Collections.singleton(rule)),
                Collections.singleton(new ShardingSphereSchema("foo_db", databaseType, tables, Collections.emptyList())), props);
        return new ShardingSphereMetaData(Collections.singleton(database), mock(ResourceMetaData.class), new RuleMetaData(Collections.emptyList()), props);
    }
    
    private ShardingSphereColumn createColumn(final String name) {
        return new ShardingSphereColumn(name, Types.INTEGER, false, false, false, true, false, true);
    }
    
    private static Stream<Arguments> isNeedFullRouteArguments() {
        return Stream.of(
                Arguments.of("no_combine", "SELECT order_id FROM t_order WHERE order_id = 1", false),
                Arguments.of("union_with_condition_in_left_branch", "SELECT order_id FROM t_order WHERE order_id = 1 UNION SELECT order_id FROM t_order_item", true),
                Arguments.of("union_with_condition_in_right_branch", "SELECT order_id FROM t_order UNION SELECT order_id FROM t_order_item WHERE order_id IN (1, 2)", true),
                Arguments.of("union_all_with_condition_in_one_branch", "SELECT user_id + 1 FROM t_order WHERE order_id = 1 UNION ALL SELECT user_id FROM t_order_item", true),
                Arguments.of("union_with_condition_in_all_branches", "SELECT order_id FROM t_order WHERE order_id = 1 UNION SELECT order_id FROM t_order_item WHERE order_id = 2", false),
                Arguments.of("union_with_non_sharding_condition_in_or",
                        "SELECT order_id FROM t_order WHERE order_id = 1 UNION SELECT order_id FROM t_order_item WHERE order_id = 2 OR user_id = 3", true),
                Arguments.of("union_with_condition_in_same_in_subquery",
                        "SELECT order_id FROM t_order WHERE order_id = 1 UNION SELECT order_id FROM t_order_item WHERE order_id IN (SELECT order_id FROM t_order WHERE order_id = 1)", false),
                Arguments.of("union_with_condition_only_in_or_in_subquery",
                        "SELECT order_id FROM t_order WHERE order_id = 1 UNION SELECT 7 FROM t_order_item WHERE user_id = 7 OR order_id IN (SELECT order_id FROM t_order WHERE order_id = 1)", true),
                Arguments.of("union_with_different_in_subquery",
                        "SELECT order_id FROM t_order WHERE order_id = 1 UNION SELECT order_id FROM t_order_item WHERE user_id IN (SELECT order_id FROM t_order WHERE order_id = 1)", false),
                Arguments.of("union_with_condition_in_join",
                        "SELECT order_id FROM t_order WHERE order_id = 1 UNION SELECT o.order_id FROM t_order o JOIN t_order_item i ON o.order_id = i.order_id AND i.order_id = 1", false),
                Arguments.of("union_with_binding_join", "SELECT order_id FROM t_order WHERE order_id = 1 UNION SELECT o.order_id FROM t_order o JOIN t_order_item i ON o.order_id = i.order_id", true),
                Arguments.of("union_with_non_sharding_column_join",
                        "SELECT order_id FROM t_order WHERE order_id = 1 UNION SELECT o.order_id FROM t_order o JOIN t_order_item i ON o.user_id = i.user_id", false),
                Arguments.of("union_with_inner_join_single_table",
                        "SELECT order_id FROM t_order WHERE order_id = 1 UNION ALL SELECT o.order_id FROM t_order o JOIN t_config c ON o.user_id = c.user_id", true),
                Arguments.of("union_with_outer_join_single_table",
                        "SELECT order_id FROM t_order WHERE order_id = 1 UNION ALL SELECT c.order_id FROM t_order o RIGHT JOIN t_config c ON o.user_id = c.user_id", false),
                Arguments.of("union_with_non_binding_table", "SELECT order_id FROM t_order WHERE order_id = 1 UNION SELECT order_id FROM t_user", true),
                Arguments.of("union_all_with_non_binding_table", "SELECT order_id FROM t_order WHERE order_id = 1 UNION ALL SELECT order_id FROM t_user", false),
                Arguments.of("union_with_single_table", "SELECT order_id FROM t_order WHERE order_id = 1 UNION SELECT order_id FROM t_config", false),
                Arguments.of("union_all_with_constant_branch", "SELECT order_id FROM t_order WHERE order_id = 1 UNION ALL SELECT 1 UNION ALL SELECT order_id FROM t_order_item", false),
                Arguments.of("union_with_constant_branch", "SELECT order_id FROM t_order WHERE order_id = 1 UNION SELECT 1 UNION SELECT order_id FROM t_order_item", true),
                Arguments.of("union_with_aggregation_in_left_branch", "SELECT COUNT(*) FROM t_order WHERE order_id = 1 UNION SELECT user_id FROM t_order_item", false),
                Arguments.of("union_all_with_distinct_in_left_branch", "SELECT DISTINCT user_id FROM t_order WHERE order_id = 1 UNION ALL SELECT user_id FROM t_order_item", false),
                Arguments.of("union_all_with_distinct_in_right_branch", "SELECT user_id FROM t_order WHERE order_id = 1 UNION ALL SELECT DISTINCT user_id FROM t_order_item", false),
                Arguments.of("union_all_with_group_by_branch", "SELECT user_id FROM t_order WHERE order_id = 1 UNION ALL SELECT user_id FROM t_order_item GROUP BY user_id", false),
                Arguments.of("union_all_with_limit_branch", "SELECT user_id FROM t_order WHERE order_id = 1 UNION ALL (SELECT user_id FROM t_order_item ORDER BY user_id LIMIT 1)", false),
                Arguments.of("union_with_function_projection", "SELECT user_id FROM t_order WHERE order_id = 1 UNION SELECT ABS(user_id) FROM t_order_item", false),
                Arguments.of("union_mixed_with_union_all",
                        "SELECT user_id FROM t_order WHERE order_id = 1 UNION SELECT user_id FROM t_order_item UNION ALL SELECT user_id FROM t_order WHERE order_id = 1", false),
                Arguments.of("union_all_mixed_with_union",
                        "SELECT user_id FROM t_order WHERE order_id = 1 UNION ALL SELECT user_id FROM t_order_item UNION SELECT user_id FROM t_order WHERE order_id = 1", true),
                Arguments.of("union_with_cte", "WITH cte AS (SELECT order_id FROM t_order) SELECT order_id FROM cte WHERE order_id = 1 UNION SELECT order_id FROM t_order_item", false),
                Arguments.of("intersect_with_condition_in_one_branch", "SELECT user_id FROM t_order INTERSECT SELECT user_id FROM t_order_item WHERE order_id = 1", false),
                Arguments.of("except_with_condition_in_left_branch", "SELECT user_id FROM t_order WHERE order_id = 1 EXCEPT SELECT user_id FROM t_order_item", false),
                Arguments.of("except_with_condition_in_right_branch", "SELECT user_id FROM t_order EXCEPT SELECT user_id FROM t_order_item WHERE order_id = 1", false),
                Arguments.of("except_on_sharding_column", "SELECT order_id FROM t_order EXCEPT SELECT order_id FROM t_order_item WHERE order_id = 1", true),
                Arguments.of("derived_union_all_with_outer_condition", "SELECT * FROM (SELECT order_id FROM t_order UNION ALL SELECT order_id FROM t_order_item) u WHERE order_id = 1", false),
                Arguments.of("nested_derived_union_all_with_outer_condition",
                        "SELECT * FROM (SELECT * FROM (SELECT order_id FROM t_order UNION ALL SELECT order_id FROM t_order_item) u) v WHERE order_id = 1", false),
                Arguments.of("derived_union_all_with_joined_condition",
                        "SELECT u.order_id FROM (SELECT order_id FROM t_order UNION ALL SELECT order_id FROM t_order_item) u JOIN t_order o ON u.order_id = o.order_id WHERE o.order_id = 1", false),
                Arguments.of("derived_union_all_with_outer_condition_on_other_column",
                        "SELECT * FROM (SELECT order_id AS x, order_id AS y FROM t_order UNION ALL SELECT order_id AS x, user_id AS y FROM t_order_item) u WHERE y = 1", true),
                Arguments.of("derived_union_all_with_outer_condition_on_same_column",
                        "SELECT * FROM (SELECT order_id AS x, user_id AS y FROM t_order UNION ALL SELECT order_id AS x, user_id AS y FROM t_order_item) u WHERE x = 1", false),
                Arguments.of("derived_union_without_sharding_column", "SELECT * FROM (SELECT user_id FROM t_order WHERE order_id = 1 UNION SELECT user_id FROM t_order_item) u", false),
                Arguments.of("derived_union_on_sharding_column", "SELECT * FROM (SELECT order_id FROM t_order WHERE order_id = 1 UNION SELECT order_id FROM t_order_item) u", true),
                Arguments.of("derived_union_all_with_aggregation", "SELECT COUNT(*) FROM (SELECT user_id FROM t_order WHERE order_id = 1 UNION ALL SELECT user_id FROM t_order_item) u", true),
                Arguments.of("derived_union_all_with_distinct_aggregation",
                        "SELECT COUNT(DISTINCT user_id) FROM (SELECT user_id FROM t_order WHERE order_id = 1 UNION ALL SELECT user_id FROM t_order_item) u", false),
                Arguments.of("derived_union_all_with_window_function",
                        "SELECT COUNT(*) OVER () FROM (SELECT user_id FROM t_order WHERE order_id = 1 UNION ALL SELECT user_id FROM t_order_item) u", false),
                Arguments.of("in_subquery_with_union",
                        "SELECT user_id FROM t_order WHERE order_id IN (SELECT order_id FROM t_order WHERE order_id = 1 UNION SELECT order_id FROM t_order_item)", true));
    }
    
    @Test
    void assertIsNeedFullRouteWithSingleTableJoinOnMultipleDataSources() {
        String sql = "SELECT COUNT(*) FROM (SELECT order_id FROM t_order WHERE order_id = 1 UNION ALL SELECT o.order_id FROM t_order o JOIN t_config c ON o.user_id = c.user_id) u";
        assertTrue(isNeedFullRoute("foo_ds_0", sql));
        assertFalse(isNeedFullRoute("foo_ds_${0..1}", sql));
    }
}
