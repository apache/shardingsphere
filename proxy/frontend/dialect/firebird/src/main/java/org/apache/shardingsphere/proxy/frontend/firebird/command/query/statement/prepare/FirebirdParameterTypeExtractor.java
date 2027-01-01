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

package org.apache.shardingsphere.proxy.frontend.firebird.command.query.statement.prepare;

import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.InsertStatementContext;
import org.apache.shardingsphere.sql.parser.statement.core.enums.TableSourceType;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.ReturningSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.assignment.ColumnAssignmentSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.assignment.InsertValuesSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.combine.CombineSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.BetweenExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.BinaryOperationExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.CaseWhenExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExistsSubqueryExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.FunctionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.InExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ListExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.NotExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.complex.CommonExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.ParameterMarkerExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.subquery.SubqueryExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.AggregationProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ExpressionProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionsSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.SubqueryProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.ExpressionOrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.OrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.pagination.limit.LimitSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.DataTypeSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.ParameterMarkerSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.WindowItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.WithSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.bound.ColumnSegmentBoundInfo;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.FunctionTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.JoinTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SubqueryTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.TableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.DeleteStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.InsertStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.UpdateStatement;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Parameter type extractor for Firebird.
 */
@HighFrequencyInvocation
@RequiredArgsConstructor
final class FirebirdParameterTypeExtractor {
    
    private static final Collection<String> COMPARISON_OPERATORS = new HashSet<>(Arrays.asList("=", "<>", "!=", ">", ">=", "<", "<=", "<=>", "IS DISTINCT FROM", "IS NOT DISTINCT FROM"));
    
    private static final Collection<String> ARITHMETIC_OPERATORS = new HashSet<>(Arrays.asList("+", "-", "*", "/"));
    
    private final SQLStatementContext sqlStatementContext;
    
    private final Map<Integer, ExpressionSegment> parameterTypes = new HashMap<>();
    
    /**
     * Extract parameter types.
     *
     * @return column segment or data type segment which decides the parameter type by parameter index
     */
    Map<Integer, ExpressionSegment> extract() {
        SQLStatement sqlStatement = sqlStatementContext.getSqlStatement();
        if (sqlStatement instanceof SelectStatement) {
            extractFromSelect((SelectStatement) sqlStatement);
        } else if (sqlStatement instanceof InsertStatement) {
            extractFromInsert((InsertStatement) sqlStatement);
        } else if (sqlStatement instanceof UpdateStatement) {
            extractFromUpdate((UpdateStatement) sqlStatement);
        } else if (sqlStatement instanceof DeleteStatement) {
            ((DeleteStatement) sqlStatement).getWhere().ifPresent(optional -> extractFromExpression(optional.getExpr()));
            ((DeleteStatement) sqlStatement).getReturning().ifPresent(this::extractFromReturning);
        }
        return parameterTypes;
    }
    
    private void extractFromSelect(final SelectStatement selectStatement) {
        selectStatement.getWith().ifPresent(this::extractFromWith);
        if (selectStatement.getCombine().isPresent()) {
            CombineSegment combine = selectStatement.getCombine().get();
            extractFromSelect(combine.getLeft().getSelect());
            extractFromSelect(combine.getRight().getSelect());
        } else {
            extractFromProjections(selectStatement.getProjections());
            selectStatement.getFrom().ifPresent(this::extractFromTable);
            selectStatement.getWhere().ifPresent(optional -> extractFromExpression(optional.getExpr()));
            selectStatement.getGroupBy().ifPresent(optional -> extractFromOrderByItems(optional.getGroupByItems()));
            selectStatement.getHaving().ifPresent(optional -> extractFromExpression(optional.getExpr()));
        }
        selectStatement.getOrderBy().ifPresent(optional -> extractFromOrderByItems(optional.getOrderByItems()));
        selectStatement.getLimit().ifPresent(this::extractFromLimit);
    }
    
    private void extractFromWith(final WithSegment with) {
        with.getCommonTableExpressions().forEach(each -> extractFromSelect(each.getSubquery().getSelect()));
    }
    
    private void extractFromProjections(final ProjectionsSegment projections) {
        for (ProjectionSegment each : projections.getProjections()) {
            if (each instanceof ExpressionProjectionSegment) {
                extractFromExpression(((ExpressionProjectionSegment) each).getExpr());
            } else if (each instanceof AggregationProjectionSegment) {
                extractFromExpression((AggregationProjectionSegment) each);
            } else if (each instanceof SubqueryProjectionSegment) {
                extractFromSelect(((SubqueryProjectionSegment) each).getSubquery().getSelect());
            }
        }
    }
    
    private void extractFromExpression(final ExpressionSegment expression) {
        if (expression instanceof BinaryOperationExpression) {
            extractFromBinaryOperation((BinaryOperationExpression) expression);
        } else if (expression instanceof BetweenExpression) {
            extractFromBetween((BetweenExpression) expression);
        } else if (expression instanceof InExpression) {
            extractFromIn((InExpression) expression);
        } else if (expression instanceof ListExpression) {
            extractFromExpressions(((ListExpression) expression).getItems());
        } else if (expression instanceof NotExpression) {
            extractFromExpression(((NotExpression) expression).getExpression());
        } else if (expression instanceof FunctionSegment) {
            extractFromFunction((FunctionSegment) expression);
        } else if (expression instanceof AggregationProjectionSegment) {
            extractFromExpressions(((AggregationProjectionSegment) expression).getParameters());
            ((AggregationProjectionSegment) expression).getWindow().ifPresent(this::extractFromWindow);
        } else if (expression instanceof CaseWhenExpression) {
            extractFromCaseWhen((CaseWhenExpression) expression);
        } else if (expression instanceof CommonExpressionSegment) {
            extractFromExpressions(((CommonExpressionSegment) expression).getChildren());
        } else if (expression instanceof SubqueryExpressionSegment) {
            extractFromSelect(((SubqueryExpressionSegment) expression).getSubquery().getSelect());
        } else if (expression instanceof ExistsSubqueryExpression) {
            extractFromSelect(((ExistsSubqueryExpression) expression).getSubquery().getSelect());
        }
    }
    
    private void extractFromBinaryOperation(final BinaryOperationExpression expression) {
        if (!"||".equals(expression.getOperator())) {
            putType(expression.getLeft(), expression.getRight());
        }
        if (COMPARISON_OPERATORS.contains(expression.getOperator())) {
            putType(expression.getRight(), expression.getLeft());
        }
        extractFromExpression(expression.getLeft());
        extractFromExpression(expression.getRight());
    }
    
    private void putType(final ExpressionSegment type, final ExpressionSegment value) {
        if (!(type instanceof ColumnSegment) && !(type instanceof DataTypeSegment)) {
            return;
        }
        if (value instanceof ParameterMarkerExpressionSegment) {
            parameterTypes.putIfAbsent(((ParameterMarkerExpressionSegment) value).getParameterMarkerIndex(), type);
        } else if (value instanceof CommonExpressionSegment && 1 == ((CommonExpressionSegment) value).getChildren().size()) {
            putType(type, ((CommonExpressionSegment) value).getChildren().iterator().next());
        } else if (value instanceof BinaryOperationExpression && ARITHMETIC_OPERATORS.contains(((BinaryOperationExpression) value).getOperator())) {
            putType(type, ((BinaryOperationExpression) value).getLeft());
            putType(type, ((BinaryOperationExpression) value).getRight());
        }
    }
    
    private void extractFromBetween(final BetweenExpression expression) {
        putType(expression.getLeft(), expression.getBetweenExpr());
        putType(expression.getLeft(), expression.getAndExpr());
        putType(expression.getBetweenExpr(), expression.getLeft());
        extractFromExpression(expression.getLeft());
        extractFromExpression(expression.getBetweenExpr());
        extractFromExpression(expression.getAndExpr());
    }
    
    private void extractFromIn(final InExpression expression) {
        if (expression.getRight() instanceof ListExpression) {
            putTypes(expression.getLeft(), ((ListExpression) expression.getRight()).getItems());
        }
        extractFromExpression(expression.getLeft());
        extractFromExpression(expression.getRight());
    }
    
    private void putTypes(final ExpressionSegment type, final Collection<ExpressionSegment> values) {
        for (ExpressionSegment each : values) {
            putType(type, each);
        }
    }
    
    private void extractFromExpressions(final Collection<ExpressionSegment> expressions) {
        for (ExpressionSegment each : expressions) {
            extractFromExpression(each);
        }
    }
    
    private void extractFromFunction(final FunctionSegment function) {
        Iterator<ExpressionSegment> params = function.getParameters().iterator();
        if ("CAST".equalsIgnoreCase(function.getFunctionName()) && 2 == function.getParameters().size()) {
            ExpressionSegment operand = params.next();
            putType(params.next(), operand);
        }
        extractFromExpressions(function.getParameters());
        function.getWindow().ifPresent(this::extractFromWindow);
    }
    
    private void extractFromWindow(final WindowItemSegment window) {
        if (null != window.getPartitionListSegments()) {
            extractFromExpressions(window.getPartitionListSegments());
        }
        if (null != window.getOrderBySegment()) {
            extractFromOrderByItems(window.getOrderBySegment().getOrderByItems());
        }
    }
    
    private void extractFromOrderByItems(final Collection<OrderByItemSegment> items) {
        for (OrderByItemSegment each : items) {
            if (each instanceof ExpressionOrderByItemSegment) {
                extractFromExpression(((ExpressionOrderByItemSegment) each).getExpr());
            }
        }
    }
    
    private void extractFromCaseWhen(final CaseWhenExpression expression) {
        putTypes(expression.getCaseExpr(), expression.getWhenExprs());
        extractFromExpression(expression.getCaseExpr());
        extractFromExpressions(expression.getWhenExprs());
        extractFromExpressions(expression.getThenExprs());
        extractFromExpression(expression.getElseExpr());
    }
    
    private void extractFromTable(final TableSegment table) {
        if (table instanceof JoinTableSegment) {
            extractFromTable(((JoinTableSegment) table).getLeft());
            extractFromTable(((JoinTableSegment) table).getRight());
            extractFromExpression(((JoinTableSegment) table).getCondition());
        } else if (table instanceof SubqueryTableSegment) {
            extractFromSelect(((SubqueryTableSegment) table).getSubquery().getSelect());
        } else if (table instanceof FunctionTableSegment) {
            extractFromExpression(((FunctionTableSegment) table).getTableFunction());
        }
    }
    
    private void extractFromLimit(final LimitSegment limit) {
        for (ParameterMarkerSegment each : sqlStatementContext.getSqlStatement().getParameterMarkers()) {
            if (each.getStartIndex() >= limit.getStartIndex() && each.getStopIndex() <= limit.getStopIndex()) {
                DataTypeSegment dataType = new DataTypeSegment();
                dataType.setDataTypeName("BIGINT");
                parameterTypes.put(each.getParameterIndex(), dataType);
            }
        }
    }
    
    private void extractFromInsert(final InsertStatement insertStatement) {
        insertStatement.getInsertSelect().ifPresent(optional -> extractFromSelect(optional.getSelect()));
        for (InsertValuesSegment each : insertStatement.getValues()) {
            extractFromInsertValues(insertStatement, each.getValues());
        }
        insertStatement.getReturning().ifPresent(this::extractFromReturning);
    }
    
    private void extractFromInsertValues(final InsertStatement insertStatement, final List<ExpressionSegment> values) {
        Iterator<String> columnNames = ((InsertStatementContext) sqlStatementContext).getColumnNames().iterator();
        for (ExpressionSegment each : values) {
            if (columnNames.hasNext()) {
                putType(createInsertColumn(insertStatement, new IdentifierValue(columnNames.next())), each);
            }
            extractFromExpression(each);
        }
    }
    
    private ColumnSegment createInsertColumn(final InsertStatement insertStatement, final IdentifierValue columnName) {
        ColumnSegment result = new ColumnSegment(0, 0, columnName);
        insertStatement.getTable().ifPresent(optional -> result.setColumnBoundInfo(
                new ColumnSegmentBoundInfo(null, optional.getTableName().getIdentifier(), columnName, TableSourceType.PHYSICAL_TABLE)));
        return result;
    }
    
    private void extractFromReturning(final ReturningSegment returning) {
        extractFromProjections(returning.getProjections());
    }
    
    private void extractFromUpdate(final UpdateStatement updateStatement) {
        for (ColumnAssignmentSegment each : updateStatement.getSetAssignment().getAssignments()) {
            putType(each.getColumns().get(0), each.getValue());
            extractFromExpression(each.getValue());
        }
        updateStatement.getWhere().ifPresent(optional -> extractFromExpression(optional.getExpr()));
        updateStatement.getReturning().ifPresent(this::extractFromReturning);
    }
}
