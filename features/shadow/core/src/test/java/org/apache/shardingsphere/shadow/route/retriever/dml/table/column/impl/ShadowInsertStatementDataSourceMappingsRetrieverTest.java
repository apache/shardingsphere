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

package org.apache.shardingsphere.shadow.route.retriever.dml.table.column.impl;

import org.apache.shardingsphere.infra.binder.context.segment.insert.values.InsertValueContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.InsertStatementContext;
import org.apache.shardingsphere.infra.parameter.NationalCharacterString;
import org.apache.shardingsphere.shadow.condition.ShadowColumnCondition;
import org.apache.shardingsphere.shadow.exception.syntax.UnsupportedShadowInsertValueException;
import org.apache.shardingsphere.shadow.rule.ShadowRule;
import org.apache.shardingsphere.shadow.spi.ShadowOperationType;
import org.apache.shardingsphere.shadow.spi.column.ColumnShadowAlgorithm;
import org.apache.shardingsphere.shadow.spi.column.PreciseColumnShadowValue;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;

import static org.apache.shardingsphere.test.infra.framework.matcher.ShardingSphereAssertionMatchers.deepEqual;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ShadowInsertStatementDataSourceMappingsRetrieverTest {
    
    @Test
    void assertRetrieve() {
        InsertStatementContext sqlStatementContext = mock(InsertStatementContext.class, RETURNS_DEEP_STUBS);
        when(sqlStatementContext.getInsertColumnNames()).thenReturn(Arrays.asList("foo_col", "bar_col"));
        InsertValueContext insertValueContext = mock(InsertValueContext.class);
        when(insertValueContext.getLiteralValue(0)).thenReturn(Optional.of("foo"));
        when(sqlStatementContext.getInsertValueContexts()).thenReturn(Collections.singletonList(insertValueContext));
        when(sqlStatementContext.getTablesContext().getTableNames()).thenReturn(Collections.singleton("foo_tbl"));
        ShadowInsertStatementDataSourceMappingsRetriever retriever = new ShadowInsertStatementDataSourceMappingsRetriever(sqlStatementContext);
        Collection<ShadowColumnCondition> actual = retriever.getShadowColumnConditions("foo_col");
        Collection<ShadowColumnCondition> expected = Collections.singletonList(new ShadowColumnCondition("foo_tbl", "foo_col", Collections.singletonList("foo")));
        assertThat(actual, deepEqual(expected));
    }
    
    @Test
    void assertRetrieveWithInsertSelect() {
        InsertStatementContext sqlStatementContext = mock(InsertStatementContext.class, RETURNS_DEEP_STUBS);
        when(sqlStatementContext.getInsertColumnNames()).thenReturn(Arrays.asList("foo_col", "bar_col"));
        when(sqlStatementContext.getInsertValueContexts()).thenReturn(Collections.emptyList());
        ShadowInsertStatementDataSourceMappingsRetriever retriever = new ShadowInsertStatementDataSourceMappingsRetriever(sqlStatementContext);
        Collection<ShadowColumnCondition> actual = retriever.getShadowColumnConditions("foo_col");
        Collection<ShadowColumnCondition> expected = Collections.emptyList();
        assertThat(actual, is(expected));
    }
    
    @SuppressWarnings("unchecked")
    @Test
    void assertRetrieveWithNationalCharacterStringLiteralShadowValue() {
        InsertStatementContext sqlStatementContext = mock(InsertStatementContext.class, RETURNS_DEEP_STUBS);
        when(sqlStatementContext.getInsertColumnNames()).thenReturn(Arrays.asList("foo_col", "bar_col"));
        InsertValueContext insertValueContext = mock(InsertValueContext.class);
        when(insertValueContext.getLiteralValue(0)).thenReturn(Optional.of(new NationalCharacterString("foo")));
        when(sqlStatementContext.getInsertValueContexts()).thenReturn(Collections.singletonList(insertValueContext));
        when(sqlStatementContext.getTablesContext().getTableNames()).thenReturn(Collections.singleton("foo_tbl"));
        ShadowRule rule = mock(ShadowRule.class);
        when(rule.getShadowColumnNames(ShadowOperationType.INSERT, "foo_tbl")).thenReturn(Collections.singleton("foo_col"));
        ColumnShadowAlgorithm<Comparable<?>> columnShadowAlgorithm = mock(ColumnShadowAlgorithm.class);
        when(rule.getColumnShadowAlgorithms(ShadowOperationType.INSERT, "foo_tbl", "foo_col")).thenReturn(Collections.singletonList(columnShadowAlgorithm));
        when(columnShadowAlgorithm.isShadow(any())).thenReturn(true);
        when(rule.getShadowDataSourceMappings("foo_tbl")).thenReturn(Collections.singletonMap("prod_ds", "shadow_ds"));
        Map<String, String> actual = new ShadowInsertStatementDataSourceMappingsRetriever(sqlStatementContext).retrieve(rule, Collections.singletonList("foo_tbl"));
        assertThat(actual, is(Collections.singletonMap("prod_ds", "shadow_ds")));
        ArgumentCaptor<PreciseColumnShadowValue<Comparable<?>>> shadowValueCaptor = ArgumentCaptor.forClass(PreciseColumnShadowValue.class);
        verify(columnShadowAlgorithm).isShadow(shadowValueCaptor.capture());
        assertThat(shadowValueCaptor.getValue().getValue(), is((Object) "foo"));
    }
    
    @SuppressWarnings("unchecked")
    @Test
    void assertRetrieveWithNullNationalCharacterStringLiteralShadowValue() {
        InsertStatementContext sqlStatementContext = mock(InsertStatementContext.class, RETURNS_DEEP_STUBS);
        when(sqlStatementContext.getInsertColumnNames()).thenReturn(Arrays.asList("foo_col", "bar_col"));
        InsertValueContext insertValueContext = mock(InsertValueContext.class);
        when(insertValueContext.getLiteralValue(0)).thenReturn(Optional.of(new NationalCharacterString(null)));
        when(sqlStatementContext.getInsertValueContexts()).thenReturn(Collections.singletonList(insertValueContext));
        ShadowRule rule = mock(ShadowRule.class);
        when(rule.getShadowColumnNames(ShadowOperationType.INSERT, "foo_tbl")).thenReturn(Collections.singleton("foo_col"));
        when(rule.getColumnShadowAlgorithms(ShadowOperationType.INSERT, "foo_tbl", "foo_col")).thenReturn(Collections.singletonList(mock(ColumnShadowAlgorithm.class)));
        ShadowInsertStatementDataSourceMappingsRetriever retriever = new ShadowInsertStatementDataSourceMappingsRetriever(sqlStatementContext);
        assertThrows(UnsupportedShadowInsertValueException.class, () -> retriever.retrieve(rule, Collections.singletonList("foo_tbl")));
    }
    
    @Test
    void assertRetrieveWithoutLiteralShadowValue() {
        InsertStatementContext sqlStatementContext = mock(InsertStatementContext.class, RETURNS_DEEP_STUBS);
        when(sqlStatementContext.getInsertColumnNames()).thenReturn(Arrays.asList("foo_col", "bar_col"));
        InsertValueContext insertValueContext = mock(InsertValueContext.class);
        when(insertValueContext.getLiteralValue(0)).thenReturn(Optional.empty());
        when(sqlStatementContext.getInsertValueContexts()).thenReturn(Collections.singletonList(insertValueContext));
        ShadowInsertStatementDataSourceMappingsRetriever retriever = new ShadowInsertStatementDataSourceMappingsRetriever(sqlStatementContext);
        assertThrows(UnsupportedShadowInsertValueException.class, () -> retriever.getShadowColumnConditions("foo_col"));
    }
    
    @Test
    void assertRetrieveWithNotComparableLiteralShadowValue() {
        InsertStatementContext sqlStatementContext = mock(InsertStatementContext.class, RETURNS_DEEP_STUBS);
        when(sqlStatementContext.getInsertColumnNames()).thenReturn(Arrays.asList("foo_col", "bar_col"));
        InsertValueContext insertValueContext = mock(InsertValueContext.class);
        when(insertValueContext.getLiteralValue(0)).thenReturn(Optional.of(new Object()));
        when(sqlStatementContext.getInsertValueContexts()).thenReturn(Collections.singletonList(insertValueContext));
        ShadowInsertStatementDataSourceMappingsRetriever retriever = new ShadowInsertStatementDataSourceMappingsRetriever(sqlStatementContext);
        assertThrows(UnsupportedShadowInsertValueException.class, () -> retriever.getShadowColumnConditions("foo_col"));
    }
}
