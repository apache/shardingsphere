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

package org.apache.shardingsphere.database.protocol.firebird.payload;

import org.firebirdsql.encodings.EncodingDefinition;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

class FirebirdEncodingUtilsTest {
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("getEncodingDefinitionArguments")
    void assertGetEncodingDefinition(final String name, final Charset charset, final int expectedCharacterSetId, final int expectedMaxBytesPerChar) {
        EncodingDefinition actual = FirebirdEncodingUtils.getEncodingDefinition(charset);
        assertThat(actual.getFirebirdCharacterSetId(), is(expectedCharacterSetId));
        assertThat(actual.getMaxBytesPerChar(), is(expectedMaxBytesPerChar));
    }
    
    private static Stream<Arguments> getEncodingDefinitionArguments() {
        return Stream.of(
                Arguments.of("UTF8", StandardCharsets.UTF_8, 4, 4),
                Arguments.of("ISO8859_1", StandardCharsets.ISO_8859_1, 21, 1),
                Arguments.of("BIG_5", Charset.forName("Big5"), 56, 2),
                Arguments.of("GB_2312", Charset.forName("GB2312"), 57, 2),
                Arguments.of("unsupported charset", StandardCharsets.UTF_16, 0, 1));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("getEncodingDefinitionWithDeclaredCharacterSetArguments")
    void assertGetEncodingDefinitionWithDeclaredCharacterSet(final String name, final String characterSet, final int expectedCharacterSetId, final int expectedMaxBytesPerChar) {
        EncodingDefinition actual = FirebirdEncodingUtils.getEncodingDefinition(characterSet, StandardCharsets.UTF_8);
        assertThat(actual.getFirebirdCharacterSetId(), is(expectedCharacterSetId));
        assertThat(actual.getMaxBytesPerChar(), is(expectedMaxBytesPerChar));
    }
    
    private static Stream<Arguments> getEncodingDefinitionWithDeclaredCharacterSetArguments() {
        return Stream.of(
                Arguments.of("OCTETS", "octets", 1, 1),
                Arguments.of("BINARY", "BINARY", 1, 1),
                Arguments.of("NONE", "NONE", 0, 1),
                Arguments.of("transliterated", "WIN1252", 4, 4),
                Arguments.of("not declared", "", 4, 4));
    }
}
