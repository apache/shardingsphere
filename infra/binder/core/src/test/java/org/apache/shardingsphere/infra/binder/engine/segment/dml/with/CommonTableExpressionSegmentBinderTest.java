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

package org.apache.shardingsphere.infra.binder.engine.segment.dml.with;

import com.cedarsoftware.util.CaseInsensitiveMap.CaseInsensitiveString;
import com.google.common.collect.LinkedHashMultimap;
import com.google.common.collect.Multimap;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.CommonTableExpressionDataModificationBinder;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context.TableSegmentBinderContext;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.type.SubqueryTableSegmentBinder;
import org.apache.shardingsphere.infra.binder.engine.segment.util.SubqueryTableBindUtils;
import org.apache.shardingsphere.infra.binder.engine.statement.SQLStatementBinderContext;
import org.apache.shardingsphere.infra.binder.engine.statement.dml.SelectStatementBinder;
import org.apache.shardingsphere.infra.exception.generic.UnsupportedSQLOperationException;
import org.apache.shardingsphere.infra.hint.HintValueContext;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.sql.parser.statement.core.enums.CombineType;
import org.apache.shardingsphere.sql.parser.statement.core.enums.TableSourceType;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.combine.CombineSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.complex.CommonTableExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.subquery.SubquerySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ColumnProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionsSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.AliasSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.WithSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SubqueryTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.DMLStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.DeleteStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.InsertStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.MergeStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.UpdateStatement;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.apache.shardingsphere.test.infra.framework.extension.mock.AutoMockExtension;
import org.apache.shardingsphere.test.infra.framework.extension.mock.StaticMockSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedConstruction;

import java.util.Collection;
import java.util.Collections;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

@ExtendWith(AutoMockExtension.class)
@StaticMockSettings({SubqueryTableSegmentBinder.class, SubqueryTableBindUtils.class, CommonTableExpressionDataModificationBinder.class})
class CommonTableExpressionSegmentBinderTest {
    
    @Test
    void assertBindUnsupportedDataModification() {
        DMLStatement body = MergeStatement.builder().build();
        CommonTableExpressionSegment segment = new CommonTableExpressionSegment(0, 50, new AliasSegment(5, 11, new IdentifierValue("foo_cte")), null, body);
        SQLStatementBinderContext binderContext = new SQLStatementBinderContext(mock(ShardingSphereMetaData.class), "foo_db", new HintValueContext(), body);
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts = LinkedHashMultimap.create();
        UnsupportedSQLOperationException actual = assertThrows(UnsupportedSQLOperationException.class,
                () -> CommonTableExpressionSegmentBinder.bind(segment, binderContext, tableBinderContexts, true));
        assertThat(actual.getMessage(), is("Unsupported SQL operation: Data-modifying common table expressions."));
        assertTrue(binderContext.getCommonTableExpressionsSegmentsUniqueAliases().isEmpty());
        assertTrue(binderContext.getExternalTableBinderContexts().isEmpty());
        assertTrue(tableBinderContexts.isEmpty());
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("getSupportedDataModificationArguments")
    void assertBindSupportedDataModification(final String name, final DMLStatement body) {
        CommonTableExpressionSegment segment = new CommonTableExpressionSegment(0, 50, new AliasSegment(5, 11, new IdentifierValue("foo_cte")), null, body);
        SQLStatementBinderContext context = new SQLStatementBinderContext(mock(ShardingSphereMetaData.class), "foo_db", new HintValueContext(), body);
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> tables = LinkedHashMultimap.create();
        CommonTableExpressionSegment bound = new CommonTableExpressionSegment(0, 50, segment.getAliasSegment().get(), null, body);
        when(CommonTableExpressionDataModificationBinder.bind(segment, context, tables)).thenReturn(bound);
        assertThat(CommonTableExpressionSegmentBinder.bind(segment, context, tables, false), sameInstance(bound));
        assertTrue(context.getCommonTableExpressionsSegmentsUniqueAliases().contains("foo_cte"));
    }
    
    private static Stream<Arguments> getSupportedDataModificationArguments() {
        DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "FIXTURE");
        return Stream.of(
                Arguments.of("INSERT", InsertStatement.builder().databaseType(databaseType).build()),
                Arguments.of("UPDATE", UpdateStatement.builder().databaseType(databaseType).build()),
                Arguments.of("DELETE", DeleteStatement.builder().databaseType(databaseType).build()));
    }
    
    @Test
    void assertBindSelect() {
        ProjectionSegment projection = new ColumnProjectionSegment(new ColumnSegment(27, 36, new IdentifierValue("foo_column")));
        ProjectionsSegment projections = new ProjectionsSegment(20, 36);
        projections.getProjections().add(projection);
        DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "FIXTURE");
        SelectStatement select = SelectStatement.builder().databaseType(databaseType).projections(projections).build();
        AliasSegment alias = new AliasSegment(5, 11, new IdentifierValue("foo_cte"));
        SelectStatement boundSelect = SelectStatement.builder().databaseType(databaseType).projections(projections).build();
        SubquerySegment boundSubquery = new SubquerySegment(20, 36, boundSelect, "SELECT foo_column");
        SubqueryTableSegment boundTable = new SubqueryTableSegment(0, 50, boundSubquery);
        boundTable.setAlias(alias);
        SQLStatementBinderContext binderContext = new SQLStatementBinderContext(mock(ShardingSphereMetaData.class), "foo_db", new HintValueContext(), select);
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts = LinkedHashMultimap.create();
        when(SubqueryTableSegmentBinder.bind(any(), eq(binderContext), any(), eq(tableBinderContexts), eq(true))).thenReturn(boundTable);
        when(SubqueryTableBindUtils.createSubqueryProjections(projections.getProjections(), new IdentifierValue(""), databaseType, TableSourceType.TEMPORARY_TABLE))
                .thenReturn(Collections.singleton(projection));
        CommonTableExpressionSegment segment = new CommonTableExpressionSegment(0, 50, alias, new SubquerySegment(20, 36, select, "SELECT foo_column"), null);
        CommonTableExpressionSegment actual = CommonTableExpressionSegmentBinder.bind(segment, binderContext, tableBinderContexts, false);
        assertThat(actual.getStartIndex(), is(0));
        assertThat(actual.getStopIndex(), is(50));
        assertThat(actual.getAliasSegment().orElse(null), sameInstance(alias));
        assertThat(actual.getSubquery(), sameInstance(boundSubquery));
        assertNull(actual.getDataModification());
        assertThat(binderContext.getCommonTableExpressionsSegmentsUniqueAliases(), contains("foo_cte"));
        Collection<TableSegmentBinderContext> actualContexts = binderContext.getExternalTableBinderContexts().get(CaseInsensitiveString.of("foo_cte"));
        assertThat(actualContexts.size(), is(1));
        TableSegmentBinderContext actualTableBinderContext = actualContexts.iterator().next();
        assertThat(actualTableBinderContext.getTableSourceType(), is(TableSourceType.TEMPORARY_TABLE));
        assertThat(actualTableBinderContext.getProjectionSegments(), contains(projection));
    }
    
    @Test
    void assertPostgreSQLCTEShadowsEnclosingName() {
        DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "PostgreSQL");
        ProjectionSegment localProjection = new ColumnProjectionSegment(new ColumnSegment(27, 36, new IdentifierValue("local_column")));
        ProjectionsSegment projections = new ProjectionsSegment(20, 36);
        projections.getProjections().add(localProjection);
        SelectStatement select = SelectStatement.builder().databaseType(databaseType).projections(projections).build();
        AliasSegment alias = new AliasSegment(5, 11, new IdentifierValue("foo_cte"));
        SubquerySegment subquery = new SubquerySegment(20, 36, select, "SELECT local_column");
        SubqueryTableSegment boundTable = new SubqueryTableSegment(0, 50, subquery);
        boundTable.setAlias(alias);
        SQLStatementBinderContext binderContext = new SQLStatementBinderContext(mock(ShardingSphereMetaData.class), "foo_db", new HintValueContext(), select);
        CaseInsensitiveString aliasKey = CaseInsensitiveString.of("foo_cte");
        binderContext.getExternalTableBinderContexts().put(aliasKey, mock(TableSegmentBinderContext.class));
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts = LinkedHashMultimap.create();
        when(SubqueryTableSegmentBinder.bind(any(), eq(binderContext), any(), eq(tableBinderContexts), eq(true))).thenReturn(boundTable);
        when(SubqueryTableBindUtils.createSubqueryProjections(projections.getProjections(), new IdentifierValue(""), databaseType, TableSourceType.TEMPORARY_TABLE))
                .thenReturn(Collections.singleton(localProjection));
        CommonTableExpressionSegmentBinder.bind(new CommonTableExpressionSegment(0, 50, alias, subquery, null), binderContext, tableBinderContexts, false);
        Collection<TableSegmentBinderContext> actual = binderContext.getExternalTableBinderContexts().get(aliasKey);
        assertThat(actual.size(), is(1));
        assertThat(actual.iterator().next().getProjectionSegments(), contains(localProjection));
        assertTrue(binderContext.getCommonTableExpressionsSegmentsUniqueAliases().isEmpty());
    }
    
    @Test
    void assertPostgreSQLDataModifyingCTEShadowsEnclosingName() {
        DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "PostgreSQL");
        InsertStatement insert = InsertStatement.builder().databaseType(databaseType).build();
        AliasSegment alias = new AliasSegment(5, 11, new IdentifierValue("foo_cte"));
        CommonTableExpressionSegment segment = new CommonTableExpressionSegment(0, 50, alias, null, insert);
        SQLStatementBinderContext binderContext = new SQLStatementBinderContext(mock(ShardingSphereMetaData.class), "foo_db", new HintValueContext(), insert);
        CaseInsensitiveString aliasKey = CaseInsensitiveString.of("foo_cte");
        binderContext.getExternalTableBinderContexts().put(aliasKey, mock(TableSegmentBinderContext.class));
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts = LinkedHashMultimap.create();
        TableSegmentBinderContext localContext = mock(TableSegmentBinderContext.class);
        when(CommonTableExpressionDataModificationBinder.bind(segment, binderContext, tableBinderContexts)).thenAnswer(invocation -> {
            tableBinderContexts.put(aliasKey, localContext);
            binderContext.getExternalTableBinderContexts().put(aliasKey, localContext);
            return segment;
        });
        CommonTableExpressionSegmentBinder.bind(segment, binderContext, tableBinderContexts, false);
        assertThat(binderContext.getExternalTableBinderContexts().get(aliasKey), contains(localContext));
    }
    
    @Test
    void assertPostgreSQLRecursiveSetAnchorBindsLocalWithInIsolation() {
        DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "PostgreSQL");
        ProjectionSegment localProjection = new ColumnProjectionSegment(new ColumnSegment(27, 36, new IdentifierValue("inner_col")));
        ProjectionsSegment projections = new ProjectionsSegment(20, 36);
        projections.getProjections().add(localProjection);
        SelectStatement anchor = SelectStatement.builder().databaseType(databaseType).projections(projections).build();
        SubquerySegment anchorSubquery = new SubquerySegment(20, 36, anchor, "SELECT inner_col");
        AliasSegment localAlias = new AliasSegment(5, 11, new IdentifierValue("shared"));
        CommonTableExpressionSegment localCTE = new CommonTableExpressionSegment(5, 36, localAlias, anchorSubquery, null);
        WithSegment with = new WithSegment(0, 36, Collections.singletonList(localCTE), false);
        CombineSegment combine = new CombineSegment(38, 83, anchorSubquery, CombineType.UNION_ALL, anchorSubquery);
        SelectStatement select = SelectStatement.builder().databaseType(databaseType).with(with).combine(combine).build();
        AliasSegment recursiveAlias = new AliasSegment(5, 11, new IdentifierValue("wrapper"));
        SubquerySegment subquery = new SubquerySegment(20, 103, select, "WITH shared AS (SELECT inner_col) SELECT inner_col UNION ALL SELECT inner_col");
        SubqueryTableSegment boundTable = new SubqueryTableSegment(0, 103, subquery);
        boundTable.setAlias(recursiveAlias);
        SubqueryTableSegment boundLocalTable = new SubqueryTableSegment(5, 36, anchorSubquery);
        boundLocalTable.setAlias(localAlias);
        SQLStatementBinderContext binderContext = new SQLStatementBinderContext(mock(ShardingSphereMetaData.class), "foo_db", new HintValueContext(), select);
        CaseInsensitiveString enclosingAlias = CaseInsensitiveString.of("shared");
        TableSegmentBinderContext enclosingContext = mock(TableSegmentBinderContext.class);
        binderContext.getExternalTableBinderContexts().put(enclosingAlias, enclosingContext);
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts = LinkedHashMultimap.create();
        when(SubqueryTableSegmentBinder.bind(any(), any(SQLStatementBinderContext.class), any(), any(), eq(true))).thenReturn(boundLocalTable);
        when(SubqueryTableSegmentBinder.bind(any(), eq(binderContext), any(), eq(tableBinderContexts), eq(true))).thenReturn(boundTable);
        when(SubqueryTableBindUtils.createSubqueryProjections(projections.getProjections(), new IdentifierValue(""), databaseType, TableSourceType.TEMPORARY_TABLE))
                .thenReturn(Collections.singleton(localProjection));
        try (
                MockedConstruction<SelectStatementBinder> ignored =
                        mockConstruction(SelectStatementBinder.class, (mock, context) -> when(mock.bind(eq(anchor), any(SQLStatementBinderContext.class))).thenAnswer(invocation -> {
                            SQLStatementBinderContext anchorContext = invocation.getArgument(1);
                            TableSegmentBinderContext localContext = anchorContext.getExternalTableBinderContexts().get(enclosingAlias).iterator().next();
                            assertThat(localContext.getProjectionSegments(), contains(localProjection));
                            return anchor;
                        }))) {
            CommonTableExpressionSegmentBinder.bind(new CommonTableExpressionSegment(0, 103, recursiveAlias, subquery, null), binderContext, tableBinderContexts, true);
        }
        assertThat(binderContext.getExternalTableBinderContexts().get(enclosingAlias), contains(enclosingContext));
    }
}
