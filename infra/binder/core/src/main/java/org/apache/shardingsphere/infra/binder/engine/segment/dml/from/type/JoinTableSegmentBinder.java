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

package org.apache.shardingsphere.infra.binder.engine.segment.dml.from.type;

import com.cedarsoftware.util.CaseInsensitiveMap;
import com.cedarsoftware.util.CaseInsensitiveMap.CaseInsensitiveString;
import com.google.common.collect.Iterables;
import com.google.common.collect.LinkedHashMultimap;
import com.google.common.collect.Multimap;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.shardingsphere.database.connector.core.metadata.database.metadata.option.join.DialectJoinOption;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierCasePolicy;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierCasePolicySet;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierScope;
import org.apache.shardingsphere.database.connector.core.type.DatabaseTypeRegistry;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.binder.engine.segment.SegmentType;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.expression.ExpressionSegmentBinder;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.expression.type.ColumnSegmentBinder;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.TableSegmentBinder;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context.TableSegmentBinderContext;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context.type.ProjectionSegmentIdentifierMatcher;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context.type.UsingAliasTableSegmentBinderContext;
import org.apache.shardingsphere.infra.binder.engine.statement.SQLStatementBinderContext;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.apache.shardingsphere.infra.metadata.identifier.IdentifierCasePolicyResolver;
import org.apache.shardingsphere.sql.parser.statement.core.enums.JoinType;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ColumnProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.CollectionTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.FunctionTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.JoinTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SubqueryTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.TableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.function.Consumer;

/**
 * Join table segment binder.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class JoinTableSegmentBinder {
    
    /**
     * Bind join table segment.
     *
     * @param segment join table segment
     * @param binderContext SQL statement binder context
     * @param tableBinderContexts table binder contexts
     * @param outerTableBinderContexts outer table binder contexts
     * @return bound join table segment
     */
    @HighFrequencyInvocation
    public static JoinTableSegment bind(final JoinTableSegment segment, final SQLStatementBinderContext binderContext,
                                        final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts,
                                        final Multimap<CaseInsensitiveString, TableSegmentBinderContext> outerTableBinderContexts) {
        JoinTableSegment result = new JoinTableSegment();
        register(bind(segment, result, Collections.emptyList(), binderContext, tableBinderContexts, outerTableBinderContexts), tableBinderContexts);
        return result;
    }
    
    private static Collection<UsingAliasTableSegmentBinderContext> bind(final JoinTableSegment segment, final JoinTableSegment boundSegment,
                                                                        final Collection<UsingAliasTableSegmentBinderContext> precedingUsingAliasContexts,
                                                                        final SQLStatementBinderContext binderContext,
                                                                        final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts,
                                                                        final Multimap<CaseInsensitiveString, TableSegmentBinderContext> outerTableBinderContexts) {
        boundSegment.setStartIndex(segment.getStartIndex());
        boundSegment.setStopIndex(segment.getStopIndex());
        segment.getAliasSegment().ifPresent(boundSegment::setAlias);
        boundSegment.setNatural(segment.isNatural());
        boundSegment.setJoinType(segment.getJoinType());
        Collection<UsingAliasTableSegmentBinderContext> leftUsingAliasContexts = bindInputTable(
                segment.getLeft(), boundSegment::setLeft, precedingUsingAliasContexts, binderContext, tableBinderContexts, outerTableBinderContexts);
        Collection<UsingAliasTableSegmentBinderContext> rightUsingAliasContexts = bindInputTable(
                segment.getRight(), boundSegment::setRight, merge(precedingUsingAliasContexts, leftUsingAliasContexts), binderContext, tableBinderContexts, outerTableBinderContexts);
        Collection<UsingAliasTableSegmentBinderContext> inputUsingAliasContexts = merge(leftUsingAliasContexts, rightUsingAliasContexts);
        boundSegment.setLeftQueryPartitionListSegments(bindQueryPartitionListSegments(segment.getLeftQueryPartitionListSegments(), binderContext, tableBinderContexts, outerTableBinderContexts));
        boundSegment.setRightQueryPartitionListSegments(bindQueryPartitionListSegments(segment.getRightQueryPartitionListSegments(), binderContext, tableBinderContexts, outerTableBinderContexts));
        if (null != segment.getCondition()) {
            boundSegment.setCondition(bindCondition(segment.getCondition(), inputUsingAliasContexts, binderContext, tableBinderContexts, outerTableBinderContexts));
        }
        IdentifierCasePolicySet identifierCasePolicySet = IdentifierCasePolicyResolver.resolveProtocol(binderContext.getSqlStatement().getDatabaseType());
        IdentifierCasePolicy columnPolicy = identifierCasePolicySet.getPolicy(IdentifierScope.COLUMN);
        boundSegment.setUsing(bindUsingColumns(segment.getUsing(), columnPolicy, tableBinderContexts));
        boundSegment.getUsing().forEach(each -> binderContext.getUsingColumnNames().add(each.getIdentifier().getValue()));
        Map<String, ProjectionSegment> usingColumnsByNaturalJoin;
        if (boundSegment.isNatural()) {
            usingColumnsByNaturalJoin = getUsingColumnsByNaturalJoin(boundSegment, tableBinderContexts);
            Collection<ColumnSegment> derivedUsingColumns = getDerivedUsingColumns(usingColumnsByNaturalJoin);
            boundSegment.setDerivedUsing(bindUsingColumns(derivedUsingColumns, columnPolicy, tableBinderContexts));
            boundSegment.getDerivedUsing().forEach(each -> binderContext.getUsingColumnNames().add(each.getIdentifier().getValue()));
        } else {
            usingColumnsByNaturalJoin = Collections.emptyMap();
        }
        DialectJoinOption joinOption = new DatabaseTypeRegistry(binderContext.getSqlStatement().getDatabaseType()).getDialectDatabaseMetaData().getJoinOption();
        Collection<ProjectionSegment> projectionSegments = getProjectionSegments(boundSegment, joinOption, tableBinderContexts);
        Map<String, Collection<ProjectionSegment>> usingColumnGroups = getUsingColumnGroups(projectionSegments, boundSegment.getUsing(), columnPolicy);
        boundSegment.getDerivedJoinTableProjectionSegments().addAll(boundSegment.getUsing().isEmpty()
                ? getDerivedJoinTableProjectionSegments(boundSegment, joinOption, projectionSegments, usingColumnsByNaturalJoin)
                : getDerivedProjectionSegmentsByUsingColumns(boundSegment.getJoinType(), joinOption, projectionSegments, usingColumnGroups));
        binderContext.getJoinTableProjectionSegments().addAll(boundSegment.getDerivedJoinTableProjectionSegments());
        segment.getUsingAliasSegment().ifPresent(boundSegment::setUsingAlias);
        return getVisibleUsingAliasContexts(boundSegment, inputUsingAliasContexts, usingColumnGroups, identifierCasePolicySet);
    }
    
    private static Collection<UsingAliasTableSegmentBinderContext> bindInputTable(final TableSegment inputTable, final Consumer<TableSegment> boundInputTableSetter,
                                                                                  final Collection<UsingAliasTableSegmentBinderContext> precedingUsingAliasContexts,
                                                                                  final SQLStatementBinderContext binderContext,
                                                                                  final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts,
                                                                                  final Multimap<CaseInsensitiveString, TableSegmentBinderContext> outerTableBinderContexts) {
        if (!(inputTable instanceof JoinTableSegment)) {
            boundInputTableSetter.accept(bindInputTable(inputTable, precedingUsingAliasContexts, binderContext, tableBinderContexts, outerTableBinderContexts));
            return Collections.emptyList();
        }
        JoinTableSegment boundInputTable = new JoinTableSegment();
        boundInputTableSetter.accept(boundInputTable);
        return bind((JoinTableSegment) inputTable, boundInputTable, precedingUsingAliasContexts, binderContext, tableBinderContexts, outerTableBinderContexts);
    }
    
    private static TableSegment bindInputTable(final TableSegment inputTable, final Collection<UsingAliasTableSegmentBinderContext> precedingUsingAliasContexts,
                                               final SQLStatementBinderContext binderContext, final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts,
                                               final Multimap<CaseInsensitiveString, TableSegmentBinderContext> outerTableBinderContexts) {
        if (!(inputTable instanceof SubqueryTableSegment) && !(inputTable instanceof FunctionTableSegment)) {
            return TableSegmentBinder.bind(inputTable, binderContext, tableBinderContexts, outerTableBinderContexts);
        }
        register(precedingUsingAliasContexts, tableBinderContexts);
        TableSegment result = TableSegmentBinder.bind(inputTable, binderContext, tableBinderContexts, outerTableBinderContexts);
        unregister(precedingUsingAliasContexts, tableBinderContexts);
        return result;
    }
    
    private static void register(final Collection<UsingAliasTableSegmentBinderContext> usingAliasContexts, final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts) {
        for (UsingAliasTableSegmentBinderContext each : usingAliasContexts) {
            tableBinderContexts.put(CaseInsensitiveString.of(each.getUsingAlias().getIdentifier().getValue()), each);
        }
    }
    
    private static void unregister(final Collection<UsingAliasTableSegmentBinderContext> usingAliasContexts, final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts) {
        for (UsingAliasTableSegmentBinderContext each : usingAliasContexts) {
            tableBinderContexts.remove(CaseInsensitiveString.of(each.getUsingAlias().getIdentifier().getValue()), each);
        }
    }
    
    private static Collection<UsingAliasTableSegmentBinderContext> merge(final Collection<UsingAliasTableSegmentBinderContext> leftUsingAliasContexts,
                                                                         final Collection<UsingAliasTableSegmentBinderContext> rightUsingAliasContexts) {
        if (leftUsingAliasContexts.isEmpty()) {
            return rightUsingAliasContexts;
        }
        if (rightUsingAliasContexts.isEmpty()) {
            return leftUsingAliasContexts;
        }
        Collection<UsingAliasTableSegmentBinderContext> result = new ArrayList<>(leftUsingAliasContexts.size() + rightUsingAliasContexts.size());
        result.addAll(leftUsingAliasContexts);
        result.addAll(rightUsingAliasContexts);
        return result;
    }
    
    private static Collection<ExpressionSegment> bindQueryPartitionListSegments(final Collection<ExpressionSegment> segments, final SQLStatementBinderContext binderContext,
                                                                                final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts,
                                                                                final Multimap<CaseInsensitiveString, TableSegmentBinderContext> outerTableBinderContexts) {
        Collection<ExpressionSegment> result = new LinkedList<>();
        for (ExpressionSegment each : segments) {
            result.add(ExpressionSegmentBinder.bind(each, SegmentType.JOIN_ON, binderContext, tableBinderContexts, outerTableBinderContexts));
        }
        return result;
    }
    
    private static ExpressionSegment bindCondition(final ExpressionSegment condition, final Collection<UsingAliasTableSegmentBinderContext> inputUsingAliasContexts,
                                                   final SQLStatementBinderContext binderContext, final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts,
                                                   final Multimap<CaseInsensitiveString, TableSegmentBinderContext> outerTableBinderContexts) {
        register(inputUsingAliasContexts, tableBinderContexts);
        ExpressionSegment result = ExpressionSegmentBinder.bind(condition, SegmentType.JOIN_ON, binderContext, tableBinderContexts, outerTableBinderContexts);
        unregister(inputUsingAliasContexts, tableBinderContexts);
        return result;
    }
    
    private static List<ColumnSegment> bindUsingColumns(final Collection<ColumnSegment> usingColumns, final IdentifierCasePolicy columnPolicy,
                                                        final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts) {
        List<ColumnSegment> result = new LinkedList<>();
        for (ColumnSegment each : usingColumns) {
            result.add(ColumnSegmentBinder.bindUsingColumn(each, SegmentType.JOIN_USING, columnPolicy, tableBinderContexts));
        }
        return result;
    }
    
    private static Map<String, ProjectionSegment> getUsingColumnsByNaturalJoin(final JoinTableSegment segment, final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts) {
        Map<String, ProjectionSegment> result = new CaseInsensitiveMap<>();
        Collection<ProjectionSegment> leftProjections = getProjectionSegments(segment.getLeft(), tableBinderContexts);
        Map<String, ProjectionSegment> rightProjections = new CaseInsensitiveMap<>();
        getProjectionSegments(segment.getRight(), tableBinderContexts).forEach(each -> rightProjections.put(each.getColumnLabel(), each));
        for (ProjectionSegment each : leftProjections) {
            String columnLabel = each.getColumnLabel();
            if (rightProjections.containsKey(columnLabel)) {
                result.put(columnLabel, each);
            }
        }
        return result;
    }
    
    private static Collection<ColumnSegment> getDerivedUsingColumns(final Map<String, ProjectionSegment> usingColumnsByNaturalJoin) {
        Collection<ColumnSegment> result = new LinkedList<>();
        for (ProjectionSegment each : usingColumnsByNaturalJoin.values()) {
            if (each instanceof ColumnProjectionSegment) {
                ColumnSegment column = ((ColumnProjectionSegment) each).getColumn();
                result.add(new ColumnSegment(column.getStartIndex(), column.getStopIndex(), column.getIdentifier()));
            }
        }
        return result;
    }
    
    private static Collection<ProjectionSegment> getProjectionSegments(final JoinTableSegment segment, final DialectJoinOption joinOrderOption,
                                                                       final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts) {
        Collection<ProjectionSegment> result = new LinkedList<>();
        if (joinOrderOption.isRightColumnsByFirstOrder() && JoinType.RIGHT.name().equalsIgnoreCase(segment.getJoinType()) && (!segment.getUsing().isEmpty() || segment.isNatural())) {
            result.addAll(getProjectionSegments(segment.getRight(), tableBinderContexts));
            result.addAll(getProjectionSegments(segment.getLeft(), tableBinderContexts));
        } else {
            result.addAll(getProjectionSegments(segment.getLeft(), tableBinderContexts));
            result.addAll(getProjectionSegments(segment.getRight(), tableBinderContexts));
        }
        return result;
    }
    
    private static Collection<ProjectionSegment> getProjectionSegments(final TableSegment tableSegment, final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts) {
        Collection<ProjectionSegment> result = new LinkedList<>();
        if (tableSegment instanceof SimpleTableSegment) {
            String tableAliasOrName = tableSegment.getAliasName().orElseGet(() -> ((SimpleTableSegment) tableSegment).getTableName().getIdentifier().getValue());
            result.addAll(getProjectionSegmentsByTableAliasOrName(tableBinderContexts, tableAliasOrName));
        } else if (tableSegment instanceof JoinTableSegment) {
            result.addAll(((JoinTableSegment) tableSegment).getDerivedJoinTableProjectionSegments());
        } else if (tableSegment instanceof SubqueryTableSegment) {
            result.addAll(getProjectionSegmentsByTableAliasOrName(tableBinderContexts, tableSegment.getAliasName().orElse("")));
        } else if (tableSegment instanceof FunctionTableSegment) {
            result.addAll(getProjectionSegmentsByTableAliasOrName(tableBinderContexts,
                    tableSegment.getAliasName().orElseGet(() -> ((FunctionTableSegment) tableSegment).getTableFunction().getText())));
        } else if (tableSegment instanceof CollectionTableSegment) {
            result.addAll(getProjectionSegmentsByTableAliasOrName(tableBinderContexts,
                    tableSegment.getAliasName().orElseGet(() -> ((CollectionTableSegment) tableSegment).getExpressionSegment().getText())));
        }
        return result;
    }
    
    private static Collection<ProjectionSegment> getProjectionSegmentsByTableAliasOrName(final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts,
                                                                                         final String tableAliasOrName) {
        ShardingSpherePreconditions.checkNotNull(tableAliasOrName, () -> new IllegalStateException("Table alias or name for shorthand projection segment owner can not be null."));
        ShardingSpherePreconditions.checkContains(tableBinderContexts.keySet(), CaseInsensitiveString.of(tableAliasOrName),
                () -> new IllegalStateException(String.format("Can not find table binder context by table alias or name %s.", tableAliasOrName)));
        return tableBinderContexts.get(CaseInsensitiveString.of(tableAliasOrName)).iterator().next().getProjectionSegments();
    }
    
    private static Map<String, Collection<ProjectionSegment>> getUsingColumnGroups(final Collection<ProjectionSegment> projectionSegments, final Collection<ColumnSegment> usingColumns,
                                                                                   final IdentifierCasePolicy columnPolicy) {
        if (usingColumns.isEmpty()) {
            return Collections.emptyMap();
        }
        Multimap<CaseInsensitiveString, ProjectionSegment> columnLabelProjectionSegments = LinkedHashMultimap.create();
        for (ProjectionSegment each : projectionSegments) {
            if (null != each.getColumnLabel()) {
                columnLabelProjectionSegments.put(CaseInsensitiveString.of(each.getColumnLabel()), each);
            }
        }
        Map<String, Collection<ProjectionSegment>> result = new LinkedHashMap<>(usingColumns.size(), 1F);
        for (ColumnSegment each : usingColumns) {
            IdentifierValue column = each.getIdentifier();
            Collection<ProjectionSegment> usingColumnGroup = getUsingColumnGroup(columnLabelProjectionSegments.get(CaseInsensitiveString.of(column.getValue())), column, columnPolicy);
            if (!usingColumnGroup.isEmpty()) {
                result.put(columnPolicy.normalizeForDefinition(column.getValue(), column.getQuoteCharacter()), usingColumnGroup);
            }
        }
        return result;
    }
    
    private static Collection<ProjectionSegment> getUsingColumnGroup(final Collection<ProjectionSegment> sameLabelProjectionSegments, final IdentifierValue column,
                                                                     final IdentifierCasePolicy columnPolicy) {
        Collection<ProjectionSegment> result = new ArrayList<>(sameLabelProjectionSegments.size());
        for (ProjectionSegment each : sameLabelProjectionSegments) {
            if (ProjectionSegmentIdentifierMatcher.matches(each, column, columnPolicy)) {
                result.add(each);
            }
        }
        return result.size() > 1 ? result : sameLabelProjectionSegments;
    }
    
    private static Collection<ProjectionSegment> getDerivedJoinTableProjectionSegments(final JoinTableSegment segment, final DialectJoinOption joinOption,
                                                                                       final Collection<ProjectionSegment> projectionSegments,
                                                                                       final Map<String, ProjectionSegment> usingColumnsByNaturalJoin) {
        if (!segment.isNatural()) {
            return projectionSegments;
        }
        Collection<ProjectionSegment> result = new LinkedList<>(joinOption.isUsingColumnsByProjectionOrder()
                ? getJoinUsingColumnsByProjectionOrder(projectionSegments, usingColumnsByNaturalJoin)
                : usingColumnsByNaturalJoin.values());
        result.addAll(getJoinRemainingColumns(projectionSegments, usingColumnsByNaturalJoin));
        return result;
    }
    
    private static Collection<ProjectionSegment> getJoinUsingColumnsByProjectionOrder(final Collection<ProjectionSegment> projectionSegments, final Map<String, ProjectionSegment> usingColumns) {
        Map<String, ProjectionSegment> result = new CaseInsensitiveMap<>(usingColumns.size(), 1F);
        for (ProjectionSegment each : projectionSegments) {
            String columnLabel = each.getColumnLabel();
            if (!result.containsKey(columnLabel) && usingColumns.containsKey(columnLabel)) {
                result.put(columnLabel, each);
            }
        }
        return result.values();
    }
    
    private static Collection<ProjectionSegment> getJoinRemainingColumns(final Collection<ProjectionSegment> projectionSegments, final Map<String, ProjectionSegment> usingColumns) {
        Collection<ProjectionSegment> result = new LinkedList<>();
        for (ProjectionSegment each : projectionSegments) {
            if (!usingColumns.containsKey(each.getColumnLabel())) {
                result.add(each);
            }
        }
        return result;
    }
    
    private static Collection<ProjectionSegment> getDerivedProjectionSegmentsByUsingColumns(final String joinType, final DialectJoinOption joinOption,
                                                                                            final Collection<ProjectionSegment> projectionSegments,
                                                                                            final Map<String, Collection<ProjectionSegment>> usingColumnGroups) {
        Collection<ProjectionSegment> groupedProjectionSegments = Collections.newSetFromMap(new IdentityHashMap<>(projectionSegments.size()));
        Collection<ProjectionSegment> mergedProjectionSegments = new LinkedHashSet<>(usingColumnGroups.size(), 1F);
        for (Collection<ProjectionSegment> each : usingColumnGroups.values()) {
            groupedProjectionSegments.addAll(each);
            mergedProjectionSegments.add(joinOption.isUsingColumnsByProjectionOrder() ? each.iterator().next() : getMergedProjectionSegment(each, joinType));
        }
        Collection<ProjectionSegment> result = new LinkedList<>();
        if (joinOption.isUsingColumnsByProjectionOrder()) {
            addProjectionSegments(projectionSegments, mergedProjectionSegments, true, result);
        } else {
            result.addAll(mergedProjectionSegments);
        }
        addProjectionSegments(projectionSegments, groupedProjectionSegments, false, result);
        return result;
    }
    
    private static ProjectionSegment getMergedProjectionSegment(final Collection<ProjectionSegment> usingColumnGroup, final String joinType) {
        return JoinType.RIGHT.name().equalsIgnoreCase(joinType) ? Iterables.getLast(usingColumnGroup) : usingColumnGroup.iterator().next();
    }
    
    private static void addProjectionSegments(final Collection<ProjectionSegment> projectionSegments, final Collection<ProjectionSegment> candidates, final boolean contained,
                                              final Collection<ProjectionSegment> result) {
        for (ProjectionSegment each : projectionSegments) {
            if (contained == candidates.contains(each)) {
                result.add(each);
            }
        }
    }
    
    private static Collection<UsingAliasTableSegmentBinderContext> getVisibleUsingAliasContexts(final JoinTableSegment boundSegment,
                                                                                                final Collection<UsingAliasTableSegmentBinderContext> inputUsingAliasContexts,
                                                                                                final Map<String, Collection<ProjectionSegment>> usingColumnGroups,
                                                                                                final IdentifierCasePolicySet identifierCasePolicySet) {
        if (boundSegment.getAliasSegment().isPresent()) {
            return Collections.emptyList();
        }
        if (!boundSegment.getUsingAliasSegment().isPresent()) {
            return inputUsingAliasContexts;
        }
        UsingAliasTableSegmentBinderContext usingAliasContext = new UsingAliasTableSegmentBinderContext(
                getUsingColumnProjectionSegments(boundSegment, usingColumnGroups), boundSegment.getUsingAliasSegment().get(), identifierCasePolicySet);
        return merge(inputUsingAliasContexts, Collections.singletonList(usingAliasContext));
    }
    
    private static Map<String, ProjectionSegment> getUsingColumnProjectionSegments(final JoinTableSegment boundSegment, final Map<String, Collection<ProjectionSegment>> usingColumnGroups) {
        Map<ProjectionSegment, String> usingColumnNames = new IdentityHashMap<>(boundSegment.getDerivedJoinTableProjectionSegments().size());
        for (Entry<String, Collection<ProjectionSegment>> entry : usingColumnGroups.entrySet()) {
            for (ProjectionSegment each : entry.getValue()) {
                usingColumnNames.put(each, entry.getKey());
            }
        }
        Map<String, ProjectionSegment> result = new LinkedHashMap<>(usingColumnGroups.size(), 1F);
        for (ProjectionSegment each : boundSegment.getDerivedJoinTableProjectionSegments()) {
            if (usingColumnNames.containsKey(each)) {
                result.put(usingColumnNames.get(each), each);
            }
        }
        return result;
    }
}
