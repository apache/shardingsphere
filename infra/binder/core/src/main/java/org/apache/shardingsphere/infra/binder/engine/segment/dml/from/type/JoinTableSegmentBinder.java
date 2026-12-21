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
import com.cedarsoftware.util.CaseInsensitiveSet;
import com.google.common.collect.LinkedHashMultimap;
import com.google.common.collect.Multimap;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.shardingsphere.database.connector.core.metadata.database.metadata.option.join.DialectJoinOption;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.connector.core.type.DatabaseTypeRegistry;
import org.apache.shardingsphere.infra.binder.engine.segment.SegmentType;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.expression.ExpressionSegmentBinder;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.expression.type.ColumnSegmentBinder;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.TableSegmentBinder;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context.TableSegmentBinderContext;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context.type.UsingAliasTableSegmentBinderContext;
import org.apache.shardingsphere.infra.binder.engine.statement.SQLStatementBinderContext;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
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
    public static JoinTableSegment bind(final JoinTableSegment segment, final SQLStatementBinderContext binderContext,
                                        final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts,
                                        final Multimap<CaseInsensitiveString, TableSegmentBinderContext> outerTableBinderContexts) {
        JoinTableSegment result = new JoinTableSegment();
        for (UsingAliasTableSegmentBinderContext each : bind(segment, result, binderContext, tableBinderContexts, outerTableBinderContexts)) {
            tableBinderContexts.put(CaseInsensitiveString.of(each.getUsingAlias().getIdentifier().getValue()), each);
        }
        return result;
    }
    
    private static Collection<UsingAliasTableSegmentBinderContext> bind(final JoinTableSegment segment, final JoinTableSegment boundSegment, final SQLStatementBinderContext binderContext,
                                                                        final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts,
                                                                        final Multimap<CaseInsensitiveString, TableSegmentBinderContext> outerTableBinderContexts) {
        boundSegment.setStartIndex(segment.getStartIndex());
        boundSegment.setStopIndex(segment.getStopIndex());
        segment.getAliasSegment().ifPresent(boundSegment::setAlias);
        boundSegment.setNatural(segment.isNatural());
        boundSegment.setJoinType(segment.getJoinType());
        Collection<UsingAliasTableSegmentBinderContext> inputUsingAliasContexts = merge(
                bindInputTable(segment.getLeft(), boundSegment::setLeft, binderContext, tableBinderContexts, outerTableBinderContexts),
                bindInputTable(segment.getRight(), boundSegment::setRight, binderContext, tableBinderContexts, outerTableBinderContexts));
        boundSegment.setLeftQueryPartitionListSegments(bindQueryPartitionListSegments(segment.getLeftQueryPartitionListSegments(), binderContext, tableBinderContexts, outerTableBinderContexts));
        boundSegment.setRightQueryPartitionListSegments(bindQueryPartitionListSegments(segment.getRightQueryPartitionListSegments(), binderContext, tableBinderContexts, outerTableBinderContexts));
        boundSegment.setCondition(bindCondition(segment.getCondition(), inputUsingAliasContexts, binderContext, tableBinderContexts, outerTableBinderContexts));
        boundSegment.setUsing(bindUsingColumns(segment.getUsing(), tableBinderContexts));
        boundSegment.getUsing().forEach(each -> binderContext.getUsingColumnNames().add(each.getIdentifier().getValue()));
        Map<String, ProjectionSegment> usingColumnsByNaturalJoin;
        if (boundSegment.isNatural()) {
            usingColumnsByNaturalJoin = getUsingColumnsByNaturalJoin(boundSegment, tableBinderContexts);
            Collection<ColumnSegment> derivedUsingColumns = getDerivedUsingColumns(usingColumnsByNaturalJoin);
            boundSegment.setDerivedUsing(bindUsingColumns(derivedUsingColumns, tableBinderContexts));
            boundSegment.getDerivedUsing().forEach(each -> binderContext.getUsingColumnNames().add(each.getIdentifier().getValue()));
        } else {
            usingColumnsByNaturalJoin = Collections.emptyMap();
        }
        boundSegment.getDerivedJoinTableProjectionSegments()
                .addAll(getDerivedJoinTableProjectionSegments(boundSegment, binderContext.getSqlStatement().getDatabaseType(), usingColumnsByNaturalJoin, tableBinderContexts));
        binderContext.getJoinTableProjectionSegments().addAll(boundSegment.getDerivedJoinTableProjectionSegments());
        segment.getUsingAliasSegment().ifPresent(boundSegment::setUsingAlias);
        return getVisibleUsingAliasContexts(boundSegment, inputUsingAliasContexts);
    }
    
    private static Collection<UsingAliasTableSegmentBinderContext> bindInputTable(final TableSegment inputTable, final Consumer<TableSegment> boundInputTableSetter,
                                                                                  final SQLStatementBinderContext binderContext,
                                                                                  final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts,
                                                                                  final Multimap<CaseInsensitiveString, TableSegmentBinderContext> outerTableBinderContexts) {
        if (!(inputTable instanceof JoinTableSegment)) {
            boundInputTableSetter.accept(TableSegmentBinder.bind(inputTable, binderContext, tableBinderContexts, outerTableBinderContexts));
            return Collections.emptyList();
        }
        JoinTableSegment boundInputTable = new JoinTableSegment();
        boundInputTableSetter.accept(boundInputTable);
        return bind((JoinTableSegment) inputTable, boundInputTable, binderContext, tableBinderContexts, outerTableBinderContexts);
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
        for (UsingAliasTableSegmentBinderContext each : inputUsingAliasContexts) {
            tableBinderContexts.put(CaseInsensitiveString.of(each.getUsingAlias().getIdentifier().getValue()), each);
        }
        ExpressionSegment result = ExpressionSegmentBinder.bind(condition, SegmentType.JOIN_ON, binderContext, tableBinderContexts, outerTableBinderContexts);
        for (UsingAliasTableSegmentBinderContext each : inputUsingAliasContexts) {
            tableBinderContexts.remove(CaseInsensitiveString.of(each.getUsingAlias().getIdentifier().getValue()), each);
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
    
    private static List<ColumnSegment> bindUsingColumns(final Collection<ColumnSegment> usingColumns, final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts) {
        List<ColumnSegment> result = new LinkedList<>();
        for (ColumnSegment each : usingColumns) {
            result.add(ColumnSegmentBinder.bindUsingColumn(each, SegmentType.JOIN_USING, tableBinderContexts));
        }
        return result;
    }
    
    private static Collection<ProjectionSegment> getDerivedJoinTableProjectionSegments(final JoinTableSegment segment, final DatabaseType databaseType,
                                                                                       final Map<String, ProjectionSegment> usingColumnsByNaturalJoin,
                                                                                       final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts) {
        DialectJoinOption joinOrderOption = new DatabaseTypeRegistry(databaseType).getDialectDatabaseMetaData().getJoinOption();
        Collection<ProjectionSegment> projectionSegments = getProjectionSegments(segment, joinOrderOption, tableBinderContexts);
        if (segment.getUsing().isEmpty() && !segment.isNatural()) {
            return projectionSegments;
        }
        Collection<ProjectionSegment> result = new LinkedList<>();
        Map<String, ProjectionSegment> originalUsingColumns = segment.getUsing().isEmpty() ? usingColumnsByNaturalJoin : getUsingColumns(projectionSegments, segment.getUsing(), segment.getJoinType());
        Collection<ProjectionSegment> orderedUsingColumns = joinOrderOption.isUsingColumnsByProjectionOrder()
                ? getJoinUsingColumnsByProjectionOrder(projectionSegments, originalUsingColumns)
                : originalUsingColumns.values();
        result.addAll(orderedUsingColumns);
        result.addAll(getJoinRemainingColumns(projectionSegments, originalUsingColumns));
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
    
    private static Map<String, ProjectionSegment> getUsingColumns(final Collection<ProjectionSegment> projectionSegments, final Collection<ColumnSegment> usingColumns, final String joinType) {
        Multimap<CaseInsensitiveString, ProjectionSegment> columnLabelProjectionSegments = LinkedHashMultimap.create();
        for (ProjectionSegment projectionSegment : projectionSegments) {
            if (null != projectionSegment.getColumnLabel()) {
                columnLabelProjectionSegments.put(CaseInsensitiveString.of(projectionSegment.getColumnLabel()), projectionSegment);
            }
        }
        Map<String, ProjectionSegment> result = new CaseInsensitiveMap<>();
        for (ColumnSegment each : usingColumns) {
            LinkedList<ProjectionSegment> groupProjectionSegments = new LinkedList<>(columnLabelProjectionSegments.get(CaseInsensitiveString.of(each.getIdentifier().getValue())));
            if (!groupProjectionSegments.isEmpty()) {
                ProjectionSegment targetProjectionSegment =
                        JoinType.RIGHT.name().equalsIgnoreCase(joinType) ? groupProjectionSegments.descendingIterator().next() : groupProjectionSegments.iterator().next();
                result.put(targetProjectionSegment.getColumnLabel(), targetProjectionSegment);
            }
        }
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
    
    private static Collection<UsingAliasTableSegmentBinderContext> getVisibleUsingAliasContexts(final JoinTableSegment boundSegment,
                                                                                                final Collection<UsingAliasTableSegmentBinderContext> inputUsingAliasContexts) {
        if (boundSegment.getAliasSegment().isPresent()) {
            return Collections.emptyList();
        }
        if (!boundSegment.getUsingAliasSegment().isPresent()) {
            return inputUsingAliasContexts;
        }
        UsingAliasTableSegmentBinderContext usingAliasContext = new UsingAliasTableSegmentBinderContext(getUsingProjectionSegments(boundSegment), boundSegment.getUsingAliasSegment().get());
        return merge(inputUsingAliasContexts, Collections.singletonList(usingAliasContext));
    }
    
    private static Collection<ProjectionSegment> getUsingProjectionSegments(final JoinTableSegment boundSegment) {
        Collection<String> usingColumnLabels = new CaseInsensitiveSet<>(boundSegment.getUsing().size());
        for (ColumnSegment each : boundSegment.getUsing()) {
            usingColumnLabels.add(each.getIdentifier().getValue());
        }
        Collection<ProjectionSegment> result = new ArrayList<>(usingColumnLabels.size());
        for (ProjectionSegment each : boundSegment.getDerivedJoinTableProjectionSegments()) {
            if (usingColumnLabels.contains(each.getColumnLabel())) {
                result.add(each);
            }
        }
        return result;
    }
}
