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

package org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.prepare;

import org.apache.shardingsphere.database.exception.core.exception.protocol.DatabaseProtocolException;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.FirebirdBinaryColumnType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.info.type.sql.FirebirdSQLInfoPacketType;
import org.apache.shardingsphere.database.protocol.firebird.payload.FirebirdPacketPayload;
import org.apache.shardingsphere.database.protocol.payload.PacketPayload;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereColumn;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.firebirdsql.gds.ISCConstants;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.sql.Types;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FirebirdReturnColumnPacketTest {
    
    @Mock
    private FirebirdPacketPayload payload;
    
    @Test
    void assertGetColumnTypeWithJdbcType() {
        assertThat(createPacket(Collections.emptyList(), Types.VARCHAR, null, false, null).getColumnType(), is(FirebirdBinaryColumnType.VARYING));
    }
    
    @Test
    void assertGetColumnTypeWithBlobColumn() {
        assertThat(createPacket(Collections.emptyList(), Types.VARCHAR, null, true, null).getColumnType(), is(FirebirdBinaryColumnType.BLOB));
    }
    
    @Test
    void assertWrite() {
        FirebirdReturnColumnPacket packet = createPacket(Arrays.asList(
                FirebirdSQLInfoPacketType.SQLDA_SEQ,
                FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.SUB_TYPE,
                FirebirdSQLInfoPacketType.SCALE,
                FirebirdSQLInfoPacketType.LENGTH,
                FirebirdSQLInfoPacketType.FIELD,
                FirebirdSQLInfoPacketType.ALIAS,
                FirebirdSQLInfoPacketType.RELATION,
                FirebirdSQLInfoPacketType.RELATION_ALIAS,
                FirebirdSQLInfoPacketType.OWNER,
                FirebirdSQLInfoPacketType.DESCRIBE_END), Types.VARCHAR, 99, false, null);
        when(payload.getCharset()).thenReturn(StandardCharsets.UTF_8);
        packet.write(payload);
        verify(payload).writeInt1(FirebirdSQLInfoPacketType.SQLDA_SEQ.getCode());
        verify(payload).writeInt1(FirebirdSQLInfoPacketType.DESCRIBE_END.getCode());
        verify(payload).writeInt4LE(99);
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("assertWriteLengthArguments")
    void assertWriteLength(final String name, final FirebirdBinaryColumnType columnType, final int expectedLength) {
        FirebirdReturnColumnPacket packet = createPacket(Collections.singletonList(FirebirdSQLInfoPacketType.LENGTH), Types.INTEGER, 99, false, null);
        try (MockedStatic<FirebirdBinaryColumnType> mocked = mockStatic(FirebirdBinaryColumnType.class)) {
            mocked.when(() -> FirebirdBinaryColumnType.valueOfJDBCType(Types.INTEGER)).thenReturn(columnType);
            packet.write(payload);
        }
        verify(payload).writeInt4LE(expectedLength);
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("numericStorageArguments")
    void assertGetStorageType(final String scenario, final int dataType, final int precision, final FirebirdBinaryColumnType expected) {
        FirebirdReturnColumnPacket packet = createPacket(Collections.emptyList(), dataType, precision, false, null);
        assertThat(packet.getStorageType(), is(expected));
    }
    
    private static Stream<Arguments> numericStorageArguments() {
        return Stream.of(
                Arguments.of("numeric_short", Types.NUMERIC, 4, FirebirdBinaryColumnType.SHORT),
                Arguments.of("decimal_minimum", Types.DECIMAL, 4, FirebirdBinaryColumnType.LONG),
                Arguments.of("numeric_long", Types.NUMERIC, 9, FirebirdBinaryColumnType.LONG),
                Arguments.of("numeric_int64", Types.NUMERIC, 18, FirebirdBinaryColumnType.INT64),
                Arguments.of("decimal_int128", Types.DECIMAL, 19, FirebirdBinaryColumnType.INT128));
    }
    
    @Test
    void assertWriteWithNumericBatchMetadata() {
        ShardingSphereColumn column = new ShardingSphereColumn("foo_number", Types.NUMERIC, false, false, false, true, false, true);
        Collection<FirebirdSQLInfoPacketType> items =
                Arrays.asList(FirebirdSQLInfoPacketType.TYPE, FirebirdSQLInfoPacketType.SUB_TYPE, FirebirdSQLInfoPacketType.SCALE, FirebirdSQLInfoPacketType.LENGTH);
        FirebirdReturnColumnPacket packet = new FirebirdReturnColumnPacket(items, 1, null, column, null, null, null, 4, false, null, 2);
        packet.write((PacketPayload) payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.INT64.getValue() + 1);
        verify(payload).writeInt4LE(1);
        verify(payload).writeInt4LE(0);
        verify(payload).writeInt4LE(Long.BYTES);
    }
    
    @Test
    void assertWriteWithUnknownTextLength() {
        FirebirdReturnColumnPacket packet = createPacket(Collections.singletonList(FirebirdSQLInfoPacketType.LENGTH), Types.VARCHAR, null, false, null);
        packet.write((PacketPayload) payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.VARYING.getLength());
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("assertWriteSubTypeArguments")
    void assertWriteSubType(final String name, final int dataType, final boolean blobColumn, final Integer blobSubType, final int expectedSubType) {
        createPacket(Collections.singletonList(FirebirdSQLInfoPacketType.SUB_TYPE), dataType, null, blobColumn, blobSubType).write((PacketPayload) payload);
        verify(payload).writeInt4LE(expectedSubType);
    }
    
    @Test
    void assertWriteWithUnsupportedRequestedItem() {
        FirebirdReturnColumnPacket packet = createPacket(Collections.singletonList(FirebirdSQLInfoPacketType.SELECT), Types.INTEGER, null, false, null);
        try (MockedConstruction<DatabaseProtocolException> ignored = mockConstruction(DatabaseProtocolException.class)) {
            assertThrows(DatabaseProtocolException.class, () -> packet.write(payload));
        }
    }
    
    private FirebirdReturnColumnPacket createPacket(final Collection<FirebirdSQLInfoPacketType> requestedItems, final int dataType, @Nullable final Integer columnLength, final boolean blobColumn,
                                                    @Nullable final Integer blobSubType) {
        ShardingSphereColumn column = new ShardingSphereColumn("col", dataType, false, false, false, true, false, true);
        ShardingSphereTable table = new ShardingSphereTable("tbl", Collections.singleton(column), Collections.emptyList(), Collections.emptyList());
        return new FirebirdReturnColumnPacket(requestedItems, 1, table, column, "t", "c", "o", columnLength, blobColumn, blobSubType);
    }
    
    private static Stream<Arguments> assertWriteLengthArguments() {
        return Stream.of(
                Arguments.of("length_varying", FirebirdBinaryColumnType.VARYING, 99),
                Arguments.of("length_legacy_varying", FirebirdBinaryColumnType.LEGACY_VARYING, 99),
                Arguments.of("length_text", FirebirdBinaryColumnType.TEXT, 99),
                Arguments.of("length_legacy_text", FirebirdBinaryColumnType.LEGACY_TEXT, 99),
                Arguments.of("length_long", FirebirdBinaryColumnType.LONG, FirebirdBinaryColumnType.LONG.getLength()));
    }
    
    private static Stream<Arguments> assertWriteSubTypeArguments() {
        return Stream.of(
                Arguments.of("blob_with_subtype", Types.INTEGER, true, 7, 7),
                Arguments.of("blob_without_subtype", Types.INTEGER, true, null, FirebirdBinaryColumnType.BLOB.getSubtype()),
                Arguments.of("long_default_subtype", Types.INTEGER, false, null, FirebirdBinaryColumnType.LONG.getSubtype()),
                Arguments.of("varchar_default_subtype", Types.VARCHAR, false, null, FirebirdBinaryColumnType.VARYING.getSubtype()),
                Arguments.of("binary_octets_subtype", Types.BINARY, false, null, ISCConstants.CS_BINARY),
                Arguments.of("varbinary_octets_subtype", Types.VARBINARY, false, null, ISCConstants.CS_BINARY));
    }
}
