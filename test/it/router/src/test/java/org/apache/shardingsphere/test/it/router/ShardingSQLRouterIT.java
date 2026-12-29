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

package org.apache.shardingsphere.test.it.router;

import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.algorithm.core.config.AlgorithmConfiguration;
import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.binder.engine.SQLBindEngine;
import org.apache.shardingsphere.infra.config.props.ConfigurationProperties;
import org.apache.shardingsphere.infra.datanode.DataNode;
import org.apache.shardingsphere.infra.exception.generic.UnsupportedSQLOperationException;
import org.apache.shardingsphere.infra.hint.HintManager;
import org.apache.shardingsphere.infra.hint.HintValueContext;
import org.apache.shardingsphere.infra.instance.ComputeNodeInstanceContext;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.resource.ResourceMetaData;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereColumn;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.apache.shardingsphere.infra.parser.SQLParserEngine;
import org.apache.shardingsphere.infra.route.context.RouteContext;
import org.apache.shardingsphere.infra.route.context.RouteMapper;
import org.apache.shardingsphere.infra.route.context.RouteUnit;
import org.apache.shardingsphere.infra.route.engine.SQLRouteEngine;
import org.apache.shardingsphere.infra.session.connection.ConnectionContext;
import org.apache.shardingsphere.infra.session.query.QueryContext;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.infra.util.props.PropertiesBuilder;
import org.apache.shardingsphere.infra.util.props.PropertiesBuilder.Property;
import org.apache.shardingsphere.parser.rule.SQLParserRule;
import org.apache.shardingsphere.parser.rule.builder.DefaultSQLParserRuleConfigurationBuilder;
import org.apache.shardingsphere.sharding.algorithm.sharding.mod.ModShardingAlgorithm;
import org.apache.shardingsphere.sharding.api.config.ShardingRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.rule.ShardingTableReferenceRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.rule.ShardingTableRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.strategy.sharding.HintShardingStrategyConfiguration;
import org.apache.shardingsphere.sharding.api.config.strategy.sharding.StandardShardingStrategyConfiguration;
import org.apache.shardingsphere.sharding.rule.ShardingRule;
import org.apache.shardingsphere.test.infra.fixture.jdbc.MockedDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import javax.sql.DataSource;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ShardingSQLRouterIT {
    
    private static final String DATABASE_NAME = "foo_db";
    
    private static final String ORDERED_GROUP_CONCAT_SQL = "SELECT %s FROM t_order WHERE user_id IN (?, ?)";
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("getTestArguments")
    void assertRoute(final String name, final String sql, final List<Object> params, final Set<String> expectedRouteUnits, final List<Set<String>> expectedOriginalDataNodes) {
        RouteContext actual = route(sql, params);
        assertThat(getRouteUnitSignatures(actual), is(expectedRouteUnits));
        assertThat(getOriginalDataNodeSignatures(actual), is(expectedOriginalDataNodes));
    }
    
    private static Stream<Arguments> getTestArguments() {
        return Stream.of(
                Arguments.of("oneTableDifferentConditionWithFederation",
                        "SELECT (SELECT MAX(id) FROM t_order b WHERE b.user_id =? ) FROM t_order a WHERE user_id = ? ", Arrays.asList(3, 2),
                        createRouteUnits("ds_0:t_order=t_order_0", "ds_1:t_order=t_order_1"),
                        createOriginalDataNodes("ds_1.t_order_1", "ds_0.t_order_0")),
                Arguments.of("oneTableSameConditionWithFederation",
                        "SELECT (SELECT MAX(id) FROM t_order b WHERE b.user_id = ? AND b.user_id = a.user_id) FROM t_order a WHERE user_id = ? ", Arrays.asList(1, 1),
                        createRouteUnits("ds_1:t_order=t_order_1"), createOriginalDataNodes("ds_1.t_order_1")),
                Arguments.of("bindingTableWithFederation",
                        "SELECT (SELECT MAX(id) FROM t_order_item b WHERE b.user_id = ?) FROM t_order a WHERE user_id = ? ", Arrays.asList(1, 1),
                        createRouteUnits("ds_1:t_order_item=t_order_item_1"), createOriginalDataNodes("ds_1.t_order_item_1")),
                Arguments.of("subqueryInSubqueryError",
                        "SELECT (SELECT status FROM t_order b WHERE b.user_id =? AND status = (SELECT status FROM t_order b WHERE b.user_id =?)) as c FROM t_order a "
                                + "WHERE status = (SELECT status FROM t_order b WHERE b.user_id =? AND status = (SELECT status FROM t_order b WHERE b.user_id =?))",
                        Arrays.asList(11, 2, 1, 1), createRouteUnits("ds_0:t_order=t_order_0", "ds_1:t_order=t_order_1"),
                        createOriginalDataNodes("ds_1.t_order_1", "ds_0.t_order_0", "ds_1.t_order_1")),
                Arguments.of("subqueryInSubquery",
                        "SELECT (SELECT status FROM t_order b WHERE b.user_id =? AND status = (SELECT status FROM t_order b WHERE b.user_id =?)) as c FROM t_order a "
                                + "WHERE status = (SELECT status FROM t_order b WHERE b.user_id =? AND status = (SELECT status FROM t_order b WHERE b.user_id =?))",
                        Arrays.asList(1, 1, 1, 1), createRouteUnits("ds_1:t_order=t_order_1"), createOriginalDataNodes("ds_1.t_order_1")),
                Arguments.of("subqueryInFromError",
                        "SELECT b.status FROM t_order b join (SELECT user_id,status FROM t_order b WHERE b.user_id =?) c ON b.user_id = c.user_id WHERE b.user_id =? ",
                        Arrays.asList(11, 1), createRouteUnits("ds_1:t_order=t_order_1"), createOriginalDataNodes("ds_1.t_order_1", "ds_1.t_order_1")),
                Arguments.of("subqueryInFrom",
                        "SELECT b.status FROM t_order b join (SELECT user_id,status FROM t_order b WHERE b.user_id =?) c ON b.user_id = c.user_id WHERE b.user_id =? ",
                        Arrays.asList(1, 1), createRouteUnits("ds_1:t_order=t_order_1"), createOriginalDataNodes("ds_1.t_order_1")),
                Arguments.of("subqueryForAggregation",
                        "SELECT count(*) FROM t_order WHERE user_id = (SELECT user_id FROM t_order WHERE user_id =?) ", Collections.singletonList(1),
                        createRouteUnits("ds_1:t_order=t_order_1"), createOriginalDataNodes("ds_1.t_order_1")),
                Arguments.of("subqueryForBinding",
                        "SELECT count(*) FROM t_order WHERE user_id = (SELECT user_id FROM t_order_item WHERE user_id =?) ", Collections.singletonList(1),
                        createRouteUnits("ds_1:t_order_item=t_order_item_1"), createOriginalDataNodes("ds_1.t_order_item_1")));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("getSmokeTestArguments")
    void assertRouteWithoutException(final String name, final String sql, final List<Object> params) {
        RouteContext actual = assertDoesNotThrow(() -> route(sql, params));
        assertFalse(actual.getRouteUnits().isEmpty());
    }
    
    private static Stream<Arguments> getSmokeTestArguments() {
        return Stream.of(
                Arguments.of("bindingTableWithDifferentValueWithFederation",
                        "SELECT (SELECT MAX(id) FROM t_order_item b WHERE b.user_id = ? ) FROM t_order a WHERE user_id = ? ", Arrays.asList(2, 3)),
                Arguments.of("twoTableWithDifferentOperatorWithFederation",
                        "SELECT (SELECT MAX(id) FROM t_order_item b WHERE b.user_id in(?,?)) FROM t_order a WHERE user_id = ? ", Arrays.asList(1, 2, 1)),
                Arguments.of("twoTableWithInWithFederation",
                        "SELECT (SELECT MAX(id) FROM t_order_item b WHERE b.user_id in(?,?)) FROM t_order a WHERE user_id in(?,?) ", Arrays.asList(1, 2, 1, 3)));
    }
    
    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("getVersionDependentOrderedGroupConcatArguments")
    void assertRouteVersionDependentOrderedGroupConcatAcrossDataNodes(final String dialect, final String scenario, final String expression) {
        String sql = String.format(ORDERED_GROUP_CONCAT_SQL, expression);
        DatabaseType databaseType = getGroupConcatDatabaseType(dialect);
        UnsupportedSQLOperationException actual = assertThrows(UnsupportedSQLOperationException.class, () -> route(sql, Arrays.asList(0, 1), databaseType));
        assertThat(actual.getMessage(), is("Unsupported SQL operation: version-dependent GROUP_CONCAT DISTINCT query across multiple data nodes."));
    }
    
    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("getVersionDependentOrderedGroupConcatArguments")
    void assertRouteVersionDependentOrderedGroupConcatOnSingleDataNode(final String dialect, final String scenario, final String expression) {
        RouteContext actual = route(String.format(ORDERED_GROUP_CONCAT_SQL, expression), Arrays.asList(1, 1), getGroupConcatDatabaseType(dialect));
        assertThat(getRouteUnitSignatures(actual), is(createRouteUnits("ds_1:t_order=t_order_1")));
    }
    
    private static Stream<Arguments> getVersionDependentOrderedGroupConcatArguments() {
        return Stream.of("MySQL", "MariaDB").flatMap(dialect -> {
            String version = "MySQL".equals(dialect) ? "80400" : "110400";
            return Stream.of(
                    Arguments.of(dialect, "argument count", String.format("GROUP_CONCAT(DISTINCT status /*!%1$s , id */ ORDER BY status /*!%1$s , id */)", version)),
                    Arguments.of(dialect, "separator", String.format("GROUP_CONCAT(DISTINCT status ORDER BY status /*!%s SEPARATOR ':' */)", version)));
        });
    }
    
    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("getVersionIndependentOrderedGroupConcatArguments")
    void assertRouteVersionIndependentOrderedGroupConcatAcrossDataNodes(final String dialect, final String scenario, final String expression) {
        RouteContext actual = route(String.format(ORDERED_GROUP_CONCAT_SQL, expression), Arrays.asList(0, 1), getGroupConcatDatabaseType(dialect));
        assertThat(getRouteUnitSignatures(actual), is(createRouteUnits("ds_0:t_order=t_order_0", "ds_0:t_order=t_order_1", "ds_1:t_order=t_order_0", "ds_1:t_order=t_order_1")));
    }
    
    private static Stream<Arguments> getVersionIndependentOrderedGroupConcatArguments() {
        return Stream.of("MySQL", "MariaDB").flatMap(dialect -> {
            String version = "MySQL".equals(dialect) ? "80400" : "110400";
            return Stream.of(
                    Arguments.of(dialect, "implicit separator", "GROUP_CONCAT(DISTINCT status ORDER BY status)"),
                    Arguments.of(dialect, "explicit default separator", String.format("GROUP_CONCAT(DISTINCT status ORDER BY status /*!%s SEPARATOR ',' */)", version)),
                    Arguments.of(dialect, "sorting comma", String.format("GROUP_CONCAT(DISTINCT status ORDER BY status /*!%s , status */)", version)));
        });
    }
    
    private static DatabaseType getGroupConcatDatabaseType(final String dialect) {
        DatabaseType mysqlDatabaseType = TypedSPILoader.getService(DatabaseType.class, "MySQL");
        if ("MySQL".equals(dialect)) {
            return mysqlDatabaseType;
        }
        DatabaseType result = mock(DatabaseType.class);
        when(result.getType()).thenReturn(dialect);
        when(result.getTrunkDatabaseType()).thenReturn(Optional.of(mysqlDatabaseType));
        return result;
    }
    
    @Test
    void assertRouteWithHint() {
        try (HintManager hintManager = HintManager.getInstance()) {
            hintManager.addDatabaseShardingValue("t_hint_test", 1);
            hintManager.addTableShardingValue("t_hint_test", 1);
            String sql = "SELECT COUNT(*) FROM t_hint_test WHERE user_id = (SELECT user_id FROM t_hint_test WHERE user_id IN (?,?,?)) ";
            RouteContext actual = route(sql, Arrays.asList(1, 3, 5));
            assertThat(getRouteUnitSignatures(actual), is(createRouteUnits("ds_1:t_hint_test=t_hint_test_1")));
            assertThat(getOriginalDataNodeSignatures(actual), is(Collections.emptyList()));
        }
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("getExplainWithHintArguments")
    void assertRouteForExplainWithHint(final String name, final String logicTableName, final String hintTableName, final Collection<Integer> databaseHintValues,
                                       final Collection<Integer> tableHintValues, final Set<String> expectedRouteUnits) {
        try (HintManager hintManager = HintManager.getInstance()) {
            for (int each : databaseHintValues) {
                hintManager.addDatabaseShardingValue(hintTableName, each);
            }
            for (int each : tableHintValues) {
                hintManager.addTableShardingValue(hintTableName, each);
            }
            RouteContext actual = route("EXPLAIN SELECT user_id FROM " + logicTableName + " WHERE user_id = ?", Collections.singletonList(1));
            assertThat(getRouteUnitSignatures(actual), is(expectedRouteUnits));
        }
    }
    
    private static Stream<Arguments> getExplainWithHintArguments() {
        return Stream.of(
                Arguments.of("nonFirstNode", "t_hint_test", "t_hint_test", Collections.singleton(1), Collections.singleton(1), createRouteUnits("ds_1:t_hint_test=t_hint_test_1")),
                Arguments.of("multipleDatabases", "t_hint_test", "t_hint_test", Arrays.asList(0, 1), Collections.singleton(1),
                        createRouteUnits("ds_0:t_hint_test=t_hint_test_1", "ds_1:t_hint_test=t_hint_test_1")),
                Arguments.of("multipleTables", "t_hint_test", "t_hint_test", Collections.singleton(1), Arrays.asList(0, 1),
                        createRouteUnits("ds_1:t_hint_test=t_hint_test_0", "ds_1:t_hint_test=t_hint_test_1")),
                Arguments.of("databaseHintOnly", "t_hint_test", "t_hint_test", Collections.singleton(1), Collections.emptyList(),
                        createRouteUnits("ds_1:t_hint_test=t_hint_test_0", "ds_1:t_hint_test=t_hint_test_1")),
                Arguments.of("tableHintOnly", "t_hint_test", "t_hint_test", Collections.emptyList(), Collections.singleton(1),
                        createRouteUnits("ds_0:t_hint_test=t_hint_test_1", "ds_1:t_hint_test=t_hint_test_1")),
                Arguments.of("withoutHintValues", "t_hint_test", "t_hint_test", Collections.emptyList(), Collections.emptyList(), createRouteUnits("ds_0:t_hint_test=t_hint_test_0")),
                Arguments.of("uppercaseTable", "T_HINT_TEST", "T_HINT_TEST", Collections.singleton(1), Collections.singleton(1), createRouteUnits("ds_1:T_HINT_TEST=t_hint_test_1")),
                Arguments.of("uppercaseTableHintOnly", "T_HINT_TEST", "T_HINT_TEST", Collections.emptyList(), Collections.singleton(1),
                        createRouteUnits("ds_0:T_HINT_TEST=t_hint_test_1", "ds_1:T_HINT_TEST=t_hint_test_1")),
                Arguments.of("mismatchedHintKey", "T_HINT_TEST", "t_hint_test", Collections.singleton(1), Collections.singleton(1), createRouteUnits("ds_0:T_HINT_TEST=t_hint_test_0")));
    }
    
    @Test
    void assertRouteForExplainWithDatabaseHint() {
        try (HintManager hintManager = HintManager.getInstance()) {
            hintManager.setDatabaseShardingValue(1);
            RouteContext actual = route("EXPLAIN SELECT user_id FROM t_hint_test", Collections.emptyList());
            assertThat(getRouteUnitSignatures(actual), is(createRouteUnits("ds_1:t_hint_test=t_hint_test_0", "ds_1:t_hint_test=t_hint_test_1")));
        }
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("getExplainWithMixedHintArguments")
    void assertRouteForExplainWithMixedHint(final String name, final String logicTableName, final String hintTableName, final Set<String> expectedRouteUnits) {
        try (HintManager hintManager = HintManager.getInstance()) {
            hintManager.addDatabaseShardingValue(hintTableName, 1);
            ShardingTableRuleConfiguration tableConfig = createHintTableRule();
            tableConfig.setTableShardingStrategy(new StandardShardingStrategyConfiguration("user_id", "t_hint_test_inline"));
            ConfigurationProperties props = new ConfigurationProperties(new Properties());
            ShardingSphereDatabase database = createDatabase(TypedSPILoader.getService(DatabaseType.class, "MySQL"), createShardingRule(tableConfig), props);
            RouteContext actual = route("EXPLAIN SELECT user_id FROM " + logicTableName + " WHERE user_id = ?", Collections.singletonList(0), database, props);
            assertThat(getRouteUnitSignatures(actual), is(expectedRouteUnits));
        }
    }
    
    private static Stream<Arguments> getExplainWithMixedHintArguments() {
        return Stream.of(
                Arguments.of("lowercaseTable", "t_hint_test", "t_hint_test", createRouteUnits("ds_1:t_hint_test=t_hint_test_0")),
                Arguments.of("uppercaseTable", "T_HINT_TEST", "T_HINT_TEST", createRouteUnits("ds_1:T_HINT_TEST=t_hint_test_0")),
                Arguments.of("mismatchedHintKey", "T_HINT_TEST", "t_hint_test", createRouteUnits("ds_0:T_HINT_TEST=t_hint_test_0")));
    }
    
    @Test
    void assertRouteForExplainUpdateWithHint() {
        try (HintManager hintManager = HintManager.getInstance()) {
            hintManager.addDatabaseShardingValue("t_hint_test", 1);
            hintManager.addTableShardingValue("t_hint_test", 1);
            RouteContext actual = route("EXPLAIN UPDATE t_hint_test SET user_id = 1 WHERE user_id = ?", Collections.singletonList(0));
            assertThat(getRouteUnitSignatures(actual), is(createRouteUnits("ds_0:t_hint_test=t_hint_test_0")));
        }
    }
    
    @Test
    void assertRouteForExplainJoinWithHint() {
        try (HintManager hintManager = HintManager.getInstance()) {
            hintManager.addDatabaseShardingValue("t_hint_test", 1);
            hintManager.addTableShardingValue("t_hint_test", 1);
            RouteContext actual = route("EXPLAIN SELECT a.user_id FROM t_hint_test a JOIN t_hint_test b ON a.user_id = b.user_id WHERE a.user_id = ?", Collections.singletonList(1));
            assertThat(getRouteUnitSignatures(actual), is(createRouteUnits("ds_0:t_hint_test=t_hint_test_0")));
        }
    }
    
    @Test
    void assertRouteDatabaseOnlyJoin() {
        RouteContext actual = routeDatabaseOnlyJoin("SELECT i.* FROM t_order o, t_order_item i WHERE o.order_id = i.order_id AND o.user_id = i.user_id", Collections.emptyList());
        assertThat(actual.getRouteUnits().size(), is(3));
        assertThat(getRouteUnitSignatures(actual), is(createRouteUnits(
                "ds_0:t_order=t_order,t_order_item=t_order_item", "ds_1:t_order=t_order,t_order_item=t_order_item", "ds_2:t_order=t_order,t_order_item=t_order_item")));
    }
    
    @Test
    void assertRouteDatabaseOnlyJoinWithShardingCondition() {
        RouteContext actual = routeDatabaseOnlyJoin("SELECT i.* FROM t_order o, t_order_item i WHERE o.order_id = i.order_id AND o.user_id = i.user_id AND o.user_id = ?",
                Collections.singletonList(1));
        assertThat(actual.getRouteUnits().size(), is(1));
        assertThat(getRouteUnitSignatures(actual), is(createRouteUnits("ds_1:t_order=t_order,t_order_item=t_order_item")));
    }
    
    private static RouteContext routeDatabaseOnlyJoin(final String sql, final List<Object> params) {
        DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "MySQL");
        ShardingRuleConfiguration config = new ShardingRuleConfiguration();
        Collection<ShardingSphereTable> tables = new ArrayList<>(2);
        for (String each : Arrays.asList("t_order", "t_order_item")) {
            config.getTables().add(new ShardingTableRuleConfiguration(each, String.format("<LITERAL>ds_0.%s, ds_1.%s, ds_2.%s", each, each, each)));
            tables.add(new ShardingSphereTable(each, Arrays.asList(new ShardingSphereColumn("order_id", Types.BIGINT, false, false, false, true, false, false),
                    new ShardingSphereColumn("user_id", Types.INTEGER, false, false, false, true, false, false)), Collections.emptyList(), Collections.emptyList()));
        }
        config.setDefaultDatabaseShardingStrategy(new StandardShardingStrategyConfiguration("user_id", "database_mod"));
        config.getShardingAlgorithms().put("database_mod", new AlgorithmConfiguration("CLASS_BASED", PropertiesBuilder.build(new Property("strategy", "STANDARD"),
                new Property("algorithmClassName", ModShardingAlgorithm.class.getName()), new Property("sharding-count", "2"))));
        Map<String, DataSource> dataSources = new LinkedHashMap<>(3, 1F);
        for (String each : Arrays.asList("ds_0", "ds_1", "ds_2")) {
            dataSources.put(each, new MockedDataSource());
        }
        ShardingRule shardingRule = new ShardingRule(config, dataSources, mock(ComputeNodeInstanceContext.class), Collections.emptyList());
        ConfigurationProperties props = new ConfigurationProperties(new Properties());
        ShardingSphereSchema schema = new ShardingSphereSchema(DATABASE_NAME, databaseType, tables, Collections.emptyList());
        ShardingSphereDatabase database = new ShardingSphereDatabase(DATABASE_NAME, databaseType, mock(ResourceMetaData.class, RETURNS_DEEP_STUBS),
                new RuleMetaData(Collections.singleton(shardingRule)), Collections.singleton(schema), props);
        return route(sql, params, database, props);
    }
    
    private static RouteContext route(final String sql, final List<Object> params) {
        return route(sql, params, TypedSPILoader.getService(DatabaseType.class, "MySQL"));
    }
    
    private static RouteContext route(final String sql, final List<Object> params, final DatabaseType databaseType) {
        ShardingRule shardingRule = createShardingRule(createHintTableRule());
        ConfigurationProperties props = new ConfigurationProperties(new Properties());
        ShardingSphereDatabase database = createDatabase(databaseType, shardingRule, props);
        return route(sql, params, database, props);
    }
    
    private static RouteContext route(final String sql, final List<Object> params, final ShardingSphereDatabase database, final ConfigurationProperties props) {
        DatabaseType databaseType = database.getProtocolType();
        RuleMetaData globalRuleMetaData = mock(RuleMetaData.class);
        ShardingSphereMetaData metaData = new ShardingSphereMetaData(Collections.singleton(database), mock(), globalRuleMetaData, props);
        SQLParserEngine parserEngine = new SQLParserRule(new DefaultSQLParserRuleConfigurationBuilder().build()).getSQLParserEngine(databaseType);
        SQLStatementContext sqlStatementContext = new SQLBindEngine(metaData, DATABASE_NAME, new HintValueContext()).bind(parserEngine.parse(sql, false));
        ConnectionContext connectionContext = new ConnectionContext(Collections::emptySet);
        connectionContext.setCurrentDatabaseName(DATABASE_NAME);
        QueryContext queryContext = new QueryContext(sqlStatementContext, sql, params, new HintValueContext(), connectionContext, metaData);
        return new SQLRouteEngine(database.getRuleMetaData().getRules(), props).route(queryContext, globalRuleMetaData, database);
    }
    
    private static ShardingSphereDatabase createDatabase(final DatabaseType databaseType, final ShardingRule shardingRule, final ConfigurationProperties props) {
        return new ShardingSphereDatabase(DATABASE_NAME, databaseType, mock(ResourceMetaData.class, RETURNS_DEEP_STUBS), new RuleMetaData(Collections.singleton(shardingRule)),
                buildSchemas(databaseType), props);
    }
    
    private static Collection<ShardingSphereSchema> buildSchemas(final DatabaseType databaseType) {
        Collection<ShardingSphereTable> tables = new LinkedList<>();
        tables.add(new ShardingSphereTable("t_order", Arrays.asList(
                new ShardingSphereColumn("id", Types.INTEGER, true, false, false, true, false, false),
                new ShardingSphereColumn("user_id", Types.INTEGER, false, false, false, true, false, false),
                new ShardingSphereColumn("status", Types.VARCHAR, false, false, false, true, false, false)), Collections.emptyList(), Collections.emptyList()));
        tables.add(new ShardingSphereTable("t_order_item", Arrays.asList(
                new ShardingSphereColumn("id", Types.INTEGER, true, false, false, true, false, false),
                new ShardingSphereColumn("user_id", Types.INTEGER, false, false, false, true, false, false)), Collections.emptyList(), Collections.emptyList()));
        tables.add(new ShardingSphereTable("t_hint_test", Collections.singleton(
                new ShardingSphereColumn("user_id", Types.INTEGER, true, false, false, true, false, false)), Collections.emptyList(), Collections.emptyList()));
        return Collections.singleton(new ShardingSphereSchema(DATABASE_NAME, databaseType, tables, Collections.emptyList()));
    }
    
    private static ShardingRule createShardingRule(final ShardingTableRuleConfiguration hintTableConfig) {
        ShardingRuleConfiguration config = new ShardingRuleConfiguration();
        config.getTables().add(createInlineTableRule("t_order"));
        config.getTables().add(createInlineTableRule("t_order_item"));
        config.getTables().add(hintTableConfig);
        config.getBindingTableGroups().add(new ShardingTableReferenceRuleConfiguration("foo", "t_order,t_order_item"));
        config.getShardingAlgorithms().put("ds_inline", createAlgorithm("INLINE", "ds_${user_id % 2}"));
        config.getShardingAlgorithms().put("t_order_inline", createAlgorithm("INLINE", "t_order_${user_id % 2}"));
        config.getShardingAlgorithms().put("t_order_item_inline", createAlgorithm("INLINE", "t_order_item_${user_id % 2}"));
        config.getShardingAlgorithms().put("ds_hint_inline", createAlgorithm("HINT_INLINE", "ds_${value % 2}"));
        config.getShardingAlgorithms().put("t_hint_test_hint_inline", createAlgorithm("HINT_INLINE", "t_hint_test_${value % 2}"));
        config.getShardingAlgorithms().put("t_hint_test_inline", createAlgorithm("INLINE", "t_hint_test_${user_id % 2}"));
        Map<String, DataSource> dataSources = new LinkedHashMap<>(3);
        dataSources.put("ds_0", new MockedDataSource());
        dataSources.put("ds_1", new MockedDataSource());
        return new ShardingRule(config, dataSources, mock(ComputeNodeInstanceContext.class), Collections.emptyList());
    }
    
    private static ShardingTableRuleConfiguration createInlineTableRule(final String tableName) {
        ShardingTableRuleConfiguration result = new ShardingTableRuleConfiguration(tableName, String.format("ds_${0..1}.%s_${0..1}", tableName));
        result.setDatabaseShardingStrategy(new StandardShardingStrategyConfiguration("user_id", "ds_inline"));
        result.setTableShardingStrategy(new StandardShardingStrategyConfiguration("user_id", tableName + "_inline"));
        return result;
    }
    
    private static ShardingTableRuleConfiguration createHintTableRule() {
        ShardingTableRuleConfiguration result = new ShardingTableRuleConfiguration("t_hint_test", "ds_${0..1}.t_hint_test_${0..1}");
        result.setDatabaseShardingStrategy(new HintShardingStrategyConfiguration("ds_hint_inline"));
        result.setTableShardingStrategy(new HintShardingStrategyConfiguration("t_hint_test_hint_inline"));
        return result;
    }
    
    private static AlgorithmConfiguration createAlgorithm(final String type, final String expression) {
        return new AlgorithmConfiguration(type, PropertiesBuilder.build(new Property("algorithm-expression", expression)));
    }
    
    private static Set<String> getRouteUnitSignatures(final RouteContext routeContext) {
        Set<String> result = new TreeSet<>();
        for (RouteUnit each : routeContext.getRouteUnits()) {
            result.add(getRouteUnitSignature(each));
        }
        return result;
    }
    
    private static String getRouteUnitSignature(final RouteUnit routeUnit) {
        Collection<String> tableMappers = new TreeSet<>();
        for (RouteMapper each : routeUnit.getTableMappers()) {
            tableMappers.add(each.getLogicName() + "=" + each.getActualName());
        }
        return routeUnit.getDataSourceMapper().getActualName() + ":" + String.join(",", tableMappers);
    }
    
    private static List<Set<String>> getOriginalDataNodeSignatures(final RouteContext routeContext) {
        List<Set<String>> result = new LinkedList<>();
        for (Collection<DataNode> each : routeContext.getOriginalDataNodes()) {
            result.add(each.stream().map(dataNode -> dataNode.getDataSourceName() + "." + dataNode.getTableName()).collect(Collectors.toCollection(TreeSet::new)));
        }
        return result;
    }
    
    private static List<Set<String>> createOriginalDataNodes(final String... dataNodes) {
        return Arrays.stream(dataNodes).map(Collections::singleton).collect(Collectors.toList());
    }
    
    private static Set<String> createRouteUnits(final String... routeUnits) {
        return new TreeSet<>(Arrays.asList(routeUnits));
    }
}
