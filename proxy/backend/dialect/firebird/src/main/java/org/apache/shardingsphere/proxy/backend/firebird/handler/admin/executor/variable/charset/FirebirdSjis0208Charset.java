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
    
    private static final char YEN_SIGN = 0x00A5;
    
    private static final char EM_DASH = 0x2014;
    
    private static final char HORIZONTAL_BAR = 0x2015;
    
    private static final char OVERLINE = 0x203E;
    
    private static final char FULLWIDTH_REVERSE_SOLIDUS = 0xFF3C;
    
    private static final char REVERSE_SOLIDUS = '\\';
    
    private static final char TILDE = '~';
    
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
                if (REVERSE_SOLIDUS == decoded) {
                    out.put(i, YEN_SIGN);
                } else if (TILDE == decoded) {
                    out.put(i, OVERLINE);
                } else if (EM_DASH == decoded) {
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
                int position = in.position();
                char current = in.get(position);
                CoderResult result = current < 0x80 ? encodeAscii(current, in, out, position) : encodeNonAscii(current, in, out, position, originalLimit);
                if (null != result) {
                    return result;
                }
            }
            return CoderResult.UNDERFLOW;
        }
        
        private CoderResult encodeAscii(final char current, final CharBuffer in, final ByteBuffer out, final int position) {
            if (REVERSE_SOLIDUS == current) {
                if (out.remaining() < 2) {
                    return CoderResult.OVERFLOW;
                }
                out.put(LEAD_BYTE);
                out.put(REVERSE_SOLIDUS_TRAIL_BYTE);
            } else {
                if (!out.hasRemaining()) {
                    return CoderResult.OVERFLOW;
                }
                out.put((byte) current);
            }
            in.position(position + 1);
            return null;
        }
        
        private CoderResult encodeNonAscii(final char current, final CharBuffer in, final ByteBuffer out, final int position, final int originalLimit) {
            if (HORIZONTAL_BAR == current) {
                if (out.remaining() < 2) {
                    return CoderResult.OVERFLOW;
                }
                out.put(LEAD_BYTE);
                out.put(HORIZONTAL_BAR_TRAIL_BYTE);
                in.position(position + 1);
                return null;
            }
            if (EM_DASH == current || FULLWIDTH_REVERSE_SOLIDUS == current) {
                return CoderResult.unmappableForLength(1);
            }
            if (Character.isSurrogate(current)) {
                return encodeSurrogate(current, in, position, originalLimit);
            }
            CoderResult result = encodeDelegateChar(in, out, position, originalLimit);
            return result.isUnderflow() ? null : result;
        }
        
        private CoderResult encodeSurrogate(final char current, final CharBuffer in, final int position, final int originalLimit) {
            if (!Character.isHighSurrogate(current)) {
                return CoderResult.malformedForLength(1);
            }
            if (position + 1 >= originalLimit) {
                return CoderResult.UNDERFLOW;
            }
            return Character.isLowSurrogate(in.get(position + 1)) ? CoderResult.unmappableForLength(2) : CoderResult.malformedForLength(1);
        }
        
        private CoderResult encodeDelegateChar(final CharBuffer in, final ByteBuffer out, final int position, final int originalLimit) {
            in.limit(position + 1);
            try {
                return delegate.encode(in, out, false);
            } finally {
                in.limit(originalLimit);
            }
        }
        
        @HighFrequencyInvocation
        @Override
        protected void implReset() {
            delegate.reset();
        }
    }
}
