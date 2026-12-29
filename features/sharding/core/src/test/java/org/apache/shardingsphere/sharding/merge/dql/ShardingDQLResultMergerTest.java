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

package org.apache.shardingsphere.sharding.merge.dql;

import org.apache.shardingsphere.database.connector.core.metadata.database.enums.NullsOrderType;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.connector.core.type.DatabaseTypeRegistry;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.impl.AggregationProjection;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.SelectStatementContext;
import org.apache.shardingsphere.infra.config.props.ConfigurationProperties;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.QueryResult;
import org.apache.shardingsphere.infra.merge.result.MergedResult;
import org.apache.shardingsphere.infra.merge.result.impl.stream.IteratorStreamMergedResult;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.resource.ResourceMetaData;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereColumn;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.apache.shardingsphere.infra.session.connection.ConnectionContext;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.sharding.merge.dql.groupby.GroupByMemoryMergedResult;
import org.apache.shardingsphere.sharding.merge.dql.groupby.GroupByStreamMergedResult;
import org.apache.shardingsphere.sharding.merge.dql.orderby.OrderByStreamMergedResult;
import org.apache.shardingsphere.sharding.merge.dql.pagination.LimitDecoratorMergedResult;
import org.apache.shardingsphere.sharding.merge.dql.pagination.TopAndRowNumberDecoratorMergedResult;
import org.apache.shardingsphere.sql.parser.statement.core.enums.AggregationType;
import org.apache.shardingsphere.sql.parser.statement.core.enums.OrderDirection;
import org.apache.shardingsphere.sql.parser.statement.core.enums.TableSourceType;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.BinaryOperationExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.LiteralExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.subquery.SubquerySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.AggregationProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ColumnProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ExpressionProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionsSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ShorthandProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.GroupBySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.OrderBySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.ColumnOrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.IndexOrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.pagination.limit.LimitSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.pagination.limit.NumberLiteralLimitValueSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.pagination.rownum.NumberLiteralRowNumberValueSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.predicate.WhereSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.AliasSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.OwnerSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.bound.ColumnSegmentBoundInfo;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.JoinTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SubqueryTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.TableNameSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.TableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedConstruction;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

class ShardingDQLResultMergerTest {
    
    private final DatabaseType mysqlDatabaseType = TypedSPILoader.getService(DatabaseType.class, "MySQL");
    
    private final DatabaseType oracleDatabaseType = TypedSPILoader.getService(DatabaseType.class, "Oracle");
    
    private final DatabaseType sqlserverDatabaseType = TypedSPILoader.getService(DatabaseType.class, "SQLServer");
    
    private final DatabaseType firebirdDatabaseType = TypedSPILoader.getService(DatabaseType.class, "Firebird");
    
    @Test
    void assertBuildIteratorStreamMergedResult() throws SQLException {
        ShardingDQLResultMerger resultMerger = new ShardingDQLResultMerger(mysqlDatabaseType);
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        SelectStatement selectStatement = buildSelectStatement(mysqlDatabaseType);
        selectStatement = withProjections(selectStatement, new ProjectionsSegment(0, 0));
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(database), "foo_db", Collections.emptyList());
        assertThat(resultMerger.merge(createQueryResults(), selectStatementContext, createDatabase(), mock(ConnectionContext.class)), isA(IteratorStreamMergedResult.class));
    }
    
    @Test
    void assertBuildIteratorStreamMergedResultWithLimit() throws SQLException {
        ShardingDQLResultMerger resultMerger = new ShardingDQLResultMerger(mysqlDatabaseType);
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        SelectStatement selectStatement = buildSelectStatement(mysqlDatabaseType);
        selectStatement = withProjections(selectStatement, new ProjectionsSegment(0, 0));
        selectStatement = withLimit(selectStatement, new LimitSegment(0, 0, new NumberLiteralLimitValueSegment(0, 0, 1L), null));
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(database), "foo_db", Collections.emptyList());
        assertThat(resultMerger.merge(Collections.singletonList(createQueryResult()), selectStatementContext, createDatabase(), mock(ConnectionContext.class)), isA(IteratorStreamMergedResult.class));
    }
    
    @Test
    void assertBuildIteratorStreamMergedResultWithMySQLLimit() throws SQLException {
        ShardingDQLResultMerger resultMerger = new ShardingDQLResultMerger(mysqlDatabaseType);
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        SelectStatement selectStatement = buildSelectStatement(mysqlDatabaseType);
        selectStatement = withProjections(selectStatement, new ProjectionsSegment(0, 0));
        selectStatement = withLimit(selectStatement, new LimitSegment(0, 0, new NumberLiteralLimitValueSegment(0, 0, 1L), null));
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(database), "foo_db", Collections.emptyList());
        MergedResult actual = resultMerger.merge(createQueryResults(), selectStatementContext, createDatabase(), mock(ConnectionContext.class));
        assertThat(actual, isA(LimitDecoratorMergedResult.class));
        assertThat(((LimitDecoratorMergedResult) actual).getMergedResult(), isA(IteratorStreamMergedResult.class));
    }
    
    @Test
    void assertBuildIteratorStreamMergedResultWithOracleLimit() throws SQLException {
        SelectStatement selectStatement = buildSelectStatement(oracleDatabaseType);
        selectStatement = withProjections(selectStatement, new ProjectionsSegment(0, 0));
        WhereSegment whereSegment = mock(WhereSegment.class);
        BinaryOperationExpression binaryOperationExpression = mock(BinaryOperationExpression.class);
        when(binaryOperationExpression.getLeft()).thenReturn(new ColumnSegment(0, 0, new IdentifierValue("row_id")));
        when(binaryOperationExpression.getRight()).thenReturn(new LiteralExpressionSegment(0, 0, 1L));
        when(binaryOperationExpression.getOperator()).thenReturn(">=");
        when(binaryOperationExpression.getText()).thenReturn("");
        when(whereSegment.getExpr()).thenReturn(binaryOperationExpression);
        SubqueryTableSegment subqueryTableSegment = mock(SubqueryTableSegment.class);
        SubquerySegment subquerySegment = mock(SubquerySegment.class);
        SelectStatement subSelectStatement = mock(SelectStatement.class);
        when(subSelectStatement.getDatabaseType()).thenReturn(oracleDatabaseType);
        ProjectionsSegment subProjectionsSegment = mock(ProjectionsSegment.class);
        when(subSelectStatement.getProjections()).thenReturn(subProjectionsSegment);
        when(subquerySegment.getSelect()).thenReturn(subSelectStatement);
        when(subqueryTableSegment.getSubquery()).thenReturn(subquerySegment);
        selectStatement = withFrom(selectStatement, subqueryTableSegment);
        selectStatement = withWhere(selectStatement, whereSegment);
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(database), "foo_db", Collections.emptyList());
        ShardingDQLResultMerger resultMerger = new ShardingDQLResultMerger(oracleDatabaseType);
        MergedResult actual = resultMerger.merge(createQueryResults(), selectStatementContext, createDatabase(), mock(ConnectionContext.class));
        assertThat(actual, isA(IteratorStreamMergedResult.class));
    }
    
    @Test
    void assertBuildIteratorStreamMergedResultWithSQLServerLimit() throws SQLException {
        ShardingDQLResultMerger resultMerger = new ShardingDQLResultMerger(sqlserverDatabaseType);
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        SelectStatement selectStatement = buildSelectStatement(sqlserverDatabaseType);
        selectStatement = withProjections(selectStatement, new ProjectionsSegment(0, 0));
        selectStatement = withLimit(selectStatement, new LimitSegment(0, 0, new NumberLiteralLimitValueSegment(0, 0, 1L), null));
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(database), "foo_db", Collections.emptyList());
        MergedResult actual = resultMerger.merge(createQueryResults(), selectStatementContext, createSQLServerDatabase(), mock(ConnectionContext.class));
        assertThat(actual, isA(LimitDecoratorMergedResult.class));
        assertThat(((LimitDecoratorMergedResult) actual).getMergedResult(), isA(IteratorStreamMergedResult.class));
    }
    
    @Test
    void assertBuildIteratorStreamMergedResultWithSQLServerOffsetFetch() throws SQLException {
        ShardingDQLResultMerger resultMerger = new ShardingDQLResultMerger(sqlserverDatabaseType);
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        SelectStatement selectStatement = buildSelectStatement(sqlserverDatabaseType);
        selectStatement = withProjections(selectStatement, new ProjectionsSegment(0, 0));
        selectStatement = withLimit(selectStatement, new LimitSegment(0, 0, new NumberLiteralLimitValueSegment(0, 0, 10L), new NumberLiteralLimitValueSegment(0, 0, 10L)));
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(database), "foo_db", Collections.emptyList());
        MergedResult actual = resultMerger.merge(createTwentyQueryResults(), selectStatementContext, createSQLServerDatabase(), mock(ConnectionContext.class));
        assertThat(actual, isA(LimitDecoratorMergedResult.class));
        assertThat(((LimitDecoratorMergedResult) actual).getMergedResult(), isA(IteratorStreamMergedResult.class));
        for (int i = 0; i < 10; i++) {
            assertTrue(actual.next());
        }
        assertFalse(actual.next());
    }
    
    @Test
    void assertBuildIteratorStreamMergedResultWithFirebirdOffsetFetch() throws SQLException {
        ShardingDQLResultMerger resultMerger = new ShardingDQLResultMerger(firebirdDatabaseType);
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        SelectStatement selectStatement = buildSelectStatement(firebirdDatabaseType);
        selectStatement = withProjections(selectStatement, new ProjectionsSegment(0, 0));
        selectStatement = withLimit(selectStatement, new LimitSegment(0, 0, new NumberLiteralLimitValueSegment(0, 0, 2L), new NumberLiteralLimitValueSegment(0, 0, 2L)));
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(database), "foo_db", Collections.emptyList());
        MergedResult actual = resultMerger.merge(createFourQueryResults(), selectStatementContext, createDialectDatabase(firebirdDatabaseType), mock(ConnectionContext.class));
        assertTrue(actual.next());
        assertTrue(actual.next());
        assertFalse(actual.next());
    }
    
    private List<QueryResult> createFourQueryResults() throws SQLException {
        List<QueryResult> result = new LinkedList<>();
        for (int i = 0; i < 4; i++) {
            QueryResult queryResult = createQueryResult();
            when(queryResult.next()).thenReturn(true, true, false);
            result.add(queryResult);
        }
        return result;
    }
    
    @Test
    void assertBuildOrderByStreamMergedResult() throws SQLException {
        ShardingDQLResultMerger resultMerger = new ShardingDQLResultMerger(mysqlDatabaseType);
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        SelectStatement selectStatement = buildSelectStatement(mysqlDatabaseType);
        selectStatement = withOrderBy(selectStatement, new OrderBySegment(0, 0, Collections.singletonList(new IndexOrderByItemSegment(0, 0, 1, OrderDirection.DESC, NullsOrderType.FIRST))));
        selectStatement = withProjections(selectStatement, new ProjectionsSegment(0, 0));
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(database), "foo_db", Collections.emptyList());
        assertThat(resultMerger.merge(createQueryResults(), selectStatementContext, createDatabase(), mock(ConnectionContext.class)), isA(OrderByStreamMergedResult.class));
    }
    
    @Test
    void assertBuildOrderByStreamMergedResultWithDatabaseDefaultSchema() throws SQLException {
        ShardingSphereSchema schema = mock(ShardingSphereSchema.class);
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        when(database.findDefaultSchema()).thenReturn(Optional.of(schema));
        SelectStatement selectStatement = buildSelectStatement(oracleDatabaseType);
        selectStatement = withOrderBy(selectStatement, new OrderBySegment(0, 0, Collections.singletonList(new IndexOrderByItemSegment(0, 0, 1, OrderDirection.DESC, NullsOrderType.FIRST))));
        selectStatement = withProjections(selectStatement, new ProjectionsSegment(0, 0));
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(database), "foo_db", Collections.emptyList());
        ShardingDQLResultMerger resultMerger = new ShardingDQLResultMerger(mysqlDatabaseType);
        try (MockedConstruction<OrderByStreamMergedResult> ignored = mockConstruction(OrderByStreamMergedResult.class, (mock, context) -> assertThat(context.arguments().get(2), is(schema)))) {
            assertThat(resultMerger.merge(createQueryResults(), selectStatementContext, database, mock(ConnectionContext.class)), isA(OrderByStreamMergedResult.class));
        }
    }
    
    @Test
    void assertBuildOrderByStreamMergedResultWithMySQLLimit() throws SQLException {
        SelectStatement selectStatement = buildSelectStatement(mysqlDatabaseType);
        selectStatement = withOrderBy(selectStatement, new OrderBySegment(0, 0, Collections.singletonList(new IndexOrderByItemSegment(0, 0, 1, OrderDirection.DESC, NullsOrderType.FIRST))));
        selectStatement = withProjections(selectStatement, new ProjectionsSegment(0, 0));
        selectStatement = withLimit(selectStatement, new LimitSegment(0, 0, new NumberLiteralLimitValueSegment(0, 0, 1L), null));
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(database), "foo_db", Collections.emptyList());
        ShardingDQLResultMerger resultMerger = new ShardingDQLResultMerger(mysqlDatabaseType);
        MergedResult actual = resultMerger.merge(createQueryResults(), selectStatementContext, createDatabase(), mock(ConnectionContext.class));
        assertThat(actual, isA(LimitDecoratorMergedResult.class));
        assertThat(((LimitDecoratorMergedResult) actual).getMergedResult(), isA(OrderByStreamMergedResult.class));
    }
    
    @Test
    void assertBuildOrderByStreamMergedResultWithOracleLimit() throws SQLException {
        WhereSegment whereSegment = mock(WhereSegment.class);
        BinaryOperationExpression binaryOperationExpression = mock(BinaryOperationExpression.class);
        when(binaryOperationExpression.getLeft()).thenReturn(new ColumnSegment(0, 0, new IdentifierValue("row_id")));
        when(binaryOperationExpression.getRight()).thenReturn(new LiteralExpressionSegment(0, 0, 1L));
        when(binaryOperationExpression.getOperator()).thenReturn(">=");
        when(binaryOperationExpression.getText()).thenReturn("");
        when(whereSegment.getExpr()).thenReturn(binaryOperationExpression);
        SubqueryTableSegment subqueryTableSegment = mock(SubqueryTableSegment.class);
        SubquerySegment subquerySegment = mock(SubquerySegment.class);
        SelectStatement subSelectStatement = mock(SelectStatement.class);
        when(subSelectStatement.getDatabaseType()).thenReturn(oracleDatabaseType);
        ProjectionsSegment subProjectionsSegment = mock(ProjectionsSegment.class);
        when(subSelectStatement.getProjections()).thenReturn(subProjectionsSegment);
        when(subquerySegment.getSelect()).thenReturn(subSelectStatement);
        when(subqueryTableSegment.getSubquery()).thenReturn(subquerySegment);
        SelectStatement selectStatement = buildSelectStatement(oracleDatabaseType);
        selectStatement = withOrderBy(selectStatement, new OrderBySegment(0, 0, Collections.singletonList(new IndexOrderByItemSegment(0, 0, 1, OrderDirection.DESC, NullsOrderType.FIRST))));
        selectStatement = withProjections(selectStatement, new ProjectionsSegment(0, 0));
        selectStatement = withFrom(selectStatement, subqueryTableSegment);
        selectStatement = withWhere(selectStatement, whereSegment);
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(database), "foo_db", Collections.emptyList());
        ShardingDQLResultMerger resultMerger = new ShardingDQLResultMerger(oracleDatabaseType);
        MergedResult actual = resultMerger.merge(createQueryResults(), selectStatementContext, createDatabase(), mock(ConnectionContext.class));
        assertThat(actual, isA(OrderByStreamMergedResult.class));
    }
    
    @Test
    void assertBuildOrderByStreamMergedResultWithSQLServerLimit() throws SQLException {
        SelectStatement selectStatement = buildSelectStatement(sqlserverDatabaseType);
        selectStatement = withOrderBy(selectStatement, new OrderBySegment(0, 0, Collections.singletonList(new IndexOrderByItemSegment(0, 0, 1, OrderDirection.DESC, NullsOrderType.FIRST))));
        selectStatement = withProjections(selectStatement, new ProjectionsSegment(0, 0));
        selectStatement = withLimit(selectStatement, new LimitSegment(0, 0, new NumberLiteralRowNumberValueSegment(0, 0, 1L, true), null));
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(database), "foo_db", Collections.emptyList());
        ShardingDQLResultMerger resultMerger = new ShardingDQLResultMerger(sqlserverDatabaseType);
        MergedResult actual = resultMerger.merge(createQueryResults(), selectStatementContext, createSQLServerDatabase(), mock(ConnectionContext.class));
        assertThat(actual, isA(TopAndRowNumberDecoratorMergedResult.class));
        assertThat(((TopAndRowNumberDecoratorMergedResult) actual).getMergedResult(), isA(OrderByStreamMergedResult.class));
    }
    
    @Test
    void assertMergeOrderByDerivedProjectionWithQualifiedShorthandProjection() throws SQLException {
        ShorthandProjectionSegment shorthandProjection = new ShorthandProjectionSegment(0, 0);
        shorthandProjection.setOwner(new OwnerSegment(0, 0, new IdentifierValue("t_account")));
        shorthandProjection.getActualProjectionSegments().addAll(
                Arrays.asList(new ColumnProjectionSegment(createColumnSegment("t_account", "account_id")), new ColumnProjectionSegment(createColumnSegment("t_account", "amount"))));
        ProjectionsSegment projectionsSegment = new ProjectionsSegment(0, 0);
        projectionsSegment.getProjections().add(shorthandProjection);
        SelectStatement selectStatement = withProjections(buildSelectStatement(mysqlDatabaseType), projectionsSegment);
        ColumnOrderByItemSegment orderByItem = new ColumnOrderByItemSegment(createColumnSegment("t_account_detail", "amount"), OrderDirection.ASC, NullsOrderType.FIRST);
        selectStatement = withOrderBy(selectStatement, new OrderBySegment(0, 0, Collections.singleton(orderByItem)));
        List<QueryResult> queryResults = Arrays.asList(createAccountQueryResult(1, 10, 200), createAccountQueryResult(2, 20, 100));
        mockColumnLabels(queryResults.get(0), "account_id", "amount", "ORDER_BY_DERIVED_0");
        assertThat(getMergedFirstColumnValues(selectStatement, queryResults), is(Arrays.asList(2, 1)));
    }
    
    private ColumnSegment createColumnSegment(final String owner, final String name) {
        ColumnSegment result = new ColumnSegment(0, 0, new IdentifierValue(name));
        result.setOwner(new OwnerSegment(0, 0, new IdentifierValue(owner)));
        return result;
    }
    
    private QueryResult createAccountQueryResult(final Object... values) throws SQLException {
        QueryResult result = mock(QueryResult.class, RETURNS_DEEP_STUBS);
        when(result.next()).thenReturn(true, false);
        for (int columnIndex = 1; columnIndex <= values.length; columnIndex++) {
            when(result.getValue(columnIndex, Object.class)).thenReturn(values[columnIndex - 1]);
        }
        return result;
    }
    
    private void mockColumnLabels(final QueryResult queryResult, final String... columnLabels) throws SQLException {
        when(queryResult.getMetaData().getColumnCount()).thenReturn(columnLabels.length);
        for (int columnIndex = 1; columnIndex <= columnLabels.length; columnIndex++) {
            when(queryResult.getMetaData().getColumnLabel(columnIndex)).thenReturn(columnLabels[columnIndex - 1]);
        }
    }
    
    private List<Object> getMergedFirstColumnValues(final SelectStatement selectStatement, final List<QueryResult> queryResults) throws SQLException {
        return getMergedFirstColumnValues(selectStatement, queryResults, mock(ShardingSphereSchema.class, RETURNS_DEEP_STUBS));
    }
    
    private List<Object> getMergedFirstColumnValues(final SelectStatement selectStatement, final List<QueryResult> queryResults, final ShardingSphereSchema schema) throws SQLException {
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        when(database.findDefaultSchema()).thenReturn(Optional.of(schema));
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(database), "foo_db", Collections.emptyList());
        MergedResult mergedResult = new ShardingDQLResultMerger(mysqlDatabaseType).merge(queryResults, selectStatementContext, database, mock(ConnectionContext.class));
        List<Object> result = new LinkedList<>();
        while (mergedResult.next()) {
            result.add(mergedResult.getValue(1, Object.class));
        }
        return result;
    }
    
    @Test
    void assertMergeOrderByDerivedProjectionWithSameUserAlias() throws SQLException {
        ColumnProjectionSegment projection = new ColumnProjectionSegment(createColumnSegment("t_account", "account_id"));
        projection.setAlias(new AliasSegment(0, 0, new IdentifierValue("order_by_derived_0")));
        ProjectionsSegment projectionsSegment = new ProjectionsSegment(0, 0);
        projectionsSegment.getProjections().add(projection);
        ColumnOrderByItemSegment orderByItem = new ColumnOrderByItemSegment(createColumnSegment("t_account", "amount"), OrderDirection.ASC, NullsOrderType.FIRST);
        SelectStatement selectStatement = withOrderBy(withProjections(buildSelectStatement(mysqlDatabaseType), projectionsSegment), new OrderBySegment(0, 0, Collections.singleton(orderByItem)));
        List<QueryResult> queryResults = Arrays.asList(createAccountQueryResult(1, 200), createAccountQueryResult(2, 100));
        mockColumnLabels(queryResults.get(0), "order_by_derived_0", "ORDER_BY_DERIVED_0");
        assertThat(getMergedFirstColumnValues(selectStatement, queryResults), is(Arrays.asList(2, 1)));
    }
    
    @Test
    void assertMergeGroupByDerivedProjectionWithSameUserAlias() throws SQLException {
        AggregationProjectionSegment projection = new AggregationProjectionSegment(0, 0, AggregationType.COUNT, "COUNT(*)");
        projection.setAlias(new AliasSegment(0, 0, new IdentifierValue("group_by_derived_0")));
        ProjectionsSegment projectionsSegment = new ProjectionsSegment(0, 0);
        projectionsSegment.getProjections().add(projection);
        ColumnOrderByItemSegment groupByItem = new ColumnOrderByItemSegment(createColumnSegment("t_account", "amount"), OrderDirection.ASC, NullsOrderType.FIRST);
        SelectStatement selectStatement = withGroupBy(withProjections(buildSelectStatement(mysqlDatabaseType), projectionsSegment), new GroupBySegment(0, 0, Collections.singleton(groupByItem)));
        List<QueryResult> queryResults = Arrays.asList(createAccountQueryResult(1, 100), createAccountQueryResult(1, 200));
        mockColumnLabels(queryResults.get(0), "group_by_derived_0", "GROUP_BY_DERIVED_0");
        when(queryResults.get(1).getMetaData().getColumnCount()).thenReturn(2);
        assertThat(getMergedFirstColumnValues(selectStatement, queryResults), is(Arrays.asList(new BigDecimal(1), new BigDecimal(1))));
    }
    
    @Test
    void assertMergeOrderByDerivedProjectionWithSameColumnNameInJoinedTables() throws SQLException {
        SelectStatement selectStatement = createJoinSelectStatementOrderByDetailCode();
        List<QueryResult> queryResults = Arrays.asList(createAccountQueryResult(1, "a"), createAccountQueryResult(2, "Z"));
        mockColumnLabels(queryResults.get(0), "account_id", "ORDER_BY_DERIVED_0");
        assertThat(getMergedFirstColumnValues(selectStatement, queryResults, createSchemaWithSameColumnNameTables()), is(Arrays.asList(2, 1)));
    }
    
    private SelectStatement createJoinSelectStatementOrderByDetailCode() {
        JoinTableSegment joinTable = new JoinTableSegment();
        joinTable.setLeft(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_account"))));
        joinTable.setRight(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_account_detail"))));
        ProjectionsSegment projectionsSegment = new ProjectionsSegment(0, 0);
        projectionsSegment.getProjections().add(new ColumnProjectionSegment(createBoundColumnSegment("t_account", "account_id")));
        ColumnOrderByItemSegment orderByItem = new ColumnOrderByItemSegment(createBoundColumnSegment("t_account_detail", "code"), OrderDirection.ASC, NullsOrderType.FIRST);
        return withOrderBy(withProjections(withFrom(buildSelectStatement(mysqlDatabaseType), joinTable), projectionsSegment), new OrderBySegment(0, 0, Collections.singleton(orderByItem)));
    }
    
    private ColumnSegment createBoundColumnSegment(final String tableName, final String columnName) {
        ColumnSegment result = createColumnSegment(tableName, columnName);
        result.setColumnBoundInfo(new ColumnSegmentBoundInfo(null, new IdentifierValue(tableName), new IdentifierValue(columnName), TableSourceType.PHYSICAL_TABLE));
        return result;
    }
    
    private ShardingSphereSchema createSchemaWithSameColumnNameTables() {
        ShardingSphereTable accountTable = createTableWithCodeColumn("t_account", false);
        ShardingSphereTable accountDetailTable = createTableWithCodeColumn("t_account_detail", true);
        return new ShardingSphereSchema("foo_db", mysqlDatabaseType, Arrays.asList(accountTable, accountDetailTable), Collections.emptyList());
    }
    
    private ShardingSphereTable createTableWithCodeColumn(final String tableName, final boolean caseSensitive) {
        ShardingSphereColumn accountIdColumn = new ShardingSphereColumn("account_id", Types.INTEGER, true, false, false, true, false, false);
        ShardingSphereColumn codeColumn = new ShardingSphereColumn("code", Types.VARCHAR, false, false, caseSensitive, true, false, true);
        return new ShardingSphereTable(tableName, Arrays.asList(accountIdColumn, codeColumn), Collections.emptyList(), Collections.emptyList());
    }
    
    @Test
    void assertMergeGroupByMemoryWithSameColumnNameInJoinedTables() throws SQLException {
        ColumnOrderByItemSegment groupByItem = new ColumnOrderByItemSegment(createBoundColumnSegment("t_account", "account_id"), OrderDirection.ASC, NullsOrderType.FIRST);
        SelectStatement selectStatement = withGroupBy(createJoinSelectStatementOrderByDetailCode(), new GroupBySegment(0, 0, Collections.singleton(groupByItem)));
        List<QueryResult> queryResults = Arrays.asList(createAccountQueryResult(1, "a"), createAccountQueryResult(2, "Z"));
        mockColumnLabels(queryResults.get(0), "account_id", "ORDER_BY_DERIVED_0");
        when(queryResults.get(0).getMetaData().getColumnName(1)).thenReturn("account_id");
        when(queryResults.get(0).getMetaData().getColumnName(2)).thenReturn("code");
        when(queryResults.get(1).getMetaData().getColumnCount()).thenReturn(2);
        assertThat(getMergedFirstColumnValues(selectStatement, queryResults, createSchemaWithSameColumnNameTables()), is(Arrays.asList(2, 1)));
    }
    
    @Test
    void assertBuildGroupByStreamMergedResult() throws SQLException {
        SelectStatement selectStatement = buildSelectStatement(mysqlDatabaseType);
        selectStatement = withGroupBy(selectStatement, new GroupBySegment(0, 0, Collections.singletonList(new IndexOrderByItemSegment(0, 0, 1, OrderDirection.DESC, NullsOrderType.FIRST))));
        selectStatement = withOrderBy(selectStatement, new OrderBySegment(0, 0, Collections.singletonList(new IndexOrderByItemSegment(0, 0, 1, OrderDirection.DESC, NullsOrderType.FIRST))));
        selectStatement = withProjections(selectStatement, new ProjectionsSegment(0, 0));
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(database), "foo_db", Collections.emptyList());
        ShardingDQLResultMerger resultMerger = new ShardingDQLResultMerger(mysqlDatabaseType);
        assertThat(resultMerger.merge(createQueryResults(), selectStatementContext, createDatabase(), mock(ConnectionContext.class)), isA(GroupByStreamMergedResult.class));
    }
    
    @Test
    void assertBuildGroupByStreamMergedResultWithDifferentOrderDirection() throws SQLException {
        SelectStatement selectStatement = buildSelectStatement(mysqlDatabaseType);
        selectStatement = withGroupBy(selectStatement, new GroupBySegment(0, 0, Collections.singletonList(new IndexOrderByItemSegment(0, 0, 1, OrderDirection.ASC, NullsOrderType.FIRST))));
        selectStatement = withOrderBy(selectStatement, new OrderBySegment(0, 0, Collections.singletonList(new IndexOrderByItemSegment(0, 0, 1, OrderDirection.DESC, NullsOrderType.FIRST))));
        selectStatement = withProjections(selectStatement, new ProjectionsSegment(0, 0));
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(database), "foo_db", Collections.emptyList());
        ShardingDQLResultMerger resultMerger = new ShardingDQLResultMerger(mysqlDatabaseType);
        assertThat(resultMerger.merge(createQueryResults(), selectStatementContext, createDatabase(), mock(ConnectionContext.class)), isA(GroupByStreamMergedResult.class));
    }
    
    @Test
    void assertBuildGroupByStreamMergedResultWithDistinctRow() throws SQLException {
        SelectStatement selectStatement = buildSelectStatement(mysqlDatabaseType);
        ProjectionsSegment projectionsSegment = new ProjectionsSegment(0, 0);
        projectionsSegment.setDistinctRow(true);
        projectionsSegment.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("count(*)"))));
        selectStatement = withProjections(selectStatement, projectionsSegment);
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(database), "foo_db", Collections.emptyList());
        ShardingDQLResultMerger resultMerger = new ShardingDQLResultMerger(mysqlDatabaseType);
        assertThat(resultMerger.merge(createQueryResults(), selectStatementContext, createDatabase(), mock(ConnectionContext.class)), isA(GroupByStreamMergedResult.class));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("assertMergeDistinctRowWithNullValuesArguments")
    void assertMergeDistinctRowWithNullValues(final String name, final String databaseTypeName, final Collection<Object> firstShardValues, final Collection<Object> secondShardValues,
                                              final List<Object> expectedValues) throws SQLException {
        ColumnProjectionSegment projection = new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("col1")));
        assertThat(getMergedDistinctRowValues(databaseTypeName, projection, firstShardValues, secondShardValues), is(expectedValues));
    }
    
    private List<Object> getMergedDistinctRowValues(final String databaseTypeName, final ProjectionSegment projection, final Collection<Object> firstShardValues,
                                                    final Collection<Object> secondShardValues) throws SQLException {
        DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, databaseTypeName);
        ProjectionsSegment projectionsSegment = new ProjectionsSegment(0, 0);
        projectionsSegment.setDistinctRow(true);
        projectionsSegment.getProjections().add(projection);
        SelectStatement selectStatement = withProjections(buildSelectStatement(databaseType), projectionsSegment);
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(database), "foo_db", Collections.emptyList());
        MergedResult mergedResult = new ShardingDQLResultMerger(databaseType).merge(Arrays.asList(createSingleColumnQueryResult(firstShardValues), createSingleColumnQueryResult(secondShardValues)),
                selectStatementContext, createDialectDatabase(databaseType), mock(ConnectionContext.class));
        List<Object> result = new LinkedList<>();
        while (mergedResult.next()) {
            result.add(mergedResult.getValue(1, Object.class));
        }
        return result;
    }
    
    private QueryResult createSingleColumnQueryResult(final Collection<Object> values) throws SQLException {
        QueryResult result = mock(QueryResult.class, RETURNS_DEEP_STUBS);
        when(result.getMetaData().getColumnCount()).thenReturn(1);
        when(result.getMetaData().getColumnLabel(1)).thenReturn("col1");
        Iterator<Object> iterator = values.iterator();
        AtomicReference<Object> currentValue = new AtomicReference<>();
        when(result.next()).thenAnswer(invocation -> {
            if (!iterator.hasNext()) {
                return false;
            }
            currentValue.set(iterator.next());
            return true;
        });
        when(result.getValue(1, Object.class)).thenAnswer(invocation -> currentValue.get());
        return result;
    }
    
    private ShardingSphereDatabase createDialectDatabase(final DatabaseType databaseType) {
        String schemaName = new DatabaseTypeRegistry(databaseType).getDialectDatabaseMetaData().getSchemaOption().getDefaultSchema().orElse("foo_db");
        ShardingSphereSchema schema = new ShardingSphereSchema(schemaName, databaseType, Collections.singleton(createTable()), Collections.emptyList());
        return new ShardingSphereDatabase("foo_db", databaseType, mock(ResourceMetaData.class), mock(RuleMetaData.class), Collections.singleton(schema), new ConfigurationProperties(new Properties()));
    }
    
    private static Stream<Arguments> assertMergeDistinctRowWithNullValuesArguments() {
        return Stream.of(
                Arguments.of("MySQL sorts NULL values first", "MySQL", Arrays.asList(null, 5), Arrays.asList(null, 10), Arrays.asList(null, 5, 10)),
                Arguments.of("ClickHouse sorts NULL values last", "ClickHouse", Arrays.asList(5, null), Arrays.asList(10, null), Arrays.asList(5, 10, null)),
                Arguments.of("Presto sorts NULL values last", "Presto", Arrays.asList(5, null), Arrays.asList(10, null), Arrays.asList(5, 10, null)));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("assertMergeDistinctRowWithNullValuesArguments")
    void assertMergeDistinctExpressionWithNullValues(final String name, final String databaseTypeName, final Collection<Object> firstShardValues, final Collection<Object> secondShardValues,
                                                     final List<Object> expectedValues) throws SQLException {
        ExpressionProjectionSegment projection = new ExpressionProjectionSegment(0, 0, "col1 + 1");
        assertThat(getMergedDistinctRowValues(databaseTypeName, projection, firstShardValues, secondShardValues), is(expectedValues));
    }
    
    @Test
    void assertBuildGroupByStreamMergedResultWithMySQLLimit() throws SQLException {
        SelectStatement selectStatement = buildSelectStatement(mysqlDatabaseType);
        selectStatement = withGroupBy(selectStatement, new GroupBySegment(0, 0, Collections.singletonList(new IndexOrderByItemSegment(0, 0, 1, OrderDirection.DESC, NullsOrderType.FIRST))));
        selectStatement = withOrderBy(selectStatement, new OrderBySegment(0, 0, Collections.singletonList(new IndexOrderByItemSegment(0, 0, 1, OrderDirection.DESC, NullsOrderType.FIRST))));
        selectStatement = withProjections(selectStatement, new ProjectionsSegment(0, 0));
        selectStatement = withLimit(selectStatement, new LimitSegment(0, 0, new NumberLiteralLimitValueSegment(0, 0, 1L), null));
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(database), "foo_db", Collections.emptyList());
        ShardingDQLResultMerger resultMerger = new ShardingDQLResultMerger(mysqlDatabaseType);
        MergedResult actual = resultMerger.merge(createQueryResults(), selectStatementContext, createDatabase(), mock(ConnectionContext.class));
        assertThat(actual, isA(LimitDecoratorMergedResult.class));
        assertThat(((LimitDecoratorMergedResult) actual).getMergedResult(), isA(GroupByStreamMergedResult.class));
    }
    
    @Test
    void assertBuildGroupByStreamMergedResultWithOracleLimit() throws SQLException {
        WhereSegment whereSegment = mock(WhereSegment.class);
        BinaryOperationExpression binaryOperationExpression = mock(BinaryOperationExpression.class);
        when(binaryOperationExpression.getLeft()).thenReturn(new ColumnSegment(0, 0, new IdentifierValue("row_id")));
        when(binaryOperationExpression.getRight()).thenReturn(new LiteralExpressionSegment(0, 0, 1L));
        when(binaryOperationExpression.getOperator()).thenReturn(">=");
        when(binaryOperationExpression.getText()).thenReturn("");
        when(whereSegment.getExpr()).thenReturn(binaryOperationExpression);
        SubqueryTableSegment subqueryTableSegment = mock(SubqueryTableSegment.class);
        SubquerySegment subquerySegment = mock(SubquerySegment.class);
        SelectStatement subSelectStatement = mock(SelectStatement.class);
        when(subSelectStatement.getDatabaseType()).thenReturn(oracleDatabaseType);
        ProjectionsSegment subProjectionsSegment = mock(ProjectionsSegment.class);
        when(subSelectStatement.getProjections()).thenReturn(subProjectionsSegment);
        when(subquerySegment.getSelect()).thenReturn(subSelectStatement);
        when(subqueryTableSegment.getSubquery()).thenReturn(subquerySegment);
        SelectStatement selectStatement = buildSelectStatement(oracleDatabaseType);
        selectStatement = withGroupBy(selectStatement, new GroupBySegment(0, 0, Collections.singletonList(new IndexOrderByItemSegment(0, 0, 1, OrderDirection.DESC, NullsOrderType.FIRST))));
        selectStatement = withOrderBy(selectStatement, new OrderBySegment(0, 0, Collections.singletonList(new IndexOrderByItemSegment(0, 0, 1, OrderDirection.DESC, NullsOrderType.FIRST))));
        selectStatement = withProjections(selectStatement, new ProjectionsSegment(0, 0));
        selectStatement = withFrom(selectStatement, subqueryTableSegment);
        selectStatement = withWhere(selectStatement, whereSegment);
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(database), "foo_db", Collections.emptyList());
        ShardingDQLResultMerger resultMerger = new ShardingDQLResultMerger(oracleDatabaseType);
        MergedResult actual = resultMerger.merge(createQueryResults(), selectStatementContext, createDatabase(), mock(ConnectionContext.class));
        assertThat(actual, isA(GroupByStreamMergedResult.class));
    }
    
    @Test
    void assertBuildGroupByStreamMergedResultWithSQLServerLimit() throws SQLException {
        SelectStatement selectStatement = buildSelectStatement(sqlserverDatabaseType);
        selectStatement = withGroupBy(selectStatement, new GroupBySegment(0, 0, Collections.singletonList(new IndexOrderByItemSegment(0, 0, 1, OrderDirection.DESC, NullsOrderType.FIRST))));
        selectStatement = withOrderBy(selectStatement, new OrderBySegment(0, 0, Collections.singletonList(new IndexOrderByItemSegment(0, 0, 1, OrderDirection.DESC, NullsOrderType.FIRST))));
        selectStatement = withProjections(selectStatement, new ProjectionsSegment(0, 0));
        selectStatement = withLimit(selectStatement, new LimitSegment(0, 0, new NumberLiteralRowNumberValueSegment(0, 0, 1L, true), null));
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(database), "foo_db", Collections.emptyList());
        ShardingDQLResultMerger resultMerger = new ShardingDQLResultMerger(sqlserverDatabaseType);
        MergedResult actual = resultMerger.merge(createQueryResults(), selectStatementContext, createSQLServerDatabase(), mock(ConnectionContext.class));
        assertThat(actual, isA(TopAndRowNumberDecoratorMergedResult.class));
        assertThat(((TopAndRowNumberDecoratorMergedResult) actual).getMergedResult(), isA(GroupByStreamMergedResult.class));
    }
    
    @Test
    void assertBuildGroupByMemoryMergedResult() throws SQLException {
        ShardingDQLResultMerger resultMerger = new ShardingDQLResultMerger(mysqlDatabaseType);
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        SelectStatement selectStatement = buildSelectStatement(mysqlDatabaseType);
        selectStatement = withGroupBy(selectStatement, new GroupBySegment(0, 0, Collections.singletonList(new IndexOrderByItemSegment(0, 0, 1, OrderDirection.DESC, NullsOrderType.FIRST))));
        selectStatement = withProjections(selectStatement, new ProjectionsSegment(0, 0));
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(database), "foo_db", Collections.emptyList());
        assertThat(resultMerger.merge(createQueryResults(), selectStatementContext, createDatabase(), mock(ConnectionContext.class)), isA(GroupByStreamMergedResult.class));
    }
    
    @Test
    void assertBuildGroupByMemoryMergedResultWithMySQLLimit() throws SQLException {
        SelectStatement selectStatement = buildSelectStatement(mysqlDatabaseType);
        selectStatement = withGroupBy(selectStatement, new GroupBySegment(0, 0, Collections.singletonList(new IndexOrderByItemSegment(0, 0, 1, OrderDirection.DESC, NullsOrderType.FIRST))));
        selectStatement = withProjections(selectStatement, new ProjectionsSegment(0, 0));
        selectStatement = withLimit(selectStatement, new LimitSegment(0, 0, new NumberLiteralLimitValueSegment(0, 0, 1L), null));
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(database), "foo_db", Collections.emptyList());
        ShardingDQLResultMerger resultMerger = new ShardingDQLResultMerger(mysqlDatabaseType);
        MergedResult actual = resultMerger.merge(createQueryResults(), selectStatementContext, createDatabase(), mock(ConnectionContext.class));
        assertThat(actual, isA(LimitDecoratorMergedResult.class));
        assertThat(((LimitDecoratorMergedResult) actual).getMergedResult(), isA(GroupByStreamMergedResult.class));
    }
    
    @Test
    void assertBuildGroupByMemoryMergedResultWithOracleLimit() throws SQLException {
        WhereSegment whereSegment = mock(WhereSegment.class);
        BinaryOperationExpression binaryOperationExpression = mock(BinaryOperationExpression.class);
        when(binaryOperationExpression.getLeft()).thenReturn(new ColumnSegment(0, 0, new IdentifierValue("row_id")));
        when(binaryOperationExpression.getRight()).thenReturn(new LiteralExpressionSegment(0, 0, 1L));
        when(binaryOperationExpression.getOperator()).thenReturn(">=");
        when(binaryOperationExpression.getText()).thenReturn("");
        when(whereSegment.getExpr()).thenReturn(binaryOperationExpression);
        SubqueryTableSegment subqueryTableSegment = mock(SubqueryTableSegment.class);
        SubquerySegment subquerySegment = mock(SubquerySegment.class);
        SelectStatement subSelectStatement = mock(SelectStatement.class);
        when(subSelectStatement.getDatabaseType()).thenReturn(oracleDatabaseType);
        ProjectionsSegment subProjectionsSegment = mock(ProjectionsSegment.class);
        when(subSelectStatement.getProjections()).thenReturn(subProjectionsSegment);
        when(subquerySegment.getSelect()).thenReturn(subSelectStatement);
        when(subqueryTableSegment.getSubquery()).thenReturn(subquerySegment);
        SelectStatement selectStatement = buildSelectStatement(oracleDatabaseType);
        selectStatement = withGroupBy(selectStatement, new GroupBySegment(0, 0, Collections.singletonList(new IndexOrderByItemSegment(0, 0, 1, OrderDirection.DESC, NullsOrderType.FIRST))));
        selectStatement = withOrderBy(selectStatement, new OrderBySegment(0, 0, Collections.singletonList(new IndexOrderByItemSegment(0, 0, 2, OrderDirection.DESC, NullsOrderType.FIRST))));
        selectStatement = withProjections(selectStatement, new ProjectionsSegment(0, 0));
        selectStatement = withFrom(selectStatement, subqueryTableSegment);
        selectStatement = withWhere(selectStatement, whereSegment);
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(database), "foo_db", Collections.emptyList());
        List<QueryResult> queryResults = createQueryResults();
        when(queryResults.get(0).getMetaData().getColumnCount()).thenReturn(2);
        when(queryResults.get(0).getMetaData().getColumnLabel(2)).thenReturn("foo_column");
        ShardingDQLResultMerger resultMerger = new ShardingDQLResultMerger(oracleDatabaseType);
        MergedResult actual = resultMerger.merge(queryResults, selectStatementContext, createDatabase(), mock(ConnectionContext.class));
        assertThat(actual, isA(GroupByMemoryMergedResult.class));
    }
    
    @Test
    void assertBuildGroupByMemoryMergedResultWithDistinctRow() throws SQLException {
        SelectStatement selectStatement = buildSelectStatement(mysqlDatabaseType);
        ProjectionsSegment projectionsSegment = new ProjectionsSegment(0, 0);
        projectionsSegment.setDistinctRow(true);
        projectionsSegment.getProjections().add(new ShorthandProjectionSegment(0, 0));
        selectStatement = withProjections(selectStatement, projectionsSegment);
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(database), "foo_db", Collections.emptyList());
        ShardingDQLResultMerger resultMerger = new ShardingDQLResultMerger(mysqlDatabaseType);
        assertThat(resultMerger.merge(createQueryResults(), selectStatementContext, createDatabase(), mock(ConnectionContext.class)), isA(GroupByMemoryMergedResult.class));
    }
    
    @Test
    void assertBuildGroupByMemoryMergedResultWithAggregationOnly() throws SQLException {
        ShardingDQLResultMerger resultMerger = new ShardingDQLResultMerger(mysqlDatabaseType);
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        SelectStatement selectStatement = buildSelectStatement(mysqlDatabaseType);
        ProjectionsSegment projectionsSegment = new ProjectionsSegment(0, 0);
        projectionsSegment.getProjections().add(new AggregationProjectionSegment(0, 0, AggregationType.COUNT, "COUNT(*)"));
        selectStatement = withProjections(selectStatement, projectionsSegment);
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(database), "foo_db", Collections.emptyList());
        assertThat(resultMerger.merge(createQueryResults(), selectStatementContext, createDatabase(), mock(ConnectionContext.class)), isA(GroupByMemoryMergedResult.class));
    }
    
    @Test
    void assertBuildGroupByMemoryMergedResultWithAggregationOnlyWithMySQLLimit() throws SQLException {
        SelectStatement selectStatement = buildSelectStatement(mysqlDatabaseType);
        ProjectionsSegment projectionsSegment = new ProjectionsSegment(0, 0);
        projectionsSegment.getProjections().add(new AggregationProjectionSegment(0, 0, AggregationType.COUNT, "COUNT(*)"));
        selectStatement = withProjections(selectStatement, projectionsSegment);
        selectStatement = withLimit(selectStatement, new LimitSegment(0, 0, new NumberLiteralLimitValueSegment(0, 0, 1L), null));
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS)), "foo_db",
                Collections.emptyList());
        ShardingDQLResultMerger resultMerger = new ShardingDQLResultMerger(mysqlDatabaseType);
        MergedResult actual = resultMerger.merge(createQueryResults(), selectStatementContext, createDatabase(), mock(ConnectionContext.class));
        assertThat(actual, isA(LimitDecoratorMergedResult.class));
        assertThat(((LimitDecoratorMergedResult) actual).getMergedResult(), isA(GroupByMemoryMergedResult.class));
    }
    
    @Test
    void assertBuildGroupByMemoryMergedResultWithAggregationOnlyWithOracleLimit() throws SQLException {
        WhereSegment whereSegment = mock(WhereSegment.class);
        BinaryOperationExpression binaryOperationExpression = mock(BinaryOperationExpression.class);
        when(binaryOperationExpression.getLeft()).thenReturn(new ColumnSegment(0, 0, new IdentifierValue("row_id")));
        when(binaryOperationExpression.getRight()).thenReturn(new LiteralExpressionSegment(0, 0, 1L));
        when(binaryOperationExpression.getOperator()).thenReturn(">=");
        when(whereSegment.getExpr()).thenReturn(binaryOperationExpression);
        SubqueryTableSegment subqueryTableSegment = mock(SubqueryTableSegment.class);
        SubquerySegment subquerySegment = mock(SubquerySegment.class);
        SelectStatement subSelectStatement = mock(SelectStatement.class);
        when(subSelectStatement.getDatabaseType()).thenReturn(oracleDatabaseType);
        ProjectionsSegment subProjectionsSegment = mock(ProjectionsSegment.class);
        when(subSelectStatement.getProjections()).thenReturn(subProjectionsSegment);
        when(subquerySegment.getSelect()).thenReturn(subSelectStatement);
        when(subqueryTableSegment.getSubquery()).thenReturn(subquerySegment);
        ProjectionsSegment projectionsSegment = new ProjectionsSegment(0, 0);
        projectionsSegment.getProjections().add(new AggregationProjectionSegment(0, 0, AggregationType.COUNT, "COUNT(*)"));
        SelectStatement selectStatement = buildSelectStatement(oracleDatabaseType);
        selectStatement = withProjections(selectStatement, projectionsSegment);
        selectStatement = withFrom(selectStatement, subqueryTableSegment);
        selectStatement = withWhere(selectStatement, whereSegment);
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(database), "foo_db", Collections.emptyList());
        ShardingDQLResultMerger resultMerger = new ShardingDQLResultMerger(oracleDatabaseType);
        MergedResult actual = resultMerger.merge(createQueryResults(), selectStatementContext, createDatabase(), mock(ConnectionContext.class));
        assertThat(actual, isA(GroupByMemoryMergedResult.class));
    }
    
    @Test
    void assertBuildGroupByMemoryMergedResultWithAggregationOnlyWithSQLServerLimit() throws SQLException {
        SelectStatement selectStatement = buildSelectStatement(sqlserverDatabaseType);
        ProjectionsSegment projectionsSegment = new ProjectionsSegment(0, 0);
        projectionsSegment.getProjections().add(new AggregationProjectionSegment(0, 0, AggregationType.COUNT, "COUNT(*)"));
        selectStatement = withProjections(selectStatement, projectionsSegment);
        selectStatement = withLimit(selectStatement, new LimitSegment(0, 0, new NumberLiteralRowNumberValueSegment(0, 0, 1L, true), null));
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS)), "foo_db",
                Collections.emptyList());
        ShardingDQLResultMerger resultMerger = new ShardingDQLResultMerger(sqlserverDatabaseType);
        MergedResult actual = resultMerger.merge(createQueryResults(), selectStatementContext, createSQLServerDatabase(), mock(ConnectionContext.class));
        assertThat(actual, isA(TopAndRowNumberDecoratorMergedResult.class));
        assertThat(((TopAndRowNumberDecoratorMergedResult) actual).getMergedResult(), isA(GroupByMemoryMergedResult.class));
    }
    
    @Test
    void assertBuildGroupByMemoryMergedResultWithSQLServerEmptyColumnLabel() throws SQLException {
        SelectStatement selectStatement = buildSelectStatement(sqlserverDatabaseType);
        ProjectionsSegment projectionsSegment = new ProjectionsSegment(0, 0);
        projectionsSegment.getProjections().add(new AggregationProjectionSegment(0, 0, AggregationType.COUNT, "COUNT(1)"));
        selectStatement = withProjections(selectStatement, projectionsSegment);
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS)), "foo_db",
                Collections.emptyList());
        List<QueryResult> queryResults = createQueryResults();
        when(queryResults.get(0).getMetaData().getColumnLabel(1)).thenReturn("");
        when(queryResults.get(0).getMetaData().getColumnName(1)).thenReturn("");
        ShardingDQLResultMerger resultMerger = new ShardingDQLResultMerger(sqlserverDatabaseType);
        MergedResult actual = resultMerger.merge(queryResults, selectStatementContext, createSQLServerDatabase(), mock(ConnectionContext.class));
        assertThat(actual, isA(GroupByMemoryMergedResult.class));
    }
    
    @Test
    void assertMergeWithSQLServerShorthandEmptyColumnLabel() throws SQLException {
        ShorthandProjectionSegment shorthandProjection = new ShorthandProjectionSegment(0, 0);
        GroupBySegment groupBy = new GroupBySegment(0, 0, new ArrayList<>(3));
        for (String each : Arrays.asList("col1", "col2", "col3")) {
            ColumnSegment column = new ColumnSegment(0, 0, new IdentifierValue(each));
            shorthandProjection.getActualProjectionSegments().add(new ColumnProjectionSegment(column));
            groupBy.getGroupByItems().add(new ColumnOrderByItemSegment(column, OrderDirection.ASC, NullsOrderType.FIRST));
        }
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(shorthandProjection);
        projections.getProjections().add(new AggregationProjectionSegment(0, 0, AggregationType.COUNT, "COUNT(1)"));
        SelectStatement selectStatement = withGroupBy(withProjections(buildSelectStatement(sqlserverDatabaseType), projections), groupBy);
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS)), "foo_db",
                Collections.emptyList());
        String[] columnLabels = {"col1", "col2", "col3", ""};
        List<QueryResult> queryResults = Arrays.asList(createSingleRowQueryResult(columnLabels, 1, 2, 3, 2), createSingleRowQueryResult(columnLabels, 1, 2, 3, 5));
        MergedResult actual = new ShardingDQLResultMerger(sqlserverDatabaseType).merge(queryResults, selectStatementContext, createSQLServerDatabase(), mock(ConnectionContext.class));
        assertThat(selectStatementContext.getProjectionsContext().getAggregationProjections().get(0).getIndex(), is(4));
        assertTrue(actual.next());
        assertThat(actual.getValue(1, Object.class), is(1));
        assertThat(actual.getValue(2, Object.class), is(2));
        assertThat(actual.getValue(3, Object.class), is(3));
        assertThat(actual.getValue(4, Object.class), is(new BigDecimal("7")));
        assertFalse(actual.next());
    }
    
    private QueryResult createSingleRowQueryResult(final String[] columnLabels, final Object... values) throws SQLException {
        QueryResult result = mock(QueryResult.class, RETURNS_DEEP_STUBS);
        when(result.getMetaData().getColumnCount()).thenReturn(columnLabels.length);
        for (int columnIndex = 1; columnIndex <= columnLabels.length; columnIndex++) {
            when(result.getMetaData().getColumnLabel(columnIndex)).thenReturn(columnLabels[columnIndex - 1]);
            when(result.getMetaData().getColumnName(columnIndex)).thenReturn(columnLabels[columnIndex - 1]);
            when(result.getValue(columnIndex, Object.class)).thenReturn(values[columnIndex - 1]);
        }
        when(result.next()).thenReturn(true, false);
        return result;
    }
    
    @Test
    void assertMergeWithSQLServerAverageEmptyColumnLabels() throws SQLException {
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new AggregationProjectionSegment(0, 0, AggregationType.AVG, "AVG(col1)"));
        projections.getProjections().add(new AggregationProjectionSegment(0, 0, AggregationType.COUNT, "COUNT(1)"));
        SelectStatement selectStatement = withProjections(buildSelectStatement(sqlserverDatabaseType), projections);
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS)), "foo_db",
                Collections.emptyList());
        String[] columnLabels = {"", "", "AVG_DERIVED_COUNT_0", "AVG_DERIVED_SUM_0"};
        List<QueryResult> queryResults = Arrays.asList(createSingleRowQueryResult(columnLabels, 10, 2, 2, 20), createSingleRowQueryResult(columnLabels, 30, 6, 6, 180));
        MergedResult actual = new ShardingDQLResultMerger(sqlserverDatabaseType).merge(queryResults, selectStatementContext, createSQLServerDatabase(), mock(ConnectionContext.class));
        AggregationProjection actualAverageProjection = (AggregationProjection) selectStatementContext.getProjectionsContext().getExpandProjections().get(0);
        assertThat(actualAverageProjection.getIndex(), is(1));
        assertThat(actualAverageProjection.getDerivedAggregationProjections().get(0).getIndex(), is(3));
        assertThat(actualAverageProjection.getDerivedAggregationProjections().get(1).getIndex(), is(4));
        assertThat(((AggregationProjection) selectStatementContext.getProjectionsContext().getExpandProjections().get(1)).getIndex(), is(2));
        assertTrue(actual.next());
        assertThat(actual.getValue(1, Object.class), is(new BigDecimal("25.0000")));
        assertThat(actual.getValue(2, Object.class), is(new BigDecimal("8")));
        assertThat(actual.getValue(3, Object.class), is(new BigDecimal("8")));
        assertThat(actual.getValue(4, Object.class), is(new BigDecimal("200")));
        assertFalse(actual.next());
    }
    
    @Test
    void assertMergeWithSQLServerMultipleAggregationEmptyColumnLabels() throws SQLException {
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new AggregationProjectionSegment(0, 0, AggregationType.COUNT, "COUNT(1)"));
        projections.getProjections().add(new AggregationProjectionSegment(0, 0, AggregationType.SUM, "SUM(col1)"));
        SelectStatement selectStatement = withProjections(buildSelectStatement(sqlserverDatabaseType), projections);
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, createShardingSphereMetaData(mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS)), "foo_db",
                Collections.emptyList());
        String[] columnLabels = {"", ""};
        List<QueryResult> queryResults = Arrays.asList(createSingleRowQueryResult(columnLabels, 2, 20), createSingleRowQueryResult(columnLabels, 3, 90));
        MergedResult actual = new ShardingDQLResultMerger(sqlserverDatabaseType).merge(queryResults, selectStatementContext, createSQLServerDatabase(), mock(ConnectionContext.class));
        assertThat(selectStatementContext.getProjectionsContext().getAggregationProjections().get(0).getIndex(), is(1));
        assertThat(selectStatementContext.getProjectionsContext().getAggregationProjections().get(1).getIndex(), is(2));
        assertTrue(actual.next());
        assertThat(actual.getValue(1, Object.class), is(new BigDecimal("5")));
        assertThat(actual.getValue(2, Object.class), is(new BigDecimal("110")));
        assertFalse(actual.next());
    }
    
    private ShardingSphereMetaData createShardingSphereMetaData(final ShardingSphereDatabase database) {
        when(database.getName()).thenReturn("foo_db");
        return new ShardingSphereMetaData(Collections.singleton(database), mock(), mock(), mock());
    }
    
    private List<QueryResult> createQueryResults() throws SQLException {
        List<QueryResult> result = new LinkedList<>();
        QueryResult queryResult = createQueryResult();
        result.add(queryResult);
        result.add(mock(QueryResult.class, RETURNS_DEEP_STUBS));
        result.add(mock(QueryResult.class, RETURNS_DEEP_STUBS));
        result.add(mock(QueryResult.class, RETURNS_DEEP_STUBS));
        return result;
    }
    
    private List<QueryResult> createTwentyQueryResults() throws SQLException {
        List<QueryResult> result = new LinkedList<>();
        for (int i = 0; i < 20; i++) {
            QueryResult queryResult = createQueryResult();
            when(queryResult.next()).thenReturn(true, true, false);
            result.add(queryResult);
        }
        return result;
    }
    
    private QueryResult createQueryResult() throws SQLException {
        QueryResult result = mock(QueryResult.class, RETURNS_DEEP_STUBS);
        when(result.getMetaData().getColumnCount()).thenReturn(1);
        when(result.getMetaData().getColumnLabel(1)).thenReturn("count(*)");
        when(result.getValue(1, Object.class)).thenReturn(0);
        return result;
    }
    
    private ShardingSphereDatabase createDatabase() {
        ShardingSphereSchema schema = new ShardingSphereSchema("foo_db", mysqlDatabaseType, Collections.singleton(createTable()), Collections.emptyList());
        return new ShardingSphereDatabase("foo_db", mysqlDatabaseType, mock(ResourceMetaData.class), mock(RuleMetaData.class), Collections.singleton(schema),
                new ConfigurationProperties(new Properties()));
    }
    
    private ShardingSphereDatabase createSQLServerDatabase() {
        ShardingSphereSchema schema = new ShardingSphereSchema("dbo", sqlserverDatabaseType, Collections.singleton(createTable()), Collections.emptyList());
        return new ShardingSphereDatabase("foo_db", TypedSPILoader.getService(DatabaseType.class, "SQLServer"), mock(ResourceMetaData.class), mock(RuleMetaData.class), Collections.singleton(schema),
                new ConfigurationProperties(new Properties()));
    }
    
    private ShardingSphereTable createTable() {
        ShardingSphereColumn column1 = new ShardingSphereColumn("col1", 0, false, false, false, true, false, false);
        ShardingSphereColumn column2 = new ShardingSphereColumn("col2", 0, false, false, false, true, false, false);
        ShardingSphereColumn column3 = new ShardingSphereColumn("col3", 0, false, false, false, true, false, false);
        return new ShardingSphereTable("tbl", Arrays.asList(column1, column2, column3), Collections.emptyList(), Collections.emptyList());
    }
    
    private SelectStatement buildSelectStatement(final DatabaseType databaseType) {
        return SelectStatement.builder()
                .databaseType(databaseType)
                .from(new SimpleTableSegment(new TableNameSegment(10, 13, new IdentifierValue("tbl"))))
                .projections(new ProjectionsSegment(0, 0))
                .build();
    }
    
    private SelectStatement withProjections(final SelectStatement selectStatement, final ProjectionsSegment projections) {
        return copySelectStatement(selectStatement, projections, selectStatement.getFrom().orElse(null), selectStatement.getWhere().orElse(null), selectStatement.getGroupBy().orElse(null),
                selectStatement.getOrderBy().orElse(null), selectStatement.getLimit().orElse(null));
    }
    
    private SelectStatement withFrom(final SelectStatement selectStatement, final TableSegment from) {
        return copySelectStatement(selectStatement, selectStatement.getProjections(), from, selectStatement.getWhere().orElse(null), selectStatement.getGroupBy().orElse(null),
                selectStatement.getOrderBy().orElse(null), selectStatement.getLimit().orElse(null));
    }
    
    private SelectStatement withWhere(final SelectStatement selectStatement, final WhereSegment where) {
        return copySelectStatement(selectStatement, selectStatement.getProjections(), selectStatement.getFrom().orElse(null), where, selectStatement.getGroupBy().orElse(null),
                selectStatement.getOrderBy().orElse(null), selectStatement.getLimit().orElse(null));
    }
    
    private SelectStatement withGroupBy(final SelectStatement selectStatement, final GroupBySegment groupBy) {
        return copySelectStatement(selectStatement, selectStatement.getProjections(), selectStatement.getFrom().orElse(null), selectStatement.getWhere().orElse(null), groupBy,
                selectStatement.getOrderBy().orElse(null), selectStatement.getLimit().orElse(null));
    }
    
    private SelectStatement withOrderBy(final SelectStatement selectStatement, final OrderBySegment orderBy) {
        return copySelectStatement(selectStatement, selectStatement.getProjections(), selectStatement.getFrom().orElse(null), selectStatement.getWhere().orElse(null),
                selectStatement.getGroupBy().orElse(null), orderBy, selectStatement.getLimit().orElse(null));
    }
    
    private SelectStatement withLimit(final SelectStatement selectStatement, final LimitSegment limit) {
        return copySelectStatement(selectStatement, selectStatement.getProjections(), selectStatement.getFrom().orElse(null), selectStatement.getWhere().orElse(null),
                selectStatement.getGroupBy().orElse(null), selectStatement.getOrderBy().orElse(null), limit);
    }
    
    private SelectStatement copySelectStatement(final SelectStatement selectStatement, final ProjectionsSegment projections, final TableSegment from, final WhereSegment where,
                                                final GroupBySegment groupBy, final OrderBySegment orderBy, final LimitSegment limit) {
        return SelectStatement.builder()
                .databaseType(selectStatement.getDatabaseType())
                .projections(projections)
                .from(from)
                .where(where)
                .hierarchicalQuery(selectStatement.getHierarchicalQuery().orElse(null))
                .groupBy(groupBy)
                .having(selectStatement.getHaving().orElse(null))
                .orderBy(orderBy)
                .combine(selectStatement.getCombine().orElse(null))
                .with(selectStatement.getWith().orElse(null))
                .subqueryType(selectStatement.getSubqueryType().orElse(null))
                .limit(limit)
                .lock(selectStatement.getLock().orElse(null))
                .window(selectStatement.getWindow().orElse(null))
                .into(selectStatement.getInto().orElse(null))
                .model(selectStatement.getModel().orElse(null))
                .outfile(selectStatement.getOutfile().orElse(null))
                .withTableHint(selectStatement.getWithTableHint().orElse(null))
                .build();
    }
}
