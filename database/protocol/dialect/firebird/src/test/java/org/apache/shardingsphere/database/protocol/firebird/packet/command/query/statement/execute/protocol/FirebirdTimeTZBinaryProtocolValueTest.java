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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.charset.StandardCharsets;
import java.time.OffsetTime;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

class FirebirdTimeTZBinaryProtocolValueTest {
    
    @ParameterizedTest(name = "{1}: {2}")
    @CsvSource({
            "432000000, 1439, 12:00:00Z",
            "258723456, 1619, 10:11:12.345600+03:00",
            "612000000, 1919, 01:00:00+08:00",
            "162000000, 1139, 23:30:00-05:00",
            "755990000, 65064, 23:59:59+03:00",
            "755990000, -472, 23:59:59+03:00",
            "234000000, 65361, 01:30:00-05:00",
            "234000000, -175, 01:30:00-05:00"
    })
    void assertRead(final int encodedTime, final int encodedTimeZone, final String expected) {
        ByteBuf buffer = Unpooled.buffer();
        try {
            buffer.writeInt(encodedTime).writeInt(encodedTimeZone).writeInt(0x12345678);
            FirebirdPacketPayload actualPayload = new FirebirdPacketPayload(buffer, StandardCharsets.UTF_8);
            Object actual = new FirebirdTimeTZBinaryProtocolValue().read(actualPayload);
            assertThat(actual, is(OffsetTime.parse(expected)));
            assertThat(buffer.readerIndex(), is(8));
            assertThat(actualPayload.readInt4(), is(0x12345678));
        } finally {
            buffer.release();
        }
    }
    
    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "12:00:00Z, 432000000, 1439",
            "10:11:12.345600+03:00, 258723456, 1619",
            "10:11:12+03:00, 258720000, 1619",
            "12:00:00-05:00, 612000000, 1139",
            "12:00:00+05:30, 234000000, 1769",
            "01:00:00+08:00, 612000000, 1919",
            "23:30:00-05:00, 162000000, 1139",
            "00:15:30.123400+02:00, 801301234, 1559"
    })
    void assertWrite(final String value, final int encodedTime, final int encodedTimeZone) {
        ByteBuf buffer = Unpooled.buffer();
        try {
            new FirebirdTimeTZBinaryProtocolValue().write(new FirebirdPacketPayload(buffer, StandardCharsets.UTF_8), OffsetTime.parse(value));
            assertThat(buffer.readableBytes(), is(8));
            assertThat(buffer.readInt(), is(encodedTime));
            assertThat(buffer.readInt(), is(encodedTimeZone));
        } finally {
            buffer.release();
        }
    }
    
    @Test
    void assertGetLength() {
        assertThat(new FirebirdTimeTZBinaryProtocolValue().getLength(new FirebirdPacketPayload(Unpooled.EMPTY_BUFFER, StandardCharsets.UTF_8)), is(8));
    }
}
