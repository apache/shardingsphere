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

package org.apache.shardingsphere.database.connector.mysql.resultset;

import org.apache.shardingsphere.database.connector.core.resultset.DialectResultSetMapper;
import org.apache.shardingsphere.database.connector.core.resultset.ResultSetTimeValueReader;
import org.apache.shardingsphere.database.connector.core.spi.DatabaseTypedSPILoader;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MySQLResultSetMapperTest {
    
    private final DialectResultSetMapper dialectResultSetMapper = DatabaseTypedSPILoader.getService(DialectResultSetMapper.class, TypedSPILoader.getService(DatabaseType.class, "MySQL"));
    
    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ResultSet resultSet;
    
    @Test
    void assertGetSmallintValue() throws SQLException {
        when(resultSet.getInt(1)).thenReturn(0);
        assertThat(dialectResultSetMapper.getSmallintValue(resultSet, 1), is(0));
    }
    
    @Test
    void assertGetDateValueWithYearDataTypeAndNotNullValue() throws SQLException {
        when(resultSet.getMetaData().getColumnTypeName(1)).thenReturn("YEAR");
        Object expectedObject = new Object();
        when(resultSet.getObject(1)).thenReturn(expectedObject);
        assertThat(dialectResultSetMapper.getDateValue(resultSet, 1), is(expectedObject));
    }
    
    @Test
    void assertGetDateValueWithYearDataTypeAndNullValue() throws SQLException {
        when(resultSet.getMetaData().getColumnTypeName(1)).thenReturn("YEAR");
        when(resultSet.wasNull()).thenReturn(true);
        assertNull(dialectResultSetMapper.getDateValue(resultSet, 1));
    }
    
    @Test
    void assertGetDateValueWithNotYearDataType() throws SQLException {
        when(resultSet.getMetaData().getColumnTypeName(1)).thenReturn("DATE");
        when(resultSet.getDate(1)).thenReturn(new Date(0L));
        assertThat(dialectResultSetMapper.getDateValue(resultSet, 1), is(new Date(0L)));
    }
    
    @Test
    void assertCreateTimeValueReader() {
        ResultSetTimeValueReader actualFirstReader = dialectResultSetMapper.createTimeValueReader().get();
        assertThat(actualFirstReader, not(sameInstance(dialectResultSetMapper.createTimeValueReader().get())));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("isDriverCharacterStreamRequiredArguments")
    void assertIsDriverCharacterStreamRequired(final String name, final int columnType, final boolean expected) {
        assertThat(dialectResultSetMapper.isDriverCharacterStreamRequired(columnType), is(expected));
    }
    
    private static Stream<Arguments> isDriverCharacterStreamRequiredArguments() {
        return Stream.of(
                Arguments.of("char", Types.CHAR, true),
                Arguments.of("varchar", Types.VARCHAR, true),
                Arguments.of("text", Types.LONGVARCHAR, true),
                Arguments.of("varbinary", Types.VARBINARY, false));
    }
}
