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

package org.apache.shardingsphere.infra.binder.engine.statement.dml;

import com.cedarsoftware.util.CaseInsensitiveMap.CaseInsensitiveString;
import com.google.common.collect.LinkedHashMultimap;
import com.google.common.collect.Multimap;
import org.apache.shardingsphere.database.connector.core.metadata.database.enums.QuoteCharacter;
import org.apache.shardingsphere.database.connector.core.metadata.database.metadata.DialectDatabaseMetaData;
import org.apache.shardingsphere.database.connector.core.metadata.database.metadata.option.sql.DialectSQLOption;
import org.apache.shardingsphere.database.connector.core.spi.DatabaseTypedSPILoader;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context.TableSegmentBinderContext;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context.type.SimpleTableSegmentBinderContext;
import org.apache.shardingsphere.infra.binder.engine.statement.SQLStatementBinderContext;
import org.apache.shardingsphere.infra.exception.kernel.metadata.ColumnNotFoundException;
import org.apache.shardingsphere.infra.exception.kernel.syntax.AmbiguousColumnException;
import org.apache.shardingsphere.infra.hint.HintValueContext;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereColumn;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.sql.parser.statement.core.enums.AggregationType;
import org.apache.shardingsphere.sql.parser.statement.core.enums.CombineType;
import org.apache.shardingsphere.sql.parser.statement.core.enums.JoinType;
import org.apache.shardingsphere.sql.parser.statement.core.enums.OrderDirection;
import org.apache.shardingsphere.sql.parser.statement.core.enums.TableSourceType;
import org.apache.shardingsphere.sql.parser.statement.core.extractor.ExpressionExtractor;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.ReturningSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.assignment.InsertValuesSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.combine.CombineSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.BinaryOperationExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.CaseWhenExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExistsSubqueryExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.FunctionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ListExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.QuantifySubqueryExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.complex.CommonExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.complex.CommonTableExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.LiteralExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.ParameterMarkerExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.subquery.SubqueryExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.subquery.SubquerySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.AggregationProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ColumnProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ExpressionProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionsSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ShorthandProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.SubqueryProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.OrderBySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.ColumnOrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.ExpressionOrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.predicate.HavingSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.predicate.HierarchicalQuerySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.predicate.WhereSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.AliasSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.CommentSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.OwnerSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.WindowItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.WindowSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.WithSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.JoinTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SubqueryTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.TableNameSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.DeleteStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.stream.Collectors;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class SelectStatementBinderTest {
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "FIXTURE");
    
    @Test
    void assertBindWithUnusedDataModifyingCTE() {
        ProjectionsSegment returnedColumns = new ProjectionsSegment(0, 0);
        returnedColumns.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("user_id"))));
        DeleteStatement deleteStatement = DeleteStatement.builder().databaseType(databaseType)
                .table(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_user"))))
                .returning(new ReturningSegment(0, 0, returnedColumns)).build();
        CommonTableExpressionSegment cte = new CommonTableExpressionSegment(0, 0, new AliasSegment(0, 0, new IdentifierValue("foo_deleted")), null, deleteStatement);
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("user_id"))));
        SelectStatement statement = SelectStatement.builder().databaseType(databaseType)
                .with(new WithSegment(0, 0, Collections.singleton(cte), false)).projections(projections)
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_user")))).build();
        SelectStatement actual = new SelectStatementBinder().bind(statement, new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), statement, Collections.emptyList()));
        ColumnSegment actualColumn = ((ColumnProjectionSegment) actual.getProjections().getProjections().iterator().next()).getColumn();
        assertThat(actualColumn.getColumnBoundInfo().getOriginalTable().getValue(), is("t_user"));
        assertThat(actualColumn.getColumnBoundInfo().getTableSourceType(), is(TableSourceType.PHYSICAL_TABLE));
    }
    
    @Test
    void assertBindDistinctOnProjectionAlias() {
        ProjectionsSegment projections = new ProjectionsSegment(0, 20);
        ColumnProjectionSegment column = new ColumnProjectionSegment(new ColumnSegment(0, 8, new IdentifierValue("user_name")));
        column.setAlias(new AliasSegment(12, 18, new IdentifierValue("foo_name")));
        projections.getProjections().add(column);
        projections.getDistinctOnItems().add(new ColumnSegment(0, 7, new IdentifierValue("foo_name")));
        SelectStatement statement = SelectStatement.builder().databaseType(databaseType).projections(projections)
                .from(new SimpleTableSegment(new TableNameSegment(0, 5, new IdentifierValue("t_user")))).build();
        SelectStatement actual = new SelectStatementBinder().bind(statement, new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), statement, Collections.emptyList()));
        ColumnSegment actualColumn = (ColumnSegment) actual.getProjections().getDistinctOnItems().iterator().next();
        assertThat(actualColumn.getColumnBoundInfo().getOriginalColumn().getValue(), is("user_name"));
    }
    
    @ParameterizedTest(name = "later VALUES column={0}")
    @ValueSource(strings = {"user_name", "email", "user_id"})
    void assertBindValuesSubquery(final String columnName) {
        ParameterMarkerExpressionSegment firstMarker = new ParameterMarkerExpressionSegment(8, 8, 0);
        ParameterMarkerExpressionSegment secondMarker = new ParameterMarkerExpressionSegment(60, 60, 1);
        ProjectionsSegment innerProjections = new ProjectionsSegment(24, 32);
        innerProjections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(24, 24 + columnName.length() - 1, new IdentifierValue(columnName))));
        SelectStatement inner = SelectStatement.builder().databaseType(databaseType).projections(innerProjections)
                .from(new SimpleTableSegment(new TableNameSegment(40, 45, new IdentifierValue("t_user"))))
                .where(new WhereSegment(50, 60, new BinaryOperationExpression(50, 60, new ColumnSegment(50, 56, new IdentifierValue("user_id")), secondMarker, "=", "user_id = ?"))).build();
        inner.addParameterMarkers(Collections.singletonList(secondMarker));
        SubqueryExpressionSegment expression = new SubqueryExpressionSegment(new SubquerySegment(17, 61, inner, "SELECT " + columnName + " FROM t_user WHERE user_id = ?"));
        ProjectionsSegment projections = new ProjectionsSegment(7, 62);
        ExpressionProjectionSegment projection = new ExpressionProjectionSegment(8, 8, "?", firstMarker);
        projection.setDefaultColumnLabel(new IdentifierValue("column1"));
        projections.getProjections().add(projection);
        SelectStatement statement = SelectStatement.builder().databaseType(databaseType).projections(projections)
                .values(Arrays.asList(new InsertValuesSegment(7, 9, Collections.singletonList(firstMarker)), new InsertValuesSegment(16, 62, Collections.singletonList(expression)))).build();
        statement.addParameterMarkers(Arrays.asList(firstMarker, secondMarker));
        SelectStatement actual = new SelectStatementBinder().bind(statement, new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), statement, Collections.emptyList()));
        assertThat(actual.getValues().size(), is(2));
        InsertValuesSegment actualSecond = new ArrayList<>(actual.getValues()).get(1);
        SelectStatement actualSubquery = ((SubqueryExpressionSegment) actualSecond.getValues().get(0)).getSubquery().getSelect();
        ColumnSegment actualColumn = ((ColumnProjectionSegment) actualSubquery.getProjections().getProjections().iterator().next()).getColumn();
        assertThat(actualColumn.getColumnBoundInfo().getOriginalColumn().getValue(), is(columnName));
        assertThat(actualColumn.getColumnBoundInfo().getOriginalTable().getValue(), is("t_user"));
        assertThat(actualColumn.getColumnBoundInfo().getOriginalDatabase().getValue(), is("foo_db"));
        assertThat(actual.getParameterCount(), is(2));
        assertThat(ExpressionExtractor.getParameterMarkerExpressions(actualSecond.getValues()).iterator().next().getParameterIndex(), is(1));
    }
    
    @Test
    void assertBindSelectInto() {
        SimpleTableSegment into = new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("created_table")));
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).projections(new ProjectionsSegment(0, 0)).into(into).build();
        SelectStatement actual = new SelectStatementBinder().bind(selectStatement, new SQLStatementBinderContext(mockMetaData(),
                "foo_db", new HintValueContext(), selectStatement, Collections.emptyList()));
        assertThat(actual.getInto().orElse(null), is(into));
    }
    
    @Test
    void assertBind() {
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        ColumnProjectionSegment orderIdProjection = new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("order_id")));
        ColumnProjectionSegment userIdProjection = new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("user_id")));
        ColumnProjectionSegment statusProjection = new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("status")));
        projections.getProjections().add(orderIdProjection);
        projections.getProjections().add(userIdProjection);
        projections.getProjections().add(statusProjection);
        SimpleTableSegment simpleTableSegment = new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_order")));
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).projections(projections).from(simpleTableSegment)
                .where(createWhereSegment()).intoVariables(true).build();
        SelectStatement actual = new SelectStatementBinder().bind(selectStatement, new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), selectStatement));
        assertThat(actual, not(selectStatement));
        assertTrue(actual.isIntoVariables());
        assertTrue(actual.getFrom().isPresent());
        assertThat(actual.getFrom().get(), not(simpleTableSegment));
        assertThat(actual.getFrom().get(), isA(SimpleTableSegment.class));
        assertThat(((SimpleTableSegment) actual.getFrom().get()).getTableName(), not(simpleTableSegment.getTableName()));
        assertThat(actual.getProjections(), not(selectStatement.getProjections()));
        List<ProjectionSegment> actualProjections = new ArrayList<>(actual.getProjections().getProjections());
        assertThat(actualProjections, not(selectStatement.getProjections()));
        assertThat(actualProjections.get(0), not(orderIdProjection));
        assertThat(actualProjections.get(0), isA(ColumnProjectionSegment.class));
        assertThat(((ColumnProjectionSegment) actualProjections.get(0)).getColumn(), not(orderIdProjection.getColumn()));
        assertThat(actualProjections.get(1), not(userIdProjection));
        assertThat(actualProjections.get(1), isA(ColumnProjectionSegment.class));
        assertThat(((ColumnProjectionSegment) actualProjections.get(1)).getColumn(), not(userIdProjection.getColumn()));
        assertThat(actualProjections.get(2), not(statusProjection));
        assertThat(actualProjections.get(2), isA(ColumnProjectionSegment.class));
        assertThat(((ColumnProjectionSegment) actualProjections.get(2)).getColumn(), not(statusProjection.getColumn()));
        assertTrue(actual.getWhere().isPresent());
        assertThat(actual.getWhere().get(), not(selectStatement.getWhere()));
        assertThat(actual.getWhere().get(), isA(WhereSegment.class));
        assertTrue(selectStatement.getWhere().isPresent());
        assertThat(actual.getWhere().get().getExpr(), not(selectStatement.getWhere().get().getExpr()));
        assertThat(actual.getWhere().get().getExpr(), isA(BinaryOperationExpression.class));
        assertThat(((BinaryOperationExpression) actual.getWhere().get().getExpr()).getLeft(), isA(FunctionSegment.class));
        assertThat(((FunctionSegment) ((BinaryOperationExpression) actual.getWhere().get().getExpr()).getLeft()).getParameters().iterator().next(), isA(ColumnSegment.class));
        assertThat(((ColumnSegment) ((FunctionSegment) ((BinaryOperationExpression) actual.getWhere().get().getExpr()).getLeft()).getParameters().iterator().next())
                .getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
    }
    
    @Test
    void assertBindWithStatementAttributes() {
        ParameterMarkerExpressionSegment parameterMarker = new ParameterMarkerExpressionSegment(0, 0, 0);
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("foo_variable"))));
        BinaryOperationExpression predicate = new BinaryOperationExpression(0, 0, new ColumnSegment(0, 0, new IdentifierValue("order_id")), parameterMarker, "=", "order_id = ?");
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).projections(projections)
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_order")))).where(new WhereSegment(0, 0, predicate)).build();
        CommentSegment comment = new CommentSegment("/* foo_comment */", 0, 16);
        selectStatement.addParameterMarkers(Collections.singletonList(parameterMarker));
        selectStatement.getVariableNames().add("foo_variable");
        selectStatement.getComments().add(comment);
        SelectStatement actual = new SelectStatementBinder().bind(selectStatement, new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), selectStatement));
        assertThat(actual.getParameterMarkers(), contains(parameterMarker));
        assertThat(actual.getParameterCount(), is(1));
        assertThat(actual.getVariableNames(), contains("foo_variable"));
        assertThat(actual.getComments(), contains(comment));
    }
    
    @Test
    void assertBindValuesWithRowExpansion() {
        IdentifierValue owner = new IdentifierValue("foo_row");
        ColumnProjectionSegment column = new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("foo_column")));
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> outerContexts = LinkedHashMultimap.create();
        outerContexts.put(CaseInsensitiveString.of(owner.getValue()), new SimpleTableSegmentBinderContext(Collections.singletonList(column), TableSourceType.TEMPORARY_TABLE));
        CommonExpressionSegment value = new CommonExpressionSegment(8, 18, "(foo_row).*", Collections.singletonList(new ColumnSegment(9, 15, owner)));
        value.setRowExpansion(true);
        CommonExpressionSegment nextValue = new CommonExpressionSegment(22, 32, "(foo_row).*", Collections.singletonList(new ColumnSegment(23, 29, owner)));
        nextValue.setRowExpansion(true);
        ProjectionsSegment projections = new ProjectionsSegment(7, 33);
        projections.getProjections().add(new ExpressionProjectionSegment(8, 18, value.getText(), value));
        SelectStatement statement = SelectStatement.builder().databaseType(TypedSPILoader.getService(DatabaseType.class, "PostgreSQL")).projections(projections)
                .values(Arrays.asList(new InsertValuesSegment(7, 19, Collections.singletonList(value)), new InsertValuesSegment(21, 33, Collections.singletonList(nextValue)))).build();
        SelectStatement actual = new SelectStatementBinder(outerContexts).bind(statement, new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), statement));
        assertThat(actual.getProjections().getProjections().iterator().next(), isA(ShorthandProjectionSegment.class));
        assertThat(actual.getValues().stream().map(each -> each.getValues().iterator().next()).collect(Collectors.toList()), contains(sameInstance(value), sameInstance(nextValue)));
    }
    
    @Test
    void assertBindWholeRowProjection() {
        DatabaseType protocolType = mock(DatabaseType.class);
        DialectDatabaseMetaData dialectDatabaseMetaData = mock(DialectDatabaseMetaData.class, CALLS_REAL_METHODS);
        DialectSQLOption sqlOption = mock(DialectSQLOption.class);
        when(sqlOption.isSupportWholeRowProjection()).thenReturn(true);
        when(dialectDatabaseMetaData.getSQLOption()).thenReturn(sqlOption);
        when(dialectDatabaseMetaData.getQuoteCharacter()).thenReturn(QuoteCharacter.NONE);
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("o"))));
        SelectStatement selectStatement = SelectStatement.builder().databaseType(protocolType).projections(projections).from(createAliasedSimpleTableSegment("t_order", "o")).build();
        try (MockedStatic<DatabaseTypedSPILoader> databaseTypedSPILoader = mockStatic(DatabaseTypedSPILoader.class)) {
            databaseTypedSPILoader.when(() -> DatabaseTypedSPILoader.getService(DialectDatabaseMetaData.class, protocolType)).thenReturn(dialectDatabaseMetaData);
            SelectStatement actual = new SelectStatementBinder().bind(selectStatement,
                    new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), selectStatement));
            ProjectionSegment actualProjection = actual.getProjections().getProjections().iterator().next();
            assertThat(actualProjection, isA(ExpressionProjectionSegment.class));
            assertThat(((ExpressionProjectionSegment) actualProjection).getText(), is("o"));
        }
    }
    
    @ParameterizedTest(name = "{0}: qualified={1}, nested={2}")
    @CsvSource({"PostgreSQL, true, false", "PostgreSQL, false, true", "FIXTURE, false, false"})
    void assertBindWholeRowProjectionExclusions(final String databaseTypeName, final boolean qualified, final boolean nested) {
        ColumnSegment column = new ColumnSegment(0, 0, new IdentifierValue("o"));
        if (qualified) {
            column.setOwner(new OwnerSegment(0, 0, new IdentifierValue("o")));
        }
        if (nested) {
            column.setNestedObjectAttributes(Collections.singletonList(new IdentifierValue("foo_attribute")));
        }
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new ColumnProjectionSegment(column));
        SimpleTableSegment table = createAliasedSimpleTableSegment("t_order", "o");
        table.setOwner(new OwnerSegment(0, 0, new IdentifierValue("foo_db")));
        SelectStatement selectStatement = SelectStatement.builder().databaseType(TypedSPILoader.getService(DatabaseType.class, databaseTypeName)).projections(projections).from(table).build();
        SQLStatementBinderContext binderContext = new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), selectStatement);
        assertThrows(ColumnNotFoundException.class, () -> new SelectStatementBinder().bind(selectStatement, binderContext));
    }
    
    @Test
    void assertBindWholeRowProjectionWithSameNameColumn() {
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("order_id"))));
        SimpleTableSegment table = createAliasedSimpleTableSegment("t_order", "order_id");
        table.setOwner(new OwnerSegment(0, 0, new IdentifierValue("foo_db")));
        SelectStatement selectStatement = SelectStatement.builder().databaseType(TypedSPILoader.getService(DatabaseType.class, "PostgreSQL")).projections(projections).from(table).build();
        SelectStatement actual = new SelectStatementBinder().bind(selectStatement, new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), selectStatement));
        ProjectionSegment actualProjection = actual.getProjections().getProjections().iterator().next();
        assertThat(actualProjection, isA(ColumnProjectionSegment.class));
        ColumnSegment actualColumn = ((ColumnProjectionSegment) actualProjection).getColumn();
        assertThat(actualColumn.getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
        assertThat(actualColumn.getColumnBoundInfo().getOriginalColumn().getValue(), is("order_id"));
    }
    
    @Test
    void assertBindHierarchicalQuery() {
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("order_id"))));
        HierarchicalQuerySegment hierarchicalQuerySegment = new HierarchicalQuerySegment(0, 0);
        hierarchicalQuerySegment.setNoCycle(true);
        hierarchicalQuerySegment.setStartWith(new BinaryOperationExpression(
                0, 0, new ColumnSegment(0, 0, new IdentifierValue("user_id")), new LiteralExpressionSegment(0, 0, 1), "=", "user_id = 1"));
        hierarchicalQuerySegment.setConnectBy(new BinaryOperationExpression(
                0, 0, new ColumnSegment(0, 0, new IdentifierValue("order_id")), new ColumnSegment(0, 0, new IdentifierValue("user_id")), "=", "order_id = user_id"));
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).projections(projections)
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_order")))).hierarchicalQuery(hierarchicalQuerySegment).build();
        SelectStatement actual = new SelectStatementBinder().bind(selectStatement,
                new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), selectStatement));
        assertTrue(actual.getHierarchicalQuery().isPresent());
        assertThat(actual.getHierarchicalQuery().get(), not(hierarchicalQuerySegment));
        assertTrue(actual.getHierarchicalQuery().get().isNoCycle());
        BinaryOperationExpression actualStartWith = (BinaryOperationExpression) actual.getHierarchicalQuery().get().getStartWith();
        assertThat(actualStartWith, not(hierarchicalQuerySegment.getStartWith()));
        ColumnSegment actualStartWithColumn = (ColumnSegment) actualStartWith.getLeft();
        assertThat(actualStartWithColumn.getColumnBoundInfo().getOriginalColumn().getValue(), is("user_id"));
        assertThat(actualStartWithColumn.getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
        BinaryOperationExpression actualConnectBy = (BinaryOperationExpression) actual.getHierarchicalQuery().get().getConnectBy();
        assertThat(actualConnectBy, not(hierarchicalQuerySegment.getConnectBy()));
        ColumnSegment actualConnectByLeftColumn = (ColumnSegment) actualConnectBy.getLeft();
        assertThat(actualConnectByLeftColumn.getColumnBoundInfo().getOriginalColumn().getValue(), is("order_id"));
        assertThat(actualConnectByLeftColumn.getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
        ColumnSegment actualConnectByRightColumn = (ColumnSegment) actualConnectBy.getRight();
        assertThat(actualConnectByRightColumn.getColumnBoundInfo().getOriginalColumn().getValue(), is("user_id"));
        assertThat(actualConnectByRightColumn.getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
    }
    
    @Test
    void assertBindWindow() {
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("user_id"))));
        projections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("user_name"))));
        ColumnSegment partitionColumnSegment = new ColumnSegment(0, 0, new IdentifierValue("user_id"));
        FunctionSegment lengthFunction = new FunctionSegment(0, 0, "LENGTH", "LENGTH(user_name)");
        lengthFunction.getParameters().add(new ColumnSegment(0, 0, new IdentifierValue("user_name")));
        ExpressionOrderByItemSegment expressionOrderByItemSegment =
                new ExpressionOrderByItemSegment(0, 0, "LENGTH(user_name)", OrderDirection.ASC, null, lengthFunction);
        ColumnOrderByItemSegment columnOrderByItemSegment =
                new ColumnOrderByItemSegment(new ColumnSegment(0, 0, new IdentifierValue("user_id")), OrderDirection.ASC, null);
        WindowItemSegment windowItemSegment = new WindowItemSegment(0, 0);
        windowItemSegment.setWindowName(new IdentifierValue("w"));
        windowItemSegment.setPartitionListSegments(Collections.singleton(partitionColumnSegment));
        windowItemSegment.setOrderBySegment(new OrderBySegment(0, 0, Arrays.asList(expressionOrderByItemSegment, columnOrderByItemSegment)));
        WindowSegment windowSegment = new WindowSegment(0, 0);
        windowSegment.getItemSegments().add(windowItemSegment);
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).projections(projections)
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_user")))).window(windowSegment).build();
        SelectStatement actual = new SelectStatementBinder().bind(selectStatement, new SQLStatementBinderContext(mockMetaData(),
                "foo_db", new HintValueContext(), selectStatement));
        assertTrue(actual.getWindow().isPresent());
        assertThat(actual.getWindow().get(), not(windowSegment));
        WindowItemSegment actualWindowItem = actual.getWindow().get().getItemSegments().iterator().next();
        assertThat(actualWindowItem, not(windowItemSegment));
        ColumnSegment actualPartitionColumn = (ColumnSegment) actualWindowItem.getPartitionListSegments().iterator().next();
        assertThat(actualPartitionColumn.getColumnBoundInfo().getOriginalColumn().getValue(), is("user_id"));
        assertThat(actualPartitionColumn.getColumnBoundInfo().getOriginalTable().getValue(), is("t_user"));
        ExpressionOrderByItemSegment actualExpressionOrderByItem = (ExpressionOrderByItemSegment) actualWindowItem.getOrderBySegment().getOrderByItems().iterator().next();
        FunctionSegment actualLengthFunction = (FunctionSegment) actualExpressionOrderByItem.getExpr();
        ColumnSegment actualLengthParameter = (ColumnSegment) actualLengthFunction.getParameters().iterator().next();
        assertThat(actualLengthParameter.getColumnBoundInfo().getOriginalTable().getValue(), is("t_user"));
        ColumnOrderByItemSegment actualColumnOrderByItem = (ColumnOrderByItemSegment) new ArrayList<>(actualWindowItem.getOrderBySegment().getOrderByItems()).get(1);
        assertThat(actualColumnOrderByItem.getColumn().getColumnBoundInfo().getOriginalColumn().getValue(), is("user_id"));
        assertThat(actualColumnOrderByItem.getColumn().getColumnBoundInfo().getOriginalTable().getValue(), is("t_user"));
    }
    
    @Test
    void assertBindTransformSegments() {
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("user_id"))));
        FunctionSegment transformSegment = new FunctionSegment(0, 0, "TRANSFORM", "TRANSFORM(user_name)");
        transformSegment.getParameters().add(new ColumnSegment(0, 0, new IdentifierValue("user_name")));
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).projections(projections)
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_user")))).build();
        selectStatement.getTransformSegments().add(transformSegment);
        SelectStatement actual = new SelectStatementBinder().bind(selectStatement,
                new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), selectStatement));
        FunctionSegment actualTransformSegment = actual.getTransformSegments().iterator().next();
        assertThat(actualTransformSegment, not(transformSegment));
        ColumnSegment actualParameter = (ColumnSegment) actualTransformSegment.getParameters().iterator().next();
        assertThat(actualParameter.getColumnBoundInfo().getOriginalTable().getValue(), is("t_user"));
        assertThat(actualParameter.getColumnBoundInfo().getOriginalColumn().getValue(), is("user_name"));
    }
    
    @Test
    void assertBindWithLikeSubquery() {
        ProjectionsSegment subqueryProjections = new ProjectionsSegment(0, 0);
        subqueryProjections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("email"))));
        BinaryOperationExpression subqueryWhereExpression =
                new BinaryOperationExpression(0, 0, new ColumnSegment(0, 0, new IdentifierValue("user_id")), new LiteralExpressionSegment(0, 0, 1), "=", "user_id = 1");
        SelectStatement subquerySelect = SelectStatement.builder().databaseType(databaseType).projections(subqueryProjections)
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_user")))).where(new WhereSegment(0, 0, subqueryWhereExpression)).build();
        ListExpression likeExpression = new ListExpression(0, 0);
        likeExpression.getItems().add(new SubqueryExpressionSegment(new SubquerySegment(0, 0, subquerySelect, "")));
        BinaryOperationExpression whereExpression =
                new BinaryOperationExpression(0, 0, new ColumnSegment(0, 0, new IdentifierValue("email")), likeExpression, "LIKE", "email LIKE (SELECT email FROM t_user WHERE user_id = 1)");
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("user_id"))));
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).projections(projections)
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_user")))).where(new WhereSegment(0, 0, whereExpression)).build();
        SelectStatement actual = new SelectStatementBinder().bind(selectStatement,
                new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), selectStatement));
        BinaryOperationExpression actualWhereExpression = (BinaryOperationExpression) actual.getWhere().get().getExpr();
        ListExpression actualLikeExpression = (ListExpression) actualWhereExpression.getRight();
        SubqueryExpressionSegment actualSubqueryExpression = (SubqueryExpressionSegment) actualLikeExpression.getItems().iterator().next();
        SelectStatement actualSubquerySelect = actualSubqueryExpression.getSubquery().getSelect();
        ColumnSegment actualSubqueryProjection = ((ColumnProjectionSegment) actualSubquerySelect.getProjections().getProjections().iterator().next()).getColumn();
        BinaryOperationExpression actualSubqueryWhere = (BinaryOperationExpression) actualSubquerySelect.getWhere().get().getExpr();
        assertThat(actualSubqueryProjection.getColumnBoundInfo().getOriginalTable().getValue(), is("t_user"));
        assertThat(((ColumnSegment) actualSubqueryWhere.getLeft()).getColumnBoundInfo().getOriginalTable().getValue(), is("t_user"));
    }
    
    @Test
    void assertBindWithQuantifySubqueryReferencingShadowedOuterAlias() {
        ProjectionsSegment quantifyProjections = new ProjectionsSegment(0, 0);
        quantifyProjections.getProjections().add(new ColumnProjectionSegment(createOwnerColumnSegment("x", "user_id")));
        BinaryOperationExpression quantifyWhereExpression = new BinaryOperationExpression(0, 0, new ColumnSegment(0, 0, new IdentifierValue("status")), new LiteralExpressionSegment(0, 0, "OK"), "=",
                "status = 'OK'");
        SelectStatement quantifySelect = SelectStatement.builder().databaseType(databaseType).projections(quantifyProjections)
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_user")))).where(new WhereSegment(0, 0, quantifyWhereExpression)).build();
        BinaryOperationExpression existsWhereExpression = new BinaryOperationExpression(0, 0, new ColumnSegment(0, 0, new IdentifierValue("user_id")),
                new QuantifySubqueryExpression(0, 0, new SubquerySegment(0, 0, quantifySelect, ""), "ALL"), "=", "user_id = ALL (SELECT x.user_id FROM t_user WHERE status = 'OK')");
        ProjectionsSegment existsProjections = new ProjectionsSegment(0, 0);
        existsProjections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("user_id"))));
        SelectStatement existsSelect = SelectStatement.builder().databaseType(databaseType).projections(existsProjections).from(createAliasedSimpleTableSegment("t_user", "x"))
                .where(new WhereSegment(0, 0, existsWhereExpression)).build();
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("order_id"))));
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).projections(projections).from(createAliasedSimpleTableSegment("t_order", "x"))
                .where(new WhereSegment(0, 0, new ExistsSubqueryExpression(0, 0, new SubquerySegment(0, 0, existsSelect, "")))).build();
        SelectStatement actual = new SelectStatementBinder().bind(selectStatement, new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), selectStatement));
        SelectStatement actualExistsSelect = ((ExistsSubqueryExpression) actual.getWhere().get().getExpr()).getSubquery().getSelect();
        SelectStatement actualQuantifySelect = ((QuantifySubqueryExpression) ((BinaryOperationExpression) actualExistsSelect.getWhere().get().getExpr()).getRight()).getSubquery().getSelect();
        assertThat(getFirstProjectionColumn(actualQuantifySelect).getColumnBoundInfo().getOriginalTable().getValue(), is("t_user"));
        ColumnSegment actualPredicateColumn = (ColumnSegment) ((BinaryOperationExpression) actualQuantifySelect.getWhere().get().getExpr()).getLeft();
        assertThat(actualPredicateColumn.getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
    }
    
    @Test
    void assertBindWithQuantifySubqueryReferencingColumnMissingFromShadowingOuterAlias() {
        ProjectionsSegment quantifyProjections = new ProjectionsSegment(0, 0);
        quantifyProjections.getProjections().add(new ColumnProjectionSegment(createOwnerColumnSegment("x", "status")));
        SelectStatement quantifySelect = SelectStatement.builder().databaseType(databaseType).projections(quantifyProjections)
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_user")))).build();
        BinaryOperationExpression existsWhereExpression = new BinaryOperationExpression(0, 0, new ColumnSegment(0, 0, new IdentifierValue("user_id")),
                new QuantifySubqueryExpression(0, 0, new SubquerySegment(0, 0, quantifySelect, ""), "ALL"), "=", "user_id = ALL (SELECT x.status FROM t_user)");
        ProjectionsSegment existsProjections = new ProjectionsSegment(0, 0);
        existsProjections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("user_id"))));
        SelectStatement existsSelect = SelectStatement.builder().databaseType(databaseType).projections(existsProjections).from(createAliasedSimpleTableSegment("t_user", "x"))
                .where(new WhereSegment(0, 0, existsWhereExpression)).build();
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("order_id"))));
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).projections(projections).from(createAliasedSimpleTableSegment("t_order", "x"))
                .where(new WhereSegment(0, 0, new ExistsSubqueryExpression(0, 0, new SubquerySegment(0, 0, existsSelect, "")))).build();
        SQLStatementBinderContext binderContext = new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), selectStatement);
        assertThrows(ColumnNotFoundException.class, () -> new SelectStatementBinder().bind(selectStatement, binderContext));
    }
    
    @Test
    void assertBindWithExistsSubqueryInsideQuantifySubqueryReferencingShadowedOuterAlias() {
        SelectStatement quantifySelect = SelectStatement.builder().databaseType(databaseType).projections(createUserIdProjections()).from(createAliasedSimpleTableSegment("t_user", "q"))
                .where(new WhereSegment(0, 0, new ExistsSubqueryExpression(0, 0, new SubquerySegment(0, 0, createOuterAliasColumnSelectStatement("user_id"), "")))).build();
        SelectStatement selectStatement = createShadowingOuterAliasSelectStatement(quantifySelect);
        SelectStatement actual = new SelectStatementBinder().bind(selectStatement, new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), selectStatement));
        SelectStatement actualInnerSelect = ((ExistsSubqueryExpression) getBoundQuantifySelectStatement(actual).getWhere().get().getExpr()).getSubquery().getSelect();
        assertThat(getFirstProjectionColumn(actualInnerSelect).getColumnBoundInfo().getOriginalTable().getValue(), is("t_user"));
    }
    
    private ProjectionsSegment createUserIdProjections() {
        ProjectionsSegment result = new ProjectionsSegment(0, 0);
        result.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("user_id"))));
        return result;
    }
    
    private SelectStatement createOuterAliasColumnSelectStatement(final String columnName) {
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new ColumnProjectionSegment(createOwnerColumnSegment("x", columnName)));
        return SelectStatement.builder().databaseType(databaseType).projections(projections).from(createAliasedSimpleTableSegment("t_user", "i")).build();
    }
    
    private SelectStatement createShadowingOuterAliasSelectStatement(final SelectStatement quantifySelect) {
        BinaryOperationExpression existsWhereExpression = new BinaryOperationExpression(0, 0, new ColumnSegment(0, 0, new IdentifierValue("user_id")),
                new QuantifySubqueryExpression(0, 0, new SubquerySegment(0, 0, quantifySelect, ""), "ALL"), "=", "user_id = ALL (SELECT ...)");
        SelectStatement existsSelect = SelectStatement.builder().databaseType(databaseType).projections(createUserIdProjections()).from(createAliasedSimpleTableSegment("t_user", "x"))
                .where(new WhereSegment(0, 0, existsWhereExpression)).build();
        return SelectStatement.builder().databaseType(databaseType).projections(createUserIdProjections()).from(createAliasedSimpleTableSegment("t_order", "x"))
                .where(new WhereSegment(0, 0, new ExistsSubqueryExpression(0, 0, new SubquerySegment(0, 0, existsSelect, "")))).build();
    }
    
    private SelectStatement getBoundQuantifySelectStatement(final SelectStatement boundSelectStatement) {
        SelectStatement boundExistsSelect = ((ExistsSubqueryExpression) boundSelectStatement.getWhere().get().getExpr()).getSubquery().getSelect();
        return ((QuantifySubqueryExpression) ((BinaryOperationExpression) boundExistsSelect.getWhere().get().getExpr()).getRight()).getSubquery().getSelect();
    }
    
    private ColumnSegment getFirstProjectionColumn(final SelectStatement boundSelectStatement) {
        return ((ColumnProjectionSegment) boundSelectStatement.getProjections().getProjections().iterator().next()).getColumn();
    }
    
    @Test
    void assertBindWithExistsSubqueryInsideQuantifySubqueryReferencingColumnMissingFromShadowingOuterAlias() {
        SelectStatement quantifySelect = SelectStatement.builder().databaseType(databaseType).projections(createUserIdProjections()).from(createAliasedSimpleTableSegment("t_user", "q"))
                .where(new WhereSegment(0, 0, new ExistsSubqueryExpression(0, 0, new SubquerySegment(0, 0, createOuterAliasColumnSelectStatement("status"), "")))).build();
        SelectStatement selectStatement = createShadowingOuterAliasSelectStatement(quantifySelect);
        SQLStatementBinderContext binderContext = new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), selectStatement);
        assertThrows(ColumnNotFoundException.class, () -> new SelectStatementBinder().bind(selectStatement, binderContext));
    }
    
    @Test
    void assertBindWithScalarSubqueryInsideQuantifySubqueryReferencingShadowedOuterAlias() {
        BinaryOperationExpression whereExpression = new BinaryOperationExpression(0, 0, new ColumnSegment(0, 0, new IdentifierValue("user_id")),
                new SubqueryExpressionSegment(new SubquerySegment(0, 0, createOuterAliasColumnSelectStatement("user_id"), "")), "=", "user_id = (SELECT x.user_id FROM t_user i)");
        SelectStatement quantifySelect = SelectStatement.builder().databaseType(databaseType).projections(createUserIdProjections()).from(createAliasedSimpleTableSegment("t_user", "q"))
                .where(new WhereSegment(0, 0, whereExpression)).build();
        SelectStatement selectStatement = createShadowingOuterAliasSelectStatement(quantifySelect);
        SelectStatement actual = new SelectStatementBinder().bind(selectStatement, new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), selectStatement));
        BinaryOperationExpression actualWhereExpression = (BinaryOperationExpression) getBoundQuantifySelectStatement(actual).getWhere().get().getExpr();
        SelectStatement actualInnerSelect = ((SubqueryExpressionSegment) actualWhereExpression.getRight()).getSubquery().getSelect();
        assertThat(getFirstProjectionColumn(actualInnerSelect).getColumnBoundInfo().getOriginalTable().getValue(), is("t_user"));
    }
    
    @Test
    void assertBindWithSubqueryProjectionInsideQuantifySubqueryReferencingShadowedOuterAlias() {
        ProjectionsSegment quantifyProjections = new ProjectionsSegment(0, 0);
        quantifyProjections.getProjections().add(new SubqueryProjectionSegment(new SubquerySegment(0, 0, createOuterAliasColumnSelectStatement("user_id"), ""), "(SELECT x.user_id FROM t_user i)"));
        SelectStatement quantifySelect = SelectStatement.builder().databaseType(databaseType).projections(quantifyProjections).from(createAliasedSimpleTableSegment("t_user", "q")).build();
        SelectStatement selectStatement = createShadowingOuterAliasSelectStatement(quantifySelect);
        SelectStatement actual = new SelectStatementBinder().bind(selectStatement, new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), selectStatement));
        SubqueryProjectionSegment actualProjection = (SubqueryProjectionSegment) getBoundQuantifySelectStatement(actual).getProjections().getProjections().iterator().next();
        assertThat(getFirstProjectionColumn(actualProjection.getSubquery().getSelect()).getColumnBoundInfo().getOriginalTable().getValue(), is("t_user"));
    }
    
    @Test
    void assertBindWithHavingExistsSubqueryInsideQuantifySubqueryReferencingShadowedOuterAlias() {
        SelectStatement quantifySelect = SelectStatement.builder().databaseType(databaseType).projections(createUserIdProjections()).from(createAliasedSimpleTableSegment("t_user", "q"))
                .having(new HavingSegment(0, 0, new ExistsSubqueryExpression(0, 0, new SubquerySegment(0, 0, createOuterAliasColumnSelectStatement("user_id"), "")))).build();
        SelectStatement selectStatement = createShadowingOuterAliasSelectStatement(quantifySelect);
        SelectStatement actual = new SelectStatementBinder().bind(selectStatement, new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), selectStatement));
        SelectStatement actualInnerSelect = ((ExistsSubqueryExpression) getBoundQuantifySelectStatement(actual).getHaving().get().getExpr()).getSubquery().getSelect();
        assertThat(getFirstProjectionColumn(actualInnerSelect).getColumnBoundInfo().getOriginalTable().getValue(), is("t_user"));
    }
    
    @Test
    void assertBindWithDerivedTableInsideQuantifySubqueryReferencingShadowedOuterAlias() {
        SubqueryTableSegment derivedTable = new SubqueryTableSegment(0, 0, new SubquerySegment(0, 0, createOuterAliasColumnSelectStatement("user_id"), ""));
        derivedTable.setAlias(new AliasSegment(0, 0, new IdentifierValue("q")));
        SelectStatement quantifySelect = SelectStatement.builder().databaseType(databaseType).projections(createUserIdProjections()).from(derivedTable).build();
        SelectStatement selectStatement = createShadowingOuterAliasSelectStatement(quantifySelect);
        SelectStatement actual = new SelectStatementBinder().bind(selectStatement, new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), selectStatement));
        SelectStatement actualInnerSelect = ((SubqueryTableSegment) getBoundQuantifySelectStatement(actual).getFrom().get()).getSubquery().getSelect();
        assertThat(getFirstProjectionColumn(actualInnerSelect).getColumnBoundInfo().getOriginalTable().getValue(), is("t_user"));
    }
    
    @Test
    void assertBindWithExistsSubqueryReferencingSharedColumnOfSameNameTablesInOuterScope() {
        SelectStatement selectStatement = createSameNameTablesSelectStatement(createOwnerColumnSegment("t_order", "order_id"));
        SQLStatementBinderContext binderContext = new SQLStatementBinderContext(mockMetaDataWithBarDatabase(), "foo_db", new HintValueContext(), selectStatement);
        assertThrows(AmbiguousColumnException.class, () -> new SelectStatementBinder().bind(selectStatement, binderContext));
    }
    
    private SelectStatement createSameNameTablesSelectStatement(final ColumnSegment existsColumn) {
        ProjectionsSegment existsProjections = new ProjectionsSegment(0, 0);
        existsProjections.getProjections().add(new ColumnProjectionSegment(existsColumn));
        SelectStatement existsSelect = SelectStatement.builder().databaseType(databaseType).projections(existsProjections)
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_user")))).build();
        JoinTableSegment joinTableSegment = new JoinTableSegment();
        joinTableSegment.setLeft(createOwnerSimpleTableSegment("foo_db", "t_order"));
        joinTableSegment.setRight(createOwnerSimpleTableSegment("bar_db", "t_order"));
        joinTableSegment.setJoinType(JoinType.COMMA.name());
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("status"))));
        return SelectStatement.builder().databaseType(databaseType).projections(projections).from(joinTableSegment)
                .where(new WhereSegment(0, 0, new ExistsSubqueryExpression(0, 0, new SubquerySegment(0, 0, existsSelect, "")))).build();
    }
    
    private SimpleTableSegment createOwnerSimpleTableSegment(final String owner, final String tableName) {
        SimpleTableSegment result = new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue(tableName)));
        result.setOwner(new OwnerSegment(0, 0, new IdentifierValue(owner)));
        return result;
    }
    
    private ShardingSphereMetaData mockMetaDataWithBarDatabase() {
        ShardingSphereMetaData result = mockMetaData();
        ShardingSphereSchema barSchema = mock(ShardingSphereSchema.class, RETURNS_DEEP_STUBS);
        IdentifierValue barDatabase = new IdentifierValue("bar_db");
        IdentifierValue tOrder = new IdentifierValue("t_order");
        when(barSchema.getTable(tOrder).getAllColumns()).thenReturn(Collections.singleton(new ShardingSphereColumn("order_id", Types.INTEGER, true, false, false, true, false, false)));
        when(barSchema.containsTable(tOrder)).thenReturn(true);
        when(result.containsDatabase(barDatabase)).thenReturn(true);
        when(result.getDatabase(barDatabase).getSchema(barDatabase)).thenReturn(barSchema);
        when(result.getDatabase(barDatabase).containsSchema(barDatabase)).thenReturn(true);
        return result;
    }
    
    @Test
    void assertBindWithExistsSubqueryReferencingDatabaseQualifiedColumnOfSameNameTablesInOuterScope() {
        ColumnSegment existsColumn = createOwnerColumnSegment("t_order", "order_id");
        existsColumn.getOwner().get().setOwner(new OwnerSegment(0, 0, new IdentifierValue("bar_db")));
        SelectStatement selectStatement = createSameNameTablesSelectStatement(existsColumn);
        SelectStatement actual = new SelectStatementBinder().bind(selectStatement, new SQLStatementBinderContext(mockMetaDataWithBarDatabase(), "foo_db", new HintValueContext(), selectStatement));
        SelectStatement actualExistsSelect = ((ExistsSubqueryExpression) actual.getWhere().get().getExpr()).getSubquery().getSelect();
        assertThat(getFirstProjectionColumn(actualExistsSelect).getColumnBoundInfo().getOriginalDatabase().getValue(), is("bar_db"));
    }
    
    @Test
    void assertBindWithExistsSubqueryInsideQuantifySubqueryReferencingDatabaseQualifiedOuterTable() {
        ColumnSegment existsColumn = createOwnerColumnSegment("t_order", "status");
        existsColumn.getOwner().get().setOwner(new OwnerSegment(0, 0, new IdentifierValue("foo_db")));
        ProjectionsSegment existsProjections = new ProjectionsSegment(0, 0);
        existsProjections.getProjections().add(new ColumnProjectionSegment(existsColumn));
        SelectStatement existsSelect = SelectStatement.builder().databaseType(databaseType).projections(existsProjections)
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_user")))).build();
        ProjectionsSegment quantifyProjections = new ProjectionsSegment(0, 0);
        quantifyProjections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("order_id"))));
        SelectStatement quantifySelect = SelectStatement.builder().databaseType(databaseType).projections(quantifyProjections).from(createOwnerSimpleTableSegment("bar_db", "t_order"))
                .where(new WhereSegment(0, 0, new ExistsSubqueryExpression(0, 0, new SubquerySegment(0, 0, existsSelect, "")))).build();
        BinaryOperationExpression whereExpression = new BinaryOperationExpression(0, 0, new ColumnSegment(0, 0, new IdentifierValue("order_id")),
                new QuantifySubqueryExpression(0, 0, new SubquerySegment(0, 0, quantifySelect, ""), "ANY"), "=", "order_id = ANY (SELECT ...)");
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("order_id"))));
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).projections(projections).from(createOwnerSimpleTableSegment("foo_db", "t_order"))
                .where(new WhereSegment(0, 0, whereExpression)).build();
        SelectStatement actual = new SelectStatementBinder().bind(selectStatement, new SQLStatementBinderContext(mockMetaDataWithBarDatabase(), "foo_db", new HintValueContext(), selectStatement));
        SelectStatement actualQuantifySelect = ((QuantifySubqueryExpression) ((BinaryOperationExpression) actual.getWhere().get().getExpr()).getRight()).getSubquery().getSelect();
        SelectStatement actualExistsSelect = ((ExistsSubqueryExpression) actualQuantifySelect.getWhere().get().getExpr()).getSubquery().getSelect();
        ColumnSegment actualColumn = getFirstProjectionColumn(actualExistsSelect);
        assertThat(actualColumn.getColumnBoundInfo().getOriginalDatabase().getValue(), is("foo_db"));
        assertThat(actualColumn.getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
    }
    
    @Test
    void assertBindWithNestedExistsSubqueryReferencingSchemaQualifiedOuterTableNamedAsDatabase() {
        ColumnSegment innerColumn = createOwnerColumnSegment("t_order", "status");
        innerColumn.getOwner().get().setOwner(new OwnerSegment(0, 0, new IdentifierValue("foo_db")));
        ProjectionsSegment innerProjections = new ProjectionsSegment(0, 0);
        innerProjections.getProjections().add(new ColumnProjectionSegment(innerColumn));
        DatabaseType postgresqlDatabaseType = TypedSPILoader.getService(DatabaseType.class, "PostgreSQL");
        SelectStatement innerSelect = SelectStatement.builder().databaseType(postgresqlDatabaseType).projections(innerProjections).from(createOwnerSimpleTableSegment("public", "t_user")).build();
        ProjectionsSegment middleProjections = new ProjectionsSegment(0, 0);
        middleProjections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("user_id"))));
        SelectStatement middleSelect = SelectStatement.builder().databaseType(postgresqlDatabaseType).projections(middleProjections).from(createOwnerSimpleTableSegment("public", "t_order"))
                .where(new WhereSegment(0, 0, new ExistsSubqueryExpression(0, 0, new SubquerySegment(0, 0, innerSelect, "")))).build();
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("status"))));
        SelectStatement selectStatement = SelectStatement.builder().databaseType(postgresqlDatabaseType).projections(projections).from(createOwnerSimpleTableSegment("foo_db", "t_order"))
                .where(new WhereSegment(0, 0, new ExistsSubqueryExpression(0, 0, new SubquerySegment(0, 0, middleSelect, "")))).build();
        SelectStatement actual = new SelectStatementBinder().bind(selectStatement, new SQLStatementBinderContext(mockMetaDataWithPublicSchema(), "foo_db", new HintValueContext(), selectStatement));
        SelectStatement actualMiddleSelect = ((ExistsSubqueryExpression) actual.getWhere().get().getExpr()).getSubquery().getSelect();
        SelectStatement actualInnerSelect = ((ExistsSubqueryExpression) actualMiddleSelect.getWhere().get().getExpr()).getSubquery().getSelect();
        ColumnSegment actualColumn = getFirstProjectionColumn(actualInnerSelect);
        assertThat(actualColumn.getColumnBoundInfo().getOriginalSchema().getValue(), is("foo_db"));
        assertThat(actualColumn.getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
        assertThat(actualColumn.getColumnBoundInfo().getOriginalColumn().getValue(), is("status"));
    }
    
    private ShardingSphereMetaData mockMetaDataWithPublicSchema() {
        ShardingSphereMetaData result = mockMetaData();
        ShardingSphereSchema publicSchema = mock(ShardingSphereSchema.class, RETURNS_DEEP_STUBS);
        IdentifierValue fooDatabase = new IdentifierValue("foo_db");
        IdentifierValue publicSchemaName = new IdentifierValue("public");
        IdentifierValue tOrder = new IdentifierValue("t_order");
        IdentifierValue tUser = new IdentifierValue("t_user");
        when(publicSchema.getTable(tOrder).getAllColumns()).thenReturn(Arrays.asList(
                new ShardingSphereColumn("order_id", Types.INTEGER, true, false, false, true, false, false),
                new ShardingSphereColumn("user_id", Types.INTEGER, false, false, false, true, false, false)));
        when(publicSchema.getTable(tUser).getAllColumns()).thenReturn(Collections.singleton(new ShardingSphereColumn("user_id", Types.INTEGER, true, false, false, true, false, false)));
        when(publicSchema.containsTable(tOrder)).thenReturn(true);
        when(publicSchema.containsTable(tUser)).thenReturn(true);
        when(result.getDatabase(fooDatabase).getSchema(publicSchemaName)).thenReturn(publicSchema);
        when(result.getDatabase(fooDatabase).containsSchema(publicSchemaName)).thenReturn(true);
        return result;
    }
    
    @Test
    void assertBindWithSameNameAsPhysicalTable() {
        ProjectionsSegment withProjections = new ProjectionsSegment(0, 0);
        withProjections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("user_id"))));
        ExpressionProjectionSegment userNameProjection = new ExpressionProjectionSegment(0, 0, "UPPER(user_name)",
                new FunctionSegment(0, 0, "UPPER", "UPPER(user_name)"));
        ((FunctionSegment) userNameProjection.getExpr()).getParameters().add(new ColumnSegment(0, 0, new IdentifierValue("user_name")));
        userNameProjection.setAlias(new AliasSegment(0, 0, new IdentifierValue("user_name")));
        withProjections.getProjections().add(userNameProjection);
        withProjections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("email"))));
        SelectStatement withSelectStatement = SelectStatement.builder().databaseType(databaseType).projections(withProjections)
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_user")))).build();
        CommonTableExpressionSegment commonTableExpressionSegment = new CommonTableExpressionSegment(0, 0, new AliasSegment(0, 0, new IdentifierValue("t_user")),
                new SubquerySegment(0, 0, withSelectStatement, ""), null);
        WithSegment withSegment = new WithSegment(0, 0, new LinkedList<>(Collections.singleton(commonTableExpressionSegment)), false);
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new ShorthandProjectionSegment(0, 0));
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).with(withSegment).projections(projections)
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_user")))).build();
        SelectStatement actual = new SelectStatementBinder().bind(selectStatement, new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), selectStatement));
        ProjectionSegment actualProjection = actual.getProjections().getProjections().iterator().next();
        assertThat(actualProjection, isA(ShorthandProjectionSegment.class));
        assertThat(((ShorthandProjectionSegment) actualProjection).getActualProjectionSegments().size(), is(3));
        List<ProjectionSegment> actualProjectionSegments = new ArrayList<>(((ShorthandProjectionSegment) actualProjection).getActualProjectionSegments());
        assertThat(((ColumnProjectionSegment) actualProjectionSegments.get(0)).getColumn().getColumnBoundInfo().getTableSourceType(), is(TableSourceType.TEMPORARY_TABLE));
        assertThat(((ColumnProjectionSegment) actualProjectionSegments.get(1)).getColumn().getColumnBoundInfo().getTableSourceType(), is(TableSourceType.TEMPORARY_TABLE));
        assertThat(((ColumnProjectionSegment) actualProjectionSegments.get(2)).getColumn().getColumnBoundInfo().getTableSourceType(), is(TableSourceType.TEMPORARY_TABLE));
        assertThat(((ColumnProjectionSegment) actualProjectionSegments.get(1)).getColumn().getColumnBoundInfo().getOriginalTable().getValue(), is(""));
    }
    
    @Test
    void assertBindWithCipherDerivedExpression() {
        ProjectionsSegment withProjections = new ProjectionsSegment(0, 0);
        withProjections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("user_id"))));
        FunctionSegment ifNullFunction = new FunctionSegment(0, 0, "IFNULL", "IFNULL(user_name, 'N/A')");
        ifNullFunction.getParameters().add(new ColumnSegment(0, 0, new IdentifierValue("user_name")));
        ifNullFunction.getParameters().add(new LiteralExpressionSegment(0, 0, "N/A"));
        ExpressionProjectionSegment userNameProjection = new ExpressionProjectionSegment(0, 0, "IFNULL(user_name, 'N/A')", ifNullFunction);
        userNameProjection.setAlias(new AliasSegment(0, 0, new IdentifierValue("user_name")));
        withProjections.getProjections().add(userNameProjection);
        SelectStatement withSelectStatement = SelectStatement.builder().databaseType(databaseType).projections(withProjections)
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_user")))).build();
        WithSegment withSegment = new WithSegment(0, 0,
                new LinkedList<>(Collections.singleton(createCommonTableExpression("ifnulled", withSelectStatement))), false);
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new ShorthandProjectionSegment(0, 0));
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).with(withSegment).projections(projections)
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("ifnulled")))).build();
        SelectStatement actual = new SelectStatementBinder().bind(selectStatement,
                new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), selectStatement));
        ProjectionSegment actualProjection = actual.getProjections().getProjections().iterator().next();
        List<ProjectionSegment> actualProjectionSegments = new ArrayList<>(((ShorthandProjectionSegment) actualProjection).getActualProjectionSegments());
        assertThat(((ColumnProjectionSegment) actualProjectionSegments.get(1)).getColumn().getColumnBoundInfo().getOriginalTable().getValue(), is("t_user"));
        assertThat(((ColumnProjectionSegment) actualProjectionSegments.get(1)).getColumn().getColumnBoundInfo().getTableSourceType(), is(TableSourceType.TEMPORARY_TABLE));
    }
    
    @Test
    void assertBindWithCaseWhenLiteralBranchExpressionInSubquery() {
        ProjectionsSegment subqueryProjections = new ProjectionsSegment(0, 0);
        subqueryProjections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("user_id"))));
        ExpressionProjectionSegment caseWhenProjection = new ExpressionProjectionSegment(0, 0, "CASE WHEN user_id <= 10 THEN '' ELSE user_name END",
                new CaseWhenExpression(0, 0, null, Collections.singleton(new BinaryOperationExpression(0, 0, new ColumnSegment(0, 0, new IdentifierValue("user_id")),
                        new LiteralExpressionSegment(0, 0, 10), "<=", "user_id <= 10")),
                        Collections.singleton(new LiteralExpressionSegment(0, 0, "")), new ColumnSegment(0, 0, new IdentifierValue("user_name")),
                        "CASE WHEN user_id <= 10 THEN '' ELSE user_name END"));
        caseWhenProjection.setAlias(new AliasSegment(0, 0, new IdentifierValue("a")));
        subqueryProjections.getProjections().add(caseWhenProjection);
        SelectStatement subquerySelectStatement = SelectStatement.builder().databaseType(databaseType).projections(subqueryProjections)
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_user")))).build();
        SubqueryTableSegment subqueryTableSegment = new SubqueryTableSegment(0, 0, new SubquerySegment(0, 0, subquerySelectStatement, ""));
        subqueryTableSegment.setAlias(new AliasSegment(0, 0, new IdentifierValue("text")));
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new ShorthandProjectionSegment(0, 0));
        BinaryOperationExpression whereExpression =
                new BinaryOperationExpression(0, 0, new ColumnSegment(0, 0, new IdentifierValue("a")), new LiteralExpressionSegment(0, 0, ""), "=", "a = ''");
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).projections(projections).from(subqueryTableSegment)
                .where(new WhereSegment(0, 0, whereExpression)).build();
        SelectStatement actual = new SelectStatementBinder().bind(selectStatement,
                new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), selectStatement));
        ProjectionSegment actualProjection = actual.getProjections().getProjections().iterator().next();
        List<ProjectionSegment> actualProjectionSegments = new ArrayList<>(((ShorthandProjectionSegment) actualProjection).getActualProjectionSegments());
        ColumnSegment actualCaseWhenProjection = ((ColumnProjectionSegment) actualProjectionSegments.get(1)).getColumn();
        assertThat(actualCaseWhenProjection.getColumnBoundInfo().getOriginalTable().getValue(), is(""));
        assertThat(actualCaseWhenProjection.getColumnBoundInfo().getOriginalColumn().getValue(), is("a"));
        assertThat(actualCaseWhenProjection.getColumnBoundInfo().getTableSourceType(), is(TableSourceType.TEMPORARY_TABLE));
        ColumnSegment actualWhereColumn = (ColumnSegment) ((BinaryOperationExpression) actual.getWhere().get().getExpr()).getLeft();
        assertThat(actualWhereColumn.getColumnBoundInfo().getOriginalTable().getValue(), is(""));
        assertThat(actualWhereColumn.getColumnBoundInfo().getOriginalColumn().getValue(), is("a"));
        assertThat(actualWhereColumn.getColumnBoundInfo().getTableSourceType(), is(TableSourceType.TEMPORARY_TABLE));
    }
    
    @Test
    void assertBindWithAggregationDerivedExpression() {
        ProjectionsSegment withProjections = new ProjectionsSegment(0, 0);
        withProjections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("user_id"))));
        AggregationProjectionSegment maxOrderIdProjection = new AggregationProjectionSegment(0, 0, AggregationType.MAX, "MAX(order_id)");
        maxOrderIdProjection.getParameters().add(new ColumnSegment(0, 0, new IdentifierValue("order_id")));
        maxOrderIdProjection.setAlias(new AliasSegment(0, 0, new IdentifierValue("max_id")));
        withProjections.getProjections().add(maxOrderIdProjection);
        SelectStatement withSelectStatement = SelectStatement.builder().databaseType(databaseType).projections(withProjections)
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_order")))).build();
        WithSegment withSegment = new WithSegment(0, 0,
                new LinkedList<>(Collections.singleton(createCommonTableExpression("max_order", withSelectStatement))), false);
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new ShorthandProjectionSegment(0, 0));
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).with(withSegment).projections(projections)
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("max_order")))).build();
        SelectStatement actual = new SelectStatementBinder().bind(selectStatement,
                new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), selectStatement));
        ProjectionSegment actualProjection = actual.getProjections().getProjections().iterator().next();
        List<ProjectionSegment> actualProjectionSegments = new ArrayList<>(((ShorthandProjectionSegment) actualProjection).getActualProjectionSegments());
        assertThat(((ColumnProjectionSegment) actualProjectionSegments.get(1)).getColumn().getColumnBoundInfo().getOriginalTable().getValue(), is(""));
        assertThat(((ColumnProjectionSegment) actualProjectionSegments.get(1)).getColumn().getColumnBoundInfo().getTableSourceType(), is(TableSourceType.TEMPORARY_TABLE));
    }
    
    @Test
    void assertBindWithPhysicalTableColumnAndCteColumn() {
        ProjectionsSegment withProjections = new ProjectionsSegment(0, 0);
        withProjections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("user_id"))));
        SelectStatement withSelectStatement = SelectStatement.builder().databaseType(databaseType).projections(withProjections)
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_order")))).build();
        WithSegment withSegment = new WithSegment(0, 0,
                new LinkedList<>(Collections.singleton(createCommonTableExpression("order_users", withSelectStatement))), false);
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("user_id"))));
        projections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("user_name"))));
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).with(withSegment).projections(projections)
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_user")))).build();
        SelectStatement actual = new SelectStatementBinder().bind(selectStatement,
                new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), selectStatement));
        List<ProjectionSegment> actualProjections = new ArrayList<>(actual.getProjections().getProjections());
        assertThat(((ColumnProjectionSegment) actualProjections.get(0)).getColumn().getColumnBoundInfo().getOriginalTable().getValue(), is("t_user"));
        assertThat(((ColumnProjectionSegment) actualProjections.get(1)).getColumn().getColumnBoundInfo().getOriginalTable().getValue(), is("t_user"));
    }
    
    @Test
    void assertBindWithMultipleCtesAndJoinCondition() {
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new ColumnProjectionSegment(createOwnerColumnSegment("ui", "user_name")));
        projections.getProjections().add(new ColumnProjectionSegment(createOwnerColumnSegment("uo", "order_cnt")));
        ColumnSegment leftOnColumn = createOwnerColumnSegment("ui", "user_id");
        ColumnSegment rightOnColumn = createOwnerColumnSegment("uo", "user_id");
        JoinTableSegment joinTableSegment = new JoinTableSegment();
        joinTableSegment.setLeft(createAliasedSimpleTableSegment("user_info", "ui"));
        joinTableSegment.setRight(createAliasedSimpleTableSegment("user_orders", "uo"));
        joinTableSegment.setCondition(new BinaryOperationExpression(0, 0, leftOnColumn, rightOnColumn, "=", "ui.user_id = uo.user_id"));
        ColumnSegment orderByColumn = createOwnerColumnSegment("ui", "user_id");
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType)
                .with(new WithSegment(0, 0, new LinkedList<>(Arrays.asList(
                        createCommonTableExpression("user_orders", createUserOrdersSelectStatement()),
                        createCommonTableExpression("user_info", createUserInfoSelectStatement()))), false))
                .projections(projections).from(joinTableSegment)
                .orderBy(new OrderBySegment(0, 0, Collections.singleton(new ColumnOrderByItemSegment(orderByColumn, OrderDirection.ASC, null)))).build();
        SelectStatement actual = new SelectStatementBinder().bind(selectStatement, new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), selectStatement));
        List<ProjectionSegment> actualProjections = new ArrayList<>(actual.getProjections().getProjections());
        ColumnSegment actualUserNameColumn = ((ColumnProjectionSegment) actualProjections.get(0)).getColumn();
        assertThat(actualUserNameColumn.getColumnBoundInfo().getOriginalTable().getValue(), is("t_user"));
        assertThat(actualUserNameColumn.getColumnBoundInfo().getTableSourceType().name(), is("TEMPORARY_TABLE"));
        ColumnSegment actualOrderCountColumn = ((ColumnProjectionSegment) actualProjections.get(1)).getColumn();
        assertThat(actualOrderCountColumn.getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
        assertThat(actualOrderCountColumn.getColumnBoundInfo().getTableSourceType().name(), is("TEMPORARY_TABLE"));
        BinaryOperationExpression actualJoinCondition = (BinaryOperationExpression) ((JoinTableSegment) actual.getFrom().get()).getCondition();
        assertThat(((ColumnSegment) actualJoinCondition.getLeft()).getColumnBoundInfo().getOriginalTable().getValue(), is("t_user"));
        assertThat(((ColumnSegment) actualJoinCondition.getRight()).getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
        ColumnOrderByItemSegment actualOrderByItem = (ColumnOrderByItemSegment) actual.getOrderBy().get().getOrderByItems().iterator().next();
        assertThat(actualOrderByItem.getColumn().getColumnBoundInfo().getOriginalTable().getValue(), is("t_user"));
    }
    
    @Test
    void assertBindRecursiveCteJoinCondition() {
        SelectStatement anchorSelect = SelectStatement.builder().databaseType(databaseType).projections(createOrderProjections())
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_order")))).build();
        ColumnSegment leftOnColumn = createOwnerColumnSegment("child", "user_id");
        ColumnSegment rightOnColumn = createOwnerColumnSegment("product_tree", "user_id");
        JoinTableSegment recursiveJoinTableSegment = new JoinTableSegment();
        recursiveJoinTableSegment.setLeft(createAliasedSimpleTableSegment("t_order", "child"));
        recursiveJoinTableSegment.setRight(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("product_tree"))));
        recursiveJoinTableSegment.setCondition(new BinaryOperationExpression(0, 0, leftOnColumn, rightOnColumn, "=", "child.user_id = product_tree.user_id"));
        SelectStatement recursiveSelect = SelectStatement.builder().databaseType(databaseType).projections(createChildOrderProjections()).from(recursiveJoinTableSegment).build();
        SelectStatement withSelectStatement = SelectStatement.builder().databaseType(databaseType).projections(createOrderProjections())
                .combine(new CombineSegment(0, 0, new SubquerySegment(0, 0, anchorSelect, ""), CombineType.UNION_ALL, new SubquerySegment(0, 0, recursiveSelect, ""))).build();
        CommonTableExpressionSegment commonTableExpressionSegment = createCommonTableExpression("product_tree", withSelectStatement);
        commonTableExpressionSegment.getColumns().add(new ColumnSegment(0, 0, new IdentifierValue("user_id")));
        commonTableExpressionSegment.getColumns().add(new ColumnSegment(0, 0, new IdentifierValue("order_id")));
        WithSegment withSegment = new WithSegment(0, 0, new LinkedList<>(Collections.singleton(commonTableExpressionSegment)), true);
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).with(withSegment).projections(createOrderProjections())
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("product_tree")))).build();
        SelectStatement actual = new SelectStatementBinder().bind(selectStatement,
                new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), selectStatement));
        List<ProjectionSegment> actualProjections = new ArrayList<>(actual.getProjections().getProjections());
        assertThat(((ColumnProjectionSegment) actualProjections.get(0)).getColumn().getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
        assertThat(((ColumnProjectionSegment) actualProjections.get(1)).getColumn().getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
        CommonTableExpressionSegment actualCommonTableExpression = actual.getWith().get().getCommonTableExpressions().iterator().next();
        SelectStatement actualRecursiveSelect = actualCommonTableExpression.getSubquery().getSelect().getCombine().get().getRight().getSelect();
        BinaryOperationExpression actualJoinCondition = (BinaryOperationExpression) ((JoinTableSegment) actualRecursiveSelect.getFrom().get()).getCondition();
        assertThat(((ColumnSegment) actualJoinCondition.getLeft()).getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
        assertThat(((ColumnSegment) actualJoinCondition.getRight()).getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
        assertThat(((ColumnSegment) actualJoinCondition.getRight()).getColumnBoundInfo().getOriginalColumn().getValue(), is("user_id"));
        assertThat(((ColumnSegment) actualJoinCondition.getRight()).getColumnBoundInfo().getTableSourceType().name(), is("TEMPORARY_TABLE"));
    }
    
    @Test
    void assertBindRecursiveCteSearchAndCycleColumns() {
        SelectStatement anchorSelect = SelectStatement.builder().databaseType(databaseType).projections(createOrderProjections())
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_order")))).build();
        SelectStatement withSelectStatement = SelectStatement.builder().databaseType(databaseType).projections(createOrderProjections())
                .combine(new CombineSegment(0, 0, new SubquerySegment(0, 0, anchorSelect, ""), CombineType.UNION_ALL, new SubquerySegment(0, 0, anchorSelect, ""))).build();
        CommonTableExpressionSegment commonTableExpressionSegment = createCommonTableExpression("product_tree", withSelectStatement);
        commonTableExpressionSegment.getColumns().add(new ColumnSegment(0, 0, new IdentifierValue("user_id")));
        commonTableExpressionSegment.getColumns().add(new ColumnSegment(0, 0, new IdentifierValue("order_id")));
        commonTableExpressionSegment.getSearchColumns().add(new ColumnSegment(0, 0, new IdentifierValue("user_id")));
        commonTableExpressionSegment.getCycleColumns().add(new ColumnSegment(0, 0, new IdentifierValue("order_id")));
        WithSegment withSegment = new WithSegment(0, 0, new LinkedList<>(Collections.singleton(commonTableExpressionSegment)), true);
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).with(withSegment).projections(createOrderProjections())
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("product_tree")))).build();
        SelectStatement actual = new SelectStatementBinder().bind(selectStatement,
                new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), selectStatement));
        CommonTableExpressionSegment actualCommonTableExpression = actual.getWith().get().getCommonTableExpressions().iterator().next();
        ColumnSegment actualSearchColumn = actualCommonTableExpression.getSearchColumns().iterator().next();
        assertThat(actualSearchColumn.getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
        assertThat(actualSearchColumn.getColumnBoundInfo().getOriginalColumn().getValue(), is("user_id"));
        assertThat(actualSearchColumn.getColumnBoundInfo().getTableSourceType().name(), is("TEMPORARY_TABLE"));
        ColumnSegment actualCycleColumn = actualCommonTableExpression.getCycleColumns().iterator().next();
        assertThat(actualCycleColumn.getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
        assertThat(actualCycleColumn.getColumnBoundInfo().getOriginalColumn().getValue(), is("order_id"));
        assertThat(actualCycleColumn.getColumnBoundInfo().getTableSourceType().name(), is("TEMPORARY_TABLE"));
    }
    
    @Test
    void assertBindRecursiveCteWithShorthandAnchorProjection() {
        ProjectionsSegment anchorProjections = new ProjectionsSegment(0, 0);
        anchorProjections.getProjections().add(new ShorthandProjectionSegment(0, 0));
        SelectStatement anchorSelect = SelectStatement.builder().databaseType(databaseType).projections(anchorProjections)
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_order")))).build();
        SelectStatement recursiveSelect = SelectStatement.builder().databaseType(databaseType).projections(createOrderProjections())
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("product_tree")))).build();
        SelectStatement withSelectStatement = SelectStatement.builder().databaseType(databaseType).projections(anchorProjections)
                .combine(new CombineSegment(0, 0, new SubquerySegment(0, 0, anchorSelect, ""), CombineType.UNION_ALL, new SubquerySegment(0, 0, recursiveSelect, ""))).build();
        WithSegment withSegment = new WithSegment(0, 0, Collections.singleton(createCommonTableExpression("product_tree", withSelectStatement)), true);
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).with(withSegment).projections(createOrderProjections())
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("product_tree")))).build();
        SelectStatement actual = new SelectStatementBinder().bind(selectStatement, new SQLStatementBinderContext(mockMetaData(), "foo_db", new HintValueContext(), selectStatement));
        CommonTableExpressionSegment actualCommonTableExpression = actual.getWith().get().getCommonTableExpressions().iterator().next();
        SelectStatement actualRecursiveSelect = actualCommonTableExpression.getSubquery().getSelect().getCombine().get().getRight().getSelect();
        ColumnSegment actualRecursiveUserIdColumn = ((ColumnProjectionSegment) actualRecursiveSelect.getProjections().getProjections().iterator().next()).getColumn();
        assertThat(actualRecursiveUserIdColumn.getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
        assertThat(actualRecursiveUserIdColumn.getColumnBoundInfo().getOriginalColumn().getValue(), is("user_id"));
        assertThat(actualRecursiveUserIdColumn.getColumnBoundInfo().getTableSourceType(), is(TableSourceType.TEMPORARY_TABLE));
        List<ProjectionSegment> actualProjections = new ArrayList<>(actual.getProjections().getProjections());
        assertThat(((ColumnProjectionSegment) actualProjections.get(0)).getColumn().getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
        assertThat(((ColumnProjectionSegment) actualProjections.get(1)).getColumn().getColumnBoundInfo().getOriginalColumn().getValue(), is("order_id"));
    }
    
    private WhereSegment createWhereSegment() {
        FunctionSegment functionSegment = new FunctionSegment(0, 0, "nvl", "nvl(status, 0)");
        functionSegment.getParameters().add(new ColumnSegment(0, 0, new IdentifierValue("status")));
        functionSegment.getParameters().add(new LiteralExpressionSegment(0, 0, 0));
        return new WhereSegment(0, 0, new BinaryOperationExpression(0, 0, functionSegment, new LiteralExpressionSegment(0, 0, 0), "=", "nvl(status, 0) = 0"));
    }
    
    private CommonTableExpressionSegment createCommonTableExpression(final String alias, final SelectStatement selectStatement) {
        return new CommonTableExpressionSegment(0, 0, new AliasSegment(0, 0, new IdentifierValue(alias)), new SubquerySegment(0, 0, selectStatement, ""), null);
    }
    
    private ProjectionsSegment createOrderProjections() {
        ProjectionsSegment result = new ProjectionsSegment(0, 0);
        result.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("user_id"))));
        result.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("order_id"))));
        return result;
    }
    
    private ProjectionsSegment createChildOrderProjections() {
        ProjectionsSegment result = new ProjectionsSegment(0, 0);
        result.getProjections().add(new ColumnProjectionSegment(createOwnerColumnSegment("child", "user_id")));
        result.getProjections().add(new ColumnProjectionSegment(createOwnerColumnSegment("child", "order_id")));
        return result;
    }
    
    private SelectStatement createUserOrdersSelectStatement() {
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("user_id"))));
        ColumnProjectionSegment orderCountProjection = new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("user_id")));
        orderCountProjection.setAlias(new AliasSegment(0, 0, new IdentifierValue("order_cnt")));
        projections.getProjections().add(orderCountProjection);
        return SelectStatement.builder().databaseType(databaseType).projections(projections)
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_order")))).build();
    }
    
    private SelectStatement createUserInfoSelectStatement() {
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("user_id"))));
        projections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("user_name"))));
        return SelectStatement.builder().databaseType(databaseType).projections(projections)
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_user")))).build();
    }
    
    private SimpleTableSegment createAliasedSimpleTableSegment(final String tableName, final String alias) {
        SimpleTableSegment result = new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue(tableName)));
        result.setAlias(new AliasSegment(0, 0, new IdentifierValue(alias)));
        return result;
    }
    
    private ColumnSegment createOwnerColumnSegment(final String owner, final String columnName) {
        ColumnSegment result = new ColumnSegment(0, 0, new IdentifierValue(columnName));
        result.setOwner(new OwnerSegment(0, 0, new IdentifierValue(owner)));
        return result;
    }
    
    private ShardingSphereMetaData mockMetaData() {
        ShardingSphereSchema schema = mock(ShardingSphereSchema.class, RETURNS_DEEP_STUBS);
        IdentifierValue fooDatabase = new IdentifierValue("foo_db");
        IdentifierValue tOrder = new IdentifierValue("t_order");
        IdentifierValue tUser = new IdentifierValue("t_user");
        when(schema.getTable("t_order").getAllColumns()).thenReturn(Arrays.asList(
                new ShardingSphereColumn("order_id", Types.INTEGER, true, false, false, true, false, false),
                new ShardingSphereColumn("user_id", Types.INTEGER, false, false, false, true, false, false),
                new ShardingSphereColumn("status", Types.INTEGER, false, false, false, true, false, false)));
        when(schema.getTable("t_user").getAllColumns()).thenReturn(Arrays.asList(
                new ShardingSphereColumn("user_id", Types.INTEGER, true, false, false, true, false, false),
                new ShardingSphereColumn("user_name", Types.VARCHAR, false, false, false, true, false, false),
                new ShardingSphereColumn("email", Types.VARCHAR, false, false, false, true, false, false)));
        when(schema.getTable(tOrder).getAllColumns()).thenReturn(Arrays.asList(
                new ShardingSphereColumn("order_id", Types.INTEGER, true, false, false, true, false, false),
                new ShardingSphereColumn("user_id", Types.INTEGER, false, false, false, true, false, false),
                new ShardingSphereColumn("status", Types.INTEGER, false, false, false, true, false, false)));
        when(schema.getTable(tUser).getAllColumns()).thenReturn(Arrays.asList(
                new ShardingSphereColumn("user_id", Types.INTEGER, true, false, false, true, false, false),
                new ShardingSphereColumn("user_name", Types.VARCHAR, false, false, false, true, false, false),
                new ShardingSphereColumn("email", Types.VARCHAR, false, false, false, true, false, false)));
        ShardingSphereMetaData result = mock(ShardingSphereMetaData.class, RETURNS_DEEP_STUBS);
        when(result.getDatabase("foo_db").getSchema("foo_db")).thenReturn(schema);
        when(result.getDatabase(fooDatabase).getSchema(fooDatabase)).thenReturn(schema);
        when(result.containsDatabase("foo_db")).thenReturn(true);
        when(result.containsDatabase(fooDatabase)).thenReturn(true);
        when(result.getDatabase("foo_db").getDefaultSchemaName()).thenReturn("foo_db");
        when(result.getDatabase(fooDatabase).getDefaultSchemaName()).thenReturn("foo_db");
        when(result.getDatabase("foo_db").containsSchema("foo_db")).thenReturn(true);
        when(result.getDatabase(fooDatabase).containsSchema(fooDatabase)).thenReturn(true);
        when(result.getDatabase("foo_db").getSchema("foo_db").containsTable("t_order")).thenReturn(true);
        when(result.getDatabase("foo_db").getSchema("foo_db").containsTable("t_user")).thenReturn(true);
        when(result.getDatabase(fooDatabase).getSchema(fooDatabase).containsTable(tOrder)).thenReturn(true);
        when(result.getDatabase(fooDatabase).getSchema(fooDatabase).containsTable(tUser)).thenReturn(true);
        return result;
    }
}
