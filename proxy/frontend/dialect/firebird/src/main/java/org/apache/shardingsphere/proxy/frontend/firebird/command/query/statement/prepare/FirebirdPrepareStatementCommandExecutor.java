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
import lombok.SneakyThrows;
import org.apache.shardingsphere.database.connector.core.metadata.data.loader.MetaDataLoader;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.DefaultSchemaNameResolver;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.connector.firebird.metadata.data.FirebirdBlobInfoRegistry;
import org.apache.shardingsphere.database.connector.firebird.metadata.data.FirebirdNonFixedLengthColumnSizeRegistry;
import org.apache.shardingsphere.database.connector.firebird.metadata.data.FirebirdNumericColumnScaleRegistry;
import org.apache.shardingsphere.database.exception.core.exception.protocol.DatabaseProtocolException;
import org.apache.shardingsphere.database.exception.core.exception.syntax.database.NoDatabaseSelectedException;
import org.apache.shardingsphere.database.protocol.constant.CommonConstants;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.info.type.sql.FirebirdSQLInfoPacketType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.info.type.sql.FirebirdSQLInfoReturnValue;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.prepare.FirebirdPrepareStatementPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.prepare.FirebirdPrepareStatementReturnPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.prepare.FirebirdReturnColumnPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.generic.FirebirdGenericResponsePacket;
import org.apache.shardingsphere.database.protocol.firebird.payload.FirebirdEncodingUtils;
import org.apache.shardingsphere.database.protocol.packet.DatabasePacket;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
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
import org.apache.shardingsphere.infra.binder.engine.SQLBindEngine;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.apache.shardingsphere.infra.exception.generic.UnsupportedSQLOperationException;
import org.apache.shardingsphere.infra.exception.kernel.metadata.TableNotFoundException;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.resource.unit.StorageUnit;
import org.apache.shardingsphere.infra.metadata.database.schema.builder.GenericSchemaBuilderMaterial;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereColumn;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.apache.shardingsphere.infra.metadata.database.schema.util.SchemaMetaDataUtils;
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
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.BinaryOperationExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.FunctionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.LiteralExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.AggregationProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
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
import org.firebirdsql.encodings.EncodingDefinition;
import org.jspecify.annotations.Nullable;

import java.nio.charset.Charset;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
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
    
    private static final int MAX_VARCHAR_LENGTH = 32765;
    
    private static final int MAX_CHAR_LENGTH = 32767;
    
    private static final int MAX_FLOAT_PRECISION = 24;
    
    private static final List<String> BLOB_SUB_TYPE_NAMES = Arrays.asList("BINARY", "TEXT", "BLR", "ACL", "RANGES", "SUMMARY", "FORMAT", "TRANSACTION_DESCRIPTION", "EXTERNAL_FILE_DESCRIPTION");
    
    private static final Pattern BLOB_SUB_TYPE_PATTERN = Pattern.compile("(?:SUB_TYPE|,)\\s*(-?)\\s*(\\w+)");
    
    private static final Pattern BLOB_CHARACTER_SET_PATTERN = Pattern.compile("\\bCHAR(ACTER)?\\s+SET\\b");
    
    private static final Map<String, Integer> CAST_DATA_TYPES = new HashMap<>(23, 1F);
    
    static {
        CAST_DATA_TYPES.put("CHAR", Types.CHAR);
        CAST_DATA_TYPES.put("CHARACTER", Types.CHAR);
        CAST_DATA_TYPES.put("NCHAR", Types.CHAR);
        CAST_DATA_TYPES.put("NATIONAL CHAR", Types.CHAR);
        CAST_DATA_TYPES.put("NATIONAL CHARACTER", Types.CHAR);
        CAST_DATA_TYPES.put("VARCHAR", Types.VARCHAR);
        CAST_DATA_TYPES.put("CHAR VARYING", Types.VARCHAR);
        CAST_DATA_TYPES.put("CHARACTER VARYING", Types.VARCHAR);
        CAST_DATA_TYPES.put("NATIONAL CHAR VARYING", Types.VARCHAR);
        CAST_DATA_TYPES.put("NATIONAL CHARACTER VARYING", Types.VARCHAR);
        CAST_DATA_TYPES.put("VARBINARY", Types.VARBINARY);
        CAST_DATA_TYPES.put("SMALLINT", Types.SMALLINT);
        CAST_DATA_TYPES.put("INT", Types.INTEGER);
        CAST_DATA_TYPES.put("INTEGER", Types.INTEGER);
        CAST_DATA_TYPES.put("BIGINT", Types.BIGINT);
        CAST_DATA_TYPES.put("FLOAT", Types.FLOAT);
        CAST_DATA_TYPES.put("REAL", Types.FLOAT);
        CAST_DATA_TYPES.put("DOUBLE PRECISION", Types.DOUBLE);
        CAST_DATA_TYPES.put("DATE", Types.DATE);
        CAST_DATA_TYPES.put("TIME", Types.TIME);
        CAST_DATA_TYPES.put("TIMESTAMP", Types.TIMESTAMP);
        CAST_DATA_TYPES.put("TIMESTAMP WITH TIME ZONE", Types.TIMESTAMP_WITH_TIMEZONE);
        CAST_DATA_TYPES.put("BOOLEAN", Types.BOOLEAN);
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
                        processDescribe(sqlStatementContext, returnPacket.getDescribeSelect(), true, serverPreparedStatement);
                    } else {
                        skipDescribe();
                    }
                    break;
                case BIND:
                    if (statementType.isBindDescribable()) {
                        processDescribe(sqlStatementContext, returnPacket.getDescribeBind(), false, serverPreparedStatement);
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
            if (null == returningSegment) {
                return FirebirdSQLInfoReturnValue.INSERT;
            }
            return ((InsertStatement) statement).getInsertSelect().isPresent() ? FirebirdSQLInfoReturnValue.SELECT : FirebirdSQLInfoReturnValue.EXEC_PROCEDURE;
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
    
    private void processDescribe(final SQLStatementContext sqlStatementContext, final Collection<FirebirdReturnColumnPacket> describeColumns, final boolean returnAll,
                                 final FirebirdServerPreparedStatement serverPreparedStatement) {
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
                    processParameters(sqlStatementContext, database, schema, describeColumns, requestedItems, serverPreparedStatement);
                }
                return;
            }
        }
    }
    
    private void processReturnValues(final SQLStatementContext sqlStatementContext, final Supplier<ShardingSphereDatabase> database, final Supplier<Optional<ShardingSphereSchema>> schema,
                                     final Collection<FirebirdReturnColumnPacket> describeColumns, final Collection<FirebirdSQLInfoPacketType> requestedItems) {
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
        for (String each : getReturningTableNames(sqlStatementContext)) {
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
    
    private Collection<String> getReturningTableNames(final SQLStatementContext sqlStatementContext) {
        if (sqlStatementContext instanceof InsertStatementContext) {
            return ((InsertStatementContext) sqlStatementContext).getSqlStatement().getTable().map(optional -> Collections.singleton(optional.getTableName().getIdentifier().getValue()))
                    .orElseGet(Collections::emptySet);
        }
        return getTableNames(sqlStatementContext);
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
        ShardingSphereTable result = findTable(tableName, database, schema);
        ShardingSpherePreconditions.checkNotNull(result, () -> new TableNotFoundException(tableName));
        return result;
    }
    
    @Nullable
    private ShardingSphereTable findTable(final String tableName, final Supplier<ShardingSphereDatabase> database, final Supplier<Optional<ShardingSphereSchema>> schema) {
        ShardingSphereTable result = schema.get().map(optional -> optional.getTable(tableName)).orElse(null);
        if (null == result) {
            result = database.get().getSchema("system_tables").getTable(tableName);
        }
        if (null != result) {
            loadColumnMetaData(database.get(), tableName);
        }
        return result;
    }
    
    @SneakyThrows(SQLException.class)
    private void loadColumnMetaData(final ShardingSphereDatabase database, final String tableName) {
        if (!isFirebirdStorage(database) || FirebirdNumericColumnScaleRegistry.isLoaded(connectionSession.getCurrentDatabaseName(), getActualTableName(tableName))) {
            return;
        }
        GenericSchemaBuilderMaterial material = new GenericSchemaBuilderMaterial(database.getResourceMetaData().getStorageUnits(), database.getRuleMetaData().getRules(),
                ProxyContext.getInstance().getContextManager().getMetaDataContexts().getMetaData().getProps(),
                DefaultSchemaNameResolver.resolveProtocol(database.getProtocolType(), database.getName()), database.getIdentifierContext());
        MetaDataLoader.load(SchemaMetaDataUtils.getMetaDataLoaderMaterials(Collections.singleton(tableName), database.getProtocolType(), material));
    }
    
    private boolean isFirebirdStorage(final ShardingSphereDatabase database) {
        for (StorageUnit each : database.getResourceMetaData().getStorageUnits().values()) {
            if (database.getProtocolType().equals(each.getStorageType())) {
                return true;
            }
        }
        return false;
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
    
    private Collection<String> getTableNames(final SQLStatementContext sqlStatementContext) {
        TablesContext tablesContext = sqlStatementContext.getTablesContext();
        return null == tablesContext ? Collections.emptyList() : tablesContext.getTableNames();
    }
    
    @HighFrequencyInvocation
    private void processParameters(final SQLStatementContext sqlStatementContext, final Supplier<ShardingSphereDatabase> database, final Supplier<Optional<ShardingSphereSchema>> schema,
                                   final Collection<FirebirdReturnColumnPacket> describeColumns, final Collection<FirebirdSQLInfoPacketType> requestedItems,
                                   final FirebirdServerPreparedStatement serverPreparedStatement) {
        Map<Integer, ExpressionSegment> parameterTypes = new FirebirdParameterTypeExtractor(sqlStatementContext).extract();
        int paramsCount = sqlStatementContext.getSqlStatement().getParameterMarkers().size();
        for (int i = 0; i < paramsCount; i++) {
            ExpressionSegment parameterType = parameterTypes.get(i);
            if (parameterType instanceof ColumnSegment) {
                processColumnParameter((ColumnSegment) parameterType, database, schema, describeColumns, requestedItems, serverPreparedStatement, i);
            } else if (parameterType instanceof DataTypeSegment) {
                processCastParameter((DataTypeSegment) parameterType, describeColumns, requestedItems, serverPreparedStatement, i);
            } else {
                processUnknownParameter(describeColumns, requestedItems, i + 1);
            }
        }
    }
    
    private void processColumnParameter(final ColumnSegment columnSegment, final Supplier<ShardingSphereDatabase> database, final Supplier<Optional<ShardingSphereSchema>> schema,
                                        final Collection<FirebirdReturnColumnPacket> describeColumns, final Collection<FirebirdSQLInfoPacketType> requestedItems,
                                        final FirebirdServerPreparedStatement serverPreparedStatement, final int parameterIndex) {
        String tableName = columnSegment.getColumnBoundInfo().getOriginalTable().getValue();
        ShardingSphereTable table = tableName.isEmpty() ? null : findTable(tableName, database, schema);
        ShardingSphereColumn column = null == table ? null : table.getColumn(columnSegment.getColumnBoundInfo().getOriginalColumn().getValue());
        if (null == column || Types.TIME_WITH_TIMEZONE == column.getDataType()) {
            processUnknownParameter(describeColumns, requestedItems, parameterIndex + 1);
            return;
        }
        if (isExactNumericDataType(column.getDataType())) {
            addExactNumericParameter(serverPreparedStatement, table, column, parameterIndex);
            processUnknownParameter(describeColumns, requestedItems, parameterIndex + 1);
            return;
        }
        IdentifierValue tableAlias = columnSegment.getOwner().map(OwnerSegment::getIdentifier).orElse(null);
        if (!isCharacterType(column.getDataType()) || isBlobColumn(table, column)) {
            processColumn(describeColumns, requestedItems, table, column, tableAlias, columnSegment.getIdentifier(), parameterIndex + 1);
            return;
        }
        EncodingDefinition encodingDefinition = FirebirdEncodingUtils.getEncodingDefinition(getCharset());
        int columnLength = Math.min(resolveColumnLength(table, column) * encodingDefinition.getMaxBytesPerChar(), MAX_VARCHAR_LENGTH);
        describeColumns.add(new FirebirdReturnColumnPacket(requestedItems, parameterIndex + 1, table, column, null == tableAlias ? table.getName() : tableAlias.getValue(),
                columnSegment.getIdentifier().getValue(), connectionSession.getConnectionContext().getGrantee().getUsername(), columnLength, false, encodingDefinition.getFirebirdCharacterSetId()));
    }
    
    private void processUnknownParameter(final Collection<FirebirdReturnColumnPacket> describeColumns, final Collection<FirebirdSQLInfoPacketType> requestedItems, final int idx) {
        ShardingSphereColumn column = new ShardingSphereColumn(null, Types.VARCHAR, false, false, true, true, false, false);
        String owner = connectionSession.getConnectionContext().getGrantee().getUsername();
        describeColumns.add(new FirebirdReturnColumnPacket(requestedItems, idx, LITERAL_TABLE, column, null, null, owner, MAX_VARCHAR_LENGTH, false, null));
    }
    
    private boolean isExactNumericDataType(final int dataType) {
        return Types.DECIMAL == dataType || Types.NUMERIC == dataType;
    }
    
    private void addExactNumericParameter(final FirebirdServerPreparedStatement serverPreparedStatement, final ShardingSphereTable table, final ShardingSphereColumn column, final int parameterIndex) {
        serverPreparedStatement.getExactNumericParameterIndexes().add(parameterIndex);
        OptionalInt scale = FirebirdNumericColumnScaleRegistry.findColumnScale(connectionSession.getCurrentDatabaseName(), getActualTableName(table.getName()), column.getName());
        if (scale.isPresent()) {
            serverPreparedStatement.getExactNumericParameterScales().put(parameterIndex, scale.getAsInt());
        }
    }
    
    private boolean isCharacterType(final int dataType) {
        return Types.CHAR == dataType || Types.VARCHAR == dataType;
    }
    
    private Charset getCharset() {
        return connectionSession.getAttributeMap().attr(CommonConstants.CHARSET_ATTRIBUTE_KEY).get();
    }
    
    private void processCastParameter(final DataTypeSegment dataType, final Collection<FirebirdReturnColumnPacket> describeColumns, final Collection<FirebirdSQLInfoPacketType> requestedItems,
                                      final FirebirdServerPreparedStatement serverPreparedStatement, final int parameterIndex) {
        Optional<Integer> castDataType = findCastDataType(dataType);
        if (!castDataType.isPresent()) {
            processUnknownParameter(describeColumns, requestedItems, parameterIndex + 1);
            return;
        }
        if (isDynamicLengthType(castDataType.get())) {
            processCharacterCastParameter(dataType, castDataType.get(), describeColumns, requestedItems, serverPreparedStatement, parameterIndex);
            return;
        }
        ShardingSphereColumn column = new ShardingSphereColumn(null, castDataType.get(), false, false, true, true, false, false);
        String owner = connectionSession.getConnectionContext().getGrantee().getUsername();
        boolean blobColumn = Types.BLOB == castDataType.get();
        Integer blobSubtype = blobColumn ? getCastBlobSubtype(dataType.getDataTypeName().toUpperCase(Locale.ENGLISH)) : null;
        describeColumns.add(new FirebirdReturnColumnPacket(requestedItems, parameterIndex + 1, LITERAL_TABLE, column, null, null, owner, null, blobColumn, blobSubtype));
    }
    
    private Optional<Integer> findCastDataType(final DataTypeSegment dataType) {
        String dataTypeName = dataType.getDataTypeName().toUpperCase(Locale.ENGLISH);
        if ("BLOB".equals(dataTypeName) || dataTypeName.startsWith("BLOB ")) {
            return Optional.of(Types.BLOB);
        }
        if ("FLOAT".equals(dataTypeName) && dataType.getDataTypeLength().map(DataTypeLengthSegment::getPrecision).orElse(0) > MAX_FLOAT_PRECISION) {
            return Optional.of(Types.DOUBLE);
        }
        return Optional.ofNullable(CAST_DATA_TYPES.get(dataTypeName));
    }
    
    private void processCharacterCastParameter(final DataTypeSegment dataType, final int castDataType, final Collection<FirebirdReturnColumnPacket> describeColumns,
                                               final Collection<FirebirdSQLInfoPacketType> requestedItems, final FirebirdServerPreparedStatement serverPreparedStatement, final int parameterIndex) {
        boolean fixedLength = Types.CHAR == castDataType;
        EncodingDefinition encodingDefinition = FirebirdEncodingUtils.getEncodingDefinition(Types.VARBINARY == castDataType ? "BINARY" : dataType.getCharacterSet().orElse(""), getCharset());
        int maxColumnLength = fixedLength ? MAX_CHAR_LENGTH : MAX_VARCHAR_LENGTH;
        int characterLength = dataType.getDataTypeLength().map(DataTypeLengthSegment::getPrecision).orElse(fixedLength ? 1 : maxColumnLength);
        int columnLength = (int) Math.min((long) characterLength * encodingDefinition.getMaxBytesPerChar(), maxColumnLength);
        if (fixedLength) {
            serverPreparedStatement.getFixedLengthParameterLengths().put(parameterIndex, characterLength);
        }
        ShardingSphereColumn column = new ShardingSphereColumn(null, fixedLength ? Types.BINARY : Types.VARCHAR, false, false, true, true, false, false);
        String owner = connectionSession.getConnectionContext().getGrantee().getUsername();
        describeColumns.add(
                new FirebirdReturnColumnPacket(requestedItems, parameterIndex + 1, LITERAL_TABLE, column, null, null, owner, columnLength, false, encodingDefinition.getFirebirdCharacterSetId()));
    }
    
    private int getCastBlobSubtype(final String dataTypeName) {
        Matcher matcher = BLOB_SUB_TYPE_PATTERN.matcher(dataTypeName);
        if (!matcher.find()) {
            return BLOB_SUB_TYPE_NAMES.indexOf(BLOB_CHARACTER_SET_PATTERN.matcher(dataTypeName).find() ? "TEXT" : "BINARY");
        }
        String subtype = matcher.group(2);
        return Character.isDigit(subtype.charAt(0)) ? Integer.parseInt(matcher.group(1).concat(subtype)) : BLOB_SUB_TYPE_NAMES.indexOf(subtype);
    }
    
    private void processExpressionProjection(final ExpressionProjection expr, final Collection<FirebirdReturnColumnPacket> describeColumns, final Collection<FirebirdSQLInfoPacketType> requestedItems,
                                             final int columnCount) {
        ExpressionSegment exprSegment = expr.getExpressionSegment().getExpr();
        if (exprSegment instanceof FunctionSegment) {
            String functionName = ((FunctionSegment) exprSegment).getFunctionName();
            processCustomColumn(null, functionName, expr.getAlias().orElse(null), getFunctionType(functionName), describeColumns, requestedItems, columnCount);
        } else if (exprSegment instanceof AggregationProjectionSegment) {
            String functionName = ((AggregationProjectionSegment) exprSegment).getType().name();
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
        Integer columnLength = !blobColumn && isDynamicLengthType(column.getDataType()) ? resolveColumnLength(table, column) : null;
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
    
    private Integer resolveBlobSubtype(final ShardingSphereTable table, final ShardingSphereColumn column) {
        OptionalInt subtype = FirebirdBlobInfoRegistry.findBlobSubtype(connectionSession.getCurrentDatabaseName(), getActualTableName(table.getName()), column.getName());
        return subtype.isPresent() ? subtype.getAsInt() : null;
    }
    
    private int resolveColumnLength(final ShardingSphereTable table, final ShardingSphereColumn column) {
        return null == table.getName()
                ? MAX_VARCHAR_LENGTH
                : FirebirdNonFixedLengthColumnSizeRegistry.findColumnSize(connectionSession.getCurrentDatabaseName(), getActualTableName(table.getName()), column.getName()).orElse(MAX_VARCHAR_LENGTH);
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
