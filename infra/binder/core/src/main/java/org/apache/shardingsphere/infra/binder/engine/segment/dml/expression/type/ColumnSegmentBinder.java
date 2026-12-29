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

package org.apache.shardingsphere.infra.binder.engine.segment.dml.expression.type;

import com.cedarsoftware.util.CaseInsensitiveMap.CaseInsensitiveString;
import com.google.common.base.Strings;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.Multimap;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.database.connector.core.metadata.database.enums.QuoteCharacter;
import org.apache.shardingsphere.database.connector.core.metadata.database.metadata.option.function.DialectFunctionOption;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierCasePolicy;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierScope;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.connector.core.type.DatabaseTypeRegistry;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.binder.engine.segment.SegmentType;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context.ScopedTableSegmentBinderContexts;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context.TableSegmentBinderContext;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context.type.FunctionTableSegmentBinderContext;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context.type.ProjectionSegmentIdentifierMatcher;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context.type.SimpleTableSegmentBinderContext;
import org.apache.shardingsphere.infra.binder.engine.statement.SQLStatementBinderContext;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.apache.shardingsphere.infra.exception.kernel.metadata.ColumnNotFoundException;
import org.apache.shardingsphere.infra.exception.kernel.syntax.AmbiguousColumnException;
import org.apache.shardingsphere.infra.metadata.identifier.IdentifierCasePolicyResolver;
import org.apache.shardingsphere.sql.parser.statement.core.enums.TableSourceType;
import org.apache.shardingsphere.sql.parser.statement.core.extractor.ColumnExtractor;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.ParameterMarkerExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ColumnProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ExpressionProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.SubqueryProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.OwnerSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.bound.ColumnSegmentBoundInfo;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.bound.TableSegmentBoundInfo;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Column segment binder.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ColumnSegmentBinder {
    
    private static final String EXCLUDED_TABLE_NAME = "excluded";
    
    private static final ColumnSegmentInfo UNBOUND_COLUMN_INFO = new ColumnSegmentInfo(null, TableSourceType.TEMPORARY_TABLE);
    
    private static final Set<SegmentType> COLUMN_ONLY_SEGMENT_TYPES = EnumSet.of(
            SegmentType.LOCK, SegmentType.SET_ASSIGNMENT_COLUMNS, SegmentType.COPY, SegmentType.INSERT_COLUMNS, SegmentType.DEFINITION_COLUMNS);
    
    private static final Map<SegmentType, String> SEGMENT_TYPE_MESSAGES = ImmutableMap.<SegmentType, String>builder()
            .put(SegmentType.PROJECTION, "field list")
            .put(SegmentType.JOIN_ON, "on clause")
            .put(SegmentType.JOIN_USING, "from clause")
            .put(SegmentType.PREDICATE, "where clause")
            .put(SegmentType.HAVING, "having clause")
            .put(SegmentType.ORDER_BY, "order clause")
            .put(SegmentType.GROUP_BY, "group statement")
            .put(SegmentType.INSERT_COLUMNS, "field list")
            .build();
    
    private static final String UNKNOWN_SEGMENT_TYPE_MESSAGE = "unknown clause";
    
    /**
     * Bind column segment.
     *
     * @param segment column segment
     * @param parentSegmentType parent segment type
     * @param binderContext statement binder context
     * @param tableBinderContexts table binder contexts
     * @param outerTableBinderContexts outer table binder contexts
     * @return bound column segment
     */
    public static ColumnSegment bind(final ColumnSegment segment, final SegmentType parentSegmentType, final SQLStatementBinderContext binderContext,
                                     final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts,
                                     final Multimap<CaseInsensitiveString, TableSegmentBinderContext> outerTableBinderContexts) {
        if (isExcludedColumn(segment, parentSegmentType)) {
            return segment;
        }
        ColumnSegment columnSegment = createNestedObjectColumnSegment(segment, parentSegmentType, binderContext, tableBinderContexts, outerTableBinderContexts).orElse(segment);
        Collection<TableSegmentBinderContext> tableSegmentBinderContexts =
                getTableSegmentBinderContexts(columnSegment, parentSegmentType, binderContext, tableBinderContexts, outerTableBinderContexts);
        ColumnSegmentInfo columnSegmentInfo = getColumnSegmentInfo(columnSegment, parentSegmentType, tableSegmentBinderContexts, outerTableBinderContexts, binderContext);
        Optional<ColumnSegment> inputColumnSegment = columnSegmentInfo.getInputColumnSegment();
        if (!inputColumnSegment.isPresent() && isUnparenthesizedFunction(segment, parentSegmentType, binderContext)) {
            return segment;
        }
        ShardingSpherePreconditions.checkState(inputColumnSegment.isPresent()
                || isSkipColumnBind(columnSegment, binderContext.getSqlStatement().getDatabaseType(), tableSegmentBinderContexts, outerTableBinderContexts, tableBinderContexts.values()),
                () -> new ColumnNotFoundException(segment.getExpression(), SEGMENT_TYPE_MESSAGES.getOrDefault(parentSegmentType, UNKNOWN_SEGMENT_TYPE_MESSAGE)));
        ColumnSegment result = copy(columnSegment);
        inputColumnSegment.ifPresent(optional -> result.setVariable(optional.isVariable()));
        columnSegment.getOwner().ifPresent(optional -> result.setOwner(bindOwnerTableContext(optional, inputColumnSegment.orElse(null))));
        result.setColumnBoundInfo(createColumnSegmentBoundInfo(columnSegment, inputColumnSegment.orElse(null), columnSegmentInfo.getTableSourceType()));
        if (!inputColumnSegment.isPresent() && 1 == tableSegmentBinderContexts.size()) {
            TableSegmentBinderContext tableContext = tableSegmentBinderContexts.iterator().next();
            if (tableContext instanceof FunctionTableSegmentBinderContext) {
                tableContext.getOriginalOwner().ifPresent(result.getColumnBoundInfo()::setOwner);
            }
        }
        return result;
    }
    
    private static boolean isExcludedColumn(final ColumnSegment segment, final SegmentType parentSegmentType) {
        return SegmentType.SET_ASSIGNMENT == parentSegmentType && segment.getOwner().isPresent() && EXCLUDED_TABLE_NAME.equalsIgnoreCase(segment.getOwner().get().getIdentifier().getValue());
    }
    
    private static Optional<ColumnSegment> createNestedObjectColumnSegment(final ColumnSegment segment, final SegmentType parentSegmentType, final SQLStatementBinderContext binderContext,
                                                                           final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts,
                                                                           final Multimap<CaseInsensitiveString, TableSegmentBinderContext> outerTableBinderContexts) {
        if (!segment.getOwner().isPresent()) {
            return Optional.empty();
        }
        OwnerSegment owner = segment.getOwner().get();
        if (!getTableBinderContextByOwner(owner, tableBinderContexts, outerTableBinderContexts, binderContext, parentSegmentType).isEmpty()) {
            return Optional.empty();
        }
        ColumnSegment candidate = createNestedObjectColumnSegment(segment, owner);
        Collection<TableSegmentBinderContext> candidateTableBinderContexts = owner.getOwner()
                .map(optional -> getTableBinderContextByOwner(optional, tableBinderContexts, outerTableBinderContexts, binderContext, parentSegmentType))
                .orElseGet(tableBinderContexts::values);
        return getInputInfoFromTableBinderContexts(candidateTableBinderContexts, candidate, parentSegmentType).getInputColumnSegment().map(optional -> candidate);
    }
    
    private static ColumnSegment createNestedObjectColumnSegment(final ColumnSegment segment, final OwnerSegment owner) {
        int startIndex = owner.getOwner().map(OwnerSegment::getStartIndex).orElse(owner.getStartIndex());
        ColumnSegment result = new ColumnSegment(startIndex, segment.getStopIndex(), owner.getIdentifier());
        result.setNestedObjectAttributes(Collections.singletonList(segment.getIdentifier()));
        owner.getOwner().ifPresent(result::setOwner);
        return result;
    }
    
    private static Collection<TableSegmentBinderContext> getTableSegmentBinderContexts(final ColumnSegment segment, final SegmentType parentSegmentType, final SQLStatementBinderContext binderContext,
                                                                                       final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts,
                                                                                       final Multimap<CaseInsensitiveString, TableSegmentBinderContext> outerTableBinderContexts) {
        if (segment.getOwner().isPresent()) {
            return getTableBinderContextByOwner(segment.getOwner().get(), tableBinderContexts, outerTableBinderContexts, binderContext, parentSegmentType);
        }
        if (!binderContext.getJoinTableProjectionSegments().isEmpty() && isNeedUseJoinTableProjectionBind(segment, parentSegmentType, binderContext)) {
            return Collections.singleton(new SimpleTableSegmentBinderContext(binderContext.getJoinTableProjectionSegments(), TableSourceType.MIXED_TABLE));
        }
        return tableBinderContexts.values();
    }
    
    private static boolean isNeedUseJoinTableProjectionBind(final ColumnSegment segment, final SegmentType parentSegmentType, final SQLStatementBinderContext binderContext) {
        return SegmentType.PROJECTION == parentSegmentType || SegmentType.PREDICATE == parentSegmentType && binderContext.getUsingColumnNames().contains(segment.getIdentifier().getValue());
    }
    
    private static ColumnSegmentInfo getColumnSegmentInfo(final ColumnSegment segment, final SegmentType parentSegmentType, final Collection<TableSegmentBinderContext> tableBinderContexts,
                                                          final Multimap<CaseInsensitiveString, TableSegmentBinderContext> outerTableBinderContexts, final SQLStatementBinderContext binderContext) {
        Optional<ColumnSegment> valueVariableColumnSegment = findInputColumnSegmentByValueVariables(segment, parentSegmentType, binderContext.getSqlStatement().getVariableNames());
        if (valueVariableColumnSegment.isPresent()) {
            return new ColumnSegmentInfo(valueVariableColumnSegment.get(), TableSourceType.TEMPORARY_TABLE);
        }
        ColumnSegmentInfo result = isModelProjectionColumn(segment, parentSegmentType, binderContext.getModelColumnNames())
                ? new ColumnSegmentInfo(findInputColumnSegmentByModelColumns(segment, binderContext.getModelColumnNames()).orElse(null), TableSourceType.TEMPORARY_TABLE)
                : getInputInfoFromTableBinderContexts(tableBinderContexts, segment, parentSegmentType);
        if (isNotFoundInputColumn(result, segment) && SegmentType.ORDER_BY == parentSegmentType && null != binderContext.getOrderByFromTableBinderContexts()) {
            result = getInputInfoFromTableBinderContexts(binderContext.getOrderByFromTableBinderContexts().values(), segment, parentSegmentType);
        }
        if (isNotFoundInputColumn(result, segment)) {
            ColumnSegment inputColumnSegment = findInputColumnSegmentFromOuterTable(segment, parentSegmentType, binderContext, outerTableBinderContexts).orElse(null);
            result = new ColumnSegmentInfo(inputColumnSegment, null == inputColumnSegment ? TableSourceType.TEMPORARY_TABLE : inputColumnSegment.getColumnBoundInfo().getTableSourceType());
        }
        if (isNotFoundInputColumn(result, segment)) {
            ColumnSegment inputColumnSegment = findInputColumnSegmentFromExternalTables(segment, binderContext.getExternalTableBinderContexts()).orElse(null);
            result = new ColumnSegmentInfo(inputColumnSegment, null == inputColumnSegment ? TableSourceType.TEMPORARY_TABLE : inputColumnSegment.getColumnBoundInfo().getTableSourceType());
        }
        if (isNeedFindInputColumnByVariables(result, segment, binderContext.getSqlStatement().getVariableNames())) {
            result = new ColumnSegmentInfo(findInputColumnSegmentByVariables(segment, binderContext.getSqlStatement().getVariableNames()).orElse(null), TableSourceType.TEMPORARY_TABLE);
        }
        if (isNotFoundInputColumn(result, segment)) {
            result = new ColumnSegmentInfo(findInputColumnSegmentByPivotColumns(segment, binderContext.getPivotColumnNames()).orElse(null), TableSourceType.TEMPORARY_TABLE);
        }
        if (isNotFoundInputColumn(result, segment)) {
            result = new ColumnSegmentInfo(findInputColumnSegmentByModelColumns(segment, binderContext.getModelColumnNames()).orElse(null), TableSourceType.TEMPORARY_TABLE);
        }
        return result;
    }
    
    private static Optional<ColumnSegment> findInputColumnSegmentByValueVariables(final ColumnSegment segment, final SegmentType parentSegmentType, final Collection<String> variableNames) {
        return SegmentType.VALUES == parentSegmentType && !segment.getOwner().isPresent() ? findInputColumnSegmentByVariables(segment, variableNames) : Optional.empty();
    }
    
    private static boolean isModelProjectionColumn(final ColumnSegment segment, final SegmentType parentSegmentType, final Collection<String> modelColumnNames) {
        return SegmentType.PROJECTION == parentSegmentType && !segment.getOwner().isPresent() && modelColumnNames.contains(segment.getIdentifier().getValue());
    }
    
    private static Optional<ColumnSegment> findInputColumnSegmentByModelColumns(final ColumnSegment segment, final Collection<String> modelColumnNames) {
        return modelColumnNames.isEmpty() || !modelColumnNames.contains(segment.getIdentifier().getValue()) ? Optional.empty() : Optional.of(new ColumnSegment(0, 0, segment.getIdentifier()));
    }
    
    private static boolean isNotFoundInputColumn(final ColumnSegmentInfo segmentInfo, final ColumnSegment segment) {
        return !segmentInfo.getInputColumnSegment().isPresent() && !segment.getOwner().isPresent();
    }
    
    @HighFrequencyInvocation
    private static Optional<ColumnSegment> findInputColumnSegmentFromOuterTable(final ColumnSegment segment, final SegmentType parentSegmentType, final SQLStatementBinderContext binderContext,
                                                                                final Multimap<CaseInsensitiveString, TableSegmentBinderContext> outerTableBinderContexts) {
        IdentifierCasePolicy columnPolicy = IdentifierCasePolicyResolver.resolveProtocol(binderContext.getSqlStatement().getDatabaseType()).getPolicy(IdentifierScope.COLUMN);
        List<ProjectionSegment> sameLabelProjections = Collections.emptyList();
        boolean checkSameLabelAmbiguous = false;
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> scopeTableBinderContexts = outerTableBinderContexts;
        while (null != scopeTableBinderContexts) {
            ScopedTableSegmentBinderContexts scope = scopeTableBinderContexts instanceof ScopedTableSegmentBinderContexts ? (ScopedTableSegmentBinderContexts) scopeTableBinderContexts : null;
            boolean checkAmbiguous = null != scope && SegmentType.HAVING != parentSegmentType;
            List<ProjectionSegment> scopeProjections = null == scope
                    ? findProjectionSegments(scopeTableBinderContexts.values(), segment.getIdentifier(), columnPolicy)
                    : findProjectionSegments(scope, segment.getIdentifier(), columnPolicy);
            List<ProjectionSegment> matchedProjections = filterProjectionSegments(scopeProjections, segment.getIdentifier(), columnPolicy);
            if (!matchedProjections.isEmpty()) {
                return Optional.of(createColumnSegment(getVisibleProjectionSegment(matchedProjections, segment, parentSegmentType, checkAmbiguous)));
            }
            if (sameLabelProjections.isEmpty()) {
                sameLabelProjections = scopeProjections;
                checkSameLabelAmbiguous = checkAmbiguous;
            }
            scopeTableBinderContexts = null == scope ? null : scope.getOuterTableBinderContexts();
        }
        return sameLabelProjections.isEmpty()
                ? Optional.empty()
                : Optional.of(createColumnSegment(getVisibleProjectionSegment(sameLabelProjections, segment, parentSegmentType, checkSameLabelAmbiguous)));
    }
    
    @HighFrequencyInvocation
    private static List<ProjectionSegment> findProjectionSegments(final ScopedTableSegmentBinderContexts scope, final IdentifierValue column, final IdentifierCasePolicy columnPolicy) {
        return scope.isJoinUsingColumn(column.getValue())
                ? new ArrayList<>(scope.findJoinProjectionSegments(column.getValue()))
                : findProjectionSegments(scope.getCurrentScopeTableBinderContexts(), column, columnPolicy);
    }
    
    @HighFrequencyInvocation
    private static List<ProjectionSegment> findProjectionSegments(final Collection<TableSegmentBinderContext> tableBinderContexts, final IdentifierValue column,
                                                                  final IdentifierCasePolicy columnPolicy) {
        List<ProjectionSegment> result = new ArrayList<>(tableBinderContexts.size());
        for (TableSegmentBinderContext each : tableBinderContexts) {
            findProjectionSegment(each, column, columnPolicy).ifPresent(result::add);
        }
        return result;
    }
    
    @HighFrequencyInvocation
    private static Optional<ProjectionSegment> findProjectionSegment(final TableSegmentBinderContext tableBinderContext, final IdentifierValue column, final IdentifierCasePolicy columnPolicy) {
        Optional<ProjectionSegment> result = tableBinderContext.findProjectionSegmentByColumnLabel(column.getValue());
        if (!result.isPresent() || ProjectionSegmentIdentifierMatcher.matches(result.get(), column, columnPolicy)) {
            return result;
        }
        for (ProjectionSegment each : tableBinderContext.getProjectionSegments()) {
            if (ProjectionSegmentIdentifierMatcher.matches(each, column, columnPolicy)) {
                return Optional.of(each);
            }
        }
        return result;
    }
    
    @HighFrequencyInvocation
    private static List<ProjectionSegment> filterProjectionSegments(final List<ProjectionSegment> projectionSegments, final IdentifierValue column, final IdentifierCasePolicy columnPolicy) {
        List<ProjectionSegment> result = new ArrayList<>(projectionSegments.size());
        for (ProjectionSegment each : projectionSegments) {
            if (ProjectionSegmentIdentifierMatcher.matches(each, column, columnPolicy)) {
                result.add(each);
            }
        }
        return result;
    }
    
    @HighFrequencyInvocation
    private static ProjectionSegment getVisibleProjectionSegment(final List<ProjectionSegment> projectionSegments, final ColumnSegment segment, final SegmentType parentSegmentType,
                                                                 final boolean checkAmbiguous) {
        ShardingSpherePreconditions.checkState(!checkAmbiguous || 1 == projectionSegments.size(),
                () -> new AmbiguousColumnException(segment.getExpression(), SEGMENT_TYPE_MESSAGES.getOrDefault(parentSegmentType, UNKNOWN_SEGMENT_TYPE_MESSAGE)));
        return projectionSegments.get(projectionSegments.size() - 1);
    }
    
    private static Optional<ColumnSegment> findInputColumnSegmentFromExternalTables(final ColumnSegment segment,
                                                                                    final Multimap<CaseInsensitiveString, TableSegmentBinderContext> externalTableBinderContexts) {
        for (TableSegmentBinderContext each : externalTableBinderContexts.values()) {
            Optional<ProjectionSegment> result = each.findProjectionSegmentByColumnLabel(segment.getIdentifier().getValue());
            if (result.isPresent()) {
                return Optional.of(createColumnSegment(result.get()));
            }
        }
        return Optional.empty();
    }
    
    private static boolean isNeedFindInputColumnByVariables(final ColumnSegmentInfo segmentInfo, final ColumnSegment segment, final Collection<String> variableNames) {
        return !segmentInfo.getInputColumnSegment().isPresent() && (!segment.getOwner().isPresent() || isVariableOwner(segment, variableNames));
    }
    
    private static Optional<ColumnSegment> findInputColumnSegmentByPivotColumns(final ColumnSegment segment, final Collection<String> pivotColumnNames) {
        return pivotColumnNames.isEmpty() || !pivotColumnNames.contains(segment.getIdentifier().getValue()) ? Optional.empty() : Optional.of(new ColumnSegment(0, 0, segment.getIdentifier()));
    }
    
    private static boolean isUnparenthesizedFunction(final ColumnSegment segment, final SegmentType parentSegmentType, final SQLStatementBinderContext binderContext) {
        if (QuoteCharacter.NONE != segment.getIdentifier().getQuoteCharacter() || COLUMN_ONLY_SEGMENT_TYPES.contains(parentSegmentType)) {
            return false;
        }
        DialectFunctionOption functionOption = new DatabaseTypeRegistry(binderContext.getSqlStatement().getDatabaseType()).getDialectDatabaseMetaData().getFunctionOption();
        return functionOption.getUnparenthesizedFunctionNames().contains(segment.getIdentifier().getValue()) || isUnparenthesizedQualifiedFunction(segment, functionOption);
    }
    
    private static boolean isUnparenthesizedQualifiedFunction(final ColumnSegment segment, final DialectFunctionOption functionOption) {
        if (!segment.getOwner().isPresent() || segment.getOwner().get().getOwner().isPresent() || QuoteCharacter.NONE != segment.getOwner().get().getIdentifier().getQuoteCharacter()) {
            return false;
        }
        Collection<String> functionNames = functionOption.getUnparenthesizedQualifiedFunctionNames();
        return !functionNames.isEmpty() && functionNames.contains(segment.getOwner().get().getIdentifier().getValue() + '.' + segment.getIdentifier().getValue());
    }
    
    private static boolean isSkipColumnBind(final ColumnSegment segment, final DatabaseType databaseType, final Collection<TableSegmentBinderContext> tableBinderContexts,
                                            final Multimap<CaseInsensitiveString, TableSegmentBinderContext> outerTableBinderContexts,
                                            final Collection<TableSegmentBinderContext> localBinderContexts) {
        for (TableSegmentBinderContext each : tableBinderContexts) {
            if (each instanceof FunctionTableSegmentBinderContext) {
                return true;
            }
            if (each instanceof SimpleTableSegmentBinderContext) {
                SimpleTableSegmentBinderContext binderContext = (SimpleTableSegmentBinderContext) each;
                return binderContext.isContainsDBLink() || binderContext.isSkipColumnBind() && (!binderContext.getOriginalTableName().isPresent() || localBinderContexts.contains(each));
            }
        }
        return isSkipColumnBindByOuterTable(segment, databaseType, outerTableBinderContexts);
    }
    
    @HighFrequencyInvocation
    private static boolean isSkipColumnBindByOuterTable(final ColumnSegment segment, final DatabaseType databaseType,
                                                        final Multimap<CaseInsensitiveString, TableSegmentBinderContext> outerTableBinderContexts) {
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> scopeTableBinderContexts = outerTableBinderContexts;
        while (scopeTableBinderContexts instanceof ScopedTableSegmentBinderContexts) {
            ScopedTableSegmentBinderContexts scope = (ScopedTableSegmentBinderContexts) scopeTableBinderContexts;
            if (isSkipColumnBindByOuterScope(segment, databaseType, scope.getCurrentScopeTableBinderContexts())) {
                return true;
            }
            scopeTableBinderContexts = scope.getOuterTableBinderContexts();
        }
        return isSkipColumnBindByOuterScope(segment, databaseType, scopeTableBinderContexts.values());
    }
    
    private static boolean isSkipColumnBindByOuterScope(final ColumnSegment segment, final DatabaseType databaseType, final Collection<TableSegmentBinderContext> scopeTableBinderContexts) {
        for (TableSegmentBinderContext each : scopeTableBinderContexts) {
            if (each instanceof FunctionTableSegmentBinderContext && isApplicableFunctionTable(segment, databaseType, each)) {
                return true;
            }
            if (each instanceof SimpleTableSegmentBinderContext && isSkipMetadataValidate((SimpleTableSegmentBinderContext) each)) {
                return true;
            }
        }
        return false;
    }
    
    private static boolean isApplicableFunctionTable(final ColumnSegment segment, final DatabaseType databaseType, final TableSegmentBinderContext functionTableBinderContext) {
        if (!segment.getOwner().isPresent()) {
            return true;
        }
        OwnerSegment owner = segment.getOwner().get();
        Optional<IdentifierValue> functionTableName = functionTableBinderContext.getAliasOrTableName();
        return functionTableName.isPresent() && (ScopedTableSegmentBinderContexts.isSameIdentifier(functionTableName.get(), owner.getIdentifier(), databaseType)
                || owner.getOwner().isPresent() && functionTableName.get().getValue().equalsIgnoreCase(owner.getOwner().get().getIdentifier().getValue()));
    }
    
    private static boolean isSkipMetadataValidate(final SimpleTableSegmentBinderContext tableBinderContext) {
        return tableBinderContext.isContainsDBLink() || tableBinderContext.isSkipColumnBind() && !tableBinderContext.getOriginalTableName().isPresent();
    }
    
    private static OwnerSegment bindOwnerTableContext(final OwnerSegment owner, final ColumnSegment inputColumnSegment) {
        OwnerSegment result = new OwnerSegment(owner.getStartIndex(), owner.getStopIndex(), owner.getIdentifier());
        owner.getOwner().ifPresent(result::setOwner);
        owner.getTableBoundInfo().ifPresent(result::setTableBoundInfo);
        IdentifierValue originalDatabase = null == inputColumnSegment ? null : inputColumnSegment.getColumnBoundInfo().getOriginalDatabase();
        IdentifierValue originalSchema = null == inputColumnSegment ? null : inputColumnSegment.getColumnBoundInfo().getOriginalSchema();
        if (null != originalDatabase && null != originalSchema) {
            result.setTableBoundInfo(new TableSegmentBoundInfo(originalDatabase, originalSchema));
        }
        return result;
    }
    
    private static Collection<TableSegmentBinderContext> getTableBinderContextByOwner(final OwnerSegment owner, final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts,
                                                                                      final Multimap<CaseInsensitiveString, TableSegmentBinderContext> outerTableBinderContexts,
                                                                                      final SQLStatementBinderContext binderContext, final SegmentType parentSegmentType) {
        if (null == owner.getIdentifier().getValue()) {
            return Collections.emptyList();
        }
        CaseInsensitiveString ownerName = CaseInsensitiveString.of(owner.getIdentifier().getValue());
        DatabaseType databaseType = binderContext.getSqlStatement().getDatabaseType();
        Collection<TableSegmentBinderContext> localTableBinderContexts = tableBinderContexts.get(ownerName);
        if (localTableBinderContexts.isEmpty() && SegmentType.ORDER_BY == parentSegmentType && null != binderContext.getOrderByFromTableBinderContexts()) {
            localTableBinderContexts = binderContext.getOrderByFromTableBinderContexts().get(ownerName);
        }
        Collection<TableSegmentBinderContext> result = ScopedTableSegmentBinderContexts.getDeclaredTableBinderContexts(localTableBinderContexts, owner, databaseType);
        if (result.isEmpty()) {
            result = getOuterTableBinderContextByOwner(owner, ownerName, outerTableBinderContexts, databaseType);
        }
        if (!result.isEmpty()) {
            return result;
        }
        return localTableBinderContexts.isEmpty() ? binderContext.getExternalTableBinderContexts().get(ownerName) : localTableBinderContexts;
    }
    
    @HighFrequencyInvocation
    private static Collection<TableSegmentBinderContext> getOuterTableBinderContextByOwner(final OwnerSegment owner, final CaseInsensitiveString ownerName,
                                                                                           final Multimap<CaseInsensitiveString, TableSegmentBinderContext> outerTableBinderContexts,
                                                                                           final DatabaseType databaseType) {
        return outerTableBinderContexts instanceof ScopedTableSegmentBinderContexts
                ? ((ScopedTableSegmentBinderContexts) outerTableBinderContexts).getNearestScopeTableBinderContexts(owner, databaseType)
                : outerTableBinderContexts.get(ownerName);
    }
    
    private static ColumnSegment copy(final ColumnSegment segment) {
        ColumnSegment result = new ColumnSegment(segment.getStartIndex(), segment.getStopIndex(), segment.getIdentifier());
        result.setNestedObjectAttributes(segment.getNestedObjectAttributes());
        result.setVariable(segment.isVariable());
        segment.getLeftParentheses().ifPresent(result::setLeftParentheses);
        segment.getRightParentheses().ifPresent(result::setRightParentheses);
        return result;
    }
    
    private static ColumnSegmentInfo getInputInfoFromTableBinderContexts(final Collection<TableSegmentBinderContext> tableBinderContexts, final ColumnSegment segment,
                                                                         final SegmentType parentSegmentType) {
        ColumnSegment inputColumnSegment = null;
        TableSourceType tableSourceType = TableSourceType.TEMPORARY_TABLE;
        for (TableSegmentBinderContext each : tableBinderContexts) {
            Optional<ProjectionSegment> projectionSegment = each.findProjectionSegmentByColumnLabel(segment.getIdentifier().getValue());
            if (!projectionSegment.isPresent()) {
                continue;
            }
            if (projectionSegment.get() instanceof ColumnProjectionSegment) {
                ShardingSpherePreconditions.checkState(null == inputColumnSegment,
                        () -> new AmbiguousColumnException(segment.getExpression(), SEGMENT_TYPE_MESSAGES.getOrDefault(parentSegmentType, UNKNOWN_SEGMENT_TYPE_MESSAGE)));
            }
            inputColumnSegment = getColumnSegment(projectionSegment.get());
            tableSourceType = TableSourceType.MIXED_TABLE == each.getTableSourceType() ? getTableSourceTypeFromInputColumn(inputColumnSegment) : each.getTableSourceType();
            if (each instanceof SimpleTableSegmentBinderContext && ((SimpleTableSegmentBinderContext) each).isFromWithSegment()) {
                break;
            }
        }
        return null == inputColumnSegment ? UNBOUND_COLUMN_INFO : new ColumnSegmentInfo(inputColumnSegment, tableSourceType);
    }
    
    private static ColumnSegment getColumnSegment(final ProjectionSegment projectionSegment) {
        if (projectionSegment instanceof ColumnProjectionSegment) {
            return ((ColumnProjectionSegment) projectionSegment).getColumn();
        }
        if (projectionSegment instanceof ExpressionProjectionSegment) {
            Collection<ColumnSegment> returnedColumns = ColumnExtractor.extractReturnedColumns(((ExpressionProjectionSegment) projectionSegment).getExpr());
            if (1 == returnedColumns.size()) {
                return returnedColumns.iterator().next();
            }
        }
        if (projectionSegment instanceof SubqueryProjectionSegment && 1 == ((SubqueryProjectionSegment) projectionSegment).getSubquery().getSelect().getProjections().getProjections().size()) {
            return getColumnSegment(((SubqueryProjectionSegment) projectionSegment).getSubquery().getSelect().getProjections().getProjections().iterator().next());
        }
        return new ColumnSegment(0, 0, new IdentifierValue(projectionSegment.getColumnLabel()));
    }
    
    private static TableSourceType getTableSourceTypeFromInputColumn(final ColumnSegment inputColumnSegment) {
        return null == inputColumnSegment ? TableSourceType.TEMPORARY_TABLE : inputColumnSegment.getColumnBoundInfo().getTableSourceType();
    }
    
    private static ColumnSegment createColumnSegment(final ProjectionSegment projectionSegment) {
        if (projectionSegment instanceof ColumnProjectionSegment) {
            return ((ColumnProjectionSegment) projectionSegment).getColumn();
        }
        if (projectionSegment instanceof ParameterMarkerExpressionSegment) {
            ParameterMarkerExpressionSegment parameterMarker = (ParameterMarkerExpressionSegment) projectionSegment;
            ColumnSegment result = new ColumnSegment(0, 0, parameterMarker.getAlias().orElseGet(() -> new IdentifierValue(parameterMarker.getColumnLabel())));
            if (null != parameterMarker.getBoundInfo()) {
                result.setColumnBoundInfo(parameterMarker.getBoundInfo());
            }
            return result;
        }
        return new ColumnSegment(0, 0, new IdentifierValue(projectionSegment.getColumnLabel()));
    }
    
    private static Optional<ColumnSegment> findInputColumnSegmentByVariables(final ColumnSegment segment, final Collection<String> variableNames) {
        if (variableNames.isEmpty()) {
            return Optional.empty();
        }
        if (!segment.getOwner().isPresent() && containsVariableName(variableNames, segment.getIdentifier().getValue()) || isVariableOwner(segment, variableNames)) {
            return Optional.of(createVariableColumnSegment(segment));
        }
        return Optional.empty();
    }
    
    private static boolean isVariableOwner(final ColumnSegment segment, final Collection<String> variableNames) {
        return segment.getOwner().isPresent() && containsVariableName(variableNames, segment.getOwner().get().getIdentifier().getValue());
    }
    
    private static boolean containsVariableName(final Collection<String> variableNames, final String variableName) {
        for (String each : variableNames) {
            if (each.equalsIgnoreCase(variableName)) {
                return true;
            }
        }
        return false;
    }
    
    private static ColumnSegment createVariableColumnSegment(final ColumnSegment segment) {
        ColumnSegment result = copy(segment);
        segment.getOwner().ifPresent(result::setOwner);
        result.setVariable(true);
        return result;
    }
    
    /**
     * Bind using column segment.
     *
     * @param segment using column segment
     * @param parentSegmentType parent segment type
     * @param tableBinderContexts table binder contexts
     * @return bound using column segment
     */
    public static ColumnSegment bindUsingColumn(final ColumnSegment segment, final SegmentType parentSegmentType,
                                                final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts) {
        ColumnSegment result = copy(segment);
        List<ColumnSegmentInfo> usingColumnSegmentInfos = findUsingColumnSegmentInfos(tableBinderContexts.values(), segment.getIdentifier().getValue());
        ShardingSpherePreconditions.checkState(usingColumnSegmentInfos.size() >= 2,
                () -> new ColumnNotFoundException(segment.getExpression(), SEGMENT_TYPE_MESSAGES.getOrDefault(parentSegmentType, UNKNOWN_SEGMENT_TYPE_MESSAGE)));
        ColumnSegmentInfo usingColumnInputInfo = usingColumnSegmentInfos.get(0);
        ColumnSegmentInfo otherUsingColumnInputInfo = usingColumnSegmentInfos.get(1);
        result.setColumnBoundInfo(createColumnSegmentBoundInfo(segment, usingColumnInputInfo.getInputColumnSegment().orElse(null), usingColumnInputInfo.getTableSourceType()));
        result.setOtherUsingColumnBoundInfo(createColumnSegmentBoundInfo(segment, otherUsingColumnInputInfo.getInputColumnSegment().orElse(null), otherUsingColumnInputInfo.getTableSourceType()));
        return result;
    }
    
    private static List<ColumnSegmentInfo> findUsingColumnSegmentInfos(final Collection<TableSegmentBinderContext> tableBinderContexts, final String columnName) {
        List<ColumnSegmentInfo> result = new ArrayList<>(tableBinderContexts.size());
        for (TableSegmentBinderContext each : tableBinderContexts) {
            Optional<ProjectionSegment> projectionSegment = each.findProjectionSegmentByColumnLabel(columnName);
            if (!projectionSegment.isPresent()) {
                continue;
            }
            ColumnSegment columnSegment = projectionSegment.get() instanceof ColumnProjectionSegment ? ((ColumnProjectionSegment) projectionSegment.get()).getColumn() : null;
            result.add(new ColumnSegmentInfo(columnSegment, each.getTableSourceType()));
        }
        return result;
    }
    
    /**
     * Create column segment bound info.
     *
     * @param segment column segment
     * @param inputColumnSegment input column segment
     * @param tableSourceType table source type
     * @return created column segment bound info
     */
    public static ColumnSegmentBoundInfo createColumnSegmentBoundInfo(final ColumnSegment segment, final ColumnSegment inputColumnSegment, final TableSourceType tableSourceType) {
        ColumnSegmentBoundInfo inputBoundInfo = null == inputColumnSegment ? null : inputColumnSegment.getColumnBoundInfo();
        IdentifierValue segmentOriginalTable = segment.getColumnBoundInfo().getOriginalTable();
        IdentifierValue originalTable = null != inputColumnSegment && Strings.isNullOrEmpty(segmentOriginalTable.getValue()) ? inputBoundInfo.getOriginalTable() : segmentOriginalTable;
        IdentifierValue originalColumn = null == inputColumnSegment ? segment.getColumnBoundInfo().getOriginalColumn() : inputBoundInfo.getOriginalColumn();
        TableSegmentBoundInfo tableBoundInfo = null == inputColumnSegment ? new TableSegmentBoundInfo(null, null) : inputBoundInfo.getTableBoundInfo();
        ColumnSegmentBoundInfo result = new ColumnSegmentBoundInfo(tableBoundInfo, originalTable, originalColumn, tableSourceType);
        if (null != inputColumnSegment) {
            inputColumnSegment.getOwner().ifPresent(result::setOwner);
        }
        return result;
    }
    
    @RequiredArgsConstructor
    @Getter
    private static final class ColumnSegmentInfo {
        
        private final ColumnSegment inputColumnSegment;
        
        private final TableSourceType tableSourceType;
        
        Optional<ColumnSegment> getInputColumnSegment() {
            return Optional.ofNullable(inputColumnSegment);
        }
    }
}
