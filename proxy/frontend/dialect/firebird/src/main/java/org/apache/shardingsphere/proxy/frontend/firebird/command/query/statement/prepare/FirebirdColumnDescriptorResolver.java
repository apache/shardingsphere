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

import com.google.common.base.Suppliers;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.database.connector.core.metadata.database.enums.QuoteCharacter;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.exception.kernel.metadata.ColumnNotFoundException;
import org.apache.shardingsphere.infra.exception.kernel.metadata.TableNotFoundException;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereColumn;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.apache.shardingsphere.sql.parser.statement.core.enums.AggregationType;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.ReturningSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.BetweenExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.BinaryOperationExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.CaseWhenExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExistsSubqueryExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.FunctionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.InExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.NotExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.complex.CommonTableExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.LiteralExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.ParameterMarkerExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.subquery.SubqueryExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.AggregationProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ColumnProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ExpressionProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionsSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ShorthandProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.SubqueryProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.AliasAvailable;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.DataTypeLengthSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.DataTypeSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.JoinTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SubqueryTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.TableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.jspecify.annotations.Nullable;

import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Column descriptor resolver for Firebird.
 */
@HighFrequencyInvocation
@RequiredArgsConstructor
final class FirebirdColumnDescriptorResolver {
    
    private static final String LITERAL_COLUMN_NAME = "CONSTANT";
    
    private static final Pattern TEXT_BLOB_TYPE_PATTERN = Pattern.compile("(SUB_TYPE\\s+|,\\s*)(TEXT|1)\\b");
    
    private final Function<String, ShardingSphereTable> tableFinder;
    
    private final BiFunction<ShardingSphereTable, ShardingSphereColumn, FirebirdColumnDescriptor> columnDescriber;
    
    private final Map<SelectStatement, List<QueryColumn>> queryColumns = new IdentityHashMap<>();
    
    private final Collection<CommonTableExpressionSegment> recursiveCommonTableExpressions = Collections.newSetFromMap(new IdentityHashMap<>());
    
    Collection<FirebirdColumnDescriptor> resolveSelect(final SelectStatement select) {
        return getDescriptors(getQueryColumns(Collections.emptyList(), select, null, null));
    }
    
    private Collection<FirebirdColumnDescriptor> getDescriptors(final Collection<QueryColumn> columns) {
        Collection<FirebirdColumnDescriptor> result = new ArrayList<>(columns.size());
        for (QueryColumn each : columns) {
            result.add(each.getDescriptor().get());
        }
        return result;
    }
    
    private List<QueryColumn> getQueryColumns(final List<CommonTableExpressionSegment> commonTableExpressions, final SelectStatement select, @Nullable final QueryScope outerScope,
                                              @Nullable final CommonTableExpressionSegment recursiveCommonTableExpression) {
        List<QueryColumn> result = queryColumns.get(select);
        if (null == result) {
            List<List<QueryColumn>> operands = new ArrayList<>();
            addOperandColumns(commonTableExpressions, select, outerScope, recursiveCommonTableExpression, operands);
            result = mergeOperandColumns(operands);
            queryColumns.put(select, result);
        }
        return result;
    }
    
    private void addOperandColumns(final List<CommonTableExpressionSegment> commonTableExpressions, final SelectStatement select, @Nullable final QueryScope outerScope,
                                   @Nullable final CommonTableExpressionSegment recursiveCommonTableExpression, final Collection<List<QueryColumn>> operands) {
        List<CommonTableExpressionSegment> scopedCommonTableExpressions = getCommonTableExpressions(commonTableExpressions, select);
        if (select.getCombine().isPresent()) {
            addOperandColumns(scopedCommonTableExpressions, select.getCombine().get().getLeft().getSelect(), outerScope, recursiveCommonTableExpression, operands);
            addOperandColumns(scopedCommonTableExpressions, select.getCombine().get().getRight().getSelect(), outerScope, recursiveCommonTableExpression, operands);
        } else if (null == recursiveCommonTableExpression || !isReferencedBy(recursiveCommonTableExpression, select.getFrom().orElse(null))) {
            operands.add(createQueryColumns(new QueryScope(scopedCommonTableExpressions, select.getFrom().orElse(null), outerScope), select.getProjections()));
        }
    }
    
    private List<CommonTableExpressionSegment> getCommonTableExpressions(final List<CommonTableExpressionSegment> outerCommonTableExpressions, final SelectStatement select) {
        if (!select.getWith().isPresent()) {
            return outerCommonTableExpressions;
        }
        Collection<CommonTableExpressionSegment> localCommonTableExpressions = select.getWith().get().getCommonTableExpressions();
        if (select.getWith().get().isRecursive()) {
            recursiveCommonTableExpressions.addAll(localCommonTableExpressions);
        }
        List<CommonTableExpressionSegment> result = new ArrayList<>(outerCommonTableExpressions.size() + localCommonTableExpressions.size());
        result.addAll(outerCommonTableExpressions);
        result.addAll(localCommonTableExpressions);
        return result;
    }
    
    private boolean isReferencedBy(final CommonTableExpressionSegment commonTableExpression, @Nullable final TableSegment table) {
        if (table instanceof JoinTableSegment) {
            return isReferencedBy(commonTableExpression, ((JoinTableSegment) table).getLeft()) || isReferencedBy(commonTableExpression, ((JoinTableSegment) table).getRight());
        }
        return table instanceof SimpleTableSegment && findCommonTableExpressionIndex(Collections.singletonList(commonTableExpression), (SimpleTableSegment) table) >= 0;
    }
    
    private int findCommonTableExpressionIndex(final List<CommonTableExpressionSegment> commonTableExpressions, final SimpleTableSegment table) {
        if (table.getOwner().isPresent()) {
            return -1;
        }
        String tableNameKey = getIdentifierKey(table.getTableName().getIdentifier());
        for (int i = commonTableExpressions.size() - 1; i >= 0; i--) {
            if (commonTableExpressions.get(i).getAlias().filter(alias -> tableNameKey.equals(getIdentifierKey(alias))).isPresent()) {
                return i;
            }
        }
        return -1;
    }
    
    private static String getIdentifierKey(final IdentifierValue identifier) {
        return QuoteCharacter.NONE == identifier.getQuoteCharacter() ? identifier.getValue().toUpperCase(Locale.ENGLISH) : identifier.getValue();
    }
    
    private List<QueryColumn> createQueryColumns(final QueryScope scope, final ProjectionsSegment projections) {
        List<QueryColumn> result = new ArrayList<>(projections.getProjections().size());
        for (ProjectionSegment each : projections.getProjections()) {
            if (each instanceof ShorthandProjectionSegment) {
                result.addAll(getShorthandColumns(scope, (ShorthandProjectionSegment) each));
            } else {
                result.add(createQueryColumn(scope, each));
            }
        }
        return result;
    }
    
    private List<QueryColumn> getShorthandColumns(final QueryScope scope, final ShorthandProjectionSegment shorthandProjection) {
        TableSources tableSources = getTableSources(scope);
        if (!shorthandProjection.getOwner().isPresent()) {
            return tableSources.getColumns().getColumns();
        }
        IdentifierValue owner = shorthandProjection.getOwner().get().getIdentifier();
        return tableSources.getTables().find(owner).orElseThrow(() -> new TableNotFoundException(owner.getValue())).getColumns();
    }
    
    private TableSources getTableSources(final QueryScope scope) {
        if (null == scope.tableSources) {
            IdentifierIndex<QueryColumns> tables = new IdentifierIndex<>();
            QueryColumns columns = null == scope.from ? new QueryColumns(Collections.emptyList()) : addTableSource(scope, scope.from, tables);
            scope.tableSources = new TableSources(tables, columns);
        }
        return scope.tableSources;
    }
    
    private QueryColumns addTableSource(final QueryScope scope, final TableSegment table, final IdentifierIndex<QueryColumns> tables) {
        if (table instanceof JoinTableSegment) {
            QueryColumns leftColumns = addTableSource(scope, ((JoinTableSegment) table).getLeft(), tables);
            QueryColumns rightColumns = addTableSource(scope, ((JoinTableSegment) table).getRight(), tables);
            return new QueryColumns(joinColumns((JoinTableSegment) table, leftColumns, rightColumns));
        }
        QueryColumns result = new QueryColumns(getTableColumns(scope, table));
        Optional<IdentifierValue> tableName = table instanceof SimpleTableSegment ? Optional.of(getTableAliasOrName((SimpleTableSegment) table)) : table.getAlias();
        tableName.ifPresent(optional -> tables.put(optional, result));
        return result;
    }
    
    private List<QueryColumn> joinColumns(final JoinTableSegment joinTable, final QueryColumns leftColumns, final QueryColumns rightColumns) {
        Map<QueryColumn, QueryColumn> joinedColumns = joinTable.isNatural() ? getNaturalJoinedColumns(leftColumns, rightColumns) : getUsingJoinedColumns(joinTable, leftColumns, rightColumns);
        List<QueryColumn> result = new ArrayList<>(leftColumns.getColumns().size() + rightColumns.getColumns().size());
        for (QueryColumn each : leftColumns.getColumns()) {
            result.add(joinedColumns.containsKey(each) ? createSourceColumn(mergeColumns(Arrays.asList(each, joinedColumns.get(each))), null) : each);
        }
        Collection<QueryColumn> joinedRightColumns = new HashSet<>(joinedColumns.values());
        for (QueryColumn each : rightColumns.getColumns()) {
            if (!joinedRightColumns.contains(each)) {
                result.add(each);
            }
        }
        return result;
    }
    
    private Map<QueryColumn, QueryColumn> getNaturalJoinedColumns(final QueryColumns leftColumns, final QueryColumns rightColumns) {
        Map<QueryColumn, QueryColumn> result = new HashMap<>();
        for (QueryColumn each : leftColumns.getColumns()) {
            if (null != each.getLabel()) {
                rightColumns.findExactly(each.getLabel()).ifPresent(optional -> result.put(each, optional));
            }
        }
        return result;
    }
    
    private Map<QueryColumn, QueryColumn> getUsingJoinedColumns(final JoinTableSegment joinTable, final QueryColumns leftColumns, final QueryColumns rightColumns) {
        Map<QueryColumn, QueryColumn> result = new HashMap<>(joinTable.getUsing().size(), 1F);
        for (ColumnSegment each : joinTable.getUsing()) {
            Optional<QueryColumn> leftColumn = leftColumns.find(each.getIdentifier());
            Optional<QueryColumn> rightColumn = rightColumns.find(each.getIdentifier());
            if (leftColumn.isPresent() && rightColumn.isPresent()) {
                result.put(leftColumn.get(), rightColumn.get());
            }
        }
        return result;
    }
    
    private QueryColumn createSourceColumn(final QueryColumn column, @Nullable final IdentifierValue declaredLabel) {
        return null == declaredLabel
                ? new QueryColumn(column.getLabel(), Suppliers.memoize(() -> column.getDescriptor().get().withMetaDataLabel()))
                : new QueryColumn(declaredLabel, Suppliers.memoize(() -> column.getDescriptor().get().withLabel(declaredLabel).withMetaDataLabel()));
    }
    
    private QueryColumn mergeColumns(final List<QueryColumn> columns) {
        return new QueryColumn(columns.get(0).getLabel(), Suppliers.memoize(() -> mergeDescriptors(getDescriptors(columns))));
    }
    
    private FirebirdColumnDescriptor mergeDescriptors(final Collection<FirebirdColumnDescriptor> descriptors) {
        Iterator<FirebirdColumnDescriptor> iterator = descriptors.iterator();
        FirebirdColumnDescriptor result = iterator.next();
        while (iterator.hasNext()) {
            result = result.merge(iterator.next());
        }
        return result;
    }
    
    private List<QueryColumn> getTableColumns(final QueryScope scope, final TableSegment table) {
        if (table instanceof SubqueryTableSegment) {
            SubqueryTableSegment subqueryTable = (SubqueryTableSegment) table;
            return createSourceColumns(getQueryColumns(scope.commonTableExpressions, subqueryTable.getSubquery().getSelect(), scope, null), subqueryTable.getColumns());
        }
        if (!(table instanceof SimpleTableSegment)) {
            return Collections.emptyList();
        }
        int commonTableExpressionIndex = findCommonTableExpressionIndex(scope.commonTableExpressions, (SimpleTableSegment) table);
        if (commonTableExpressionIndex < 0) {
            return createPhysicalColumns((SimpleTableSegment) table);
        }
        CommonTableExpressionSegment commonTableExpression = scope.commonTableExpressions.get(commonTableExpressionIndex);
        List<QueryColumn> columns = getQueryColumns(scope.commonTableExpressions.subList(0, commonTableExpressionIndex), commonTableExpression.getSubquery().getSelect(), null,
                recursiveCommonTableExpressions.contains(commonTableExpression) ? commonTableExpression : null);
        return createSourceColumns(columns, commonTableExpression.getColumns());
    }
    
    private List<QueryColumn> createSourceColumns(final List<QueryColumn> columns, final Collection<ColumnSegment> declaredColumns) {
        Iterator<ColumnSegment> iterator = declaredColumns.iterator();
        List<QueryColumn> result = new ArrayList<>(columns.size());
        for (QueryColumn each : columns) {
            result.add(createSourceColumn(each, iterator.hasNext() ? iterator.next().getIdentifier() : null));
        }
        return result;
    }
    
    private List<QueryColumn> createPhysicalColumns(final SimpleTableSegment tableSegment) {
        ShardingSphereTable table = tableFinder.apply(tableSegment.getTableName().getIdentifier().getValue());
        IdentifierValue tableAlias = getTableAliasOrName(tableSegment);
        List<QueryColumn> result = new ArrayList<>(table.getAllColumns().size());
        for (ShardingSphereColumn each : table.getAllColumns()) {
            IdentifierValue label = new IdentifierValue(each.getName(), QuoteCharacter.QUOTE);
            result.add(new QueryColumn(label, Suppliers.memoize(() -> columnDescriber.apply(table, each).withTableAlias(tableAlias).withLabel(label))));
        }
        return result;
    }
    
    private IdentifierValue getTableAliasOrName(final SimpleTableSegment table) {
        return table.getAlias().orElseGet(() -> table.getTableName().getIdentifier());
    }
    
    private QueryColumn createQueryColumn(final QueryScope scope, final ProjectionSegment projection) {
        IdentifierValue alias = projection instanceof AliasAvailable ? ((AliasAvailable) projection).getAlias().orElse(null) : null;
        ExpressionSegment expression = getExpression(projection);
        if (expression instanceof ColumnSegment) {
            ColumnSegment column = (ColumnSegment) expression;
            return new QueryColumn(null == alias ? column.getIdentifier() : alias, Suppliers.memoize(() -> describeColumnProjection(scope, column, alias)));
        }
        return new QueryColumn(alias, Suppliers.memoize(() -> describeExpressionProjection(scope, expression, alias)));
    }
    
    @Nullable
    private ExpressionSegment getExpression(final ProjectionSegment projection) {
        if (projection instanceof ColumnProjectionSegment) {
            return ((ColumnProjectionSegment) projection).getColumn();
        }
        if (projection instanceof ExpressionProjectionSegment) {
            return ((ExpressionProjectionSegment) projection).getExpr();
        }
        if (projection instanceof SubqueryProjectionSegment) {
            return new SubqueryExpressionSegment(((SubqueryProjectionSegment) projection).getSubquery());
        }
        return projection instanceof ExpressionSegment ? (ExpressionSegment) projection : null;
    }
    
    private FirebirdColumnDescriptor describeColumnProjection(final QueryScope scope, final ColumnSegment column, @Nullable final IdentifierValue alias) {
        FirebirdColumnDescriptor result = findColumn(scope, column).orElseThrow(() -> new ColumnNotFoundException(column.getExpression(), "projection")).getDescriptor().get();
        if (null != alias) {
            return result.withLabel(alias);
        }
        return QuoteCharacter.NONE == column.getIdentifier().getQuoteCharacter() ? result : result.withLabel(column.getIdentifier());
    }
    
    private Optional<QueryColumn> findColumn(final QueryScope scope, final ColumnSegment column) {
        TableSources tableSources = getTableSources(scope);
        Optional<QueryColumn> result = column.getOwner().isPresent()
                ? tableSources.getTables().find(column.getOwner().get().getIdentifier()).flatMap(tableColumns -> tableColumns.find(column.getIdentifier()))
                : tableSources.getColumns().find(column.getIdentifier());
        return result.isPresent() || null == scope.outerScope ? result : findColumn(scope.outerScope, column);
    }
    
    private FirebirdColumnDescriptor describeExpressionProjection(final QueryScope scope, @Nullable final ExpressionSegment expression, @Nullable final IdentifierValue alias) {
        FirebirdColumnDescriptor result = describeExpression(scope, expression);
        return null == alias ? result : result.withLabel(alias);
    }
    
    private FirebirdColumnDescriptor describeExpression(final QueryScope scope, @Nullable final ExpressionSegment expression) {
        if (expression instanceof ColumnSegment) {
            return findColumn(scope, (ColumnSegment) expression).map(optional -> optional.getDescriptor().get())
                    .orElseGet(() -> new FirebirdColumnDescriptor(((ColumnSegment) expression).getIdentifier().getValue(), Types.INTEGER));
        }
        if (expression instanceof LiteralExpressionSegment) {
            return describeLiteral(((LiteralExpressionSegment) expression).getLiterals());
        }
        if (expression instanceof FunctionSegment) {
            return describeFunction(scope, (FunctionSegment) expression);
        }
        if (expression instanceof AggregationProjectionSegment) {
            return describeAggregation(scope, (AggregationProjectionSegment) expression);
        }
        if (expression instanceof BinaryOperationExpression) {
            return describeBinaryOperation(scope, (BinaryOperationExpression) expression);
        }
        if (expression instanceof CaseWhenExpression) {
            return describeCase(scope, (CaseWhenExpression) expression);
        }
        if (expression instanceof SubqueryExpressionSegment) {
            SelectStatement subquerySelect = ((SubqueryExpressionSegment) expression).getSubquery().getSelect();
            return getQueryColumns(scope.commonTableExpressions, subquerySelect, scope, null).get(0).getDescriptor().get();
        }
        String text = null == expression ? "" : expression.getText();
        if (expression instanceof ParameterMarkerExpressionSegment) {
            return new FirebirdColumnDescriptor(text, Types.NULL);
        }
        return new FirebirdColumnDescriptor(text, isPredicate(expression) ? Types.BOOLEAN : Types.INTEGER);
    }
    
    private FirebirdColumnDescriptor describeLiteral(@Nullable final Object value) {
        if (value instanceof String) {
            String text = ((String) value).replace("''", "'");
            return new FirebirdColumnDescriptor(LITERAL_COLUMN_NAME, Types.VARCHAR, text.codePointCount(0, text.length()));
        }
        return new FirebirdColumnDescriptor(LITERAL_COLUMN_NAME, getLiteralType(value));
    }
    
    private int getLiteralType(@Nullable final Object value) {
        if (value instanceof Integer) {
            return Types.INTEGER;
        }
        if (value instanceof Long) {
            return Types.BIGINT;
        }
        if (value instanceof Boolean) {
            return Types.BOOLEAN;
        }
        return value instanceof Number ? Types.NUMERIC : Types.NULL;
    }
    
    private FirebirdColumnDescriptor describeFunction(final QueryScope scope, final FunctionSegment function) {
        String functionName = function.getFunctionName();
        List<ExpressionSegment> parameters = new ArrayList<>(function.getParameters());
        if (!parameters.isEmpty()) {
            switch (functionName.toLowerCase(Locale.ENGLISH)) {
                case "cast":
                    return describeCast(functionName, parameters.get(parameters.size() - 1));
                case "coalesce":
                    return describeCommonType(scope, functionName, parameters);
                case "iif":
                    return describeCommonType(scope, functionName, parameters.subList(1, parameters.size()));
                case "nullif":
                    return describeExpression(scope, parameters.get(0)).withName(functionName);
                case "lower":
                case "upper":
                    return describeExpression(scope, parameters.get(0)).toText(functionName);
                default:
                    break;
            }
        }
        return new FirebirdColumnDescriptor(functionName, getFunctionType(functionName));
    }
    
    private FirebirdColumnDescriptor describeCast(final String functionName, final ExpressionSegment targetType) {
        if (!(targetType instanceof DataTypeSegment)) {
            return new FirebirdColumnDescriptor(functionName, Types.INTEGER);
        }
        String dataTypeName = ((DataTypeSegment) targetType).getDataTypeName().toUpperCase(Locale.ENGLISH);
        int dataType = getCastType(dataTypeName);
        if (Types.BLOB == dataType) {
            return new FirebirdColumnDescriptor(null, null, functionName, null, dataType, FirebirdColumnDescriptor.getTextLength(dataType), getCastBlobSubtype(dataTypeName));
        }
        Optional<Integer> declaredLength = ((DataTypeSegment) targetType).getDataTypeLength().map(DataTypeLengthSegment::getPrecision);
        switch (dataType) {
            case Types.CHAR:
            case Types.BINARY:
                return new FirebirdColumnDescriptor(functionName, dataType, declaredLength.orElse(1));
            case Types.VARCHAR:
            case Types.VARBINARY:
                return new FirebirdColumnDescriptor(functionName, dataType, declaredLength.orElseGet(() -> FirebirdColumnDescriptor.getTextLength(dataType)));
            default:
                return new FirebirdColumnDescriptor(functionName, dataType);
        }
    }
    
    private int getCastType(final String dataTypeName) {
        if (dataTypeName.startsWith("BLOB")) {
            return Types.BLOB;
        }
        switch (dataTypeName) {
            case "SMALLINT":
                return Types.SMALLINT;
            case "BIGINT":
                return Types.BIGINT;
            case "NUMERIC":
            case "DECIMAL":
            case "DEC":
            case "INT128":
            case "DECFLOAT":
                return Types.NUMERIC;
            case "FLOAT":
            case "REAL":
                return Types.FLOAT;
            case "DOUBLE PRECISION":
                return Types.DOUBLE;
            case "BOOLEAN":
                return Types.BOOLEAN;
            case "DATE":
                return Types.DATE;
            case "TIME":
                return Types.TIME;
            case "TIME WITH TIME ZONE":
                return Types.TIME_WITH_TIMEZONE;
            case "TIMESTAMP":
                return Types.TIMESTAMP;
            case "TIMESTAMP WITH TIME ZONE":
                return Types.TIMESTAMP_WITH_TIMEZONE;
            case "CHAR":
            case "CHARACTER":
            case "NCHAR":
            case "NATIONAL CHAR":
            case "NATIONAL CHARACTER":
                return Types.CHAR;
            case "VARCHAR":
            case "CHAR VARYING":
            case "CHARACTER VARYING":
            case "NATIONAL CHAR VARYING":
            case "NATIONAL CHARACTER VARYING":
                return Types.VARCHAR;
            case "BINARY":
                return Types.BINARY;
            case "VARBINARY":
                return Types.VARBINARY;
            default:
                return Types.INTEGER;
        }
    }
    
    private int getCastBlobSubtype(final String dataTypeName) {
        return TEXT_BLOB_TYPE_PATTERN.matcher(dataTypeName).find() ? FirebirdColumnDescriptor.TEXT_BLOB_SUBTYPE : FirebirdColumnDescriptor.BINARY_BLOB_SUBTYPE;
    }
    
    private FirebirdColumnDescriptor describeCommonType(final QueryScope scope, final String name, final Collection<ExpressionSegment> expressions) {
        Collection<FirebirdColumnDescriptor> descriptors = new ArrayList<>(expressions.size());
        for (ExpressionSegment each : expressions) {
            descriptors.add(describeExpression(scope, each));
        }
        return mergeDescriptors(descriptors).withName(name);
    }
    
    private int getFunctionType(final String functionName) {
        switch (functionName.toLowerCase(Locale.ENGLISH)) {
            case "substring":
            case "current_role":
            case "current_user":
                return Types.VARCHAR;
            case "gen_id":
            case "count":
            case "current_connection":
            case "current_transaction":
                return Types.BIGINT;
            case "current_timestamp":
                return Types.TIMESTAMP;
            default:
                return Types.INTEGER;
        }
    }
    
    private FirebirdColumnDescriptor describeAggregation(final QueryScope scope, final AggregationProjectionSegment aggregation) {
        String functionName = aggregation.getType().name();
        if (AggregationType.COUNT == aggregation.getType() || aggregation.getParameters().isEmpty()) {
            return new FirebirdColumnDescriptor(functionName, getFunctionType(functionName));
        }
        FirebirdColumnDescriptor input = describeExpression(scope, aggregation.getParameters().iterator().next());
        return AggregationType.MAX == aggregation.getType() || AggregationType.MIN == aggregation.getType()
                ? input.withName(functionName)
                : new FirebirdColumnDescriptor(functionName, getNumericAggregationType(aggregation.getType(), input.getDataType()));
    }
    
    private int getNumericAggregationType(final AggregationType aggregationType, final int inputType) {
        switch (inputType) {
            case Types.TINYINT:
            case Types.SMALLINT:
            case Types.INTEGER:
                return Types.BIGINT;
            case Types.BIGINT:
                return AggregationType.AVG == aggregationType ? Types.BIGINT : Types.NUMERIC;
            case Types.NUMERIC:
            case Types.DECIMAL:
                return Types.NUMERIC;
            default:
                return Types.DOUBLE;
        }
    }
    
    private FirebirdColumnDescriptor describeBinaryOperation(final QueryScope scope, final BinaryOperationExpression operation) {
        if ("||".equals(operation.getOperator())) {
            return describeExpression(scope, operation.getLeft()).concatenate(describeExpression(scope, operation.getRight()), "CONCATENATION");
        }
        return new FirebirdColumnDescriptor(operation.getOperator(), isArithmeticOperator(operation.getOperator()) ? Types.INTEGER : Types.BOOLEAN);
    }
    
    private boolean isArithmeticOperator(final String operator) {
        switch (operator) {
            case "+":
            case "-":
            case "*":
            case "/":
            case "%":
            case "^":
            case "|":
            case "&":
            case "<<":
            case ">>":
                return true;
            default:
                return false;
        }
    }
    
    private FirebirdColumnDescriptor describeCase(final QueryScope scope, final CaseWhenExpression caseWhen) {
        Collection<ExpressionSegment> results = new ArrayList<>(caseWhen.getThenExprs().size() + 1);
        results.addAll(caseWhen.getThenExprs());
        if (null != caseWhen.getElseExpr()) {
            results.add(caseWhen.getElseExpr());
        }
        return describeCommonType(scope, "CASE", results);
    }
    
    private boolean isPredicate(@Nullable final ExpressionSegment expression) {
        return expression instanceof InExpression || expression instanceof BetweenExpression || expression instanceof NotExpression || expression instanceof ExistsSubqueryExpression;
    }
    
    private List<QueryColumn> mergeOperandColumns(final List<List<QueryColumn>> operands) {
        if (operands.isEmpty()) {
            return Collections.emptyList();
        }
        if (1 == operands.size()) {
            return operands.get(0);
        }
        List<QueryColumn> result = new ArrayList<>(operands.get(0).size());
        for (int i = 0; i < operands.get(0).size(); i++) {
            result.add(mergeColumns(getColumns(operands, i)));
        }
        return result;
    }
    
    private List<QueryColumn> getColumns(final Collection<List<QueryColumn>> operands, final int columnIndex) {
        List<QueryColumn> result = new ArrayList<>(operands.size());
        for (List<QueryColumn> each : operands) {
            if (columnIndex < each.size()) {
                result.add(each.get(columnIndex));
            }
        }
        return result;
    }
    
    Collection<FirebirdColumnDescriptor> resolveReturning(final TableSegment table, final ReturningSegment returning) {
        QueryScope scope = new QueryScope(Collections.emptyList(), table, null);
        TableSources tableSources = getTableSources(scope);
        tableSources.getTables().put(new IdentifierValue("OLD"), tableSources.getColumns());
        tableSources.getTables().put(new IdentifierValue("NEW"), tableSources.getColumns());
        return getDescriptors(createQueryColumns(scope, returning.getProjections()));
    }
    
    @RequiredArgsConstructor
    @Getter
    private static final class QueryColumn {
        
        @Nullable
        private final IdentifierValue label;
        
        private final Supplier<FirebirdColumnDescriptor> descriptor;
    }
    
    @RequiredArgsConstructor
    private static final class QueryColumns {
        
        @Getter
        private final List<QueryColumn> columns;
        
        private IdentifierIndex<QueryColumn> index;
        
        private Optional<QueryColumn> find(final IdentifierValue name) {
            return getIndex().find(name);
        }
        
        private IdentifierIndex<QueryColumn> getIndex() {
            if (null == index) {
                index = new IdentifierIndex<>();
                for (QueryColumn each : columns) {
                    if (null != each.getLabel()) {
                        index.put(each.getLabel(), each);
                    }
                }
            }
            return index;
        }
        
        private Optional<QueryColumn> findExactly(final IdentifierValue name) {
            return getIndex().findExactly(name);
        }
    }
    
    private static final class IdentifierIndex<T> {
        
        private final Map<String, T> items = new HashMap<>();
        
        private final Map<String, T> caseInsensitiveItems = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        
        private void put(final IdentifierValue name, final T item) {
            items.putIfAbsent(getIdentifierKey(name), item);
            caseInsensitiveItems.putIfAbsent(name.getValue(), item);
        }
        
        private Optional<T> find(final IdentifierValue name) {
            Optional<T> result = findExactly(name);
            return result.isPresent() ? result : Optional.ofNullable(caseInsensitiveItems.get(name.getValue()));
        }
        
        private Optional<T> findExactly(final IdentifierValue name) {
            return Optional.ofNullable(items.get(getIdentifierKey(name)));
        }
    }
    
    @RequiredArgsConstructor
    private static final class QueryScope {
        
        private final List<CommonTableExpressionSegment> commonTableExpressions;
        
        @Nullable
        private final TableSegment from;
        
        @Nullable
        private final QueryScope outerScope;
        
        private TableSources tableSources;
    }
    
    @RequiredArgsConstructor
    @Getter
    private static final class TableSources {
        
        private final IdentifierIndex<QueryColumns> tables;
        
        private final QueryColumns columns;
    }
}
