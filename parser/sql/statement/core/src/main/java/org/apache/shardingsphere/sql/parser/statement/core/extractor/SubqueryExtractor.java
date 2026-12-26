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

package org.apache.shardingsphere.sql.parser.statement.core.extractor;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.shardingsphere.sql.parser.statement.core.enums.SubqueryType;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.assignment.ColumnAssignmentSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.assignment.InsertValuesSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.combine.CombineSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.datetime.DatetimeExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.BetweenExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.BinaryOperationExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.CaseWhenExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.CollateExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExistsSubqueryExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.FunctionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.InExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ListExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.NotExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.QuantifySubqueryExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.RowExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.TypeCastExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.UnaryOperationExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.complex.CommonExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.complex.CommonTableExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.subquery.SubqueryExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.subquery.SubquerySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ExpressionProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionsSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.SubqueryProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.GroupBySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.OrderBySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.ExpressionOrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.OrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.match.MatchAgainstExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.JoinTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SubqueryTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.TableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.InsertStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;

import java.util.Collection;
import java.util.LinkedList;
import java.util.List;

/**
 * Subquery extractor.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class SubqueryExtractor {
    
    /**
     * Extract subquery segment from select statement.
     *
     * @param selectStatement select statement
     * @param needRecursive need recursive
     * @return subquery segments
     */
    public static Collection<SubquerySegment> extractSubquerySegments(final SelectStatement selectStatement, final boolean needRecursive) {
        List<SubquerySegment> result = new LinkedList<>();
        SubqueryType parentSubqueryType = selectStatement.getSubqueryType().orElse(null);
        extractSubquerySegments(result, selectStatement, needRecursive, parentSubqueryType);
        return result;
    }
    
    private static void extractSubquerySegments(final List<SubquerySegment> subqueries, final SelectStatement selectStatement, final boolean needRecursive, final SubqueryType parentSubqueryType) {
        if (selectStatement.getValues().isEmpty()) {
            extractSubquerySegmentsFromProjections(subqueries, selectStatement.getProjections(), needRecursive);
        } else {
            extractSubquerySegmentsFromValuesSegment(subqueries, selectStatement.getValues(), SubqueryType.VALUES, needRecursive);
        }
        selectStatement.getFrom().ifPresent(optional -> extractSubquerySegmentsFromTableSegment(subqueries, optional, needRecursive));
        if (selectStatement.getWhere().isPresent()) {
            extractSubquerySegmentsFromWhere(subqueries, selectStatement.getWhere().get().getExpr(), needRecursive);
        }
        if (selectStatement.getCombine().isPresent()) {
            extractSubquerySegmentsFromCombine(subqueries, selectStatement.getCombine().get(), needRecursive, parentSubqueryType);
        }
        if (selectStatement.getWith().isPresent()) {
            extractSubquerySegmentsFromCTEs(subqueries, selectStatement.getWith().get().getCommonTableExpressions(), needRecursive);
        }
        if (selectStatement.getOrderBy().isPresent()) {
            extractSubquerySegmentsFromOrderBy(subqueries, selectStatement.getOrderBy().get(), needRecursive);
        }
        if (selectStatement.getGroupBy().isPresent()) {
            extractSubquerySegmentsFromGroupBy(subqueries, selectStatement.getGroupBy().get(), needRecursive);
        }
        if (selectStatement.getHaving().isPresent()) {
            extractSubquerySegmentsFromWhere(subqueries, selectStatement.getHaving().get().getExpr(), needRecursive);
        }
    }
    
    /**
     * Extract subquery segments from an insert statement, excluding its INSERT SELECT source.
     *
     * @param insertStatement insert statement
     * @param needRecursive whether to include nested subqueries
     * @return subquery segments
     */
    public static Collection<SubquerySegment> extractSubquerySegments(final InsertStatement insertStatement, final boolean needRecursive) {
        List<SubquerySegment> result = new LinkedList<>();
        insertStatement.getWith().ifPresent(optional -> extractSubquerySegmentsFromCTEs(result, optional.getCommonTableExpressions(), needRecursive));
        extractSubquerySegmentsFromValuesSegment(result, insertStatement.getValues(), SubqueryType.INSERT_VALUES, needRecursive);
        insertStatement.getSetAssignment().ifPresent(optional -> extractSubquerySegmentsFromSetAssignment(result, optional.getAssignments(), needRecursive));
        insertStatement.getOnDuplicateKeyColumns().ifPresent(optional -> extractSubquerySegmentsFromSetAssignment(result, optional.getColumns(), needRecursive));
        insertStatement.getReturning().ifPresent(optional -> extractSubquerySegmentsFromProjections(result, optional.getProjections(), needRecursive));
        return result;
    }
    
    private static void extractSubquerySegmentsFromValuesSegment(final List<SubquerySegment> subqueries, final Collection<InsertValuesSegment> values, final SubqueryType subqueryType,
                                                                 final boolean needRecursive) {
        for (InsertValuesSegment each : values) {
            each.getValues().forEach(expression -> extractSubquerySegmentsFromExpression(subqueries, expression, subqueryType, needRecursive));
        }
    }
    
    private static void extractSubquerySegmentsFromSetAssignment(final List<SubquerySegment> subqueries, final Collection<ColumnAssignmentSegment> assignments, final boolean needRecursive) {
        for (ColumnAssignmentSegment each : assignments) {
            extractSubquerySegmentsFromExpression(subqueries, each.getValue(), null, needRecursive);
        }
    }
    
    private static void extractSubquerySegmentsFromCTEs(final List<SubquerySegment> subqueries, final Collection<CommonTableExpressionSegment> withSegment, final boolean needRecursive) {
        for (CommonTableExpressionSegment each : withSegment) {
            if (null != each.getDataModification()) {
                continue;
            }
            SubquerySegment subquery = each.getSubquery();
            subquery.setSelect(subquery.getSelect().withSubqueryType(SubqueryType.WITH));
            subqueries.add(subquery);
            extractRecursive(needRecursive, subqueries, subquery, SubqueryType.TABLE);
        }
    }
    
    private static void extractSubquerySegmentsFromOrderBy(final List<SubquerySegment> subqueries, final OrderBySegment orderBySegment, final boolean needRecursive) {
        for (OrderByItemSegment each : orderBySegment.getOrderByItems()) {
            if (each instanceof ExpressionOrderByItemSegment) {
                extractSubquerySegmentsFromExpression(subqueries, ((ExpressionOrderByItemSegment) each).getExpr(), SubqueryType.ORDER_BY, needRecursive);
            }
        }
    }
    
    private static void extractSubquerySegmentsFromGroupBy(final List<SubquerySegment> subqueries, final GroupBySegment groupBySegment, final boolean needRecursive) {
        for (OrderByItemSegment each : groupBySegment.getGroupByItems()) {
            if (each instanceof ExpressionOrderByItemSegment) {
                extractSubquerySegmentsFromExpression(subqueries, ((ExpressionOrderByItemSegment) each).getExpr(), SubqueryType.GROUP_BY, needRecursive);
            }
        }
    }
    
    private static void extractRecursive(final boolean needRecursive, final List<SubquerySegment> subqueries, final SubquerySegment subquery, final SubqueryType parentSubqueryType) {
        if (needRecursive) {
            SelectStatement select = subquery.getSelect();
            extractSubquerySegments(subqueries, select, true, parentSubqueryType);
            if (!select.getSubqueryType().isPresent() && null != parentSubqueryType) {
                select = select.withSubqueryType(parentSubqueryType);
            }
            if (SubqueryType.WITH == parentSubqueryType) {
                select = select.withSubqueryType(SubqueryType.WITH);
            }
            subquery.setSelect(select);
        }
    }
    
    private static void extractSubquerySegmentsFromProjections(final List<SubquerySegment> subqueries, final ProjectionsSegment projections, final boolean needRecursive) {
        if (null == projections || projections.getProjections().isEmpty()) {
            return;
        }
        for (ProjectionSegment each : projections.getProjections()) {
            if (each instanceof SubqueryProjectionSegment) {
                SubquerySegment subquery = ((SubqueryProjectionSegment) each).getSubquery();
                subquery.setSelect(subquery.getSelect().withSubqueryType(SubqueryType.PROJECTION));
                subqueries.add(subquery);
                extractRecursive(needRecursive, subqueries, subquery, SubqueryType.TABLE);
            } else if (each instanceof ExpressionProjectionSegment) {
                extractSubquerySegmentsFromExpression(subqueries, ((ExpressionProjectionSegment) each).getExpr(), SubqueryType.PROJECTION, needRecursive);
            }
        }
    }
    
    private static void extractSubquerySegmentsFromTableSegment(final List<SubquerySegment> subqueries, final TableSegment tableSegment, final boolean needRecursive) {
        if (tableSegment instanceof SubqueryTableSegment) {
            extractSubquerySegmentsFromSubqueryTableSegment(subqueries, (SubqueryTableSegment) tableSegment, needRecursive);
        }
        if (tableSegment instanceof JoinTableSegment) {
            extractSubquerySegmentsFromJoinTableSegment(subqueries, ((JoinTableSegment) tableSegment).getLeft(), needRecursive);
            extractSubquerySegmentsFromJoinTableSegment(subqueries, ((JoinTableSegment) tableSegment).getRight(), needRecursive);
            extractSubquerySegmentsFromExpression(subqueries, ((JoinTableSegment) tableSegment).getCondition(), SubqueryType.PREDICATE, needRecursive);
        }
    }
    
    private static void extractSubquerySegmentsFromJoinTableSegment(final List<SubquerySegment> subqueries, final TableSegment tableSegment, final boolean needRecursive) {
        if (tableSegment instanceof SubqueryTableSegment) {
            SubquerySegment subquery = ((SubqueryTableSegment) tableSegment).getSubquery();
            subquery.setSelect(subquery.getSelect().withSubqueryType(SubqueryType.JOIN));
            subqueries.add(subquery);
            extractRecursive(needRecursive, subqueries, subquery, SubqueryType.TABLE);
        } else if (tableSegment instanceof JoinTableSegment) {
            extractSubquerySegmentsFromJoinTableSegment(subqueries, ((JoinTableSegment) tableSegment).getLeft(), needRecursive);
            extractSubquerySegmentsFromJoinTableSegment(subqueries, ((JoinTableSegment) tableSegment).getRight(), needRecursive);
        }
    }
    
    private static void extractSubquerySegmentsFromSubqueryTableSegment(final List<SubquerySegment> subqueries, final SubqueryTableSegment subqueryTableSegment, final boolean needRecursive) {
        SubquerySegment subquery = subqueryTableSegment.getSubquery();
        subquery.setSelect(subquery.getSelect().withSubqueryType(SubqueryType.TABLE));
        subqueries.add(subquery);
        extractRecursive(needRecursive, subqueries, subquery, SubqueryType.TABLE);
    }
    
    private static void extractSubquerySegmentsFromWhere(final List<SubquerySegment> subqueries, final ExpressionSegment expressionSegment, final boolean needRecursive) {
        extractSubquerySegmentsFromExpression(subqueries, expressionSegment, SubqueryType.PREDICATE, needRecursive);
    }
    
    private static void extractSubquerySegmentsFromExpression(final List<SubquerySegment> subqueries, final ExpressionSegment expressionSegment, final SubqueryType subqueryType,
                                                              final boolean needRecursive) {
        if (expressionSegment instanceof SubqueryExpressionSegment) {
            SubquerySegment subquery = ((SubqueryExpressionSegment) expressionSegment).getSubquery();
            subquery.setSelect(subquery.getSelect().withSubqueryType(subqueryType));
            subqueries.add(subquery);
            extractRecursive(needRecursive, subqueries, subquery, SubqueryType.TABLE);
        }
        if (expressionSegment instanceof QuantifySubqueryExpression) {
            SubquerySegment subquery = ((QuantifySubqueryExpression) expressionSegment).getSubquery();
            subquery.setSelect(subquery.getSelect().withSubqueryType(subqueryType));
            subqueries.add(subquery);
            extractRecursive(needRecursive, subqueries, subquery, SubqueryType.TABLE);
        }
        if (expressionSegment instanceof ExistsSubqueryExpression) {
            SubquerySegment subquery = ((ExistsSubqueryExpression) expressionSegment).getSubquery();
            subquery.setSelect(subquery.getSelect().withSubqueryType(subqueryType));
            subqueries.add(subquery);
            extractRecursive(needRecursive, subqueries, subquery, SubqueryType.TABLE);
        }
        if (expressionSegment instanceof ListExpression) {
            ((ListExpression) expressionSegment).getItems().forEach(each -> extractSubquerySegmentsFromExpression(subqueries, each, subqueryType, needRecursive));
        }
        if (expressionSegment instanceof RowExpression) {
            ((RowExpression) expressionSegment).getItems().forEach(each -> extractSubquerySegmentsFromExpression(subqueries, each, subqueryType, needRecursive));
        }
        if (expressionSegment instanceof BinaryOperationExpression) {
            extractSubquerySegmentsFromExpression(subqueries, ((BinaryOperationExpression) expressionSegment).getLeft(), subqueryType, needRecursive);
            extractSubquerySegmentsFromExpression(subqueries, ((BinaryOperationExpression) expressionSegment).getRight(), subqueryType, needRecursive);
        }
        if (expressionSegment instanceof InExpression) {
            extractSubquerySegmentsFromExpression(subqueries, ((InExpression) expressionSegment).getLeft(), subqueryType, needRecursive);
            extractSubquerySegmentsFromExpression(subqueries, ((InExpression) expressionSegment).getRight(), subqueryType, needRecursive);
        }
        if (expressionSegment instanceof BetweenExpression) {
            extractSubquerySegmentsFromExpression(subqueries, ((BetweenExpression) expressionSegment).getBetweenExpr(), subqueryType, needRecursive);
            extractSubquerySegmentsFromExpression(subqueries, ((BetweenExpression) expressionSegment).getAndExpr(), subqueryType, needRecursive);
        }
        if (expressionSegment instanceof NotExpression) {
            extractSubquerySegmentsFromExpression(subqueries, ((NotExpression) expressionSegment).getExpression(), subqueryType, needRecursive);
        }
        if (expressionSegment instanceof FunctionSegment) {
            ((FunctionSegment) expressionSegment).getParameters().forEach(each -> extractSubquerySegmentsFromExpression(subqueries, each, SubqueryType.FUNCTION, needRecursive));
            ((FunctionSegment) expressionSegment).getFilter().ifPresent(optional -> extractSubquerySegmentsFromExpression(subqueries, optional, SubqueryType.FUNCTION, needRecursive));
        }
        if (expressionSegment instanceof MatchAgainstExpression) {
            extractSubquerySegmentsFromExpression(subqueries, ((MatchAgainstExpression) expressionSegment).getExpr(), subqueryType, needRecursive);
        }
        if (expressionSegment instanceof CaseWhenExpression) {
            extractSubquerySegmentsFromCaseWhenExpression(subqueries, (CaseWhenExpression) expressionSegment, SubqueryType.FUNCTION, needRecursive);
        }
        if (expressionSegment instanceof CollateExpression) {
            ((CollateExpression) expressionSegment).getExpr().ifPresent(optional -> extractSubquerySegmentsFromExpression(subqueries, optional, subqueryType, needRecursive));
            extractSubquerySegmentsFromExpression(subqueries, ((CollateExpression) expressionSegment).getCollateName(), subqueryType, needRecursive);
        }
        if (expressionSegment instanceof DatetimeExpression) {
            extractSubquerySegmentsFromExpression(subqueries, ((DatetimeExpression) expressionSegment).getLeft(), subqueryType, needRecursive);
            extractSubquerySegmentsFromExpression(subqueries, ((DatetimeExpression) expressionSegment).getRight(), subqueryType, needRecursive);
        }
        if (expressionSegment instanceof TypeCastExpression) {
            extractSubquerySegmentsFromExpression(subqueries, ((TypeCastExpression) expressionSegment).getExpression(), subqueryType, needRecursive);
        }
        if (expressionSegment instanceof UnaryOperationExpression) {
            extractSubquerySegmentsFromExpression(subqueries, ((UnaryOperationExpression) expressionSegment).getExpression(), subqueryType, needRecursive);
        }
        if (expressionSegment instanceof CommonExpressionSegment) {
            ((CommonExpressionSegment) expressionSegment).getChildren().forEach(each -> extractSubquerySegmentsFromExpression(subqueries, each, subqueryType, needRecursive));
        }
    }
    
    private static void extractSubquerySegmentsFromCaseWhenExpression(final List<SubquerySegment> subqueries, final CaseWhenExpression expressionSegment, final SubqueryType subqueryType,
                                                                      final boolean needRecursive) {
        extractSubquerySegmentsFromExpression(subqueries, expressionSegment.getCaseExpr(), subqueryType, needRecursive);
        expressionSegment.getWhenExprs().forEach(each -> extractSubquerySegmentsFromExpression(subqueries, each, subqueryType, needRecursive));
        expressionSegment.getThenExprs().forEach(each -> extractSubquerySegmentsFromExpression(subqueries, each, subqueryType, needRecursive));
        extractSubquerySegmentsFromExpression(subqueries, expressionSegment.getElseExpr(), subqueryType, needRecursive);
    }
    
    private static void extractSubquerySegmentsFromCombine(final List<SubquerySegment> subqueries, final CombineSegment combineSegment, final boolean needRecursive,
                                                           final SubqueryType parentSubqueryType) {
        combineSegment.getLeft().setSelect(combineSegment.getLeft().getSelect().withSubqueryType(parentSubqueryType));
        combineSegment.getRight().setSelect(combineSegment.getRight().getSelect().withSubqueryType(parentSubqueryType));
        subqueries.add(combineSegment.getLeft());
        subqueries.add(combineSegment.getRight());
        extractRecursive(needRecursive, subqueries, combineSegment.getLeft(), parentSubqueryType);
        extractRecursive(needRecursive, subqueries, combineSegment.getRight(), parentSubqueryType);
    }
}
