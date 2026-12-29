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
import org.apache.shardingsphere.database.exception.firebird.exception.FirebirdSQLException;
import org.apache.shardingsphere.database.exception.firebird.vendor.FirebirdVendorError;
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

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.sql.SQLException;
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
    
    @Getter
    private @Nullable SQLException malformedStringException;
    
    public FirebirdExecuteStatementPacket(final FirebirdPacketPayload payload, final FirebirdProtocolVersion protocolVersion) {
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
            if (0 == ((nullBits.get(i / 8) >> i % 8) & 1)) {
                parameterValues.add(readParameterValue(payload, parameterMetadata, i));
            } else {
                parameterValues.add(null);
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
        if (isTextType(type)) {
            return readVaryingTextValue(payload);
        }
        return FirebirdBinaryProtocolValueFactory.getBinaryProtocolValue(type).read(payload);
    }
    
    private boolean isTextType(final FirebirdBinaryColumnType type) {
        return FirebirdBinaryColumnType.VARYING == type || FirebirdBinaryColumnType.LEGACY_VARYING == type || FirebirdBinaryColumnType.LEGACY_TEXT == type;
    }
    
    private Object readFixedLengthTextValue(final FirebirdPacketPayload payload, final int length, final boolean octets) {
        ByteBuf value = payload.readBytes(length);
        payload.skipPadding(length);
        if (octets) {
            return ByteBufUtil.getBytes(value);
        }
        Charset charset = payload.getCharset();
        return null == charset ? null : decodeTextValue(ByteBufUtil.getBytes(value), charset);
    }
    
    private Object readVaryingTextValue(final FirebirdPacketPayload payload) {
        Charset charset = payload.getCharset();
        if (null == charset) {
            return FirebirdBinaryProtocolValueFactory.getBinaryProtocolValue(FirebirdBinaryColumnType.VARYING).read(payload);
        }
        return decodeTextValue(ByteBufUtil.getBytes(payload.readBuffer()), charset);
    }
    
    private String decodeTextValue(final byte[] bytes, final Charset charset) {
        try {
            return charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (final CharacterCodingException ignored) {
            malformedStringException = new FirebirdSQLException(FirebirdVendorError.MALFORMED_STRING);
            return null;
        }
    }
    
    /**
     * Returns true if, and only if, operation is a stored procedure.
     *
     * @return Whether the operation is a stored procedure
     */
    public boolean isStoredProcedure() {
        return FirebirdCommandPacketType.EXECUTE2 == type;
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
        new FirebirdExecuteStatementPacket(payload, protocolVersion);
        int length = payload.getByteBuf().readerIndex();
        payload.getByteBuf().resetReaderIndex();
        return length;
    }
}
