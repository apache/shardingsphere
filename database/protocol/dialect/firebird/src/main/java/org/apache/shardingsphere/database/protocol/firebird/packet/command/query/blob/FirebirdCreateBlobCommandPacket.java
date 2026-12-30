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

package org.apache.shardingsphere.database.protocol.firebird.packet.command.query.blob;

import io.netty.buffer.ByteBuf;
import lombok.Getter;
import org.apache.shardingsphere.database.protocol.firebird.constant.buffer.FirebirdParameterBuffer;
import org.apache.shardingsphere.database.protocol.firebird.constant.buffer.type.FirebirdBlobParameterBufferType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdCommandPacketType;
import org.apache.shardingsphere.database.protocol.firebird.payload.FirebirdPacketPayload;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.firebirdsql.encodings.EncodingDefinition;
import org.firebirdsql.encodings.EncodingFactory;
import org.jspecify.annotations.Nullable;

import java.nio.charset.Charset;

/**
 * Firebird create blob command packet.
 */
@Getter
public final class FirebirdCreateBlobCommandPacket extends FirebirdCommandPacket {
    
    private static final int BLOB_TYPE_STREAM = 1;
    
    private static final int BLOB_TYPE_TEXT = 1;
    
    private static final int CS_NONE = 0;
    
    private static final int CS_BINARY = 1;
    
    private static final int CS_DYNAMIC = 127;
    
    private final FirebirdParameterBuffer bpb = FirebirdBlobParameterBufferType.createBuffer();
    
    private final int transactionId;
    
    private final long requestedBlobId;
    
    public FirebirdCreateBlobCommandPacket(final FirebirdCommandPacketType commandType, final FirebirdPacketPayload payload) {
        payload.skipReserved(4);
        if (FirebirdCommandPacketType.CREATE_BLOB2 == commandType) {
            ByteBuf buffer = payload.readBuffer();
            if (buffer.isReadable()) {
                bpb.parseBuffer(buffer);
            }
        }
        transactionId = payload.readInt4();
        requestedBlobId = payload.readInt8();
    }
    
    /**
     * Is stream blob.
     *
     * <p>A BLOB without a blob parameter buffer, with an empty one, or with one that omits the type item, is a segmented BLOB.</p>
     *
     * @return stream blob or not
     */
    @HighFrequencyInvocation
    public boolean isStreamBlob() {
        Integer blobType = bpb.getValue(FirebirdBlobParameterBufferType.TYPE);
        return null != blobType && BLOB_TYPE_STREAM == blobType;
    }
    
    /**
     * Get character set transliteration specified by the blob parameter buffer.
     *
     * <p>Firebird's {@code blb::create2} installs a transliteration filter when both the source and target blob types are text
     * and their character sets differ. The character set is carried by {@code isc_bpb_source_interp} and
     * {@code isc_bpb_target_interp} as Firebird character set IDs.</p>
     *
     * @return transliteration or null when no character set conversion is required
     */
    public @Nullable FirebirdBlobTransliteration getTransliteration() {
        Integer sourceType = bpb.getValue(FirebirdBlobParameterBufferType.SOURCE_TYPE);
        Integer targetType = bpb.getValue(FirebirdBlobParameterBufferType.TARGET_TYPE);
        Integer sourceInterp = bpb.getValue(FirebirdBlobParameterBufferType.SOURCE_INTERP);
        Integer targetInterp = bpb.getValue(FirebirdBlobParameterBufferType.TARGET_INTERP);
        if (null == sourceType || null == targetType || BLOB_TYPE_TEXT != sourceType || BLOB_TYPE_TEXT != targetType
                || null == sourceInterp || null == targetInterp || sourceInterp.equals(targetInterp)
                || !isTranscodableCharset(sourceInterp) || !isTranscodableCharset(targetInterp)) {
            return null;
        }
        Charset sourceCharset = resolveCharset(sourceInterp);
        Charset targetCharset = resolveCharset(targetInterp);
        return null == sourceCharset || null == targetCharset ? null : new FirebirdBlobTransliteration(sourceCharset, targetCharset);
    }
    
    private boolean isTranscodableCharset(final int charsetId) {
        return CS_NONE != charsetId && CS_BINARY != charsetId && CS_DYNAMIC != charsetId;
    }
    
    private @Nullable Charset resolveCharset(final int charsetId) {
        EncodingDefinition definition = EncodingFactory.getPlatformDefault().getEncodingDefinitionByCharacterSetId(charsetId);
        return null == definition ? null : definition.getJavaCharset();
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
    public static int getLength(final FirebirdCommandPacketType commandType, final FirebirdPacketPayload payload) {
        int result = 4;
        if (FirebirdCommandPacketType.CREATE_BLOB2 == commandType) {
            result += payload.getBufferLength(result);
        }
        result += 4;
        result += 8;
        return result;
    }
}
