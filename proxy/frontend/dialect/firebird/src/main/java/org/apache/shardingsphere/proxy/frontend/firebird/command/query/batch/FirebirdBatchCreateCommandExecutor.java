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

import io.netty.buffer.ByteBuf;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.database.exception.core.exception.protocol.DatabaseProtocolException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.BatchAlreadyOpenedException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.BatchParametersRequiredException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidBatchMessageFormatException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidBatchParameterVersionException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidBatchStatementTypeException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidStatementHandleException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.UnpreparedStatementException;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdBatchCreateCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdBatchRegistry;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdParseBatchBlr;
import org.apache.shardingsphere.database.protocol.firebird.packet.generic.FirebirdGenericResponsePacket;
import org.apache.shardingsphere.database.protocol.packet.DatabasePacket;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.frontend.command.executor.CommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.FirebirdServerPreparedStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.ddl.ExecuteStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.DMLStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.DeleteStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.InsertStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.MergeStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.UpdateStatement;

import java.util.Collection;
import java.util.Collections;

/**
 * Create Batch command executor for Firebird.
 */
@RequiredArgsConstructor
public final class FirebirdBatchCreateCommandExecutor implements CommandExecutor {
    
    private static final long DEFAULT_BUFFER_SIZE = 16L * 1024 * 1024;
    
    private static final long MAX_BUFFER_SIZE = 256L * 1024 * 1024;
    
    private static final int BATCH_VERSION_1 = 1;
    
    private static final int TAG_MULTIERROR = 1;
    
    private static final int TAG_RECORD_COUNTS = 2;
    
    private static final int TAG_BUFFER_BYTES_SIZE = 3;
    
    private static final int TAG_BLOB_POLICY = 4;
    
    private static final int WIDE_CLUMPLET_LENGTH_SIZE = 4;
    
    private static final int INTEGER_VALUE_LENGTH = 4;
    
    private final FirebirdBatchCreateCommandPacket packet;
    
    private final ConnectionSession connectionSession;
    
    @Override
    public Collection<DatabasePacket> execute() {
        int statementId = packet.getStatementHandle();
        FirebirdServerPreparedStatement preparedStatement = connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(statementId);
        ShardingSpherePreconditions.checkNotNull(preparedStatement, () -> new InvalidStatementHandleException(statementId));
        int connectionId = connectionSession.getConnectionId();
        ShardingSpherePreconditions.checkState(null == FirebirdBatchStatementManager.getInstance().getBatchStatement(connectionId, statementId), () -> new BatchAlreadyOpenedException(statementId));
        SQLStatement sqlStatement = preparedStatement.getSqlStatementContext().getSqlStatement();
        if (!isBatchCapableStatement(sqlStatement)) {
            preflightRejectedBatch(connectionId, statementId);
            throw new UnpreparedStatementException();
        }
        if (!isSupportedBatchStatement(sqlStatement)) {
            preflightRejectedBatch(connectionId, statementId);
            throw new InvalidBatchStatementTypeException();
        }
        if (0 == sqlStatement.getParameterCount()) {
            preflightRejectedBatch(connectionId, statementId);
            throw new BatchParametersRequiredException(statementId);
        }
        ByteBuf batchBlr = packet.getBatchBlr();
        FirebirdParseBatchBlr messageFormat = FirebirdParseBatchBlr.parse(batchBlr, batchBlr.readableBytes());
        ShardingSpherePreconditions.checkNotEmpty(messageFormat.getFields(), () -> new BatchParametersRequiredException(statementId));
        validateMessageLength(messageFormat.getMessageLength());
        BatchParameters batchParams = BatchParameters.parse(packet.getBatchParametersBuffer());
        FirebirdBatchStatementManager.getInstance().registerBatchStatement(connectionId, statementId, messageFormat.getFields(), batchParams.getBufferSize(), batchParams.isRecordCounts(),
                batchParams.isMultiError());
        return Collections.singleton(new FirebirdGenericResponsePacket().setHandle(statementId));
    }
    
    private boolean isBatchCapableStatement(final SQLStatement sqlStatement) {
        return sqlStatement instanceof DMLStatement || sqlStatement instanceof ExecuteStatement;
    }
    
    private void preflightRejectedBatch(final int connectionId, final int statementId) {
        ByteBuf batchBlr = packet.getBatchBlr();
        validateMessageLength(FirebirdParseBatchBlr.parseForFraming(batchBlr, batchBlr.readableBytes()).getMessageLength());
        FirebirdBatchRegistry.getInstance().registerRejectedBatchFormat(connectionId, statementId, batchBlr);
        BatchParameters.validateWireParameters(packet.getBatchParametersBuffer());
    }
    
    private void validateMessageLength(final int expectedMessageLength) {
        ShardingSpherePreconditions.checkState(expectedMessageLength == packet.getBatchMessageLength(),
                () -> new InvalidBatchMessageFormatException(String.format("invalid message length: computed %d from BLR but client sent %d", expectedMessageLength, packet.getBatchMessageLength())));
    }
    
    private boolean isSupportedBatchStatement(final SQLStatement sqlStatement) {
        if (sqlStatement instanceof InsertStatement) {
            InsertStatement insertStatement = (InsertStatement) sqlStatement;
            return !insertStatement.getInsertSelect().isPresent() || !insertStatement.getReturning().isPresent();
        }
        if (sqlStatement instanceof UpdateStatement) {
            return !((UpdateStatement) sqlStatement).getReturning().isPresent();
        }
        if (sqlStatement instanceof DeleteStatement) {
            return !((DeleteStatement) sqlStatement).getReturning().isPresent();
        }
        if (sqlStatement instanceof MergeStatement) {
            return !((MergeStatement) sqlStatement).getReturning().isPresent();
        }
        return sqlStatement instanceof ExecuteStatement && !((ExecuteStatement) sqlStatement).isReturningResultSet();
    }
    
    @RequiredArgsConstructor
    @Getter
    static final class BatchParameters {
        
        private final int version;
        
        private final long bufferSize;
        
        private final boolean recordCounts;
        
        private final boolean multiError;
        
        static BatchParameters parse(final ByteBuf batchParametersBuffer) {
            int version = validateVersion(batchParametersBuffer);
            if (!batchParametersBuffer.isReadable()) {
                return new BatchParameters(version, DEFAULT_BUFFER_SIZE, false, false);
            }
            ByteBuf reader = batchParametersBuffer.duplicate();
            reader.skipBytes(1);
            long bufferSize = DEFAULT_BUFFER_SIZE;
            boolean recordCounts = false;
            boolean multiError = false;
            while (reader.isReadable()) {
                ensureClumpletHeaderReadable(reader);
                int tag = reader.readUnsignedByte();
                int valueLength = reader.readIntLE();
                ensureClumpletValueReadable(reader, tag, valueLength);
                if (TAG_MULTIERROR == tag) {
                    multiError = 0 != readIntegerValue(reader, tag, valueLength);
                } else if (TAG_RECORD_COUNTS == tag) {
                    recordCounts = 0 != readIntegerValue(reader, tag, valueLength);
                } else if (TAG_BUFFER_BYTES_SIZE == tag) {
                    bufferSize = getBufferSize(readIntegerValue(reader, tag, valueLength));
                } else if (TAG_BLOB_POLICY == tag) {
                    // TODO Support BLOB policy after implementing the Firebird batch BLOB subprotocol.
                    throw new DatabaseProtocolException("BLOB policy is not supported in Firebird batch operations");
                } else {
                    reader.skipBytes(valueLength);
                }
            }
            return new BatchParameters(version, bufferSize, recordCounts, multiError);
        }
        
        private static int validateVersion(final ByteBuf batchParamsBuffer) {
            int result = batchParamsBuffer.isReadable() ? batchParamsBuffer.getUnsignedByte(batchParamsBuffer.readerIndex()) : BATCH_VERSION_1;
            ShardingSpherePreconditions.checkState(BATCH_VERSION_1 == result, () -> new InvalidBatchParameterVersionException(result, BATCH_VERSION_1));
            return result;
        }
        
        private static long getBufferSize(final int requestedBufferSize) {
            long result = Integer.toUnsignedLong(requestedBufferSize);
            return 0L == result ? MAX_BUFFER_SIZE : Math.min(result, MAX_BUFFER_SIZE);
        }
        
        private static void ensureClumpletHeaderReadable(final ByteBuf reader) {
            ShardingSpherePreconditions.checkState(reader.readableBytes() >= 1 + WIDE_CLUMPLET_LENGTH_SIZE, () -> new DatabaseProtocolException("Invalid batch parameters buffer"));
        }
        
        private static void ensureClumpletValueReadable(final ByteBuf reader, final int tag, final int valueLength) {
            ShardingSpherePreconditions.checkState(valueLength >= 0 && valueLength <= reader.readableBytes(), () -> new DatabaseProtocolException("Invalid batch parameter length for tag %d: %d", tag,
                    valueLength));
        }
        
        private static int readIntegerValue(final ByteBuf reader, final int tag, final int valueLength) {
            ShardingSpherePreconditions.checkState(INTEGER_VALUE_LENGTH == valueLength, () -> new DatabaseProtocolException("Invalid batch parameter integer length for tag %d: %d", tag, valueLength));
            return reader.readIntLE();
        }
        
        private static void validateWireParameters(final ByteBuf batchParamsBuffer) {
            validateVersion(batchParamsBuffer);
            validateWireParameter(batchParamsBuffer, TAG_RECORD_COUNTS);
            validateWireParameter(batchParamsBuffer, TAG_BLOB_POLICY);
        }
        
        private static void validateWireParameter(final ByteBuf batchParamsBuffer, final int expectedTag) {
            if (!batchParamsBuffer.isReadable()) {
                return;
            }
            ByteBuf reader = batchParamsBuffer.duplicate();
            reader.skipBytes(1);
            while (reader.isReadable()) {
                ensureClumpletHeaderReadable(reader);
                int tag = reader.readUnsignedByte();
                int valueLength = reader.readIntLE();
                ensureClumpletValueReadable(reader, tag, valueLength);
                if (expectedTag == tag) {
                    ShardingSpherePreconditions.checkState(valueLength <= INTEGER_VALUE_LENGTH, () -> new DatabaseProtocolException("Invalid batch parameter integer length for tag %d: %d", tag,
                            valueLength));
                    return;
                }
                reader.skipBytes(valueLength);
            }
        }
    }
}
