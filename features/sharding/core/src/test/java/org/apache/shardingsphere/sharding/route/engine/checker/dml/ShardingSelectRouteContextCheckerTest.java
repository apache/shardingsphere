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

package org.apache.shardingsphere.sharding.route.engine.checker.dml;

import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.SelectStatementContext;
import org.apache.shardingsphere.infra.binder.engine.SQLBindEngine;
import org.apache.shardingsphere.infra.datanode.DataNode;
import org.apache.shardingsphere.infra.exception.generic.UnsupportedSQLOperationException;
import org.apache.shardingsphere.infra.hint.HintValueContext;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.route.context.RouteContext;
import org.apache.shardingsphere.infra.route.context.RouteMapper;
import org.apache.shardingsphere.infra.route.context.RouteUnit;
import org.apache.shardingsphere.infra.session.query.QueryContext;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.parser.rule.SQLParserRule;
import org.apache.shardingsphere.parser.rule.builder.DefaultSQLParserRuleConfigurationBuilder;
import org.apache.shardingsphere.sharding.exception.syntax.SelectMultipleDataSourcesWithCombineException;
import org.apache.shardingsphere.sharding.route.engine.condition.ShardingCondition;
import org.apache.shardingsphere.sharding.route.engine.condition.ShardingConditions;
import org.apache.shardingsphere.sharding.rule.ShardingRule;
import org.apache.shardingsphere.sql.parser.statement.core.enums.AggregationType;
import org.apache.shardingsphere.sql.parser.statement.core.enums.CombineType;
import org.apache.shardingsphere.sql.parser.statement.core.enums.OrderDirection;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.combine.CombineSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.AggregationProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionsSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.GroupBySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.ExpressionOrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.predicate.HavingSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.WindowItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.Collections;
import java.util.Optional;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ShardingSelectRouteContextCheckerTest {
    
    @Mock
    private ShardingConditions shardingConditions;
    
    @Mock
    private ShardingRule shardingRule;
    
    @Mock
    private QueryContext queryContext;
    
    @Mock
    private RouteContext routeContext;
    
    @Mock
    private ShardingSphereDatabase database;
    
    @Test
    void assertCombineExistsAndRoutesToMultipleDataSources() {
        SelectStatement selectStatement = mock(SelectStatement.class);
        CombineSegment combineSegment = mock(CombineSegment.class);
        when(combineSegment.getCombineType()).thenReturn(CombineType.UNION_ALL);
        when(selectStatement.getCombine()).thenReturn(Optional.of(combineSegment));
        SelectStatementContext selectContext = mock(SelectStatementContext.class);
        when(selectContext.getSqlStatement()).thenReturn(selectStatement);
        when(queryContext.getSqlStatementContext()).thenReturn(selectContext);
        when(routeContext.getRouteUnits()).thenReturn(Arrays.asList(createMockRouteUnit("ds1"), createMockRouteUnit("ds2")));
        assertThrows(SelectMultipleDataSourcesWithCombineException.class,
                () -> new ShardingSelectRouteContextChecker(shardingConditions).check(shardingRule, queryContext, database, mock(), routeContext));
    }
    
    @Test
    void assertCombineExistsAndRoutesToSingleDataSource() {
        SelectStatement selectStatement = mock(SelectStatement.class);
        when(selectStatement.getCombine()).thenReturn(Optional.of(mock(CombineSegment.class)));
        DatabaseType fixtureDatabaseType = createDatabaseType("FIXTURE");
        when(selectStatement.getDatabaseType()).thenReturn(fixtureDatabaseType);
        SelectStatementContext selectContext = mock(SelectStatementContext.class);
        when(selectContext.getSqlStatement()).thenReturn(selectStatement);
        when(queryContext.getSqlStatementContext()).thenReturn(selectContext);
        when(routeContext.getRouteUnits()).thenReturn(Arrays.asList(createMockRouteUnit("ds1"), createMockRouteUnit("ds1")));
        assertDoesNotThrow(() -> new ShardingSelectRouteContextChecker(shardingConditions).check(shardingRule, queryContext, database, mock(), routeContext));
    }
    
    @Test
    void assertNoCombineExists() {
        SelectStatement selectStatement = mock(SelectStatement.class);
        when(selectStatement.getCombine()).thenReturn(Optional.empty());
        DatabaseType fixtureDatabaseType = createDatabaseType("FIXTURE");
        when(selectStatement.getDatabaseType()).thenReturn(fixtureDatabaseType);
        SelectStatementContext selectContext = mock(SelectStatementContext.class);
        when(selectContext.getSqlStatement()).thenReturn(selectStatement);
        when(queryContext.getSqlStatementContext()).thenReturn(selectContext);
        assertDoesNotThrow(() -> new ShardingSelectRouteContextChecker(shardingConditions).check(shardingRule, queryContext, database, mock(), routeContext));
    }
    
    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT amount FROM t_order WHERE order_id = 1 UNION SELECT amount FROM t_order_item WHERE order_id = 2",
            "SELECT amount FROM t_order WHERE order_id = 1 EXCEPT SELECT amount FROM t_order_item WHERE order_id = 2",
            "SELECT amount FROM t_order WHERE order_id = 1 UNION SELECT amount FROM t_order_item WHERE order_id = 2 UNION ALL SELECT amount FROM t_order_item WHERE order_id = 2",
            "SELECT COUNT(*) FROM t_order WHERE order_id = 1 UNION ALL SELECT COUNT(*) FROM t_order_item WHERE order_id = 2",
            "SELECT 1 + COUNT(*) FROM t_order WHERE order_id = 1 UNION ALL SELECT amount FROM t_order_item WHERE order_id = 2",
            "SELECT DISTINCT amount FROM t_order WHERE order_id = 1 UNION ALL SELECT amount FROM t_order_item WHERE order_id = 2",
            "SELECT amount FROM t_order WHERE order_id = 1 UNION ALL SELECT amount FROM t_order_item WHERE order_id = 2 GROUP BY amount",
            "SELECT amount FROM t_order WHERE order_id = 1 UNION ALL SELECT amount FROM t_order_item WHERE order_id = 2 ORDER BY 1",
            "SELECT amount FROM t_order WHERE order_id = 1 UNION ALL (SELECT amount FROM t_order_item WHERE order_id = 2 LIMIT 1)",
            "SELECT amount FROM t_order WHERE order_id = 1 UNION ALL SELECT amount FROM t_order_item WHERE order_id = 2 UNION ALL SELECT amount FROM t_config",
            "SELECT amount FROM t_order WHERE order_id = 1 UNION ALL SELECT amount FROM t_order_item WHERE order_id = 2 AND amount IN (SELECT amount FROM t_order)",
            "SELECT amount FROM (SELECT amount FROM t_order WHERE order_id = 1 UNION SELECT amount FROM t_order_item WHERE order_id = 2) t"})
    void assertUnsupportedCombineWithDifferentBindingTableConditions(final String sql) {
        mockBindingTableQueryContext(sql);
        UnsupportedSQLOperationException actual = assertThrows(UnsupportedSQLOperationException.class,
                () -> new ShardingSelectRouteContextChecker(shardingConditions).check(shardingRule, queryContext, database, mock(), createBindingTableRouteContext("t_order_1")));
        assertThat(actual.getMessage(), is("Unsupported SQL operation: set operation on binding tables with different sharding values across multiple data nodes without SQL Federation."));
    }
    
    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT amount FROM t_order WHERE order_id = 1 UNION ALL SELECT amount FROM t_order_item WHERE order_id = 2",
            "SELECT * FROM t_order WHERE order_id = 1 UNION ALL SELECT * FROM t_order_item WHERE order_id = 2 UNION ALL SELECT * FROM t_order WHERE order_id = 3",
            "SELECT amount FROM t_order WHERE order_id = 1 AND EXISTS (SELECT 1 FROM t_order_item WHERE order_id = 2)"})
    void assertSupportedQueryWithDifferentBindingTableConditions(final String sql) {
        mockBindingTableQueryContext(sql);
        assertDoesNotThrow(() -> new ShardingSelectRouteContextChecker(shardingConditions).check(shardingRule, queryContext, database, mock(), createBindingTableRouteContext("t_order_1")));
    }
    
    @Test
    void assertCombineWithDifferentBindingTableConditionsAndSameDataNodes() {
        mockBindingTableQueryContext("SELECT amount FROM t_order WHERE order_id = 1 UNION SELECT amount FROM t_order_item WHERE order_id = 2");
        assertDoesNotThrow(() -> new ShardingSelectRouteContextChecker(shardingConditions).check(shardingRule, queryContext, database, mock(), createBindingTableRouteContext("t_order_0")));
    }
    
    private void mockBindingTableQueryContext(final String sql) {
        DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "MySQL");
        SQLStatement sqlStatement = new SQLParserRule(new DefaultSQLParserRuleConfigurationBuilder().build()).getSQLParserEngine(databaseType).parse(sql, false);
        SelectStatementContext selectContext = mock(SelectStatementContext.class);
        when(selectContext.getSqlStatement()).thenReturn((SelectStatement) sqlStatement);
        when(queryContext.getSqlStatementContext()).thenReturn(selectContext);
        when(shardingConditions.isNeedMerge()).thenReturn(true);
        when(shardingConditions.isContainsDifferentBindingTableConditions()).thenReturn(true);
        when(shardingConditions.getConditions()).thenReturn(Arrays.asList(new ShardingCondition(), new ShardingCondition()));
        lenient().when(shardingRule.isShardingTable("t_order")).thenReturn(true);
        lenient().when(shardingRule.isShardingTable("t_order_item")).thenReturn(true);
    }
    
    private RouteContext createBindingTableRouteContext(final String secondConditionTableName) {
        RouteContext result = new RouteContext();
        result.getRouteUnits().add(new RouteUnit(new RouteMapper("ds1", "ds1"), Collections.singleton(new RouteMapper("t_order", "t_order_0"))));
        result.getRouteUnits().add(new RouteUnit(new RouteMapper("ds1", "ds1"), Collections.singleton(new RouteMapper("t_order", "t_order_1"))));
        result.getOriginalDataNodes().add(Collections.singleton(new DataNode("ds1", (String) null, "t_order_0")));
        result.getOriginalDataNodes().add(Collections.singleton(new DataNode("ds1", (String) null, secondConditionTableName)));
        return result;
    }
    
    @Test
    void assertOpenGaussCubeWithMultipleRouteUnits() {
        GroupBySegment groupBy = new GroupBySegment(0, 0, Collections.singleton(new ExpressionOrderByItemSegment(0, 0, "CUBE (user_id)", OrderDirection.ASC, null)), false, true);
        mockQueryContext(createSelectStatement("openGauss", new ProjectionsSegment(0, 0), groupBy, null));
        when(routeContext.getRouteUnits()).thenReturn(Arrays.asList(createMockRouteUnit("ds1"), createMockRouteUnit("ds1")));
        UnsupportedSQLOperationException ex = assertThrows(UnsupportedSQLOperationException.class,
                () -> new ShardingSelectRouteContextChecker(shardingConditions).check(shardingRule, queryContext, database, mock(), routeContext));
        assertThat(ex.getMessage(), is("Unsupported SQL operation: openGauss CUBE query across multiple data nodes."));
    }
    
    @Test
    void assertOpenGaussAggregationWithNamedWindowAndMultipleRouteUnits() {
        AggregationProjectionSegment aggregationProjection = new AggregationProjectionSegment(0, 0, AggregationType.COUNT, "COUNT(order_id) OVER window1");
        WindowItemSegment window = new WindowItemSegment(0, 0);
        window.setWindowName(new IdentifierValue("window1"));
        aggregationProjection.setWindow(window);
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(aggregationProjection);
        mockQueryContext(createSelectStatement("openGauss", projections, null, null));
        when(routeContext.getRouteUnits()).thenReturn(Arrays.asList(createMockRouteUnit("ds1"), createMockRouteUnit("ds1")));
        UnsupportedSQLOperationException ex = assertThrows(UnsupportedSQLOperationException.class,
                () -> new ShardingSelectRouteContextChecker(shardingConditions).check(shardingRule, queryContext, database, mock(), routeContext));
        assertThat(ex.getMessage(), is("Unsupported SQL operation: openGauss aggregate query with a named window across multiple data nodes."));
    }
    
    @Test
    void assertOpenGaussHavingWithMultipleRouteUnits() {
        HavingSegment having = new HavingSegment(0, 0, mock(ExpressionSegment.class));
        mockQueryContext(createSelectStatement("openGauss", new ProjectionsSegment(0, 0), null, having));
        when(routeContext.getRouteUnits()).thenReturn(Arrays.asList(createMockRouteUnit("ds1"), createMockRouteUnit("ds1")));
        UnsupportedSQLOperationException ex = assertThrows(UnsupportedSQLOperationException.class,
                () -> new ShardingSelectRouteContextChecker(shardingConditions).check(shardingRule, queryContext, database, mock(), routeContext));
        assertThat(ex.getMessage(), is("Unsupported SQL operation: openGauss HAVING query across multiple data nodes without SQL Federation."));
    }
    
    @Test
    void assertOpenGaussCubeWithSingleRouteUnit() {
        GroupBySegment groupBy = new GroupBySegment(0, 0, Collections.singleton(new ExpressionOrderByItemSegment(0, 0, "CUBE(user_id)", OrderDirection.ASC, null)), false, true);
        mockQueryContext(createSelectStatement("openGauss", new ProjectionsSegment(0, 0), groupBy, null));
        when(routeContext.getRouteUnits()).thenReturn(Collections.singleton(createMockRouteUnit("ds1")));
        assertDoesNotThrow(() -> new ShardingSelectRouteContextChecker(shardingConditions).check(shardingRule, queryContext, database, mock(), routeContext));
    }
    
    @Test
    void assertCubeWithMultipleRouteUnitsForOtherDatabase() {
        GroupBySegment groupBy = new GroupBySegment(0, 0, Collections.singleton(new ExpressionOrderByItemSegment(0, 0, "CUBE(user_id)", OrderDirection.ASC, null)), false, true);
        mockQueryContext(createSelectStatement("FIXTURE", new ProjectionsSegment(0, 0), groupBy, null));
        RouteContext multiRouteContext = new RouteContext();
        multiRouteContext.getRouteUnits().addAll(Arrays.asList(createMockRouteUnit("ds1"), createMockRouteUnit("ds2")));
        assertDoesNotThrow(() -> new ShardingSelectRouteContextChecker(shardingConditions).check(shardingRule, queryContext, database, mock(), multiRouteContext));
    }
    
    @Test
    void assertOpenGaussSelectWithoutUnsupportedFeatureWithMultipleRouteUnits() {
        mockQueryContext(createSelectStatement("openGauss", new ProjectionsSegment(0, 0), null, null));
        when(routeContext.getRouteUnits()).thenReturn(Arrays.asList(createMockRouteUnit("ds1"), createMockRouteUnit("ds1")));
        assertDoesNotThrow(() -> new ShardingSelectRouteContextChecker(shardingConditions).check(shardingRule, queryContext, database, mock(), routeContext));
    }
    
    @ParameterizedTest
    @ValueSource(strings = {"SELECT GROUP_CONCAT(/*!80400 DISTINCT */ 1)", "SELECT GROUP_CONCAT(DISTINCT 1 /*!80400 SEPARATOR ':' */)",
            "SELECT /*!80400 GROUP_CONCAT(DISTINCT */ 1 /*!80400 ) */", "SELECT GROUP_CONCAT(DISTINCT 1 /*!80400 SEPARATOR */ /*!80000 ',' */)",
            "SELECT GROUP_CONCAT(DISTINCT 1 /*!80000 , 2 */)", "SELECT GROUP_CONCAT(DISTINCT 1) /*!80400 AS foo */",
            "SELECT GROUP_CONCAT(DISTINCT /*!80400 CONCAT( */ 1, 2 /*!80400 ) */)",
            "SELECT GROUP_CONCAT(DISTINCT /*!80400 CONCAT( */ 1 /*!80000 , 2 */ /*!80400 ) */)",
            "SELECT GROUP_CONCAT(DISTINCT /*!80400 CONCAT( */ 1 /*!100000 , 2 */ /*!80400 ) */)",
            "SELECT GROUP_CONCAT(DISTINCT /*!100000 CONCAT( */ 1 + /*!100000+0, +2 */ +3 /*!100000 ) */)",
            "SELECT GROUP_CONCAT(DISTINCT CONCAT(/*!100000 CONCAT( */ 1 + /*!100000+0) */, 2 /*!100000 ) */ + /*!100000+(+0 */ ))"})
    void assertVersionDependentGroupConcatWithMultipleRouteUnits(final String sql) {
        mockBoundMySQLQueryContext(sql);
        when(routeContext.getRouteUnits()).thenReturn(Arrays.asList(createMockRouteUnit("ds1"), createMockRouteUnit("ds2")));
        UnsupportedSQLOperationException actual = assertThrows(UnsupportedSQLOperationException.class,
                () -> new ShardingSelectRouteContextChecker(shardingConditions).check(shardingRule, queryContext, database, mock(), routeContext));
        assertThat(actual.getMessage(), is("Unsupported SQL operation: version-dependent GROUP_CONCAT DISTINCT query across multiple data nodes."));
    }
    
    @Test
    void assertVersionDependentGroupConcatWithSingleRouteUnit() {
        mockBoundMySQLQueryContext("SELECT GROUP_CONCAT(/*!80400 DISTINCT */ 1)");
        when(routeContext.getRouteUnits()).thenReturn(Collections.singleton(createMockRouteUnit("ds1")));
        assertDoesNotThrow(() -> new ShardingSelectRouteContextChecker(shardingConditions).check(shardingRule, queryContext, database, mock(), routeContext));
    }
    
    @Test
    void assertGroupConcatWithDefaultSeparatorUnderEqualVersionGuards() {
        mockBoundMySQLQueryContext("SELECT GROUP_CONCAT(DISTINCT 1 /*!80000 SEPARATOR */ /*!80000 ',' */)");
        when(routeContext.getRouteUnits()).thenReturn(Arrays.asList(createMockRouteUnit("ds1"), createMockRouteUnit("ds2")));
        assertDoesNotThrow(() -> new ShardingSelectRouteContextChecker(shardingConditions).check(shardingRule, queryContext, database, mock(), routeContext));
    }
    
    @ParameterizedTest
    @ValueSource(strings = {"SELECT GROUP_CONCAT(/*!00000 DISTINCT */ 1)", "SELECT GROUP_CONCAT(/*!00001 DISTINCT */ 1)", "SELECT GROUP_CONCAT(/*!40100 DISTINCT */ 1)"})
    void assertGroupConcatWithAlwaysActiveVersionGuard(final String sql) {
        mockBoundMySQLQueryContext(sql);
        when(routeContext.getRouteUnits()).thenReturn(Arrays.asList(createMockRouteUnit("ds1"), createMockRouteUnit("ds2")));
        assertDoesNotThrow(() -> new ShardingSelectRouteContextChecker(shardingConditions).check(shardingRule, queryContext, database, mock(), routeContext));
    }
    
    @ParameterizedTest
    @ValueSource(strings = {"SELECT GROUP_CONCAT(DISTINCT ASCII(/*!80400 BINARY */ 'a'))", "SELECT GROUP_CONCAT(DISTINCT BIT_LENGTH(/*!80400 BINARY */ 'a'))",
            "SELECT GROUP_CONCAT(DISTINCT CONCAT(/*!80000 CONCAT( */ 1 /*!80400 ) */, 2 /*!80000 ) */ /*!80400 + (0 */ ))",
            "SELECT GROUP_CONCAT(DISTINCT /*!804001 CONCAT( */ 1 /*!804002 , 2 */ /*!804001 ) */)"})
    void assertGroupConcatWithVersionedScalarArgument(final String sql) {
        mockBoundMySQLQueryContext(sql);
        when(routeContext.getRouteUnits()).thenReturn(Arrays.asList(createMockRouteUnit("ds1"), createMockRouteUnit("ds2")));
        assertDoesNotThrow(() -> new ShardingSelectRouteContextChecker(shardingConditions).check(shardingRule, queryContext, database, mock(), routeContext));
    }
    
    private void mockBoundMySQLQueryContext(final String sql) {
        DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "MySQL");
        SQLStatement sqlStatement = new SQLParserRule(new DefaultSQLParserRuleConfigurationBuilder().build()).getSQLParserEngine(databaseType).parse(sql, false);
        when(queryContext.getSqlStatementContext()).thenReturn(new SQLBindEngine(mock(ShardingSphereMetaData.class), null, new HintValueContext()).bind(sqlStatement));
    }
    
    private void mockQueryContext(final SelectStatement selectStatement) {
        SelectStatementContext selectStatementContext = mock(SelectStatementContext.class);
        when(selectStatementContext.getSqlStatement()).thenReturn(selectStatement);
        when(queryContext.getSqlStatementContext()).thenReturn(selectStatementContext);
    }
    
    private SelectStatement createSelectStatement(final String databaseTypeName, final ProjectionsSegment projections, final GroupBySegment groupBy, final HavingSegment having) {
        return SelectStatement.builder().databaseType(createDatabaseType(databaseTypeName)).projections(projections).groupBy(groupBy).having(having).build();
    }
    
    private DatabaseType createDatabaseType(final String type) {
        DatabaseType result = mock(DatabaseType.class);
        when(result.getType()).thenReturn(type);
        return result;
    }
    
    private RouteUnit createMockRouteUnit(final String dataSourceName) {
        return new RouteUnit(new RouteMapper(dataSourceName, dataSourceName), Collections.emptyList());
    }
}
