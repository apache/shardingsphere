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

package org.apache.shardingsphere.database.protocol.firebird.packet.handshake;

import org.apache.shardingsphere.database.exception.core.exception.protocol.DatabaseProtocolException;
import org.apache.shardingsphere.database.exception.firebird.exception.connection.LoginErrorException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigInteger;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FirebirdSRPAuthenticationDataTest {
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("normalizeLoginArguments")
    void assertNormalizeLogin(final String name, final String login, final String expectedLogin) {
        assertThat(FirebirdSRPAuthenticationData.normalizeLogin(login), is(expectedLogin));
    }
    
    @Test
    void assertFirebirdSRPAuthenticationData() {
        FirebirdSRPAuthenticationData actual = new FirebirdSRPAuthenticationData("SHA-1", "alice", "password", "4");
        assertThat(actual.getClientPublicKey(), is(new BigInteger("4")));
        assertThat(actual.getClientProofHashAlgorithm(), is("SHA-1"));
        assertNotNull(actual.getPrivateKey());
        assertNotNull(actual.getPublicKey());
        assertNotNull(actual.getSalt());
        assertThat(actual.getSalt().length, is(32));
        assertNotNull(actual.getVerifier());
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("serverProofArguments")
    void assertServerProof(final String name, final String userPublicKey, final String user) {
        FirebirdSRPAuthenticationData actual = new FirebirdSRPAuthenticationData("SHA-1", "alice", "password", userPublicKey);
        byte[] actualServerProof = actual.serverProof(user);
        assertThat(actualServerProof.length, is(20));
        assertNotNull(actual.getSessionKey());
        assertThat(actual.getSessionKey().length, is(20));
    }
    
    @Test
    void assertServerProofWithUnknownHashAlgorithm() {
        FirebirdSRPAuthenticationData actual = new FirebirdSRPAuthenticationData("SHA-0", "alice", "password", "04");
        assertThat(assertThrows(DatabaseProtocolException.class, () -> actual.serverProof("alice")).getMessage(), is("Unrecognised hash algorithm `SHA-0`."));
    }
    
    @Test
    void assertGetPublicKeyHex() {
        FirebirdSRPAuthenticationData actual = new FirebirdSRPAuthenticationData("SHA-1", "alice", "password", "04");
        String actualPublicKeyHex = actual.getPublicKeyHex();
        assertFalse(actualPublicKeyHex.isEmpty());
        assertTrue(actualPublicKeyHex.matches("[0-9A-F]+"));
        assertThat(actualPublicKeyHex.length() % 2, is(0));
        assertTrue(actualPublicKeyHex.length() <= 256);
    }
    
    private static Stream<Arguments> normalizeLoginArguments() {
        return Stream.of(
                Arguments.of("null", null, null),
                Arguments.of("uppercase_unquoted", "abc", "ABC"),
                Arguments.of("leading_quote_only", "\"Abc", "\"ABC"),
                Arguments.of("quoted_escaped_quote", "\"Ab\"\"c\"", "Ab\"c"),
                Arguments.of("quoted_trailing_quote", "\"Abc\"\"", "Abc"),
                Arguments.of("quoted_unpaired_quote", "\"Ab\"c\"", "Ab"),
                Arguments.of("empty", "", ""),
                Arguments.of("quote_only", "\"\"", "\"\""));
    }
    
    private static Stream<Arguments> serverProofArguments() {
        return Stream.of(
                Arguments.of("max_length_client_public_key", repeat("AB", 128), "CSNB"),
                Arguments.of("regular_client_public_key", "04", "alice"));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidClientPublicKeyArguments")
    void assertRejectInvalidClientPublicKey(final String name, final String userPublicKey) {
        assertThrows(LoginErrorException.class, () -> new FirebirdSRPAuthenticationData("SHA-1", "alice", "password", userPublicKey));
    }
    
    private static String repeat(final String value, final int times) {
        return String.join("", java.util.Collections.nCopies(times, value));
    }
    
    private static Stream<Arguments> invalidClientPublicKeyArguments() {
        return Stream.of(
                Arguments.of("zero", "0"),
                Arguments.of("zero_padded", "00"),
                Arguments.of("empty", ""),
                Arguments.of("null", null),
                Arguments.of("non_hex", "xyz"),
                Arguments.of("negative_sign", "-4"),
                Arguments.of("equal_to_n", "E67D2E994B2F900C3F41F08F5BB2627ED0D49EE1FE767A52EFCD565CD6E768812C3E1E9CE8F0A8BEA6CB13CD29DDEBF7A96D4A93B55D488DF"
                        + "099A15C89DCB0640738EB2CBDD9A8F7BAB561AB1B0DC1C6CDABF303264A08D1BCA932D1F1EE428B619D970F342ABA9A65793B8B2F041AE5364350C16F735F56ECBCA87BD57B29E7"),
                Arguments.of("greater_than_n", repeat("FF", 128)),
                Arguments.of("too_long", repeat("AB", 129)));    }
}
