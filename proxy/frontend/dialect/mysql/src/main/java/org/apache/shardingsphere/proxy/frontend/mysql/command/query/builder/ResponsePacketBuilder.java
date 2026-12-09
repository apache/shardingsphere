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

package org.apache.shardingsphere.proxy.frontend.mysql.command.query.builder;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.shardingsphere.database.protocol.mysql.constant.MySQLBinaryColumnType;
import org.apache.shardingsphere.database.protocol.mysql.constant.MySQLCharacterSets;
import org.apache.shardingsphere.database.protocol.mysql.packet.command.query.MySQLColumnDefinition41Packet;
import org.apache.shardingsphere.database.protocol.mysql.packet.command.query.MySQLColumnDefinitionFlag;
import org.apache.shardingsphere.database.protocol.mysql.packet.command.query.MySQLFieldCountPacket;
import org.apache.shardingsphere.database.protocol.mysql.packet.generic.MySQLEofPacket;
import org.apache.shardingsphere.database.protocol.mysql.packet.generic.MySQLOKPacket;
import org.apache.shardingsphere.database.protocol.packet.DatabasePacket;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.proxy.backend.connector.ProxyDatabaseConnectionManager;
import org.apache.shardingsphere.proxy.backend.mysql.handler.admin.executor.sysvar.MySQLSystemVariable;
import org.apache.shardingsphere.proxy.backend.mysql.handler.admin.executor.sysvar.MySQLSystemVariableScope;
import org.apache.shardingsphere.proxy.backend.mysql.response.header.query.MySQLQueryHeaderBuilder;
import org.apache.shardingsphere.proxy.backend.response.header.query.QueryHeader;
import org.apache.shardingsphere.proxy.backend.response.header.query.QueryResponseHeader;
import org.apache.shardingsphere.proxy.backend.response.header.update.UpdateResponseHeader;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;

/**
 * Response packet builder.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ResponsePacketBuilder {
    
    private static final String BINARY_COLUMN_TYPE_KEYWORD = "BINARY";
    
    private static final String BLOB_COLUMN_TYPE_KEYWORD = "BLOB";
    
    private static final Collection<Integer> BINARY_TYPES = new HashSet<>(Arrays.asList(Types.BINARY, Types.VARBINARY, Types.LONGVARBINARY));
    
    /**
     * Build query response packets.
     *
     * @param queryResponseHeader query response header
     * @param sessionCharacterSet MySQL character set id
     * @param statusFlags server status flags
     * @return query response packets
     */
    @HighFrequencyInvocation
    public static Collection<DatabasePacket> buildQueryResponsePackets(final QueryResponseHeader queryResponseHeader, final int sessionCharacterSet, final int statusFlags) {
        Collection<DatabasePacket> result = new LinkedList<>();
        List<QueryHeader> queryHeaders = queryResponseHeader.getQueryHeaders();
        result.add(new MySQLFieldCountPacket(queryHeaders.size()));
        for (QueryHeader each : queryHeaders) {
            int characterSet = BINARY_TYPES.contains(each.getColumnType()) || Types.TIME == each.getColumnType() ? MySQLCharacterSets.BINARY.getId() : sessionCharacterSet;
            MySQLBinaryColumnType columnType = (MySQLBinaryColumnType) each.getProtocolAttributes().get(MySQLQueryHeaderBuilder.COLUMN_TYPE);
            result.add(buildColumnDefinitionPacket(each, characterSet, null == columnType ? MySQLBinaryColumnType.valueOfJDBCType(each.getColumnType()) : columnType));
        }
        result.add(new MySQLEofPacket(statusFlags));
        return result;
    }
    
    /**
     * Build a column definition packet.
     *
     * @param header query header
     * @param characterSet MySQL character set id
     * @param columnType MySQL column type
     * @return column definition packet
     */
    @HighFrequencyInvocation
    public static MySQLColumnDefinition41Packet buildColumnDefinitionPacket(final QueryHeader header, final int characterSet, final MySQLBinaryColumnType columnType) {
        int decimals = (int) header.getProtocolAttributes().getOrDefault(MySQLQueryHeaderBuilder.DECIMALS, header.getDecimals());
        return new MySQLColumnDefinition41Packet(characterSet, getColumnDefinitionFlag(header), header.getSchema(), header.getTable(), header.getTable(), header.getColumnLabel(),
                header.getColumnName(), header.getColumnLength(), columnType, decimals, false);
    }
    
    private static int getColumnDefinitionFlag(final QueryHeader header) {
        int result = 0;
        boolean characterLargeObject = isCharacterLargeObject(header.getColumnType());
        if (header.isPrimaryKey()) {
            result += MySQLColumnDefinitionFlag.PRIMARY_KEY.getValue();
        }
        if (header.isNotNull()) {
            result += MySQLColumnDefinitionFlag.NOT_NULL.getValue();
        }
        if (!header.isSigned() && !characterLargeObject) {
            result += MySQLColumnDefinitionFlag.UNSIGNED.getValue();
        }
        if (header.isAutoIncrement()) {
            result += MySQLColumnDefinitionFlag.AUTO_INCREMENT.getValue();
        }
        if (!characterLargeObject && (header.getColumnTypeName().contains(BINARY_COLUMN_TYPE_KEYWORD) || header.getColumnTypeName().contains(BLOB_COLUMN_TYPE_KEYWORD))) {
            result += MySQLColumnDefinitionFlag.BINARY_COLLATION.getValue();
        }
        if (BINARY_TYPES.contains(header.getColumnType()) || characterLargeObject) {
            result += MySQLColumnDefinitionFlag.BLOB.getValue();
        }
        return result;
    }
    
    private static boolean isCharacterLargeObject(final int jdbcType) {
        return Types.CLOB == jdbcType || Types.NCLOB == jdbcType;
    }
    
    /**
     * Get the frontend time zone for TIMESTAMP conversion.
     *
     * @param queryResponseHeader query response header
     * @param connectionSession connection session
     * @return frontend time zone, or null to retain existing encoding
     * @throws SQLException if backend connection properties cannot be read
     */
    @HighFrequencyInvocation
    public static ZoneId getTimestampTimeZone(final QueryResponseHeader queryResponseHeader, final ConnectionSession connectionSession) throws SQLException {
        for (QueryHeader each : queryResponseHeader.getQueryHeaders()) {
            if (Boolean.TRUE.equals(each.getProtocolAttributes().get(MySQLQueryHeaderBuilder.TIMESTAMP_INSTANT))) {
                String timeZone = MySQLSystemVariable.TIME_ZONE.getValue(MySQLSystemVariableScope.SESSION, connectionSession);
                ZoneId result = ZoneId.of("SYSTEM".equalsIgnoreCase(timeZone) ? MySQLSystemVariable.SYSTEM_TIME_ZONE.getValue(MySQLSystemVariableScope.GLOBAL, connectionSession) : timeZone);
                return result.equals(ZoneId.systemDefault()) || !isTimestampInstantPreserved(connectionSession) ? null : result;
            }
        }
        return null;
    }
    
    private static boolean isTimestampInstantPreserved(final ConnectionSession connectionSession) throws SQLException {
        ProxyDatabaseConnectionManager connectionManager = connectionSession.getDatabaseConnectionManager();
        synchronized (connectionManager.getCachedConnections()) {
            for (Connection each : connectionManager.getCachedConnections().values()) {
                if (!MySQLQueryHeaderBuilder.isTimestampInstantPreserved(each)) {
                    return false;
                }
            }
        }
        return true;
    }
    
    /**
     * Convert query value to protocol fields.
     *
     * @param value query value, or null for SQL NULL
     * @param header query header
     * @param timeZone frontend time zone
     * @return protocol value, or null for SQL NULL
     */
    @HighFrequencyInvocation
    public static Object convertQueryValue(final Object value, final QueryHeader header, final ZoneId timeZone) {
        return value instanceof Timestamp && Boolean.TRUE.equals(header.getProtocolAttributes().get(MySQLQueryHeaderBuilder.TIMESTAMP_INSTANT))
                ? LocalDateTime.ofInstant(((Timestamp) value).toInstant(), timeZone)
                : value;
    }
    
    /**
     * Build update response packets.
     *
     * @param updateResponseHeader update response header
     * @param serverStatusFlag server status flag
     * @return update response packets
     */
    public static Collection<DatabasePacket> buildUpdateResponsePackets(final UpdateResponseHeader updateResponseHeader, final int serverStatusFlag) {
        return Collections.singleton(new MySQLOKPacket(updateResponseHeader.getUpdateCount(), updateResponseHeader.getLastInsertId(), serverStatusFlag));
    }
}
