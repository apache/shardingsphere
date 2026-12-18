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

package org.apache.shardingsphere.database.protocol.mysql.packet.command.query.binary.execute;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import org.apache.shardingsphere.database.protocol.binary.BinaryCell;
import org.apache.shardingsphere.database.protocol.binary.BinaryRow;
import org.apache.shardingsphere.database.protocol.mysql.constant.MySQLBinaryColumnType;
import org.apache.shardingsphere.database.protocol.mysql.payload.MySQLPacketPayload;
import org.apache.shardingsphere.database.protocol.payload.PacketPayload;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class MySQLBinaryResultSetRowPacketTest {
    
    @Mock
    private MySQLPacketPayload payload;
    
    @Test
    void assertWrite() {
        BinaryRow row = new BinaryRow(Arrays.asList(new BinaryCell(MySQLBinaryColumnType.STRING, "value"), new BinaryCell(MySQLBinaryColumnType.STRING, null)));
        MySQLBinaryResultSetRowPacket actual = new MySQLBinaryResultSetRowPacket(row);
        actual.write(payload);
        verify(payload).writeInt1(0x00);
        verify(payload).writeInt1(0x08);
        verify(payload).writeStringLenenc("value");
    }
    
    @ParameterizedTest(name = "{argumentSetName}")
    @MethodSource("singleColumnRows")
    void assertWriteSingleColumn(final BinaryCell cell, final byte[] expected) {
        BinaryRow row = new BinaryRow(Collections.singletonList(cell));
        ByteBuf actual = Unpooled.buffer();
        try {
            PacketPayload actualPayload = new MySQLPacketPayload(actual, StandardCharsets.UTF_8);
            new MySQLBinaryResultSetRowPacket(row).write(actualPayload);
            assertThat(ByteBufUtil.getBytes(actual), is(expected));
        } finally {
            actual.release();
        }
    }
    
    private static Stream<Arguments> singleColumnRows() {
        return Stream.of(
                Arguments.argumentSet("BIT(1) zero", new BinaryCell(MySQLBinaryColumnType.BIT, false), new byte[]{0, 0, 1, 0}),
                Arguments.argumentSet("BIT(1) one", new BinaryCell(MySQLBinaryColumnType.BIT, true), new byte[]{0, 0, 1, 1}),
                Arguments.argumentSet("BIT(1) null", new BinaryCell(MySQLBinaryColumnType.BIT, null), new byte[]{0, 4}),
                Arguments.argumentSet("BIT(8) high bit", new BinaryCell(MySQLBinaryColumnType.BIT, new byte[]{(byte) 0x80}), new byte[]{0, 0, 1, (byte) 0x80}),
                Arguments.argumentSet("BIT(64) leading zero", new BinaryCell(MySQLBinaryColumnType.BIT, new byte[]{0, 1, 2, 3, 4, 5, 6, 7}), new byte[]{0, 0, 8, 0, 1, 2, 3, 4, 5, 6, 7}),
                Arguments.argumentSet("VARCHAR boolean", new BinaryCell(MySQLBinaryColumnType.VARCHAR, true), new byte[]{0, 0, 4, 't', 'r', 'u', 'e'}));
    }
}
