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

package org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.execute.protocol;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.apache.shardingsphere.database.protocol.firebird.payload.FirebirdPacketPayload;
import org.firebirdsql.extern.decimal.Decimal128;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

class FirebirdDecimal128BinaryProtocolValueTest {
    
    private final FirebirdDecimal128BinaryProtocolValue protocolValue = new FirebirdDecimal128BinaryProtocolValue();
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("decimalArguments")
    void assertReadAndWritePreserveFractionalValues(final String name, final BigDecimal expected) {
        ByteBuf buffer = Unpooled.buffer();
        try {
            FirebirdPacketPayload payload = new FirebirdPacketPayload(buffer, StandardCharsets.UTF_8);
            protocolValue.write(payload, expected);
            assertThat(buffer.readableBytes(), is(16));
            buffer.writeInt(42);
            assertThat(protocolValue.read(payload), is(expected));
            assertThat(buffer.readInt(), is(42));
        } finally {
            buffer.release();
        }
    }
    
    @Test
    void assertReadIndependentlyEncodedDecimal128Bytes() {
        ByteBuf buffer = Unpooled.wrappedBuffer(Decimal128.valueOf(new BigDecimal("-1.25")).toBytes());
        try {
            assertThat(protocolValue.read(new FirebirdPacketPayload(buffer, StandardCharsets.UTF_8)), is(new BigDecimal("-1.25")));
        } finally {
            buffer.release();
        }
    }
    
    @Test
    void assertGetLength() {
        assertThat(protocolValue.getLength(new FirebirdPacketPayload(Unpooled.EMPTY_BUFFER, StandardCharsets.UTF_8)), is(16));
    }
    
    private static Stream<Arguments> decimalArguments() {
        return Stream.of(
                Arguments.of("fractional", new BigDecimal("1.25")),
                Arguments.of("negative fractional", new BigDecimal("-123.456789012345")),
                Arguments.of("high precision", new BigDecimal("1234567890123456789012345678901234")));
    }
}
