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
import com.google.common.collect.Iterables;
import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.connector.firebird.metadata.data.FirebirdBlobInfoRegistry;
import org.apache.shardingsphere.database.connector.firebird.metadata.data.FirebirdNonFixedLengthColumnSizeRegistry;
import org.apache.shardingsphere.database.exception.core.exception.protocol.DatabaseProtocolException;
import org.apache.shardingsphere.database.exception.core.exception.syntax.database.NoDatabaseSelectedException;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.info.type.sql.FirebirdSQLInfoPacketType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.info.type.sql.FirebirdSQLInfoReturnValue;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.prepare.FirebirdPrepareStatementPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.prepare.FirebirdPrepareStatementReturnPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.prepare.FirebirdReturnColumnPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.generic.FirebirdGenericResponsePacket;
import org.apache.shardingsphere.database.protocol.packet.DatabasePacket;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.binder.context.available.WhereContextAvailable;
import org.apache.shardingsphere.infra.binder.context.segment.insert.values.InsertValueContext;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.Projection;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.engine.ProjectionEngine;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.impl.AggregationProjection;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.impl.ColumnProjection;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.impl.DerivedProjection;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.impl.ExpressionProjection;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.impl.ShorthandProjection;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.impl.SubqueryProjection;
import org.apache.shardingsphere.infra.binder.context.segment.table.TablesContext;
import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.InsertStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.SelectStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.UpdateStatementContext;
import org.apache.shardingsphere.infra.binder.engine.SQLBindEngine;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.apache.shardingsphere.infra.exception.generic.UnsupportedSQLOperationException;
import org.apache.shardingsphere.infra.exception.kernel.metadata.TableNotFoundException;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereColumn;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.apache.shardingsphere.infra.rule.attribute.datanode.DataNodeRuleAttribute;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.mode.metadata.MetaDataContexts;
import org.apache.shardingsphere.parser.rule.SQLParserRule;
import org.apache.shardingsphere.proxy.backend.context.ProxyContext;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.frontend.command.executor.CommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.FirebirdServerPreparedStatement;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.statement.FirebirdStatementIdGenerator;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.statement.FirebirdStatementResourceCleaner;
import org.apache.shardingsphere.sql.parser.statement.core.enums.TableSourceType;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.ReturningSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.assignment.ColumnAssignmentSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.combine.CombineSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.BinaryOperationExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.FunctionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.LiteralExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.ParameterMarkerExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.subquery.SubqueryExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.AggregationProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ColumnProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ExpressionProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ShorthandProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.SubqueryProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.predicate.WhereSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.DataTypeSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.OwnerSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.bound.ColumnSegmentBoundInfo;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.JoinTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SubqueryTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.TableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.ddl.DDLStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.ddl.database.DropDatabaseStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.DeleteStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.InsertStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.UpdateStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.tcl.BeginTransactionStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.tcl.CommitStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.tcl.RollbackStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.tcl.SavepointStatement;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Supplier;

/**
 * Firebird prepare transaction command executor.
 */
@RequiredArgsConstructor
public final class FirebirdPrepareStatementCommandExecutor implements CommandExecutor {
    
    private static final ShardingSphereTable LITERAL_TABLE = new ShardingSphereTable(null, Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
    
    private static final int INT128_TYPE = Types.NUMERIC;
    
    private static final int SCALED_NUMERIC_TYPE = Types.DECIMAL;
    
    private final FirebirdPrepareStatementPacket packet;
    
    private final ConnectionSession connectionSession;
    
    private ReturningSegment returningSegment;
    
    @Override
    public Collection<DatabasePacket> execute() throws SQLException {
        MetaDataContexts metaDataContexts = ProxyContext.getInstance().getContextManager().getMetaDataContexts();
        SQLParserRule sqlParserRule = metaDataContexts.getMetaData().getGlobalRuleMetaData().getSingleRule(SQLParserRule.class);
        DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "Firebird");
        SQLStatement sqlStatement = resolveCurrentDatabase(sqlParserRule.getSQLParserEngine(databaseType).parse(packet.getSQL(), true));
        SQLStatementContext sqlStatementContext = new SQLBindEngine(metaDataContexts.getMetaData(), connectionSession.getCurrentDatabaseName(), packet.getHintValueContext()).bind(sqlStatement);
        int statementId = getStatementId();
        if (packet.isValidStatementHandle()) {
            FirebirdStatementResourceCleaner.clean(connectionSession, statementId, true);
            connectionSession.getServerPreparedStatementRegistry().removePreparedStatement(statementId);
        }
        FirebirdServerPreparedStatement serverPreparedStatement = new FirebirdServerPreparedStatement(packet.getSQL(), sqlStatementContext, packet.getHintValueContext());
        Collection<DatabasePacket> result = createResponse(sqlStatementContext);
        connectionSession.getServerPreparedStatementRegistry().addPreparedStatement(statementId, serverPreparedStatement);
        return result;
    }
    
    private SQLStatement resolveCurrentDatabase(final SQLStatement sqlStatement) {
        if (!(sqlStatement instanceof DropDatabaseStatement) || null != ((DropDatabaseStatement) sqlStatement).getDatabaseName()) {
            return sqlStatement;
        }
        String currentDatabaseName = connectionSession.getUsedDatabaseName();
        ShardingSpherePreconditions.checkNotNull(currentDatabaseName, NoDatabaseSelectedException::new);
        return new DropDatabaseStatement(sqlStatement.getDatabaseType(), currentDatabaseName, ((DropDatabaseStatement) sqlStatement).isIfExists());
    }
    
    private int getStatementId() {
        return packet.isValidStatementHandle() ? packet.getStatementId() : FirebirdStatementIdGenerator.getInstance().getStatementId(connectionSession.getConnectionId());
    }
    
    private Collection<DatabasePacket> createResponse(final SQLStatementContext sqlStatementContext) {
        FirebirdSQLInfoReturnValue statementType = getFirebirdStatementType(sqlStatementContext.getSqlStatement());
        ShardingSpherePreconditions.checkNotNull(statementType, () -> new UnsupportedSQLOperationException(
                String.format("unsupported SQL statement `%s`", sqlStatementContext.getSqlStatement().getClass().getSimpleName())));
        FirebirdPrepareStatementReturnPacket returnPacket = new FirebirdPrepareStatementReturnPacket();
        while (packet.nextItem()) {
            switch (packet.getCurrentItem()) {
                case STMT_TYPE:
                    returnPacket.setType(statementType);
                    break;
                case SELECT:
                    if (statementType.isSelectDescribable()) {
                        processDescribe(sqlStatementContext, returnPacket.getDescribeSelect(), true);
                    } else {
                        skipDescribe();
                    }
                    break;
                case BIND:
                    if (statementType.isBindDescribable()) {
                        processDescribe(sqlStatementContext, returnPacket.getDescribeBind(), false);
                    } else {
                        skipDescribe();
                    }
                    break;
                default:
                    throw new DatabaseProtocolException("Unknown statement info request type %d", packet.getCurrentItem());
            }
        }
        return Collections.singleton(new FirebirdGenericResponsePacket().setData(returnPacket));
    }
    
    @Nullable
    private FirebirdSQLInfoReturnValue getFirebirdStatementType(final SQLStatement statement) {
        if (statement instanceof SelectStatement) {
            return FirebirdSQLInfoReturnValue.SELECT;
        }
        if (statement instanceof InsertStatement) {
            returningSegment = ((InsertStatement) statement).getReturning().orElse(null);
            return null == returningSegment ? FirebirdSQLInfoReturnValue.INSERT : FirebirdSQLInfoReturnValue.EXEC_PROCEDURE;
        }
        if (statement instanceof UpdateStatement) {
            returningSegment = ((UpdateStatement) statement).getReturning().orElse(null);
            return null == returningSegment ? FirebirdSQLInfoReturnValue.UPDATE : FirebirdSQLInfoReturnValue.EXEC_PROCEDURE;
        }
        if (statement instanceof DeleteStatement) {
            returningSegment = ((DeleteStatement) statement).getReturning().orElse(null);
            return null == returningSegment ? FirebirdSQLInfoReturnValue.DELETE : FirebirdSQLInfoReturnValue.EXEC_PROCEDURE;
        }
        if (statement instanceof DDLStatement) {
            return FirebirdSQLInfoReturnValue.DDL;
        }
        if (statement instanceof BeginTransactionStatement) {
            return FirebirdSQLInfoReturnValue.START_TRANS;
        }
        if (statement instanceof CommitStatement) {
            return FirebirdSQLInfoReturnValue.COMMIT;
        }
        if (statement instanceof RollbackStatement) {
            return FirebirdSQLInfoReturnValue.ROLLBACK;
        }
        if (statement instanceof SavepointStatement) {
            return FirebirdSQLInfoReturnValue.SAVEPOINT;
        }
        return null;
    }
    
    private void processDescribe(final SQLStatementContext sqlStatementContext, final Collection<FirebirdReturnColumnPacket> describeColumns, final boolean returnAll) {
        // TODO add exception if the first item is not DESCRIBE_VARS
        packet.nextItem();
        Collection<FirebirdSQLInfoPacketType> requestedItems = new LinkedList<>();
        while (packet.nextItem()) {
            requestedItems.add(packet.getCurrentItem());
            if (FirebirdSQLInfoPacketType.DESCRIBE_END == packet.getCurrentItem()) {
                Supplier<ShardingSphereDatabase> database = Suppliers.memoize(() -> ProxyContext.getInstance().getContextManager().getDatabase(connectionSession.getCurrentDatabaseName()));
                Supplier<Optional<ShardingSphereSchema>> schema = Suppliers.memoize(() -> database.get().findDefaultSchema());
                if (returnAll) {
                    processReturnValues(sqlStatementContext, database, schema, describeColumns, requestedItems);
                } else {
                    processParameters(sqlStatementContext, database, schema, describeColumns, requestedItems);
                }
                return;
            }
        }
    }
    
    private void processReturnValues(final SQLStatementContext sqlStatementContext, final Supplier<ShardingSphereDatabase> database, final Supplier<Optional<ShardingSphereSchema>> schema,
                                     final Collection<FirebirdReturnColumnPacket> describeColumns, final Collection<FirebirdSQLInfoPacketType> requestedItems) {
        SelectStatement selectStatement = sqlStatementContext instanceof SelectStatementContext ? ((SelectStatementContext) sqlStatementContext).getSqlStatement() : null;
        int columnCount = 0;
        for (Projection each : getProjections(sqlStatementContext, database, schema)) {
            columnCount++;
            Projection projection = each;
            IdentifierValue alias = each.getAlias().orElse(null);
            boolean containsCombine = null != selectStatement && selectStatement.getCombine().isPresent();
            TableSegment from = null == selectStatement ? null : selectStatement.getFrom().orElse(null);
            Optional<SelectStatement> derivedTable = findDerivedTable(from, projection);
            while (derivedTable.isPresent()) {
                projection = createDerivedProjection(derivedTable.get(), (ColumnProjection) projection);
                alias = null == alias ? projection.getAlias().orElse(null) : alias;
                containsCombine = containsCombine || derivedTable.get().getCombine().isPresent();
                from = derivedTable.get().getFrom().orElse(null);
                derivedTable = findDerivedTable(from, projection);
            }
            int combineType = containsCombine ? getProjectionType(selectStatement, columnCount - 1, database, schema) : Types.OTHER;
            if (isCombineTypeRequired(combineType, projection, database, schema)) {
                IdentifierValue combineAlias = null == alias && projection instanceof ColumnProjection ? ((ColumnProjection) projection).getOriginalColumn() : alias;
                processCustomColumn(null, "", combineAlias, combineType, describeColumns, requestedItems, columnCount);
            } else if (projection instanceof ColumnProjection) {
                String tableName = ((ColumnProjection) projection).getOriginalTable().getValue();
                ShardingSphereTable table = getTable(tableName.isEmpty() ? getTableNames(sqlStatementContext).iterator().next() : tableName, database, schema);
                ShardingSphereColumn column = table.getColumn(((ColumnProjection) projection).getOriginalColumn().getValue());
                processColumn(describeColumns, requestedItems, table, column, ((ColumnProjection) projection).getOwner().orElse(null), alias, columnCount);
            } else if (projection instanceof ExpressionProjection) {
                processExpressionProjection((ExpressionProjection) projection, alias, from, database, schema, describeColumns, requestedItems, columnCount);
            } else if (projection instanceof AggregationProjection) {
                String functionName = ((AggregationProjection) projection).getType().name();
                processCustomColumn(null, functionName, alias, getFunctionType(functionName), describeColumns, requestedItems, columnCount);
            } else if (projection instanceof SubqueryProjection) {
                processCustomColumn(null, projection.getColumnName(), alias, Types.INTEGER, describeColumns, requestedItems, columnCount);
            }
        }
    }
    
    private Collection<Projection> getProjections(final SQLStatementContext sqlStatementContext, final Supplier<ShardingSphereDatabase> database,
                                                  final Supplier<Optional<ShardingSphereSchema>> schema) {
        if (sqlStatementContext instanceof SelectStatementContext) {
            SelectStatementContext selectStatementContext = (SelectStatementContext) sqlStatementContext;
            return selectStatementContext.getProjectionsContext().containsUnexpandedShorthandProjection()
                    ? resolveUnexpandedShorthandProjections(selectStatementContext, database, schema)
                    : selectStatementContext.getProjectionsContext().getExpandProjections();
        }
        if (null == returningSegment) {
            return Collections.emptyList();
        }
        ProjectionEngine projectionEngine = new ProjectionEngine(sqlStatementContext.getSqlStatement().getDatabaseType());
        Collection<Projection> result = new LinkedList<>();
        for (ProjectionSegment each : returningSegment.getProjections().getProjections()) {
            Projection projection = projectionEngine.createProjection(each).orElse(null);
            if (projection instanceof ShorthandProjection) {
                result.addAll(processShorthandProjection(sqlStatementContext, database, schema, (ShorthandProjection) projection));
            } else if (!(projection instanceof DerivedProjection) && null != projection) {
                result.add(projection);
            }
        }
        return result;
    }
    
    private Collection<Projection> resolveUnexpandedShorthandProjections(final SelectStatementContext selectStatementContext, final Supplier<ShardingSphereDatabase> database,
                                                                         final Supplier<Optional<ShardingSphereSchema>> schema) {
        Collection<Projection> result = new LinkedList<>();
        for (Projection each : selectStatementContext.getProjectionsContext().getProjections()) {
            if (each instanceof ShorthandProjection) {
                result.addAll(resolveShorthandColumns(selectStatementContext, database, schema, (ShorthandProjection) each));
            } else if (!(each instanceof DerivedProjection)) {
                result.add(each);
            }
        }
        return result;
    }
    
    private Collection<Projection> resolveShorthandColumns(final SQLStatementContext sqlStatementContext, final Supplier<ShardingSphereDatabase> database,
                                                           final Supplier<Optional<ShardingSphereSchema>> schema, final ShorthandProjection projection) {
        if (!projection.getActualColumns().isEmpty()) {
            return projection.getActualColumns();
        }
        Collection<Projection> result = new LinkedList<>();
        TableSegment from = sqlStatementContext instanceof SelectStatementContext ? ((SelectStatementContext) sqlStatementContext).getSqlStatement().getFrom().orElse(null) : null;
        if (from instanceof SubqueryTableSegment) {
            for (ProjectionSegment each : getProjectionSegments(((SubqueryTableSegment) from).getSubquery().getSelect())) {
                result.add(new ColumnProjection(null, new IdentifierValue(each.getColumnLabel()), null, sqlStatementContext.getSqlStatement().getDatabaseType()));
            }
            return result;
        }
        Optional<IdentifierValue> owner = projection.getOwner();
        for (String each : getTableNames(sqlStatementContext)) {
            if (sqlStatementContext instanceof SelectStatementContext && owner.isPresent() && !owner.get().getValue().equalsIgnoreCase(each)
                    && !isAliasOf(owner.get().getValue(), each, sqlStatementContext)) {
                continue;
            }
            ShardingSphereTable table = getTable(each, database, schema);
            table.getAllColumns().forEach(column -> {
                ColumnSegmentBoundInfo info = new ColumnSegmentBoundInfo(null, new IdentifierValue(table.getName()), new IdentifierValue(column.getName()), TableSourceType.PHYSICAL_TABLE);
                result.add(new ColumnProjection(null, new IdentifierValue(column.getName()), null, sqlStatementContext.getSqlStatement().getDatabaseType(), null, null, info));
            });
        }
        return result;
    }
    
    private List<ProjectionSegment> getProjectionSegments(final SelectStatement selectStatement) {
        List<ProjectionSegment> result = new ArrayList<>();
        for (ProjectionSegment each : selectStatement.getProjections().getProjections()) {
            if (!(each instanceof ShorthandProjectionSegment)) {
                result.add(each);
            } else if (((ShorthandProjectionSegment) each).getActualProjectionSegments().isEmpty()) {
                return Collections.emptyList();
            } else {
                result.addAll(((ShorthandProjectionSegment) each).getActualProjectionSegments());
            }
        }
        return result;
    }
    
    private Optional<SelectStatement> findDerivedTable(@Nullable final TableSegment from, final Projection projection) {
        return projection instanceof ColumnProjection
                ? findDerivedTable(from, ((ColumnProjection) projection).getOwner().orElse(null), ((ColumnProjection) projection).getName().getValue())
                : Optional.empty();
    }
    
    private Optional<SelectStatement> findDerivedTable(@Nullable final TableSegment from, @Nullable final IdentifierValue owner, final String columnName) {
        if (from instanceof JoinTableSegment) {
            Optional<SelectStatement> result = findDerivedTable(((JoinTableSegment) from).getLeft(), owner, columnName);
            return result.isPresent() ? result : findDerivedTable(((JoinTableSegment) from).getRight(), owner, columnName);
        }
        if (!(from instanceof SubqueryTableSegment) || null != owner && !owner.getValue().equalsIgnoreCase(((SubqueryTableSegment) from).getAliasName().orElse(""))) {
            return Optional.empty();
        }
        SelectStatement result = ((SubqueryTableSegment) from).getSubquery().getSelect();
        return -1 == getProjectionIndex(result, columnName) ? Optional.empty() : Optional.of(result);
    }
    
    private int getProjectionIndex(final SelectStatement selectStatement, final String columnName) {
        int result = 0;
        for (ProjectionSegment each : getProjectionSegments(selectStatement)) {
            if (columnName.equalsIgnoreCase(each.getColumnLabel())) {
                return result;
            }
            result++;
        }
        return -1;
    }
    
    private Projection createDerivedProjection(final SelectStatement derivedTable, final ColumnProjection projection) {
        ProjectionSegment projectionSegment = getProjectionSegments(derivedTable).get(getProjectionIndex(derivedTable, projection.getName().getValue()));
        return new ProjectionEngine(derivedTable.getDatabaseType()).createProjection(projectionSegment).orElse(projection);
    }
    
    private boolean isCombineTypeRequired(final int combineType, final Projection projection, final Supplier<ShardingSphereDatabase> database, final Supplier<Optional<ShardingSphereSchema>> schema) {
        if (!isNumericType(combineType) && !isDateTimeType(combineType)) {
            return false;
        }
        if (projection instanceof ColumnProjection) {
            return combineType != getColumnType(((ColumnProjection) projection).getColumnBoundInfo(), database, schema);
        }
        ExpressionSegment expr = projection instanceof ExpressionProjection ? ((ExpressionProjection) projection).getExpressionSegment().getExpr() : null;
        return !(expr instanceof LiteralExpressionSegment) || combineType != getLiteralOperandType((LiteralExpressionSegment) expr);
    }
    
    private void skipDescribe() {
        while (FirebirdSQLInfoPacketType.DESCRIBE_END != packet.getCurrentItem()) {
            packet.nextItem();
        }
    }
    
    private boolean isAliasOf(final String alias, final String tableName, final SQLStatementContext sqlStatementContext) {
        for (SimpleTableSegment each : sqlStatementContext.getTablesContext().getSimpleTables()) {
            if (each.getAlias().isPresent() && each.getAlias().get().getValue().equalsIgnoreCase(alias) && each.getTableName().getIdentifier().getValue().equalsIgnoreCase(tableName)) {
                return true;
            }
        }
        return false;
    }
    
    private Collection<Projection> processShorthandProjection(final SQLStatementContext sqlStatementContext, final Supplier<ShardingSphereDatabase> database,
                                                              final Supplier<Optional<ShardingSphereSchema>> schema, final ShorthandProjection projection) {
        return resolveShorthandColumns(sqlStatementContext, database, schema, projection);
    }
    
    @HighFrequencyInvocation
    private ShardingSphereTable getTable(final String tableName, final Supplier<ShardingSphereDatabase> database, final Supplier<Optional<ShardingSphereSchema>> schema) {
        ShardingSphereTable result = schema.get().map(optional -> optional.getTable(tableName)).orElse(null);
        if (null == result) {
            result = database.get().getSchema("system_tables").getTable(tableName);
        }
        ShardingSpherePreconditions.checkNotNull(result, () -> new TableNotFoundException(tableName));
        return result;
    }
    
    private void processParameters(final SQLStatementContext sqlStatementContext, final Supplier<ShardingSphereDatabase> database, final Supplier<Optional<ShardingSphereSchema>> schema,
                                   final Collection<FirebirdReturnColumnPacket> describeColumns, final Collection<FirebirdSQLInfoPacketType> requestedItems) {
        if (sqlStatementContext instanceof InsertStatementContext) {
            processInsertStatement((InsertStatementContext) sqlStatementContext, database, schema, describeColumns, requestedItems);
            return;
        }
        Collection<ColumnSegment> affectedColumns = findAffectedColumns(sqlStatementContext);
        int paramsCount = sqlStatementContext.getSqlStatement().getParameterMarkers().size();
        int columnCount = 0;
        for (ColumnSegment each : affectedColumns) {
            ShardingSphereTable table = getTable(each.getColumnBoundInfo().getOriginalTable().getValue(), database, schema);
            ShardingSphereColumn column = table.getColumn(each.getColumnBoundInfo().getOriginalColumn().getValue());
            processColumn(describeColumns, requestedItems, table, column, each.getOwner().map(OwnerSegment::getIdentifier).orElse(null), each.getIdentifier(), ++columnCount);
        }
        for (int i = 0; i < paramsCount - affectedColumns.size(); i++) {
            processCustomColumn(null, null, null, 12, describeColumns, requestedItems, ++columnCount);
        }
    }
    
    private void processInsertStatement(final InsertStatementContext sqlStatementContext, final Supplier<ShardingSphereDatabase> database, final Supplier<Optional<ShardingSphereSchema>> schema,
                                        final Collection<FirebirdReturnColumnPacket> describeColumns, final Collection<FirebirdSQLInfoPacketType> requestedItems) {
        Collection<String> tableNames = getTableNames(sqlStatementContext);
        Collection<String> affectedColumns = new LinkedList<>();
        for (InsertValueContext each : sqlStatementContext.getInsertValueContexts()) {
            affectedColumns.addAll(processInsertValueContext(sqlStatementContext, each));
        }
        int columnCount = 0;
        for (String each : tableNames) {
            ShardingSphereTable table = getTable(each, database, schema);
            columnCount = processInsertColumns(describeColumns, requestedItems, table, affectedColumns, columnCount);
        }
    }
    
    private Collection<String> processInsertValueContext(final InsertStatementContext context, final InsertValueContext valueContext) {
        Collection<String> result = new LinkedList<>();
        for (int i = 0; i < valueContext.getValueExpressions().size(); i++) {
            if (valueContext.getValueExpressions().get(i) instanceof ParameterMarkerExpressionSegment) {
                result.add(context.getColumnNames().get(i));
            }
        }
        return result;
    }
    
    private int processInsertColumns(final Collection<FirebirdReturnColumnPacket> describeColumns, final Collection<FirebirdSQLInfoPacketType> requestedItems, final ShardingSphereTable table,
                                     final Collection<String> affectedColumns, final int offset) {
        int result = offset;
        for (String each : affectedColumns) {
            ShardingSphereColumn column = table.getColumn(each);
            processColumn(describeColumns, requestedItems, table, column, null, null, ++result);
        }
        return result;
    }
    
    private Collection<String> getTableNames(final SQLStatementContext sqlStatementContext) {
        TablesContext tablesContext = sqlStatementContext.getTablesContext();
        return null == tablesContext ? Collections.emptyList() : tablesContext.getTableNames();
    }
    
    private Collection<ColumnSegment> findAffectedColumns(final SQLStatementContext sqlStatementContext) {
        Collection<ColumnSegment> result = new LinkedList<>();
        if (sqlStatementContext instanceof UpdateStatementContext) {
            for (ColumnAssignmentSegment each : ((UpdateStatementContext) sqlStatementContext).getSqlStatement().getSetAssignment().getAssignments()) {
                if (each.getValue() instanceof ParameterMarkerExpressionSegment) {
                    result.add(each.getColumns().get(0));
                }
            }
        }
        if (sqlStatementContext instanceof WhereContextAvailable) {
            for (WhereSegment each : getWhereSegments((WhereContextAvailable) sqlStatementContext)) {
                processExpr(each.getExpr(), result);
            }
        }
        return result;
    }
    
    @HighFrequencyInvocation
    private Collection<WhereSegment> getWhereSegments(final WhereContextAvailable sqlStatementContext) {
        if (!(sqlStatementContext instanceof SelectStatementContext) || !((SelectStatementContext) sqlStatementContext).isContainsCombine()) {
            return sqlStatementContext.getWhereSegments();
        }
        List<WhereSegment> result = new ArrayList<>(sqlStatementContext.getWhereSegments());
        appendCombineWhereSegments(((SelectStatementContext) sqlStatementContext).getSqlStatement(), result);
        result.sort(Comparator.comparingInt(WhereSegment::getStartIndex));
        return result;
    }
    
    private void appendCombineWhereSegments(final SelectStatement selectStatement, final Collection<WhereSegment> whereSegments) {
        selectStatement.getCombine().ifPresent(optional -> {
            appendBranchWhereSegments(optional.getLeft().getSelect(), whereSegments);
            appendBranchWhereSegments(optional.getRight().getSelect(), whereSegments);
        });
    }
    
    private void appendBranchWhereSegments(final SelectStatement branch, final Collection<WhereSegment> whereSegments) {
        branch.getWhere().filter(whereSegment -> !whereSegments.contains(whereSegment)).ifPresent(whereSegments::add);
        appendCombineWhereSegments(branch, whereSegments);
    }
    
    private boolean processExpr(final ExpressionSegment expr, final Collection<ColumnSegment> affectedColumns) {
        if (!(expr instanceof BinaryOperationExpression)) {
            return expr instanceof ParameterMarkerExpressionSegment;
        }
        BinaryOperationExpression binary = (BinaryOperationExpression) expr;
        processExpr(binary.getLeft(), affectedColumns);
        boolean rightIsParam = processExpr(binary.getRight(), affectedColumns);
        if (rightIsParam && binary.getLeft() instanceof ColumnSegment) {
            affectedColumns.add((ColumnSegment) binary.getLeft());
        }
        return false;
    }
    
    private void processExpressionProjection(final ExpressionProjection expr, @Nullable final IdentifierValue alias, @Nullable final TableSegment from,
                                             final Supplier<ShardingSphereDatabase> database, final Supplier<Optional<ShardingSphereSchema>> schema,
                                             final Collection<FirebirdReturnColumnPacket> describeColumns, final Collection<FirebirdSQLInfoPacketType> requestedItems, final int columnCount) {
        ExpressionSegment exprSegment = expr.getExpressionSegment().getExpr();
        if (exprSegment instanceof FunctionSegment) {
            String functionName = ((FunctionSegment) exprSegment).getFunctionName();
            processCustomColumn(null, functionName, alias, getFunctionType(functionName), describeColumns, requestedItems, columnCount);
        } else if (exprSegment instanceof BinaryOperationExpression) {
            String operationName = getOperationName(((BinaryOperationExpression) exprSegment).getOperator());
            int operationType = getOperationType((BinaryOperationExpression) exprSegment, from, database, schema);
            processCustomColumn(null, operationName, alias, operationType, describeColumns, requestedItems, columnCount);
        } else if (exprSegment instanceof LiteralExpressionSegment) {
            Object value = ((LiteralExpressionSegment) exprSegment).getLiterals();
            processLiteralColumn(value, alias, getLiteralType((LiteralExpressionSegment) exprSegment), describeColumns, requestedItems, columnCount);
        }
    }
    
    private int getFunctionType(final String functionName) {
        // TODO add proper coalesce and other conditional functions return types
        switch (functionName.toLowerCase(Locale.ENGLISH)) {
            case "substring":
            case "current_role":
            case "current_user":
            case "coalesce":
                return Types.VARCHAR;
            case "gen_id":
            case "count":
            case "current_connection":
            case "current_transaction":
                return Types.BIGINT;
            case "current_date":
                return Types.DATE;
            case "localtime":
                return Types.TIME;
            case "current_timestamp":
            case "localtimestamp":
                return Types.TIMESTAMP;
            default:
                return Types.INTEGER;
        }
    }
    
    private String getOperationName(final String operationType) {
        switch (operationType) {
            case "||":
                return "CONCATENATION";
            case "+":
                return "ADD";
            case "-":
                return "SUBTRACT";
            case "*":
                return "MULTIPLY";
            case "/":
                return "DIVIDE";
            default:
                return operationType;
        }
    }
    
    @HighFrequencyInvocation
    private int getOperationType(final BinaryOperationExpression expr, @Nullable final TableSegment from, final Supplier<ShardingSphereDatabase> database,
                                 final Supplier<Optional<ShardingSphereSchema>> schema) {
        int result = getBinaryOperationType(expr, from, database, schema);
        return Types.OTHER == result || INT128_TYPE == result ? Types.INTEGER : result;
    }
    
    private int getBinaryOperationType(final BinaryOperationExpression expr, @Nullable final TableSegment from, final Supplier<ShardingSphereDatabase> database,
                                       final Supplier<Optional<ShardingSphereSchema>> schema) {
        switch (expr.getOperator()) {
            case "||":
                return Types.VARCHAR;
            case "+":
            case "-":
            case "*":
            case "/":
                return getArithmeticOperationType(expr, from, database, schema);
            default:
                return Types.OTHER;
        }
    }
    
    private int getArithmeticOperationType(final BinaryOperationExpression expr, @Nullable final TableSegment from, final Supplier<ShardingSphereDatabase> database,
                                           final Supplier<Optional<ShardingSphereSchema>> schema) {
        int leftType = getOperandType(expr.getLeft(), from, database, schema);
        int rightType = getOperandType(expr.getRight(), from, database, schema);
        if (Types.OTHER == leftType || Types.OTHER == rightType) {
            return Types.OTHER;
        }
        if (Types.NULL == leftType && Types.NULL == rightType) {
            return Types.INTEGER;
        }
        return getArithmeticType(expr.getOperator(), Types.NULL == leftType ? rightType : leftType, Types.NULL == rightType ? leftType : rightType);
    }
    
    private int getOperandType(final ExpressionSegment operand, @Nullable final TableSegment from, final Supplier<ShardingSphereDatabase> database,
                               final Supplier<Optional<ShardingSphereSchema>> schema) {
        if (operand instanceof ColumnSegment) {
            return getColumnType((ColumnSegment) operand, from, database, schema);
        }
        if (operand instanceof LiteralExpressionSegment) {
            return getLiteralOperandType((LiteralExpressionSegment) operand);
        }
        if (operand instanceof FunctionSegment) {
            return getFunctionOperandType((FunctionSegment) operand, from, database, schema);
        }
        if (operand instanceof BinaryOperationExpression) {
            return getBinaryOperationType((BinaryOperationExpression) operand, from, database, schema);
        }
        if (operand instanceof AggregationProjectionSegment) {
            return getAggregationType((AggregationProjectionSegment) operand, from, database, schema);
        }
        if (operand instanceof SubqueryExpressionSegment) {
            return getSubqueryType(((SubqueryExpressionSegment) operand).getSubquery().getSelect(), database, schema);
        }
        return operand instanceof ParameterMarkerExpressionSegment ? Types.NULL : Types.OTHER;
    }
    
    private int getColumnType(final ColumnSegment column, @Nullable final TableSegment from, final Supplier<ShardingSphereDatabase> database, final Supplier<Optional<ShardingSphereSchema>> schema) {
        String columnName = column.getIdentifier().getValue();
        Optional<SelectStatement> derivedTable = findDerivedTable(from, column.getOwner().map(OwnerSegment::getIdentifier).orElse(null), columnName);
        return derivedTable.isPresent()
                ? getProjectionType(derivedTable.get(), getProjectionIndex(derivedTable.get(), columnName), database, schema)
                : getColumnType(column.getColumnBoundInfo(), database, schema);
    }
    
    private int getColumnType(@Nullable final ColumnSegmentBoundInfo boundInfo, final Supplier<ShardingSphereDatabase> database, final Supplier<Optional<ShardingSphereSchema>> schema) {
        String tableName = null == boundInfo ? "" : boundInfo.getOriginalTable().getValue();
        if (tableName.isEmpty()) {
            return Types.OTHER;
        }
        ShardingSphereColumn column = getTable(tableName, database, schema).getColumn(boundInfo.getOriginalColumn().getValue());
        if (null == column) {
            return Types.OTHER;
        }
        return Types.NUMERIC == column.getDataType() || Types.DECIMAL == column.getDataType() ? SCALED_NUMERIC_TYPE : column.getDataType();
    }
    
    private int getLiteralOperandType(final LiteralExpressionSegment literal) {
        int result = getLiteralType(literal);
        if (Types.NUMERIC != result) {
            return result;
        }
        return literal.getLiterals() instanceof BigInteger ? INT128_TYPE : SCALED_NUMERIC_TYPE;
    }
    
    private int getFunctionOperandType(final FunctionSegment function, @Nullable final TableSegment from, final Supplier<ShardingSphereDatabase> database,
                                       final Supplier<Optional<ShardingSphereSchema>> schema) {
        switch (function.getFunctionName().toLowerCase(Locale.ENGLISH)) {
            case "cast":
                return getCastType(function);
            case "coalesce":
                return getCommonType(function.getParameters(), from, database, schema);
            case "nullif":
                return getCommonType(Iterables.limit(function.getParameters(), 1), from, database, schema);
            case "iif":
                return getCommonType(Iterables.skip(function.getParameters(), 1), from, database, schema);
            case "current_time":
                return Types.TIME_WITH_TIMEZONE;
            case "current_timestamp":
                return Types.TIMESTAMP_WITH_TIMEZONE;
            case "gen_id":
            case "current_date":
            case "localtime":
            case "localtimestamp":
                return getFunctionType(function.getFunctionName());
            default:
                return Types.OTHER;
        }
    }
    
    private int getCastType(final FunctionSegment castFunction) {
        for (ExpressionSegment each : castFunction.getParameters()) {
            if (each instanceof DataTypeSegment) {
                return getDataTypeNameType(((DataTypeSegment) each).getDataTypeName());
            }
        }
        return Types.OTHER;
    }
    
    private int getDataTypeNameType(final String dataTypeName) {
        switch (dataTypeName.toUpperCase(Locale.ENGLISH)) {
            case "SMALLINT":
                return Types.SMALLINT;
            case "INT":
            case "INTEGER":
                return Types.INTEGER;
            case "BIGINT":
                return Types.BIGINT;
            case "INT128":
                return INT128_TYPE;
            case "NUMERIC":
            case "DECIMAL":
            case "DEC":
                return SCALED_NUMERIC_TYPE;
            case "DATE":
                return Types.DATE;
            case "TIME":
                return Types.TIME;
            case "TIMESTAMP":
                return Types.TIMESTAMP;
            case "TIME WITH TIME ZONE":
                return Types.TIME_WITH_TIMEZONE;
            case "TIMESTAMP WITH TIME ZONE":
                return Types.TIMESTAMP_WITH_TIMEZONE;
            case "FLOAT":
            case "REAL":
                return Types.FLOAT;
            case "DOUBLE PRECISION":
                return Types.DOUBLE;
            default:
                return Types.OTHER;
        }
    }
    
    private int getCommonType(final Iterable<ExpressionSegment> params, @Nullable final TableSegment from, final Supplier<ShardingSphereDatabase> database,
                              final Supplier<Optional<ShardingSphereSchema>> schema) {
        int result = Types.NULL;
        for (ExpressionSegment each : params) {
            result = getCommonDataType(result, getOperandType(each, from, database, schema));
        }
        return result;
    }
    
    private int getCommonDataType(final int leftType, final int rightType) {
        if (leftType == rightType || Types.NULL == rightType) {
            return leftType;
        }
        if (Types.NULL == leftType) {
            return rightType;
        }
        if (isNumericType(leftType) && isNumericType(rightType)) {
            return getCommonNumericType(leftType, rightType);
        }
        return isTimeType(leftType) && isTimeType(rightType) ? Types.TIME_WITH_TIMEZONE : getCommonTimestampType(leftType, rightType);
    }
    
    private int getCommonNumericType(final int leftType, final int rightType) {
        if (Types.DOUBLE == leftType || Types.DOUBLE == rightType) {
            return Types.DOUBLE;
        }
        if (isApproximateNumericType(leftType) || isApproximateNumericType(rightType)) {
            return Types.FLOAT;
        }
        if (SCALED_NUMERIC_TYPE == leftType || SCALED_NUMERIC_TYPE == rightType) {
            return SCALED_NUMERIC_TYPE;
        }
        return getIntegerTypeSize(leftType) >= getIntegerTypeSize(rightType) ? leftType : rightType;
    }
    
    private int getIntegerTypeSize(final int dataType) {
        switch (dataType) {
            case Types.TINYINT:
                return 1;
            case Types.SMALLINT:
                return 2;
            case Types.INTEGER:
                return 4;
            case Types.BIGINT:
                return 8;
            default:
                return 16;
        }
    }
    
    private boolean isTimeType(final int dataType) {
        return Types.TIME == dataType || Types.TIME_WITH_TIMEZONE == dataType;
    }
    
    private int getCommonTimestampType(final int leftType, final int rightType) {
        return isTimestampType(leftType) && isTimestampType(rightType) ? Types.TIMESTAMP_WITH_TIMEZONE : Types.OTHER;
    }
    
    private boolean isTimestampType(final int dataType) {
        return Types.TIMESTAMP == dataType || Types.TIMESTAMP_WITH_TIMEZONE == dataType;
    }
    
    private int getAggregationType(final AggregationProjectionSegment aggregation, @Nullable final TableSegment from, final Supplier<ShardingSphereDatabase> database,
                                   final Supplier<Optional<ShardingSphereSchema>> schema) {
        switch (aggregation.getType()) {
            case COUNT:
                return Types.BIGINT;
            case MAX:
            case MIN:
                return getCommonType(aggregation.getParameters(), from, database, schema);
            case SUM:
                return getSumType(getCommonType(aggregation.getParameters(), from, database, schema));
            case AVG:
                return getAvgType(getCommonType(aggregation.getParameters(), from, database, schema));
            default:
                return Types.OTHER;
        }
    }
    
    private int getSumType(final int dataType) {
        switch (dataType) {
            case Types.TINYINT:
            case Types.SMALLINT:
            case Types.INTEGER:
                return Types.BIGINT;
            case Types.BIGINT:
                return INT128_TYPE;
            default:
                return isApproximateNumericType(dataType) ? Types.DOUBLE : dataType;
        }
    }
    
    private int getAvgType(final int dataType) {
        switch (dataType) {
            case Types.TINYINT:
            case Types.SMALLINT:
            case Types.INTEGER:
                return Types.BIGINT;
            default:
                return isApproximateNumericType(dataType) ? Types.DOUBLE : dataType;
        }
    }
    
    private int getSubqueryType(final SelectStatement subquery, final Supplier<ShardingSphereDatabase> database, final Supplier<Optional<ShardingSphereSchema>> schema) {
        return 1 == getProjectionSegments(subquery).size() ? getProjectionType(subquery, 0, database, schema) : Types.OTHER;
    }
    
    private int getProjectionType(final SelectStatement selectStatement, final int projectionIndex, final Supplier<ShardingSphereDatabase> database,
                                  final Supplier<Optional<ShardingSphereSchema>> schema) {
        Optional<CombineSegment> combine = selectStatement.getCombine();
        if (combine.isPresent()) {
            int leftType = getProjectionType(combine.get().getLeft().getSelect(), projectionIndex, database, schema);
            int rightType = getProjectionType(combine.get().getRight().getSelect(), projectionIndex, database, schema);
            return getCommonDataType(leftType, rightType);
        }
        List<ProjectionSegment> projections = getProjectionSegments(selectStatement);
        if (projectionIndex >= projections.size()) {
            return Types.OTHER;
        }
        ProjectionSegment projection = projections.get(projectionIndex);
        TableSegment from = selectStatement.getFrom().orElse(null);
        if (projection instanceof ColumnProjectionSegment) {
            return getOperandType(((ColumnProjectionSegment) projection).getColumn(), from, database, schema);
        }
        if (projection instanceof ExpressionProjectionSegment) {
            return getOperandType(((ExpressionProjectionSegment) projection).getExpr(), from, database, schema);
        }
        if (projection instanceof SubqueryProjectionSegment) {
            return getSubqueryType(((SubqueryProjectionSegment) projection).getSubquery().getSelect(), database, schema);
        }
        return projection instanceof ExpressionSegment ? getOperandType((ExpressionSegment) projection, from, database, schema) : Types.OTHER;
    }
    
    private int getArithmeticType(final String operator, final int leftType, final int rightType) {
        if (isDateTimeType(leftType) && isDateTimeType(rightType)) {
            return "-".equals(operator) ? getDateTimeDifferenceType(leftType, rightType) : getDateTimeSumType(leftType, rightType);
        }
        if (isDateTimeType(leftType) && isNumericType(rightType)) {
            return leftType;
        }
        if (isNumericType(leftType) && isDateTimeType(rightType)) {
            return rightType;
        }
        if (!isNumericType(leftType) || !isNumericType(rightType)) {
            return Types.OTHER;
        }
        if (isApproximateNumericType(leftType) || isApproximateNumericType(rightType)) {
            return Types.DOUBLE;
        }
        return SCALED_NUMERIC_TYPE == leftType || SCALED_NUMERIC_TYPE == rightType ? Types.OTHER : getExactArithmeticType(operator, leftType, rightType);
    }
    
    private boolean isDateTimeType(final int dataType) {
        switch (dataType) {
            case Types.DATE:
            case Types.TIME:
            case Types.TIMESTAMP:
            case Types.TIME_WITH_TIMEZONE:
            case Types.TIMESTAMP_WITH_TIMEZONE:
                return true;
            default:
                return false;
        }
    }
    
    private int getDateTimeDifferenceType(final int leftType, final int rightType) {
        return Types.DATE == leftType && Types.DATE == rightType ? Types.INTEGER : Types.OTHER;
    }
    
    private int getDateTimeSumType(final int leftType, final int rightType) {
        return isTimeZoneType(leftType) || isTimeZoneType(rightType) ? Types.TIMESTAMP_WITH_TIMEZONE : Types.TIMESTAMP;
    }
    
    private boolean isTimeZoneType(final int dataType) {
        return Types.TIME_WITH_TIMEZONE == dataType || Types.TIMESTAMP_WITH_TIMEZONE == dataType;
    }
    
    private boolean isNumericType(final int dataType) {
        switch (dataType) {
            case Types.TINYINT:
            case Types.SMALLINT:
            case Types.INTEGER:
            case Types.BIGINT:
            case Types.NUMERIC:
            case Types.DECIMAL:
                return true;
            default:
                return isApproximateNumericType(dataType);
        }
    }
    
    private boolean isApproximateNumericType(final int dataType) {
        return Types.FLOAT == dataType || Types.REAL == dataType || Types.DOUBLE == dataType;
    }
    
    private int getExactArithmeticType(final String operator, final int leftType, final int rightType) {
        if (INT128_TYPE == leftType || INT128_TYPE == rightType) {
            return INT128_TYPE;
        }
        boolean multiplicative = "*".equals(operator) || "/".equals(operator);
        return multiplicative && (Types.BIGINT == leftType || Types.BIGINT == rightType) ? INT128_TYPE : Types.BIGINT;
    }
    
    private int getLiteralType(final LiteralExpressionSegment literal) {
        Object value = literal.getLiterals();
        if (value instanceof String) {
            return Types.VARCHAR;
        }
        if (value instanceof Integer) {
            return Types.INTEGER;
        }
        if (value instanceof Long) {
            return Types.BIGINT;
        }
        if (value instanceof BigDecimal && isExponentLiteral(literal)) {
            return Types.DOUBLE;
        }
        return value instanceof Number ? Types.NUMERIC : Types.NULL;
    }
    
    private boolean isExponentLiteral(final LiteralExpressionSegment literal) {
        return packet.getSQL().substring(literal.getStartIndex(), literal.getStopIndex() + 1).toLowerCase(Locale.ENGLISH).contains("e");
    }
    
    @HighFrequencyInvocation
    private void processLiteralColumn(@Nullable final Object value, @Nullable final IdentifierValue columnAlias, final int dataType, final Collection<FirebirdReturnColumnPacket> describeColumns,
                                      final Collection<FirebirdSQLInfoPacketType> requestedItems, final int columnCount) {
        ShardingSphereColumn column = new ShardingSphereColumn("CONSTANT", dataType, false, false, true, true, false, false);
        String columnAliasString = null == columnAlias ? column.getName() : columnAlias.getValue();
        String owner = connectionSession.getConnectionContext().getGrantee().getUsername();
        Integer columnLength = value instanceof String ? getStringLiteralLength((String) value) : null;
        describeColumns.add(new FirebirdReturnColumnPacket(requestedItems, columnCount, LITERAL_TABLE, column, null, columnAliasString, owner, columnLength, false, null));
    }
    
    private int getStringLiteralLength(final String value) {
        String text = value.replace("''", "'");
        return text.codePointCount(0, text.length());
    }
    
    private void processCustomColumn(final String tableName, final String columnName, final IdentifierValue columnAlias, final int dataType,
                                     final Collection<FirebirdReturnColumnPacket> describeColumns, final Collection<FirebirdSQLInfoPacketType> requestedItems, final int columnCount) {
        ShardingSphereTable table = new ShardingSphereTable(tableName, Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSphereColumn column = new ShardingSphereColumn(columnName, dataType, false, false, true, true, false, false);
        processColumn(describeColumns, requestedItems, table, column, null, columnAlias, columnCount);
    }
    
    private void processColumn(final Collection<FirebirdReturnColumnPacket> describeColumns, final Collection<FirebirdSQLInfoPacketType> requestedItems, final ShardingSphereTable table,
                               final ShardingSphereColumn column, final IdentifierValue tableAlias, final IdentifierValue columnAlias, final int idx) {
        String tableAliasString = null == tableAlias ? table.getName() : tableAlias.getValue();
        String columnAliasString = null == columnAlias ? column.getName() : columnAlias.getValue();
        String owner = connectionSession.getConnectionContext().getGrantee().getUsername();
        boolean blobColumn = isBlobColumn(table, column);
        Integer blobSubtype = blobColumn ? resolveBlobSubtype(table, column) : null;
        Integer columnLength = blobColumn ? null : resolveColumnLength(table, column);
        describeColumns.add(new FirebirdReturnColumnPacket(requestedItems, idx, table, column, tableAliasString, columnAliasString, owner, columnLength, blobColumn, blobSubtype));
    }
    
    private boolean isBlobColumn(final ShardingSphereTable table, final ShardingSphereColumn column) {
        if (null == table || null == column) {
            return false;
        }
        if (null != table.getName() && FirebirdBlobInfoRegistry.isBlobColumn(connectionSession.getCurrentDatabaseName(), getActualTableName(table.getName()), column.getName())) {
            return true;
        }
        return Types.BLOB == column.getDataType();
    }
    
    @HighFrequencyInvocation
    private String getActualTableName(final String logicTableName) {
        ShardingSphereDatabase database = ProxyContext.getInstance().getContextManager().getDatabase(connectionSession.getCurrentDatabaseName());
        for (DataNodeRuleAttribute each : database.getRuleMetaData().getAttributes(DataNodeRuleAttribute.class)) {
            Optional<String> actualTableName = each.findFirstActualTable(logicTableName);
            if (actualTableName.isPresent()) {
                return actualTableName.get();
            }
        }
        return logicTableName;
    }
    
    private Integer resolveBlobSubtype(final ShardingSphereTable table, final ShardingSphereColumn column) {
        OptionalInt subtype = FirebirdBlobInfoRegistry.findBlobSubtype(connectionSession.getCurrentDatabaseName(), getActualTableName(table.getName()), column.getName());
        return subtype.isPresent() ? subtype.getAsInt() : null;
    }
    
    @Nullable
    private Integer resolveColumnLength(final ShardingSphereTable table, final ShardingSphereColumn column) {
        if (null == table || null == column || !isDynamicLengthType(column.getDataType())) {
            return null;
        }
        OptionalInt columnSize = FirebirdNonFixedLengthColumnSizeRegistry.findColumnSize(connectionSession.getCurrentDatabaseName(), table.getName(), column.getName());
        return columnSize.isPresent() ? columnSize.getAsInt() : null;
    }
    
    private boolean isDynamicLengthType(final int dataType) {
        switch (dataType) {
            case Types.CHAR:
            case Types.NCHAR:
            case Types.VARCHAR:
            case Types.NVARCHAR:
            case Types.LONGVARCHAR:
            case Types.LONGNVARCHAR:
            case Types.BINARY:
            case Types.VARBINARY:
                return true;
            default:
                return false;
        }
    }
}
