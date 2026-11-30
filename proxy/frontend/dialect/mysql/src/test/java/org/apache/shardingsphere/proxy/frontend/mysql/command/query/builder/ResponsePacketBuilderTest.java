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

package org.apache.shardingsphere.proxy.frontend.mysql.command.query.builder;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.apache.shardingsphere.database.protocol.binary.BinaryRow;
import org.apache.shardingsphere.database.protocol.mysql.constant.MySQLBinaryColumnType;
import org.apache.shardingsphere.database.protocol.mysql.constant.MySQLCharacterSets;
import org.apache.shardingsphere.database.protocol.mysql.packet.command.query.MySQLColumnDefinition41Packet;
import org.apache.shardingsphere.database.protocol.mysql.packet.command.query.MySQLColumnDefinitionFlag;
import org.apache.shardingsphere.database.protocol.mysql.packet.command.query.MySQLFieldCountPacket;
import org.apache.shardingsphere.database.protocol.mysql.packet.command.query.binary.execute.MySQLBinaryResultSetRowPacket;
import org.apache.shardingsphere.database.protocol.mysql.packet.command.query.text.MySQLTextResultSetRowPacket;
import org.apache.shardingsphere.database.protocol.mysql.packet.generic.MySQLEofPacket;
import org.apache.shardingsphere.database.protocol.mysql.packet.generic.MySQLOKPacket;
import org.apache.shardingsphere.database.protocol.mysql.payload.MySQLPacketPayload;
import org.apache.shardingsphere.database.protocol.packet.DatabasePacket;
import org.apache.shardingsphere.proxy.backend.mysql.connector.jdbc.resultset.MySQLTimestampWithOriginalLocalDateTime;
import org.apache.shardingsphere.proxy.backend.mysql.response.header.query.MySQLQueryHeaderBuilder;
import org.apache.shardingsphere.proxy.backend.response.data.QueryResponseCell;
import org.apache.shardingsphere.proxy.backend.response.data.QueryResponseRow;
import org.apache.shardingsphere.proxy.backend.response.header.query.QueryHeader;
import org.apache.shardingsphere.proxy.backend.response.header.query.QueryResponseHeader;
import org.apache.shardingsphere.proxy.backend.response.header.update.UpdateResponseHeader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.internal.configuration.plugins.Plugins;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ResponsePacketBuilderTest {
    
    private static final int SESSION_CHARACTER_SET = MySQLCharacterSets.UTF8_GENERAL_CI.getId();
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("queryResponsePacketsProvider")
    void assertBuildQueryResponsePackets(final String name, final QueryHeader queryHeader, final int sessionCharacterSet, final int statusFlags,
                                         final int expectedCharacterSet, final MySQLBinaryColumnType expectedColumnType, final int expectedFlags, final int expectedDecimals) {
        QueryResponseHeader queryResponseHeader = new QueryResponseHeader(Collections.singletonList(queryHeader));
        Collection<DatabasePacket> actual = ResponsePacketBuilder.buildQueryResponsePackets(queryResponseHeader, sessionCharacterSet, statusFlags);
        List<DatabasePacket> actualPackets = new ArrayList<>(actual);
        assertThat(name, actualPackets.size(), is(3));
        MySQLFieldCountPacket fieldCountPacket = (MySQLFieldCountPacket) actualPackets.get(0);
        assertThat(fieldCountPacket.getColumnCount(), is(1));
        MySQLColumnDefinition41Packet columnDefinitionPacket = (MySQLColumnDefinition41Packet) actualPackets.get(1);
        ByteBuf buffer = Unpooled.buffer();
        columnDefinitionPacket.write(new MySQLPacketPayload(buffer, StandardCharsets.UTF_8));
        buffer.readerIndex(0);
        MySQLPacketPayload payload = new MySQLPacketPayload(buffer, StandardCharsets.UTF_8);
        payload.readStringLenenc();
        payload.readStringLenenc();
        payload.readStringLenenc();
        payload.readStringLenenc();
        payload.readStringLenenc();
        payload.readStringLenenc();
        payload.readIntLenenc();
        int actualCharacterSet = payload.readInt2();
        payload.readInt4();
        int actualColumnType = payload.readInt1();
        int actualFlags = payload.readInt2();
        assertThat(actualCharacterSet, is(expectedCharacterSet));
        assertThat(actualColumnType, is(expectedColumnType.getValue()));
        assertThat(actualFlags, is(expectedFlags));
        int actualDecimals = payload.readInt1();
        assertThat(actualDecimals, is(expectedDecimals));
        MySQLEofPacket eofPacket = (MySQLEofPacket) actualPackets.get(2);
        assertThat(eofPacket.getStatusFlags(), is(statusFlags));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("textRowPacketArguments")
    void assertBuildTextRowPacket(final String scenario, final int jdbcType, final Object value, final Object expected) {
        QueryResponseRow row = new QueryResponseRow(Collections.singletonList(new QueryResponseCell(jdbcType, value)));
        MySQLTextResultSetRowPacket actual = ResponsePacketBuilder.buildTextRowPacket(row);
        assertThat(actual.getData(), is(Collections.singletonList(expected)));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("binaryRowPacketArguments")
    void assertBuildBinaryRowPacket(final String scenario, final int jdbcType, final Object value, final Object expected,
                                    final MySQLBinaryColumnType expectedColumnType) throws ReflectiveOperationException {
        QueryResponseRow row = new QueryResponseRow(Collections.singletonList(new QueryResponseCell(jdbcType, value)));
        MySQLBinaryResultSetRowPacket actual = ResponsePacketBuilder.buildBinaryRowPacket(row);
        BinaryRow actualRow = getBinaryRow(actual);
        assertThat(actualRow.getCells().iterator().next().getData(), is(expected));
        assertThat(actualRow.getCells().iterator().next().getColumnType(), is(expectedColumnType));
    }
    
    private BinaryRow getBinaryRow(final MySQLBinaryResultSetRowPacket packet) throws ReflectiveOperationException {
        return (BinaryRow) Plugins.getMemberAccessor().get(MySQLBinaryResultSetRowPacket.class.getDeclaredField("row"), packet);
    }
    
    private static Stream<Arguments> textRowPacketArguments() {
        Timestamp timestamp = Timestamp.valueOf("2024-01-15 12:34:56.123456");
        LocalDateTime wallTime = LocalDateTime.parse("2024-01-15T20:34:56.123456");
        return Stream.of(
                Arguments.of("timestamp with source wall time", Types.TIMESTAMP, new MySQLTimestampWithOriginalLocalDateTime(timestamp, wallTime), wallTime),
                Arguments.of("ordinary timestamp", Types.TIMESTAMP, timestamp, timestamp),
                Arguments.of("datetime wall time", Types.TIMESTAMP, wallTime, wallTime),
                Arguments.of("integer", Types.INTEGER, 1, 1));
    }
    
    private static Stream<Arguments> binaryRowPacketArguments() {
        Timestamp timestamp = Timestamp.valueOf("2024-01-15 12:34:56.123456");
        LocalDateTime wallTime = LocalDateTime.parse("2024-01-15T20:34:56.123456");
        return Stream.of(
                Arguments.of("timestamp with source wall time", Types.TIMESTAMP, new MySQLTimestampWithOriginalLocalDateTime(timestamp, wallTime), wallTime, MySQLBinaryColumnType.TIMESTAMP),
                Arguments.of("ordinary timestamp", Types.TIMESTAMP, timestamp, timestamp, MySQLBinaryColumnType.TIMESTAMP),
                Arguments.of("datetime wall time", Types.TIMESTAMP, wallTime, wallTime, MySQLBinaryColumnType.TIMESTAMP),
                Arguments.of("integer", Types.INTEGER, 1, 1, MySQLBinaryColumnType.LONG));
    }
    
    @Test
    void assertBuildTextRowPacketWithNull() {
        MySQLTextResultSetRowPacket actual = ResponsePacketBuilder.buildTextRowPacket(new QueryResponseRow(Collections.singletonList(new QueryResponseCell(Types.TIMESTAMP, null))));
        assertNull(actual.getData().iterator().next());
    }
    
    @Test
    void assertBuildBinaryRowPacketWithNull() throws ReflectiveOperationException {
        MySQLBinaryResultSetRowPacket actual = ResponsePacketBuilder.buildBinaryRowPacket(new QueryResponseRow(Collections.singletonList(new QueryResponseCell(Types.TIMESTAMP, null))));
        assertNull(getBinaryRow(actual).getCells().iterator().next().getData());
    }
    
    @Test
    void assertBuildTextRowPacketWithoutCells() {
        MySQLTextResultSetRowPacket actual = ResponsePacketBuilder.buildTextRowPacket(new QueryResponseRow(Collections.emptyList()));
        assertTrue(actual.getData().isEmpty());
    }
    
    @Test
    void assertBuildBinaryRowPacketWithoutCells() throws ReflectiveOperationException {
        MySQLBinaryResultSetRowPacket actual = ResponsePacketBuilder.buildBinaryRowPacket(new QueryResponseRow(Collections.emptyList()));
        assertTrue(getBinaryRow(actual).getCells().isEmpty());
    }
    
    @Test
    void assertBuildUpdateResponsePackets() {
        UpdateResponseHeader updateResponseHeader = mock(UpdateResponseHeader.class);
        when(updateResponseHeader.getUpdateCount()).thenReturn(10L);
        when(updateResponseHeader.getLastInsertId()).thenReturn(100L);
        Collection<DatabasePacket> actual = ResponsePacketBuilder.buildUpdateResponsePackets(updateResponseHeader, 3);
        List<DatabasePacket> actualPackets = new ArrayList<>(actual);
        assertThat(actualPackets.size(), is(1));
        MySQLOKPacket actualItem = (MySQLOKPacket) actualPackets.get(0);
        assertThat(actualItem, isA(MySQLOKPacket.class));
        assertThat(actualItem.getAffectedRows(), is(10L));
        assertThat(actualItem.getLastInsertId(), is(100L));
        assertThat(actualItem.getStatusFlag(), is(3));
    }
    
    private static Stream<Arguments> queryResponsePacketsProvider() {
        QueryHeader mysqlDatetimeHeader = new QueryHeader("foo_db", "foo_table", "foo_datetime", "foo_datetime", Types.TIMESTAMP, "DATETIME", 26, 6, true, false, false, false);
        mysqlDatetimeHeader.getProtocolAttributes().put(MySQLQueryHeaderBuilder.COLUMN_TYPE, MySQLBinaryColumnType.DATETIME);
        return Stream.of(
                Arguments.of(
                        "Non-binary column uses session charset and unsigned/auto_increment flags",
                        new QueryHeader("schema1", "table1", "columnLabel1", "columnName1", Types.INTEGER, "INTEGER", 6, 2, false, true, false, true),
                        SESSION_CHARACTER_SET,
                        1,
                        SESSION_CHARACTER_SET,
                        MySQLBinaryColumnType.LONG,
                        MySQLColumnDefinitionFlag.PRIMARY_KEY.getValue() + MySQLColumnDefinitionFlag.UNSIGNED.getValue() + MySQLColumnDefinitionFlag.AUTO_INCREMENT.getValue(),
                        2),
                Arguments.of(
                        "Binary column type sets BINARY charset, binary collation and blob flag",
                        new QueryHeader("schema2", "table2", "columnLabel2", "columnName2", Types.BINARY, "BLOB", 9, 1, true, false, true, false),
                        SESSION_CHARACTER_SET,
                        2,
                        MySQLCharacterSets.BINARY.getId(),
                        MySQLBinaryColumnType.LONG_BLOB,
                        MySQLColumnDefinitionFlag.NOT_NULL.getValue() + MySQLColumnDefinitionFlag.BINARY_COLLATION.getValue() + MySQLColumnDefinitionFlag.BLOB.getValue(),
                        1),
                Arguments.of(
                        "Binary type name only keeps session charset and binary collation without blob flag",
                        new QueryHeader("schema3", "table3", "columnLabel3", "columnName3", Types.VARCHAR, "VARBINARY", 12, 0, true, false, false, false),
                        SESSION_CHARACTER_SET,
                        4,
                        SESSION_CHARACTER_SET,
                        MySQLBinaryColumnType.VAR_STRING,
                        MySQLColumnDefinitionFlag.BINARY_COLLATION.getValue(),
                        0),
                Arguments.of(
                        "CLOB uses session charset and blob flag without binary or unsigned flags",
                        new QueryHeader("schema4", "table4", "columnLabel4", "columnName4", Types.CLOB, "BLOB SUB_TYPE TEXT", 15, 0, false, false, false, false),
                        SESSION_CHARACTER_SET,
                        5,
                        SESSION_CHARACTER_SET,
                        MySQLBinaryColumnType.BLOB,
                        MySQLColumnDefinitionFlag.BLOB.getValue(),
                        0),
                Arguments.of(
                        "NCLOB uses session charset and blob flag without binary or unsigned flags",
                        new QueryHeader("schema5", "table5", "columnLabel5", "columnName5", Types.NCLOB, "NCLOB", 18, 0, false, false, false, false),
                        SESSION_CHARACTER_SET,
                        6,
                        SESSION_CHARACTER_SET,
                        MySQLBinaryColumnType.BLOB,
                        MySQLColumnDefinitionFlag.BLOB.getValue(),
                        0),
                Arguments.of("time-whole-second", new QueryHeader("foo_db", "foo_table", "foo_time", "foo_time", Types.TIME, "TIME", 10, 0, true, false, false, false),
                        SESSION_CHARACTER_SET, 0, MySQLCharacterSets.BINARY.getId(), MySQLBinaryColumnType.TIME, 0, 0),
                Arguments.of("time-milliseconds", new QueryHeader("foo_db", "foo_table", "foo_time", "foo_time", Types.TIME, "TIME", 14, 3, true, false, false, false),
                        SESSION_CHARACTER_SET, 0, MySQLCharacterSets.BINARY.getId(), MySQLBinaryColumnType.TIME, 0, 3),
                Arguments.of("time-microseconds", new QueryHeader("foo_db", "foo_table", "foo_time", "foo_time", Types.TIME, "TIME", 17, 6, true, false, false, false),
                        SESSION_CHARACTER_SET, 0, MySQLCharacterSets.BINARY.getId(), MySQLBinaryColumnType.TIME, 0, 6),
                Arguments.of("mysql-datetime", mysqlDatetimeHeader, SESSION_CHARACTER_SET, 0, SESSION_CHARACTER_SET, MySQLBinaryColumnType.DATETIME, 0, 6),
                Arguments.of("timestamp", new QueryHeader("foo_db", "foo_table", "foo_timestamp", "foo_timestamp", Types.TIMESTAMP, "TIMESTAMP", 26, 6, true, false, false, false),
                        SESSION_CHARACTER_SET, 0, SESSION_CHARACTER_SET, MySQLBinaryColumnType.TIMESTAMP, 0, 6),
                Arguments.of("unconfirmed-datetime", new QueryHeader("foo_db", "foo_table", "foo_datetime", "foo_datetime", Types.TIMESTAMP, "DATETIME", 26, 6, true, false, false, false),
                        SESSION_CHARACTER_SET, 0, SESSION_CHARACTER_SET, MySQLBinaryColumnType.TIMESTAMP, 0, 6),
                Arguments.of("missing-type-name", new QueryHeader("foo_db", "foo_table", "foo_timestamp", "foo_timestamp", Types.TIMESTAMP, "", 26, 6, true, false, false, false),
                        SESSION_CHARACTER_SET, 0, SESSION_CHARACTER_SET, MySQLBinaryColumnType.TIMESTAMP, 0, 6));
    }
}
