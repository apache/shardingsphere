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

package org.apache.shardingsphere.sharding.route.engine.condition.engine;

import com.cedarsoftware.util.CaseInsensitiveSet;
import com.google.common.collect.Range;
import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.binder.context.available.WhereContextAvailable;
import org.apache.shardingsphere.infra.binder.context.extractor.SQLStatementContextExtractor;
import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.SelectStatementContext;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.apache.shardingsphere.infra.exception.kernel.metadata.SchemaNotFoundException;
import org.apache.shardingsphere.infra.exception.kernel.metadata.TableNotFoundException;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.schema.HashColumn;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.sharding.exception.data.ShardingValueDataTypeException;
import org.apache.shardingsphere.sharding.route.engine.condition.AlwaysFalseShardingCondition;
import org.apache.shardingsphere.sharding.route.engine.condition.ShardingCondition;
import org.apache.shardingsphere.sharding.route.engine.condition.generator.ConditionValueGeneratorFactory;
import org.apache.shardingsphere.sharding.route.engine.condition.value.AlwaysFalseShardingConditionValue;
import org.apache.shardingsphere.sharding.route.engine.condition.value.ListShardingConditionValue;
import org.apache.shardingsphere.sharding.route.engine.condition.value.RangeShardingConditionValue;
import org.apache.shardingsphere.sharding.route.engine.condition.value.ShardingConditionValue;
import org.apache.shardingsphere.sharding.rule.ShardingRule;
import org.apache.shardingsphere.sharding.util.ShardingValueTypeConvertUtils;
import org.apache.shardingsphere.sql.parser.statement.core.extractor.ColumnExtractor;
import org.apache.shardingsphere.sql.parser.statement.core.extractor.ExpressionExtractor;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.combine.CombineSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.predicate.AndPredicate;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.predicate.WhereSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.bound.ColumnSegmentBoundInfo;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SubqueryTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.TableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.util.SafeNumberOperationUtils;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.apache.shardingsphere.timeservice.core.rule.TimestampServiceRule;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.Set;

/**
 * Sharding condition engine for where clause.
 */
@RequiredArgsConstructor
public final class WhereClauseShardingConditionEngine {
    
    private final ShardingSphereDatabase database;
    
    private final ShardingRule rule;
    
    private final TimestampServiceRule timestampServiceRule;
    
    /**
     * Create sharding conditions.
     *
     * @param sqlStatementContext SQL statement context
     * @param params SQL parameters
     * @return sharding conditions
     */
    public List<ShardingCondition> createShardingConditions(final SQLStatementContext sqlStatementContext, final List<Object> params) {
        if (!(sqlStatementContext instanceof WhereContextAvailable)) {
            return Collections.emptyList();
        }
        List<ShardingCondition> result = new ArrayList<>();
        for (WhereSegment each : SQLStatementContextExtractor.getAllWhereSegments(sqlStatementContext)) {
            result.addAll(createShardingConditions(each.getExpr(), params));
        }
        return result.isEmpty() || isAllCombinesConstrained(sqlStatementContext, result) ? result : Collections.emptyList();
    }
    
    private Collection<ShardingCondition> createShardingConditions(final ExpressionSegment expression, final List<Object> params) {
        Collection<AndPredicate> andPredicates = ExpressionExtractor.extractAndPredicates(expression);
        Collection<ShardingCondition> result = new LinkedList<>();
        for (AndPredicate each : andPredicates) {
            Map<HashColumn, Collection<ShardingConditionValue>> shardingConditionValues = createShardingConditionValueMap(each.getPredicates(), params);
            if (shardingConditionValues.isEmpty()) {
                return Collections.emptyList();
            }
            ShardingCondition shardingCondition = createShardingCondition(shardingConditionValues);
            // TODO remove startIndex when federation has perfect support for subquery
            shardingCondition.setStartIndex(expression.getStartIndex());
            result.add(shardingCondition);
        }
        return result;
    }
    
    private Map<HashColumn, Collection<ShardingConditionValue>> createShardingConditionValueMap(final Collection<ExpressionSegment> predicates, final List<Object> params) {
        Map<HashColumn, Collection<ShardingConditionValue>> result = new HashMap<>(predicates.size(), 1F);
        for (ExpressionSegment each : predicates) {
            for (ColumnSegment columnSegment : ColumnExtractor.extract(each)) {
                IdentifierValue originalTable = columnSegment.getColumnBoundInfo().getOriginalTable();
                String tableName = originalTable.getValue();
                Optional<String> shardingColumn = rule.findShardingColumn(columnSegment.getColumnBoundInfo().getOriginalColumn().getValue(), tableName);
                if (!shardingColumn.isPresent()) {
                    continue;
                }
                IdentifierValue originalSchema = columnSegment.getColumnBoundInfo().getOriginalSchema();
                ShardingSpherePreconditions.checkState(database.containsSchema(originalSchema), () -> new SchemaNotFoundException(originalSchema.getValue()));
                ShardingSphereSchema schema = database.getSchema(originalSchema);
                ShardingSpherePreconditions.checkState(schema.containsTable(originalTable), () -> new TableNotFoundException(tableName));
                HashColumn column = new HashColumn(shardingColumn.get(), tableName, schema.getTable(originalTable).getColumn(shardingColumn.get()).isCaseSensitive());
                Optional<ShardingConditionValue> shardingConditionValue = ConditionValueGeneratorFactory.generate(each, column, params, timestampServiceRule);
                if (!shardingConditionValue.isPresent()) {
                    continue;
                }
                result.computeIfAbsent(column, unused -> new LinkedList<>()).add(shardingConditionValue.get());
            }
        }
        return result;
    }
    
    private ShardingCondition createShardingCondition(final Map<HashColumn, Collection<ShardingConditionValue>> shardingConditionValues) {
        ShardingCondition result = new ShardingCondition();
        for (Entry<HashColumn, Collection<ShardingConditionValue>> entry : shardingConditionValues.entrySet()) {
            try {
                ShardingConditionValue shardingConditionValue = mergeShardingConditionValues(entry.getKey(), entry.getValue());
                if (shardingConditionValue instanceof AlwaysFalseShardingConditionValue) {
                    return new AlwaysFalseShardingCondition();
                }
                result.getValues().add(shardingConditionValue);
            } catch (final ClassCastException ignored) {
                throw new ShardingValueDataTypeException(entry.getKey());
            }
        }
        return result;
    }
    
    @SuppressWarnings({"unchecked", "rawtypes"})
    private ShardingConditionValue mergeShardingConditionValues(final HashColumn column, final Collection<ShardingConditionValue> shardingConditionValues) {
        Collection<Comparable<?>> listValue = null;
        Range<Comparable<?>> rangeValue = null;
        Set<Integer> parameterMarkerIndexes = new HashSet<>();
        for (ShardingConditionValue each : shardingConditionValues) {
            parameterMarkerIndexes.addAll(each.getParameterMarkerIndexes());
            if (each instanceof ListShardingConditionValue) {
                listValue = mergeListShardingValues(column, ((ListShardingConditionValue) each).getValues(), listValue);
                if (listValue.isEmpty()) {
                    return new AlwaysFalseShardingConditionValue();
                }
            } else if (each instanceof RangeShardingConditionValue) {
                try {
                    rangeValue = mergeRangeShardingValues(((RangeShardingConditionValue) each).getValueRange(), rangeValue);
                } catch (final IllegalArgumentException ex) {
                    return new AlwaysFalseShardingConditionValue();
                }
            }
        }
        if (null == listValue) {
            return new RangeShardingConditionValue<>(column.getName(), column.getTableName(), rangeValue, new ArrayList<>(parameterMarkerIndexes));
        }
        if (null == rangeValue) {
            return new ListShardingConditionValue<>(column.getName(), column.getTableName(), listValue, new ArrayList<>(parameterMarkerIndexes));
        }
        listValue = mergeListAndRangeShardingValues(listValue, rangeValue);
        return listValue.isEmpty() ? new AlwaysFalseShardingConditionValue()
                : new ListShardingConditionValue<>(column.getName(), column.getTableName(), listValue, new ArrayList<>(parameterMarkerIndexes));
    }
    
    @HighFrequencyInvocation
    private Collection<Comparable<?>> mergeListShardingValues(final HashColumn column, final Collection<Comparable<?>> value1, final Collection<Comparable<?>> value2) {
        if (null == value2) {
            return value1;
        }
        if (areAllNumbers(value1) && areAllNumbers(value2)) {
            if (isSameType(value1, value2)) {
                value1.retainAll(value2);
                return value1;
            }
            Set<Comparable<?>> normalizedValue2 = new HashSet<>(value2.size(), 1F);
            for (Comparable<?> each : value2) {
                normalizedValue2.add(normalizeNumber(each));
            }
            value1.removeIf(each -> !normalizedValue2.contains(normalizeNumber(each)));
            return value1;
        }
        Collection<Comparable<?>> convertedValue2 = value2;
        if (!value1.isEmpty() && !value2.isEmpty() && isDifferentType(value1, value2)) {
            convertedValue2 = ShardingValueTypeConvertUtils.convertCollectionType(value2, value1.iterator().next().getClass());
        }
        if (column.isCaseSensitive()) {
            value1.retainAll(convertedValue2);
            return value1;
        }
        Collection<Comparable<?>> caseInSensitiveValue1 = new CaseInsensitiveSet<>(value1);
        Collection<Comparable<?>> caseInSensitiveValue2 = new CaseInsensitiveSet<>(convertedValue2);
        caseInSensitiveValue1.retainAll(caseInSensitiveValue2);
        return caseInSensitiveValue1;
    }
    
    private boolean areAllNumbers(final Collection<Comparable<?>> values) {
        for (Comparable<?> each : values) {
            if (!(each instanceof Number)) {
                return false;
            }
        }
        return true;
    }
    
    private boolean isSameType(final Collection<Comparable<?>> value1, final Collection<Comparable<?>> value2) {
        if (value1.isEmpty() || value2.isEmpty()) {
            return true;
        }
        Class<?> valueType = value1.iterator().next().getClass();
        for (Comparable<?> each : value1) {
            if (valueType != each.getClass()) {
                return false;
            }
        }
        for (Comparable<?> each : value2) {
            if (valueType != each.getClass()) {
                return false;
            }
        }
        return true;
    }
    
    private Comparable<?> normalizeNumber(final Comparable<?> value) {
        Number number = (Number) value;
        if (!isFiniteNumber(number)) {
            return number.doubleValue();
        }
        BigDecimal result = ShardingValueTypeConvertUtils.convertToTargetType(value, BigDecimal.class);
        return result.stripTrailingZeros();
    }
    
    private boolean isFiniteNumber(final Number value) {
        return (!(value instanceof Double) || Double.isFinite(value.doubleValue())) && (!(value instanceof Float) || Float.isFinite(value.floatValue()));
    }
    
    private boolean isDifferentType(final Collection<Comparable<?>> value1, final Collection<Comparable<?>> value2) {
        return value1.iterator().next().getClass() != value2.iterator().next().getClass();
    }
    
    private Range<Comparable<?>> mergeRangeShardingValues(final Range<Comparable<?>> value1, final Range<Comparable<?>> value2) {
        return null == value2 ? value1 : SafeNumberOperationUtils.safeIntersection(value1, value2);
    }
    
    private Collection<Comparable<?>> mergeListAndRangeShardingValues(final Collection<Comparable<?>> listValue, final Range<Comparable<?>> rangeValue) {
        Collection<Comparable<?>> result = new LinkedList<>();
        for (Comparable<?> each : listValue) {
            if (SafeNumberOperationUtils.safeContains(rangeValue, each)) {
                result.add(each);
            }
        }
        return result;
    }
    
    @HighFrequencyInvocation
    private boolean isAllCombinesConstrained(final SQLStatementContext sqlStatementContext, final Collection<ShardingCondition> shardingConditions) {
        if (sqlStatementContext instanceof SelectStatementContext) {
            return isAllCombinesConstrained((SelectStatementContext) sqlStatementContext, shardingConditions, false);
        }
        for (SelectStatementContext each : SQLStatementContextExtractor.getAllSubqueryContexts(sqlStatementContext)) {
            if (each.isContainsCombine() && !isConstrained(each, shardingConditions)) {
                return false;
            }
        }
        return true;
    }
    
    private boolean isAllCombinesConstrained(final SelectStatementContext selectStatementContext, final Collection<ShardingCondition> shardingConditions, final boolean constrainedByOuter) {
        if (selectStatementContext.isContainsCombine() && !constrainedByOuter && !isConstrained(selectStatementContext, shardingConditions)) {
            return false;
        }
        for (SelectStatementContext each : selectStatementContext.getSubqueryContexts().values()) {
            boolean constrained = selectStatementContext.isContainsCombine() || each.isContainsCombine() && isConstrainedByOuterCondition(selectStatementContext, each, shardingConditions);
            if (!isAllCombinesConstrained(each, shardingConditions, constrained)) {
                return false;
            }
        }
        return true;
    }
    
    private boolean isConstrained(final SelectStatementContext selectStatementContext, final Collection<ShardingCondition> shardingConditions) {
        if (!selectStatementContext.isContainsCombine()) {
            return isContainsShardingCondition(selectStatementContext, shardingConditions)
                    || rule.getShardingLogicTableNames(selectStatementContext.getTablesContext().getTableNames()).isEmpty();
        }
        CombineSegment combine = selectStatementContext.getSqlStatement().getCombine().get();
        SelectStatementContext left = selectStatementContext.getSubqueryContexts().get(combine.getLeft().getStartIndex());
        SelectStatementContext right = selectStatementContext.getSubqueryContexts().get(combine.getRight().getStartIndex());
        switch (combine.getCombineType()) {
            case UNION:
            case UNION_ALL:
                return isConstrained(left, shardingConditions) && isConstrained(right, shardingConditions);
            case INTERSECT:
            case INTERSECT_ALL:
                return isConstrained(left, shardingConditions) || isConstrained(right, shardingConditions);
            default:
                return isConstrained(left, shardingConditions);
        }
    }
    
    private boolean isContainsShardingCondition(final SelectStatementContext selectStatementContext, final Collection<ShardingCondition> shardingConditions) {
        for (WhereSegment each : SQLStatementContextExtractor.getAllWhereSegments(selectStatementContext)) {
            if (!getShardingConditions(each, shardingConditions).isEmpty()) {
                return true;
            }
        }
        return false;
    }
    
    private Collection<ShardingCondition> getShardingConditions(final WhereSegment whereSegment, final Collection<ShardingCondition> shardingConditions) {
        Collection<ShardingCondition> result = new LinkedList<>();
        for (ShardingCondition each : shardingConditions) {
            if (whereSegment.getExpr().getStartIndex() == each.getStartIndex()) {
                result.add(each);
            }
        }
        return result;
    }
    
    private boolean isConstrainedByOuterCondition(final SelectStatementContext outerContext, final SelectStatementContext combineContext, final Collection<ShardingCondition> shardingConditions) {
        TableSegment from = outerContext.getSqlStatement().getFrom().orElse(null);
        if (!(from instanceof SubqueryTableSegment) || combineContext != outerContext.getSubqueryContexts().get(((SubqueryTableSegment) from).getSubquery().getStartIndex())) {
            return false;
        }
        for (WhereSegment each : outerContext.getWhereSegments()) {
            Collection<ShardingCondition> outerShardingConditions = getShardingConditions(each, shardingConditions);
            if (!outerShardingConditions.isEmpty() && isConstrainAllBranches(combineContext, outerShardingConditions)) {
                return true;
            }
        }
        return false;
    }
    
    private boolean isConstrainAllBranches(final SelectStatementContext combineContext, final Collection<ShardingCondition> shardingConditions) {
        for (ShardingCondition each : shardingConditions) {
            if (!isConstrainAllBranches(combineContext, each)) {
                return false;
            }
        }
        return true;
    }
    
    private boolean isConstrainAllBranches(final SelectStatementContext combineContext, final ShardingCondition shardingCondition) {
        for (ShardingConditionValue each : shardingCondition.getValues()) {
            if (isShardingColumnOfAllBranches(combineContext, each)) {
                return true;
            }
        }
        return false;
    }
    
    private boolean isShardingColumnOfAllBranches(final SelectStatementContext combineContext, final ShardingConditionValue shardingConditionValue) {
        for (int i = 1; i <= combineContext.getProjectionsContext().getExpandProjections().size(); i++) {
            Optional<ColumnSegmentBoundInfo> columnBoundInfo = combineContext.findColumnBoundInfo(i);
            if (columnBoundInfo.isPresent() && shardingConditionValue.getTableName().equalsIgnoreCase(columnBoundInfo.get().getOriginalTable().getValue())
                    && shardingConditionValue.getColumnName().equalsIgnoreCase(columnBoundInfo.get().getOriginalColumn().getValue()) && isShardingColumnOfAllBranches(combineContext, i)) {
                return true;
            }
        }
        return false;
    }
    
    private boolean isShardingColumnOfAllBranches(final SelectStatementContext selectStatementContext, final int columnIndex) {
        if (selectStatementContext.isContainsCombine()) {
            CombineSegment combine = selectStatementContext.getSqlStatement().getCombine().get();
            return isShardingColumnOfAllBranches(selectStatementContext.getSubqueryContexts().get(combine.getLeft().getStartIndex()), columnIndex)
                    && isShardingColumnOfAllBranches(selectStatementContext.getSubqueryContexts().get(combine.getRight().getStartIndex()), columnIndex);
        }
        return selectStatementContext.findColumnBoundInfo(columnIndex)
                .flatMap(optional -> rule.findShardingColumn(optional.getOriginalColumn().getValue(), optional.getOriginalTable().getValue())).isPresent();
    }
}
