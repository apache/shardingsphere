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

package org.apache.shardingsphere.proxy.frontend.firebird.command.query.batch;

import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidBatchHandleException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidTransactionHandleException;
import org.apache.shardingsphere.database.protocol.firebird.err.FirebirdStatusVector;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.FirebirdBinaryColumnType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdBatchColumnDescriptor;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdBatchExecuteCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdBatchStatement;
import org.apache.shardingsphere.database.protocol.firebird.packet.generic.FirebirdBatchCompletionStateResponse;
import org.apache.shardingsphere.database.protocol.packet.DatabasePacket;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.frontend.command.executor.CommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.FirebirdServerPreparedStatement;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob.FirebirdBlobContentResolver;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.transaction.FirebirdTransactionIdGenerator;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

@RequiredArgsConstructor
public final class FirebirdBatchExecuteCommandExecutor implements CommandExecutor {
    
    private final FirebirdBatchExecuteCommandPacket packet;
    
    private final ConnectionSession connectionSession;
    
    @Override
    public Collection<DatabasePacket> execute() throws SQLException {
        FirebirdBatchStatementManager batchStatementManager = FirebirdBatchStatementManager.getInstance();
        FirebirdBatchStatement batchStatement = batchStatementManager.getBatchStatement(connectionSession.getConnectionId(), packet.getStatementHandle());
        ShardingSpherePreconditions.checkNotNull(batchStatement, () -> new InvalidBatchHandleException(packet.getStatementHandle()));
        validateTransactionHandle();
        if (batchStatement.getParameterValues().isEmpty()) {
            batchStatementManager.resetBatchStatement(batchStatement);
            return Collections.singleton(new FirebirdBatchCompletionStateResponse().setHandle(packet.getStatementHandle()).setRecordsCount(0).setUpdateCounts(new int[0]));
        }
        FirebirdServerPreparedStatement preparedStatement = connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(batchStatement.getStatementHandle());
        FirebirdBatchedStatementsExecutor executor = new FirebirdBatchedStatementsExecutor(connectionSession, preparedStatement, getParameterValues(batchStatement), batchStatement.isMultiError());
        FirebirdBatchCompletion completion = executor.executeBatch();
        batchStatementManager.resetBatchStatement(batchStatement);
        return Collections.singleton(createResponse(completion, batchStatement.isRecordCounts()));
    }
    
    private void validateTransactionHandle() {
        ShardingSpherePreconditions.checkState(FirebirdTransactionIdGenerator.getInstance().isTransactionActive(connectionSession.getConnectionId(), packet.getTransactionHandle()),
                () -> new InvalidTransactionHandleException(packet.getTransactionHandle()));
    }
    
    @HighFrequencyInvocation
    private List<List<Object>> getParameterValues(final FirebirdBatchStatement batchStatement) {
        List<FirebirdBatchColumnDescriptor> columns = batchStatement.getColumnDescriptors();
        if (!hasBlobColumn(columns)) {
            return batchStatement.getParameterValues();
        }
        int connectionId = connectionSession.getConnectionId();
        int transactionId = FirebirdTransactionIdGenerator.getInstance().resolveTransactionId(connectionId, packet.getTransactionHandle());
        List<List<Object>> result = new ArrayList<>(batchStatement.getParameterValues().size());
        for (List<Object> each : batchStatement.getParameterValues()) {
            result.add(bindBlobParameters(each, columns, connectionId, transactionId));
        }
        return result;
    }
    
    private boolean hasBlobColumn(final Collection<FirebirdBatchColumnDescriptor> columns) {
        for (FirebirdBatchColumnDescriptor each : columns) {
            if (FirebirdBinaryColumnType.BLOB == each.getType()) {
                return true;
            }
        }
        return false;
    }
    
    private List<Object> bindBlobParameters(final List<Object> params, final List<FirebirdBatchColumnDescriptor> columns, final int connectionId, final int transactionId) {
        List<Object> result = new ArrayList<>(params.size());
        for (int i = 0; i < params.size(); i++) {
            Object value = params.get(i);
            result.add(FirebirdBinaryColumnType.BLOB == columns.get(i).getType() && null != value ? FirebirdBlobContentResolver.resolve(connectionId, transactionId, (Long) value) : value);
        }
        return result;
    }
    
    private FirebirdBatchCompletionStateResponse createResponse(final FirebirdBatchCompletion completion, final boolean recordCounts) {
        FirebirdBatchCompletionStateResponse result = new FirebirdBatchCompletionStateResponse()
                .setHandle(packet.getStatementHandle())
                .setRecordsCount(completion.getRecordsCount())
                .setUpdateCounts(recordCounts ? completion.getUpdateCounts() : new int[0]);
        for (FirebirdBatchCompletion.Failure each : completion.getFailures()) {
            result.addDetailedError(each.getMessageIndex(), new FirebirdStatusVector(each.getCause()));
        }
        return result;
    }
}
