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

package org.apache.shardingsphere.infra.binder.context.segment.select.pagination;

import org.apache.shardingsphere.database.connector.core.metadata.database.enums.NullsOrderType;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.SelectStatementContext;
import org.apache.shardingsphere.infra.config.props.ConfigurationProperties;
import org.apache.shardingsphere.infra.exception.generic.UnsupportedSQLOperationException;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.sql.parser.statement.core.enums.OrderDirection;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.BinaryOperationExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.FunctionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.UnaryOperationExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.LiteralExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.ParameterMarkerExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionsSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.GroupBySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.OrderBySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.IndexOrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.pagination.PaginationValueSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.pagination.limit.ExpressionLimitValueSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.pagination.limit.NumberLiteralLimitValueSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.pagination.limit.ParameterMarkerLimitValueSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Properties;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class PaginationContextTest {
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "FIXTURE");
    
    @Test
    void assertSegmentWithNullOffsetSegment() {
        PaginationValueSegment rowCountSegment = getRowCountSegment();
        PaginationContext paginationContext = new PaginationContext(null, rowCountSegment, getParameters());
        assertTrue(paginationContext.isHasPagination());
        assertNull(paginationContext.getOffsetSegment().orElse(null));
        assertThat(paginationContext.getRowCountSegment().orElse(null), is(rowCountSegment));
    }
    
    @Test
    void assertGetSegmentWithRowCountSegment() {
        PaginationValueSegment offsetSegment = getOffsetSegment();
        PaginationContext paginationContext = new PaginationContext(offsetSegment, null, getParameters());
        assertTrue(paginationContext.isHasPagination());
        assertThat(paginationContext.getOffsetSegment().orElse(null), is(offsetSegment));
        assertNull(paginationContext.getRowCountSegment().orElse(null));
    }
    
    @Test
    void assertGetActualOffset() {
        assertThat(new PaginationContext(getOffsetSegment(), getRowCountSegment(), getParameters()).getActualOffset(), is(30L));
    }
    
    @Test
    void assertGetActualOffsetWithNumberLiteralPaginationValueSegment() {
        assertThat(new PaginationContext(getOffsetSegmentWithNumberLiteralPaginationValueSegment(),
                getRowCountSegmentWithNumberLiteralPaginationValueSegment(), getParameters()).getActualOffset(), is(30L));
    }
    
    @Test
    void assertGetActualOffsetWithByteArrayParameters() {
        assertThat(new PaginationContext(getOffsetSegment(), getRowCountSegment(), getByteArrayParameters()).getActualOffset(), is(30L));
    }
    
    @Test
    void assertGetActualOffsetWithShortParameters() {
        assertThat(new PaginationContext(getOffsetSegment(), getRowCountSegment(), getShortParameters()).getActualOffset(), is(30L));
    }
    
    private List<Object> getShortParameters() {
        return Arrays.asList((short) 30, (short) 20);
    }
    
    @Test
    void assertGetActualOffsetWithNullOffsetSegment() {
        assertThat(new PaginationContext(null, getRowCountSegment(), getParameters()).getActualOffset(), is(0L));
    }
    
    @Test
    void assertGetActualRowCount() {
        assertThat(new PaginationContext(getOffsetSegment(), getRowCountSegment(), getParameters()).getActualRowCount().orElse(null), is(20L));
    }
    
    @Test
    void assertGetActualRowCountWithNumberLiteralPaginationValueSegment() {
        assertThat(new PaginationContext(getOffsetSegmentWithNumberLiteralPaginationValueSegment(),
                getRowCountSegmentWithNumberLiteralPaginationValueSegment(), getParameters()).getActualRowCount().orElse(null), is(20L));
    }
    
    @Test
    void assertGetActualRowCountWithByteArrayParameters() {
        assertThat(new PaginationContext(getOffsetSegment(), getRowCountSegment(), getByteArrayParameters()).getActualRowCount().orElse(null), is(20L));
    }
    
    @Test
    void assertGetActualRowCountWithShortParameters() {
        assertThat(new PaginationContext(getOffsetSegment(), getRowCountSegment(), getShortParameters()).getActualRowCount().orElse(null), is(20L));
    }
    
    @Test
    void assertGetActualRowCountWithNullRowCountSegment() {
        assertNull(new PaginationContext(getOffsetSegment(), null, getParameters()).getActualRowCount().orElse(null));
    }
    
    @Test
    void assertGetActualValuesWithLiteralExpressionLimitValueSegment() {
        PaginationContext paginationContext = new PaginationContext(new ExpressionLimitValueSegment(0, 0, new LiteralExpressionSegment(0, 0, 1)),
                new ExpressionLimitValueSegment(0, 0, new BinaryOperationExpression(0, 0, new LiteralExpressionSegment(0, 0, 1), new LiteralExpressionSegment(0, 0, 1), "+", "1+1")),
                Collections.emptyList());
        assertThat(paginationContext.getActualOffset(), is(1L));
        assertThat(paginationContext.getActualRowCount().orElse(null), is(2L));
    }
    
    @Test
    void assertGetActualValuesWithParameterMarkerExpressionLimitValueSegment() {
        ExpressionSegment offsetExpression = new UnaryOperationExpression(0, 0, new ParameterMarkerExpressionSegment(0, 0, 1), "-", "-?");
        ExpressionSegment rowCountExpression = new BinaryOperationExpression(0, 0, new ParameterMarkerExpressionSegment(0, 0, 2), new LiteralExpressionSegment(0, 0, 1), "+", "?+1");
        PaginationContext paginationContext = new PaginationContext(
                new ExpressionLimitValueSegment(0, 0, offsetExpression), new ExpressionLimitValueSegment(0, 0, rowCountExpression), Arrays.asList("foo", -3, "4".getBytes(StandardCharsets.UTF_8)));
        assertThat(paginationContext.getActualOffset(), is(3L));
        assertThat(paginationContext.getActualRowCount().orElse(null), is(5L));
        assertFalse(paginationContext.getOffsetParameterIndex().isPresent());
        assertFalse(paginationContext.getRowCountParameterIndex().isPresent());
    }
    
    @Test
    void assertGetActualRowCountWithMixedOperatorExpression() {
        ExpressionSegment multiplication = new BinaryOperationExpression(0, 0, new LiteralExpressionSegment(0, 0, 2), new LiteralExpressionSegment(0, 0, 3), "*", "2*3");
        ExpressionSegment expression = new BinaryOperationExpression(0, 0, new LiteralExpressionSegment(0, 0, 1), multiplication, "+", "1+2*3");
        assertThat(new PaginationContext(null, new ExpressionLimitValueSegment(0, 0, expression), Collections.emptyList()).getActualRowCount().orElse(null), is(7L));
    }
    
    @Test
    void assertGetActualRowCountWithDecimalExpression() {
        ExpressionSegment expression = new BinaryOperationExpression(0, 0, new LiteralExpressionSegment(0, 0, new BigDecimal("1.5")), new LiteralExpressionSegment(0, 0, 2), "*", "1.5*2");
        assertThat(new PaginationContext(null, new ExpressionLimitValueSegment(0, 0, expression), Collections.emptyList()).getActualRowCount().orElse(null), is(3L));
    }
    
    @Test
    void assertGetActualRowCountWithDecimalParameterExpression() {
        ExpressionSegment expression = new BinaryOperationExpression(0, 0, new ParameterMarkerExpressionSegment(0, 0, 0), new LiteralExpressionSegment(0, 0, 2), "*", "?*2");
        assertThat(new PaginationContext(null, new ExpressionLimitValueSegment(0, 0, expression), Collections.singletonList(1.5D)).getActualRowCount().orElse(null), is(3L));
    }
    
    @Test
    void assertGetActualRowCountWithIntegerDivisionExpression() {
        ExpressionSegment expression = new BinaryOperationExpression(0, 0, new LiteralExpressionSegment(0, 0, 7), new LiteralExpressionSegment(0, 0, 2), "/", "7/2");
        assertThat(new PaginationContext(null, new ExpressionLimitValueSegment(0, 0, expression), Collections.emptyList()).getActualRowCount().orElse(null), is(3L));
    }
    
    @Test
    void assertGetActualRowCountWithDecimalDivisionExpression() {
        ExpressionSegment expression = new BinaryOperationExpression(0, 0, new LiteralExpressionSegment(0, 0, new BigDecimal("7.0")), new LiteralExpressionSegment(0, 0, 2), "/", "7.0/2");
        assertThat(new PaginationContext(null, new ExpressionLimitValueSegment(0, 0, expression), Collections.emptyList()).getActualRowCount().orElse(null), is(4L));
    }
    
    @Test
    void assertGetActualRowCountWithUnevaluableExpression() {
        FunctionSegment expression = new FunctionSegment(0, 0, "ABS", "ABS(2)");
        expression.getParameters().add(new LiteralExpressionSegment(0, 0, 2));
        PaginationContext paginationContext = new PaginationContext(null, new ExpressionLimitValueSegment(0, 0, expression), Collections.emptyList());
        assertThrows(UnsupportedSQLOperationException.class, paginationContext::getActualRowCount);
    }
    
    @Test
    void assertGetActualOffsetWithUnevaluableExpression() {
        ExpressionSegment expression = new BinaryOperationExpression(0, 0, new LiteralExpressionSegment(0, 0, 1), new LiteralExpressionSegment(0, 0, 0), "/", "1/0");
        PaginationContext paginationContext = new PaginationContext(new ExpressionLimitValueSegment(0, 0, expression), null, Collections.emptyList());
        assertThrows(UnsupportedSQLOperationException.class, paginationContext::getActualOffset);
        assertThrows(UnsupportedSQLOperationException.class, paginationContext::getRevisedOffset);
    }
    
    private PaginationValueSegment getOffsetSegmentWithNumberLiteralPaginationValueSegment() {
        return new NumberLiteralLimitValueSegment(28, 30, 30L);
    }
    
    private PaginationValueSegment getRowCountSegmentWithNumberLiteralPaginationValueSegment() {
        return new NumberLiteralLimitValueSegment(32, 34, 20L);
    }
    
    @Test
    void assertGetOffsetParameterIndex() {
        assertThat(new PaginationContext(getOffsetSegment(), getRowCountSegment(), getParameters()).getOffsetParameterIndex().orElse(null), is(0));
    }
    
    @Test
    void assertGetRowCountParameterIndex() {
        assertThat(new PaginationContext(getOffsetSegment(), getRowCountSegment(), getParameters()).getRowCountParameterIndex().orElse(null), is(1));
    }
    
    private PaginationValueSegment getOffsetSegment() {
        return new ParameterMarkerLimitValueSegment(28, 30, 0);
    }
    
    private PaginationValueSegment getRowCountSegment() {
        return new ParameterMarkerLimitValueSegment(32, 34, 1);
    }
    
    private List<Object> getParameters() {
        return Arrays.asList(30, 20);
    }
    
    private List<Object> getByteArrayParameters() {
        return Arrays.asList("30".getBytes(StandardCharsets.UTF_8), "20".getBytes(StandardCharsets.UTF_8));
    }
    
    @Test
    void assertGetRevisedOffset() {
        assertThat(new PaginationContext(getOffsetSegment(), getRowCountSegment(), getParameters()).getRevisedOffset(), is(0L));
    }
    
    @Test
    void assertGetRevisedRowCount() {
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).projections(new ProjectionsSegment(0, 0)).build();
        ShardingSphereDatabase database = new ShardingSphereDatabase("foo_db", databaseType, mock(), mock(), Collections.emptyList(), new ConfigurationProperties(new Properties()));
        ShardingSphereMetaData metaData = new ShardingSphereMetaData(Collections.singleton(database), mock(), mock(), mock());
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, metaData, "foo_db", Collections.emptyList());
        assertThat(new PaginationContext(getOffsetSegment(), getRowCountSegment(), getParameters()).getRevisedRowCount(selectStatementContext), is(50L));
    }
    
    @Test
    void assertGetRevisedRowCountWithDifferentOrderDirection() {
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).projections(new ProjectionsSegment(0, 0))
                .groupBy(new GroupBySegment(0, 0, Collections.singletonList(new IndexOrderByItemSegment(0, 0, 1, OrderDirection.ASC, NullsOrderType.LAST))))
                .orderBy(new OrderBySegment(0, 0, Collections.singletonList(new IndexOrderByItemSegment(0, 0, 1, OrderDirection.DESC, NullsOrderType.LAST)))).build();
        ShardingSphereDatabase database = new ShardingSphereDatabase("foo_db", databaseType, mock(), mock(), Collections.emptyList(), new ConfigurationProperties(new Properties()));
        ShardingSphereMetaData metaData = new ShardingSphereMetaData(Collections.singleton(database), mock(), mock(), mock());
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, metaData, "foo_db", Collections.emptyList());
        assertThat(new PaginationContext(getOffsetSegment(), getRowCountSegment(), getParameters()).getRevisedRowCount(selectStatementContext), is(50L));
    }
    
    @Test
    void assertGetRevisedRowCountWithMax() {
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).projections(new ProjectionsSegment(0, 0))
                .groupBy(new GroupBySegment(0, 0, Collections.singletonList(new IndexOrderByItemSegment(0, 0, 1, OrderDirection.ASC, NullsOrderType.LAST))))
                .orderBy(new OrderBySegment(0, 0, Collections.singletonList(new IndexOrderByItemSegment(0, 0, 2, OrderDirection.DESC, NullsOrderType.LAST)))).build();
        ShardingSphereDatabase database = new ShardingSphereDatabase("foo_db", databaseType, mock(), mock(), Collections.emptyList(), new ConfigurationProperties(new Properties()));
        ShardingSphereMetaData metaData = new ShardingSphereMetaData(Collections.singleton(database), mock(), mock(), mock());
        SelectStatementContext selectStatementContext = new SelectStatementContext(selectStatement, metaData, "foo_db", Collections.emptyList());
        assertThat(new PaginationContext(getOffsetSegment(), getRowCountSegment(), getParameters()).getRevisedRowCount(selectStatementContext), is((long) Integer.MAX_VALUE));
    }
}
