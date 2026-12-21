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

package org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.execute;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import lombok.Getter;
import org.apache.shardingsphere.database.protocol.firebird.constant.protocol.FirebirdProtocolVersion;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdCommandPacketType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.FirebirdBinaryColumnType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.FirebirdBlrRowMetadata;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.execute.protocol.FirebirdBinaryProtocolValueFactory;
import org.apache.shardingsphere.database.protocol.firebird.payload.FirebirdPacketPayload;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.firebirdsql.gds.ISCConstants;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Firebird execute statement packet.
 */
@Getter
public final class FirebirdExecuteStatementPacket extends FirebirdCommandPacket {
    
    private final FirebirdCommandPacketType type;
    
    private final int statementId;
    
    private final int transactionId;
    
    private final List<FirebirdBinaryColumnType> parameterTypes;
    
    private final int message;
    
    private final List<Object> parameterValues = new ArrayList<>();
    
    private final List<FirebirdBinaryColumnType> returnColumns = new ArrayList<>();
    
    private @Nullable FirebirdBlrRowMetadata outputMetadata;
    
    private int outputMessageNumber;
    
    private long statementTimeout;
    
    private long cursorFlags;
    
    private long maxBlobSize;
    
    @HighFrequencyInvocation
    public FirebirdExecuteStatementPacket(final FirebirdPacketPayload payload, final FirebirdProtocolVersion protocolVersion) {
        this(payload, protocolVersion, true);
    }
    
    @HighFrequencyInvocation
    private FirebirdExecuteStatementPacket(final FirebirdPacketPayload payload, final FirebirdProtocolVersion protocolVersion, final boolean readParams) {
        type = FirebirdCommandPacketType.valueOf(payload.readInt4());
        statementId = payload.readInt4();
        transactionId = payload.readInt4();
        FirebirdBlrRowMetadata parameterMetadata = FirebirdBlrRowMetadata.parseBLR(payload.readBuffer());
        parameterTypes = parameterMetadata.getColumnTypes();
        message = payload.readInt4();
        int msgCount = payload.readInt4();
        List<Integer> nullBits = new ArrayList<>();
        if (msgCount > 0) {
            int length = (parameterTypes.size() + 7) / 8;
            for (int i = 0; i < length; i++) {
                nullBits.add(payload.readInt1());
            }
            payload.skipPadding(length);
        }
        for (int i = 0; i < parameterTypes.size(); i++) {
            if (0 != ((nullBits.get(i / 8) >> i % 8) & 1)) {
                parameterValues.add(null);
            } else if (readParams) {
                parameterValues.add(readParameterValue(payload, parameterMetadata, i));
            } else if (FirebirdBinaryColumnType.TEXT == parameterTypes.get(i)) {
                int length = parameterMetadata.getColumnLengths().get(i);
                payload.skipReserved(length);
                payload.skipPadding(length);
            } else {
                payload.skipReserved(FirebirdBinaryProtocolValueFactory.getBinaryProtocolValue(parameterTypes.get(i)).getLength(payload));
            }
        }
        if (isStoredProcedure()) {
            outputMetadata = FirebirdBlrRowMetadata.parseBLR(payload.readBuffer());
            returnColumns.addAll(outputMetadata.getColumnTypes());
            outputMessageNumber = payload.readInt4();
        }
        if (protocolVersion.getCode() >= FirebirdProtocolVersion.PROTOCOL_VERSION16.getCode()) {
            statementTimeout = payload.readInt4Unsigned();
        }
        if (protocolVersion.getCode() >= FirebirdProtocolVersion.PROTOCOL_VERSION18.getCode()) {
            cursorFlags = payload.readInt4Unsigned();
        }
        if (protocolVersion.getCode() >= FirebirdProtocolVersion.PROTOCOL_VERSION19.getCode()) {
            maxBlobSize = payload.readInt4Unsigned();
        }
    }
    
    @HighFrequencyInvocation
    private Object readParameterValue(final FirebirdPacketPayload payload, final FirebirdBlrRowMetadata parameterMetadata, final int index) {
        FirebirdBinaryColumnType type = parameterMetadata.getColumnTypes().get(index);
        boolean octets = ISCConstants.CS_BINARY == parameterMetadata.getColumnCharsets().get(index);
        if (FirebirdBinaryColumnType.TEXT == type) {
            return readFixedLengthTextValue(payload, parameterMetadata.getColumnLengths().get(index), octets);
        }
        if (FirebirdBinaryColumnType.VARYING == type && octets) {
            return ByteBufUtil.getBytes(payload.readBuffer());
        }
        return FirebirdBlrRowMetadata.readParameterValue(payload, type, parameterMetadata.getScale(index));
    }
    
    private Object readFixedLengthTextValue(final FirebirdPacketPayload payload, final int length, final boolean octets) {
        ByteBuf value = payload.readBytes(length);
        payload.skipPadding(length);
        return octets ? ByteBufUtil.getBytes(value) : value.toString(payload.getCharset());
    }
    
    /**
     * Returns true if, and only if, operation is a stored procedure.
     *
     * @return Whether the operation is a stored procedure
     */
    public boolean isStoredProcedure() {
        return type == FirebirdCommandPacketType.EXECUTE2;
    }
    
    @Override
    protected void write(final FirebirdPacketPayload payload) {
    }
    
    /**
     * Get length of packet.
     *
     * @param payload Firebird packet payload
     * @param protocolVersion Firebird protocol version
     * @return length of packet
     */
    public static int getLength(final FirebirdPacketPayload payload, final FirebirdProtocolVersion protocolVersion) {
        // because parameter type is send without length it is easier to just parse whole packet
        new FirebirdExecuteStatementPacket(payload, protocolVersion, false);
        int length = payload.getByteBuf().readerIndex();
        payload.getByteBuf().resetReaderIndex();
        return length;
    }
}
