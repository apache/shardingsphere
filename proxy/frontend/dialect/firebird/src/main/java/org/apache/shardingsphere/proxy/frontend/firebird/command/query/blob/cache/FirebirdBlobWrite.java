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

package org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob.cache;

import lombok.Getter;
import org.apache.shardingsphere.database.exception.core.exception.protocol.DatabaseProtocolException;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.blob.FirebirdBlobTransliteration;
import org.jspecify.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CoderResult;
import java.nio.charset.CodingErrorAction;

/**
 * State of a Firebird BLOB write.
 */
public final class FirebirdBlobWrite {
    
    @Getter
    private final int blobHandle;
    
    @Getter
    private final long blobId;
    
    @Getter
    private final int transactionId;
    
    @Getter
    private final boolean streamBlob;
    
    @Nullable
    private final FirebirdBlobTransliteration transliteration;
    
    @Nullable
    private final CharsetDecoder decoder;
    
    @Nullable
    private final CharsetEncoder encoder;
    
    private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
    
    private final ByteArrayOutputStream pendingBytes = new ByteArrayOutputStream();
    
    @Getter
    private boolean closed;
    
    public FirebirdBlobWrite(final int blobHandle, final long blobId, final int transactionId, final boolean streamBlob,
                             @Nullable final FirebirdBlobTransliteration transliteration) {
        this.blobHandle = blobHandle;
        this.blobId = blobId;
        this.transactionId = transactionId;
        this.streamBlob = streamBlob;
        this.transliteration = transliteration;
        decoder = null == transliteration ? null
                : transliteration.getSourceCharset().newDecoder()
                        .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT);
        encoder = null == transliteration ? null
                : transliteration.getTargetCharset().newEncoder()
                        .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT);
    }
    
    /**
     * Append a BLOB data segment.
     *
     * @param segment BLOB data segment bytes
     * @throws DatabaseProtocolException if the segment contains malformed bytes for the source character set
     */
    public void append(final byte[] segment) {
        if (null == transliteration || null == decoder || null == encoder) {
            buffer.write(segment, 0, segment.length);
            return;
        }
        pendingBytes.write(segment, 0, segment.length);
        byte[] pending = pendingBytes.toByteArray();
        ByteBuffer input = ByteBuffer.wrap(pending);
        CharBuffer decoded = CharBuffer.allocate(Math.max(pending.length, 1));
        CoderResult result = decoder.decode(input, decoded, false);
        if (result.isError()) {
            throw new DatabaseProtocolException("Malformed Firebird BLOB segment for character set %s", transliteration.getSourceCharset().name());
        }
        decoded.flip();
        int consumed = input.position();
        pendingBytes.reset();
        pendingBytes.write(pending, consumed, pending.length - consumed);
        writeEncoded(decoded);
    }
    
    /**
     * Get the number of buffered bytes.
     *
     * @return number of buffered bytes
     */
    public int getSize() {
        return buffer.size();
    }
    
    /**
     * Get the copy of the buffered BLOB data.
     *
     * @return copy of the buffered BLOB data
     */
    public byte[] getBytes() {
        return buffer.toByteArray();
    }
    
    /**
     * Mark this BLOB write as closed.
     *
     * @throws DatabaseProtocolException if the remaining bytes contain malformed data for the source character set
     */
    public void markClosed() {
        if (null != transliteration && null != decoder && 0 < pendingBytes.size()) {
            byte[] remaining = pendingBytes.toByteArray();
            pendingBytes.reset();
            CharBuffer decoded = CharBuffer.allocate(Math.max(remaining.length, 1));
            CoderResult result = decoder.onMalformedInput(CodingErrorAction.REPLACE)
                    .onUnmappableCharacter(CodingErrorAction.REPLACE).decode(ByteBuffer.wrap(remaining), decoded, true);
            if (result.isError()) {
                throw new DatabaseProtocolException("Malformed Firebird BLOB segment for character set %s", transliteration.getSourceCharset().name());
            }
            decoded.flip();
            ByteBuffer encoded = transliteration.getTargetCharset().encode(decoded);
            byte[] output = new byte[encoded.remaining()];
            encoded.get(output);
            buffer.write(output, 0, output.length);
        }
        closed = true;
    }
    
    private void writeEncoded(final CharBuffer decoded) {
        try {
            ByteBuffer encoded = encoder.encode(decoded);
            byte[] result = new byte[encoded.remaining()];
            encoded.get(result);
            buffer.write(result, 0, result.length);
        } catch (final CharacterCodingException ex) {
            throw new DatabaseProtocolException("Malformed Firebird BLOB segment for character set %s", transliteration.getTargetCharset().name());
        }
    }
}
