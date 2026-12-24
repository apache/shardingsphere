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
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.connector.firebird.metadata.data.FirebirdBlobInfoRegistry;
import org.apache.shardingsphere.database.connector.firebird.metadata.data.FirebirdNonFixedLengthColumnSizeRegistry;
import org.apache.shardingsphere.database.exception.core.exception.protocol.DatabaseProtocolException;
import org.apache.shardingsphere.database.exception.core.exception.syntax.database.NoDatabaseSelectedException;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.FirebirdBinaryColumnType;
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
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.RowExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.TypeCastExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.UnaryOperationExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.complex.CommonExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.LiteralExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.ParameterMarkerExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.subquery.SubqueryExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.subquery.SubquerySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.predicate.WhereSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.DataTypeLengthSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.DataTypeSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.OwnerSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.bound.ColumnSegmentBoundInfo;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SubqueryTableSegment;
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
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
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
    
    private static final Collection<String> PASS_THROUGH_FUNCTIONS = new HashSet<>(Arrays.asList("coalesce", "nullif", "maxvalue", "minvalue", "mod"));
    
    private static final Collection<String> BITWISE_FUNCTIONS = new HashSet<>(Arrays.asList("bin_and", "bin_or", "bin_xor", "bin_not"));
    
    private static final Map<String, int[]> FUNCTION_ARG_TYPES = new HashMap<>(64, 1F);
    
    private static final Map<String, Integer> FUNCTION_RETURN_TYPES = new HashMap<>(44, 1F);
    
    static {
        int[] varcharArg = {Types.VARCHAR};
        for (String each : Arrays.asList("char_length", "character_length", "octet_length", "bit_length", "upper", "lower", "trim", "ltrim", "rtrim", "reverse",
                "base64_encode", "base64_decode", "hex_encode", "hex_decode", "char_to_uuid", "rdb$role_in_use", "hash", "crypt_hash")) {
            FUNCTION_ARG_TYPES.put(each, varcharArg);
        }
        FUNCTION_ARG_TYPES.put("ascii_val", new int[]{Types.CHAR});
        FUNCTION_ARG_TYPES.put("left", new int[]{Types.VARCHAR, Types.INTEGER});
        FUNCTION_ARG_TYPES.put("right", new int[]{Types.VARCHAR, Types.INTEGER});
        FUNCTION_ARG_TYPES.put("lpad", new int[]{Types.VARCHAR, Types.INTEGER, Types.VARCHAR});
        FUNCTION_ARG_TYPES.put("rpad", new int[]{Types.VARCHAR, Types.INTEGER, Types.VARCHAR});
        FUNCTION_ARG_TYPES.put("substring", new int[]{Types.VARCHAR, Types.INTEGER, Types.INTEGER});
        FUNCTION_ARG_TYPES.put("overlay", new int[]{Types.VARCHAR, Types.VARCHAR, Types.INTEGER, Types.INTEGER});
        FUNCTION_ARG_TYPES.put("replace", varcharArg);
        FUNCTION_ARG_TYPES.put("position", new int[]{Types.VARCHAR, Types.VARCHAR, Types.INTEGER});
        FUNCTION_ARG_TYPES.put("blob_append", new int[]{Types.BLOB, Types.VARCHAR});
        int[] integerArg = {Types.INTEGER};
        for (String each : Arrays.asList("ascii_char", "bin_shl", "bin_shr", "bin_shl_rot", "bin_shr_rot", "rsa_private")) {
            FUNCTION_ARG_TYPES.put(each, integerArg);
        }
        FUNCTION_ARG_TYPES.put("gen_id", new int[]{Types.VARCHAR, Types.BIGINT});
        int[] bigintArg = {Types.BIGINT};
        FUNCTION_ARG_TYPES.put("rdb$get_transaction_cn", bigintArg);
        FUNCTION_ARG_TYPES.put("round", new int[]{Types.DOUBLE, Types.INTEGER});
        FUNCTION_ARG_TYPES.put("trunc", new int[]{Types.DOUBLE, Types.INTEGER});
        int[] doubleArg = {Types.DOUBLE};
        for (String each : Arrays.asList("abs", "ceil", "ceiling", "floor", "exp", "ln", "log", "log10", "power", "acos", "acosh", "asin", "asinh", "atan", "atanh", "atan2",
                "cos", "cosh", "cot", "sin", "sinh", "tan", "tanh", "sqrt")) {
            FUNCTION_ARG_TYPES.put(each, doubleArg);
        }
        FUNCTION_ARG_TYPES.put("first_day", new int[]{Types.INTEGER, Types.TIMESTAMP});
        FUNCTION_ARG_TYPES.put("last_day", new int[]{Types.INTEGER, Types.TIMESTAMP});
        for (String each : Arrays.asList("ascii_char", "upper", "lower", "trim", "ltrim", "rtrim", "substring", "left", "right", "lpad", "rpad", "replace", "reverse",
                "overlay", "uuid_to_char", "current_role", "current_user", "base64_encode", "hex_encode", "base64_decode", "hex_decode", "char_to_uuid", "crypt_hash")) {
            FUNCTION_RETURN_TYPES.put(each, Types.VARCHAR);
        }
        FUNCTION_RETURN_TYPES.put("rdb$role_in_use", Types.BOOLEAN);
        FUNCTION_RETURN_TYPES.put("ascii_val", Types.SMALLINT);
        FUNCTION_RETURN_TYPES.put("sign", Types.SMALLINT);
        for (String each : Arrays.asList("char_length", "character_length", "octet_length", "bit_length", "position")) {
            FUNCTION_RETURN_TYPES.put(each, Types.INTEGER);
        }
        for (String each : Arrays.asList("gen_id", "count", "bin_shl", "bin_shr", "bin_shl_rot", "bin_shr_rot", "hash")) {
            FUNCTION_RETURN_TYPES.put(each, Types.BIGINT);
        }
        for (String each : Arrays.asList("sqrt", "sin", "cos", "tan", "asin", "acos", "atan", "atan2", "exp", "ln", "log", "log10", "power",
                "acosh", "asinh", "atanh", "cosh", "cot", "sinh", "tanh", "pi", "rand")) {
            FUNCTION_RETURN_TYPES.put(each, Types.DOUBLE);
        }
        FUNCTION_RETURN_TYPES.put("current_timestamp", Types.TIMESTAMP);
        FUNCTION_RETURN_TYPES.put("current_date", Types.DATE);
        FUNCTION_RETURN_TYPES.put("current_time", Types.TIME);
    }
    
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
        }
        FirebirdServerPreparedStatement serverPreparedStatement = new FirebirdServerPreparedStatement(packet.getSQL(), sqlStatementContext, packet.getHintValueContext());
        connectionSession.getServerPreparedStatementRegistry().addPreparedStatement(statementId, serverPreparedStatement);
        return createResponse(sqlStatementContext);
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
            // workaround for SubqueryTableBindUtils transform Expression and Aggregation projections to Column projection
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
    
    private void processParameters(final SQLStatementContext sqlStatementContext, final Supplier<ShardingSphereDatabase> database,
                                   final Supplier<Optional<ShardingSphereSchema>> schema, final Collection<FirebirdReturnColumnPacket> describeColumns,
                                   final Collection<FirebirdSQLInfoPacketType> requestedItems) {
        if (sqlStatementContext instanceof InsertStatementContext) {
            processInsertStatement((InsertStatementContext) sqlStatementContext, database, schema, describeColumns, requestedItems);
            return;
        }
        int paramsCount = sqlStatementContext.getSqlStatement().getParameterMarkers().size();
        if (0 == paramsCount) {
            return;
        }
        Collection<String> tableNames = getTableNames(sqlStatementContext);
        String fallbackTableName = tableNames.isEmpty() ? "" : tableNames.iterator().next();
        ParamResolutionContext context = new ParamResolutionContext(database, schema, fallbackTableName, paramsCount);
        resolveStatementParams(sqlStatementContext, context);
        for (int i = 0; i < paramsCount; i++) {
            ColumnSegment columnSegment = context.paramColumns.get(i);
            int fallbackType = context.paramTypes.getOrDefault(i, Types.VARCHAR);
            int scale = context.paramScales.getOrDefault(i, 0);
            Integer length = context.paramLengths.get(i);
            FirebirdBinaryColumnType binaryType = context.paramBinaryTypes.get(i);
            if (null == columnSegment) {
                processCustomColumn(null, null, null, fallbackType, scale, length, binaryType, describeColumns, requestedItems, i + 1);
            } else {
                describeParamColumn(columnSegment, context, describeColumns, requestedItems, fallbackType, i + 1);
            }
        }
    }
    
    private void processInsertStatement(final InsertStatementContext sqlStatementContext, final Supplier<ShardingSphereDatabase> database,
                                        final Supplier<Optional<ShardingSphereSchema>> schema, final Collection<FirebirdReturnColumnPacket> describeColumns,
                                        final Collection<FirebirdSQLInfoPacketType> requestedItems) {
        Collection<String> tableNames = getTableNames(sqlStatementContext);
        Collection<String> affectedColumns = new LinkedList<>();
        for (InsertValueContext context : sqlStatementContext.getInsertValueContexts()) {
            affectedColumns.addAll(processInsertValueContext(sqlStatementContext, context));
        }
        int columnCount = 0;
        for (String tableName : tableNames) {
            ShardingSphereTable table = getTable(tableName, database, schema);
            for (String columnName : affectedColumns) {
                ShardingSphereColumn column = table.getColumn(columnName);
                processColumn(describeColumns, requestedItems, table, column, null, null, ++columnCount);
            }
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
    
    private Collection<String> getTableNames(final SQLStatementContext sqlStatementContext) {
        TablesContext tablesContext = sqlStatementContext.getTablesContext();
        return null == tablesContext ? Collections.emptyList() : tablesContext.getTableNames();
    }
    
    private void resolveStatementParams(final SQLStatementContext sqlStatementContext, final ParamResolutionContext context) {
        if (sqlStatementContext instanceof UpdateStatementContext) {
            for (ColumnAssignmentSegment each : ((UpdateStatementContext) sqlStatementContext).getSqlStatement().getSetAssignment().getAssignments()) {
                resolveExpression(each.getValue(), each.getColumns().get(0), null, null, null, null, context);
            }
        }
        if (sqlStatementContext instanceof WhereContextAvailable) {
            for (WhereSegment each : getWhereSegments((WhereContextAvailable) sqlStatementContext)) {
                resolveExpression(each.getExpr(), null, null, null, null, null, context);
            }
        }
        if (sqlStatementContext instanceof SelectStatementContext) {
            ((SelectStatementContext) sqlStatementContext).getSqlStatement().getHaving().ifPresent(each -> resolveExpression(each.getExpr(), null, null, null, null, null, context));
        }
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
    
    private void resolveExpression(final ExpressionSegment expr, @Nullable final ColumnSegment expectedColumn, @Nullable final Integer expectedType,
                                   @Nullable final Integer expectedScale, @Nullable final Integer expectedLength, @Nullable final FirebirdBinaryColumnType expectedBinaryType,
                                   final ParamResolutionContext context) {
        if (expr instanceof ParameterMarkerExpressionSegment) {
            resolveParameterMarker((ParameterMarkerExpressionSegment) expr, expectedColumn, expectedType, expectedScale, expectedLength, expectedBinaryType, context);
            return;
        }
        if (expr instanceof BinaryOperationExpression) {
            resolveBinaryOperation((BinaryOperationExpression) expr, expectedColumn, expectedType, expectedScale, expectedLength, expectedBinaryType, context);
            return;
        }
        if (expr instanceof InExpression) {
            resolveInExpression((InExpression) expr, context);
            return;
        }
        if (expr instanceof BetweenExpression) {
            resolveBetweenExpression((BetweenExpression) expr, context);
            return;
        }
        if (expr instanceof FunctionSegment) {
            resolveFunctionExpression((FunctionSegment) expr, expectedColumn, expectedType, expectedScale, expectedLength, expectedBinaryType, context);
            return;
        }
        if (expr instanceof UnaryOperationExpression) {
            UnaryOperationExpression unary = (UnaryOperationExpression) expr;
            boolean logicalNot = "NOT".equalsIgnoreCase(unary.getOperator());
            resolveExpression(unary.getExpression(), logicalNot ? null : expectedColumn, logicalNot ? Types.BOOLEAN : expectedType,
                    logicalNot ? null : expectedScale, logicalNot ? null : expectedLength, logicalNot ? null : expectedBinaryType, context);
            return;
        }
        if (expr instanceof NotExpression) {
            resolveExpression(((NotExpression) expr).getExpression(), null, Types.BOOLEAN, null, null, null, context);
            return;
        }
        if (expr instanceof CollateExpression) {
            ((CollateExpression) expr).getExpr().ifPresent(
                    each -> resolveExpression(each, expectedColumn, null == expectedType ? Types.VARCHAR : expectedType, null, expectedLength, expectedBinaryType, context));
            return;
        }
        if (expr instanceof ListExpression) {
            resolveCollectionExpressions(((ListExpression) expr).getItems(), expectedColumn, expectedType, expectedScale, expectedLength, expectedBinaryType, context);
            return;
        }
        if (expr instanceof RowExpression) {
            resolveCollectionExpressions(((RowExpression) expr).getItems(), expectedColumn, expectedType, expectedScale, expectedLength, expectedBinaryType, context);
            return;
        }
        if (expr instanceof CaseWhenExpression) {
            resolveCaseWhenExpression((CaseWhenExpression) expr, expectedColumn, expectedType, expectedScale, expectedLength, expectedBinaryType, context);
            return;
        }
        if (expr instanceof TypeCastExpression) {
            resolveExpression(((TypeCastExpression) expr).getExpression(), null, null, null, null, null, context);
            return;
        }
        resolveNestedSubqueryExpression(expr, context);
    }
    
    private void resolveParameterMarker(final ParameterMarkerExpressionSegment expr, @Nullable final ColumnSegment expectedColumn, @Nullable final Integer expectedType,
                                        @Nullable final Integer expectedScale, @Nullable final Integer expectedLength, @Nullable final FirebirdBinaryColumnType expectedBinaryType,
                                        final ParamResolutionContext context) {
        int paramIndex = expr.getParameterMarkerIndex();
        if (null != expectedColumn) {
            context.paramColumns.put(paramIndex, expectedColumn);
            return;
        }
        if (null == expectedType && null == expectedBinaryType) {
            return;
        }
        if (null != expectedType) {
            context.paramTypes.put(paramIndex, expectedType);
        }
        if (null != expectedScale) {
            context.paramScales.put(paramIndex, expectedScale);
        }
        if (null != expectedLength) {
            context.paramLengths.put(paramIndex, expectedLength);
        }
        if (null != expectedBinaryType) {
            context.paramBinaryTypes.put(paramIndex, expectedBinaryType);
        }
    }
    
    private void resolveBinaryOperation(final BinaryOperationExpression expr, @Nullable final ColumnSegment expectedColumn, @Nullable final Integer expectedType,
                                        @Nullable final Integer expectedScale, @Nullable final Integer expectedLength, @Nullable final FirebirdBinaryColumnType expectedBinaryType,
                                        final ParamResolutionContext context) {
        String operator = expr.getOperator();
        if ("AND".equalsIgnoreCase(operator) || "OR".equalsIgnoreCase(operator)) {
            resolveExpression(expr.getLeft(), null, null, null, null, null, context);
            resolveExpression(expr.getRight(), null, null, null, null, null, context);
            return;
        }
        ColumnSegment leftColumn = findDirectColumn(expr.getLeft(), context);
        ColumnSegment rightColumn = findDirectColumn(expr.getRight(), context);
        if ("||".equals(operator)) {
            ColumnSegment charColumn = findConcatCharacterColumn(leftColumn, rightColumn, expectedColumn, context);
            resolveExpression(expr.getLeft(), charColumn, null == charColumn ? Types.VARCHAR : null, null, null, null, context);
            resolveExpression(expr.getRight(), charColumn, null == charColumn ? Types.VARCHAR : null, null, null, null, context);
            return;
        }
        Integer leftType = findExpressionType(expr.getLeft(), context);
        Integer rightType = findExpressionType(expr.getRight(), context);
        Integer leftScale = findExpressionScale(expr.getLeft(), context);
        Integer rightScale = findExpressionScale(expr.getRight(), context);
        FirebirdBinaryColumnType leftBinaryType = findExpressionBinaryType(expr.getLeft(), context);
        FirebirdBinaryColumnType rightBinaryType = findExpressionBinaryType(expr.getRight(), context);
        ColumnSegment leftExpectedColumn = null == rightColumn ? expectedColumn : rightColumn;
        Integer leftExpectedType = null == rightType ? expectedType : rightType;
        Integer leftExpectedScale = null == rightType ? expectedScale : rightScale;
        Integer leftExpectedLength = null == rightType ? expectedLength : null;
        FirebirdBinaryColumnType leftExpectedBinaryType = resolveExpectedBinaryType(rightBinaryType, rightType, expectedBinaryType);
        ColumnSegment rightExpectedColumn = null == leftColumn ? expectedColumn : leftColumn;
        Integer rightExpectedType = null == leftType ? expectedType : leftType;
        Integer rightExpectedScale = null == leftType ? expectedScale : leftScale;
        Integer rightExpectedLength = null == leftType ? expectedLength : null;
        FirebirdBinaryColumnType rightExpectedBinaryType = resolveExpectedBinaryType(leftBinaryType, leftType, expectedBinaryType);
        resolveExpression(expr.getLeft(), leftExpectedColumn, leftExpectedType, leftExpectedScale, leftExpectedLength, leftExpectedBinaryType, context);
        resolveExpression(expr.getRight(), rightExpectedColumn, rightExpectedType, rightExpectedScale, rightExpectedLength, rightExpectedBinaryType, context);
    }
    
    @Nullable
    private FirebirdBinaryColumnType resolveExpectedBinaryType(@Nullable final FirebirdBinaryColumnType siblingBinaryType, @Nullable final Integer siblingType,
                                                               @Nullable final FirebirdBinaryColumnType expectedBinaryType) {
        if (null != siblingBinaryType) {
            return siblingBinaryType;
        }
        return null == siblingType ? expectedBinaryType : null;
    }
    
    @Nullable
    private ColumnSegment findConcatCharacterColumn(@Nullable final ColumnSegment leftColumn, @Nullable final ColumnSegment rightColumn,
                                                    @Nullable final ColumnSegment expectedColumn, final ParamResolutionContext context) {
        if (isCharacterColumn(leftColumn, context)) {
            return leftColumn;
        }
        if (isCharacterColumn(rightColumn, context)) {
            return rightColumn;
        }
        return isCharacterColumn(expectedColumn, context) ? expectedColumn : null;
    }
    
    private boolean isCharacterColumn(@Nullable final ColumnSegment columnSegment, final ParamResolutionContext context) {
        ShardingSphereColumn column = null == columnSegment ? null : findColumn(columnSegment, context);
        if (null == column) {
            return false;
        }
        switch (column.getDataType()) {
            case Types.CHAR:
            case Types.NCHAR:
            case Types.VARCHAR:
            case Types.NVARCHAR:
            case Types.LONGVARCHAR:
            case Types.LONGNVARCHAR:
                return true;
            default:
                return false;
        }
    }
    
    private void resolveInExpression(final InExpression expr, final ParamResolutionContext context) {
        ColumnSegment leftColumn = findDirectColumn(expr.getLeft(), context);
        ColumnSegment rightColumn = findDirectColumn(expr.getRight(), context);
        Integer leftType = findExpressionType(expr.getLeft(), context);
        Integer rightType = findExpressionType(expr.getRight(), context);
        Integer leftScale = findExpressionScale(expr.getLeft(), context);
        Integer rightScale = findExpressionScale(expr.getRight(), context);
        FirebirdBinaryColumnType leftBinaryType = findExpressionBinaryType(expr.getLeft(), context);
        FirebirdBinaryColumnType rightBinaryType = findExpressionBinaryType(expr.getRight(), context);
        resolveExpression(expr.getLeft(), rightColumn, rightType, rightScale, null, rightBinaryType, context);
        resolveExpression(expr.getRight(), null == leftColumn ? rightColumn : leftColumn, null == leftType ? rightType : leftType,
                null == leftType ? rightScale : leftScale, null, null == leftType ? rightBinaryType : leftBinaryType, context);
    }
    
    private void resolveBetweenExpression(final BetweenExpression expr, final ParamResolutionContext context) {
        ColumnSegment leftColumn = findDirectColumn(expr.getLeft(), context);
        ColumnSegment betweenColumn = findDirectColumn(expr.getBetweenExpr(), context);
        ColumnSegment boundColumn = null == betweenColumn ? findDirectColumn(expr.getAndExpr(), context) : betweenColumn;
        Integer leftType = findExpressionType(expr.getLeft(), context);
        Integer betweenType = findExpressionType(expr.getBetweenExpr(), context);
        Integer boundType = null == betweenType ? findExpressionType(expr.getAndExpr(), context) : betweenType;
        Integer leftScale = findExpressionScale(expr.getLeft(), context);
        Integer betweenScale = findExpressionScale(expr.getBetweenExpr(), context);
        Integer boundScale = null == betweenType ? findExpressionScale(expr.getAndExpr(), context) : betweenScale;
        FirebirdBinaryColumnType leftBinaryType = findExpressionBinaryType(expr.getLeft(), context);
        FirebirdBinaryColumnType betweenBinaryType = findExpressionBinaryType(expr.getBetweenExpr(), context);
        FirebirdBinaryColumnType boundBinaryType = null == betweenType ? findExpressionBinaryType(expr.getAndExpr(), context) : betweenBinaryType;
        resolveExpression(expr.getLeft(), boundColumn, boundType, boundScale, null, boundBinaryType, context);
        ColumnSegment targetColumn = null == leftColumn ? boundColumn : leftColumn;
        Integer targetType = null == leftType ? boundType : leftType;
        Integer targetScale = null == leftType ? boundScale : leftScale;
        FirebirdBinaryColumnType targetBinaryType = null == leftType ? boundBinaryType : leftBinaryType;
        resolveExpression(expr.getBetweenExpr(), targetColumn, targetType, targetScale, null, targetBinaryType, context);
        resolveExpression(expr.getAndExpr(), targetColumn, targetType, targetScale, null, targetBinaryType, context);
    }
    
    private void resolveFunctionExpression(final FunctionSegment expr, @Nullable final ColumnSegment expectedColumn, @Nullable final Integer expectedType,
                                           @Nullable final Integer expectedScale, @Nullable final Integer expectedLength, @Nullable final FirebirdBinaryColumnType expectedBinaryType,
                                           final ParamResolutionContext context) {
        String functionName = expr.getFunctionName().toLowerCase(Locale.ENGLISH);
        if ("cast".equals(functionName)) {
            resolveCastFunction(expr.getParameters(), context);
            return;
        }
        if (PASS_THROUGH_FUNCTIONS.contains(functionName)) {
            resolveBranchExpressions(expr.getParameters(), findFirstDirectColumn(expr.getParameters(), context), findCompatibleExpressionType(expr.getParameters(), context),
                    findCompatibleExpressionScale(expr.getParameters(), context), findCompatibleBinaryType(expr.getParameters(), context),
                    expectedColumn, expectedType, expectedScale, expectedLength, expectedBinaryType, context);
            return;
        }
        if (BITWISE_FUNCTIONS.contains(functionName)) {
            resolveBitwiseFunction(expr.getParameters(), expectedColumn, expectedType, context);
            return;
        }
        if ("iif".equals(functionName)) {
            resolveIifFunction(expr.getParameters(), expectedColumn, expectedType, expectedScale, expectedLength, expectedBinaryType, context);
            return;
        }
        int[] argTypes = FUNCTION_ARG_TYPES.get(functionName);
        if (null != argTypes) {
            resolveTypedFunctionArgs(functionName, expr.getParameters(), argTypes, context);
            return;
        }
        resolveCollectionExpressions(expr.getParameters(), null, null, null, null, null, context);
    }
    
    private void resolveCastFunction(final Collection<ExpressionSegment> params, final ParamResolutionContext context) {
        DataTypeSegment dataType = findCastDataType(params);
        if (null == dataType) {
            return;
        }
        Integer targetType = resolveCastJdbcType(dataType);
        Integer targetScale = resolveCastScale(dataType);
        Integer targetLength = resolveCastLength(dataType);
        FirebirdBinaryColumnType targetBinaryType = resolveCastBinaryType(dataType);
        for (ExpressionSegment each : params) {
            if (!(each instanceof DataTypeSegment)) {
                resolveExpression(each, null, targetType, targetScale, targetLength, targetBinaryType, context);
            }
        }
    }
    
    private void resolveBranchExpressions(final Collection<ExpressionSegment> params, @Nullable final ColumnSegment branchColumn, @Nullable final Integer branchType,
                                          @Nullable final Integer branchScale, @Nullable final FirebirdBinaryColumnType branchBinaryType, @Nullable final ColumnSegment expectedColumn,
                                          @Nullable final Integer expectedType, @Nullable final Integer expectedScale, @Nullable final Integer expectedLength,
                                          @Nullable final FirebirdBinaryColumnType expectedBinaryType, final ParamResolutionContext context) {
        Integer columnType = null == branchColumn ? null : findExpressionType(branchColumn, context);
        boolean columnMatchesBranch = null != branchColumn && (null == branchType || null != columnType && getTypeRank(columnType) >= getTypeRank(branchType));
        if (columnMatchesBranch) {
            resolveCollectionExpressions(params, branchColumn, null, null, null, null, context);
        } else if (null != branchType || null != branchBinaryType) {
            resolveCollectionExpressions(params, null, branchType, branchScale, null, branchBinaryType, context);
        } else {
            resolveCollectionExpressions(params, expectedColumn, expectedType, expectedScale, expectedLength, expectedBinaryType, context);
        }
    }
    
    private void resolveBitwiseFunction(final Collection<ExpressionSegment> params, @Nullable final ColumnSegment expectedColumn, @Nullable final Integer expectedType,
                                        final ParamResolutionContext context) {
        Integer siblingType = findCompatibleBitwiseType(params, context);
        if (null != siblingType) {
            resolveCollectionExpressions(params, null, siblingType, null, null, null, context);
            return;
        }
        Integer expectedColumnType = null == expectedColumn ? expectedType : findExpressionType(expectedColumn, context);
        if (null != expectedColumn && (null == expectedColumnType || Types.BIGINT == expectedColumnType || Types.INTEGER == expectedColumnType)) {
            resolveCollectionExpressions(params, expectedColumn, null, null, null, null, context);
        } else {
            resolveCollectionExpressions(params, null, null == expectedColumnType || isNarrowIntegerType(expectedColumnType) ? Types.INTEGER : expectedColumnType, null, null, null, context);
        }
    }
    
    private void resolveIifFunction(final Collection<ExpressionSegment> params, @Nullable final ColumnSegment expectedColumn, @Nullable final Integer expectedType,
                                    @Nullable final Integer expectedScale, @Nullable final Integer expectedLength, @Nullable final FirebirdBinaryColumnType expectedBinaryType,
                                    final ParamResolutionContext context) {
        Collection<ExpressionSegment> branchParams = collectTailExpressions(params);
        ColumnSegment branchColumn = findFirstDirectColumn(branchParams, context);
        Integer branchType = findCompatibleExpressionType(branchParams, context);
        Integer branchScale = findCompatibleExpressionScale(branchParams, context);
        FirebirdBinaryColumnType branchBinaryType = findCompatibleBinaryType(branchParams, context);
        int index = 0;
        for (ExpressionSegment each : params) {
            if (0 == index) {
                resolveExpression(each, null, null, null, null, null, context);
            } else {
                resolveBranchExpressions(Collections.singletonList(each), branchColumn, branchType, branchScale, branchBinaryType, expectedColumn, expectedType, expectedScale, expectedLength,
                        expectedBinaryType, context);
            }
            index++;
        }
    }
    
    private void resolveTypedFunctionArgs(final String functionName, final Collection<ExpressionSegment> params, final int[] argTypes, final ParamResolutionContext context) {
        int index = 0;
        for (ExpressionSegment each : params) {
            int argType = index < argTypes.length ? argTypes[index] : argTypes[argTypes.length - 1];
            Integer argLength = "ascii_val".equals(functionName) && 0 == index ? 1 : null;
            FirebirdBinaryColumnType argBinaryType = "ascii_val".equals(functionName) && 0 == index ? FirebirdBinaryColumnType.TEXT : null;
            resolveExpression(each, null, argType, null, argLength, argBinaryType, context);
            index++;
        }
    }
    
    private void resolveCollectionExpressions(final Collection<ExpressionSegment> exprs, @Nullable final ColumnSegment expectedColumn, @Nullable final Integer expectedType,
                                              @Nullable final Integer expectedScale, @Nullable final Integer expectedLength, @Nullable final FirebirdBinaryColumnType expectedBinaryType,
                                              final ParamResolutionContext context) {
        for (ExpressionSegment each : exprs) {
            resolveExpression(each, expectedColumn, expectedType, expectedScale, expectedLength, expectedBinaryType, context);
        }
    }
    
    private void resolveCaseWhenExpression(final CaseWhenExpression expr, @Nullable final ColumnSegment expectedColumn, @Nullable final Integer expectedType,
                                           @Nullable final Integer expectedScale, @Nullable final Integer expectedLength, @Nullable final FirebirdBinaryColumnType expectedBinaryType,
                                           final ParamResolutionContext context) {
        ColumnSegment caseColumn = null == expr.getCaseExpr() ? null : findDirectColumn(expr.getCaseExpr(), context);
        if (null != expr.getCaseExpr()) {
            resolveExpression(expr.getCaseExpr(), findFirstDirectColumn(expr.getWhenExprs(), context), findCompatibleExpressionType(expr.getWhenExprs(), context), null, null, null, context);
        }
        resolveCollectionExpressions(expr.getWhenExprs(), caseColumn, null == caseColumn ? findExpressionType(expr.getCaseExpr(), context) : null, null, null, null, context);
        Collection<ExpressionSegment> resultExprs = collectCaseResultExpressions(expr);
        ColumnSegment resultColumn = findFirstDirectColumn(resultExprs, context);
        Integer resultType = findCompatibleExpressionType(resultExprs, context);
        Integer resultScale = findCompatibleExpressionScale(resultExprs, context);
        FirebirdBinaryColumnType resultBinaryType = findCompatibleBinaryType(resultExprs, context);
        resolveBranchExpressions(expr.getThenExprs(), resultColumn, resultType, resultScale, resultBinaryType, expectedColumn, expectedType, expectedScale, expectedLength,
                expectedBinaryType, context);
        if (null != expr.getElseExpr()) {
            resolveBranchExpressions(Collections.singletonList(expr.getElseExpr()), resultColumn, resultType, resultScale, resultBinaryType, expectedColumn, expectedType, expectedScale,
                    expectedLength, expectedBinaryType, context);
        }
    }
    
    private void resolveNestedSubqueryExpression(final ExpressionSegment expr, final ParamResolutionContext context) {
        if (expr instanceof SubqueryExpressionSegment) {
            resolveSubquerySelect(((SubqueryExpressionSegment) expr).getSubquery().getSelect(), context);
        } else if (expr instanceof SubquerySegment) {
            resolveSubquerySelect(((SubquerySegment) expr).getSelect(), context);
        } else if (expr instanceof ExistsSubqueryExpression) {
            resolveSubquerySelect(((ExistsSubqueryExpression) expr).getSubquery().getSelect(), context);
        } else if (expr instanceof CommonExpressionSegment) {
            resolveCollectionExpressions(((CommonExpressionSegment) expr).getChildren(), null, null, null, null, null, context);
        }
    }
    
    private void resolveSubquerySelect(final SelectStatement selectStatement, final ParamResolutionContext context) {
        selectStatement.getWhere().ifPresent(each -> resolveExpression(each.getExpr(), null, null, null, null, null, context));
        selectStatement.getHaving().ifPresent(each -> resolveExpression(each.getExpr(), null, null, null, null, null, context));
        selectStatement.getCombine().ifPresent(combine -> {
            resolveSubquerySelect(combine.getLeft().getSelect(), context);
            resolveSubquerySelect(combine.getRight().getSelect(), context);
        });
    }
    
    @Nullable
    private ColumnSegment findDirectColumn(final ExpressionSegment expr, final ParamResolutionContext context) {
        if (context.directColumnCache.containsKey(expr)) {
            return context.directColumnCache.get(expr);
        }
        ColumnSegment result = null;
        if (expr instanceof ColumnSegment) {
            result = (ColumnSegment) expr;
        } else if (expr instanceof UnaryOperationExpression) {
            result = findDirectColumn(((UnaryOperationExpression) expr).getExpression(), context);
        } else if (expr instanceof CollateExpression) {
            result = ((CollateExpression) expr).getExpr().map(each -> findDirectColumn(each, context)).orElse(null);
        } else if (expr instanceof ListExpression) {
            result = findFirstDirectColumn(((ListExpression) expr).getItems(), context);
        } else if (expr instanceof RowExpression) {
            result = findFirstDirectColumn(((RowExpression) expr).getItems(), context);
        } else if (expr instanceof FunctionSegment) {
            FunctionSegment function = (FunctionSegment) expr;
            String funcName = function.getFunctionName().toLowerCase(Locale.ENGLISH);
            result = findFunctionDirectColumn(funcName, function.getParameters(), context);
        } else if (expr instanceof CaseWhenExpression) {
            result = findFirstDirectColumn(collectCaseResultExpressions((CaseWhenExpression) expr), context);
        }
        context.directColumnCache.put(expr, result);
        return result;
    }
    
    @Nullable
    private ColumnSegment findFunctionDirectColumn(final String funcName, final Collection<ExpressionSegment> params, final ParamResolutionContext context) {
        if (PASS_THROUGH_FUNCTIONS.contains(funcName)) {
            return findFirstDirectColumn(params, context);
        }
        if ("iif".equals(funcName)) {
            return findFirstDirectColumn(collectTailExpressions(params), context);
        }
        return null;
    }
    
    @Nullable
    private ColumnSegment findFirstDirectColumn(final Collection<ExpressionSegment> exprs, final ParamResolutionContext context) {
        for (ExpressionSegment each : exprs) {
            ColumnSegment result = findDirectColumn(each, context);
            if (null != result) {
                return result;
            }
        }
        return null;
    }
    
    private Collection<ExpressionSegment> collectTailExpressions(final Collection<ExpressionSegment> params) {
        Collection<ExpressionSegment> result = new LinkedList<>();
        int index = 0;
        for (ExpressionSegment each : params) {
            if (0 < index) {
                result.add(each);
            }
            index++;
        }
        return result;
    }
    
    private Collection<ExpressionSegment> collectCaseResultExpressions(final CaseWhenExpression expr) {
        Collection<ExpressionSegment> result = new LinkedList<>(expr.getThenExprs());
        if (null != expr.getElseExpr()) {
            result.add(expr.getElseExpr());
        }
        return result;
    }
    
    @Nullable
    private Integer findExpressionType(@Nullable final ExpressionSegment expr, final ParamResolutionContext context) {
        if (null == expr) {
            return null;
        }
        if (context.expressionTypeCache.containsKey(expr)) {
            return context.expressionTypeCache.get(expr);
        }
        Integer result = computeExpressionType(expr, context);
        context.expressionTypeCache.put(expr, result);
        return result;
    }
    
    @Nullable
    private Integer computeExpressionType(final ExpressionSegment expr, final ParamResolutionContext context) {
        if (expr instanceof ColumnSegment) {
            ShardingSphereColumn column = findColumn((ColumnSegment) expr, context);
            return null == column ? null : column.getDataType();
        }
        if (expr instanceof UnaryOperationExpression) {
            UnaryOperationExpression unary = (UnaryOperationExpression) expr;
            return "NOT".equalsIgnoreCase(unary.getOperator()) ? Types.BOOLEAN : findExpressionType(unary.getExpression(), context);
        }
        if (expr instanceof NotExpression) {
            return Types.BOOLEAN;
        }
        if (expr instanceof FunctionSegment) {
            return findFunctionExpressionType((FunctionSegment) expr, context);
        }
        if (expr instanceof BinaryOperationExpression) {
            return findBinaryOperationType((BinaryOperationExpression) expr, context);
        }
        if (expr instanceof ListExpression) {
            return findCompatibleExpressionType(((ListExpression) expr).getItems(), context);
        }
        if (expr instanceof RowExpression) {
            return findCompatibleExpressionType(((RowExpression) expr).getItems(), context);
        }
        if (expr instanceof CaseWhenExpression) {
            return findCompatibleExpressionType(collectCaseResultExpressions((CaseWhenExpression) expr), context);
        }
        if (expr instanceof LiteralExpressionSegment) {
            return findLiteralType((LiteralExpressionSegment) expr);
        }
        return null;
    }
    
    @Nullable
    private Integer findFunctionExpressionType(final FunctionSegment expr, final ParamResolutionContext context) {
        String funcName = expr.getFunctionName().toLowerCase(Locale.ENGLISH);
        Collection<ExpressionSegment> params = expr.getParameters();
        if ("cast".equals(funcName)) {
            DataTypeSegment dataType = findCastDataType(params);
            return null == dataType ? null : resolveCastJdbcType(dataType);
        }
        if (BITWISE_FUNCTIONS.contains(funcName)) {
            Integer argType = findCompatibleBitwiseType(params, context);
            return null != argType && Types.BIGINT == argType ? Types.BIGINT : Types.INTEGER;
        }
        if (PASS_THROUGH_FUNCTIONS.contains(funcName)) {
            return findCompatibleExpressionType(params, context);
        }
        if ("iif".equals(funcName)) {
            return findCompatibleExpressionType(collectTailExpressions(params), context);
        }
        return FUNCTION_RETURN_TYPES.get(funcName);
    }
    
    @Nullable
    private Integer findBinaryOperationType(final BinaryOperationExpression bin, final ParamResolutionContext context) {
        String operator = bin.getOperator();
        if ("||".equals(operator)) {
            return Types.VARCHAR;
        }
        Integer leftType = findExpressionType(bin.getLeft(), context);
        Integer rightType = findExpressionType(bin.getRight(), context);
        if ("+".equals(operator) || "-".equals(operator) || "*".equals(operator) || "/".equals(operator)) {
            if (isFloatingPointType(leftType) || isFloatingPointType(rightType)) {
                return Types.DOUBLE;
            }
            if (isDecimalType(leftType) || isDecimalType(rightType)) {
                return Types.NUMERIC;
            }
            return Types.BIGINT;
        }
        return null == leftType ? rightType : leftType;
    }
    
    @Nullable
    private Integer findCompatibleBitwiseType(final Collection<ExpressionSegment> exprs, final ParamResolutionContext context) {
        Integer result = null;
        for (ExpressionSegment each : exprs) {
            Integer type = findExpressionType(each, context);
            if (null == type) {
                continue;
            }
            if (Types.BIGINT == type) {
                return Types.BIGINT;
            }
            if (isNarrowIntegerType(type) || Types.INTEGER == type) {
                result = Types.INTEGER;
            }
        }
        return result;
    }
    
    private boolean isNarrowIntegerType(final int type) {
        return Types.SMALLINT == type || Types.TINYINT == type;
    }
    
    @Nullable
    private Integer findCompatibleExpressionType(final Collection<ExpressionSegment> exprs, final ParamResolutionContext context) {
        Integer result = null;
        for (ExpressionSegment each : exprs) {
            Integer type = findExpressionType(each, context);
            if (null == type) {
                continue;
            }
            if (null == result || getTypeRank(type) > getTypeRank(result)) {
                result = type;
            }
        }
        return result;
    }
    
    private int getTypeRank(final int type) {
        switch (type) {
            case Types.SMALLINT:
            case Types.TINYINT:
                return 1;
            case Types.INTEGER:
                return 2;
            case Types.BIGINT:
                return 3;
            case Types.NUMERIC:
            case Types.DECIMAL:
                return 4;
            case Types.FLOAT:
            case Types.REAL:
            case Types.DOUBLE:
                return 5;
            case Types.VARCHAR:
            case Types.CHAR:
            case Types.NVARCHAR:
            case Types.NCHAR:
                return 6;
            case Types.BLOB:
                return 7;
            default:
                return 0;
        }
    }
    
    private boolean isFloatingPointType(@Nullable final Integer type) {
        return null != type && (Types.DOUBLE == type || Types.FLOAT == type || Types.REAL == type);
    }
    
    private boolean isDecimalType(@Nullable final Integer type) {
        return null != type && (Types.NUMERIC == type || Types.DECIMAL == type);
    }
    
    @Nullable
    private Integer findLiteralType(final LiteralExpressionSegment expr) {
        Object literals = expr.getLiterals();
        if (literals instanceof Integer || literals instanceof Short) {
            return Types.INTEGER;
        }
        if (literals instanceof Long || literals instanceof BigInteger) {
            return Types.BIGINT;
        }
        if (literals instanceof BigDecimal) {
            return isScientificNotationLiteral(expr) || ((BigDecimal) literals).scale() < 0 ? Types.DOUBLE : Types.BIGINT;
        }
        if (literals instanceof Float || literals instanceof Double) {
            return Types.DOUBLE;
        }
        if (literals instanceof String) {
            return Types.VARCHAR;
        }
        return null;
    }
    
    private boolean isScientificNotationLiteral(final LiteralExpressionSegment expr) {
        String sql = packet.getSQL();
        if (null == sql || expr.getStartIndex() < 0 || expr.getStopIndex() >= sql.length()) {
            return false;
        }
        String rawText = sql.substring(expr.getStartIndex(), expr.getStopIndex() + 1);
        return rawText.indexOf('e') >= 0 || rawText.indexOf('E') >= 0;
    }
    
    @Nullable
    private Integer findExpressionScale(final ExpressionSegment expr, final ParamResolutionContext context) {
        if (context.expressionScaleCache.containsKey(expr)) {
            return context.expressionScaleCache.get(expr);
        }
        Integer result = computeExpressionScale(expr, context);
        context.expressionScaleCache.put(expr, result);
        return result;
    }
    
    @Nullable
    private Integer computeExpressionScale(final ExpressionSegment expr, final ParamResolutionContext context) {
        if (expr instanceof LiteralExpressionSegment) {
            return findLiteralScale((LiteralExpressionSegment) expr);
        }
        if (expr instanceof UnaryOperationExpression) {
            return findExpressionScale(((UnaryOperationExpression) expr).getExpression(), context);
        }
        if (expr instanceof ListExpression) {
            return findCompatibleExpressionScale(((ListExpression) expr).getItems(), context);
        }
        if (expr instanceof RowExpression) {
            return findCompatibleExpressionScale(((RowExpression) expr).getItems(), context);
        }
        if (expr instanceof FunctionSegment) {
            return findFunctionScale((FunctionSegment) expr, context);
        }
        if (expr instanceof CaseWhenExpression) {
            return findCompatibleExpressionScale(collectCaseResultExpressions((CaseWhenExpression) expr), context);
        }
        if (expr instanceof BinaryOperationExpression) {
            return findBinaryOperationScale((BinaryOperationExpression) expr, context);
        }
        return null;
    }
    
    @Nullable
    private Integer findLiteralScale(final LiteralExpressionSegment expr) {
        Object literals = expr.getLiterals();
        if (literals instanceof BigDecimal) {
            if (isScientificNotationLiteral(expr)) {
                return null;
            }
            int scale = ((BigDecimal) literals).scale();
            return scale < 0 ? null : -scale;
        }
        return null;
    }
    
    @Nullable
    private Integer findFunctionScale(final FunctionSegment expr, final ParamResolutionContext context) {
        String funcName = expr.getFunctionName().toLowerCase(Locale.ENGLISH);
        if ("cast".equals(funcName)) {
            DataTypeSegment dataType = findCastDataType(expr.getParameters());
            return null == dataType ? null : resolveCastScale(dataType);
        }
        if (PASS_THROUGH_FUNCTIONS.contains(funcName)) {
            return findCompatibleExpressionScale(expr.getParameters(), context);
        }
        if ("iif".equals(funcName)) {
            return findCompatibleExpressionScale(collectTailExpressions(expr.getParameters()), context);
        }
        return null;
    }
    
    @Nullable
    private Integer findBinaryOperationScale(final BinaryOperationExpression bin, final ParamResolutionContext context) {
        String operator = bin.getOperator();
        Integer leftScale = findExpressionScale(bin.getLeft(), context);
        Integer rightScale = findExpressionScale(bin.getRight(), context);
        if (null == leftScale && null == rightScale) {
            return null;
        }
        if ("+".equals(operator) || "-".equals(operator)) {
            return Math.min(null == leftScale ? 0 : leftScale, null == rightScale ? 0 : rightScale);
        }
        if ("*".equals(operator) || "/".equals(operator)) {
            return (null == leftScale ? 0 : leftScale) + (null == rightScale ? 0 : rightScale);
        }
        return null;
    }
    
    @Nullable
    private Integer findCompatibleExpressionScale(final Collection<ExpressionSegment> exprs, final ParamResolutionContext context) {
        Integer result = null;
        for (ExpressionSegment each : exprs) {
            Integer scale = findExpressionScale(each, context);
            if (null != scale && (null == result || scale < result)) {
                result = scale;
            }
        }
        return result;
    }
    
    @Nullable
    private FirebirdBinaryColumnType findExpressionBinaryType(final ExpressionSegment expr, final ParamResolutionContext context) {
        if (context.expressionBinaryTypeCache.containsKey(expr)) {
            return context.expressionBinaryTypeCache.get(expr);
        }
        FirebirdBinaryColumnType result = computeExpressionBinaryType(expr, context);
        context.expressionBinaryTypeCache.put(expr, result);
        return result;
    }
    
    @Nullable
    private FirebirdBinaryColumnType computeExpressionBinaryType(final ExpressionSegment expr, final ParamResolutionContext context) {
        if (expr instanceof LiteralExpressionSegment) {
            return findLiteralBinaryType((LiteralExpressionSegment) expr);
        }
        if (expr instanceof UnaryOperationExpression) {
            UnaryOperationExpression unary = (UnaryOperationExpression) expr;
            return "NOT".equalsIgnoreCase(unary.getOperator()) ? FirebirdBinaryColumnType.BOOLEAN : findExpressionBinaryType(unary.getExpression(), context);
        }
        if (expr instanceof ListExpression) {
            return findCompatibleBinaryType(((ListExpression) expr).getItems(), context);
        }
        if (expr instanceof RowExpression) {
            return findCompatibleBinaryType(((RowExpression) expr).getItems(), context);
        }
        if (expr instanceof FunctionSegment) {
            return findFunctionBinaryType((FunctionSegment) expr, context);
        }
        if (expr instanceof CaseWhenExpression) {
            return findCompatibleBinaryType(collectCaseResultExpressions((CaseWhenExpression) expr), context);
        }
        if (expr instanceof BinaryOperationExpression) {
            return findBinaryOperationBinaryType((BinaryOperationExpression) expr, context);
        }
        return null;
    }
    
    @Nullable
    private FirebirdBinaryColumnType findLiteralBinaryType(final LiteralExpressionSegment expr) {
        Object literals = expr.getLiterals();
        if (literals instanceof BigInteger) {
            return FirebirdBinaryColumnType.INT128;
        }
        if (literals instanceof BigDecimal) {
            return isScientificNotationLiteral(expr) || ((BigDecimal) literals).scale() < 0 ? FirebirdBinaryColumnType.DOUBLE : FirebirdBinaryColumnType.INT64;
        }
        return null;
    }
    
    @Nullable
    private FirebirdBinaryColumnType findFunctionBinaryType(final FunctionSegment expr, final ParamResolutionContext context) {
        String funcName = expr.getFunctionName().toLowerCase(Locale.ENGLISH);
        if ("cast".equals(funcName)) {
            DataTypeSegment dataType = findCastDataType(expr.getParameters());
            return null == dataType ? null : resolveCastBinaryType(dataType);
        }
        if (PASS_THROUGH_FUNCTIONS.contains(funcName)) {
            return findCompatibleBinaryType(expr.getParameters(), context);
        }
        if ("iif".equals(funcName)) {
            return findCompatibleBinaryType(collectTailExpressions(expr.getParameters()), context);
        }
        return null;
    }
    
    @Nullable
    private FirebirdBinaryColumnType findBinaryOperationBinaryType(final BinaryOperationExpression bin, final ParamResolutionContext context) {
        String operator = bin.getOperator();
        if (!"+".equals(operator) && !"-".equals(operator) && !"*".equals(operator) && !"/".equals(operator)) {
            return null;
        }
        FirebirdBinaryColumnType leftBinaryType = findExpressionBinaryType(bin.getLeft(), context);
        FirebirdBinaryColumnType rightBinaryType = findExpressionBinaryType(bin.getRight(), context);
        if (FirebirdBinaryColumnType.DOUBLE == leftBinaryType || FirebirdBinaryColumnType.DOUBLE == rightBinaryType) {
            return FirebirdBinaryColumnType.DOUBLE;
        }
        if (FirebirdBinaryColumnType.INT128 == leftBinaryType || FirebirdBinaryColumnType.INT128 == rightBinaryType) {
            return FirebirdBinaryColumnType.INT128;
        }
        if ("/".equals(operator) && (null != findExpressionScale(bin.getLeft(), context) || null != findExpressionScale(bin.getRight(), context))) {
            return FirebirdBinaryColumnType.INT128;
        }
        return null;
    }
    
    @Nullable
    private FirebirdBinaryColumnType findCompatibleBinaryType(final Collection<ExpressionSegment> exprs, final ParamResolutionContext context) {
        FirebirdBinaryColumnType result = null;
        for (ExpressionSegment each : exprs) {
            FirebirdBinaryColumnType binaryType = findExpressionBinaryType(each, context);
            if (null == binaryType) {
                continue;
            }
            if (FirebirdBinaryColumnType.DOUBLE == binaryType || FirebirdBinaryColumnType.INT128 == binaryType || null == result) {
                result = binaryType;
            }
        }
        return result;
    }
    
    @Nullable
    private DataTypeSegment findCastDataType(final Collection<ExpressionSegment> params) {
        for (ExpressionSegment each : params) {
            if (each instanceof DataTypeSegment) {
                return (DataTypeSegment) each;
            }
        }
        return null;
    }
    
    @Nullable
    private Integer resolveCastJdbcType(final DataTypeSegment dataType) {
        String typeName = dataType.getDataTypeName().toUpperCase(Locale.ENGLISH);
        switch (typeName) {
            case "SMALLINT":
                return Types.SMALLINT;
            case "INTEGER":
            case "INT":
                return Types.INTEGER;
            case "BIGINT":
            case "INT128":
                return Types.BIGINT;
            case "FLOAT":
            case "REAL":
                return Types.FLOAT;
            case "DOUBLE":
            case "DOUBLE PRECISION":
                return Types.DOUBLE;
            case "NUMERIC":
                return Types.NUMERIC;
            case "DECIMAL":
                return Types.DECIMAL;
            case "CHAR":
            case "CHARACTER":
                return Types.CHAR;
            case "VARCHAR":
            case "CHARACTER VARYING":
                return Types.VARCHAR;
            case "DATE":
                return Types.DATE;
            case "TIME":
                return Types.TIME;
            case "TIMESTAMP":
                return Types.TIMESTAMP;
            case "BOOLEAN":
                return Types.BOOLEAN;
            case "BLOB":
                return Types.BLOB;
            default:
                return null;
        }
    }
    
    @Nullable
    private FirebirdBinaryColumnType resolveCastBinaryType(final DataTypeSegment dataType) {
        String typeName = dataType.getDataTypeName().toUpperCase(Locale.ENGLISH);
        if ("INT128".equals(typeName)) {
            return FirebirdBinaryColumnType.INT128;
        }
        if ("CHAR".equals(typeName) || "CHARACTER".equals(typeName)) {
            return FirebirdBinaryColumnType.TEXT;
        }
        return null;
    }
    
    @Nullable
    private Integer resolveCastLength(final DataTypeSegment dataType) {
        DataTypeLengthSegment dataLength = dataType.getDataLength();
        if (null == dataLength || dataLength.getPrecision() <= 0) {
            return null;
        }
        String typeName = dataType.getDataTypeName().toUpperCase(Locale.ENGLISH);
        if ("CHAR".equals(typeName) || "CHARACTER".equals(typeName) || "VARCHAR".equals(typeName) || "CHARACTER VARYING".equals(typeName)) {
            return dataLength.getPrecision();
        }
        return null;
    }
    
    @Nullable
    private Integer resolveCastScale(final DataTypeSegment dataType) {
        DataTypeLengthSegment dataLength = dataType.getDataLength();
        if (null == dataLength || !dataLength.getScale().isPresent()) {
            return null;
        }
        return -dataLength.getScale().get();
    }
    
    @Nullable
    private ShardingSphereColumn findColumn(final ColumnSegment columnSegment, final ParamResolutionContext context) {
        String originalTable = null == columnSegment.getColumnBoundInfo() ? "" : columnSegment.getColumnBoundInfo().getOriginalTable().getValue();
        String tableName = originalTable.isEmpty() ? context.fallbackTableName : originalTable;
        ShardingSphereTable table = tableName.isEmpty() ? null : getTable(tableName, context.database, context.schema);
        String originalColumn = null == columnSegment.getColumnBoundInfo() ? "" : columnSegment.getColumnBoundInfo().getOriginalColumn().getValue();
        String columnName = originalColumn.isEmpty() ? columnSegment.getIdentifier().getValue() : originalColumn;
        return null == table ? null : table.getColumn(columnName);
    }
    
    private void describeParamColumn(final ColumnSegment columnSegment, final ParamResolutionContext context, final Collection<FirebirdReturnColumnPacket> describeColumns,
                                     final Collection<FirebirdSQLInfoPacketType> requestedItems, final int fallbackType, final int columnIndex) {
        String originalTable = null == columnSegment.getColumnBoundInfo() ? "" : columnSegment.getColumnBoundInfo().getOriginalTable().getValue();
        String tableName = originalTable.isEmpty() ? context.fallbackTableName : originalTable;
        ShardingSphereTable table = tableName.isEmpty() ? null : getTable(tableName, context.database, context.schema);
        String originalColumn = null == columnSegment.getColumnBoundInfo() ? "" : columnSegment.getColumnBoundInfo().getOriginalColumn().getValue();
        String columnName = originalColumn.isEmpty() ? columnSegment.getIdentifier().getValue() : originalColumn;
        ShardingSphereColumn column = null == table ? null : table.getColumn(columnName);
        if (null != table && null != column) {
            processColumn(describeColumns, requestedItems, table, column, columnSegment.getOwner().map(OwnerSegment::getIdentifier).orElse(null), columnSegment.getIdentifier(), columnIndex);
        } else {
            processCustomColumn(null, null, null, fallbackType, 0, null, null, describeColumns, requestedItems, columnIndex);
        }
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
            processLiteralColumn(value, expr.getAlias().orElse(null), type, describeColumns, requestedItems, columnCount);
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
    
    private int getStringLiteralLength(final String value) {
        String text = value.replace("''", "'");
        return text.codePointCount(0, text.length());
    }
    
    private void processCustomColumn(final String tableName, final String columnName, final IdentifierValue columnAlias, final int dataType,
                                     final Collection<FirebirdReturnColumnPacket> describeColumns, final Collection<FirebirdSQLInfoPacketType> requestedItems, final int columnCount) {
        processCustomColumn(tableName, columnName, columnAlias, dataType, 0, null, null, describeColumns, requestedItems, columnCount);
    }
    
    private void processCustomColumn(final String tableName, final String columnName, final IdentifierValue columnAlias, final int dataType, final int scale,
                                     @Nullable final Integer columnLength, @Nullable final FirebirdBinaryColumnType binaryType, final Collection<FirebirdReturnColumnPacket> describeColumns,
                                     final Collection<FirebirdSQLInfoPacketType> requestedItems, final int columnCount) {
        ShardingSphereTable table = new ShardingSphereTable(tableName, Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSphereColumn column = new ShardingSphereColumn(columnName, dataType, false, false, true, true, false, false);
        processColumn(describeColumns, requestedItems, table, column, null, columnAlias, scale, columnLength, binaryType, columnCount);
    }
    
    private void processColumn(final Collection<FirebirdReturnColumnPacket> describeColumns, final Collection<FirebirdSQLInfoPacketType> requestedItems, final ShardingSphereTable table,
                               final ShardingSphereColumn column, final IdentifierValue tableAlias, final IdentifierValue columnAlias, final int idx) {
        processColumn(describeColumns, requestedItems, table, column, tableAlias, columnAlias, 0, null, null, idx);
    }
    
    private void processColumn(final Collection<FirebirdReturnColumnPacket> describeColumns, final Collection<FirebirdSQLInfoPacketType> requestedItems, final ShardingSphereTable table,
                               final ShardingSphereColumn column, final IdentifierValue tableAlias, final IdentifierValue columnAlias, final int scale,
                               @Nullable final Integer columnLengthOverride, @Nullable final FirebirdBinaryColumnType binaryTypeOverride, final int idx) {
        String tableAliasString = null == tableAlias ? table.getName() : tableAlias.getValue();
        String columnAliasString = null == columnAlias ? column.getName() : columnAlias.getValue();
        String owner = connectionSession.getConnectionContext().getGrantee().getUsername();
        boolean blobColumn = null == binaryTypeOverride && isBlobColumn(table, column);
        Integer blobSubtype = blobColumn ? resolveBlobSubtype(table, column) : null;
        Integer columnLength = resolveEffectiveColumnLength(table, column, blobColumn, columnLengthOverride);
        describeColumns.add(new FirebirdReturnColumnPacket(
                requestedItems, idx, table, column, tableAliasString, columnAliasString, owner, columnLength, blobColumn, blobSubtype, scale, binaryTypeOverride));
    }
    
    @Nullable
    private Integer resolveEffectiveColumnLength(final ShardingSphereTable table, final ShardingSphereColumn column, final boolean blobColumn,
                                                 @Nullable final Integer columnLengthOverride) {
        if (null != columnLengthOverride) {
            return columnLengthOverride;
        }
        return blobColumn ? null : resolveColumnLength(table, column);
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
                return true;
            default:
                return false;
        }
    }
    
    private static final class ParamResolutionContext {
        
        private final Supplier<ShardingSphereDatabase> database;
        
        private final Supplier<Optional<ShardingSphereSchema>> schema;
        
        private final String fallbackTableName;
        
        private final Map<Integer, ColumnSegment> paramColumns;
        
        private final Map<Integer, Integer> paramTypes;
        
        private final Map<Integer, Integer> paramScales;
        
        private final Map<Integer, Integer> paramLengths;
        
        private final Map<Integer, FirebirdBinaryColumnType> paramBinaryTypes;
        
        private final Map<ExpressionSegment, ColumnSegment> directColumnCache = new IdentityHashMap<>();
        
        private final Map<ExpressionSegment, Integer> expressionTypeCache = new IdentityHashMap<>();
        
        private final Map<ExpressionSegment, Integer> expressionScaleCache = new IdentityHashMap<>();
        
        private final Map<ExpressionSegment, FirebirdBinaryColumnType> expressionBinaryTypeCache = new IdentityHashMap<>();
        
        private ParamResolutionContext(final Supplier<ShardingSphereDatabase> database, final Supplier<Optional<ShardingSphereSchema>> schema,
                                       final String fallbackTableName, final int paramsCount) {
            this.database = database;
            this.schema = schema;
            this.fallbackTableName = fallbackTableName;
            paramColumns = new HashMap<>(paramsCount, 1F);
            paramTypes = new HashMap<>(paramsCount, 1F);
            paramScales = new HashMap<>(paramsCount, 1F);
            paramLengths = new HashMap<>(paramsCount, 1F);
            paramBinaryTypes = new HashMap<>(paramsCount, 1F);
        }
    }
}
