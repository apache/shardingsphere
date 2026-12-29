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

package org.apache.shardingsphere.sql.parser.engine.firebird.visitor.statement.type;

import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.misc.Interval;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.sql.parser.api.ASTNode;
import org.apache.shardingsphere.sql.parser.api.visitor.statement.type.DMLStatementVisitor;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.AliasContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.AssignmentContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.AssignmentValueContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.AssignmentValuesContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.ColumnNamesContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.CombineClauseContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.DeleteContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.DuplicateSpecificationContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.EscapedTableReferenceContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.ExprContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.FirstSkipClauseContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.FirstValueContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.FromClauseContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.GroupByClauseContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.HavingClauseContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.InsertContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.InsertValuesClauseContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.JoinSpecificationContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.JoinedTableContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.LimitClauseContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.MergeContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.NumberLiteralsContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.OffsetDefinitionContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.OrderByItemContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.ParameterMarkerContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.ProjectionContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.ProjectionsContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.QualifiedShorthandContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.ReturningClauseContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.RowsClauseContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.SelectClauseContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.SelectContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.SelectSpecificationContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.SetAssignmentsClauseContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.SingleTableClauseContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.SkipValueContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.SubqueryContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.TableFactorContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.TableReferenceContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.TableReferencesContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.UpdateContext;
import org.apache.shardingsphere.sql.parser.autogen.FirebirdStatementParser.WhereClauseContext;
import org.apache.shardingsphere.sql.parser.engine.firebird.visitor.statement.FirebirdStatementVisitor;
import org.apache.shardingsphere.sql.parser.statement.core.enums.CombineType;
import org.apache.shardingsphere.sql.parser.statement.core.enums.JoinType;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.ReturningSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.assignment.ColumnAssignmentSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.assignment.InsertValuesSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.assignment.SetAssignmentSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.InsertColumnsSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.combine.CombineSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.BinaryOperationExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.FunctionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.complex.CommonExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.LiteralExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.ParameterMarkerExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.subquery.SubqueryExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.subquery.SubquerySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.AggregationProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ColumnProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ExpressionProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionsSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ShorthandProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.SubqueryProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.GroupBySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.OrderBySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.OrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.pagination.PaginationValueSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.pagination.limit.ExpressionLimitValueSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.pagination.limit.LimitSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.pagination.limit.NumberLiteralLimitValueSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.pagination.limit.ParameterMarkerLimitValueSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.predicate.HavingSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.predicate.WhereSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.AliasSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.OwnerSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.ParameterMarkerSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.WithSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.FunctionTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.JoinTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SubqueryTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.TableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.DeleteStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.InsertStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.MergeStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.UpdateStatement;
import org.apache.shardingsphere.sql.parser.statement.core.value.collection.CollectionValue;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.apache.shardingsphere.sql.parser.statement.core.value.literal.impl.BooleanLiteralValue;
import org.apache.shardingsphere.sql.parser.statement.core.value.literal.impl.NumberLiteralValue;
import org.apache.shardingsphere.sql.parser.statement.core.value.parametermarker.ParameterMarkerValue;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * DML statement visitor for Firebird.
 */
public final class FirebirdDMLStatementVisitor extends FirebirdStatementVisitor implements DMLStatementVisitor {
    
    public FirebirdDMLStatementVisitor(final DatabaseType databaseType) {
        super(databaseType);
    }
    
    @Override
    public ASTNode visitInsert(final InsertContext ctx) {
        InsertStatement insertValuesStatement = (InsertStatement) visit(ctx.insertValuesClause());
        InsertStatement result = InsertStatement.builder().databaseType(getDatabaseType()).table((SimpleTableSegment) visit(ctx.tableName()))
                .insertColumns(insertValuesStatement.getInsertColumns().orElse(null)).values(insertValuesStatement.getValues())
                .returning(null == ctx.returningClause() ? null : (ReturningSegment) visit(ctx.returningClause())).build();
        result.addParameterMarkers(getParameterMarkerSegments());
        return result;
    }
    
    @SuppressWarnings("unchecked")
    @Override
    public ASTNode visitInsertValuesClause(final InsertValuesClauseContext ctx) {
        InsertColumnsSegment insertColumns;
        if (null != ctx.columnNames()) {
            ColumnNamesContext columnNames = ctx.columnNames();
            CollectionValue<ColumnSegment> columnSegments = (CollectionValue<ColumnSegment>) visit(columnNames);
            insertColumns = new InsertColumnsSegment(columnNames.start.getStartIndex(), columnNames.stop.getStopIndex(), columnSegments.getValue());
        } else {
            insertColumns = new InsertColumnsSegment(ctx.start.getStartIndex() - 1, ctx.start.getStartIndex() - 1, Collections.emptyList());
        }
        return InsertStatement.builder().databaseType(getDatabaseType()).insertColumns(insertColumns).values(createInsertValuesSegments(ctx.assignmentValues())).build();
    }
    
    private Collection<InsertValuesSegment> createInsertValuesSegments(final Collection<AssignmentValuesContext> assignmentValuesContexts) {
        Collection<InsertValuesSegment> result = new LinkedList<>();
        for (AssignmentValuesContext each : assignmentValuesContexts) {
            result.add((InsertValuesSegment) visit(each));
        }
        return result;
    }
    
    @Override
    public ASTNode visitReturningClause(final ReturningClauseContext ctx) {
        return new ReturningSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(), (ProjectionsSegment) visit(ctx.projections()));
    }
    
    @Override
    public ASTNode visitUpdate(final UpdateContext ctx) {
        UpdateStatement.UpdateStatementBuilder result = UpdateStatement.builder()
                .databaseType(getDatabaseType())
                .table((TableSegment) visit(ctx.tableReferences()))
                .setAssignment((SetAssignmentSegment) visit(ctx.setAssignmentsClause()));
        if (null != ctx.whereClause()) {
            result.where((WhereSegment) visit(ctx.whereClause()));
        }
        if (null != ctx.orderByClause()) {
            result.orderBy((OrderBySegment) visit(ctx.orderByClause()));
        }
        if (null != ctx.rowsClause()) {
            result.limit(createRowsClauseLimit(ctx.rowsClause()));
        }
        if (null != ctx.returningClause()) {
            result.returning((ReturningSegment) visit(ctx.returningClause()));
        }
        UpdateStatement updateStatement = result.build();
        updateStatement.addParameterMarkers(getParameterMarkerSegments());
        return updateStatement;
    }
    
    @Override
    public ASTNode visitSetAssignmentsClause(final SetAssignmentsClauseContext ctx) {
        Collection<ColumnAssignmentSegment> assignments = new LinkedList<>();
        for (AssignmentContext each : ctx.assignment()) {
            assignments.add((ColumnAssignmentSegment) visit(each));
        }
        return new SetAssignmentSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(), assignments);
    }
    
    @Override
    public ASTNode visitAssignmentValues(final AssignmentValuesContext ctx) {
        List<ExpressionSegment> segments = new LinkedList<>();
        for (AssignmentValueContext each : ctx.assignmentValue()) {
            segments.add((ExpressionSegment) visit(each));
        }
        return new InsertValuesSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(), segments);
    }
    
    @Override
    public ASTNode visitAssignment(final AssignmentContext ctx) {
        ColumnSegment column = (ColumnSegment) visitColumnName(ctx.columnName());
        List<ColumnSegment> columnSegments = new LinkedList<>();
        columnSegments.add(column);
        ExpressionSegment value = (ExpressionSegment) visit(ctx.assignmentValue());
        return new ColumnAssignmentSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(), columnSegments, value);
    }
    
    @Override
    public ASTNode visitAssignmentValue(final AssignmentValueContext ctx) {
        return null == ctx.expr() ? new CommonExpressionSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(), ctx.getText(), Collections.emptyList()) : visit(ctx.expr());
    }
    
    @Override
    public ASTNode visitDelete(final DeleteContext ctx) {
        DeleteStatement.DeleteStatementBuilder result = DeleteStatement.builder().databaseType(getDatabaseType()).table((TableSegment) visit(ctx.singleTableClause()));
        if (null != ctx.whereClause()) {
            result.where((WhereSegment) visit(ctx.whereClause()));
        }
        if (null != ctx.orderByClause()) {
            result.orderBy((OrderBySegment) visit(ctx.orderByClause()));
        }
        if (null != ctx.rowsClause()) {
            result.limit(createRowsClauseLimit(ctx.rowsClause()));
        }
        if (null != ctx.returningClause()) {
            result.returning((ReturningSegment) visit(ctx.returningClause()));
        }
        DeleteStatement deleteStatement = result.build();
        deleteStatement.addParameterMarkers(getParameterMarkerSegments());
        return deleteStatement;
    }
    
    @Override
    public ASTNode visitSingleTableClause(final SingleTableClauseContext ctx) {
        SimpleTableSegment result = (SimpleTableSegment) visit(ctx.tableName());
        if (null != ctx.alias()) {
            result.setAlias((AliasSegment) visit(ctx.alias()));
        }
        return result;
    }
    
    @Override
    public ASTNode visitSelect(final SelectContext ctx) {
        WithSegment withSegment = null == ctx.withClause() ? null : (WithSegment) visit(ctx.withClause());
        SelectStatement result = (SelectStatement) visit(ctx.combineClause());
        if (null != withSegment) {
            result = createSelectStatementBuilder(result).with(withSegment).build();
        }
        result.addParameterMarkers(getParameterMarkerSegments());
        return result;
    }
    
    @Override
    public ASTNode visitCombineClause(final CombineClauseContext ctx) {
        SelectStatement result = (SelectStatement) visit(ctx.selectClause(0));
        if (1 == ctx.selectClause().size()) {
            return result;
        }
        SelectClauseContext firstContext = ctx.selectClause(0);
        SubquerySegment left = new SubquerySegment(firstContext.start.getStartIndex(), firstContext.stop.getStopIndex(), result, getOriginalText(firstContext));
        for (int i = 1; i < ctx.selectClause().size(); i++) {
            SelectClauseContext rightContext = ctx.selectClause(i);
            SelectStatement rightSelect = (SelectStatement) visit(rightContext);
            OrderBySegment trailingOrderBy = i == ctx.selectClause().size() - 1 ? rightSelect.getOrderBy().orElse(null) : null;
            if (null != trailingOrderBy) {
                rightSelect = createSelectStatementBuilder(rightSelect).orderBy(null).build();
            }
            SubquerySegment right = createCombineRightSubquery(rightContext, rightSelect, null != trailingOrderBy);
            result = SelectStatement.builder().databaseType(getDatabaseType()).projections(left.getSelect().getProjections())
                    .from(left.getSelect().getFrom().orElse(null))
                    .combine(new CombineSegment(left.getStartIndex(), right.getStopIndex(), left, getCombineType(ctx, rightContext), right))
                    .orderBy(trailingOrderBy).build();
            left = new SubquerySegment(left.getStartIndex(), right.getStopIndex(), result, ctx.start.getInputStream().getText(new Interval(left.getStartIndex(), right.getStopIndex())));
        }
        return result;
    }
    
    private SubquerySegment createCombineRightSubquery(final SelectClauseContext rightContext, final SelectStatement rightSelect, final boolean excludeTrailingOrderBy) {
        int stopIndex = excludeTrailingOrderBy ? getStopIndexBefore(rightContext, rightContext.orderByClause()) : rightContext.stop.getStopIndex();
        return new SubquerySegment(rightContext.start.getStartIndex(), stopIndex, rightSelect,
                rightContext.start.getInputStream().getText(new Interval(rightContext.start.getStartIndex(), stopIndex)));
    }
    
    private int getStopIndexBefore(final ParserRuleContext parent, final ParserRuleContext child) {
        ParseTree previous = parent.getChild(parent.children.indexOf(child) - 1);
        return previous instanceof TerminalNode ? ((TerminalNode) previous).getSymbol().getStopIndex() : ((ParserRuleContext) previous).stop.getStopIndex();
    }
    
    private CombineType getCombineType(final CombineClauseContext ctx, final SelectClauseContext rightContext) {
        ParseTree previous = ctx.getChild(ctx.children.indexOf(rightContext) - 1);
        boolean isUnionAll = previous instanceof TerminalNode && FirebirdStatementParser.ALL == ((TerminalNode) previous).getSymbol().getType();
        return isUnionAll ? CombineType.UNION_ALL : CombineType.UNION;
    }
    
    @Override
    public ASTNode visitSelectClause(final SelectClauseContext ctx) {
        SelectStatement.SelectStatementBuilder selectStatementBuilder = SelectStatement.builder().databaseType(getDatabaseType());
        if (null != ctx.firstSkipClause()) {
            selectStatementBuilder.limit((LimitSegment) visit(ctx.firstSkipClause()));
        }
        ProjectionsSegment projections = (ProjectionsSegment) visit(ctx.projections());
        selectStatementBuilder.projections(projections);
        if (!ctx.selectSpecification().isEmpty()) {
            projections.setDistinctRow(isDistinct(ctx.selectSpecification().get(0)));
        }
        if (null != ctx.fromClause()) {
            selectStatementBuilder.from((TableSegment) visit(ctx.fromClause()));
        }
        if (null != ctx.whereClause()) {
            selectStatementBuilder.where((WhereSegment) visit(ctx.whereClause()));
        }
        if (null != ctx.groupByClause()) {
            selectStatementBuilder.groupBy((GroupBySegment) visit(ctx.groupByClause()));
        }
        if (null != ctx.orderByClause()) {
            selectStatementBuilder.orderBy((OrderBySegment) visit(ctx.orderByClause()));
        }
        if (null != ctx.havingClause()) {
            selectStatementBuilder.having((HavingSegment) visit(ctx.havingClause()));
        }
        if (null != ctx.limitClause()) {
            selectStatementBuilder.limit((LimitSegment) visit(ctx.limitClause()));
        }
        return selectStatementBuilder.build();
    }
    
    private boolean isDistinct(final SelectSpecificationContext ctx) {
        return ((BooleanLiteralValue) visit(ctx.duplicateSpecification())).getValue();
    }
    
    @Override
    public ASTNode visitFirstSkipClause(final FirstSkipClauseContext ctx) {
        PaginationValueSegment rowCount = null == ctx.firstValue() ? null : (PaginationValueSegment) visit(ctx.firstValue());
        PaginationValueSegment offset = null == ctx.skipValue() ? null : (PaginationValueSegment) visit(ctx.skipValue());
        return new LimitSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(), offset, rowCount);
    }
    
    @Override
    public ASTNode visitLimitClause(final LimitClauseContext ctx) {
        if (null != ctx.rowsClause()) {
            return createRowsClauseLimit(ctx.rowsClause());
        }
        PaginationValueSegment offset = null;
        PaginationValueSegment rowCount = null;
        OffsetDefinitionContext offsetDefinition = ctx.offsetDefinition();
        if (null != offsetDefinition.offsetClause()) {
            offset = (PaginationValueSegment) visitLimitValue(offsetDefinition.offsetClause().limitOffset());
        }
        if (null != offsetDefinition.fetchClause()) {
            rowCount = (PaginationValueSegment) visitLimitValue(offsetDefinition.fetchClause().limitRowCount());
        }
        return new LimitSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(), offset, rowCount);
    }
    
    private LimitSegment createRowsClauseLimit(final RowsClauseContext ctx) {
        ExprContext startCtx = ctx.expr(0);
        ExpressionSegment startExpression = (ExpressionSegment) visit(startCtx);
        if (1 == ctx.expr().size()) {
            return new LimitSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(), null, createRowsClauseValue(startCtx, startExpression));
        }
        ExprContext endCtx = ctx.expr(1);
        ExpressionSegment endExpression = (ExpressionSegment) visit(endCtx);
        return new LimitSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(),
                createRowsClauseOffset(startCtx, startExpression), createRowsClauseRowCount(startCtx, startExpression, endCtx, endExpression));
    }
    
    private PaginationValueSegment createRowsClauseValue(final ExprContext ctx, final ExpressionSegment expression) {
        if (isNumberLiteral(expression)) {
            return new NumberLiteralLimitValueSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(), getNumberLiteralValue(expression));
        }
        if (expression instanceof ParameterMarkerExpressionSegment) {
            return new ParameterMarkerLimitValueSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(), ((ParameterMarkerExpressionSegment) expression).getParameterMarkerIndex());
        }
        return new ExpressionLimitValueSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(), expression);
    }
    
    private PaginationValueSegment createRowsClauseOffset(final ExprContext ctx, final ExpressionSegment expression) {
        if (isNumberLiteral(expression)) {
            return new NumberLiteralLimitValueSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(), Math.max(0L, getNumberLiteralValue(expression) - 1L));
        }
        ExpressionSegment offsetExpression = new BinaryOperationExpression(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(), expression,
                new LiteralExpressionSegment(ctx.getStop().getStopIndex(), ctx.getStop().getStopIndex(), 1L), "-", getOriginalText(ctx) + " - 1");
        return new ExpressionLimitValueSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(), offsetExpression);
    }
    
    private PaginationValueSegment createRowsClauseRowCount(final ExprContext startCtx, final ExpressionSegment startExpression, final ExprContext endCtx, final ExpressionSegment endExpression) {
        if (isNumberLiteral(startExpression) && isNumberLiteral(endExpression)) {
            return new NumberLiteralLimitValueSegment(startCtx.getStart().getStartIndex(), endCtx.getStop().getStopIndex(),
                    getNumberLiteralValue(endExpression) - getNumberLiteralValue(startExpression) + 1L);
        }
        String startText = getOriginalText(startCtx);
        String endText = getOriginalText(endCtx);
        ExpressionSegment difference = new BinaryOperationExpression(startCtx.getStart().getStartIndex(), endCtx.getStop().getStopIndex(), endExpression, startExpression,
                "-", endText + " - " + startText);
        ExpressionSegment rowCountExpression = new BinaryOperationExpression(startCtx.getStart().getStartIndex(), endCtx.getStop().getStopIndex(), difference,
                new LiteralExpressionSegment(endCtx.getStop().getStopIndex(), endCtx.getStop().getStopIndex(), 1L), "+", "(" + endText + " - " + startText + ") + 1");
        return new ExpressionLimitValueSegment(startCtx.getStart().getStartIndex(), endCtx.getStop().getStopIndex(), rowCountExpression);
    }
    
    private boolean isNumberLiteral(final ExpressionSegment expression) {
        return expression instanceof LiteralExpressionSegment && ((LiteralExpressionSegment) expression).getLiterals() instanceof Number;
    }
    
    private long getNumberLiteralValue(final ExpressionSegment expression) {
        return ((Number) ((LiteralExpressionSegment) expression).getLiterals()).longValue();
    }
    
    private ASTNode visitLimitValue(final ParserRuleContext ctx) {
        if (ctx.getChild(0) instanceof NumberLiteralsContext) {
            return new NumberLiteralLimitValueSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(), ((NumberLiteralValue) visit(ctx.getChild(0))).getValue().longValue());
        }
        if (ctx.getChild(0) instanceof ParameterMarkerContext) {
            ParameterMarkerSegment result =
                    new ParameterMarkerLimitValueSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(), ((ParameterMarkerValue) visit(ctx.getChild(0))).getValue());
            getParameterMarkerSegments().add(result);
            return result;
        }
        return null;
    }
    
    @Override
    public ASTNode visitFirstValue(final FirstValueContext ctx) {
        // TODO Add expression support for firstSkipClause
        if (null != ctx.numberLiterals()) {
            return new NumberLiteralLimitValueSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(), ((NumberLiteralValue) visit(ctx.numberLiterals())).getValue().longValue());
        }
        ParameterMarkerSegment result = new ParameterMarkerLimitValueSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(),
                ((ParameterMarkerValue) visit(ctx.parameterMarker())).getValue());
        getParameterMarkerSegments().add(result);
        return result;
    }
    
    @Override
    public ASTNode visitSkipValue(final SkipValueContext ctx) {
        // TODO Add expression support for firstSkipClause
        if (null != ctx.numberLiterals()) {
            return new NumberLiteralLimitValueSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(), ((NumberLiteralValue) visit(ctx.numberLiterals())).getValue().longValue());
        }
        ParameterMarkerSegment result = new ParameterMarkerLimitValueSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(),
                ((ParameterMarkerValue) visit(ctx.parameterMarker())).getValue());
        getParameterMarkerSegments().add(result);
        return result;
    }
    
    @Override
    public ASTNode visitHavingClause(final HavingClauseContext ctx) {
        return new HavingSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(), (ExpressionSegment) visit(ctx.expr()));
    }
    
    @Override
    public ASTNode visitDuplicateSpecification(final DuplicateSpecificationContext ctx) {
        return new BooleanLiteralValue(null != ctx.DISTINCT());
    }
    
    @Override
    public ASTNode visitProjections(final ProjectionsContext ctx) {
        ProjectionsSegment result = new ProjectionsSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex());
        if (null != ctx.unqualifiedShorthand()) {
            result.getProjections().add(new ShorthandProjectionSegment(ctx.unqualifiedShorthand().getStart().getStartIndex(), ctx.unqualifiedShorthand().getStop().getStopIndex()));
        }
        for (ProjectionContext each : ctx.projection()) {
            result.getProjections().add((ProjectionSegment) visit(each));
        }
        return result;
    }
    
    @Override
    public ASTNode visitProjection(final ProjectionContext ctx) {
        // FIXME :The stop index of project is the stop index of projection, instead of alias.
        if (null != ctx.qualifiedShorthand()) {
            QualifiedShorthandContext shorthand = ctx.qualifiedShorthand();
            ShorthandProjectionSegment result = new ShorthandProjectionSegment(shorthand.getStart().getStartIndex(), shorthand.getStop().getStopIndex());
            IdentifierValue identifier = new IdentifierValue(shorthand.identifier().getText());
            result.setOwner(new OwnerSegment(shorthand.identifier().getStart().getStartIndex(), shorthand.identifier().getStop().getStopIndex(), identifier));
            return result;
        }
        AliasSegment alias = null == ctx.alias() ? null : (AliasSegment) visit(ctx.alias());
        if (null != ctx.columnName()) {
            ColumnSegment column = (ColumnSegment) visit(ctx.columnName());
            ColumnProjectionSegment result = new ColumnProjectionSegment(column);
            result.setAlias(alias);
            return result;
        }
        return createProjection(ctx, alias);
    }
    
    private ASTNode createProjection(final ProjectionContext ctx, final AliasSegment alias) {
        ASTNode projection = visit(ctx.expr());
        if (projection instanceof AggregationProjectionSegment) {
            ((AggregationProjectionSegment) projection).setAlias(alias);
            return projection;
        }
        if (projection instanceof FunctionSegment || projection instanceof CommonExpressionSegment) {
            ExpressionSegment segment = (ExpressionSegment) projection;
            ExpressionProjectionSegment result = new ExpressionProjectionSegment(segment.getStartIndex(), segment.getStopIndex(), segment.getText(), segment);
            result.setAlias(alias);
            return result;
        }
        // FIXME :For DISTINCT()
        if (projection instanceof ColumnSegment) {
            ExpressionProjectionSegment result = new ExpressionProjectionSegment(ctx.start.getStartIndex(), ctx.stop.getStopIndex(), getOriginalText(ctx), (ColumnSegment) projection);
            result.setAlias(alias);
            return result;
        }
        if (projection instanceof SubqueryExpressionSegment) {
            SubqueryExpressionSegment subqueryExpressionSegment = (SubqueryExpressionSegment) projection;
            String text = ctx.start.getInputStream().getText(new Interval(subqueryExpressionSegment.getStartIndex(), subqueryExpressionSegment.getStopIndex()));
            SubqueryProjectionSegment result = new SubqueryProjectionSegment(subqueryExpressionSegment.getSubquery(), text);
            result.setAlias(alias);
            return result;
        }
        if (projection instanceof BinaryOperationExpression) {
            BinaryOperationExpression binaryExpression = (BinaryOperationExpression) projection;
            int startIndex = binaryExpression.getStartIndex();
            int stopIndex = null == alias ? binaryExpression.getStopIndex() : alias.getStopIndex();
            ExpressionProjectionSegment result = new ExpressionProjectionSegment(startIndex, stopIndex, binaryExpression.getText(), binaryExpression);
            result.setAlias(alias);
            return result;
        }
        if (projection instanceof ParameterMarkerExpressionSegment) {
            ((ParameterMarkerExpressionSegment) projection).setAlias(alias);
            return projection;
        }
        ExpressionSegment column = (ExpressionSegment) projection;
        ExpressionProjectionSegment result = null == alias
                ? new ExpressionProjectionSegment(column.getStartIndex(), column.getStopIndex(), String.valueOf(column.getText()), column)
                : new ExpressionProjectionSegment(column.getStartIndex(), ctx.alias().stop.getStopIndex(), String.valueOf(column.getText()), column);
        result.setAlias(alias);
        return result;
    }
    
    @Override
    public ASTNode visitAlias(final AliasContext ctx) {
        return new AliasSegment(ctx.start.getStartIndex(), ctx.stop.getStopIndex(), new IdentifierValue(ctx.getText()));
    }
    
    @Override
    public ASTNode visitFromClause(final FromClauseContext ctx) {
        return visit(ctx.tableReferences());
    }
    
    @Override
    public ASTNode visitTableReferences(final TableReferencesContext ctx) {
        TableSegment result = (TableSegment) visit(ctx.escapedTableReference(0));
        for (int i = 1; i < ctx.escapedTableReference().size(); i++) {
            result = generateJoinTableSourceFromEscapedTableReference(ctx.escapedTableReference(i), result);
        }
        return result;
    }
    
    private JoinTableSegment generateJoinTableSourceFromEscapedTableReference(final EscapedTableReferenceContext ctx, final TableSegment tableSegment) {
        JoinTableSegment result = new JoinTableSegment();
        result.setStartIndex(tableSegment.getStartIndex());
        result.setStopIndex(ctx.stop.getStopIndex());
        result.setLeft(tableSegment);
        result.setRight((TableSegment) visit(ctx));
        result.setJoinType(JoinType.COMMA.name());
        return result;
    }
    
    @Override
    public ASTNode visitEscapedTableReference(final EscapedTableReferenceContext ctx) {
        return visit(ctx.tableReference());
    }
    
    @Override
    public ASTNode visitTableReference(final TableReferenceContext ctx) {
        TableSegment result = (TableSegment) visit(ctx.tableFactor());
        for (JoinedTableContext each : ctx.joinedTable()) {
            result = visitJoinedTable(each, result);
        }
        return result;
    }
    
    private JoinTableSegment visitJoinedTable(final JoinedTableContext ctx, final TableSegment tableSegment) {
        JoinTableSegment result = new JoinTableSegment();
        result.setLeft(tableSegment);
        result.setStartIndex(tableSegment.getStartIndex());
        result.setStopIndex(ctx.stop.getStopIndex());
        result.setRight((TableSegment) visit(ctx.tableFactor()));
        result.setJoinType(getJoinType(ctx));
        result.setNatural(null != ctx.NATURAL());
        if (null != ctx.joinSpecification()) {
            visitJoinSpecification(ctx.joinSpecification(), result);
        }
        return result;
    }
    
    private String getJoinType(final JoinedTableContext ctx) {
        if (null != ctx.LEFT()) {
            return JoinType.LEFT.name();
        }
        if (null != ctx.RIGHT()) {
            return JoinType.RIGHT.name();
        }
        if (null != ctx.FULL()) {
            return JoinType.FULL.name();
        }
        return null == ctx.CROSS() ? JoinType.INNER.name() : JoinType.CROSS.name();
    }
    
    private void visitJoinSpecification(final JoinSpecificationContext ctx, final JoinTableSegment joinTableSource) {
        if (null != ctx.expr()) {
            joinTableSource.setCondition((ExpressionSegment) visit(ctx.expr()));
        }
        if (null != ctx.USING()) {
            joinTableSource.setUsing(ctx.columnNames().columnName().stream().map(each -> (ColumnSegment) visit(each)).collect(Collectors.toList()));
        }
    }
    
    @Override
    public ASTNode visitTableFactor(final TableFactorContext ctx) {
        if (null != ctx.subquery()) {
            SelectStatement subquery = (SelectStatement) visit(ctx.subquery());
            SubquerySegment subquerySegment = new SubquerySegment(ctx.subquery().start.getStartIndex(), ctx.subquery().stop.getStopIndex(), subquery, getOriginalText(ctx.subquery()));
            SubqueryTableSegment result = new SubqueryTableSegment(ctx.start.getStartIndex(), ctx.stop.getStopIndex(), subquerySegment);
            if (null != ctx.alias()) {
                result.setAlias((AliasSegment) visit(ctx.alias()));
            }
            return result;
        }
        if (null != ctx.tableName()) {
            SimpleTableSegment result = (SimpleTableSegment) visit(ctx.tableName());
            if (null != ctx.alias()) {
                result.setAlias((AliasSegment) visit(ctx.alias()));
            }
            return result;
        }
        if (null != ctx.expr()) {
            ExpressionSegment exprSegment = (ExpressionSegment) visit(ctx.expr());
            FunctionTableSegment result = new FunctionTableSegment(exprSegment.getStartIndex(), exprSegment.getStopIndex(), exprSegment);
            if (null != ctx.alias()) {
                result.setAlias((AliasSegment) visit(ctx.alias()));
            }
            return result;
        }
        return visit(ctx.tableReferences());
    }
    
    @Override
    public ASTNode visitWhereClause(final WhereClauseContext ctx) {
        return new WhereSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(), (ExpressionSegment) visit(ctx.expr()));
    }
    
    @Override
    public ASTNode visitGroupByClause(final GroupByClauseContext ctx) {
        Collection<OrderByItemSegment> items = new LinkedList<>();
        for (OrderByItemContext each : ctx.orderByItem()) {
            items.add((OrderByItemSegment) visit(each));
        }
        return new GroupBySegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(), items);
    }
    
    @Override
    public ASTNode visitSubquery(final SubqueryContext ctx) {
        WithSegment withSegment = null == ctx.withClause() ? null : (WithSegment) visit(ctx.withClause());
        SelectStatement result = (SelectStatement) visit(ctx.combineClause());
        if (null != withSegment) {
            result = createSelectStatementBuilder(result).with(withSegment).build();
        }
        return result;
    }
    
    @Override
    public ASTNode visitMerge(final MergeContext ctx) {
        // TODO add mergeWhenNotMatched, mergeWhenMatched and RETURNING part
        return MergeStatement.builder().databaseType(getDatabaseType()).target((TableSegment) visit(ctx.intoClause())).source((TableSegment) visit(ctx.usingClause())).build();
    }
    
    private SelectStatement.SelectStatementBuilder createSelectStatementBuilder(final SelectStatement selectStatement) {
        return SelectStatement.builder().databaseType(selectStatement.getDatabaseType()).projections(selectStatement.getProjections())
                .from(selectStatement.getFrom().orElse(null)).where(selectStatement.getWhere().orElse(null))
                .hierarchicalQuery(selectStatement.getHierarchicalQuery().orElse(null)).groupBy(selectStatement.getGroupBy().orElse(null))
                .having(selectStatement.getHaving().orElse(null)).orderBy(selectStatement.getOrderBy().orElse(null))
                .combine(selectStatement.getCombine().orElse(null)).with(selectStatement.getWith().orElse(null))
                .subqueryType(selectStatement.getSubqueryType().orElse(null)).limit(selectStatement.getLimit().orElse(null))
                .lock(selectStatement.getLock().orElse(null)).window(selectStatement.getWindow().orElse(null))
                .into(selectStatement.getInto().orElse(null)).model(selectStatement.getModel().orElse(null))
                .outfile(selectStatement.getOutfile().orElse(null)).withTableHint(selectStatement.getWithTableHint().orElse(null));
    }
}
