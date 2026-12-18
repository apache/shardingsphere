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

package org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.FirebirdBinaryColumnType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.execute.protocol.FirebirdBinaryProtocolValueFactory;
import org.apache.shardingsphere.database.protocol.firebird.payload.FirebirdPacketPayload;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.firebirdsql.gds.BlrConstants;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;

/**
 * Firebird BLR row metadata.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
@Getter
public final class FirebirdBlrRowMetadata {
    
    private final int length;
    
    private final List<FirebirdBinaryColumnType> columnTypes;
    
    private final List<Integer> columnCharsets;
    
    private final List<Integer> columnLengths;
    
    @Getter(AccessLevel.NONE)
    private byte[] scales;
    
    /**
     * Parse FirebirdBlrRowMetadata from BLR buffer.
     *
     * @param blrBuffer BLR buffer
     * @return row binary
     */
    @HighFrequencyInvocation
    public static FirebirdBlrRowMetadata parseBLR(final ByteBuf blrBuffer) {
        ByteBuf buffer = blrBuffer.duplicate();
        if (!buffer.isReadable()) {
            return new FirebirdBlrRowMetadata(0, new ArrayList<>(0), new ArrayList<>(0), new ArrayList<>(0));
        }
        buffer.skipBytes(4);
        int length = buffer.readUnsignedByte();
        length += 256 * buffer.readUnsignedByte();
        int columnCount = length / 2;
        FirebirdBlrRowMetadata result = new FirebirdBlrRowMetadata(blrBuffer.readableBytes(), new ArrayList<>(columnCount), new ArrayList<>(columnCount), new ArrayList<>(columnCount));
        int blrType = buffer.readUnsignedByte();
        while (BlrConstants.blr_end != blrType) {
            FirebirdBinaryColumnType type = FirebirdBinaryColumnType.valueOfBLRType(blrType);
            result.columnLengths.add(getColumnLength(buffer, type));
            byte scale = 0;
            if (FirebirdBinaryColumnType.VARYING == type || FirebirdBinaryColumnType.TEXT == type) {
                result.columnCharsets.add(buffer.readUnsignedShortLE());
                buffer.skipBytes(2);
            } else {
                result.columnCharsets.add(0);
                scale = readScale(buffer, type);
            }
            if (0 != scale) {
                if (null == result.scales) {
                    result.scales = new byte[columnCount];
                }
                result.scales[result.columnTypes.size()] = scale;
            }
            result.columnTypes.add(type);
            buffer.skipBytes(2);
            blrType = buffer.readUnsignedByte();
        }
        return result;
    }
    
    private static int getColumnLength(final ByteBuf buffer, final FirebirdBinaryColumnType type) {
        switch (type) {
            case VARYING:
            case TEXT:
                return buffer.getUnsignedShortLE(buffer.readerIndex() + 2);
            case LEGACY_TEXT:
            case LEGACY_VARYING:
                return buffer.getUnsignedShortLE(buffer.readerIndex());
            default:
                return 0;
        }
    }
    
    private static byte readScale(final ByteBuf buffer, final FirebirdBinaryColumnType type) {
        switch (type) {
            case LONG:
            case SHORT:
            case INT64:
            case INT128:
                return buffer.readByte();
            case NULL:
            case LEGACY_TEXT:
            case LEGACY_VARYING:
                buffer.skipBytes(2);
                break;
            case BLOB:
            case ARRAY:
            case QUAD:
                buffer.skipBytes(1);
                break;
            default:
                break;
        }
        return 0;
    }
    
    /**
     * Get the signed BLR scale of a column.
     *
     * @param index zero-based column index
     * @return BLR scale
     */
    @HighFrequencyInvocation
    public int getScale(final int index) {
        return null == scales ? 0 : scales[index];
    }
    
    /**
     * Read a parameter using its signed BLR scale.
     *
     * @param payload packet payload
     * @param type BLR column type
     * @param scale signed BLR scale
     * @return decoded parameter value, or {@code null} for the NULL type
     */
    @HighFrequencyInvocation
    public static Object readParameterValue(final FirebirdPacketPayload payload, final FirebirdBinaryColumnType type, final int scale) {
        Object result = FirebirdBinaryProtocolValueFactory.getBinaryProtocolValue(type).read(payload);
        if (0 == scale) {
            return result;
        }
        switch (type) {
            case SHORT:
            case LONG:
            case INT64:
                return BigDecimal.valueOf(((Number) result).longValue(), -scale);
            case INT128:
                return new BigDecimal(new BigInteger(ByteBufUtil.getBytes((ByteBuf) result)), -scale);
            default:
                return result;
        }
    }
}
