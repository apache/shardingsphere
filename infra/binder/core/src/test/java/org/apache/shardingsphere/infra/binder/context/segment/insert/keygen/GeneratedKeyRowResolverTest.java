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

package org.apache.shardingsphere.infra.binder.context.segment.insert.keygen;

import org.apache.shardingsphere.infra.binder.context.segment.insert.values.InsertValueContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.InsertStatementContext;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.complex.CommonExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.LiteralExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.ParameterMarkerExpressionSegment;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GeneratedKeyRowResolverTest {
    
    @Test
    void assertResolveAutoIncrementRowsWithExplicitAndNullValues() {
        InsertStatementContext insertStatementContext = mockContext(Arrays.asList("id", "shadow_flag"),
                mockRow(5, 0), mockRow(null, 1), mockRow(null, 0));
        Optional<Set<Integer>> actual = GeneratedKeyRowResolver.resolveAutoIncrementRowIndexes(insertStatementContext);
        assertThat(actual, is(Optional.of(new LinkedHashSet<>(Arrays.asList(1, 2)))));
    }
    
    @Test
    void assertResolveAutoIncrementRowsWithOmittedGeneratedKeyColumn() {
        InsertStatementContext insertStatementContext = mockContext(Collections.singletonList("shadow_flag"), mockRow(0), mockRow(1));
        Optional<Set<Integer>> actual = GeneratedKeyRowResolver.resolveAutoIncrementRowIndexes(insertStatementContext);
        assertThat(actual, is(Optional.of(new LinkedHashSet<>(Arrays.asList(0, 1)))));
    }
    
    @Test
    void assertResolveAutoIncrementRowsWithDefaultAndParameterValues() {
        ParameterMarkerExpressionSegment parameterMarker = new ParameterMarkerExpressionSegment(0, 0, 0);
        InsertValueContext explicitParameterRow = mockRow(parameterMarker, new LiteralExpressionSegment(0, 0, 0));
        when(explicitParameterRow.getParameters()).thenReturn(Collections.singletonList(7));
        when(explicitParameterRow.getParameterMarkerExpressions()).thenReturn(Collections.singletonList(parameterMarker));
        ParameterMarkerExpressionSegment nullParameterMarker = new ParameterMarkerExpressionSegment(0, 0, 1);
        InsertValueContext nullParameterRow = mockRow(nullParameterMarker, new LiteralExpressionSegment(0, 0, 1));
        when(nullParameterRow.getParameters()).thenReturn(Arrays.asList((Object) null));
        when(nullParameterRow.getParameterMarkerExpressions()).thenReturn(Collections.singletonList(nullParameterMarker));
        InsertValueContext defaultRow = mockRow(new CommonExpressionSegment(0, 0, "DEFAULT", Collections.emptyList()), new LiteralExpressionSegment(0, 0, 0));
        InsertStatementContext insertStatementContext = mockContext(Arrays.asList("id", "shadow_flag"), explicitParameterRow, nullParameterRow, defaultRow);
        Optional<Set<Integer>> actual = GeneratedKeyRowResolver.resolveAutoIncrementRowIndexes(insertStatementContext);
        assertThat(actual, is(Optional.of(new LinkedHashSet<>(Arrays.asList(1, 2)))));
    }
    
    @Test
    void assertResolveAutoIncrementRowsWithUnboundParameter() {
        ParameterMarkerExpressionSegment parameterMarker = new ParameterMarkerExpressionSegment(0, 0, 0);
        InsertValueContext parameterRow = mockRow(parameterMarker, new LiteralExpressionSegment(0, 0, 0));
        when(parameterRow.getParameters()).thenReturn(Collections.emptyList());
        when(parameterRow.getParameterMarkerExpressions()).thenReturn(Collections.singletonList(parameterMarker));
        InsertStatementContext insertStatementContext = mockContext(Arrays.asList("id", "shadow_flag"), parameterRow);
        assertThat(GeneratedKeyRowResolver.resolveAutoIncrementRowIndexes(insertStatementContext), is(Optional.empty()));
    }
    
    @Test
    void assertResolveAutoIncrementRowsWithPreGeneratedValues() {
        InsertStatementContext insertStatementContext = mock(InsertStatementContext.class);
        GeneratedKeyContext generatedKeyContext = new GeneratedKeyContext("id", true);
        generatedKeyContext.getGeneratedValues().addAll(Arrays.asList(10L, 11L));
        when(insertStatementContext.getGeneratedKeyContext()).thenReturn(Optional.of(generatedKeyContext));
        when(insertStatementContext.getColumnNames()).thenReturn(Collections.singletonList("shadow_flag"));
        InsertValueContext firstRow = mockRow(0);
        InsertValueContext secondRow = mockRow(0);
        when(insertStatementContext.getInsertValueContexts()).thenReturn(Arrays.asList(firstRow, secondRow));
        assertThat(GeneratedKeyRowResolver.resolveAutoIncrementRowIndexes(insertStatementContext), is(Optional.of(Collections.emptySet())));
    }
    
    @Test
    void assertResolveAutoIncrementRowsWithoutGeneratedKeyColumn() {
        InsertStatementContext insertStatementContext = mock(InsertStatementContext.class);
        when(insertStatementContext.getGeneratedKeyContext()).thenReturn(Optional.empty());
        Optional<Set<Integer>> actual = GeneratedKeyRowResolver.resolveAutoIncrementRowIndexes(insertStatementContext);
        assertThat(actual, is(Optional.of(Collections.emptySet())));
    }
    
    @Test
    void assertResolveAutoIncrementRowsWithAmbiguousExpression() {
        InsertStatementContext insertStatementContext = mockContext(Arrays.asList("id", "shadow_flag"),
                mockRow(new CommonExpressionSegment(0, 0, "id + 1", Collections.emptyList()), new LiteralExpressionSegment(0, 0, 0)));
        assertThat(GeneratedKeyRowResolver.resolveAutoIncrementRowIndexes(insertStatementContext), is(Optional.empty()));
    }
    
    @Test
    void assertResolveAutoIncrementRowsWithExplicitZero() {
        InsertStatementContext insertStatementContext = mockContext(Arrays.asList("id", "shadow_flag"), mockRow(0, 0));
        assertThat(GeneratedKeyRowResolver.resolveAutoIncrementRowIndexes(insertStatementContext), is(Optional.empty()));
    }
    
    @Test
    void assertResolveAutoIncrementRowsWithStringZero() {
        InsertStatementContext insertStatementContext = mockContext(Arrays.asList("id", "shadow_flag"), mockRow("0", 0));
        assertThat(GeneratedKeyRowResolver.resolveAutoIncrementRowIndexes(insertStatementContext), is(Optional.empty()));
    }
    
    private InsertStatementContext mockContext(final List<String> columnNames, final InsertValueContext... rows) {
        InsertStatementContext result = mock(InsertStatementContext.class);
        when(result.getGeneratedKeyContext()).thenReturn(Optional.of(new GeneratedKeyContext("id", false)));
        when(result.getColumnNames()).thenReturn(columnNames);
        when(result.getInsertValueContexts()).thenReturn(Arrays.asList(rows));
        return result;
    }
    
    private InsertValueContext mockRow(final Object... values) {
        InsertValueContext result = mock(InsertValueContext.class);
        List<ExpressionSegment> expressions = new ArrayList<>(values.length);
        for (Object each : values) {
            expressions.add(each instanceof ExpressionSegment ? (ExpressionSegment) each : new LiteralExpressionSegment(0, 0, each));
        }
        when(result.getValueExpressions()).thenReturn(expressions);
        return result;
    }
}
