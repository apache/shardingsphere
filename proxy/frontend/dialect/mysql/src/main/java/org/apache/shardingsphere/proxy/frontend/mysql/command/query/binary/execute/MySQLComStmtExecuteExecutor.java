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

package org.apache.shardingsphere.proxy.frontend.mysql.command.query.binary.execute;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.exception.mysql.exception.UnsupportedPreparedStatementException;
import org.apache.shardingsphere.database.protocol.binary.BinaryCell;
import org.apache.shardingsphere.database.protocol.binary.BinaryRow;
import org.apache.shardingsphere.database.protocol.mysql.constant.MySQLBinaryColumnType;
import org.apache.shardingsphere.database.protocol.mysql.constant.MySQLConstants;
import org.apache.shardingsphere.database.protocol.mysql.constant.MySQLNewParametersBoundFlag;
import org.apache.shardingsphere.database.protocol.mysql.packet.MySQLPacket;
import org.apache.shardingsphere.database.protocol.mysql.packet.command.query.binary.MySQLPreparedStatementParameterType;
import org.apache.shardingsphere.database.protocol.mysql.packet.command.query.binary.execute.MySQLBinaryResultSetRowPacket;
import org.apache.shardingsphere.database.protocol.mysql.packet.command.query.binary.execute.MySQLComStmtExecutePacket;
import org.apache.shardingsphere.database.protocol.packet.DatabasePacket;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.binder.context.aware.ParameterAware;
import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.hint.HintValueContext;
import org.apache.shardingsphere.infra.session.query.QueryContext;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.proxy.backend.context.ProxyContext;
import org.apache.shardingsphere.proxy.backend.handler.ProxyBackendHandler;
import org.apache.shardingsphere.proxy.backend.handler.ProxyBackendHandlerFactory;
import org.apache.shardingsphere.proxy.backend.mysql.response.header.query.MySQLQueryHeaderBuilder;
import org.apache.shardingsphere.proxy.backend.response.data.QueryResponseCell;
import org.apache.shardingsphere.proxy.backend.response.header.ResponseHeader;
import org.apache.shardingsphere.proxy.backend.response.header.query.QueryHeader;
import org.apache.shardingsphere.proxy.backend.response.header.query.QueryResponseHeader;
import org.apache.shardingsphere.proxy.backend.response.header.update.UpdateResponseHeader;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.frontend.command.executor.QueryCommandExecutor;
import org.apache.shardingsphere.proxy.frontend.command.executor.ResponseType;
import org.apache.shardingsphere.proxy.frontend.mysql.command.ServerStatusFlagCalculator;
import org.apache.shardingsphere.proxy.frontend.mysql.command.query.binary.MySQLServerPreparedStatement;
import org.apache.shardingsphere.proxy.frontend.mysql.command.query.builder.ResponsePacketBuilder;

import java.sql.SQLException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * COM_STMT_EXECUTE command executor for MySQL.
 */
@RequiredArgsConstructor
public final class MySQLComStmtExecuteExecutor implements QueryCommandExecutor {
    
    private final MySQLComStmtExecutePacket packet;
    
    private final ConnectionSession connectionSession;
    
    private ProxyBackendHandler proxyBackendHandler;
    
    private List<QueryHeader> queryHeaders;
    
    private ZoneId timestampTimeZone;
    
    @Getter
    private ResponseType responseType;
    
    @Override
    public Collection<DatabasePacket> execute() throws SQLException {
        MySQLServerPreparedStatement preparedStatement = updateAndGetPreparedStatement();
        Set<Integer> longDataIndexes = preparedStatement.getLongDataIndexes();
        List<Object> params;
        if (longDataIndexes.isEmpty()) {
            params = readParameters(preparedStatement, longDataIndexes);
        } else {
            try {
                params = readParameters(preparedStatement, longDataIndexes);
                preparedStatement.applyLongData(params, packet.getPayload().getCharset());
            } finally {
                preparedStatement.clearLongData();
            }
        }
        SQLStatementContext sqlStatementContext = preparedStatement.getSqlStatementContext();
        if (sqlStatementContext instanceof ParameterAware) {
            ((ParameterAware) sqlStatementContext).bindParameters(params);
        }
        QueryContext queryContext = new QueryContext(sqlStatementContext, preparedStatement.getSql(), params, new HintValueContext(preparedStatement.getHintValueContext()),
                connectionSession.getConnectionContext(), ProxyContext.getInstance().getContextManager().getMetaDataContexts().getMetaData(), true);
        proxyBackendHandler = ProxyBackendHandlerFactory.newInstance(TypedSPILoader.getService(DatabaseType.class, "MySQL"), queryContext, connectionSession, true);
        ResponseHeader responseHeader = proxyBackendHandler.execute();
        return responseHeader instanceof QueryResponseHeader ? processQuery((QueryResponseHeader) responseHeader) : processUpdate((UpdateResponseHeader) responseHeader);
    }
    
    private MySQLServerPreparedStatement updateAndGetPreparedStatement() {
        MySQLServerPreparedStatement result = connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(packet.getStatementId());
        if (MySQLNewParametersBoundFlag.PARAMETER_TYPE_EXIST == packet.getNewParametersBoundFlag()) {
            result.getParameterTypes().clear();
            result.getParameterTypes().addAll(packet.getNewParameterTypes());
        }
        return result;
    }
    
    private List<Object> readParameters(final MySQLServerPreparedStatement preparedStatement, final Set<Integer> longDataIndexes) throws SQLException {
        return packet.readParameters(getParameterTypes(preparedStatement), longDataIndexes, preparedStatement.getParameterColumnTypes());
    }
    
    private List<MySQLPreparedStatementParameterType> getParameterTypes(final MySQLServerPreparedStatement preparedStatement) {
        List<MySQLPreparedStatementParameterType> result = preparedStatement.getParameterTypes();
        if (!result.isEmpty()) {
            return result;
        }
        return resolveParameterTypes(preparedStatement, result);
    }
    
    private List<MySQLPreparedStatementParameterType> resolveParameterTypes(final MySQLServerPreparedStatement preparedStatement, final List<MySQLPreparedStatementParameterType> currentTypes) {
        List<MySQLPreparedStatementParameterType> result = packet.getNewParameterTypes();
        if (null != result && !result.isEmpty()) {
            return result;
        }
        int expectedParamCount = preparedStatement.getSqlStatementContext().getSqlStatement().getParameterCount();
        if (expectedParamCount <= 0) {
            return currentTypes;
        }
        if (null == packet.getNullBitmap() || !isAllParametersNull(expectedParamCount)) {
            throw new UnsupportedPreparedStatementException();
        }
        result = new ArrayList<>(expectedParamCount);
        for (int i = 0; i < expectedParamCount; i++) {
            result.add(new MySQLPreparedStatementParameterType(MySQLBinaryColumnType.NULL, 0));
        }
        return result;
    }
    
    private boolean isAllParametersNull(final int expectedParamCount) {
        for (int i = 0; i < expectedParamCount; i++) {
            if (!packet.getNullBitmap().isNullParameter(i)) {
                return false;
            }
        }
        return true;
    }
    
    @HighFrequencyInvocation
    private Collection<DatabasePacket> processQuery(final QueryResponseHeader queryResponseHeader) throws SQLException {
        queryHeaders = queryResponseHeader.getQueryHeaders();
        timestampTimeZone = ResponsePacketBuilder.getTimestampTimeZone(queryResponseHeader, connectionSession);
        responseType = ResponseType.QUERY;
        int characterSet = connectionSession.getAttributeMap().attr(MySQLConstants.CHARACTER_SET_ATTRIBUTE_KEY).get().getId();
        return ResponsePacketBuilder.buildQueryResponsePackets(queryResponseHeader, characterSet, ServerStatusFlagCalculator.calculateFor(connectionSession, true));
    }
    
    private Collection<DatabasePacket> processUpdate(final UpdateResponseHeader updateResponseHeader) {
        responseType = ResponseType.UPDATE;
        return ResponsePacketBuilder.buildUpdateResponsePackets(updateResponseHeader, ServerStatusFlagCalculator.calculateFor(connectionSession, true));
    }
    
    @Override
    public boolean next() throws SQLException {
        return proxyBackendHandler.next();
    }
    
    @Override
    @HighFrequencyInvocation
    public MySQLPacket getQueryRowPacket() throws SQLException {
        return new MySQLBinaryResultSetRowPacket(createBinaryRow(proxyBackendHandler.getRowData().getCells()));
    }
    
    @HighFrequencyInvocation
    private BinaryRow createBinaryRow(final Collection<QueryResponseCell> cells) {
        Collection<BinaryCell> result = new ArrayList<>(cells.size());
        int columnIndex = 0;
        for (QueryResponseCell each : cells) {
            QueryHeader queryHeader = queryHeaders.get(columnIndex++);
            Object value = null == timestampTimeZone ? each.getData() : ResponsePacketBuilder.convertQueryValue(each.getData(), queryHeader, timestampTimeZone);
            boolean yearColumn = MySQLBinaryColumnType.YEAR == queryHeader.getProtocolAttributes().get(MySQLQueryHeaderBuilder.COLUMN_TYPE);
            result.add(new BinaryCell(yearColumn ? MySQLBinaryColumnType.YEAR : MySQLBinaryColumnType.valueOfJDBCType(each.getJdbcType()), value));
        }
        return new BinaryRow(result);
    }
    
    @Override
    public void close() throws SQLException {
        if (null != proxyBackendHandler) {
            proxyBackendHandler.close();
        }
    }
}
