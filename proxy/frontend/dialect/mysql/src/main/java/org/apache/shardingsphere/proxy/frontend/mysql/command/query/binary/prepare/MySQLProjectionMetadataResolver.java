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

package org.apache.shardingsphere.proxy.frontend.mysql.command.query.binary.prepare;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.connector.core.type.DatabaseTypeFactory;
import org.apache.shardingsphere.database.protocol.mysql.constant.MySQLBinaryColumnType;
import org.apache.shardingsphere.database.protocol.mysql.constant.MySQLCharacterSets;
import org.apache.shardingsphere.database.protocol.mysql.packet.MySQLPacket;
import org.apache.shardingsphere.database.protocol.mysql.packet.command.query.MySQLColumnDefinition41Packet;
import org.apache.shardingsphere.database.protocol.mysql.packet.command.query.MySQLColumnDefinitionFlag;
import org.apache.shardingsphere.driver.jdbc.core.resultset.ShardingSphereResultSetMetaData;
import org.apache.shardingsphere.driver.jdbc.core.resultset.ShardingSphereResultSetUtils;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.SelectStatementContext;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.spi.ShardingSphereServiceLoader;
import org.apache.shardingsphere.proxy.backend.connector.AdvancedProxySQLExecutor;
import org.apache.shardingsphere.proxy.backend.context.ProxyContext;
import org.apache.shardingsphere.proxy.backend.mysql.response.header.query.MySQLQueryHeaderBuilder;
import org.apache.shardingsphere.proxy.backend.response.header.query.QueryHeader;
import org.apache.shardingsphere.proxy.backend.response.header.query.QueryHeaderBuilderEngine;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.frontend.mysql.command.query.binary.MySQLServerPreparedStatement;
import org.apache.shardingsphere.sqlfederation.rule.SQLFederationRule;

import java.sql.PreparedStatement;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;

/**
 * Projection metadata resolver for MySQL prepared statements.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class MySQLProjectionMetadataResolver {
    
    private static final String BINARY_COLUMN_TYPE_KEYWORD = "BINARY";
    
    private static final String BLOB_COLUMN_TYPE_KEYWORD = "BLOB";
    
    private static final Collection<Integer> BINARY_TYPES = new HashSet<>(Arrays.asList(Types.BINARY, Types.VARBINARY, Types.LONGVARBINARY));
    
    /**
     * Resolve projection metadata packets by JDBC metadata.
     *
     * @param connectionSession connection session
     * @param preparedStatement prepared statement
     * @param selectStatementContext select statement context
     * @param characterSet character set
     * @param useNativeYearType whether to preserve native YEAR type
     * @param localPackets local projection packets, empty if unavailable
     * @return column definition packets
     * @throws SQLException SQL exception
     */
    @HighFrequencyInvocation
    public static Collection<MySQLPacket> resolveProjectionPackets(final ConnectionSession connectionSession, final MySQLServerPreparedStatement preparedStatement,
                                                                   final SelectStatementContext selectStatementContext, final int characterSet, final boolean useNativeYearType,
                                                                   final Collection<MySQLPacket> localPackets) throws SQLException {
        boolean nativeYearTypeEnabled = useNativeYearType;
        if (useNativeYearType && !ShardingSphereServiceLoader.getServiceInstances(AdvancedProxySQLExecutor.class).isEmpty()) {
            if (!localPackets.isEmpty()) {
                return localPackets;
            }
            nativeYearTypeEnabled = false;
        }
        try (
                PreparedStatement actualPreparedStatement = localPackets.isEmpty()
                        ? MySQLPreparedStatementMetadataFactory.load(connectionSession, preparedStatement)
                        : MySQLPreparedStatementMetadataFactory.load(connectionSession, preparedStatement, true)) {
            ResultSetMetaData actualResultSetMetaData = null == actualPreparedStatement ? null : actualPreparedStatement.getMetaData();
            if (null == actualResultSetMetaData) {
                return localPackets.isEmpty() ? createDefaultPackets(selectStatementContext, characterSet) : localPackets;
            }
            String databaseName = selectStatementContext.getTablesContext().getDatabaseName().orElseGet(connectionSession::getCurrentDatabaseName);
            ShardingSphereDatabase database = ProxyContext.getInstance().getContextManager().getMetaDataContexts().getMetaData().getDatabase(databaseName);
            ShardingSphereResultSetMetaData resultSetMetaData = new ShardingSphereResultSetMetaData(actualResultSetMetaData, database, selectStatementContext);
            int visibleColumnCount = ShardingSphereResultSetUtils.getVisibleColumnCount(selectStatementContext, actualResultSetMetaData);
            boolean federationEnabled = ProxyContext.getInstance().getContextManager().getMetaDataContexts().getMetaData().getGlobalRuleMetaData().getSingleRule(SQLFederationRule.class)
                    .isSqlFederationEnabled();
            return localPackets.isEmpty()
                    ? createProjectionPackets(actualPreparedStatement, selectStatementContext, resultSetMetaData, database, visibleColumnCount, characterSet, nativeYearTypeEnabled, federationEnabled)
                    : replaceLocalYearPackets(selectStatementContext, resultSetMetaData, database, visibleColumnCount, characterSet, nativeYearTypeEnabled, localPackets);
        }
    }
    
    private static Collection<MySQLPacket> createDefaultPackets(final SelectStatementContext selectStatementContext, final int characterSet) {
        Collection<MySQLPacket> result = new ArrayList<>(selectStatementContext.getProjectionsContext().getExpandProjections().size());
        for (int index = 0; index < selectStatementContext.getProjectionsContext().getExpandProjections().size(); index++) {
            result.add(new MySQLColumnDefinition41Packet(characterSet, 0, "", "", "", "", "", 0, MySQLBinaryColumnType.VAR_STRING, 0, false));
        }
        return result;
    }
    
    private static Collection<MySQLPacket> createProjectionPackets(final PreparedStatement preparedStatement, final SelectStatementContext selectStatementContext,
                                                                   final ShardingSphereResultSetMetaData resultSetMetaData, final ShardingSphereDatabase database, final int visibleColumnCount,
                                                                   final int characterSet, final boolean useNativeYearType, final boolean federationEnabled) throws SQLException {
        QueryHeaderBuilderEngine queryHeaderBuilderEngine = new QueryHeaderBuilderEngine(database.getProtocolType());
        Collection<MySQLPacket> result = new ArrayList<>(visibleColumnCount);
        DatabaseType actualType = null;
        for (int columnIndex = 1; columnIndex <= visibleColumnCount; columnIndex++) {
            QueryHeader queryHeader = queryHeaderBuilderEngine.build(selectStatementContext, resultSetMetaData, database, columnIndex);
            MySQLBinaryColumnType columnType = MySQLBinaryColumnType.valueOfJDBCType(queryHeader.getColumnType());
            boolean mysqlYear = useNativeYearType && "YEAR".equalsIgnoreCase(resultSetMetaData.getColumnTypeName(columnIndex));
            boolean mysqlTemporal = !federationEnabled && isTemporal(resultSetMetaData, columnIndex, queryHeader.getDecimals());
            if (mysqlYear || mysqlTemporal) {
                if (null == actualType) {
                    actualType = DatabaseTypeFactory.get(preparedStatement.getConnection().getMetaData());
                }
                if ("MySQL".equals(actualType.getType())) {
                    columnType = getNativeColumnType(queryHeader, mysqlYear);
                }
            }
            if (mysqlTemporal && "MySQL".equals(actualType.getType())) {
                MySQLQueryHeaderBuilder.appendTemporalPrecision(queryHeader);
            }
            result.add(createMySQLColumnDefinition41Packet(queryHeader, characterSet, columnType));
        }
        return result;
    }
    
    private static boolean isTemporal(final ResultSetMetaData resultSetMetaData, final int columnIndex, final int decimals) throws SQLException {
        return Types.TIMESTAMP == resultSetMetaData.getColumnType(columnIndex) && ("DATETIME".equalsIgnoreCase(resultSetMetaData.getColumnTypeName(columnIndex))
                || 0 == decimals && "TIMESTAMP".equalsIgnoreCase(resultSetMetaData.getColumnTypeName(columnIndex)));
    }
    
    private static MySQLBinaryColumnType getNativeColumnType(final QueryHeader queryHeader, final boolean mysqlYear) {
        if (mysqlYear) {
            return MySQLBinaryColumnType.YEAR;
        }
        return Types.TIMESTAMP == queryHeader.getColumnType() && "DATETIME".equalsIgnoreCase(queryHeader.getColumnTypeName())
                ? MySQLBinaryColumnType.DATETIME
                : MySQLBinaryColumnType.valueOfJDBCType(queryHeader.getColumnType());
    }
    
    private static MySQLColumnDefinition41Packet createMySQLColumnDefinition41Packet(final QueryHeader queryHeader, final int characterSet, final MySQLBinaryColumnType columnType) {
        int actualCharacterSet = BINARY_TYPES.contains(queryHeader.getColumnType()) ? MySQLCharacterSets.BINARY.getId() : characterSet;
        int decimals = (int) queryHeader.getProtocolAttributes().getOrDefault(MySQLQueryHeaderBuilder.DECIMALS, queryHeader.getDecimals());
        return new MySQLColumnDefinition41Packet(actualCharacterSet, getColumnDefinitionFlag(queryHeader), queryHeader.getSchema(), queryHeader.getTable(), queryHeader.getTable(),
                queryHeader.getColumnLabel(), queryHeader.getColumnName(), queryHeader.getColumnLength(), columnType, decimals, false);
    }
    
    private static int getColumnDefinitionFlag(final QueryHeader queryHeader) {
        int result = 0;
        boolean characterLargeObject = isCharacterLargeObject(queryHeader.getColumnType());
        if (queryHeader.isPrimaryKey()) {
            result += MySQLColumnDefinitionFlag.PRIMARY_KEY.getValue();
        }
        if (queryHeader.isNotNull()) {
            result += MySQLColumnDefinitionFlag.NOT_NULL.getValue();
        }
        if (!queryHeader.isSigned() && !characterLargeObject) {
            result += MySQLColumnDefinitionFlag.UNSIGNED.getValue();
        }
        if (queryHeader.isAutoIncrement()) {
            result += MySQLColumnDefinitionFlag.AUTO_INCREMENT.getValue();
        }
        if (!characterLargeObject
                && (queryHeader.getColumnTypeName().contains(BINARY_COLUMN_TYPE_KEYWORD) || queryHeader.getColumnTypeName().contains(BLOB_COLUMN_TYPE_KEYWORD))) {
            result += MySQLColumnDefinitionFlag.BINARY_COLLATION.getValue();
        }
        if (BINARY_TYPES.contains(queryHeader.getColumnType()) || characterLargeObject) {
            result += MySQLColumnDefinitionFlag.BLOB.getValue();
        }
        return result;
    }
    
    private static boolean isCharacterLargeObject(final int jdbcType) {
        return Types.CLOB == jdbcType || Types.NCLOB == jdbcType;
    }
    
    private static Collection<MySQLPacket> replaceLocalYearPackets(final SelectStatementContext selectStatementContext, final ShardingSphereResultSetMetaData resultSetMetaData,
                                                                   final ShardingSphereDatabase database, final int visibleColumnCount, final int characterSet, final boolean useNativeYearType,
                                                                   final Collection<MySQLPacket> localPackets) throws SQLException {
        QueryHeaderBuilderEngine queryHeaderBuilderEngine = new QueryHeaderBuilderEngine(database.getProtocolType());
        List<MySQLPacket> result = new ArrayList<>(localPackets);
        for (int columnIndex = 1; columnIndex <= visibleColumnCount; columnIndex++) {
            if (!useNativeYearType || !"YEAR".equalsIgnoreCase(resultSetMetaData.getColumnTypeName(columnIndex))) {
                continue;
            }
            QueryHeader queryHeader = queryHeaderBuilderEngine.build(selectStatementContext, resultSetMetaData, database, columnIndex);
            result.set(columnIndex - 1, createMySQLColumnDefinition41Packet(queryHeader, characterSet, MySQLBinaryColumnType.YEAR));
        }
        return result;
    }
}
