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

package org.apache.shardingsphere.sharding.route.engine.checker.dml;

import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.config.props.ConfigurationProperties;
import org.apache.shardingsphere.infra.datanode.DataNode;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.apache.shardingsphere.infra.exception.generic.UnsupportedSQLOperationException;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.route.context.RouteContext;
import org.apache.shardingsphere.infra.route.context.RouteUnit;
import org.apache.shardingsphere.infra.session.query.QueryContext;
import org.apache.shardingsphere.sharding.exception.syntax.SelectMultipleDataSourcesWithCombineException;
import org.apache.shardingsphere.sharding.route.engine.checker.ShardingRouteContextChecker;
import org.apache.shardingsphere.sharding.route.engine.condition.ShardingConditions;
import org.apache.shardingsphere.sharding.rule.ShardingRule;
import org.apache.shardingsphere.sql.parser.statement.core.enums.CombineType;
import org.apache.shardingsphere.sql.parser.statement.core.extractor.SubqueryExtractor;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.combine.CombineSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.FunctionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.subquery.SubquerySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.AggregationDistinctProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.AggregationProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ColumnProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ExpressionProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionsSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ShorthandProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.GroupBySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.ExpressionOrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.OrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.TableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;

import java.util.Collection;
import java.util.HashSet;
import java.util.Optional;

/**
 * Sharding select route context checker.
 */
@RequiredArgsConstructor
public final class ShardingSelectRouteContextChecker implements ShardingRouteContextChecker {
    
    private final ShardingConditions shardingConditions;
    
    @Override
    public void check(final ShardingRule shardingRule, final QueryContext queryContext, final ShardingSphereDatabase database, final ConfigurationProperties props, final RouteContext routeContext) {
        SelectStatement selectStatement = (SelectStatement) queryContext.getSqlStatementContext().getSqlStatement();
        if (selectStatement.getCombine().isPresent() && !isRouteToSingleDataSource(routeContext)) {
            throw new SelectMultipleDataSourcesWithCombineException(selectStatement.getCombine().get().getCombineType().name());
        }
        String databaseType = selectStatement.getDatabaseType().getType();
        if (routeContext.getRouteUnits().size() < 2) {
            return;
        }
        ShardingSpherePreconditions.checkState(isSupportedCombine(shardingRule, selectStatement, routeContext),
                () -> new UnsupportedSQLOperationException("set operation on binding tables with different sharding values across multiple data nodes without SQL Federation"));
        if ("MySQL".equals(databaseType) || "MariaDB".equals(databaseType)) {
            ShardingSpherePreconditions.checkState(selectStatement.getComments().isEmpty() || !containsVersionDependentAggregation(selectStatement),
                    () -> new UnsupportedSQLOperationException("version-dependent GROUP_CONCAT DISTINCT query across multiple data nodes"));
        }
        if (!"openGauss".equals(databaseType)) {
            return;
        }
        ShardingSpherePreconditions.checkState(!containsCube(selectStatement), () -> new UnsupportedSQLOperationException("openGauss CUBE query across multiple data nodes"));
        ShardingSpherePreconditions.checkState(!containsAggregationWithNamedWindow(selectStatement),
                () -> new UnsupportedSQLOperationException("openGauss aggregate query with a named window across multiple data nodes"));
        ShardingSpherePreconditions.checkState(!selectStatement.getHaving().isPresent(),
                () -> new UnsupportedSQLOperationException("openGauss HAVING query across multiple data nodes without SQL Federation"));
    }
    
    private boolean isRouteToSingleDataSource(final RouteContext routeContext) {
        if (routeContext.getRouteUnits().isEmpty()) {
            return true;
        }
        boolean result = true;
        String sampleDataSourceName = routeContext.getRouteUnits().iterator().next().getDataSourceMapper().getLogicName();
        for (RouteUnit each : routeContext.getRouteUnits()) {
            if (!each.getDataSourceMapper().getLogicName().equals(sampleDataSourceName)) {
                result = false;
                break;
            }
        }
        return result;
    }
    
    @HighFrequencyInvocation
    private boolean isSupportedCombine(final ShardingRule shardingRule, final SelectStatement selectStatement, final RouteContext routeContext) {
        if (!shardingConditions.isNeedMerge() || !shardingConditions.isContainsDifferentBindingTableConditions() || isRouteToSameDataNodes(routeContext)) {
            return true;
        }
        return selectStatement.getCombine().isPresent() ? isPlainUnionAll(shardingRule, selectStatement) : !containsCombineInSubquery(selectStatement);
    }
    
    private boolean isRouteToSameDataNodes(final RouteContext routeContext) {
        Collection<Collection<DataNode>> originalDataNodes = routeContext.getOriginalDataNodes();
        if (originalDataNodes.size() != shardingConditions.getConditions().size()) {
            return false;
        }
        Collection<DataNode> sampleDataNodes = new HashSet<>(originalDataNodes.iterator().next());
        for (Collection<DataNode> each : originalDataNodes) {
            if (!sampleDataNodes.equals(new HashSet<>(each))) {
                return false;
            }
        }
        return true;
    }
    
    private boolean isPlainUnionAll(final ShardingRule shardingRule, final SelectStatement selectStatement) {
        if (selectStatement.getOrderBy().isPresent() || selectStatement.getLimit().isPresent() || selectStatement.getWith().isPresent()) {
            return false;
        }
        Optional<CombineSegment> combine = selectStatement.getCombine();
        if (!combine.isPresent()) {
            return isPlainSelect(shardingRule, selectStatement);
        }
        return CombineType.UNION_ALL == combine.get().getCombineType()
                && isPlainUnionAll(shardingRule, combine.get().getLeft().getSelect()) && isPlainUnionAll(shardingRule, combine.get().getRight().getSelect());
    }
    
    private boolean isPlainSelect(final ShardingRule shardingRule, final SelectStatement selectStatement) {
        if (selectStatement.getGroupBy().isPresent() || selectStatement.getHaving().isPresent() || !isPlainProjections(selectStatement.getProjections())) {
            return false;
        }
        Optional<TableSegment> from = selectStatement.getFrom();
        return from.isPresent() && from.get() instanceof SimpleTableSegment && shardingRule.isShardingTable(((SimpleTableSegment) from.get()).getTableName().getIdentifier().getValue())
                && SubqueryExtractor.extractSubquerySegments(selectStatement, false).isEmpty();
    }
    
    private boolean isPlainProjections(final ProjectionsSegment projections) {
        if (projections.isDistinctRow() || !projections.getDistinctOnItems().isEmpty()) {
            return false;
        }
        for (ProjectionSegment each : projections.getProjections()) {
            if (!(each instanceof ColumnProjectionSegment) && !(each instanceof ShorthandProjectionSegment)) {
                return false;
            }
        }
        return true;
    }
    
    private boolean containsCombineInSubquery(final SelectStatement selectStatement) {
        for (SubquerySegment each : SubqueryExtractor.extractSubquerySegments(selectStatement, true)) {
            if (each.getSelect().getCombine().isPresent()) {
                return true;
            }
        }
        return false;
    }
    
    @HighFrequencyInvocation
    private boolean containsVersionDependentAggregation(final SelectStatement selectStatement) {
        for (ProjectionSegment each : selectStatement.getProjections().getProjections()) {
            if (each instanceof AggregationDistinctProjectionSegment && ((AggregationDistinctProjectionSegment) each).isVersionDependent()) {
                return true;
            }
            if (each instanceof ExpressionProjectionSegment) {
                ExpressionSegment expression = ((ExpressionProjectionSegment) each).getExpr();
                if (expression instanceof FunctionSegment && ((FunctionSegment) expression).isVersionDependent()) {
                    return true;
                }
            }
        }
        return false;
    }
    
    private boolean containsCube(final SelectStatement selectStatement) {
        if (!selectStatement.getGroupBy().isPresent() || !selectStatement.getGroupBy().get().isContainsGroupingExtension()) {
            return false;
        }
        GroupBySegment groupBy = selectStatement.getGroupBy().get();
        for (OrderByItemSegment each : groupBy.getGroupByItems()) {
            if (each instanceof ExpressionOrderByItemSegment && isCubeExpression(((ExpressionOrderByItemSegment) each).getExpression())) {
                return true;
            }
        }
        return false;
    }
    
    private boolean isCubeExpression(final String expression) {
        int leftParenthesisIndex = expression.indexOf('(');
        return leftParenthesisIndex > 0 && "CUBE".equalsIgnoreCase(expression.substring(0, leftParenthesisIndex).trim());
    }
    
    private boolean containsAggregationWithNamedWindow(final SelectStatement selectStatement) {
        for (ProjectionSegment each : selectStatement.getProjections().getProjections()) {
            if (each instanceof AggregationProjectionSegment && ((AggregationProjectionSegment) each).getWindow().isPresent()
                    && null != ((AggregationProjectionSegment) each).getWindow().get().getWindowName()) {
                return true;
            }
        }
        return false;
    }
}
