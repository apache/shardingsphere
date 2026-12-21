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

package org.apache.shardingsphere.database.protocol.firebird.packet.blobs.open;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import lombok.Getter;
import org.apache.shardingsphere.database.protocol.firebird.constant.buffer.FirebirdParameterBuffer;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdCommandPacketType;
import org.apache.shardingsphere.database.protocol.firebird.payload.FirebirdPacketPayload;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;

/**
 * Firebird blob command packet.
 */
@Getter
public final class FirebirdBlobCommandPacket extends FirebirdCommandPacket {
    
    private static final int BLOB_TYPE_STREAM = 1;
    
    private static final byte[] EMPTY_BLOB_PARAMETER_BUFFER = new byte[0];
    
    private final byte[] blobParameterBuffer;
    
    private final boolean streamBlob;
    
    private final int transactionId;
    
    private final long blobId;
    
    @HighFrequencyInvocation
    public FirebirdBlobCommandPacket(final FirebirdCommandPacketType commandType, final FirebirdPacketPayload payload) {
        payload.skipReserved(4);
        blobParameterBuffer = FirebirdCommandPacketType.OPEN_BLOB2 == commandType ? ByteBufUtil.getBytes(payload.readBuffer()) : EMPTY_BLOB_PARAMETER_BUFFER;
        streamBlob = FirebirdCommandPacketType.CREATE_BLOB2 == commandType && readStreamBlob(payload.readBuffer());
        transactionId = payload.readInt4();
        blobId = payload.readInt8();
    }
    
    private boolean readStreamBlob(final ByteBuf buffer) {
        if (!buffer.isReadable()) {
            return false;
        }
        FirebirdParameterBuffer bpb = FirebirdBlobParameterBufferType.createBuffer();
        bpb.parseBuffer(buffer);
        Integer blobType = bpb.getValue(FirebirdBlobParameterBufferType.TYPE);
        return null != blobType && BLOB_TYPE_STREAM == blobType;
    }
    
    @Override
    protected void write(final FirebirdPacketPayload payload) {
    }
    
    /**
     * Get length of packet.
     *
     * @param commandType command packet type for Firebird
     * @param payload Firebird packet payload
     * @return length of packet
     */
    @HighFrequencyInvocation
    public static int getLength(final FirebirdCommandPacketType commandType, final FirebirdPacketPayload payload) {
        int length = 4;
        if (FirebirdCommandPacketType.CREATE_BLOB2 == commandType || FirebirdCommandPacketType.OPEN_BLOB2 == commandType) {
            length += payload.getBufferLength(length);
        }
        length += 4;
        length += 8;
        return length;
    }
}
