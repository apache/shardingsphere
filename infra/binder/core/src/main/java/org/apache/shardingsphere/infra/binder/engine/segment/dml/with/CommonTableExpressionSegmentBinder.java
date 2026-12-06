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
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.shardingsphere.database.connector.core.type.DatabaseTypeRegistry;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.binder.engine.segment.SegmentType;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.CommonTableExpressionDataModificationBinder;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.expression.type.ColumnSegmentBinder;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context.TableSegmentBinderContext;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context.type.SimpleTableSegmentBinderContext;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.type.SubqueryTableSegmentBinder;
import org.apache.shardingsphere.infra.binder.engine.segment.util.SubqueryTableBindUtils;
import org.apache.shardingsphere.infra.binder.engine.statement.SQLStatementBinderContext;
import org.apache.shardingsphere.infra.binder.engine.statement.dml.SelectStatementBinder;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.apache.shardingsphere.infra.exception.generic.UnsupportedSQLOperationException;
import org.apache.shardingsphere.infra.exception.kernel.syntax.DifferenceInColumnCountOfSelectListAndColumnNameListException;
import org.apache.shardingsphere.infra.exception.kernel.syntax.DuplicateCommonTableExpressionAliasException;
import org.apache.shardingsphere.sql.parser.statement.core.enums.TableSourceType;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.complex.CommonTableExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.subquery.SubquerySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ColumnProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionsSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SubqueryTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.DeleteStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.InsertStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.UpdateStatement;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Common table expression segment binder.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class CommonTableExpressionSegmentBinder {
    
    /**
     * Bind common table expression segment.
     *
     * @param segment common table expression segment
     * @param binderContext SQL statement binder context
     * @param tableBinderContexts table binder contexts
     * @param recursive recursive
     * @return bound common table expression segment
     */
    public static CommonTableExpressionSegment bind(final CommonTableExpressionSegment segment, final SQLStatementBinderContext binderContext,
                                                    final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts, final boolean recursive) {
        ShardingSpherePreconditions.checkState(null == segment.getDataModification() || segment.getDataModification() instanceof InsertStatement
                || segment.getDataModification() instanceof UpdateStatement || segment.getDataModification() instanceof DeleteStatement,
                () -> new UnsupportedSQLOperationException("Data-modifying common table expressions"));
        boolean cteNameShadowingSupported = isCTENameShadowingSupported(binderContext);
        if (!cteNameShadowingSupported && segment.getAliasName().isPresent()) {
            ShardingSpherePreconditions.checkState(!binderContext.getCommonTableExpressionsSegmentsUniqueAliases().contains(segment.getAliasName().get()),
                    () -> new DuplicateCommonTableExpressionAliasException(segment.getAliasName().get()));
            binderContext.getCommonTableExpressionsSegmentsUniqueAliases().add(segment.getAliasName().get());
        }
        if (null != segment.getDataModification()) {
            CommonTableExpressionSegment result = CommonTableExpressionDataModificationBinder.bind(segment, binderContext, tableBinderContexts);
            if (cteNameShadowingSupported && segment.getAliasName().isPresent()) {
                CaseInsensitiveString alias = CaseInsensitiveString.of(segment.getAliasName().get());
                binderContext.getExternalTableBinderContexts().replaceValues(alias, tableBinderContexts.get(alias));
            }
            return result;
        }
        if (recursive && segment.getAliasName().isPresent()) {
            SimpleTableSegmentBinderContext recursiveTableBinderContext =
                    new SimpleTableSegmentBinderContext(createRecursiveWithProjections(segment, binderContext), TableSourceType.TEMPORARY_TABLE);
            tableBinderContexts.put(CaseInsensitiveString.of(segment.getAliasName().get()), recursiveTableBinderContext);
            if (cteNameShadowingSupported) {
                binderContext.getExternalTableBinderContexts().removeAll(CaseInsensitiveString.of(segment.getAliasName().get()));
            }
            binderContext.getExternalTableBinderContexts().put(CaseInsensitiveString.of(segment.getAliasName().get()), recursiveTableBinderContext);
        }
        SubqueryTableSegment subqueryTableSegment = new SubqueryTableSegment(segment.getStartIndex(), segment.getStopIndex(), segment.getSubquery());
        segment.getAliasSegment().ifPresent(subqueryTableSegment::setAlias);
        SubqueryTableSegment boundSubquerySegment =
                SubqueryTableSegmentBinder.bind(subqueryTableSegment, binderContext, LinkedHashMultimap.create(), tableBinderContexts, true);
        CommonTableExpressionSegment result = new CommonTableExpressionSegment(segment.getStartIndex(), segment.getStopIndex(), boundSubquerySegment.getAliasSegment().orElse(null),
                boundSubquerySegment.getSubquery(), null);
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> currentTableBinderContexts =
                createCurrentTableBinderContexts(segment.getColumns(), binderContext, boundSubquerySegment.getSubquery());
        segment.getColumns().forEach(each -> result.getColumns().add(ColumnSegmentBinder.bind(each,
                SegmentType.DEFINITION_COLUMNS, binderContext, currentTableBinderContexts, LinkedHashMultimap.create())));
        segment.getSearchColumns().forEach(each -> result.getSearchColumns().add(ColumnSegmentBinder.bind(
                each, SegmentType.DEFINITION_COLUMNS, binderContext, currentTableBinderContexts, LinkedHashMultimap.create())));
        segment.getCycleColumns().forEach(each -> result.getCycleColumns().add(ColumnSegmentBinder.bind(
                each, SegmentType.DEFINITION_COLUMNS, binderContext, currentTableBinderContexts, LinkedHashMultimap.create())));
        putTableBinderContext(segment, tableBinderContexts, recursive);
        putExternalTableBinderContext(segment, binderContext, recursive || cteNameShadowingSupported, currentTableBinderContexts);
        return result;
    }
    
    /**
     * Judge whether the SQL dialect allows a nested CTE to shadow an enclosing CTE name.
     *
     * @param binderContext SQL statement binder context
     * @return whether CTE name shadowing is supported
     */
    @HighFrequencyInvocation
    public static boolean isCTENameShadowingSupported(final SQLStatementBinderContext binderContext) {
        return new DatabaseTypeRegistry(binderContext.getSqlStatement().getDatabaseType()).getDialectDatabaseMetaData().getSQLOption().isSupportCTENameShadowing();
    }
    
    private static Multimap<CaseInsensitiveString, TableSegmentBinderContext> createCurrentTableBinderContexts(final Collection<ColumnSegment> columns,
                                                                                                               final SQLStatementBinderContext binderContext, final SubquerySegment subquerySegment) {
        Collection<ProjectionSegment> subqueryProjections = SubqueryTableBindUtils.createSubqueryProjections(
                getSubqueryProjections(subquerySegment).getProjections(), new IdentifierValue(""), binderContext.getSqlStatement().getDatabaseType(), TableSourceType.TEMPORARY_TABLE);
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> result = LinkedHashMultimap.create();
        Collection<ColumnSegment> definitionColumnSegments = getDefinitionColumns(columns, subquerySegment);
        Collection<ProjectionSegment> boundDefinitionColumns = createBoundDefinitionColumns(definitionColumnSegments, subqueryProjections);
        Collection<ProjectionSegment> boundProjectionSegments = definitionColumnSegments.isEmpty() ? new LinkedList<>(subqueryProjections) : new LinkedList<>(boundDefinitionColumns);
        getGeneratedColumns(columns, subquerySegment).forEach(each -> boundProjectionSegments.add(createGeneratedColumnProjection(each)));
        SimpleTableSegmentBinderContext tableSegmentBinderContext = new SimpleTableSegmentBinderContext(boundProjectionSegments, TableSourceType.TEMPORARY_TABLE);
        tableSegmentBinderContext.setFromWithSegment(true);
        result.put(CaseInsensitiveString.of(""), tableSegmentBinderContext);
        return result;
    }
    
    private static ProjectionsSegment getSubqueryProjections(final SubquerySegment subquerySegment) {
        return subquerySegment.getSelect().getCombine().map(optional -> optional.getLeft().getSelect().getProjections()).orElse(subquerySegment.getSelect().getProjections());
    }
    
    private static Collection<ColumnSegment> getDefinitionColumns(final Collection<ColumnSegment> columns, final SubquerySegment subquerySegment) {
        return columns.stream().filter(each -> each.getStartIndex() <= subquerySegment.getStopIndex()).collect(Collectors.toList());
    }
    
    private static Collection<ColumnSegment> getGeneratedColumns(final Collection<ColumnSegment> columns, final SubquerySegment subquerySegment) {
        return columns.stream().filter(each -> each.getStartIndex() > subquerySegment.getStopIndex()).collect(Collectors.toList());
    }
    
    private static ProjectionSegment createGeneratedColumnProjection(final ColumnSegment columnSegment) {
        ColumnSegment result = copy(columnSegment);
        result.setColumnBoundInfo(ColumnSegmentBinder.createColumnSegmentBoundInfo(columnSegment, null, TableSourceType.TEMPORARY_TABLE));
        return new ColumnProjectionSegment(result);
    }
    
    private static Collection<ProjectionSegment> createRecursiveWithProjections(final CommonTableExpressionSegment segment, final SQLStatementBinderContext binderContext) {
        SelectStatement boundAnchorSelect = bindAnchorSelect(segment, binderContext);
        Collection<ProjectionSegment> subqueryProjections = SubqueryTableBindUtils.createSubqueryProjections(
                boundAnchorSelect.getProjections().getProjections(), new IdentifierValue(""), binderContext.getSqlStatement().getDatabaseType(), TableSourceType.TEMPORARY_TABLE);
        Collection<ColumnSegment> definitionColumns = getDefinitionColumns(segment.getColumns(), segment.getSubquery());
        return definitionColumns.isEmpty() ? subqueryProjections : createBoundDefinitionColumns(definitionColumns, subqueryProjections);
    }
    
    private static SelectStatement bindAnchorSelect(final CommonTableExpressionSegment segment, final SQLStatementBinderContext binderContext) {
        SelectStatement select = segment.getSubquery().getSelect();
        SelectStatement anchor = select.getCombine().map(optional -> optional.getLeft().getSelect()).orElse(select);
        SQLStatementBinderContext anchorBinderContext = binderContext;
        if (isCTENameShadowingSupported(binderContext)) {
            anchorBinderContext = new SQLStatementBinderContext(binderContext.getMetaData(), binderContext.getCurrentDatabaseName(), binderContext.getHintValueContext(), anchor,
                    binderContext.getCurrentSchema());
            anchorBinderContext.getExternalTableBinderContexts().putAll(binderContext.getExternalTableBinderContexts());
            if (select.getCombine().isPresent() && select.getWith().isPresent()) {
                WithSegmentBinder.bind(select.getWith().get(), anchorBinderContext, LinkedHashMultimap.create());
            }
        }
        return new SelectStatementBinder().bind(anchor, anchorBinderContext);
    }
    
    private static Collection<ProjectionSegment> createBoundDefinitionColumns(final Collection<ColumnSegment> definitionColumns, final Collection<ProjectionSegment> projectionSegments) {
        Collection<ProjectionSegment> result = new LinkedList<>();
        Collection<ColumnSegment> boundDefinitionColumns = bindDefinitionColumns(definitionColumns, new ArrayList<>(projectionSegments));
        boundDefinitionColumns.forEach(each -> result.add(new ColumnProjectionSegment(each)));
        return result;
    }
    
    private static Collection<ColumnSegment> bindDefinitionColumns(final Collection<ColumnSegment> definitionColumns, final List<ProjectionSegment> projectionSegments) {
        ShardingSpherePreconditions.checkState(definitionColumns.isEmpty() || definitionColumns.size() == projectionSegments.size(),
                DifferenceInColumnCountOfSelectListAndColumnNameListException::new);
        int index = 0;
        Collection<ColumnSegment> result = new LinkedList<>();
        for (ColumnSegment each : definitionColumns) {
            ColumnSegment boundColumnSegment = copy(each);
            ProjectionSegment projectionSegment = projectionSegments.get(index);
            if (projectionSegment instanceof ColumnProjectionSegment) {
                boundColumnSegment.setColumnBoundInfo(
                        ColumnSegmentBinder.createColumnSegmentBoundInfo(each, ((ColumnProjectionSegment) projectionSegment).getColumn(), TableSourceType.TEMPORARY_TABLE));
            }
            result.add(boundColumnSegment);
            index++;
        }
        return result;
    }
    
    private static ColumnSegment copy(final ColumnSegment segment) {
        ColumnSegment result = new ColumnSegment(segment.getStartIndex(), segment.getStopIndex(), segment.getIdentifier());
        result.setNestedObjectAttributes(segment.getNestedObjectAttributes());
        segment.getOwner().ifPresent(result::setOwner);
        result.setVariable(segment.isVariable());
        segment.getLeftParentheses().ifPresent(result::setLeftParentheses);
        segment.getRightParentheses().ifPresent(result::setRightParentheses);
        return result;
    }
    
    private static void putTableBinderContext(final CommonTableExpressionSegment segment, final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts,
                                              final boolean recursive) {
        if (!segment.getAliasName().isPresent()) {
            return;
        }
        if (recursive) {
            tableBinderContexts.removeAll(CaseInsensitiveString.of(segment.getAliasName().get()));
        }
    }
    
    private static void putExternalTableBinderContext(final CommonTableExpressionSegment segment, final SQLStatementBinderContext binderContext, final boolean replaceExisting,
                                                      final Multimap<CaseInsensitiveString, TableSegmentBinderContext> currentTableBinderContexts) {
        if (!segment.getAliasName().isPresent()) {
            return;
        }
        if (replaceExisting) {
            binderContext.getExternalTableBinderContexts().removeAll(CaseInsensitiveString.of(segment.getAliasName().get()));
        }
        binderContext.getExternalTableBinderContexts().putAll(CaseInsensitiveString.of(segment.getAliasName().get()), currentTableBinderContexts.values());
    }
}
