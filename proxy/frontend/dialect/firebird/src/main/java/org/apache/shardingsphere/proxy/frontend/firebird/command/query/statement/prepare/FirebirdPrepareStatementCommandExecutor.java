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
import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.database.connector.core.metadata.database.datatype.DataTypeRegistry;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.connector.firebird.metadata.data.FirebirdBlobInfoRegistry;
import org.apache.shardingsphere.database.connector.firebird.metadata.data.FirebirdNonFixedLengthColumnSizeRegistry;
import org.apache.shardingsphere.database.connector.firebird.metadata.data.FirebirdNonFixedLengthColumnSizeRegistry.NumericColumn;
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
import org.apache.shardingsphere.sql.parser.statement.core.extractor.ExpressionExtractor;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.ReturningSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.assignment.ColumnAssignmentSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.combine.CombineSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.BetweenExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.BinaryOperationExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExistsSubqueryExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.FunctionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.InExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ListExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.NotExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.LiteralExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.ParameterMarkerExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.subquery.SubqueryExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.AggregationProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ExpressionProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.SubqueryProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.ExpressionOrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.OrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.predicate.WhereSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.DataTypeLengthSegment;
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

import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Firebird prepare transaction command executor.
 */
@RequiredArgsConstructor
public final class FirebirdPrepareStatementCommandExecutor implements CommandExecutor {
    
    private static final ShardingSphereTable LITERAL_TABLE = new ShardingSphereTable(null, Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
    
    private static final Pattern BLOB_SUB_TYPE = Pattern.compile("^BLOB (?:SUB_TYPE |\\(\\d*,)(-?\\d+|[A-Z_]+)");
    
    private static final List<String> BLOB_SUB_TYPES = Arrays.asList("BINARY", "TEXT", "BLR", "ACL", "RANGES", "SUMMARY", "FORMAT", "TRANSACTION_DESCRIPTION", "EXTERNAL_FILE_DESCRIPTION");
    
    private static final int FLOAT_PRECISION = 24;
    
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
        Collection<DatabasePacket> result = createResponse(sqlStatementContext, serverPreparedStatement);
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
    
    private Collection<DatabasePacket> createResponse(final SQLStatementContext sqlStatementContext, final FirebirdServerPreparedStatement serverPreparedStatement) {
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
                        serverPreparedStatement.getParameterColumns().addAll(returnPacket.getDescribeBind());
                    } else {
                        skipDescribe();
                    }
                    break;
                default:
                    throw new DatabaseProtocolException("Unknown statement info request type %d", packet.getCurrentItem());
            }
        }
        if (statementType.isBindDescribable() && serverPreparedStatement.getParameterColumns().isEmpty() && !sqlStatementContext.getSqlStatement().getParameterMarkers().isEmpty()) {
            Supplier<ShardingSphereDatabase> database = Suppliers.memoize(() -> ProxyContext.getInstance().getContextManager().getDatabase(connectionSession.getCurrentDatabaseName()));
            Supplier<Optional<ShardingSphereSchema>> schema = Suppliers.memoize(() -> database.get().findDefaultSchema());
            processParameters(sqlStatementContext, database, schema, serverPreparedStatement.getParameterColumns(), Collections.emptyList());
        }
        return Collections.singleton(new FirebirdGenericResponsePacket().setData(returnPacket));
    }
    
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
    
    private void skipDescribe() {
        while (packet.getCurrentItem() != FirebirdSQLInfoPacketType.DESCRIBE_END) {
            packet.nextItem();
        }
    }
    
    private void processDescribe(final SQLStatementContext sqlStatementContext, final Collection<FirebirdReturnColumnPacket> describeColumns, final boolean returnAll) {
        // TODO add exception if the first item is not DESCRIBE_VARS
        packet.nextItem();
        Collection<FirebirdSQLInfoPacketType> requestedItems = new LinkedList<>();
        while (packet.nextItem()) {
            requestedItems.add(packet.getCurrentItem());
            if (packet.getCurrentItem() == FirebirdSQLInfoPacketType.DESCRIBE_END) {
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
    
    private void processReturnValues(final SQLStatementContext sqlStatementContext, final Supplier<ShardingSphereDatabase> database,
                                     final Supplier<Optional<ShardingSphereSchema>> schema, final Collection<FirebirdReturnColumnPacket> describeColumns,
                                     final Collection<FirebirdSQLInfoPacketType> requestedItems) {
        int columnCount = 0;
        for (Projection each : getProjections(sqlStatementContext, database, schema)) {
            if (each instanceof ColumnProjection) {
                String tableName = ((ColumnProjection) each).getOriginalTable().getValue();
                ShardingSphereTable table = getTable(tableName.isEmpty() ? getTableNames(sqlStatementContext).iterator().next() : tableName, database, schema);
                ShardingSphereColumn column = table.getColumn(((ColumnProjection) each).getOriginalColumn().getValue());
                processColumn(describeColumns, requestedItems, table, column, ((ColumnProjection) each).getOwner().orElse(null), each.getAlias().orElse(null), ++columnCount);
            } else if (each instanceof ExpressionProjection) {
                processExpressionProjection((ExpressionProjection) each, describeColumns, requestedItems, ++columnCount);
            } else if (each instanceof AggregationProjection) {
                String functionName = ((AggregationProjection) each).getType().name();
                processCustomColumn(null, functionName, each.getAlias().orElse(null), getFunctionType(functionName), describeColumns, requestedItems, ++columnCount);
            } else if (each instanceof SubqueryProjection) {
                SubqueryProjection subquery = (SubqueryProjection) each;
                processCustomColumn(null, subquery.getColumnName(), subquery.getAlias().orElse(null), Types.INTEGER, describeColumns, requestedItems, ++columnCount);
            }
        }
    }
    
    private Collection<Projection> getProjections(final SQLStatementContext sqlStatementContext, final Supplier<ShardingSphereDatabase> database,
                                                  final Supplier<Optional<ShardingSphereSchema>> schema) {
        if (sqlStatementContext instanceof SelectStatementContext) {
            SelectStatementContext selectStatementContext = (SelectStatementContext) sqlStatementContext;
            if (!(selectStatementContext.getSqlStatement().getFrom().orElse(null) instanceof SubqueryTableSegment)
                    && selectStatementContext.getProjectionsContext().containsUnexpandedShorthandProjection()) {
                return resolveUnexpandedShorthandProjections(selectStatementContext, database, schema);
            }
            if (selectStatementContext.getSubqueryContexts().isEmpty() || !(selectStatementContext.getSqlStatement().getFrom().orElse(null) instanceof SubqueryTableSegment)) {
                return selectStatementContext.getProjectionsContext().getExpandProjections();
            }
            Collection<Projection> result = new LinkedList<>();
            for (SelectStatementContext each : selectStatementContext.getSubqueryContexts().values()) {
                result.addAll(each.getProjectionsContext().getExpandProjections());
            }
            return result;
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
        Optional<IdentifierValue> owner = projection.getOwner();
        for (String tableName : getTableNames(sqlStatementContext)) {
            if (sqlStatementContext instanceof SelectStatementContext && owner.isPresent() && !owner.get().getValue().equalsIgnoreCase(tableName)
                    && !isAliasOf(owner.get().getValue(), tableName, sqlStatementContext)) {
                continue;
            }
            ShardingSphereTable table = getTable(tableName, database, schema);
            table.getAllColumns().forEach(each -> {
                ColumnSegmentBoundInfo info = new ColumnSegmentBoundInfo(null, new IdentifierValue(table.getName()), new IdentifierValue(each.getName()), TableSourceType.PHYSICAL_TABLE);
                result.add(new ColumnProjection(null, new IdentifierValue(each.getName()), null, sqlStatementContext.getSqlStatement().getDatabaseType(), null, null, info));
            });
        }
        return result;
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
    
    @HighFrequencyInvocation
    private void processParameters(final SQLStatementContext sqlStatementContext, final Supplier<ShardingSphereDatabase> database, final Supplier<Optional<ShardingSphereSchema>> schema,
                                   final Collection<FirebirdReturnColumnPacket> describeColumns, final Collection<FirebirdSQLInfoPacketType> requestedItems) {
        Map<Integer, FirebirdReturnColumnPacket> params = findExpressionParameters(sqlStatementContext, requestedItems);
        if (sqlStatementContext instanceof InsertStatementContext) {
            processInsertStatement((InsertStatementContext) sqlStatementContext, database, schema, describeColumns, requestedItems, params);
            return;
        }
        Map<Integer, ColumnSegment> affectedColumns = findAffectedColumns(sqlStatementContext);
        int parametersCount = sqlStatementContext.getSqlStatement().getParameterMarkers().size();
        for (int i = 0; i < parametersCount; i++) {
            FirebirdReturnColumnPacket parameter = params.get(i);
            if (null != parameter) {
                describeColumns.add(parameter);
                continue;
            }
            ColumnSegment columnSegment = affectedColumns.get(i);
            if (null == columnSegment) {
                describeColumns.add(createParameter(requestedItems, i, Types.VARCHAR, null));
                continue;
            }
            ShardingSphereTable table = getTable(columnSegment.getColumnBoundInfo().getOriginalTable().getValue(), database, schema);
            ShardingSphereColumn column = table.getColumn(columnSegment.getColumnBoundInfo().getOriginalColumn().getValue());
            processColumn(describeColumns, requestedItems, table, column, columnSegment.getOwner().map(OwnerSegment::getIdentifier).orElse(null), columnSegment.getIdentifier(), i + 1);
        }
    }
    
    private Map<Integer, FirebirdReturnColumnPacket> findExpressionParameters(final SQLStatementContext sqlStatementContext, final Collection<FirebirdSQLInfoPacketType> requestedItems) {
        Map<Integer, FirebirdReturnColumnPacket> result = new HashMap<>(sqlStatementContext.getSqlStatement().getParameterMarkers().size(), 1F);
        if (sqlStatementContext instanceof InsertStatementContext) {
            for (InsertValueContext each : ((InsertStatementContext) sqlStatementContext).getInsertValueContexts()) {
                each.getValueExpressions().forEach(value -> findExpressionParameters(value, requestedItems, result));
            }
        }
        if (sqlStatementContext instanceof UpdateStatementContext) {
            for (ColumnAssignmentSegment each : ((UpdateStatementContext) sqlStatementContext).getSqlStatement().getSetAssignment().getAssignments()) {
                findExpressionParameters(each.getValue(), requestedItems, result);
            }
        }
        if (sqlStatementContext instanceof WhereContextAvailable) {
            for (WhereSegment each : getWhereSegments((WhereContextAvailable) sqlStatementContext)) {
                findExpressionParameters(each.getExpr(), requestedItems, result);
            }
        }
        return result;
    }
    
    private void findExpressionParameters(final ExpressionSegment expression, final Collection<FirebirdSQLInfoPacketType> requestedItems, final Map<Integer, FirebirdReturnColumnPacket> params) {
        if (expression instanceof FunctionSegment) {
            FunctionSegment function = (FunctionSegment) expression;
            if ("CAST".equalsIgnoreCase(function.getFunctionName())) {
                findCastParameter(function, requestedItems, params);
            } else if ("COALESCE".equalsIgnoreCase(function.getFunctionName())) {
                findCoalesceParameters(function, requestedItems, params);
            }
            function.getParameters().forEach(each -> findExpressionParameters(each, requestedItems, params));
        } else if (expression instanceof BinaryOperationExpression) {
            findExpressionParameters(((BinaryOperationExpression) expression).getLeft(), requestedItems, params);
            findExpressionParameters(((BinaryOperationExpression) expression).getRight(), requestedItems, params);
        } else if (expression instanceof InExpression) {
            findExpressionParameters(((InExpression) expression).getLeft(), requestedItems, params);
            findExpressionParameters(((InExpression) expression).getRight(), requestedItems, params);
        } else if (expression instanceof ListExpression) {
            ((ListExpression) expression).getItems().forEach(each -> findExpressionParameters(each, requestedItems, params));
        } else if (expression instanceof BetweenExpression) {
            BetweenExpression between = (BetweenExpression) expression;
            findExpressionParameters(between.getLeft(), requestedItems, params);
            findExpressionParameters(between.getBetweenExpr(), requestedItems, params);
            findExpressionParameters(between.getAndExpr(), requestedItems, params);
        } else if (expression instanceof NotExpression) {
            findExpressionParameters(((NotExpression) expression).getExpression(), requestedItems, params);
        } else if (expression instanceof AggregationProjectionSegment) {
            ((AggregationProjectionSegment) expression).getParameters().forEach(each -> findExpressionParameters(each, requestedItems, params));
        } else if (expression instanceof SubqueryExpressionSegment) {
            findSubqueryParameters(((SubqueryExpressionSegment) expression).getSubquery().getSelect(), requestedItems, params);
        } else if (expression instanceof ExistsSubqueryExpression) {
            findSubqueryParameters(((ExistsSubqueryExpression) expression).getSubquery().getSelect(), requestedItems, params);
        }
    }
    
    private void findCastParameter(final FunctionSegment function, final Collection<FirebirdSQLInfoPacketType> requestedItems, final Map<Integer, FirebirdReturnColumnPacket> params) {
        if (2 != function.getParameters().size()) {
            return;
        }
        Iterator<ExpressionSegment> args = function.getParameters().iterator();
        ExpressionSegment source = args.next();
        ExpressionSegment target = args.next();
        if (!(source instanceof ParameterMarkerExpressionSegment) || !(target instanceof DataTypeSegment)) {
            return;
        }
        int index = ((ParameterMarkerExpressionSegment) source).getParameterMarkerIndex();
        DataTypeSegment castType = (DataTypeSegment) target;
        String typeName = castType.getDataTypeName().toUpperCase(Locale.ENGLISH);
        if ("BLOB".equals(typeName) || typeName.startsWith("BLOB ")) {
            params.put(index, createParameter(requestedItems, index, Types.BLOB, null, getBlobSubType(typeName), 0));
            return;
        }
        int charsetIndex = typeName.indexOf(" CHARACTER SET ");
        String name = -1 == charsetIndex ? typeName : typeName.substring(0, charsetIndex);
        int dataType = getCastType(name, typeName.endsWith(" CHARACTER SET OCTETS"), castType);
        if (Types.NULL == dataType) {
            return;
        }
        if (Types.NUMERIC == dataType || Types.DECIMAL == dataType) {
            int precision = castType.getDataTypeLength().map(DataTypeLengthSegment::getPrecision).orElse("INT128".equals(name) ? 38 : 9);
            int scale = castType.getDataTypeLength().flatMap(DataTypeLengthSegment::getScale).orElse(0);
            params.put(index, createParameter(requestedItems, index, dataType, precision, null, scale));
            return;
        }
        Integer length = castType.getDataTypeLength().map(DataTypeLengthSegment::getPrecision).orElse(Types.CHAR == dataType || Types.BINARY == dataType ? 1 : null);
        params.put(index, createParameter(requestedItems, index, dataType, length));
    }
    
    private int getBlobSubType(final String typeName) {
        Matcher matcher = BLOB_SUB_TYPE.matcher(typeName);
        if (!matcher.find()) {
            return typeName.contains(" CHARACTER") ? 1 : 0;
        }
        String subType = matcher.group(1);
        int index = BLOB_SUB_TYPES.indexOf(subType);
        return -1 == index ? Integer.parseInt(subType) : index;
    }
    
    private int getCastType(final String typeName, final boolean octets, final DataTypeSegment castType) {
        switch (typeName) {
            case "CHAR":
            case "CHARACTER":
            case "NCHAR":
            case "NATIONAL CHAR":
            case "NATIONAL CHARACTER":
                return octets ? Types.BINARY : Types.CHAR;
            case "VARCHAR":
            case "CHAR VARYING":
            case "CHARACTER VARYING":
            case "NATIONAL CHAR VARYING":
            case "NATIONAL CHARACTER VARYING":
                return octets ? Types.VARBINARY : Types.VARCHAR;
            case "VARBINARY":
                return Types.VARBINARY;
            case "DEC":
                return Types.DECIMAL;
            case "REAL":
                return Types.REAL;
            case "FLOAT":
                return castType.getDataTypeLength().map(DataTypeLengthSegment::getPrecision).orElse(0) > FLOAT_PRECISION ? Types.DOUBLE : Types.FLOAT;
            case "INT":
                return Types.INTEGER;
            case "SMALLINT":
            case "INTEGER":
            case "BIGINT":
            case "INT128":
            case "NUMERIC":
            case "DECIMAL":
            case "BOOLEAN":
            case "DOUBLE PRECISION":
            case "DATE":
            case "TIME":
            case "TIMESTAMP":
            case "TIME WITH TIME ZONE":
            case "TIMESTAMP WITH TIME ZONE":
                return DataTypeRegistry.getDataType("Firebird", typeName).orElse(Types.NULL);
            default:
                return Types.NULL;
        }
    }
    
    private FirebirdReturnColumnPacket createParameter(final Collection<FirebirdSQLInfoPacketType> requestedItems, final int index, final int dataType, @Nullable final Integer length) {
        return createParameter(requestedItems, index, dataType, length, null, 0);
    }
    
    private FirebirdReturnColumnPacket createParameter(final Collection<FirebirdSQLInfoPacketType> requestedItems, final int index, final int dataType, @Nullable final Integer length,
                                                       @Nullable final Integer blobSubType, final int scale) {
        ShardingSphereColumn column = new ShardingSphereColumn(null, dataType, false, false, true, true, false, false);
        String owner = connectionSession.getConnectionContext().getGrantee().getUsername();
        return new FirebirdReturnColumnPacket(requestedItems, index + 1, LITERAL_TABLE, column, null, null, owner, length, Types.BLOB == dataType, blobSubType, scale);
    }
    
    private void findCoalesceParameters(final FunctionSegment function, final Collection<FirebirdSQLInfoPacketType> requestedItems, final Map<Integer, FirebirdReturnColumnPacket> params) {
        int dataType = Types.NULL;
        int length = 0;
        for (ExpressionSegment each : function.getParameters()) {
            if (each instanceof ParameterMarkerExpressionSegment) {
                continue;
            }
            if (!(each instanceof LiteralExpressionSegment)) {
                return;
            }
            Object value = ((LiteralExpressionSegment) each).getLiterals();
            if (null == value) {
                continue;
            }
            dataType = getCoalesceType(dataType, value);
            if (Types.NULL == dataType) {
                return;
            }
            if (value instanceof String) {
                length = Math.max(length, getStringLiteralLength((String) value));
            }
        }
        if (Types.NULL != dataType) {
            addCoalesceParameters(function, requestedItems, params, dataType, Types.VARCHAR == dataType ? length : null);
        }
    }
    
    private int getCoalesceType(final int dataType, final Object value) {
        int result = value instanceof Boolean ? Types.BOOLEAN : getLiteralType(value);
        if (Types.NUMERIC == result) {
            return Types.NULL;
        }
        if (Types.NULL == dataType || dataType == result) {
            return result;
        }
        if (Types.INTEGER == dataType && Types.BIGINT == result || Types.BIGINT == dataType && Types.INTEGER == result) {
            return Types.BIGINT;
        }
        return Types.NULL;
    }
    
    private int getLiteralType(@Nullable final Object value) {
        if (value instanceof String) {
            return Types.VARCHAR;
        }
        if (value instanceof Integer) {
            return Types.INTEGER;
        }
        if (value instanceof Long) {
            return Types.BIGINT;
        }
        return value instanceof Number ? Types.NUMERIC : Types.NULL;
    }
    
    private int getStringLiteralLength(final String value) {
        String text = value.replace("''", "'");
        return text.codePointCount(0, text.length());
    }
    
    private void addCoalesceParameters(final FunctionSegment function, final Collection<FirebirdSQLInfoPacketType> requestedItems, final Map<Integer, FirebirdReturnColumnPacket> params,
                                       final int dataType, @Nullable final Integer length) {
        for (ExpressionSegment each : function.getParameters()) {
            if (each instanceof ParameterMarkerExpressionSegment) {
                int index = ((ParameterMarkerExpressionSegment) each).getParameterMarkerIndex();
                params.put(index, createParameter(requestedItems, index, dataType, length));
            }
        }
    }
    
    private void findSubqueryParameters(final SelectStatement select, final Collection<FirebirdSQLInfoPacketType> requestedItems, final Map<Integer, FirebirdReturnColumnPacket> params) {
        select.getWith().ifPresent(optional -> optional.getCommonTableExpressions().forEach(each -> findSubqueryParameters(each.getSubquery().getSelect(), requestedItems, params)));
        select.getOrderBy().ifPresent(optional -> findOrderParameters(optional.getOrderByItems(), requestedItems, params));
        CombineSegment combine = select.getCombine().orElse(null);
        if (null != combine) {
            findSubqueryParameters(combine.getLeft().getSelect(), requestedItems, params);
            findSubqueryParameters(combine.getRight().getSelect(), requestedItems, params);
            return;
        }
        for (ProjectionSegment each : select.getProjections().getProjections()) {
            if (each instanceof ExpressionProjectionSegment) {
                findExpressionParameters(((ExpressionProjectionSegment) each).getExpr(), requestedItems, params);
            } else if (each instanceof SubqueryProjectionSegment) {
                findSubqueryParameters(((SubqueryProjectionSegment) each).getSubquery().getSelect(), requestedItems, params);
            } else if (each instanceof AggregationProjectionSegment) {
                findExpressionParameters((AggregationProjectionSegment) each, requestedItems, params);
            }
        }
        select.getFrom().ifPresent(optional -> findTableParameters(optional, requestedItems, params));
        select.getWhere().ifPresent(optional -> findExpressionParameters(optional.getExpr(), requestedItems, params));
        select.getGroupBy().ifPresent(optional -> findOrderParameters(optional.getGroupByItems(), requestedItems, params));
        select.getHaving().ifPresent(optional -> findExpressionParameters(optional.getExpr(), requestedItems, params));
    }
    
    private void findOrderParameters(final Collection<OrderByItemSegment> items, final Collection<FirebirdSQLInfoPacketType> requestedItems, final Map<Integer, FirebirdReturnColumnPacket> params) {
        for (OrderByItemSegment each : items) {
            if (each instanceof ExpressionOrderByItemSegment) {
                findExpressionParameters(((ExpressionOrderByItemSegment) each).getExpr(), requestedItems, params);
            }
        }
    }
    
    private void findTableParameters(final TableSegment table, final Collection<FirebirdSQLInfoPacketType> requestedItems, final Map<Integer, FirebirdReturnColumnPacket> params) {
        if (table instanceof SubqueryTableSegment) {
            findSubqueryParameters(((SubqueryTableSegment) table).getSubquery().getSelect(), requestedItems, params);
        } else if (table instanceof JoinTableSegment) {
            JoinTableSegment join = (JoinTableSegment) table;
            findTableParameters(join.getLeft(), requestedItems, params);
            findTableParameters(join.getRight(), requestedItems, params);
            if (null != join.getCondition()) {
                findExpressionParameters(join.getCondition(), requestedItems, params);
            }
        }
    }
    
    private void processInsertStatement(final InsertStatementContext sqlStatementContext, final Supplier<ShardingSphereDatabase> database, final Supplier<Optional<ShardingSphereSchema>> schema,
                                        final Collection<FirebirdReturnColumnPacket> describeColumns, final Collection<FirebirdSQLInfoPacketType> requestedItems,
                                        final Map<Integer, FirebirdReturnColumnPacket> params) {
        Collection<String> tableNames = getTableNames(sqlStatementContext);
        Map<Integer, String> affectedColumns = new HashMap<>(sqlStatementContext.getSqlStatement().getParameterMarkers().size(), 1F);
        for (InsertValueContext context : sqlStatementContext.getInsertValueContexts()) {
            affectedColumns.putAll(processInsertValueContext(sqlStatementContext, context));
        }
        int parameterCount = sqlStatementContext.getSqlStatement().getParameterMarkers().size();
        int offset = 0;
        for (String each : tableNames) {
            ShardingSphereTable table = getTable(each, database, schema);
            describeInsertParameters(table, describeColumns, requestedItems, params, affectedColumns, parameterCount, offset);
            offset += parameterCount;
        }
    }
    
    private Map<Integer, String> processInsertValueContext(final InsertStatementContext context, final InsertValueContext valueContext) {
        Map<Integer, String> result = new HashMap<>(valueContext.getParameterMarkerExpressions().size(), 1F);
        for (int i = 0; i < valueContext.getValueExpressions().size(); i++) {
            if (valueContext.getValueExpressions().get(i) instanceof ParameterMarkerExpressionSegment) {
                result.put(((ParameterMarkerExpressionSegment) valueContext.getValueExpressions().get(i)).getParameterMarkerIndex(), context.getColumnNames().get(i));
            }
        }
        return result;
    }
    
    private Collection<String> getTableNames(final SQLStatementContext sqlStatementContext) {
        TablesContext tablesContext = sqlStatementContext.getTablesContext();
        return null == tablesContext ? Collections.emptyList() : tablesContext.getTableNames();
    }
    
    private void describeInsertParameters(final ShardingSphereTable table, final Collection<FirebirdReturnColumnPacket> describeColumns, final Collection<FirebirdSQLInfoPacketType> requestedItems,
                                          final Map<Integer, FirebirdReturnColumnPacket> params, final Map<Integer, String> affectedColumns, final int parameterCount, final int offset) {
        for (int i = 0; i < parameterCount; i++) {
            FirebirdReturnColumnPacket parameter = params.get(i);
            if (null != parameter) {
                describeColumns.add(parameter);
                continue;
            }
            String columnName = affectedColumns.get(i);
            if (null == columnName) {
                describeColumns.add(createParameter(requestedItems, offset + i, Types.VARCHAR, null));
                continue;
            }
            ShardingSphereColumn column = table.getColumn(columnName);
            processColumn(describeColumns, requestedItems, table, column, null, null, offset + i + 1);
        }
    }
    
    private Map<Integer, ColumnSegment> findAffectedColumns(final SQLStatementContext sqlStatementContext) {
        Map<Integer, ColumnSegment> result = new HashMap<>(sqlStatementContext.getSqlStatement().getParameterMarkers().size(), 1F);
        if (sqlStatementContext instanceof UpdateStatementContext) {
            for (ColumnAssignmentSegment segment : ((UpdateStatementContext) sqlStatementContext).getSqlStatement().getSetAssignment().getAssignments()) {
                if (segment.getValue() instanceof ParameterMarkerExpressionSegment) {
                    result.put(((ParameterMarkerExpressionSegment) segment.getValue()).getParameterMarkerIndex(), segment.getColumns().get(0));
                } else {
                    processExpr(segment.getValue(), result);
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
    
    private boolean processExpr(final ExpressionSegment expr, final Map<Integer, ColumnSegment> affectedColumns) {
        if (expr instanceof FunctionSegment && "coalesce".equalsIgnoreCase(((FunctionSegment) expr).getFunctionName())) {
            Optional<ColumnSegment> column = findCoalesceColumn((FunctionSegment) expr);
            if (column.isPresent()) {
                for (ParameterMarkerExpressionSegment each : ExpressionExtractor.getParameterMarkerExpressions(Collections.singleton(expr))) {
                    affectedColumns.put(each.getParameterMarkerIndex(), column.get());
                }
            }
            return false;
        }
        if (!(expr instanceof BinaryOperationExpression)) {
            return expr instanceof ParameterMarkerExpressionSegment;
        }
        BinaryOperationExpression binary = (BinaryOperationExpression) expr;
        boolean leftIsParam = processExpr(binary.getLeft(), affectedColumns);
        boolean rightIsParam = processExpr(binary.getRight(), affectedColumns);
        if (rightIsParam && binary.getLeft() instanceof ColumnSegment) {
            affectedColumns.put(((ParameterMarkerExpressionSegment) binary.getRight()).getParameterMarkerIndex(), (ColumnSegment) binary.getLeft());
        } else if (leftIsParam && binary.getRight() instanceof ColumnSegment) {
            affectedColumns.put(((ParameterMarkerExpressionSegment) binary.getLeft()).getParameterMarkerIndex(), (ColumnSegment) binary.getRight());
        }
        return false;
    }
    
    private Optional<ColumnSegment> findCoalesceColumn(final FunctionSegment function) {
        ColumnSegment result = null;
        for (ExpressionSegment each : function.getParameters()) {
            if (each instanceof ColumnSegment) {
                ColumnSegment column = (ColumnSegment) each;
                if (null != result && (!result.getColumnBoundInfo().getOriginalTable().getValue().equals(column.getColumnBoundInfo().getOriginalTable().getValue())
                        || !result.getColumnBoundInfo().getOriginalColumn().getValue().equals(column.getColumnBoundInfo().getOriginalColumn().getValue()))) {
                    return Optional.empty();
                }
                result = column;
            } else if (!(each instanceof ParameterMarkerExpressionSegment)) {
                return Optional.empty();
            }
        }
        return Optional.ofNullable(result);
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
        selectStatement.getCombine().ifPresent(combine -> {
            appendBranchWhereSegments(combine.getLeft().getSelect(), whereSegments);
            appendBranchWhereSegments(combine.getRight().getSelect(), whereSegments);
        });
    }
    
    private void appendBranchWhereSegments(final SelectStatement branch, final Collection<WhereSegment> whereSegments) {
        branch.getWhere().filter(whereSegment -> !whereSegments.contains(whereSegment)).ifPresent(whereSegments::add);
        appendCombineWhereSegments(branch, whereSegments);
    }
    
    private void processExpressionProjection(final ExpressionProjection expr, final Collection<FirebirdReturnColumnPacket> describeColumns, final Collection<FirebirdSQLInfoPacketType> requestedItems,
                                             final int columnCount) {
        ExpressionSegment exprSegment = expr.getExpressionSegment().getExpr();
        if (exprSegment instanceof FunctionSegment) {
            String functionName = ((FunctionSegment) exprSegment).getFunctionName();
            processCustomColumn(null, functionName, expr.getAlias().orElse(null), getFunctionType(functionName), describeColumns, requestedItems, columnCount);
        } else if (exprSegment instanceof BinaryOperationExpression) {
            String operationName = getOperationName(((BinaryOperationExpression) exprSegment).getOperator());
            int operationType = getOperationType(((BinaryOperationExpression) exprSegment).getOperator());
            processCustomColumn(null, operationName, expr.getAlias().orElse(null), operationType, describeColumns, requestedItems, columnCount);
        } else if (exprSegment instanceof LiteralExpressionSegment) {
            Object value = ((LiteralExpressionSegment) exprSegment).getLiterals();
            processLiteralColumn(value, expr.getAlias().orElse(null), getLiteralType(value), describeColumns, requestedItems, columnCount);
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
                return Types.BIGINT;
            case "current_timestamp":
                return Types.TIMESTAMP;
            default:
                return Types.INTEGER;
        }
    }
    
    private String getOperationName(final String operationType) {
        return "||".equals(operationType) ? "CONCATENATION" : operationType;
    }
    
    private int getOperationType(final String operationType) {
        return "||".equals(operationType) ? Types.VARCHAR : Types.INTEGER;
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
        String actualTableName = null == table.getName() ? null : getActualTableName(table.getName());
        String databaseName = connectionSession.getCurrentDatabaseName();
        boolean blobColumn = Types.BLOB == column.getDataType() || null != actualTableName && FirebirdBlobInfoRegistry.isBlobColumn(databaseName, actualTableName, column.getName());
        Integer blobSubtype = blobColumn && null != actualTableName ? resolveBlobSubtype(actualTableName, column) : null;
        Optional<NumericColumn> numeric = blobColumn || null == actualTableName ? Optional.empty() : findNumericColumn(actualTableName, column);
        Integer length = blobColumn ? null : numeric.map(NumericColumn::getPrecision).orElseGet(() -> resolveColumnLength(table, column));
        int scale = numeric.map(NumericColumn::getScale).orElse(0);
        describeColumns.add(new FirebirdReturnColumnPacket(requestedItems, idx, table, column, tableAliasString, columnAliasString, owner, length, blobColumn, blobSubtype, scale));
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
    
    @Nullable
    private Integer resolveBlobSubtype(final String actualTableName, final ShardingSphereColumn column) {
        OptionalInt subtype = FirebirdBlobInfoRegistry.findBlobSubtype(connectionSession.getCurrentDatabaseName(), actualTableName, column.getName());
        return subtype.isPresent() ? subtype.getAsInt() : null;
    }
    
    private Optional<NumericColumn> findNumericColumn(final String actualTableName, final ShardingSphereColumn column) {
        return Types.NUMERIC == column.getDataType() || Types.DECIMAL == column.getDataType()
                ? FirebirdNonFixedLengthColumnSizeRegistry.findNumericColumn(connectionSession.getCurrentDatabaseName(), actualTableName, column.getName())
                : Optional.empty();
    }
    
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
