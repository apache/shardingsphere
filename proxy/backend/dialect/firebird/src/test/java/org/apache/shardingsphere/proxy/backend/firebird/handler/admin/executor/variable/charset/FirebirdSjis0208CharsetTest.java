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

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CoderResult;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FirebirdSjis0208CharsetTest {
    
    private static final char YEN_SIGN = 0x00A5;
    
    private static final char LATIN_SMALL_E_ACUTE = 0x00E9;
    
    private static final char EM_DASH = 0x2014;
    
    private static final char HORIZONTAL_BAR = 0x2015;
    
    private static final char OVERLINE = 0x203E;
    
    private static final char WAVE_DASH = 0x301C;
    
    private static final char HIGH_SURROGATE = 0xD83D;
    
    private static final char LOW_SURROGATE = 0xDE00;
    
    private static final char FULLWIDTH_REVERSE_SOLIDUS = 0xFF3C;
    
    private static final char FULLWIDTH_TILDE = 0xFF5E;
    
    private final FirebirdSjis0208Charset charset = new FirebirdSjis0208Charset();
    
    @Test
    void assertContains() {
        assertTrue(charset.contains(charset));
        assertTrue(charset.contains(StandardCharsets.US_ASCII));
        assertFalse(charset.contains(Charset.forName("Shift_JIS")));
        assertFalse(charset.contains(StandardCharsets.UTF_8));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("decodeNativeSymbolArguments")
    void assertDecodeNativeSymbols(final String name, final byte[] encodedBytes, final String expectedText) {
        assertThat(new String(encodedBytes, charset), is(expectedText));
        ByteBuf byteBuf = Unpooled.wrappedBuffer(encodedBytes);
        try {
            assertThat(byteBuf.toString(charset), is(expectedText));
        } finally {
            byteBuf.release();
        }
    }
    
    private static Stream<Arguments> decodeNativeSymbolArguments() {
        return Stream.of(
                Arguments.of("Japanese kanji", new byte[]{(byte) 0x93, (byte) 0xFA, (byte) 0x96, 0x7B, (byte) 0x8C, (byte) 0xEA}, "日本語"),
                Arguments.of("kanji with 0x5C trail byte", new byte[]{(byte) 0x95, 0x5C}, "表"),
                Arguments.of("horizontal bar 0x815C", new byte[]{(byte) 0x81, 0x5C}, String.valueOf(HORIZONTAL_BAR)),
                Arguments.of("reverse solidus 0x815F", new byte[]{(byte) 0x81, 0x5F}, "\\"),
                Arguments.of("wave dash 0x8160", new byte[]{(byte) 0x81, 0x60}, String.valueOf(WAVE_DASH)),
                Arguments.of("single-byte yen sign and overline", new byte[]{0x5C, 0x7E}, new String(new char[]{YEN_SIGN, OVERLINE})),
                Arguments.of("single-byte yen sign and double-byte reverse solidus", new byte[]{0x5C, (byte) 0x81, 0x5F}, new String(new char[]{YEN_SIGN, '\\'})),
                Arguments.of("mixed ASCII and native symbols", new byte[]{'f', 'o', 'o', '_', (byte) 0x81, 0x5C, (byte) 0x81, 0x5F, (byte) 0x81, 0x60, 0x5C, 0x7E, '_', 'b', 'a', 'r'},
                        "foo_" + HORIZONTAL_BAR + '\\' + WAVE_DASH + YEN_SIGN + OVERLINE + "_bar"));
    }
    
    @Test
    void assertDecodeSplitMultibyteSequence() {
        CharsetDecoder decoder = charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT);
        ByteBuffer firstChunk = ByteBuffer.wrap(new byte[]{(byte) 0x81});
        CharBuffer actualOutput = CharBuffer.allocate(4);
        assertThat(decoder.decode(firstChunk, actualOutput, false), is(CoderResult.UNDERFLOW));
        assertThat(firstChunk.remaining(), is(1));
        assertThat(actualOutput.position(), is(0));
        ByteBuffer combinedChunk = ByteBuffer.wrap(new byte[]{(byte) 0x81, 0x5C});
        assertThat(decoder.decode(combinedChunk, actualOutput, true), is(CoderResult.UNDERFLOW));
        assertThat(decoder.flush(actualOutput), is(CoderResult.UNDERFLOW));
        actualOutput.flip();
        assertThat(actualOutput.toString(), is(String.valueOf(HORIZONTAL_BAR)));
        decoder.reset();
        actualOutput.clear();
        assertThat(decoder.decode(ByteBuffer.wrap(new byte[]{(byte) 0x81, 0x5F}), actualOutput, true), is(CoderResult.UNDERFLOW));
        actualOutput.flip();
        assertThat(actualOutput.toString(), is("\\"));
    }
    
    @Test
    void assertDecodeOutputOverflow() {
        CharsetDecoder decoder = charset.newDecoder();
        ByteBuffer input = ByteBuffer.wrap(new byte[]{(byte) 0x81, 0x5C, (byte) 0x81, 0x5F});
        CharBuffer actualOutput = CharBuffer.allocate(1);
        assertThat(decoder.decode(input, actualOutput, true), is(CoderResult.OVERFLOW));
        actualOutput.flip();
        assertThat(actualOutput.toString(), is(String.valueOf(HORIZONTAL_BAR)));
        actualOutput.clear();
        assertThat(decoder.decode(input, actualOutput, true), is(CoderResult.UNDERFLOW));
        actualOutput.flip();
        assertThat(actualOutput.toString(), is("\\"));
    }
    
    @Test
    void assertDecodeMalformedInput() {
        CharsetDecoder replacingDecoder = charset.newDecoder().onMalformedInput(CodingErrorAction.REPLACE).replaceWith("\\");
        CharBuffer actualOutput = CharBuffer.allocate(8);
        assertThat(replacingDecoder.decode(ByteBuffer.wrap(new byte[]{(byte) 0x81, 0x5C, (byte) 0x80, 0x5C, 0x7E, (byte) 0x81, 0x5F}), actualOutput, true), is(CoderResult.UNDERFLOW));
        actualOutput.flip();
        assertThat(actualOutput.toString(), is(new String(new char[]{HORIZONTAL_BAR, '\\', YEN_SIGN, OVERLINE, '\\'})));
        CharsetDecoder reportingDecoder = charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT);
        assertThat(reportingDecoder.decode(ByteBuffer.wrap(new byte[]{(byte) 0x81}), CharBuffer.allocate(4), true), is(CoderResult.malformedForLength(1)));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("encodeNativeSymbolArguments")
    void assertEncodeNativeSymbols(final String name, final String text, final byte[] expectedBytes) {
        assertThat(text.getBytes(charset), is(expectedBytes));
    }
    
    private static Stream<Arguments> encodeNativeSymbolArguments() {
        return Stream.of(
                Arguments.of("Japanese kanji", "日本語", new byte[]{(byte) 0x93, (byte) 0xFA, (byte) 0x96, 0x7B, (byte) 0x8C, (byte) 0xEA}),
                Arguments.of("horizontal bar U+2015", String.valueOf(HORIZONTAL_BAR), new byte[]{(byte) 0x81, 0x5C}),
                Arguments.of("reverse solidus U+005C", "\\", new byte[]{(byte) 0x81, 0x5F}),
                Arguments.of("ASCII followed by reverse solidus", "foo_\\", new byte[]{'f', 'o', 'o', '_', (byte) 0x81, 0x5F}),
                Arguments.of("wave dash U+301C", String.valueOf(WAVE_DASH), new byte[]{(byte) 0x81, 0x60}),
                Arguments.of("yen sign, overline, and ASCII tilde", new String(new char[]{YEN_SIGN, OVERLINE, '~'}), new byte[]{0x5C, 0x7E, 0x7E}),
                Arguments.of("mixed ASCII and native symbols", "foo_" + HORIZONTAL_BAR + '\\' + WAVE_DASH + "_bar",
                        new byte[]{'f', 'o', 'o', '_', (byte) 0x81, 0x5C, (byte) 0x81, 0x5F, (byte) 0x81, 0x60, '_', 'b', 'a', 'r'}));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("unmappableEncodeArguments")
    void assertEncodeUnmappableSymbols(final String name, final String unmappableText) {
        CharsetEncoder encoder = charset.newEncoder().onUnmappableCharacter(CodingErrorAction.REPORT);
        assertFalse(encoder.canEncode(unmappableText));
        assertThat(encoder.encode(CharBuffer.wrap(unmappableText), ByteBuffer.allocate(8), true), is(CoderResult.unmappableForLength(1)));
    }
    
    private static Stream<Arguments> unmappableEncodeArguments() {
        return Stream.of(
                Arguments.of("em dash U+2014", String.valueOf(EM_DASH)),
                Arguments.of("ASCII followed by em dash", "foo_" + EM_DASH),
                Arguments.of("fullwidth reverse solidus U+FF3C", String.valueOf(FULLWIDTH_REVERSE_SOLIDUS)),
                Arguments.of("ASCII followed by fullwidth reverse solidus", "foo_" + FULLWIDTH_REVERSE_SOLIDUS),
                Arguments.of("fullwidth tilde U+FF5E", String.valueOf(FULLWIDTH_TILDE)));
    }
    
    @Test
    void assertEncodeOutputOverflow() {
        CharsetEncoder encoder = charset.newEncoder();
        CharBuffer input = CharBuffer.wrap("A" + HORIZONTAL_BAR + "C\\B");
        ByteBuffer actualOutput = ByteBuffer.allocate(2);
        assertThat(encoder.encode(input, actualOutput, true), is(CoderResult.OVERFLOW));
        assertThat(actualOutput.position(), is(1));
        assertThat(actualOutput.get(0), is((byte) 'A'));
        actualOutput.clear();
        assertThat(encoder.encode(input, actualOutput, true), is(CoderResult.OVERFLOW));
        assertThat(actualOutput.position(), is(2));
        assertThat(actualOutput.array(), is(new byte[]{(byte) 0x81, 0x5C}));
        actualOutput.clear();
        assertThat(encoder.encode(input, actualOutput, true), is(CoderResult.OVERFLOW));
        assertThat(actualOutput.position(), is(1));
        assertThat(actualOutput.get(0), is((byte) 'C'));
        actualOutput.clear();
        assertThat(encoder.encode(input, actualOutput, true), is(CoderResult.OVERFLOW));
        assertThat(actualOutput.position(), is(2));
        assertThat(actualOutput.array(), is(new byte[]{(byte) 0x81, 0x5F}));
        actualOutput.clear();
        assertThat(encoder.encode(input, actualOutput, true), is(CoderResult.UNDERFLOW));
        assertThat(actualOutput.position(), is(1));
        assertThat(actualOutput.get(0), is((byte) 'B'));
    }
    
    @Test
    void assertEncodeSurrogates() {
        CharsetEncoder encoder = charset.newEncoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT);
        CharBuffer trailingHighSurrogate = CharBuffer.wrap(new char[]{'A', HIGH_SURROGATE});
        ByteBuffer actualOutput = ByteBuffer.allocate(8);
        assertThat(encoder.encode(trailingHighSurrogate, actualOutput, false), is(CoderResult.UNDERFLOW));
        assertThat(trailingHighSurrogate.remaining(), is(1));
        assertThat(actualOutput.position(), is(1));
        encoder.reset();
        actualOutput.clear();
        CharBuffer highSurrogateBeforeOverride = CharBuffer.wrap(new char[]{'A', HIGH_SURROGATE, HORIZONTAL_BAR});
        assertThat(encoder.encode(highSurrogateBeforeOverride, actualOutput, true), is(CoderResult.malformedForLength(1)));
        assertThat(actualOutput.position(), is(1));
        assertThat(new String(new char[]{HIGH_SURROGATE, HORIZONTAL_BAR}).getBytes(charset), is(new byte[]{'?', (byte) 0x81, 0x5C}));
        encoder.reset();
        assertThat(encoder.encode(CharBuffer.wrap(new char[]{HIGH_SURROGATE, LOW_SURROGATE}), ByteBuffer.allocate(8), true), is(CoderResult.unmappableForLength(2)));
        encoder.reset();
        assertThat(encoder.encode(CharBuffer.wrap(new char[]{LOW_SURROGATE, 'A'}), ByteBuffer.allocate(8), true), is(CoderResult.malformedForLength(1)));
        encoder.reset();
        assertThat(encoder.encode(CharBuffer.wrap(new char[]{'A', HIGH_SURROGATE}), ByteBuffer.allocate(8), true), is(CoderResult.malformedForLength(1)));
    }
    
    @Test
    void assertEncodeRepeatedUnmappableInLinearTime() {
        int inputLength = 2000;
        AtomicInteger readCount = new AtomicInteger();
        CharSequence repeatedUnmappable = new CharSequence() {
            
            @Override
            public int length() {
                return inputLength;
            }
            
            @Override
            public char charAt(final int index) {
                readCount.incrementAndGet();
                return LATIN_SMALL_E_ACUTE;
            }
            
            @Override
            public CharSequence subSequence(final int start, final int end) {
                throw new UnsupportedOperationException();
            }
        };
        CharsetEncoder encoder = charset.newEncoder().onMalformedInput(CodingErrorAction.REPLACE).onUnmappableCharacter(CodingErrorAction.REPLACE);
        ByteBuffer actualOutput = ByteBuffer.allocate(inputLength * 2);
        assertThat(encoder.encode(CharBuffer.wrap(repeatedUnmappable), actualOutput, true), is(CoderResult.UNDERFLOW));
        assertThat(encoder.flush(actualOutput), is(CoderResult.UNDERFLOW));
        byte[] actualBytes = new byte[actualOutput.position()];
        actualOutput.flip();
        actualOutput.get(actualBytes);
        byte[] expectedBytes = new byte[inputLength];
        Arrays.fill(expectedBytes, (byte) '?');
        assertThat(actualBytes, is(expectedBytes));
        assertThat(readCount.get(), lessThanOrEqualTo(inputLength * 4));
        String mixedText = new String(new char[]{LATIN_SMALL_E_ACUTE, EM_DASH, FULLWIDTH_REVERSE_SOLIDUS, HIGH_SURROGATE, LOW_SURROGATE, HORIZONTAL_BAR, '\\', YEN_SIGN, OVERLINE, '~', '日'});
        assertThat(mixedText.getBytes(charset), is(new byte[]{'?', '?', '?', '?', (byte) 0x81, 0x5C, (byte) 0x81, 0x5F, 0x5C, 0x7E, 0x7E, (byte) 0x93, (byte) 0xFA}));
    }
}
