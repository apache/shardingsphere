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

package org.apache.shardingsphere.proxy.backend.firebird.handler.admin.executor.variable.charset;

import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CoderResult;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/**
 * Character set for Firebird {@code SJIS_0208}.
 */
final class FirebirdSjis0208Charset extends Charset {
    
    private static final String CANONICAL_NAME = "SJIS_0208";
    
    private static final char EM_DASH = 0x2014;
    
    private static final char HORIZONTAL_BAR = 0x2015;
    
    private static final char FULLWIDTH_REVERSE_SOLIDUS = 0xFF3C;
    
    private static final char REVERSE_SOLIDUS = '\\';
    
    private static final byte LEAD_BYTE = (byte) 0x81;
    
    private static final byte HORIZONTAL_BAR_TRAIL_BYTE = 0x5C;
    
    private static final byte REVERSE_SOLIDUS_TRAIL_BYTE = 0x5F;
    
    private final Charset delegate;
    
    FirebirdSjis0208Charset() {
        super(CANONICAL_NAME, new String[0]);
        delegate = Charset.forName("Shift_JIS");
    }
    
    @Override
    public boolean contains(final Charset cs) {
        return equals(cs) || StandardCharsets.US_ASCII.equals(cs);
    }
    
    @HighFrequencyInvocation
    @Override
    public CharsetDecoder newDecoder() {
        return new Decoder(this, delegate.newDecoder());
    }
    
    @HighFrequencyInvocation
    @Override
    public CharsetEncoder newEncoder() {
        return new Encoder(this, delegate.newEncoder());
    }
    
    private static final class Decoder extends CharsetDecoder {
        
        private final CharsetDecoder delegate;
        
        private Decoder(final Charset charset, final CharsetDecoder delegate) {
            super(charset, delegate.averageCharsPerByte(), delegate.maxCharsPerByte());
            this.delegate = delegate.onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT);
        }
        
        @HighFrequencyInvocation
        @Override
        protected CoderResult decodeLoop(final ByteBuffer in, final CharBuffer out) {
            int startPosition = out.position();
            CoderResult result = delegate.decode(in, out, false);
            for (int i = startPosition; i < out.position(); i++) {
                char decoded = out.get(i);
                if (EM_DASH == decoded) {
                    out.put(i, HORIZONTAL_BAR);
                } else if (FULLWIDTH_REVERSE_SOLIDUS == decoded) {
                    out.put(i, REVERSE_SOLIDUS);
                }
            }
            return result;
        }
        
        @HighFrequencyInvocation
        @Override
        protected void implReset() {
            delegate.reset();
        }
    }
    
    private static final class Encoder extends CharsetEncoder {
        
        private final CharsetEncoder delegate;
        
        private Encoder(final Charset charset, final CharsetEncoder delegate) {
            super(charset, delegate.averageBytesPerChar(), delegate.maxBytesPerChar());
            this.delegate = delegate.onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT);
        }
        
        @HighFrequencyInvocation
        @Override
        protected CoderResult encodeLoop(final CharBuffer in, final ByteBuffer out) {
            int originalLimit = in.limit();
            while (in.hasRemaining()) {
                char current = in.get(in.position());
                if (HORIZONTAL_BAR == current || REVERSE_SOLIDUS == current) {
                    if (out.remaining() < 2) {
                        return CoderResult.OVERFLOW;
                    }
                    out.put(LEAD_BYTE);
                    out.put(HORIZONTAL_BAR == current ? HORIZONTAL_BAR_TRAIL_BYTE : REVERSE_SOLIDUS_TRAIL_BYTE);
                    in.position(in.position() + 1);
                } else if (EM_DASH == current || FULLWIDTH_REVERSE_SOLIDUS == current) {
                    return CoderResult.unmappableForLength(1);
                } else {
                    int segmentLimit = findNextOverrideIndex(in, originalLimit);
                    CoderResult result = encodeDelegateSegment(in, out, segmentLimit, originalLimit);
                    if (!result.isUnderflow() || in.position() < segmentLimit) {
                        return result;
                    }
                }
            }
            return CoderResult.UNDERFLOW;
        }
        
        private int findNextOverrideIndex(final CharBuffer in, final int limit) {
            for (int i = in.position() + 1; i < limit; i++) {
                if (isOverrideChar(in.get(i))) {
                    return i;
                }
            }
            return limit;
        }
        
        private boolean isOverrideChar(final char ch) {
            return HORIZONTAL_BAR == ch || REVERSE_SOLIDUS == ch || EM_DASH == ch || FULLWIDTH_REVERSE_SOLIDUS == ch;
        }
        
        private CoderResult encodeDelegateSegment(final CharBuffer in, final ByteBuffer out, final int segmentLimit, final int originalLimit) {
            in.limit(segmentLimit);
            CoderResult result;
            try {
                result = delegate.encode(in, out, false);
            } finally {
                in.limit(originalLimit);
            }
            if (!result.isUnderflow()) {
                return result;
            }
            return in.position() < segmentLimit && segmentLimit < originalLimit ? CoderResult.malformedForLength(1) : CoderResult.UNDERFLOW;
        }
        
        @HighFrequencyInvocation
        @Override
        protected void implReset() {
            delegate.reset();
        }
    }
}
