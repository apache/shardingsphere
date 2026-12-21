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
import org.apache.shardingsphere.database.protocol.firebird.constant.protocol.FirebirdProtocolVersion;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdCommandPacketType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.FirebirdBinaryColumnType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdBatchColumnDescriptor;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdBatchMessageCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.execute.FirebirdExecuteStatementPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.prepare.FirebirdPrepareStatementPacket;
import org.apache.shardingsphere.database.protocol.firebird.payload.FirebirdPacketPayload;
import org.apache.shardingsphere.sql.parser.engine.api.CacheOption;
import org.apache.shardingsphere.sql.parser.engine.api.SQLParserEngine;
import org.firebirdsql.gds.BlrConstants;
import org.junit.jupiter.api.Test;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.charset.UnsupportedCharsetException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FirebirdCharacterSetsTest {
    
    @Test
    void assertFindSqlAscii() {
        assertThat(FirebirdCharacterSets.findCharacterSet("ASCII"), is(StandardCharsets.US_ASCII));
    }
    
    @Test
    void assertFindUTF8() {
        assertThat(FirebirdCharacterSets.findCharacterSet("utf8"), is(StandardCharsets.UTF_8));
    }
    
    @Test
    void assertFindUTF8WithQuotes() {
        assertThat(FirebirdCharacterSets.findCharacterSet("'utf8'"), is(StandardCharsets.UTF_8));
    }
    
    @Test
    void assertFindSjis0208() {
        Charset actualCharset = FirebirdCharacterSets.findCharacterSet("SJIS_0208");
        assertThat(actualCharset.name(), is("SJIS_0208"));
        byte[] encodedBytes = new byte[]{(byte) 0x93, (byte) 0xFA, (byte) 0x96, 0x7B, (byte) 0x8C, (byte) 0xEA, (byte) 0x81, 0x5C, (byte) 0x81, 0x5F, (byte) 0x81, 0x60, 0x5C, 0x7E};
        String expectedText = "日本語" + (char) 0x2015 + '\\' + (char) 0x301C + (char) 0x00A5 + (char) 0x203E;
        String actualText = new String(encodedBytes, actualCharset);
        assertThat(actualText, is(expectedText));
        assertThat(actualText.getBytes(actualCharset), is(encodedBytes));
    }
    
    @Test
    void assertDecodeSjis0208BoundTextParameters() {
        Charset sjis0208 = FirebirdCharacterSets.findCharacterSet("SJIS_0208");
        byte[] fixedTextBytes = new byte[]{0x5C, 0x7E, (byte) 0x81, 0x5C, (byte) 0x81, 0x5F};
        byte[] varyingTextBytes = new byte[]{(byte) 0x93, (byte) 0xFA, (byte) 0x96, 0x7B, (byte) 0x8C, (byte) 0xEA, 0x5C, 0x7E, (byte) 0x81, 0x60};
        ByteBuf blr = Unpooled.buffer().writeZero(4).writeByte(4).writeByte(0).writeByte(BlrConstants.blr_text2).writeShortLE(5).writeShortLE(fixedTextBytes.length).writeZero(2)
                .writeByte(BlrConstants.blr_varying2).writeShortLE(5).writeShortLE(varyingTextBytes.length).writeZero(2).writeByte(BlrConstants.blr_end);
        ByteBuf buffer = Unpooled.buffer();
        try {
            FirebirdPacketPayload payload = new FirebirdPacketPayload(buffer, sjis0208);
            payload.writeInt4(FirebirdCommandPacketType.EXECUTE.getValue());
            payload.writeInt4(1);
            payload.writeInt4(2);
            payload.writeBuffer(blr);
            payload.writeInt4(0);
            payload.writeInt4(1);
            payload.writeInt1(0);
            payload.writePadding(1);
            payload.writeBytes(fixedTextBytes);
            payload.writePadding(fixedTextBytes.length);
            payload.writeBuffer(varyingTextBytes);
            FirebirdExecuteStatementPacket actual = new FirebirdExecuteStatementPacket(payload, FirebirdProtocolVersion.PROTOCOL_VERSION13);
            assertThat(actual.getParameterValues(), is(Arrays.asList(new String(new char[]{0x00A5, 0x203E, 0x2015, '\\'}), "日本語" + (char) 0x00A5 + (char) 0x203E + (char) 0x301C)));
        } finally {
            blr.release();
            buffer.release();
        }
    }
    
    @Test
    void assertDecodeSjis0208BatchTextParameters() {
        Charset sjis0208 = FirebirdCharacterSets.findCharacterSet("SJIS_0208");
        byte[] textBytes = new byte[]{0x5C, 0x7E};
        byte[] varyingBytes = new byte[]{0x5C, 0x7E, (byte) 0x81, 0x5F};
        ByteBuf buffer = Unpooled.buffer();
        try {
            FirebirdPacketPayload payload = new FirebirdPacketPayload(buffer, sjis0208);
            payload.writeInt4(FirebirdCommandPacketType.BATCH_MSG.getValue());
            payload.writeInt4(42);
            payload.writeInt4(1);
            payload.writeInt1(0);
            payload.writePadding(1);
            payload.writeBytes(textBytes);
            payload.writePadding(textBytes.length);
            payload.writeBuffer(varyingBytes);
            FirebirdBatchMessageCommandPacket packet = new FirebirdBatchMessageCommandPacket(payload);
            List<FirebirdBatchColumnDescriptor> descriptors = Arrays.asList(
                    new FirebirdBatchColumnDescriptor(FirebirdBinaryColumnType.TEXT, textBytes.length, 5, 0),
                    new FirebirdBatchColumnDescriptor(FirebirdBinaryColumnType.VARYING, varyingBytes.length, 5, 0));
            List<List<Object>> actual = packet.readParameterValues(descriptors);
            assertThat(actual, is(Collections.singletonList(Arrays.asList(new String(new char[]{0x00A5, 0x203E}), new String(new char[]{0x00A5, 0x203E, '\\'})))));
        } finally {
            buffer.release();
        }
    }
    
    @Test
    void assertDecodeSjis0208SQLSyntaxAndLiterals() {
        Charset sjis0208 = FirebirdCharacterSets.findCharacterSet("SJIS_0208");
        byte[] operatorSQLBytes = "SELECT ~col, '".getBytes(StandardCharsets.US_ASCII);
        byte[] literalBodyBytes = new byte[]{0x5C, 0x7E, (byte) 0x81, 0x5C, (byte) 0x81, 0x5F, (byte) 0x95, 0x5C};
        byte[] qLiteralAndOperatorBytes = "', Q'~".getBytes(StandardCharsets.US_ASCII);
        byte[] qTildeBodyBytes = new byte[]{0x5C};
        byte[] qBackslashBytes = "~', Q'\\".getBytes(StandardCharsets.US_ASCII);
        byte[] qBackslashBodyBytes = new byte[]{0x7E};
        byte[] tailSQLBytes = "\\' FROM t WHERE a ~= 1 AND b ~< 2 AND c ~> 3".getBytes(StandardCharsets.US_ASCII);
        ByteBuf sqlBytes = Unpooled.wrappedBuffer(operatorSQLBytes, literalBodyBytes, qLiteralAndOperatorBytes, qTildeBodyBytes, qBackslashBytes, qBackslashBodyBytes, tailSQLBytes);
        ByteBuf packetBuffer = Unpooled.buffer();
        try {
            FirebirdPacketPayload payload = new FirebirdPacketPayload(packetBuffer, sjis0208);
            payload.writeInt4(FirebirdCommandPacketType.PREPARE_STATEMENT.getValue());
            payload.writeInt4(1);
            payload.writeInt4(2);
            payload.writeInt4(3);
            byte[] rawSQL = new byte[sqlBytes.readableBytes()];
            sqlBytes.readBytes(rawSQL);
            payload.writeBuffer(rawSQL);
            payload.writeBuffer(new byte[0]);
            payload.writeInt4(0);
            FirebirdPrepareStatementPacket actual = new FirebirdPrepareStatementPacket(payload);
            String expectedSQL = "SELECT ~col, '" + (char) 0x00A5 + (char) 0x203E + (char) 0x2015 + "\\表', Q'~" + (char) 0x00A5 + "~', Q'\\" + (char) 0x203E
                    + "\\' FROM t WHERE a ~= 1 AND b ~< 2 AND c ~> 3";
            assertThat(actual.getSQL(), is(expectedSQL));
            String parsableSQL = expectedSQL.substring(0, expectedSQL.indexOf(" WHERE "));
            assertNotNull(new SQLParserEngine("Firebird", new CacheOption(128, 1024L)).parse(parsableSQL, false));
        } finally {
            sqlBytes.release();
            packetBuffer.release();
        }
    }
    
    @Test
    void assertFindUnsupportedCharset() {
        assertThrows(UnsupportedCharsetException.class, () -> FirebirdCharacterSets.findCharacterSet("unknown_charset"));
    }
}
