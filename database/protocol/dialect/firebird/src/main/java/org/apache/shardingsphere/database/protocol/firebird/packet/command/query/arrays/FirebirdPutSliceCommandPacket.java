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

package org.apache.shardingsphere.database.protocol.firebird.packet.command.query.arrays;

import io.netty.buffer.ByteBuf;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.payload.FirebirdPacketPayload;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.firebirdsql.gds.BlrConstants;

/**
 * Firebird put slice command packet.
 */
public final class FirebirdPutSliceCommandPacket extends FirebirdCommandPacket {
    
    private static final int SDL_VERSION_1 = 1;
    
    private static final int SDL_RELATION = 2;
    
    private static final int SDL_RELATION_ID = 3;
    
    private static final int SDL_FIELD = 4;
    
    private static final int SDL_FIELD_ID = 5;
    
    private static final int SDL_STRUCT = 6;
    
    private final int transactionHandle;
    
    private final long arrayHandle;
    
    private final int sliceLength;
    
    private final ByteBuf sliceDescriptor;
    
    private final ByteBuf sliceParams;
    
    private final ByteBuf sliceData;
    
    public FirebirdPutSliceCommandPacket(final FirebirdPacketPayload payload) {
        payload.skipReserved(4);
        transactionHandle = payload.readInt4();
        arrayHandle = payload.readInt8();
        sliceLength = payload.readInt4();
        sliceDescriptor = payload.readBuffer();
        sliceParams = payload.readBuffer();
        int dataLength = getSliceDataLength(sliceDescriptor, payload.getByteBuf().duplicate());
        payload.skipReserved(Integer.BYTES);
        sliceData = payload.readBytes(dataLength);
    }
    
    @Override
    protected void write(final FirebirdPacketPayload payload) {
    }
    
    /**
     * Get the request length, including the opcode and slice data.
     *
     * @param payload Firebird packet payload
     * @return request length in bytes
     */
    public static int getLength(final FirebirdPacketPayload payload) {
        ByteBuf buffer = payload.getByteBuf().duplicate();
        int startIndex = buffer.readerIndex();
        FirebirdPacketPayload copy = new FirebirdPacketPayload(buffer, payload.getCharset());
        copy.skipReserved(4 + 4 + 8 + 4);
        ByteBuf descriptor = copy.readBuffer();
        copy.readBuffer();
        int dataLength = getSliceDataLength(descriptor, buffer.duplicate());
        return Math.addExact(buffer.readerIndex() - startIndex + Integer.BYTES, dataLength);
    }
    
    private static int getSliceDataLength(final ByteBuf descriptor, final ByteBuf data) {
        int nativeLength = data.readInt();
        ShardingSpherePreconditions.checkState(nativeLength >= 0, () -> new IllegalArgumentException("Negative slice length"));
        if (0 == nativeLength) {
            return 0;
        }
        ByteBuf sdl = descriptor.duplicate();
        int type = 0;
        int elementLength = 0;
        try {
            ShardingSpherePreconditions.checkState(SDL_VERSION_1 == sdl.readUnsignedByte(), () -> new IllegalArgumentException("Invalid SDL version"));
            while (sdl.isReadable()) {
                int operation = sdl.readUnsignedByte();
                if (SDL_STRUCT == operation) {
                    ShardingSpherePreconditions.checkState(1 == sdl.readUnsignedByte(), () -> new IllegalArgumentException("Invalid SDL element count"));
                    type = sdl.readUnsignedByte();
                    elementLength = readElementLength(sdl, type);
                } else if (SDL_RELATION == operation || SDL_FIELD == operation) {
                    sdl.skipBytes(sdl.readUnsignedByte());
                } else if (SDL_RELATION_ID == operation || SDL_FIELD_ID == operation) {
                    sdl.skipBytes(2);
                } else {
                    break;
                }
            }
        } catch (final IndexOutOfBoundsException ex) {
            throw new IllegalArgumentException("Incomplete SDL header", ex);
        }
        ShardingSpherePreconditions.checkState(0 != type, () -> new IllegalArgumentException("Missing SDL element descriptor"));
        return getEncodedDataLength(data, type, nativeLength / elementLength, elementLength);
    }
    
    private static int readElementLength(final ByteBuf sdl, final int type) {
        if (BlrConstants.blr_text2 == type || BlrConstants.blr_varying2 == type || BlrConstants.blr_cstring2 == type) {
            sdl.skipBytes(2);
        } else if (BlrConstants.blr_short == type || BlrConstants.blr_long == type || BlrConstants.blr_int64 == type || BlrConstants.blr_quad == type || BlrConstants.blr_int128 == type) {
            sdl.skipBytes(1);
        }
        switch (type) {
            case BlrConstants.blr_text2:
            case BlrConstants.blr_varying2:
            case BlrConstants.blr_cstring2:
            case BlrConstants.blr_text:
            case BlrConstants.blr_varying:
            case BlrConstants.blr_cstring:
                int declaredLength = sdl.readUnsignedShortLE();
                int result = declaredLength + (BlrConstants.blr_varying == type || BlrConstants.blr_varying2 == type ? 2 : 0);
                ShardingSpherePreconditions.checkState(declaredLength > 0 && result <= 65535, () -> new IllegalArgumentException("Invalid SDL text length"));
                return result;
            case BlrConstants.blr_bool:
                return 1;
            case BlrConstants.blr_short:
                return 2;
            case BlrConstants.blr_long:
            case BlrConstants.blr_float:
            case BlrConstants.blr_sql_date:
            case BlrConstants.blr_sql_time:
                return 4;
            case BlrConstants.blr_int64:
            case BlrConstants.blr_quad:
            case BlrConstants.blr_double:
            case BlrConstants.blr_d_float:
            case BlrConstants.blr_dec64:
            case BlrConstants.blr_timestamp:
            case BlrConstants.blr_sql_time_tz:
            case BlrConstants.blr_ex_time_tz:
                return 8;
            case BlrConstants.blr_timestamp_tz:
            case BlrConstants.blr_ex_timestamp_tz:
                return 12;
            case BlrConstants.blr_int128:
            case BlrConstants.blr_dec128:
                return 16;
            default:
                throw new IllegalArgumentException("Unsupported SDL element type: " + type);
        }
    }
    
    private static int getEncodedDataLength(final ByteBuf data, final int type, final int count, final int elementLength) {
        int wireLength;
        switch (type) {
            case BlrConstants.blr_varying2:
            case BlrConstants.blr_cstring2:
            case BlrConstants.blr_varying:
            case BlrConstants.blr_cstring:
                return getEncodedStringLength(data, count, elementLength);
            case BlrConstants.blr_text2:
            case BlrConstants.blr_text:
                wireLength = (elementLength + 3) & ~3;
                break;
            case BlrConstants.blr_bool:
            case BlrConstants.blr_short:
                wireLength = 4;
                break;
            case BlrConstants.blr_ex_time_tz:
                wireLength = 12;
                break;
            case BlrConstants.blr_ex_timestamp_tz:
                wireLength = 16;
                break;
            default:
                wireLength = elementLength;
                break;
        }
        return Math.multiplyExact(count, wireLength);
    }
    
    private static int getEncodedStringLength(final ByteBuf data, final int count, final int elementLength) {
        int startIndex = data.readerIndex();
        for (int i = 0; i < count; i++) {
            int length = Math.min(data.readInt() & 0xFFFF, elementLength - 1);
            data.skipBytes((length + 3) & ~3);
        }
        return data.readerIndex() - startIndex;
    }
}
