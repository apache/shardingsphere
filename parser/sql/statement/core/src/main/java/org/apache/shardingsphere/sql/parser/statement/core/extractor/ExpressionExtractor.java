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
import org.apache.shardingsphere.sql.parser.statement.core.enums.LogicalOperator;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.assignment.InsertValuesSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.datetime.DatetimeExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.BetweenExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.BinaryOperationExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.CaseWhenExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.CollateExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExistsSubqueryExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.FunctionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.InExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.IntervalExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ListExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.NotExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.QuantifySubqueryExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.RowExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.TypeCastExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.UnaryOperationExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ValuesExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.complex.CommonExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.ParameterMarkerExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.subquery.SubqueryExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.subquery.SubquerySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.AggregationProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ExpressionProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.IntervalExpressionProjection;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.join.OuterJoinExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.multiset.MultisetExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.predicate.AndPredicate;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.predicate.WhereSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.ParameterMarkerSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.match.MatchAgainstExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.JoinTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.DeleteStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.UpdateStatement;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedList;
import java.util.List;
import java.util.Optional;

/**
 * Expression extractor.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ExpressionExtractor {
    
    /**
     * Extract and predicates.
     *
     * @param expression to be extracted expression segment
     * @return and predicates
     */
    public static Collection<AndPredicate> extractAndPredicates(final ExpressionSegment expression) {
        Collection<AndPredicate> result = new LinkedList<>();
        extractAndPredicates(result, expression);
        return result;
    }
    
    private static void extractAndPredicates(final Collection<AndPredicate> result, final ExpressionSegment expression) {
        if (!(expression instanceof BinaryOperationExpression)) {
            result.add(createAndPredicate(expression));
            return;
        }
        BinaryOperationExpression binaryExpression = (BinaryOperationExpression) expression;
        Optional<LogicalOperator> logicalOperator = LogicalOperator.valueFrom(binaryExpression.getOperator());
        if (logicalOperator.isPresent() && LogicalOperator.OR == logicalOperator.get()) {
            extractAndPredicates(result, binaryExpression.getLeft());
            extractAndPredicates(result, binaryExpression.getRight());
        } else if (logicalOperator.isPresent() && LogicalOperator.AND == logicalOperator.get()) {
            Collection<AndPredicate> predicates = extractAndPredicates(binaryExpression.getRight());
            for (AndPredicate each : extractAndPredicates(binaryExpression.getLeft())) {
                extractCombinedAndPredicates(result, each, predicates);
            }
        } else {
            result.add(createAndPredicate(expression));
        }
    }
    
    private static void extractCombinedAndPredicates(final Collection<AndPredicate> result, final AndPredicate current, final Collection<AndPredicate> predicates) {
        for (AndPredicate each : predicates) {
            AndPredicate predicate = new AndPredicate();
            predicate.getPredicates().addAll(current.getPredicates());
            predicate.getPredicates().addAll(each.getPredicates());
            result.add(predicate);
        }
    }
    
    private static AndPredicate createAndPredicate(final ExpressionSegment expression) {
        AndPredicate result = new AndPredicate();
        result.getPredicates().add(expression);
        return result;
    }
    
    /**
     * Extract all expressions.
     *
     * @param expression to be extracted expression segment
     * @return all expressions
     */
    public static Collection<ExpressionSegment> extractAllExpressions(final ExpressionSegment expression) {
        Collection<ExpressionSegment> result = new LinkedList<>();
        Deque<ExpressionSegment> stack = new LinkedList<>();
        stack.push(expression);
        while (!stack.isEmpty()) {
            ExpressionSegment expressionSegment = stack.pop();
            if (expressionSegment instanceof BinaryOperationExpression) {
                BinaryOperationExpression binaryExpression = (BinaryOperationExpression) expressionSegment;
                Optional<LogicalOperator> logicalOperator = LogicalOperator.valueFrom(binaryExpression.getOperator());
                if (logicalOperator.isPresent()) {
                    stack.push(binaryExpression.getRight());
                    stack.push(binaryExpression.getLeft());
                } else {
                    result.add(expressionSegment);
                }
            } else {
                result.add(expressionSegment);
            }
        }
        return result;
    }
    
    /**
     * Get parameter marker expressions.
     *
     * @param expressions expressions
     * @return parameter marker expressions
     */
    public static List<ParameterMarkerExpressionSegment> getParameterMarkerExpressions(final Collection<ExpressionSegment> expressions) {
        List<ParameterMarkerExpressionSegment> result = new ArrayList<>();
        extractParameterMarkerExpressions(result, expressions);
        return result;
    }
    
    private static void extractParameterMarkerExpressions(final List<ParameterMarkerExpressionSegment> segments, final Collection<ExpressionSegment> expressions) {
        for (ExpressionSegment each : expressions) {
            if (each instanceof ParameterMarkerExpressionSegment) {
                segments.add((ParameterMarkerExpressionSegment) each);
            }
            // TODO support more expression type if necessary
            if (each instanceof BinaryOperationExpression) {
                extractParameterMarkerExpressions(segments, Collections.singleton(((BinaryOperationExpression) each).getLeft()));
                extractParameterMarkerExpressions(segments, Collections.singleton(((BinaryOperationExpression) each).getRight()));
            }
            if (each instanceof FunctionSegment) {
                extractParameterMarkerExpressions(segments, ((FunctionSegment) each).getParameters());
                ((FunctionSegment) each).getFilter().ifPresent(filter -> extractParameterMarkerExpressions(segments, Collections.singleton(filter)));
            }
            if (each instanceof AggregationProjectionSegment) {
                extractParameterMarkerExpressions(segments, getAggregationExpressions((AggregationProjectionSegment) each));
            }
            if (each instanceof TypeCastExpression) {
                extractParameterMarkerExpressions(segments, Collections.singleton(((TypeCastExpression) each).getExpression()));
            }
            if (each instanceof UnaryOperationExpression) {
                extractParameterMarkerExpressions(segments, Collections.singleton(((UnaryOperationExpression) each).getExpression()));
            }
            if (each instanceof CollateExpression) {
                ((CollateExpression) each).getExpr().ifPresent(expr -> extractParameterMarkerExpressions(segments, Collections.singleton(expr)));
            }
            if (each instanceof CommonExpressionSegment) {
                extractParameterMarkerExpressions(segments, ((CommonExpressionSegment) each).getChildren());
            }
            if (each instanceof ListExpression) {
                extractParameterMarkerExpressions(segments, ((ListExpression) each).getItems());
            }
            if (each instanceof RowExpression) {
                extractParameterMarkerExpressions(segments, ((RowExpression) each).getItems());
            }
            if (each instanceof InExpression) {
                extractParameterMarkerExpressions(segments, Collections.singleton(((InExpression) each).getLeft()));
                extractParameterMarkerExpressions(segments, Collections.singleton(((InExpression) each).getRight()));
            }
            if (each instanceof BetweenExpression) {
                extractParameterMarkerExpressions(segments, Arrays.asList(((BetweenExpression) each).getLeft(), ((BetweenExpression) each).getBetweenExpr(), ((BetweenExpression) each).getAndExpr()));
            }
            if (each instanceof NotExpression) {
                extractParameterMarkerExpressions(segments, Collections.singleton(((NotExpression) each).getExpression()));
            }
            if (each instanceof IntervalExpression) {
                extractParameterMarkerExpressions(segments, Collections.singleton(((IntervalExpression) each).getValue()));
            }
            if (each instanceof CaseWhenExpression) {
                extractParameterMarkerInCaseWhenExpression(segments, (CaseWhenExpression) each);
            }
            if (each instanceof SubqueryExpressionSegment) {
                extractParameterMarkerExpressions(segments, ((SubqueryExpressionSegment) each).getSubquery());
            }
            if (each instanceof ExistsSubqueryExpression) {
                extractParameterMarkerExpressions(segments, ((ExistsSubqueryExpression) each).getSubquery());
            }
            if (each instanceof QuantifySubqueryExpression) {
                extractParameterMarkerExpressions(segments, ((QuantifySubqueryExpression) each).getSubquery());
            }
            if (each instanceof SubquerySegment) {
                extractParameterMarkerExpressions(segments, (SubquerySegment) each);
            }
        }
    }
    
    private static void extractParameterMarkerExpressions(final List<ParameterMarkerExpressionSegment> segments, final SubquerySegment subquerySegment) {
        for (ParameterMarkerSegment each : subquerySegment.getSelect().getParameterMarkers()) {
            if (each instanceof ParameterMarkerExpressionSegment && isParameterMarkerWithinSubquery(subquerySegment, (ParameterMarkerExpressionSegment) each)) {
                segments.add((ParameterMarkerExpressionSegment) each);
            }
        }
    }
    
    private static boolean isParameterMarkerWithinSubquery(final SubquerySegment subquerySegment, final ParameterMarkerExpressionSegment marker) {
        return marker.getStartIndex() >= subquerySegment.getStartIndex() && marker.getStopIndex() <= subquerySegment.getStopIndex();
    }
    
    private static Collection<ExpressionSegment> getAggregationExpressions(final AggregationProjectionSegment expression) {
        if (!expression.getFilter().isPresent()) {
            return expression.getParameters();
        }
        Collection<ExpressionSegment> result = new LinkedList<>(expression.getParameters());
        result.add(expression.getFilter().get());
        return result;
    }
    
    private static void extractParameterMarkerInCaseWhenExpression(final List<ParameterMarkerExpressionSegment> segments, final CaseWhenExpression expression) {
        if (null != expression.getCaseExpr()) {
            extractParameterMarkerExpressions(segments, Collections.singletonList(expression.getCaseExpr()));
        }
        if (null != expression.getWhenExprs()) {
            extractParameterMarkerExpressions(segments, expression.getWhenExprs());
        }
        if (null != expression.getThenExprs()) {
            extractParameterMarkerExpressions(segments, expression.getThenExprs());
        }
        if (null != expression.getElseExpr()) {
            extractParameterMarkerExpressions(segments, Collections.singletonList(expression.getElseExpr()));
        }
    }
    
    /**
     * Extract join conditions.
     *
     * @param joinConditions join conditions
     * @param whereSegments where segments
     */
    public static void extractJoinConditions(final Collection<BinaryOperationExpression> joinConditions, final Collection<WhereSegment> whereSegments) {
        for (WhereSegment each : whereSegments) {
            if (each.getExpr() instanceof BinaryOperationExpression) {
                extractJoinConditions(joinConditions, (BinaryOperationExpression) each.getExpr());
            }
        }
    }
    
    private static void extractJoinConditions(final Collection<BinaryOperationExpression> joinConditions, final BinaryOperationExpression binaryOperationExpression) {
        if (binaryOperationExpression.getLeft() instanceof ColumnSegment
                && binaryOperationExpression.getRight() instanceof ColumnSegment) {
            joinConditions.add(binaryOperationExpression);
        }
        if (binaryOperationExpression.getLeft() instanceof BinaryOperationExpression) {
            extractJoinConditions(joinConditions, (BinaryOperationExpression) binaryOperationExpression.getLeft());
        }
        if (binaryOperationExpression.getRight() instanceof BinaryOperationExpression) {
            extractJoinConditions(joinConditions, (BinaryOperationExpression) binaryOperationExpression.getRight());
        }
    }
    
    /**
     * Extract column segments.
     *
     * @param expression expression segment
     * @param containsSubQuery contains subquery or not
     * @return extracted column segments
     */
    public static Collection<ColumnSegment> extractColumns(final ExpressionSegment expression, final boolean containsSubQuery) {
        if (expression instanceof ColumnSegment) {
            return Collections.singletonList((ColumnSegment) expression);
        }
        Collection<ColumnSegment> result = new LinkedList<>();
        if (expression instanceof AggregationProjectionSegment) {
            for (ExpressionSegment each : getAggregationExpressions((AggregationProjectionSegment) expression)) {
                result.addAll(extractColumns(each, containsSubQuery));
            }
        }
        if (expression instanceof BetweenExpression) {
            result.addAll(extractColumns(((BetweenExpression) expression).getLeft(), containsSubQuery));
            result.addAll(extractColumns(((BetweenExpression) expression).getBetweenExpr(), containsSubQuery));
            result.addAll(extractColumns(((BetweenExpression) expression).getAndExpr(), containsSubQuery));
        }
        if (expression instanceof BinaryOperationExpression) {
            result.addAll(extractColumns(((BinaryOperationExpression) expression).getLeft(), containsSubQuery));
            result.addAll(extractColumns(((BinaryOperationExpression) expression).getRight(), containsSubQuery));
        }
        if (expression instanceof CaseWhenExpression) {
            result.addAll(extractColumns(((CaseWhenExpression) expression).getCaseExpr(), containsSubQuery));
            result.addAll(extractColumns(((CaseWhenExpression) expression).getElseExpr(), containsSubQuery));
            ((CaseWhenExpression) expression).getWhenExprs().forEach(each -> result.addAll(extractColumns(each, containsSubQuery)));
            ((CaseWhenExpression) expression).getThenExprs().forEach(each -> result.addAll(extractColumns(each, containsSubQuery)));
        }
        if (expression instanceof CommonExpressionSegment) {
            for (ExpressionSegment each : ((CommonExpressionSegment) expression).getChildren()) {
                result.addAll(extractColumns(each, containsSubQuery));
            }
        }
        if (expression instanceof RowExpression) {
            for (ExpressionSegment each : ((RowExpression) expression).getItems()) {
                result.addAll(extractColumns(each, containsSubQuery));
            }
        }
        if (expression instanceof UnaryOperationExpression) {
            result.addAll(extractColumns(((UnaryOperationExpression) expression).getExpression(), containsSubQuery));
        }
        if (expression instanceof CollateExpression) {
            ((CollateExpression) expression).getExpr().ifPresent(expr -> result.addAll(extractColumns(expr, containsSubQuery)));
        }
        if (expression instanceof OuterJoinExpression) {
            result.add(((OuterJoinExpression) expression).getColumnName());
        }
        if (expression instanceof DatetimeExpression) {
            result.addAll(extractColumns(((DatetimeExpression) expression).getLeft(), containsSubQuery));
            result.addAll(extractColumns(((DatetimeExpression) expression).getRight(), containsSubQuery));
        }
        if (expression instanceof ExpressionProjectionSegment) {
            result.addAll(extractColumns(((ExpressionProjectionSegment) expression).getExpr(), containsSubQuery));
        }
        if (expression instanceof FunctionSegment) {
            for (ExpressionSegment each : ((FunctionSegment) expression).getParameters()) {
                result.addAll(extractColumns(each, containsSubQuery));
            }
            ((FunctionSegment) expression).getFilter().ifPresent(filter -> result.addAll(extractColumns(filter, containsSubQuery)));
        }
        if (expression instanceof InExpression) {
            result.addAll(extractColumns(((InExpression) expression).getLeft(), containsSubQuery));
            result.addAll(extractColumns(((InExpression) expression).getRight(), containsSubQuery));
        }
        if (expression instanceof IntervalExpressionProjection) {
            result.addAll(extractColumns(((IntervalExpressionProjection) expression).getLeft(), containsSubQuery));
            result.addAll(extractColumns(((IntervalExpressionProjection) expression).getRight(), containsSubQuery));
            result.addAll(extractColumns(((IntervalExpressionProjection) expression).getMinus(), containsSubQuery));
        }
        if (expression instanceof ListExpression) {
            for (ExpressionSegment each : ((ListExpression) expression).getItems()) {
                result.addAll(extractColumns(each, containsSubQuery));
            }
        }
        if (expression instanceof MatchAgainstExpression) {
            result.addAll(((MatchAgainstExpression) expression).getColumns());
            result.addAll(extractColumns(((MatchAgainstExpression) expression).getExpr(), containsSubQuery));
        }
        if (expression instanceof MultisetExpression) {
            result.addAll(extractColumns(((MultisetExpression) expression).getLeft(), containsSubQuery));
            result.addAll(extractColumns(((MultisetExpression) expression).getRight(), containsSubQuery));
        }
        if (expression instanceof NotExpression) {
            result.addAll(extractColumns(((NotExpression) expression).getExpression(), containsSubQuery));
        }
        if (expression instanceof ValuesExpression) {
            for (InsertValuesSegment each : ((ValuesExpression) expression).getRowConstructorList()) {
                each.getValues().forEach(value -> result.addAll(extractColumns(value, containsSubQuery)));
            }
        }
        if (expression instanceof SubquerySegment && containsSubQuery) {
            ColumnExtractor.extractFromSelectStatement(result, ((SubquerySegment) expression).getSelect(), true);
        }
        if (expression instanceof SubqueryExpressionSegment && containsSubQuery) {
            ColumnExtractor.extractFromSelectStatement(result, ((SubqueryExpressionSegment) expression).getSubquery().getSelect(), true);
        }
        if (expression instanceof ExistsSubqueryExpression && containsSubQuery) {
            ColumnExtractor.extractFromSelectStatement(result, ((ExistsSubqueryExpression) expression).getSubquery().getSelect(), true);
        }
        return result;
    }
    
    /**
     * Get nested subquery compare expressions from SQL statement.
     * Extract expressions where a subquery is connected by comparison operators (=, !=, <>, >, <, >=, <=).
     *
     * @param sqlStatement SQL statement
     * @return collection of expressions containing subquery with comparison operators
     */
    public static Collection<ExpressionSegment> getNestedSubqueryCompareExpressions(final SQLStatement sqlStatement) {
        if (sqlStatement instanceof SelectStatement) {
            return getNestedSubqueryCompareExpressions((SelectStatement) sqlStatement);
        }
        if (sqlStatement instanceof UpdateStatement) {
            return getNestedSubqueryCompareExpressions((UpdateStatement) sqlStatement);
        }
        if (sqlStatement instanceof DeleteStatement) {
            return getNestedSubqueryCompareExpressions((DeleteStatement) sqlStatement);
        }
        return Collections.emptyList();
    }
    
    private static Collection<ExpressionSegment> getNestedSubqueryCompareExpressions(final SelectStatement selectStatement) {
        Collection<ExpressionSegment> result = new LinkedList<>();
        extractSubqueryCompareExpressionsFromProjections(result, selectStatement);
        extractSubqueryCompareExpressionsFromWhere(result, selectStatement);
        extractSubqueryCompareExpressionsFromHaving(result, selectStatement);
        extractSubqueryCompareExpressionsFromJoin(result, selectStatement);
        return result;
    }
    
    private static Collection<ExpressionSegment> getNestedSubqueryCompareExpressions(final UpdateStatement updateStatement) {
        Collection<ExpressionSegment> result = new LinkedList<>();
        updateStatement.getWhere().ifPresent(optional -> extractSubqueryCompareExpressionsFromExpression(result, optional.getExpr()));
        return result;
    }
    
    private static Collection<ExpressionSegment> getNestedSubqueryCompareExpressions(final DeleteStatement deleteStatement) {
        Collection<ExpressionSegment> result = new LinkedList<>();
        deleteStatement.getWhere().ifPresent(optional -> extractSubqueryCompareExpressionsFromExpression(result, optional.getExpr()));
        return result;
    }
    
    private static void extractSubqueryCompareExpressionsFromProjections(final Collection<ExpressionSegment> result, final SelectStatement selectStatement) {
        for (ProjectionSegment each : selectStatement.getProjections().getProjections()) {
            if (each instanceof ExpressionProjectionSegment) {
                extractSubqueryCompareExpressionsFromExpression(result, ((ExpressionProjectionSegment) each).getExpr());
            }
        }
    }
    
    private static void extractSubqueryCompareExpressionsFromWhere(final Collection<ExpressionSegment> result, final SelectStatement selectStatement) {
        if (selectStatement.getWhere().isPresent()) {
            extractSubqueryCompareExpressionsFromExpression(result, selectStatement.getWhere().get().getExpr());
        }
    }
    
    private static void extractSubqueryCompareExpressionsFromHaving(final Collection<ExpressionSegment> result, final SelectStatement selectStatement) {
        if (selectStatement.getHaving().isPresent()) {
            extractSubqueryCompareExpressionsFromExpression(result, selectStatement.getHaving().get().getExpr());
        }
    }
    
    private static void extractSubqueryCompareExpressionsFromJoin(final Collection<ExpressionSegment> result, final SelectStatement selectStatement) {
        if (selectStatement.getFrom().isPresent() && selectStatement.getFrom().get() instanceof JoinTableSegment) {
            extractSubqueryCompareExpressionsFromJoinTableSegment(result, (JoinTableSegment) selectStatement.getFrom().get());
        }
    }
    
    private static void extractSubqueryCompareExpressionsFromJoinTableSegment(final Collection<ExpressionSegment> result, final JoinTableSegment joinTableSegment) {
        if (null != joinTableSegment.getCondition()) {
            extractSubqueryCompareExpressionsFromExpression(result, joinTableSegment.getCondition());
        }
        if (joinTableSegment.getLeft() instanceof JoinTableSegment) {
            extractSubqueryCompareExpressionsFromJoinTableSegment(result, (JoinTableSegment) joinTableSegment.getLeft());
        }
        if (joinTableSegment.getRight() instanceof JoinTableSegment) {
            extractSubqueryCompareExpressionsFromJoinTableSegment(result, (JoinTableSegment) joinTableSegment.getRight());
        }
    }
    
    private static void extractSubqueryCompareExpressionsFromExpression(final Collection<ExpressionSegment> result, final ExpressionSegment expressionSegment) {
        if (expressionSegment instanceof BinaryOperationExpression) {
            BinaryOperationExpression binaryExpression = (BinaryOperationExpression) expressionSegment;
            if (containsSubquery(binaryExpression)) {
                result.add(binaryExpression);
            }
            extractSubqueryCompareExpressionsFromExpression(result, binaryExpression.getLeft());
            extractSubqueryCompareExpressionsFromExpression(result, binaryExpression.getRight());
        }
        if (expressionSegment instanceof FunctionSegment) {
            for (ExpressionSegment each : ((FunctionSegment) expressionSegment).getParameters()) {
                extractSubqueryCompareExpressionsFromExpression(result, each);
            }
            ((FunctionSegment) expressionSegment).getFilter().ifPresent(filter -> extractSubqueryCompareExpressionsFromExpression(result, filter));
        }
        if (expressionSegment instanceof CaseWhenExpression) {
            CaseWhenExpression caseWhenExpression = (CaseWhenExpression) expressionSegment;
            extractSubqueryCompareExpressionsFromExpression(result, caseWhenExpression.getCaseExpr());
            caseWhenExpression.getWhenExprs().forEach(each -> extractSubqueryCompareExpressionsFromExpression(result, each));
            caseWhenExpression.getThenExprs().forEach(each -> extractSubqueryCompareExpressionsFromExpression(result, each));
            extractSubqueryCompareExpressionsFromExpression(result, caseWhenExpression.getElseExpr());
        }
        if (expressionSegment instanceof BetweenExpression) {
            BetweenExpression betweenExpression = (BetweenExpression) expressionSegment;
            if (containsSubqueryInBetween(betweenExpression)) {
                result.add(betweenExpression);
            }
            extractSubqueryCompareExpressionsFromExpression(result, betweenExpression.getLeft());
            extractSubqueryCompareExpressionsFromExpression(result, betweenExpression.getBetweenExpr());
            extractSubqueryCompareExpressionsFromExpression(result, betweenExpression.getAndExpr());
        }
        if (expressionSegment instanceof InExpression) {
            InExpression inExpression = (InExpression) expressionSegment;
            if (containsSubqueryInIn(inExpression)) {
                result.add(inExpression);
            }
            extractSubqueryCompareExpressionsFromExpression(result, inExpression.getLeft());
            extractSubqueryCompareExpressionsFromExpression(result, inExpression.getRight());
        }
        if (expressionSegment instanceof NotExpression) {
            extractSubqueryCompareExpressionsFromExpression(result, ((NotExpression) expressionSegment).getExpression());
        }
        if (expressionSegment instanceof ListExpression) {
            for (ExpressionSegment each : ((ListExpression) expressionSegment).getItems()) {
                extractSubqueryCompareExpressionsFromExpression(result, each);
            }
        }
        if (expressionSegment instanceof CollateExpression) {
            ((CollateExpression) expressionSegment).getExpr().ifPresent(optional -> extractSubqueryCompareExpressionsFromExpression(result, optional));
        }
        if (expressionSegment instanceof TypeCastExpression) {
            extractSubqueryCompareExpressionsFromExpression(result, ((TypeCastExpression) expressionSegment).getExpression());
        }
    }
    
    private static boolean containsSubqueryInBetween(final BetweenExpression betweenExpression) {
        return isSubqueryExpression(betweenExpression.getLeft())
                || isSubqueryExpression(betweenExpression.getBetweenExpr())
                || isSubqueryExpression(betweenExpression.getAndExpr());
    }
    
    private static boolean containsSubqueryInIn(final InExpression inExpression) {
        return isSubqueryExpression(inExpression.getLeft()) || isSubqueryExpression(inExpression.getRight());
    }
    
    private static boolean containsSubquery(final BinaryOperationExpression binaryExpression) {
        return isSubqueryExpression(binaryExpression.getLeft()) || isSubqueryExpression(binaryExpression.getRight());
    }
    
    private static boolean isSubqueryExpression(final ExpressionSegment expressionSegment) {
        if (expressionSegment instanceof SubqueryExpressionSegment || expressionSegment instanceof SubquerySegment
                || expressionSegment instanceof QuantifySubqueryExpression) {
            return true;
        }
        if (expressionSegment instanceof ListExpression) {
            return ((ListExpression) expressionSegment).getItems().stream().anyMatch(ExpressionExtractor::isSubqueryExpression);
        }
        return false;
    }
}
