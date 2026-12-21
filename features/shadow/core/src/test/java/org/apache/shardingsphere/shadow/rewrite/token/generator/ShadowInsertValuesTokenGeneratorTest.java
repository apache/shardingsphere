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

package org.apache.shardingsphere.shadow.rewrite.token.generator;

import org.apache.shardingsphere.infra.binder.context.segment.insert.values.InsertValueContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.InsertStatementContext;
import org.apache.shardingsphere.infra.route.context.RouteContext;
import org.apache.shardingsphere.infra.route.context.RouteMapper;
import org.apache.shardingsphere.infra.route.context.RouteUnit;
import org.apache.shardingsphere.shadow.rewrite.token.pojo.ShadowInsertValuesToken;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.assignment.InsertValuesSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.complex.CommonTableExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.LiteralExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.WithSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.DMLStatement;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ShadowInsertValuesTokenGeneratorTest {
    
    @Test
    void assertGenerateSQLToken() {
        InsertStatementContext sqlStatementContext = mock(InsertStatementContext.class, RETURNS_DEEP_STUBS);
        List<InsertValueContext> insertValueContexts = Arrays.asList(createInsertValueContext(1, "foo"), createInsertValueContext(2, "bar"));
        when(sqlStatementContext.getInsertValueContexts()).thenReturn(insertValueContexts);
        when(sqlStatementContext.getSqlStatement().getValues()).thenReturn(Collections.singletonList(new InsertValuesSegment(10, 30, Collections.emptyList())));
        RouteUnit firstRouteUnit = new RouteUnit(new RouteMapper("logic_ds", "ds_0"), Collections.emptyList());
        RouteUnit secondRouteUnit = new RouteUnit(new RouteMapper("logic_ds", "ds_1"), Collections.emptyList());
        RouteContext routeContext = new RouteContext();
        routeContext.getRouteUnitInsertValueIndexes().put(firstRouteUnit, Collections.singletonList(0));
        routeContext.getRouteUnitInsertValueIndexes().put(secondRouteUnit, Collections.singletonList(1));
        ShadowInsertValuesTokenGenerator generator = new ShadowInsertValuesTokenGenerator(routeContext, "");
        assertTrue(generator.isGenerateSQLToken(sqlStatementContext));
        ShadowInsertValuesToken actual = (ShadowInsertValuesToken) generator.generateSQLToken(sqlStatementContext);
        assertThat(actual.toString(firstRouteUnit), is("(1, 'foo')"));
        assertThat(actual.toString(secondRouteUnit), is("(2, 'bar')"));
        assertThat(actual.toString(), is("(1, 'foo'), (2, 'bar')"));
    }
    
    @Test
    void assertGenerateSQLTokenWithOriginalLiteralText() {
        String sql = "INSERT INTO foo_tbl VALUES (E'line\\nbreak', 'O''Reilly')";
        String firstLiteral = "E'line\\nbreak'";
        int firstStart = sql.indexOf(firstLiteral);
        int secondStart = sql.indexOf("'O''Reilly'");
        InsertValueContext insertValueContext = mock(InsertValueContext.class);
        when(insertValueContext.getValueExpressions()).thenReturn(Arrays.asList(
                new LiteralExpressionSegment(firstStart, firstStart + firstLiteral.length() - 1, "line\nbreak"),
                new LiteralExpressionSegment(secondStart, secondStart + "'O''Reilly'".length() - 1, "O'Reilly")));
        InsertStatementContext sqlStatementContext = mock(InsertStatementContext.class, RETURNS_DEEP_STUBS);
        when(sqlStatementContext.getInsertValueContexts()).thenReturn(Collections.singletonList(insertValueContext));
        when(sqlStatementContext.getSqlStatement().getValues()).thenReturn(Collections.singletonList(new InsertValuesSegment(10, 30, Collections.emptyList())));
        RouteUnit routeUnit = new RouteUnit(new RouteMapper("logic_ds", "ds_0"), Collections.emptyList());
        RouteContext routeContext = new RouteContext();
        routeContext.getRouteUnitInsertValueIndexes().put(routeUnit, Collections.singletonList(0));
        ShadowInsertValuesTokenGenerator generator = new ShadowInsertValuesTokenGenerator(routeContext, sql);
        ShadowInsertValuesToken actual = (ShadowInsertValuesToken) generator.generateSQLToken(sqlStatementContext);
        assertThat(actual.toString(routeUnit), is("(E'line\\nbreak', 'O''Reilly')"));
    }
    
    @Test
    void assertNotGenerateSQLTokenWithDataModifyingWith() {
        InsertStatementContext sqlStatementContext = mock(InsertStatementContext.class, RETURNS_DEEP_STUBS);
        when(sqlStatementContext.getInsertValueContexts()).thenReturn(Collections.singletonList(mock(InsertValueContext.class)));
        CommonTableExpressionSegment commonTableExpression = mock(CommonTableExpressionSegment.class);
        when(commonTableExpression.getDataModification()).thenReturn(mock(DMLStatement.class));
        when(sqlStatementContext.getSqlStatement().getWith()).thenReturn(Optional.of(new WithSegment(0, 0, Collections.singletonList(commonTableExpression), false)));
        ShadowInsertValuesTokenGenerator generator = new ShadowInsertValuesTokenGenerator(new RouteContext(), "");
        assertFalse(generator.isGenerateSQLToken(sqlStatementContext));
    }
    
    private InsertValueContext createInsertValueContext(final Object orderId, final String cipher) {
        InsertValueContext result = mock(InsertValueContext.class);
        when(result.getValueExpressions()).thenReturn(Arrays.asList(new LiteralExpressionSegment(0, 0, orderId), new LiteralExpressionSegment(0, 0, cipher)));
        return result;
    }
}
