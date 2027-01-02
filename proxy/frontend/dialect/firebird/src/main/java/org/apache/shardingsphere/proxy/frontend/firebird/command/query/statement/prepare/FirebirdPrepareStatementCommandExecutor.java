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
import com.google.common.collect.Maps;
import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.database.connector.core.metadata.database.enums.QuoteCharacter;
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
import org.apache.shardingsphere.sql.parser.statement.core.enums.AggregationType;
import org.apache.shardingsphere.sql.parser.statement.core.enums.TableSourceType;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.ReturningSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.assignment.ColumnAssignmentSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.combine.CombineSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.BinaryOperationExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.FunctionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.complex.CommonTableExpressionSegment;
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
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.AliasAvailable;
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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Supplier;

/**
 * Firebird prepare transaction command executor.
 */
@RequiredArgsConstructor
public final class FirebirdPrepareStatementCommandExecutor implements CommandExecutor {
    
    private static final ShardingSphereTable LITERAL_TABLE = new ShardingSphereTable(null, Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
    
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
    
    @HighFrequencyInvocation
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
        int columnCount = 0;
        List<UnionColumn> unionColumns = Collections.emptyList();
        if (sqlStatementContext instanceof SelectStatementContext && ((SelectStatementContext) sqlStatementContext).isContainsCombine()) {
            SelectStatement statement = ((SelectStatementContext) sqlStatementContext).getSqlStatement();
            UnionTypeResolver resolver = new UnionTypeResolver(schema);
            unionColumns = resolver.resolve(statement);
            if (resolver.hasDerivedIntegerColumns(statement, unionColumns)) {
                for (UnionColumn each : unionColumns) {
                    processCustomColumn(null, each.name, null, each.type, describeColumns, requestedItems, ++columnCount);
                }
                return;
            }
        }
        for (Projection each : getProjections(sqlStatementContext, database, schema)) {
            int unionType = columnCount < unionColumns.size() ? unionColumns.get(columnCount).type : Types.OTHER;
            if (each instanceof ColumnProjection) {
                String tableName = ((ColumnProjection) each).getOriginalTable().getValue();
                ShardingSphereTable table = getTable(tableName.isEmpty() ? getTableNames(sqlStatementContext).iterator().next() : tableName, database, schema);
                ShardingSphereColumn column = table.getColumn(((ColumnProjection) each).getOriginalColumn().getValue());
                int type = getUnionType(column.getDataType(), unionType);
                if (type != column.getDataType()) {
                    column = new ShardingSphereColumn(column.getName(), type, column.isPrimaryKey(), column.isGenerated(), column.isCaseSensitive(), column.isVisible(), column.isUnsigned(),
                            column.isNullable());
                }
                processColumn(describeColumns, requestedItems, table, column, ((ColumnProjection) each).getOwner().orElse(null), each.getAlias().orElse(null), ++columnCount);
            } else if (each instanceof ExpressionProjection) {
                processExpressionProjection((ExpressionProjection) each, describeColumns, requestedItems, unionType, ++columnCount);
            } else if (each instanceof AggregationProjection) {
                String functionName = ((AggregationProjection) each).getType().name();
                processCustomColumn(null, functionName, each.getAlias().orElse(null), getUnionType(getFunctionType(functionName), unionType), describeColumns, requestedItems, ++columnCount);
            } else if (each instanceof SubqueryProjection) {
                SubqueryProjection subquery = (SubqueryProjection) each;
                processCustomColumn(null, subquery.getColumnName(), subquery.getAlias().orElse(null), getUnionType(Types.INTEGER, unionType), describeColumns, requestedItems, ++columnCount);
            }
        }
    }
    
    private int getUnionType(final int type, final int unionType) {
        return Types.BIGINT == unionType && Types.INTEGER == type ? Types.BIGINT : type;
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
        for (String each : getShorthandTableNames(sqlStatementContext, projection)) {
            ShardingSphereTable table = getTable(each, database, schema);
            table.getAllColumns().forEach(column -> {
                ColumnSegmentBoundInfo info = new ColumnSegmentBoundInfo(null, new IdentifierValue(table.getName()), new IdentifierValue(column.getName()), TableSourceType.PHYSICAL_TABLE);
                result.add(new ColumnProjection(null, new IdentifierValue(column.getName()), null, sqlStatementContext.getSqlStatement().getDatabaseType(), null, null, info));
            });
        }
        return result;
    }
    
    private Collection<String> getShorthandTableNames(final SQLStatementContext sqlStatementContext, final ShorthandProjection projection) {
        Optional<IdentifierValue> owner = projection.getOwner();
        if (sqlStatementContext instanceof SelectStatementContext && ((SelectStatementContext) sqlStatementContext).isContainsCombine()) {
            SelectStatement first = getFirstSelect(((SelectStatementContext) sqlStatementContext).getSqlStatement());
            TableSegment table = UnionTypeResolver.findTable(first.getFrom().orElse(null), owner.map(UnionTypeResolver::normalize).orElse(""));
            Collection<String> result = new LinkedList<>();
            collectTableNames(table, result);
            return result;
        }
        Collection<String> tableNames = getTableNames(sqlStatementContext);
        if (!(sqlStatementContext instanceof SelectStatementContext) || !owner.isPresent()) {
            return tableNames;
        }
        String name = owner.get().getValue();
        Collection<String> result = new LinkedList<>();
        for (String each : tableNames) {
            if (name.equalsIgnoreCase(each) || isAliasOf(name, each, sqlStatementContext)) {
                result.add(each);
            }
        }
        return result;
    }
    
    private static SelectStatement getFirstSelect(final SelectStatement statement) {
        SelectStatement result = statement;
        while (result.getCombine().isPresent()) {
            result = result.getCombine().get().getLeft().getSelect();
        }
        return result;
    }
    
    private void collectTableNames(@Nullable final TableSegment table, final Collection<String> tableNames) {
        if (table instanceof JoinTableSegment) {
            JoinTableSegment join = (JoinTableSegment) table;
            collectTableNames(join.getLeft(), tableNames);
            collectTableNames(join.getRight(), tableNames);
        } else if (table instanceof SimpleTableSegment) {
            tableNames.add(((SimpleTableSegment) table).getTableName().getIdentifier().getValue());
        }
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
    
    private void processExpressionProjection(final ExpressionProjection expr, final Collection<FirebirdReturnColumnPacket> describeColumns, final Collection<FirebirdSQLInfoPacketType> requestedItems,
                                             final int unionType, final int columnCount) {
        ExpressionSegment exprSegment = expr.getExpressionSegment().getExpr();
        if (exprSegment instanceof FunctionSegment) {
            String functionName = ((FunctionSegment) exprSegment).getFunctionName();
            int type = getUnionFunctionType(functionName, unionType);
            processCustomColumn(null, functionName, expr.getAlias().orElse(null), type, describeColumns, requestedItems, columnCount);
        } else if (exprSegment instanceof BinaryOperationExpression) {
            String operationName = getOperationName(((BinaryOperationExpression) exprSegment).getOperator());
            int operationType = getUnionType(getOperationType(((BinaryOperationExpression) exprSegment).getOperator()), unionType);
            processCustomColumn(null, operationName, expr.getAlias().orElse(null), operationType, describeColumns, requestedItems, columnCount);
        } else if (exprSegment instanceof LiteralExpressionSegment) {
            Object value = ((LiteralExpressionSegment) exprSegment).getLiterals();
            int type = Types.NULL;
            if (value instanceof String) {
                type = Types.VARCHAR;
            } else if (value instanceof Integer) {
                type = Types.INTEGER;
            } else if (value instanceof Long) {
                type = Types.BIGINT;
            } else if (value instanceof Number) {
                type = Types.NUMERIC;
            }
            processLiteralColumn(value, expr.getAlias().orElse(null), getUnionType(type, unionType), describeColumns, requestedItems, columnCount);
        }
    }
    
    private int getUnionFunctionType(final String functionName, final int unionType) {
        if ("COALESCE".equalsIgnoreCase(functionName) && (Types.INTEGER == unionType || Types.BIGINT == unionType)) {
            return unionType;
        }
        return getUnionType(getFunctionType(functionName), unionType);
    }
    
    private static int getFunctionType(final String functionName) {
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
    
    @HighFrequencyInvocation
    @RequiredArgsConstructor
    private static final class UnionTypeResolver {
        
        private static final UnionColumn UNRESOLVED = new UnionColumn("", Types.OTHER);
        
        private final Supplier<Optional<ShardingSphereSchema>> schema;
        
        private final Deque<TableSegment> scopes = new ArrayDeque<>();
        
        private Map<String, Map<String, UnionColumn>> commonTables = Collections.emptyMap();
        
        private final Map<TableSegment, Map<String, UnionColumn>> derivedTables = new IdentityHashMap<>();
        
        private List<UnionColumn> resolve(final SelectStatement statement) {
            if (!statement.getWith().isPresent()) {
                return resolveProjections(statement);
            }
            Map<String, Map<String, UnionColumn>> parent = commonTables;
            commonTables = new HashMap<>(parent);
            try {
                for (CommonTableExpressionSegment each : statement.getWith().get().getCommonTableExpressions()) {
                    String name = normalize(each.getAlias().get());
                    commonTables.put(name, Collections.emptyMap());
                    commonTables.put(name, resolveDerivedColumns(each.getSubquery().getSelect(), each.getColumns()));
                }
                return resolveProjections(statement);
            } finally {
                commonTables = parent;
            }
        }
        
        private List<UnionColumn> resolveProjections(final SelectStatement statement) {
            if (statement.getCombine().isPresent()) {
                CombineSegment combine = statement.getCombine().get();
                List<UnionColumn> result = resolve(combine.getLeft().getSelect());
                List<UnionColumn> right = resolve(combine.getRight().getSelect());
                alignShorthand(right, result.size());
                for (int i = 0; i < Math.min(result.size(), right.size()); i++) {
                    if (Types.BIGINT == right.get(i).type && Types.BIGINT != result.get(i).type) {
                        result.set(i, new UnionColumn(result.get(i).name, Types.BIGINT));
                    }
                }
                return result;
            }
            statement.getFrom().ifPresent(optional -> {
                resolveDerivedTables(optional);
                scopes.push(optional);
            });
            List<UnionColumn> result = new ArrayList<>(statement.getProjections().getProjections().size());
            for (ProjectionSegment each : statement.getProjections().getProjections()) {
                if (each instanceof ShorthandProjectionSegment) {
                    expandShorthand((ShorthandProjectionSegment) each, result);
                } else {
                    result.add(new UnionColumn(getColumnName(each), getProjectionType(each)));
                }
            }
            statement.getFrom().ifPresent(optional -> scopes.pop());
            return result;
        }
        
        private void alignShorthand(final List<UnionColumn> columns, final int width) {
            int first = columns.indexOf(UNRESOLVED);
            if (first < 0) {
                return;
            }
            int last = columns.lastIndexOf(UNRESOLVED);
            columns.subList(first, last + 1).clear();
            if (width > columns.size()) {
                columns.addAll(first, Collections.nCopies(width - columns.size(), UNRESOLVED));
            }
        }
        
        private static String normalize(final IdentifierValue identifier) {
            return QuoteCharacter.NONE == identifier.getQuoteCharacter() ? identifier.getValue().toUpperCase(Locale.ENGLISH) : identifier.getValue();
        }
        
        private Map<String, UnionColumn> resolveDerivedColumns(final SelectStatement statement, final Collection<ColumnSegment> columns) {
            Collection<UnionColumn> projections = resolve(statement);
            Map<String, UnionColumn> result = Maps.newLinkedHashMapWithExpectedSize(projections.size());
            Iterator<ColumnSegment> aliases = columns.iterator();
            for (UnionColumn each : projections) {
                UnionColumn column = aliases.hasNext() ? new UnionColumn(normalize(aliases.next().getIdentifier()), each.type) : each;
                result.put(column.name, column);
            }
            return result;
        }
        
        private void resolveDerivedTables(final TableSegment table) {
            if (table instanceof JoinTableSegment) {
                resolveDerivedTables(((JoinTableSegment) table).getLeft());
                resolveDerivedTables(((JoinTableSegment) table).getRight());
            } else if (table instanceof SubqueryTableSegment) {
                SubqueryTableSegment subquery = (SubqueryTableSegment) table;
                derivedTables.put(table, resolveDerivedColumns(subquery.getSubquery().getSelect(), subquery.getColumns()));
            } else if (table instanceof SimpleTableSegment && !commonTables.isEmpty()) {
                Map<String, UnionColumn> columns = commonTables.get(normalize(((SimpleTableSegment) table).getTableName().getIdentifier()));
                if (null != columns) {
                    derivedTables.put(table, columns);
                }
            }
        }
        
        private void expandShorthand(final ShorthandProjectionSegment shorthand, final Collection<UnionColumn> projections) {
            String owner = shorthand.getOwner().map(optional -> normalize(optional.getIdentifier())).orElse("");
            TableSegment table = findTable(scopes.peek(), owner);
            if (!shorthand.getActualProjectionSegments().isEmpty() && !hasDerivedTable(table)) {
                for (ProjectionSegment each : shorthand.getActualProjectionSegments()) {
                    projections.add(new UnionColumn(getColumnName(each), getProjectionType(each)));
                }
                return;
            }
            expandTable(table, projections);
        }
        
        private void expandTable(@Nullable final TableSegment table, final Collection<UnionColumn> projections) {
            if (table instanceof JoinTableSegment) {
                JoinTableSegment join = (JoinTableSegment) table;
                if (join.isNatural() || !join.getUsing().isEmpty()) {
                    projections.add(UNRESOLVED);
                } else {
                    expandTable(join.getLeft(), projections);
                    expandTable(join.getRight(), projections);
                }
                return;
            }
            Map<String, UnionColumn> columns = derivedTables.get(table);
            if (null != columns) {
                projections.addAll(columns.isEmpty() ? Collections.singleton(UNRESOLVED) : columns.values());
                return;
            }
            ShardingSphereTable physical = findPhysicalTable(table);
            if (null == physical) {
                projections.add(UNRESOLVED);
                return;
            }
            for (ShardingSphereColumn each : physical.getAllColumns()) {
                projections.add(new UnionColumn(each.getName(), each.getDataType()));
            }
        }
        
        @Nullable
        private static TableSegment findTable(@Nullable final TableSegment table, final String owner) {
            if (null == table || owner.isEmpty()) {
                return table;
            }
            if (table instanceof JoinTableSegment) {
                JoinTableSegment join = (JoinTableSegment) table;
                TableSegment left = findTable(join.getLeft(), owner);
                return null == left ? findTable(join.getRight(), owner) : left;
            }
            if (table.getAlias().isPresent()) {
                return owner.equals(normalize(table.getAlias().get())) ? table : null;
            }
            return table instanceof SimpleTableSegment && owner.equals(normalize(((SimpleTableSegment) table).getTableName().getIdentifier())) ? table : null;
        }
        
        @Nullable
        private ShardingSphereTable findPhysicalTable(@Nullable final TableSegment table) {
            if (!(table instanceof SimpleTableSegment)) {
                return null;
            }
            String name = ((SimpleTableSegment) table).getTableName().getIdentifier().getValue();
            return schema.get().map(optional -> optional.getTable(name)).orElse(null);
        }
        
        private String getColumnName(final ProjectionSegment projection) {
            if (projection instanceof AliasAvailable && ((AliasAvailable) projection).getAlias().isPresent()) {
                return normalize(((AliasAvailable) projection).getAlias().get());
            }
            return projection instanceof ColumnProjectionSegment ? normalize(((ColumnProjectionSegment) projection).getColumn().getIdentifier()) : projection.getColumnLabel();
        }
        
        private int getProjectionType(final ProjectionSegment projection) {
            if (projection instanceof ColumnProjectionSegment) {
                return getColumnType(((ColumnProjectionSegment) projection).getColumn());
            }
            if (projection instanceof SubqueryProjectionSegment) {
                return getScalarType(((SubqueryProjectionSegment) projection).getSubquery().getSelect());
            }
            if (projection instanceof ExpressionProjectionSegment) {
                return getExpressionType(((ExpressionProjectionSegment) projection).getExpr());
            }
            return projection instanceof AggregationProjectionSegment ? getAggregateType((AggregationProjectionSegment) projection) : Types.OTHER;
        }
        
        private int getColumnType(final ColumnSegment column) {
            String owner = column.getOwner().map(optional -> normalize(optional.getIdentifier())).orElse("");
            for (TableSegment each : scopes) {
                TableSegment table = findTable(each, owner);
                if (null == table) {
                    continue;
                }
                OptionalInt type = findColumnType(table, column.getIdentifier());
                if (type.isPresent() || !owner.isEmpty()) {
                    return type.orElse(Types.OTHER);
                }
            }
            ColumnSegmentBoundInfo bound = column.getColumnBoundInfo();
            if (TableSourceType.PHYSICAL_TABLE != bound.getTableSourceType() || bound.getOriginalTable().getValue().isEmpty()) {
                return Types.OTHER;
            }
            return schema.get().map(optional -> optional.getTable(bound.getOriginalTable().getValue())).flatMap(table -> table.findColumn(bound.getOriginalColumn()))
                    .map(ShardingSphereColumn::getDataType).orElse(Types.OTHER);
        }
        
        private OptionalInt findColumnType(final TableSegment table, final IdentifierValue name) {
            if (table instanceof JoinTableSegment) {
                JoinTableSegment join = (JoinTableSegment) table;
                OptionalInt left = findColumnType(join.getLeft(), name);
                OptionalInt right = findColumnType(join.getRight(), name);
                if (left.isPresent() && right.isPresent()) {
                    return OptionalInt.of(Types.OTHER);
                }
                return left.isPresent() ? left : right;
            }
            Map<String, UnionColumn> columns = derivedTables.get(table);
            if (null != columns) {
                UnionColumn column = columns.get(normalize(name));
                return null == column ? OptionalInt.empty() : OptionalInt.of(column.type);
            }
            ShardingSphereTable physical = findPhysicalTable(table);
            ShardingSphereColumn column = null == physical ? null : physical.getColumn(name);
            return null == column ? OptionalInt.empty() : OptionalInt.of(column.getDataType());
        }
        
        private int getScalarType(final SelectStatement statement) {
            List<UnionColumn> columns = resolve(statement);
            return columns.isEmpty() ? Types.OTHER : columns.get(0).type;
        }
        
        private int getExpressionType(final ExpressionSegment expression) {
            if (expression instanceof LiteralExpressionSegment) {
                Object value = ((LiteralExpressionSegment) expression).getLiterals();
                if (value instanceof Integer) {
                    return Types.INTEGER;
                }
                return value instanceof Long ? Types.BIGINT : Types.OTHER;
            }
            if (expression instanceof ColumnSegment) {
                return getColumnType((ColumnSegment) expression);
            }
            if (expression instanceof SubqueryExpressionSegment) {
                return getScalarType(((SubqueryExpressionSegment) expression).getSubquery().getSelect());
            }
            if (expression instanceof AggregationProjectionSegment) {
                return getAggregateType((AggregationProjectionSegment) expression);
            }
            if (expression instanceof FunctionSegment) {
                return getScalarFunctionType((FunctionSegment) expression);
            }
            return expression instanceof BinaryOperationExpression ? getArithmeticType((BinaryOperationExpression) expression) : Types.OTHER;
        }
        
        private int getArithmeticType(final BinaryOperationExpression binary) {
            String operator = binary.getOperator();
            if ("+".equals(operator) || "-".equals(operator) || "*".equals(operator) || "/".equals(operator)) {
                return isInteger(getExpressionType(binary.getLeft())) && isInteger(getExpressionType(binary.getRight())) ? Types.BIGINT : Types.OTHER;
            }
            return Types.OTHER;
        }
        
        private int getAggregateType(final AggregationProjectionSegment aggregate) {
            if (AggregationType.COUNT == aggregate.getType()) {
                return Types.BIGINT;
            }
            int result = getExpressionType(aggregate.getParameters().iterator().next());
            switch (aggregate.getType()) {
                case MIN:
                case MAX:
                    return result;
                case SUM:
                    return Types.INTEGER == result || Types.SMALLINT == result ? Types.BIGINT : Types.OTHER;
                case AVG:
                    return isInteger(result) ? Types.BIGINT : Types.OTHER;
                default:
                    return Types.OTHER;
            }
        }
        
        private boolean isInteger(final int type) {
            return Types.SMALLINT == type || Types.INTEGER == type || Types.BIGINT == type;
        }
        
        private int getScalarFunctionType(final FunctionSegment function) {
            Collection<ExpressionSegment> params = function.getParameters();
            switch (function.getFunctionName().toUpperCase(Locale.ENGLISH)) {
                case "CAST":
                    String target = Iterables.getLast(params).getText();
                    if ("BIGINT".equalsIgnoreCase(target)) {
                        return Types.BIGINT;
                    }
                    return "INTEGER".equalsIgnoreCase(target) || "INT".equalsIgnoreCase(target) ? Types.INTEGER : Types.OTHER;
                case "ABS":
                    return isInteger(getExpressionType(params.iterator().next())) ? Types.BIGINT : Types.OTHER;
                case "COALESCE":
                    return getCoalesceType(params);
                default:
                    return Types.BIGINT == getFunctionType(function.getFunctionName()) ? Types.BIGINT : Types.OTHER;
            }
        }
        
        private int getCoalesceType(final Collection<ExpressionSegment> params) {
            int result = Types.OTHER;
            for (ExpressionSegment each : params) {
                int type = getExpressionType(each);
                if (Types.BIGINT == type) {
                    return Types.BIGINT;
                }
                if (Types.INTEGER == type) {
                    result = type;
                }
            }
            return result;
        }
        
        private boolean hasDerivedIntegerColumns(final SelectStatement statement, final Collection<UnionColumn> columns) {
            if (derivedTables.isEmpty()) {
                return false;
            }
            SelectStatement first = getFirstSelect(statement);
            if (columns.isEmpty() || !first.getFrom().filter(this::hasDerivedTable).isPresent()) {
                return false;
            }
            for (UnionColumn each : columns) {
                if (Types.INTEGER != each.type && Types.BIGINT != each.type) {
                    return false;
                }
            }
            return true;
        }
        
        private boolean hasDerivedTable(@Nullable final TableSegment table) {
            if (table instanceof JoinTableSegment) {
                JoinTableSegment join = (JoinTableSegment) table;
                return hasDerivedTable(join.getLeft()) || hasDerivedTable(join.getRight());
            }
            return derivedTables.containsKey(table);
        }
    }
    
    @RequiredArgsConstructor
    private static final class UnionColumn {
        
        private final String name;
        
        private final int type;
    }
}
