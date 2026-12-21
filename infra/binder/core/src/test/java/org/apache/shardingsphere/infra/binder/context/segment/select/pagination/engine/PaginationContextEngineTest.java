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

package org.apache.shardingsphere.infra.binder.context.segment.select.pagination.engine;

import org.apache.shardingsphere.database.connector.core.metadata.database.metadata.option.pagination.DialectPaginationOption;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.binder.context.segment.select.pagination.PaginationContext;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.ProjectionsContext;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.BinaryOperationExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.LiteralExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.ParameterMarkerExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.subquery.SubquerySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ColumnProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionsSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ShorthandProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.SubqueryProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.pagination.limit.LimitSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.pagination.limit.LimitValueSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.pagination.limit.NumberLiteralLimitValueSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.pagination.rownum.NumberLiteralRowNumberValueSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.pagination.rownum.RowNumberValueSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.pagination.top.TopProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.predicate.WhereSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.AliasSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SubqueryTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.TableNameSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PaginationContextEngineTest {
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "FIXTURE");
    
    @Test
    void assertCreatePaginationContextWithLimitSegment() {
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType)
                .limit(new LimitSegment(0, 10, new NumberLiteralLimitValueSegment(0, 10, 100L), new NumberLiteralLimitValueSegment(11, 20, 200L))).build();
        PaginationContext paginationContext = new PaginationContextEngine(
                new DialectPaginationOption(false, "", false)).createPaginationContext(selectStatement, mock(ProjectionsContext.class), Collections.emptyList(), Collections.emptyList());
        assertTrue(paginationContext.getOffsetSegment().isPresent());
        assertThat(paginationContext.getOffsetSegment().get(), isA(LimitValueSegment.class));
        assertTrue(paginationContext.getRowCountSegment().isPresent());
        assertThat(paginationContext.getRowCountSegment().get(), isA(LimitValueSegment.class));
    }
    
    @Test
    void assertCreatePaginationContextWithTopSegment() {
        SelectStatement subquerySelectStatement = SelectStatement.builder().databaseType(databaseType).projections(new ProjectionsSegment(0, 0)).build();
        RowNumberValueSegment topValueSegment = new NumberLiteralRowNumberValueSegment(0, 0, 100L, false);
        subquerySelectStatement.getProjections().getProjections().add(new TopProjectionSegment(0, 10, topValueSegment, ""));
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).projections(new ProjectionsSegment(0, 0)).build();
        selectStatement.getProjections().getProjections().add(new SubqueryProjectionSegment(new SubquerySegment(0, 0, subquerySelectStatement, ""), ""));
        PaginationContext paginationContext = new PaginationContextEngine(
                new DialectPaginationOption(false, "", true)).createPaginationContext(selectStatement, mock(ProjectionsContext.class), Collections.emptyList(), Collections.emptyList());
        assertFalse(paginationContext.getOffsetSegment().isPresent());
        assertTrue(paginationContext.getRowCountSegment().isPresent());
        assertThat(paginationContext.getRowCountSegment().get(), isA(NumberLiteralRowNumberValueSegment.class));
    }
    
    @Test
    void assertCreatePaginationContextWithoutTopSegment() {
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).projections(new ProjectionsSegment(0, 0)).build();
        PaginationContext paginationContext = new PaginationContextEngine(
                new DialectPaginationOption(false, "", true)).createPaginationContext(selectStatement, mock(ProjectionsContext.class), Collections.emptyList(), Collections.emptyList());
        assertFalse(paginationContext.getOffsetSegment().isPresent());
        assertFalse(paginationContext.getRowCountSegment().isPresent());
    }
    
    @Test
    void assertCreatePaginationContextWithWhereAndRowNumberSegment() {
        BinaryOperationExpression binaryOperationExpr = new BinaryOperationExpression(
                0, 5, new ColumnSegment(0, 5, new IdentifierValue("ROW_NUMBER")), new LiteralExpressionSegment(5, 10, 100), "<", "");
        WhereSegment where = new WhereSegment(0, 10, binaryOperationExpr);
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).projections(new ProjectionsSegment(0, 0)).where(where).build();
        ProjectionsContext projectionsContext = new ProjectionsContext(0, 0, false, Collections.emptyList());
        PaginationContext paginationContext = new PaginationContextEngine(
                new DialectPaginationOption(true, "ROW_NUMBER", false)).createPaginationContext(selectStatement, projectionsContext, Collections.emptyList(), Collections.singletonList(where));
        assertFalse(paginationContext.getOffsetSegment().isPresent());
        assertTrue(paginationContext.getRowCountSegment().isPresent());
        assertThat(paginationContext.getRowCountSegment().get(), isA(NumberLiteralRowNumberValueSegment.class));
    }
    
    @Test
    void assertCreatePaginationContextWithWhereAndWithoutRowNumberSegment() {
        BinaryOperationExpression binaryOperationExpr = new BinaryOperationExpression(
                0, 5, new ColumnSegment(0, 5, new IdentifierValue("ROW_NUMBER")), new LiteralExpressionSegment(5, 10, 100), "<", "");
        WhereSegment where = new WhereSegment(0, 10, binaryOperationExpr);
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).projections(new ProjectionsSegment(0, 0)).where(where).build();
        ProjectionsContext projectionsContext = new ProjectionsContext(0, 0, false, Collections.emptyList());
        PaginationContext paginationContext = new PaginationContextEngine(
                new DialectPaginationOption(false, "", false)).createPaginationContext(selectStatement, projectionsContext, Collections.emptyList(), Collections.singletonList(where));
        assertFalse(paginationContext.getOffsetSegment().isPresent());
        assertFalse(paginationContext.getRowCountSegment().isPresent());
    }
    
    @Test
    void assertCreatePaginationContextWithQuotedOracleRowNumberAlias() {
        PaginationContext actual = createOraclePaginationContext("\"pageRow\"", Arrays.asList(20L, 5L));
        assertThat(actual.getActualOffset(), is(5L));
        assertThat(actual.getActualRowCount(), is(Optional.of(21L)));
    }
    
    @Test
    void assertCreatePaginationContextWithDifferentOracleRowNumberAliasCase() {
        PaginationContext actual = createOraclePaginationContext("\"PAGEROW\"", Arrays.asList(20L, 5L));
        assertFalse(actual.getOffsetSegment().isPresent());
        assertFalse(actual.getRowCountSegment().isPresent());
    }
    
    @Test
    void assertCreatePaginationContextWithFractionalOracleRowNumberBound() {
        PaginationContext actual = createOraclePaginationContext("\"pageRow\"", Arrays.asList(20.5D, 5L));
        assertFalse(actual.getOffsetSegment().isPresent());
        assertFalse(actual.getRowCountSegment().isPresent());
    }
    
    private PaginationContext createOraclePaginationContext(final String alias, final List<Object> params) {
        DatabaseType oracleDatabaseType = mock(DatabaseType.class);
        when(oracleDatabaseType.getType()).thenReturn("Oracle");
        ProjectionsSegment sourceProjections = new ProjectionsSegment(0, 0);
        sourceProjections.getProjections().add(new ShorthandProjectionSegment(0, 0));
        SelectStatement source = SelectStatement.builder().databaseType(oracleDatabaseType).projections(sourceProjections)
                .from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("foo_table")))).build();
        ProjectionsSegment numberingProjections = new ProjectionsSegment(0, 0);
        ColumnProjectionSegment rowNumber = new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("ROWNUM")));
        rowNumber.setAlias(new AliasSegment(0, 0, new IdentifierValue("\"pageRow\"")));
        numberingProjections.getProjections().add(rowNumber);
        numberingProjections.getProjections().add(new ShorthandProjectionSegment(0, 0));
        WhereSegment upperBound = new WhereSegment(0, 0, new BinaryOperationExpression(0, 0, rowNumber.getColumn(), new ParameterMarkerExpressionSegment(0, 0, 0), "<=", ""));
        SelectStatement numbering = SelectStatement.builder().databaseType(oracleDatabaseType).projections(numberingProjections).where(upperBound)
                .from(new SubqueryTableSegment(0, 0, new SubquerySegment(0, 0, source, ""))).build();
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new ShorthandProjectionSegment(0, 0));
        BinaryOperationExpression lowerBound = new BinaryOperationExpression(0, 0,
                new ColumnSegment(0, 0, new IdentifierValue(alias)), new ParameterMarkerExpressionSegment(0, 0, 1), ">", "");
        WhereSegment where = new WhereSegment(0, 0, lowerBound);
        SelectStatement select = SelectStatement.builder().databaseType(oracleDatabaseType).projections(projections).where(where)
                .from(new SubqueryTableSegment(0, 0, new SubquerySegment(0, 0, numbering, ""))).build();
        ProjectionsContext projectionsContext = new ProjectionsContext(0, 0, false, Collections.emptyList());
        return new PaginationContextEngine(new DialectPaginationOption(true, "ROWNUM", false)).createPaginationContext(select, projectionsContext, params, Collections.singleton(where));
    }
    
    @Test
    void assertCreatePaginationContextWithEmpty() {
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).projections(new ProjectionsSegment(0, 0)).build();
        ProjectionsContext projectionsContext = new ProjectionsContext(0, 0, false, Collections.emptyList());
        PaginationContext paginationContext = new PaginationContextEngine(
                new DialectPaginationOption(false, "", false)).createPaginationContext(selectStatement, projectionsContext, Collections.emptyList(), Collections.emptyList());
        assertFalse(paginationContext.getOffsetSegment().isPresent());
        assertFalse(paginationContext.getRowCountSegment().isPresent());
    }
}
