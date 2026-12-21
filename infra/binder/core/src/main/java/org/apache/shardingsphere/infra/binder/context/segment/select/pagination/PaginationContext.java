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

package org.apache.shardingsphere.infra.binder.context.segment.select.pagination;

import lombok.Getter;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.SelectStatementContext;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.apache.shardingsphere.infra.exception.generic.UnsupportedSQLOperationException;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.BinaryOperationExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.CaseWhenExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.UnaryOperationExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.LiteralExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.ParameterMarkerExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.pagination.ExpressionPaginationValueSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.pagination.NumberLiteralPaginationValueSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.pagination.PaginationValueSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.pagination.ParameterMarkerPaginationValueSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.pagination.limit.LimitValueSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.pagination.rownum.ExpressionRowNumberValueSegment;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;

/**
 * Pagination context.
 */
public final class PaginationContext {
    
    @Getter
    private final boolean hasPagination;
    
    private final PaginationValueSegment offsetSegment;
    
    private final PaginationValueSegment rowCountSegment;
    
    private final Long actualOffset;
    
    private final Long actualRowCount;
    
    public PaginationContext(final PaginationValueSegment offsetSegment, final PaginationValueSegment rowCountSegment, final List<Object> params) {
        hasPagination = null != offsetSegment || null != rowCountSegment;
        this.offsetSegment = offsetSegment;
        this.rowCountSegment = rowCountSegment;
        actualOffset = null == offsetSegment ? Long.valueOf(0L) : getValue(offsetSegment, params);
        actualRowCount = null == rowCountSegment ? null : getValue(rowCountSegment, params);
    }
    
    private Long getValue(final PaginationValueSegment paginationValueSegment, final List<Object> params) {
        if (paginationValueSegment instanceof ParameterMarkerPaginationValueSegment) {
            Object obj = null == params || params.isEmpty() ? 0L : params.get(((ParameterMarkerPaginationValueSegment) paginationValueSegment).getParameterIndex());
            if (null == obj) {
                return null;
            }
            return getLongValue(obj);
        }
        if (paginationValueSegment instanceof ExpressionRowNumberValueSegment) {
            return ((ExpressionRowNumberValueSegment) paginationValueSegment).getValue(params);
        }
        if (paginationValueSegment instanceof ExpressionPaginationValueSegment) {
            return getValueFromExpression(((ExpressionPaginationValueSegment) paginationValueSegment).getExpression(), params);
        }
        return ((NumberLiteralPaginationValueSegment) paginationValueSegment).getValue();
    }
    
    private Long getLongValue(final Object value) {
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        if (value instanceof byte[]) {
            return Long.parseLong(new String((byte[]) value, StandardCharsets.UTF_8));
        }
        return Long.parseLong(value.toString());
    }
    
    private Long getValueFromExpression(final ExpressionSegment expressionSegment, final List<Object> params) {
        BigDecimal result = evaluate(expressionSegment, params);
        return null == result ? null : result.setScale(0, RoundingMode.HALF_UP).longValue();
    }
    
    private BigDecimal evaluate(final ExpressionSegment expressionSegment, final List<Object> params) {
        if (expressionSegment instanceof LiteralExpressionSegment) {
            return toBigDecimal(((LiteralExpressionSegment) expressionSegment).getLiterals());
        }
        if (expressionSegment instanceof ParameterMarkerExpressionSegment) {
            return toBigDecimal(getParameter((ParameterMarkerExpressionSegment) expressionSegment, params));
        }
        if (expressionSegment instanceof UnaryOperationExpression) {
            return evaluateUnaryOperationExpression((UnaryOperationExpression) expressionSegment, params);
        }
        if (expressionSegment instanceof BinaryOperationExpression) {
            return evaluateBinaryOperationExpression((BinaryOperationExpression) expressionSegment, params);
        }
        if (expressionSegment instanceof CaseWhenExpression) {
            return evaluateCaseWhenExpression((CaseWhenExpression) expressionSegment, params);
        }
        return null;
    }
    
    private Object getParameter(final ParameterMarkerExpressionSegment parameterMarker, final List<Object> params) {
        return null == params || params.size() <= parameterMarker.getParameterMarkerIndex() ? null : params.get(parameterMarker.getParameterMarkerIndex());
    }
    
    private BigDecimal toBigDecimal(final Object value) {
        if (null == value || value instanceof Boolean) {
            return null;
        }
        if (value instanceof BigDecimal) {
            return (BigDecimal) value;
        }
        String text = value instanceof byte[] ? new String((byte[]) value, StandardCharsets.UTF_8) : value.toString();
        try {
            return new BigDecimal(text.trim());
        } catch (final NumberFormatException ignored) {
            return null;
        }
    }
    
    private BigDecimal evaluateUnaryOperationExpression(final UnaryOperationExpression unaryOperationExpression, final List<Object> params) {
        BigDecimal value = evaluate(unaryOperationExpression.getExpression(), params);
        if (null == value) {
            return null;
        }
        switch (unaryOperationExpression.getOperator()) {
            case "+":
                return value;
            case "-":
                return value.negate();
            default:
                return null;
        }
    }
    
    private BigDecimal evaluateBinaryOperationExpression(final BinaryOperationExpression binaryOperationExpression, final List<Object> params) {
        BigDecimal left = evaluate(binaryOperationExpression.getLeft(), params);
        BigDecimal right = evaluate(binaryOperationExpression.getRight(), params);
        if (null == left || null == right) {
            return null;
        }
        switch (binaryOperationExpression.getOperator()) {
            case "+":
                return left.add(right);
            case "-":
                return left.subtract(right);
            case "*":
                return left.multiply(right);
            case "/":
                return divide(left, right);
            default:
                return null;
        }
    }
    
    private BigDecimal divide(final BigDecimal dividend, final BigDecimal divisor) {
        if (0 == divisor.signum()) {
            return null;
        }
        int scale = Math.max(dividend.scale(), 0) + Math.max(divisor.scale(), 0);
        return dividend.divide(divisor, scale, RoundingMode.DOWN);
    }
    
    private BigDecimal evaluateCaseWhenExpression(final CaseWhenExpression caseWhenExpression, final List<Object> params) {
        if (null != caseWhenExpression.getCaseExpr()) {
            return null;
        }
        Iterator<ExpressionSegment> whenIterator = caseWhenExpression.getWhenExprs().iterator();
        Iterator<ExpressionSegment> thenIterator = caseWhenExpression.getThenExprs().iterator();
        while (whenIterator.hasNext() && thenIterator.hasNext()) {
            Boolean whenValue = getBooleanValueFromExpression(whenIterator.next(), params);
            if (Boolean.TRUE.equals(whenValue)) {
                return evaluate(thenIterator.next(), params);
            }
            thenIterator.next();
        }
        return null == caseWhenExpression.getElseExpr() ? null : evaluate(caseWhenExpression.getElseExpr(), params);
    }
    
    private Boolean getBooleanValueFromExpression(final ExpressionSegment expressionSegment, final List<Object> params) {
        if (expressionSegment instanceof LiteralExpressionSegment) {
            Object literals = ((LiteralExpressionSegment) expressionSegment).getLiterals();
            if (literals instanceof Boolean) {
                return (Boolean) literals;
            }
            return null == literals ? null : Boolean.parseBoolean(literals.toString());
        }
        if (expressionSegment instanceof ParameterMarkerExpressionSegment) {
            Object obj = getParameter((ParameterMarkerExpressionSegment) expressionSegment, params);
            return null == obj ? null : Boolean.parseBoolean(obj.toString());
        }
        return null;
    }
    
    private long getEvaluatedValue(final Long value, final PaginationValueSegment paginationValueSegment) {
        checkEvaluated(value, paginationValueSegment);
        return value;
    }
    
    private void checkEvaluated(final Long value, final PaginationValueSegment paginationValueSegment) {
        ShardingSpherePreconditions.checkState(null != value || !(paginationValueSegment instanceof ExpressionPaginationValueSegment), () -> new UnsupportedSQLOperationException(
                String.format("pagination expression `%s` can not be evaluated", ((ExpressionPaginationValueSegment) paginationValueSegment).getExpression().getText())));
    }
    
    /**
     * Get offset segment.
     *
     * @return offset segment
     */
    public Optional<PaginationValueSegment> getOffsetSegment() {
        return Optional.ofNullable(offsetSegment);
    }
    
    /**
     * Get row count segment.
     *
     * @return row count segment
     */
    public Optional<PaginationValueSegment> getRowCountSegment() {
        return Optional.ofNullable(rowCountSegment);
    }
    
    /**
     * Get actual offset.
     *
     * @return actual offset
     */
    public long getActualOffset() {
        if (null == offsetSegment) {
            return 0L;
        }
        long result = getEvaluatedValue(actualOffset, offsetSegment);
        return offsetSegment.isBoundOpened() ? result - 1L : result;
    }
    
    /**
     * Get actual row count.
     *
     * @return actual row count
     */
    public Optional<Long> getActualRowCount() {
        if (null == rowCountSegment) {
            return Optional.empty();
        }
        long result = getEvaluatedValue(actualRowCount, rowCountSegment);
        return Optional.of(rowCountSegment.isBoundOpened() ? result + 1L : result);
    }
    
    /**
     * Get offset parameter index.
     *
     * @return offset parameter index
     */
    public Optional<Integer> getOffsetParameterIndex() {
        // TODO handle offsetSegment instance of ExpressionRowNumberValueSegment
        return offsetSegment instanceof ParameterMarkerPaginationValueSegment ? Optional.of(((ParameterMarkerPaginationValueSegment) offsetSegment).getParameterIndex()) : Optional.empty();
    }
    
    /**
     * Get row count parameter index.
     *
     * @return row count parameter index
     */
    public Optional<Integer> getRowCountParameterIndex() {
        // TODO handle offsetSegment instance of ExpressionRowNumberValueSegment
        return rowCountSegment instanceof ParameterMarkerPaginationValueSegment
                ? Optional.of(((ParameterMarkerPaginationValueSegment) rowCountSegment).getParameterIndex())
                : Optional.empty();
    }
    
    /**
     * Get revised offset.
     *
     * @return revised offset
     */
    public long getRevisedOffset() {
        checkEvaluated(actualOffset, offsetSegment);
        return 0L;
    }
    
    /**
     * Get revised row count.
     *
     * @param selectStatementContext select statement context
     * @return revised row count
     */
    public long getRevisedRowCount(final SelectStatementContext selectStatementContext) {
        if (isMaxRowCount(selectStatementContext)) {
            return Integer.MAX_VALUE;
        }
        long rowCount = getEvaluatedValue(actualRowCount, rowCountSegment);
        return rowCountSegment instanceof LimitValueSegment ? getEvaluatedValue(actualOffset, offsetSegment) + rowCount : rowCount;
    }
    
    private boolean isMaxRowCount(final SelectStatementContext selectStatementContext) {
        return (!selectStatementContext.getGroupByContext().getItems().isEmpty()
                || !selectStatementContext.getProjectionsContext().getAggregationProjections().isEmpty()) && !selectStatementContext.isSameGroupByAndOrderByItems();
    }
}
