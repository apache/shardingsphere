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

package org.apache.shardingsphere.database.connector.oracle.resultset;

import org.apache.shardingsphere.database.connector.core.resultset.DialectResultSetMapper;
import org.apache.shardingsphere.database.connector.core.spi.DatabaseTypedSPILoader;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.Optional;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OracleResultSetMapperTest {
    
    private final DialectResultSetMapper dialectResultSetMapper = DatabaseTypedSPILoader.getService(DialectResultSetMapper.class, TypedSPILoader.getService(DatabaseType.class, "Oracle"));
    
    @Mock
    private ResultSet resultSet;
    
    @Test
    void assertGetSmallintValue() throws SQLException {
        when(resultSet.getInt(1)).thenReturn(0);
        assertThat(dialectResultSetMapper.getSmallintValue(resultSet, 1), is(0));
    }
    
    @Test
    void assertGetDateValue() throws SQLException {
        when(resultSet.getDate(1)).thenReturn(new Date(0L));
        assertThat(dialectResultSetMapper.getDateValue(resultSet, 1), is(new Date(0L)));
    }
    
    @Test
    void assertGetDefaultValueWithOracleTimestampWithTimeZone() throws SQLException {
        Timestamp expected = new Timestamp(System.currentTimeMillis());
        when(resultSet.getTimestamp(1)).thenReturn(expected);
        assertThat(dialectResultSetMapper.getDefaultValue(resultSet, 1, -101), is(expected));
    }
    
    @Test
    void assertGetDefaultValueWithOracleTimestampWithLocalTimeZone() throws SQLException {
        Timestamp expected = new Timestamp(System.currentTimeMillis());
        when(resultSet.getTimestamp(1)).thenReturn(expected);
        assertThat(dialectResultSetMapper.getDefaultValue(resultSet, 1, -102), is(expected));
    }
    
    @Test
    void assertGetDefaultValueWithUnhandledType() throws SQLException {
        Object expected = new Object();
        when(resultSet.getObject(1)).thenReturn(expected);
        assertThat(dialectResultSetMapper.getDefaultValue(resultSet, 1, Types.OTHER), is(expected));
    }
    
    @Test
    void assertGetBinaryCharacterStreamText() {
        assertThat(dialectResultSetMapper.getBinaryCharacterStreamText(new byte[]{(byte) 0xCA, (byte) 0xFE}), is(Optional.of("CAFE")));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("isDriverCharacterStreamRequiredArguments")
    void assertIsDriverCharacterStreamRequired(final String name, final int columnType, final boolean expected) {
        assertThat(dialectResultSetMapper.isDriverCharacterStreamRequired(columnType), is(expected));
    }
    
    private static Stream<Arguments> isDriverCharacterStreamRequiredArguments() {
        return Stream.of(
                Arguments.of("char", Types.CHAR, true),
                Arguments.of("varchar2", Types.VARCHAR, true),
                Arguments.of("nchar", Types.NCHAR, true),
                Arguments.of("nvarchar2", Types.NVARCHAR, true),
                Arguments.of("long", Types.LONGVARCHAR, false));
    }
}
