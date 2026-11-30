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

package org.apache.shardingsphere.proxy.backend.mysql.connector.jdbc.resultset;

import org.apache.shardingsphere.database.connector.core.spi.DatabaseTypedSPILoader;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.QueryResultValueConverter;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.executor.callback.DialectQueryResultValueConverterFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDateTime;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MySQLQueryResultValueConverterFactoryTest {
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "MySQL");
    
    private final DialectQueryResultValueConverterFactory factory = DatabaseTypedSPILoader.getService(DialectQueryResultValueConverterFactory.class, databaseType);
    
    @ParameterizedTest(name = "with native type {0}")
    @ValueSource(strings = {"TIMESTAMP", "timestamp", "Timestamp"})
    void assertCreateWithTimestamp(final String typeName) throws SQLException {
        ResultSet resultSet = mockResultSet(Types.TIMESTAMP);
        when(resultSet.getMetaData().getColumnTypeName(1)).thenReturn(typeName);
        Timestamp timestamp = Timestamp.from(Instant.parse("2024-01-15T12:34:56.123456Z"));
        LocalDateTime expected = LocalDateTime.of(2024, 1, 15, 20, 34, 56, 123456000);
        when(resultSet.getObject(1, LocalDateTime.class)).thenReturn(expected);
        QueryResultValueConverter converter = factory.create(resultSet, databaseType);
        Object actual = converter.convert(1, timestamp);
        assertThat(actual, isA(MySQLTimestampWithOriginalLocalDateTime.class));
        assertThat(((Timestamp) actual).toInstant(), is(timestamp.toInstant()));
        assertThat(((MySQLTimestampWithOriginalLocalDateTime) actual).getOriginalLocalDateTime(), is(expected));
    }
    
    private ResultSet mockResultSet(final int... columnTypes) throws SQLException {
        ResultSet result = mock(ResultSet.class, RETURNS_DEEP_STUBS);
        when(result.getMetaData().getColumnCount()).thenReturn(columnTypes.length);
        for (int i = 0; i < columnTypes.length; i++) {
            when(result.getMetaData().getColumnType(i + 1)).thenReturn(columnTypes[i]);
        }
        return result;
    }
    
    @Test
    void assertCreateWithDatetime() throws SQLException {
        ResultSet resultSet = mockResultSet(Types.TIMESTAMP);
        when(resultSet.getMetaData().getColumnTypeName(1)).thenReturn("DATETIME");
        LocalDateTime value = LocalDateTime.of(2024, 1, 15, 12, 34, 56);
        QueryResultValueConverter converter = factory.create(resultSet, databaseType);
        assertThat(converter.convert(1, value), sameInstance(value));
        verify(resultSet, never()).getObject(1, LocalDateTime.class);
    }
    
    @ParameterizedTest(name = "with JDBC type {0}")
    @ValueSource(ints = {Types.INTEGER, Types.VARCHAR, Types.DATE})
    void assertCreateWithOtherColumnType(final int columnType) throws SQLException {
        ResultSet resultSet = mockResultSet(columnType);
        Object value = new Object();
        QueryResultValueConverter converter = factory.create(resultSet, databaseType);
        assertThat(converter.convert(1, value), sameInstance(value));
        verify(resultSet.getMetaData(), never()).getColumnTypeName(1);
        verify(resultSet, never()).getObject(1, LocalDateTime.class);
    }
    
    @Test
    void assertCreateWithNull() throws SQLException {
        ResultSet resultSet = mockResultSet(Types.TIMESTAMP);
        when(resultSet.getMetaData().getColumnTypeName(1)).thenReturn("TIMESTAMP");
        QueryResultValueConverter converter = factory.create(resultSet, databaseType);
        assertNull(converter.convert(1, null));
        verify(resultSet, never()).getObject(1, LocalDateTime.class);
    }
    
    @Test
    void assertCreateWithOtherStorageType() throws SQLException {
        ResultSet resultSet = mock(ResultSet.class);
        DatabaseType storageType = mock(DatabaseType.class);
        when(storageType.getType()).thenReturn("PostgreSQL");
        assertThat(factory.create(resultSet, storageType), sameInstance(QueryResultValueConverter.IDENTITY));
        verifyNoInteractions(resultSet);
    }
    
    @Test
    void assertCreateWithMultipleColumns() throws SQLException {
        ResultSet resultSet = mockResultSet(Types.TIMESTAMP, Types.TIMESTAMP, Types.TIMESTAMP);
        when(resultSet.getMetaData().getColumnTypeName(1)).thenReturn("TIMESTAMP");
        when(resultSet.getMetaData().getColumnTypeName(2)).thenReturn("DATETIME");
        when(resultSet.getMetaData().getColumnTypeName(3)).thenReturn("TIMESTAMP");
        LocalDateTime expectedFirst = LocalDateTime.of(2024, 1, 15, 12, 34, 56);
        LocalDateTime expectedLast = LocalDateTime.of(2024, 1, 15, 20, 34, 56);
        when(resultSet.getObject(1, LocalDateTime.class)).thenReturn(expectedFirst);
        when(resultSet.getObject(3, LocalDateTime.class)).thenReturn(expectedLast);
        Timestamp timestamp = Timestamp.from(Instant.parse("2024-01-15T12:34:56Z"));
        QueryResultValueConverter converter = factory.create(resultSet, databaseType);
        Object actualFirst = converter.convert(1, timestamp);
        Object actualMiddle = converter.convert(2, expectedFirst);
        Object actualLast = converter.convert(3, timestamp);
        assertThat(((MySQLTimestampWithOriginalLocalDateTime) actualFirst).getOriginalLocalDateTime(), is(expectedFirst));
        assertThat(actualMiddle, sameInstance(expectedFirst));
        assertThat(((MySQLTimestampWithOriginalLocalDateTime) actualLast).getOriginalLocalDateTime(), is(expectedLast));
        verify(resultSet.getMetaData()).getColumnCount();
        verify(resultSet, never()).next();
        verify(resultSet, never()).close();
    }
    
    @Test
    void assertCreateWithMultipleRows() throws SQLException {
        ResultSet resultSet = mockResultSet(Types.TIMESTAMP);
        when(resultSet.getMetaData().getColumnTypeName(1)).thenReturn("TIMESTAMP");
        LocalDateTime expectedFirst = LocalDateTime.of(2024, 1, 15, 12, 34, 56);
        LocalDateTime expectedSecond = LocalDateTime.of(2024, 1, 16, 20, 34, 56);
        when(resultSet.getObject(1, LocalDateTime.class)).thenReturn(expectedFirst, expectedSecond);
        QueryResultValueConverter converter = factory.create(resultSet, databaseType);
        Timestamp timestamp = Timestamp.from(Instant.parse("2024-01-15T12:34:56Z"));
        Object actualFirst = converter.convert(1, timestamp);
        Object actualSecond = converter.convert(1, Timestamp.from(Instant.parse("2024-01-16T20:34:56Z")));
        assertThat(((MySQLTimestampWithOriginalLocalDateTime) actualFirst).getOriginalLocalDateTime(), is(expectedFirst));
        assertThat(((MySQLTimestampWithOriginalLocalDateTime) actualSecond).getOriginalLocalDateTime(), is(expectedSecond));
        verify(resultSet.getMetaData()).getColumnCount();
    }
    
    @Test
    void assertCreateWithIndependentResultSets() throws SQLException {
        ResultSet firstResultSet = mockResultSet(Types.TIMESTAMP);
        when(firstResultSet.getMetaData().getColumnTypeName(1)).thenReturn("TIMESTAMP");
        ResultSet secondResultSet = mockResultSet(Types.TIMESTAMP);
        when(secondResultSet.getMetaData().getColumnTypeName(1)).thenReturn("DATETIME");
        LocalDateTime expected = LocalDateTime.of(2024, 1, 15, 20, 34, 56);
        when(firstResultSet.getObject(1, LocalDateTime.class)).thenReturn(expected);
        QueryResultValueConverter firstConverter = factory.create(firstResultSet, databaseType);
        QueryResultValueConverter secondConverter = factory.create(secondResultSet, databaseType);
        Timestamp timestamp = Timestamp.from(Instant.parse("2024-01-15T12:34:56Z"));
        Object actualFirst = firstConverter.convert(1, timestamp);
        Object actualSecond = secondConverter.convert(1, timestamp);
        assertThat(((MySQLTimestampWithOriginalLocalDateTime) actualFirst).getOriginalLocalDateTime(), is(expected));
        assertThat(actualSecond, sameInstance(timestamp));
    }
    
    @Test
    void assertCreateWithMetadataFailure() throws SQLException {
        ResultSet resultSet = mock(ResultSet.class);
        SQLException expected = new SQLException("foo_metadata");
        when(resultSet.getMetaData()).thenThrow(expected);
        assertThat(assertThrows(SQLException.class, () -> factory.create(resultSet, databaseType)), sameInstance(expected));
    }
    
    @Test
    void assertCreateWithTimestampReadFailure() throws SQLException {
        ResultSet resultSet = mockResultSet(Types.TIMESTAMP);
        when(resultSet.getMetaData().getColumnTypeName(1)).thenReturn("TIMESTAMP");
        SQLException expected = new SQLException("foo_timestamp");
        when(resultSet.getObject(1, LocalDateTime.class)).thenThrow(expected);
        QueryResultValueConverter converter = factory.create(resultSet, databaseType);
        Timestamp timestamp = Timestamp.from(Instant.parse("2024-01-15T12:34:56Z"));
        assertThat(assertThrows(SQLException.class, () -> converter.convert(1, timestamp)), sameInstance(expected));
    }
}
