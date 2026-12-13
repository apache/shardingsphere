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

package org.apache.shardingsphere.proxy.frontend.postgresql.command.query;

import org.apache.shardingsphere.database.protocol.postgresql.constant.PostgreSQLValueFormat;
import org.apache.shardingsphere.database.protocol.postgresql.packet.command.query.PostgreSQLColumnDescription;
import org.apache.shardingsphere.proxy.backend.postgresql.response.header.query.PostgreSQLQueryHeaderBuilder;
import org.apache.shardingsphere.proxy.backend.response.header.query.QueryHeader;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.sql.Types;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

class PostgreSQLColumnDescriptionBuilderTest {
    
    @ParameterizedTest(name = "{1} in {4}")
    @MethodSource("columnTypes")
    void assertBuildWithColumnType(final int jdbcType, final String typeName, final int expectedOID, final int expectedLength, final PostgreSQLValueFormat valueFormat) {
        QueryHeader header = new QueryHeader("", "", "foo_label", "foo_column", jdbcType, typeName, 32, 0, false, false, false, false);
        PostgreSQLColumnDescription actual = PostgreSQLColumnDescriptionBuilder.build(header, 1, valueFormat);
        assertThat(actual.getColumnName(), is("foo_label"));
        assertThat(actual.getColumnIndex(), is(1));
        assertThat(actual.getTypeOID(), is(expectedOID));
        assertThat(actual.getColumnLength(), is(expectedLength));
        assertThat(actual.getTypeModifier(), is(-1));
        assertThat(actual.getDataFormat(), is(valueFormat.getCode()));
    }
    
    private static Stream<Arguments> columnTypes() {
        return Stream.of(
                Arguments.of(Types.BOOLEAN, "bool", 16, 1, PostgreSQLValueFormat.TEXT),
                Arguments.of(Types.CHAR, "char", 18, 1, PostgreSQLValueFormat.TEXT),
                Arguments.of(Types.SMALLINT, "int2", 21, 2, PostgreSQLValueFormat.TEXT),
                Arguments.of(Types.INTEGER, "int4", 23, 4, PostgreSQLValueFormat.TEXT),
                Arguments.of(Types.INTEGER, "int4", 23, 4, PostgreSQLValueFormat.BINARY),
                Arguments.of(Types.REAL, "float4", 700, 4, PostgreSQLValueFormat.TEXT),
                Arguments.of(Types.DATE, "date", 1082, 4, PostgreSQLValueFormat.TEXT),
                Arguments.of(Types.BIGINT, "int8", 20, 8, PostgreSQLValueFormat.TEXT),
                Arguments.of(Types.DOUBLE, "float8", 701, 8, PostgreSQLValueFormat.TEXT),
                Arguments.of(Types.TIME, "time", 1083, 8, PostgreSQLValueFormat.TEXT),
                Arguments.of(Types.TIMESTAMP, "timestamp", 1114, 8, PostgreSQLValueFormat.TEXT),
                Arguments.of(Types.OTHER, "uuid", 2950, 16, PostgreSQLValueFormat.TEXT),
                Arguments.of(Types.VARCHAR, "varchar", 1043, -1, PostgreSQLValueFormat.TEXT),
                Arguments.of(Types.VARCHAR, "varchar", 1043, -1, PostgreSQLValueFormat.BINARY),
                Arguments.of(Types.NUMERIC, "numeric", 1700, -1, PostgreSQLValueFormat.TEXT),
                Arguments.of(Types.ARRAY, "_int4", 1007, -1, PostgreSQLValueFormat.TEXT));
    }
    
    @ParameterizedTest(name = "{0} in {1}")
    @MethodSource("nativeTypes")
    void assertBuildWithNativeType(final int typeOID, final PostgreSQLValueFormat valueFormat, final int expectedOID) {
        QueryHeader header = new QueryHeader("", "", "foo_label", "foo_column", Types.STRUCT, "record", 32, 0, false, false, false, false);
        header.getProtocolAttributes().put(PostgreSQLQueryHeaderBuilder.TYPE_OID, typeOID);
        PostgreSQLColumnDescription actual = PostgreSQLColumnDescriptionBuilder.build(header, 1, valueFormat);
        assertThat(actual.getTypeOID(), is(expectedOID));
        assertThat(actual.getColumnLength(), is(-1));
        assertThat(actual.getTypeModifier(), is(-1));
        assertThat(actual.getDataFormat(), is(valueFormat.getCode()));
    }
    
    private static Stream<Arguments> nativeTypes() {
        return Stream.of(
                Arguments.of(2249, PostgreSQLValueFormat.TEXT, 2249),
                Arguments.of(16384, PostgreSQLValueFormat.TEXT, 16384),
                Arguments.of(2249, PostgreSQLValueFormat.BINARY, 1043));
    }
}
