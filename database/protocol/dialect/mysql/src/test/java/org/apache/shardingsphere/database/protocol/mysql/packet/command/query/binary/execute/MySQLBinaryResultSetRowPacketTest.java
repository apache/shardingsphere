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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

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
    
    @Test
    void assertWriteIntegerValues() {
        BinaryRow row = new BinaryRow(Arrays.asList(new BinaryCell(MySQLBinaryColumnType.TINY, (byte) -128), new BinaryCell(MySQLBinaryColumnType.TINY, 255),
                new BinaryCell(MySQLBinaryColumnType.SHORT, (short) -32767), new BinaryCell(MySQLBinaryColumnType.SHORT, 65535), new BinaryCell(MySQLBinaryColumnType.YEAR, 2024),
                new BinaryCell(MySQLBinaryColumnType.YEAR, 0)));
        ByteBuf actual = Unpooled.buffer();
        new MySQLBinaryResultSetRowPacket(row).write(new MySQLPacketPayload(actual, StandardCharsets.UTF_8));
        assertThat(ByteBufUtil.getBytes(actual), is(new byte[]{0, 0, (byte) 0x80, (byte) 0xff, 1, (byte) 0x80, (byte) 0xff, (byte) 0xff, (byte) 0xe8, 7, 0, 0}));
    }
}
