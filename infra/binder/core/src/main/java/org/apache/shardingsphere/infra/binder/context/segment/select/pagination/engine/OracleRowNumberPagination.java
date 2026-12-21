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

package org.apache.shardingsphere.infra.binder.context.segment.select.pagination.engine;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.shardingsphere.database.connector.core.metadata.database.enums.QuoteCharacter;
import org.apache.shardingsphere.sql.parser.statement.core.enums.JoinType;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.BinaryOperationExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.LiteralExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.ParameterMarkerExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ColumnProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ShorthandProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.ColumnOrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.OrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.JoinTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SubqueryTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.TableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Recognizes Oracle pagination over a ROWNUM alias in an inline view.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class OracleRowNumberPagination {
    
    static Collection<BinaryOperationExpression> findPageBounds(final SelectStatement select) {
        if (!isSimpleSelect(select) || select.getOrderBy().isPresent() || !select.getWhere().isPresent() || !isShorthandSelect(select)) {
            return Collections.emptyList();
        }
        Optional<SubqueryTableSegment> inlineView = findInlineView(select);
        if (!inlineView.isPresent()) {
            return Collections.emptyList();
        }
        SelectStatement numberingSelect = inlineView.get().getSubquery().getSelect();
        Optional<SubqueryTableSegment> sourceView = findInlineView(numberingSelect);
        if (!isSimpleSelect(numberingSelect) || numberingSelect.getOrderBy().isPresent() || !sourceView.isPresent()) {
            return Collections.emptyList();
        }
        Optional<IdentifierValue> rowNumberAlias = findRowNumberAlias(numberingSelect, sourceView.get());
        boolean rowNumberFirst = rowNumberAlias.isPresent() && numberingSelect.getProjections().getProjections().iterator().next() instanceof ColumnProjectionSegment;
        if (!rowNumberAlias.isPresent() || !supportsSource(sourceView.get().getSubquery().getSelect(), rowNumberFirst)) {
            return Collections.emptyList();
        }
        return findBounds(select.getWhere().get().getExpr(), numberingSelect, inlineView.get(), normalize(rowNumberAlias.get()));
    }
    
    private static boolean isSimpleSelect(final SelectStatement select) {
        return null != select.getProjections() && !select.getProjections().isDistinctRow() && !select.getCombine().isPresent() && !select.getWith().isPresent()
                && !select.getGroupBy().isPresent() && !select.getHaving().isPresent() && !select.getLimit().isPresent() && !select.getLock().isPresent()
                && !select.getModel().isPresent() && !select.getHierarchicalQuery().isPresent();
    }
    
    private static boolean isShorthandSelect(final SelectStatement select) {
        Collection<ProjectionSegment> projections = select.getProjections().getProjections();
        if (1 != projections.size()) {
            return false;
        }
        ProjectionSegment projection = projections.iterator().next();
        return projection instanceof ShorthandProjectionSegment && !((ShorthandProjectionSegment) projection).getOwner().isPresent();
    }
    
    private static Optional<SubqueryTableSegment> findInlineView(final SelectStatement select) {
        return select.getFrom().filter(SubqueryTableSegment.class::isInstance).map(SubqueryTableSegment.class::cast).filter(each -> !each.getPivot().isPresent());
    }
    
    private static boolean supportsSource(final SelectStatement select, final boolean rowNumberFirst) {
        if (!isSimpleSelect(select) || !select.getFrom().filter(OracleRowNumberPagination::isSupportedSourceTable).isPresent()) {
            return false;
        }
        boolean orderedJoin = select.getOrderBy().isPresent() && select.getFrom().get() instanceof JoinTableSegment;
        Collection<ProjectionSegment> projections = select.getProjections().getProjections();
        for (ProjectionSegment each : projections) {
            if (!(each instanceof ColumnProjectionSegment) && (orderedJoin || !(each instanceof ShorthandProjectionSegment))) {
                return false;
            }
        }
        if (!select.getOrderBy().isPresent()) {
            return true;
        }
        for (OrderByItemSegment each : select.getOrderBy().get().getOrderByItems()) {
            if (!(each instanceof ColumnOrderByItemSegment)) {
                return false;
            }
            ColumnSegment column = ((ColumnOrderByItemSegment) each).getColumn();
            if (column.getOwner().isPresent() || !rowNumberFirst && !containsProjection(projections, normalize(column.getIdentifier()))) {
                return false;
            }
        }
        return true;
    }
    
    private static boolean isSupportedSourceTable(final TableSegment table) {
        if (table instanceof SimpleTableSegment) {
            return true;
        }
        if (!(table instanceof JoinTableSegment)) {
            return false;
        }
        JoinTableSegment join = (JoinTableSegment) table;
        return JoinType.INNER.name().equals(join.getJoinType()) && join.getLeft() instanceof SimpleTableSegment && join.getRight() instanceof SimpleTableSegment;
    }
    
    private static boolean containsProjection(final Collection<ProjectionSegment> projections, final String columnName) {
        for (ProjectionSegment each : projections) {
            if (each instanceof ColumnProjectionSegment) {
                ColumnProjectionSegment projection = (ColumnProjectionSegment) each;
                IdentifierValue identifier = projection.getColumn().getIdentifier();
                if (columnName.equals(normalize(identifier)) || columnName.equals(normalize(projection.getAlias().orElse(identifier)))) {
                    return true;
                }
            }
        }
        return false;
    }
    
    private static Optional<IdentifierValue> findRowNumberAlias(final SelectStatement select, final SubqueryTableSegment sourceView) {
        Collection<ProjectionSegment> projections = select.getProjections().getProjections();
        if (2 != projections.size()) {
            return Optional.empty();
        }
        Optional<IdentifierValue> result = Optional.empty();
        boolean containsShorthand = false;
        String tableAlias = sourceView.getAlias().map(OracleRowNumberPagination::normalize).orElse("");
        for (ProjectionSegment each : projections) {
            if (each instanceof ColumnProjectionSegment && isRowNumber(((ColumnProjectionSegment) each).getColumn())) {
                result = ((ColumnProjectionSegment) each).getAlias();
            } else if (each instanceof ShorthandProjectionSegment
                    && !((ShorthandProjectionSegment) each).getOwner().filter(owner -> !tableAlias.equals(normalize(owner.getIdentifier()))).isPresent()) {
                containsShorthand = true;
            } else {
                return Optional.empty();
            }
        }
        return containsShorthand ? result : Optional.empty();
    }
    
    private static boolean isRowNumber(final ColumnSegment column) {
        return !column.getOwner().isPresent() && QuoteCharacter.NONE == column.getIdentifier().getQuoteCharacter() && "ROWNUM".equalsIgnoreCase(column.getIdentifier().getValue());
    }
    
    private static Collection<BinaryOperationExpression> findBounds(final ExpressionSegment outerWhere, final SelectStatement numberingSelect,
                                                                    final SubqueryTableSegment numberingView, final String rowNumberAlias) {
        String tableAlias = numberingView.getAlias().map(OracleRowNumberPagination::normalize).orElse("");
        if (numberingSelect.getWhere().isPresent()) {
            Optional<BinaryOperationExpression> upperBound = findComparison(numberingSelect.getWhere().get().getExpr(), false)
                    .filter(each -> isRowNumber((ColumnSegment) each.getLeft()));
            Optional<BinaryOperationExpression> lowerBound = findAliasComparison(outerWhere, tableAlias, rowNumberAlias, true);
            return upperBound.isPresent() && lowerBound.isPresent() ? Arrays.asList(lowerBound.get(), upperBound.get()) : Collections.emptyList();
        }
        if (!(outerWhere instanceof BinaryOperationExpression) || !"AND".equalsIgnoreCase(((BinaryOperationExpression) outerWhere).getOperator())) {
            return Collections.emptyList();
        }
        BinaryOperationExpression conjunction = (BinaryOperationExpression) outerWhere;
        if (findAliasComparison(conjunction.getLeft(), tableAlias, rowNumberAlias, true).isPresent()
                && findAliasComparison(conjunction.getRight(), tableAlias, rowNumberAlias, false).isPresent()
                || findAliasComparison(conjunction.getRight(), tableAlias, rowNumberAlias, true).isPresent()
                        && findAliasComparison(conjunction.getLeft(), tableAlias, rowNumberAlias, false).isPresent()) {
            return Arrays.asList((BinaryOperationExpression) conjunction.getLeft(), (BinaryOperationExpression) conjunction.getRight());
        }
        return Collections.emptyList();
    }
    
    private static Optional<BinaryOperationExpression> findAliasComparison(final ExpressionSegment expression, final String tableAlias, final String rowNumberAlias, final boolean lower) {
        return findComparison(expression, lower).filter(each -> {
            ColumnSegment column = (ColumnSegment) each.getLeft();
            return rowNumberAlias.equals(normalize(column.getIdentifier()))
                    && !column.getOwner().filter(owner -> !tableAlias.equals(normalize(owner.getIdentifier()))).isPresent();
        });
    }
    
    private static Optional<BinaryOperationExpression> findComparison(final ExpressionSegment expression, final boolean lower) {
        if (!(expression instanceof BinaryOperationExpression)) {
            return Optional.empty();
        }
        BinaryOperationExpression comparison = (BinaryOperationExpression) expression;
        String operator = comparison.getOperator();
        boolean matchesDirection = lower ? ">".equals(operator) || ">=".equals(operator) : "<".equals(operator) || "<=".equals(operator);
        return comparison.getLeft() instanceof ColumnSegment && matchesDirection
                && (comparison.getRight() instanceof ParameterMarkerExpressionSegment
                        || comparison.getRight() instanceof LiteralExpressionSegment && isIntegralBound(((LiteralExpressionSegment) comparison.getRight()).getLiterals()))
                                ? Optional.of(comparison)
                                : Optional.empty();
    }
    
    private static String normalize(final IdentifierValue identifier) {
        return QuoteCharacter.NONE == identifier.getQuoteCharacter() ? identifier.getValue().toUpperCase(Locale.ROOT) : identifier.getValue();
    }
    
    static boolean supportsParameters(final Collection<BinaryOperationExpression> bounds, final List<Object> params) {
        if (null == params || params.isEmpty()) {
            return true;
        }
        for (BinaryOperationExpression each : bounds) {
            if (each.getRight() instanceof ParameterMarkerExpressionSegment) {
                int index = ((ParameterMarkerExpressionSegment) each.getRight()).getParameterMarkerIndex();
                if (index < 0 || index >= params.size() || !isIntegralBound(params.get(index))) {
                    return false;
                }
            }
        }
        return true;
    }
    
    private static boolean isIntegralBound(final Object value) {
        if (value instanceof Number || value instanceof String) {
            try {
                long bound = new BigDecimal(value.toString()).longValueExact();
                return Long.MIN_VALUE != bound && Long.MAX_VALUE != bound && (!(value instanceof String) || Long.parseLong((String) value) == bound);
            } catch (final ArithmeticException | NumberFormatException ignored) {
                return false;
            }
        }
        return false;
    }
}
