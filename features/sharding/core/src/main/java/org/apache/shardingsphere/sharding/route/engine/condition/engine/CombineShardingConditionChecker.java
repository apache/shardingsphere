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

import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.impl.ColumnProjection;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.SelectStatementContext;
import org.apache.shardingsphere.infra.metadata.database.schema.HashColumn;
import org.apache.shardingsphere.sharding.api.config.strategy.sharding.NoneShardingStrategyConfiguration;
import org.apache.shardingsphere.sharding.api.config.strategy.sharding.ShardingStrategyConfiguration;
import org.apache.shardingsphere.sharding.api.config.strategy.sharding.StandardShardingStrategyConfiguration;
import org.apache.shardingsphere.sharding.route.engine.condition.generator.ConditionValueGeneratorFactory;
import org.apache.shardingsphere.sharding.rule.ShardingRule;
import org.apache.shardingsphere.sharding.rule.ShardingTable;
import org.apache.shardingsphere.sql.parser.statement.core.enums.CombineType;
import org.apache.shardingsphere.sql.parser.statement.core.enums.JoinType;
import org.apache.shardingsphere.sql.parser.statement.core.enums.LogicalOperator;
import org.apache.shardingsphere.sql.parser.statement.core.extractor.ColumnExtractor;
import org.apache.shardingsphere.sql.parser.statement.core.extractor.WhereExtractor;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.combine.CombineSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.BinaryOperationExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.InExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.SimpleExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.subquery.SubqueryExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.AggregationDistinctProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.AggregationProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ColumnProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ExpressionProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ShorthandProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.predicate.WhereSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.bound.ColumnSegmentBoundInfo;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.JoinTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SubqueryTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.TableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.apache.shardingsphere.timeservice.core.rule.TimestampServiceRule;

import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Optional;

/**
 * Combine sharding condition checker.
 *
 * <p>Sharding conditions of all combine branches are pooled for routing, so a branch without its own condition only reads the data nodes of the other branches.
 * Such a statement needs full route, but only if the results of all data nodes can be merged into the right result.</p>
 */
@HighFrequencyInvocation
@RequiredArgsConstructor
public final class CombineShardingConditionChecker {
    
    private final ShardingRule rule;
    
    private final TimestampServiceRule timestampServiceRule;
    
    private final List<Object> params;
    
    /**
     * Judge whether select statement needs full route instead of pooled sharding conditions.
     *
     * @param selectStatementContext select statement context
     * @return whether select statement needs full route or not
     */
    public boolean isNeedFullRoute(final SelectStatementContext selectStatementContext) {
        return isContainsCombine(selectStatementContext) && !isConstrained(selectStatementContext, 0) && isSupportFullRoute(selectStatementContext);
    }
    
    private boolean isContainsCombine(final SelectStatementContext selectStatementContext) {
        if (selectStatementContext.isContainsCombine()) {
            return true;
        }
        for (SelectStatementContext each : selectStatementContext.getSubqueryContexts().values()) {
            if (isContainsCombine(each)) {
                return true;
            }
        }
        return false;
    }
    
    private boolean isConstrained(final SelectStatementContext selectStatementContext, final int constrainedColumnIndex) {
        if (selectStatementContext.isContainsCombine()) {
            return isCombineConstrained(selectStatementContext, constrainedColumnIndex);
        }
        if (rule.getShardingLogicTableNames(selectStatementContext.getTablesContext().getTableNames()).isEmpty()) {
            return true;
        }
        return isConstrainedByProjection(selectStatementContext, constrainedColumnIndex) || isConstrainedByPredicate(selectStatementContext);
    }
    
    private boolean isCombineConstrained(final SelectStatementContext selectStatementContext, final int constrainedColumnIndex) {
        SelectStatementContext left = getLeftBranch(selectStatementContext);
        SelectStatementContext right = getRightBranch(selectStatementContext);
        switch (getCombine(selectStatementContext).getCombineType()) {
            case UNION:
            case UNION_ALL:
                return isConstrained(left, constrainedColumnIndex) && isConstrained(right, constrainedColumnIndex);
            case INTERSECT:
            case INTERSECT_ALL:
                return isConstrained(left, constrainedColumnIndex) || isConstrained(right, constrainedColumnIndex);
            default:
                return isConstrained(left, constrainedColumnIndex);
        }
    }
    
    private SelectStatementContext getLeftBranch(final SelectStatementContext selectStatementContext) {
        return selectStatementContext.getSubqueryContexts().get(getCombine(selectStatementContext).getLeft().getStartIndex());
    }
    
    private CombineSegment getCombine(final SelectStatementContext selectStatementContext) {
        return selectStatementContext.getSqlStatement().getCombine().get();
    }
    
    private SelectStatementContext getRightBranch(final SelectStatementContext selectStatementContext) {
        return selectStatementContext.getSubqueryContexts().get(getCombine(selectStatementContext).getRight().getStartIndex());
    }
    
    private boolean isConstrainedByProjection(final SelectStatementContext selectStatementContext, final int constrainedColumnIndex) {
        Optional<ColumnProjection> projection = 0 == constrainedColumnIndex ? Optional.empty() : selectStatementContext.getProjectionsContext().findColumnProjection(constrainedColumnIndex);
        if (projection.isPresent()) {
            return isConstrainedByColumn(selectStatementContext, projection.get().getName().getValue(), projection.get().getColumnBoundInfo());
        }
        Optional<SelectStatementContext> derivedTable = findDerivedTable(selectStatementContext);
        return derivedTable.isPresent() && isConstrained(derivedTable.get(), 0);
    }
    
    private boolean isConstrainedByColumn(final SelectStatementContext selectStatementContext, final String columnName, final ColumnSegmentBoundInfo columnBoundInfo) {
        Optional<SelectStatementContext> derivedTable = findDerivedTable(selectStatementContext);
        return derivedTable.isPresent()
                ? isConstrained(derivedTable.get(), derivedTable.get().getProjectionsContext().getColumnLabelAndIndexMap().getOrDefault(columnName, 0))
                : rule.findShardingColumn(columnBoundInfo.getOriginalColumn().getValue(), columnBoundInfo.getOriginalTable().getValue()).isPresent();
    }
    
    private Optional<SelectStatementContext> findDerivedTable(final SelectStatementContext selectStatementContext) {
        TableSegment from = selectStatementContext.getSqlStatement().getFrom().orElse(null);
        return from instanceof SubqueryTableSegment ? Optional.of(selectStatementContext.getSubqueryContexts().get(((SubqueryTableSegment) from).getSubquery().getStartIndex())) : Optional.empty();
    }
    
    private boolean isConstrainedByPredicate(final SelectStatementContext selectStatementContext) {
        SelectStatement selectStatement = selectStatementContext.getSqlStatement();
        if (selectStatement.getWhere().isPresent() && isConstrainedByExpression(selectStatementContext, selectStatement.getWhere().get().getExpr())) {
            return true;
        }
        for (WhereSegment each : WhereExtractor.extractJoinWhereSegments(selectStatement)) {
            if (isConstrainedByExpression(selectStatementContext, each.getExpr())) {
                return true;
            }
        }
        return false;
    }
    
    private boolean isConstrainedByExpression(final SelectStatementContext selectStatementContext, final ExpressionSegment expression) {
        Optional<LogicalOperator> logicalOperator = findLogicalOperator(expression);
        if (logicalOperator.isPresent()) {
            boolean leftConstrained = isConstrainedByExpression(selectStatementContext, ((BinaryOperationExpression) expression).getLeft());
            boolean rightConstrained = isConstrainedByExpression(selectStatementContext, ((BinaryOperationExpression) expression).getRight());
            return LogicalOperator.AND == logicalOperator.get() ? leftConstrained || rightConstrained : leftConstrained && rightConstrained;
        }
        for (ColumnSegment each : ColumnExtractor.extract(expression)) {
            if (isShardingPredicate(expression, each.getColumnBoundInfo()) && isConstrainedByColumn(selectStatementContext, each.getIdentifier().getValue(), each.getColumnBoundInfo())) {
                return true;
            }
        }
        Optional<SelectStatementContext> inSubquery = findColocatedInSubquery(selectStatementContext, expression);
        return inSubquery.isPresent() && !((InExpression) expression).isNot() && isConstrained(inSubquery.get(), 0);
    }
    
    private Optional<LogicalOperator> findLogicalOperator(final ExpressionSegment expression) {
        return expression instanceof BinaryOperationExpression ? LogicalOperator.valueFrom(((BinaryOperationExpression) expression).getOperator()) : Optional.empty();
    }
    
    private boolean isShardingPredicate(final ExpressionSegment predicate, final ColumnSegmentBoundInfo columnBoundInfo) {
        String tableName = columnBoundInfo.getOriginalTable().getValue();
        Optional<String> shardingColumn = rule.findShardingColumn(columnBoundInfo.getOriginalColumn().getValue(), tableName);
        return shardingColumn.isPresent() && ConditionValueGeneratorFactory.generate(predicate, new HashColumn(shardingColumn.get(), tableName, false), params, timestampServiceRule).isPresent();
    }
    
    private Optional<SelectStatementContext> findColocatedInSubquery(final SelectStatementContext selectStatementContext, final ExpressionSegment expression) {
        if (!(expression instanceof InExpression) || !(((InExpression) expression).getLeft() instanceof ColumnSegment)
                || !(((InExpression) expression).getRight() instanceof SubqueryExpressionSegment) || findDerivedTable(selectStatementContext).isPresent()) {
            return Optional.empty();
        }
        SelectStatementContext result = selectStatementContext.getSubqueryContexts().get(((SubqueryExpressionSegment) ((InExpression) expression).getRight()).getSubquery().getStartIndex());
        Collection<ColumnSegmentBoundInfo> columns = new LinkedList<>();
        columns.add(((ColumnSegment) ((InExpression) expression).getLeft()).getColumnBoundInfo());
        return extractOriginalColumns(columns, result, 1) && isColocated(columns) ? Optional.of(result) : Optional.empty();
    }
    
    private boolean extractOriginalColumns(final Collection<ColumnSegmentBoundInfo> originalColumns, final SelectStatementContext selectStatementContext, final int columnIndex) {
        if (selectStatementContext.isContainsCombine()) {
            return extractOriginalColumns(originalColumns, getLeftBranch(selectStatementContext), columnIndex)
                    && extractOriginalColumns(originalColumns, getRightBranch(selectStatementContext), columnIndex);
        }
        Optional<ColumnProjection> projection = selectStatementContext.getProjectionsContext().findColumnProjection(columnIndex);
        if (!projection.isPresent() || selectStatementContext.isContainsJoinQuery()) {
            return false;
        }
        Optional<SelectStatementContext> derivedTable = findDerivedTable(selectStatementContext);
        if (derivedTable.isPresent()) {
            Integer derivedColumnIndex = derivedTable.get().getProjectionsContext().getColumnLabelAndIndexMap().get(projection.get().getName().getValue());
            return null != derivedColumnIndex && extractOriginalColumns(originalColumns, derivedTable.get(), derivedColumnIndex);
        }
        originalColumns.add(projection.get().getColumnBoundInfo());
        return true;
    }
    
    private boolean isColocated(final Collection<ColumnSegmentBoundInfo> originalColumns) {
        Collection<String> tableNames = new HashSet<>(originalColumns.size(), 1F);
        for (ColumnSegmentBoundInfo each : originalColumns) {
            if (!isOnlyShardingColumn(each.getOriginalTable().getValue(), each.getOriginalColumn().getValue())) {
                return false;
            }
            tableNames.add(each.getOriginalTable().getValue());
        }
        return isSameRouteTables(tableNames);
    }
    
    private boolean isOnlyShardingColumn(final String tableName, final String columnName) {
        if (!rule.findShardingColumn(columnName, tableName).isPresent()) {
            return false;
        }
        ShardingTable shardingTable = rule.getShardingTable(tableName);
        return isOnlyShardingColumn(rule.getDatabaseShardingStrategyConfiguration(shardingTable), columnName)
                && isOnlyShardingColumn(rule.getTableShardingStrategyConfiguration(shardingTable), columnName);
    }
    
    private boolean isOnlyShardingColumn(final ShardingStrategyConfiguration shardingStrategyConfig, final String columnName) {
        if (shardingStrategyConfig instanceof StandardShardingStrategyConfiguration) {
            String shardingColumn = ((StandardShardingStrategyConfiguration) shardingStrategyConfig).getShardingColumn();
            return columnName.equalsIgnoreCase(null == shardingColumn ? rule.getDefaultShardingColumn() : shardingColumn);
        }
        return shardingStrategyConfig instanceof NoneShardingStrategyConfiguration;
    }
    
    private boolean isSameRouteTables(final Collection<String> shardingTableNames) {
        return 1 == shardingTableNames.size() || rule.isAllConfigBindingTables(shardingTableNames);
    }
    
    private boolean isSupportFullRoute(final SelectStatementContext selectStatementContext) {
        boolean distinct = selectStatementContext.isContainsCombine() && CombineType.UNION == getCombine(selectStatementContext).getCombineType();
        if (selectStatementContext.getSqlStatement().getWith().isPresent()
                || !distinct && !isSameRouteTables(rule.getShardingLogicTableNames(selectStatementContext.getTablesContext().getTableNames()))) {
            return false;
        }
        return selectStatementContext.isContainsCombine() ? isCombineMergeable(selectStatementContext, distinct) : isSelectMergeable(selectStatementContext, false, true);
    }
    
    private boolean isCombineMergeable(final SelectStatementContext selectStatementContext, final boolean distinct) {
        SelectStatementContext left = getLeftBranch(selectStatementContext);
        SelectStatementContext right = getRightBranch(selectStatementContext);
        CombineType combineType = getCombine(selectStatementContext).getCombineType();
        if (CombineType.UNION_ALL == combineType || CombineType.UNION == combineType && distinct) {
            return isMergeable(left, distinct) && isMergeable(right, distinct);
        }
        return isMergeable(left, false) && isMergeable(right, false) && isContainsColocatedColumn(selectStatementContext);
    }
    
    private boolean isMergeable(final SelectStatementContext selectStatementContext, final boolean distinct) {
        if (selectStatementContext.getPaginationContext().isHasPagination() || selectStatementContext.getSqlStatement().getWith().isPresent()) {
            return false;
        }
        return selectStatementContext.isContainsCombine() ? isCombineMergeable(selectStatementContext, distinct) : isSelectMergeable(selectStatementContext, distinct, false);
    }
    
    private boolean isSelectMergeable(final SelectStatementContext selectStatementContext, final boolean distinct, final boolean aggregationAllowed) {
        return isMergeableClauses(selectStatementContext.getSqlStatement(), aggregationAllowed)
                && isMergeableProjections(selectStatementContext.getSqlStatement(), aggregationAllowed) && isMergeableTables(selectStatementContext, distinct);
    }
    
    private boolean isMergeableClauses(final SelectStatement selectStatement, final boolean aggregationAllowed) {
        return !selectStatement.getProjections().isDistinctRow() && !selectStatement.getHaving().isPresent() && !selectStatement.getHierarchicalQuery().isPresent()
                && !selectStatement.getModel().isPresent() && selectStatement.getValues().isEmpty() && (aggregationAllowed || !selectStatement.getGroupBy().isPresent());
    }
    
    private boolean isMergeableProjections(final SelectStatement selectStatement, final boolean aggregationAllowed) {
        for (ProjectionSegment each : selectStatement.getProjections().getProjections()) {
            if (!isRowProjection(each) && !(aggregationAllowed && isMergeableAggregation(each))) {
                return false;
            }
        }
        return true;
    }
    
    private boolean isRowProjection(final ProjectionSegment projection) {
        return projection instanceof ColumnProjectionSegment || projection instanceof ShorthandProjectionSegment
                || projection instanceof ExpressionProjectionSegment && isRowExpression(((ExpressionProjectionSegment) projection).getExpr());
    }
    
    private boolean isRowExpression(final ExpressionSegment expression) {
        if (expression instanceof BinaryOperationExpression) {
            return isRowExpression(((BinaryOperationExpression) expression).getLeft()) && isRowExpression(((BinaryOperationExpression) expression).getRight());
        }
        return expression instanceof ColumnSegment || expression instanceof SimpleExpressionSegment;
    }
    
    private boolean isMergeableAggregation(final ProjectionSegment projection) {
        return projection instanceof AggregationProjectionSegment && !(projection instanceof AggregationDistinctProjectionSegment)
                && !((AggregationProjectionSegment) projection).getWindow().isPresent();
    }
    
    private boolean isMergeableTables(final SelectStatementContext selectStatementContext, final boolean distinct) {
        Optional<SelectStatementContext> derivedTable = findDerivedTable(selectStatementContext);
        if (derivedTable.isPresent()) {
            return 1 == selectStatementContext.getSubqueryContexts().size() && isMergeable(derivedTable.get(), distinct);
        }
        if (selectStatementContext.getSubqueryContexts().size() != getMergeableSubqueryCount(selectStatementContext)) {
            return false;
        }
        Collection<String> tableNames = selectStatementContext.getTablesContext().getTableNames();
        Collection<String> shardingTableNames = rule.getShardingLogicTableNames(tableNames);
        if (shardingTableNames.isEmpty()) {
            return distinct;
        }
        TableSegment from = selectStatementContext.getSqlStatement().getFrom().orElse(null);
        if (!(from instanceof JoinTableSegment)) {
            return from instanceof SimpleTableSegment;
        }
        return (shardingTableNames.size() == tableNames.size() || 1 == rule.getDataSourceNames().size() && isInnerJoin(from))
                && (1 == getShardingTableCount(selectStatementContext) || rule.isBindingTablesUseShardingColumnsJoin(selectStatementContext, shardingTableNames));
    }
    
    private int getMergeableSubqueryCount(final SelectStatementContext selectStatementContext) {
        Optional<WhereSegment> where = selectStatementContext.getSqlStatement().getWhere();
        return where.isPresent() ? getMergeableSubqueryCount(selectStatementContext, where.get().getExpr()) : 0;
    }
    
    private int getMergeableSubqueryCount(final SelectStatementContext selectStatementContext, final ExpressionSegment expression) {
        if (findLogicalOperator(expression).isPresent()) {
            return getMergeableSubqueryCount(selectStatementContext, ((BinaryOperationExpression) expression).getLeft())
                    + getMergeableSubqueryCount(selectStatementContext, ((BinaryOperationExpression) expression).getRight());
        }
        Optional<SelectStatementContext> inSubquery = findColocatedInSubquery(selectStatementContext, expression);
        return inSubquery.isPresent() && isMergeable(inSubquery.get(), true) ? 1 : 0;
    }
    
    private boolean isInnerJoin(final TableSegment table) {
        if (!(table instanceof JoinTableSegment)) {
            return true;
        }
        JoinTableSegment joinTable = (JoinTableSegment) table;
        boolean innerJoin = JoinType.INNER.name().equals(joinTable.getJoinType()) || JoinType.CROSS.name().equals(joinTable.getJoinType()) || JoinType.COMMA.name().equals(joinTable.getJoinType());
        return innerJoin && isInnerJoin(joinTable.getLeft()) && isInnerJoin(joinTable.getRight());
    }
    
    private int getShardingTableCount(final SelectStatementContext selectStatementContext) {
        int result = 0;
        for (SimpleTableSegment each : selectStatementContext.getTablesContext().getSimpleTables()) {
            if (rule.isShardingTable(each.getTableName().getIdentifier().getValue())) {
                result++;
            }
        }
        return result;
    }
    
    private boolean isContainsColocatedColumn(final SelectStatementContext selectStatementContext) {
        for (int columnIndex = 1; columnIndex <= selectStatementContext.getProjectionsContext().getExpandProjections().size(); columnIndex++) {
            Collection<ColumnSegmentBoundInfo> columns = new LinkedList<>();
            if (extractOriginalColumns(columns, selectStatementContext, columnIndex) && isColocated(columns)) {
                return true;
            }
        }
        return false;
    }
}
