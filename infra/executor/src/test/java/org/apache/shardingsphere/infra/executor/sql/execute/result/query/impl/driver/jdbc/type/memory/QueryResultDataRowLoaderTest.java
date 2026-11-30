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

package org.apache.shardingsphere.infra.executor.sql.execute.result.query.impl.driver.jdbc.type.memory;

import org.apache.shardingsphere.database.connector.core.resultset.ResultSetMapper;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.impl.driver.jdbc.type.util.TimestampWithOriginalLocalDateTime;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.type.memory.row.MemoryQueryResultDataRow;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedConstruction;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collection;
import java.util.Iterator;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class QueryResultDataRowLoaderTest {
    
    private final DatabaseType databaseType = mock(DatabaseType.class);
    
    private final ResultSet resultSet = mock(ResultSet.class);
    
    @Test
    void assertLoadEmptyResult() throws SQLException {
        try (MockedConstruction<ResultSetMapper> mocked = mockConstruction(ResultSetMapper.class)) {
            Collection<MemoryQueryResultDataRow> actual = new QueryResultDataRowLoader(databaseType).load(2, resultSet);
            assertTrue(actual.isEmpty());
            assertTrue(mocked.constructed().isEmpty());
        }
    }
    
    @Test
    void assertLoadRows() throws SQLException {
        when(resultSet.next()).thenReturn(true, true, false);
        when(resultSet.wasNull()).thenReturn(false, true, false, false);
        try (MockedConstruction<ResultSetMapper> mocked = mockConstruction(ResultSetMapper.class, (mock, context) -> {
            when(mock.load(resultSet, 1)).thenReturn("foo_first", "foo_second");
            when(mock.load(resultSet, 2)).thenReturn(0, "foo_value");
        })) {
            Collection<MemoryQueryResultDataRow> actual = new QueryResultDataRowLoader(databaseType).load(2, resultSet);
            assertThat(actual.size(), is(2));
            Iterator<MemoryQueryResultDataRow> actualRows = actual.iterator();
            assertThat(actualRows.next().getValue(), is(Arrays.asList("foo_first", null)));
            assertThat(actualRows.next().getValue(), is(Arrays.asList("foo_second", "foo_value")));
            assertThat(mocked.constructed().size(), is(1));
            verify(resultSet, never()).getMetaData();
        }
    }
    
    @ParameterizedTest(name = "{0} with {1} nanos")
    @CsvSource({"TIMESTAMP, 0, 12", "TIMESTAMP, 123456000, 20", "timestamp, 1000, 12"})
    void assertLoadWithTimestampPreservation(final String columnTypeName, final int nanos, final int hour) throws SQLException {
        when(resultSet.next()).thenReturn(true, false);
        ResultSetMetaData metaData = mock(ResultSetMetaData.class);
        when(resultSet.getMetaData()).thenReturn(metaData);
        when(metaData.getColumnTypeName(1)).thenReturn(columnTypeName);
        Timestamp timestamp = Timestamp.from(Instant.parse("2024-01-15T12:34:56Z"));
        timestamp.setNanos(nanos);
        LocalDateTime expected = LocalDateTime.of(2024, 1, 15, hour, 34, 56, nanos);
        when(resultSet.getObject(1, LocalDateTime.class)).thenReturn(expected);
        try (MockedConstruction<ResultSetMapper> ignored = mockConstruction(ResultSetMapper.class, (mock, context) -> when(mock.load(resultSet, 1)).thenReturn(timestamp))) {
            Collection<MemoryQueryResultDataRow> actualRows = new QueryResultDataRowLoader(databaseType, true).load(1, resultSet);
            TimestampWithOriginalLocalDateTime actual = (TimestampWithOriginalLocalDateTime) actualRows.iterator().next().getValue().get(0);
            assertThat(actual.toInstant(), is(timestamp.toInstant()));
            assertThat(actual.getOriginalLocalDateTime(), is(expected));
        }
    }
    
    @Test
    void assertLoadNullWithTimestampPreservation() throws SQLException {
        when(resultSet.next()).thenReturn(true, false);
        when(resultSet.wasNull()).thenReturn(true);
        ResultSetMetaData metaData = mock(ResultSetMetaData.class);
        when(resultSet.getMetaData()).thenReturn(metaData);
        when(metaData.getColumnTypeName(1)).thenReturn("TIMESTAMP");
        try (MockedConstruction<ResultSetMapper> ignored = mockConstruction(ResultSetMapper.class)) {
            Collection<MemoryQueryResultDataRow> actual = new QueryResultDataRowLoader(databaseType, true).load(1, resultSet);
            assertNull(actual.iterator().next().getValue().get(0));
            verify(resultSet, never()).getObject(1, LocalDateTime.class);
        }
    }
    
    @Test
    void assertLoadWithoutTimestampPreservation() throws SQLException {
        when(resultSet.next()).thenReturn(true, false);
        Timestamp expected = Timestamp.from(Instant.parse("2024-01-15T12:34:56.123456Z"));
        try (MockedConstruction<ResultSetMapper> ignored = mockConstruction(ResultSetMapper.class, (mock, context) -> when(mock.load(resultSet, 1)).thenReturn(expected))) {
            Collection<MemoryQueryResultDataRow> actual = new QueryResultDataRowLoader(databaseType).load(1, resultSet);
            assertThat(actual.iterator().next().getValue().get(0), sameInstance(expected));
            verify(resultSet, never()).getObject(1, LocalDateTime.class);
        }
    }
    
    @Test
    void assertLoadWithDatetimePreservation() throws SQLException {
        when(resultSet.next()).thenReturn(true, true, false);
        ResultSetMetaData metaData = mock(ResultSetMetaData.class);
        when(resultSet.getMetaData()).thenReturn(metaData);
        when(metaData.getColumnTypeName(1)).thenReturn("DATETIME");
        Timestamp expected = Timestamp.valueOf("2024-01-15 12:34:56.123456");
        try (MockedConstruction<ResultSetMapper> ignored = mockConstruction(ResultSetMapper.class, (mock, context) -> when(mock.load(resultSet, 1)).thenReturn(expected))) {
            Collection<MemoryQueryResultDataRow> actual = new QueryResultDataRowLoader(databaseType, true).load(1, resultSet);
            assertThat(actual.size(), is(2));
            Iterator<MemoryQueryResultDataRow> actualRows = actual.iterator();
            assertThat(actualRows.next().getValue().get(0), sameInstance(expected));
            assertThat(actualRows.next().getValue().get(0), sameInstance(expected));
            verify(resultSet).getMetaData();
            verify(resultSet, never()).getObject(1, LocalDateTime.class);
        }
    }
    
    @Test
    void assertLoadWithDatePreservation() throws SQLException {
        when(resultSet.next()).thenReturn(true, false);
        ResultSetMetaData metaData = mock(ResultSetMetaData.class);
        when(resultSet.getMetaData()).thenReturn(metaData);
        when(metaData.getColumnTypeName(1)).thenReturn("DATE");
        Date expected = Date.valueOf("2024-01-15");
        try (MockedConstruction<ResultSetMapper> ignored = mockConstruction(ResultSetMapper.class, (mock, context) -> when(mock.load(resultSet, 1)).thenReturn(expected))) {
            Collection<MemoryQueryResultDataRow> actual = new QueryResultDataRowLoader(databaseType, true).load(1, resultSet);
            assertThat(actual.iterator().next().getValue().get(0), sameInstance(expected));
            verify(resultSet, never()).getObject(1, LocalDateTime.class);
        }
    }
    
    @Test
    void assertLoadWithMixedTemporalColumns() throws SQLException {
        when(resultSet.next()).thenReturn(true, false);
        ResultSetMetaData metaData = mock(ResultSetMetaData.class);
        when(resultSet.getMetaData()).thenReturn(metaData);
        when(metaData.getColumnTypeName(1)).thenReturn("DATETIME");
        when(metaData.getColumnTypeName(2)).thenReturn("TIMESTAMP");
        Timestamp datetime = Timestamp.valueOf("2024-01-15 12:34:56.123456");
        Timestamp timestamp = Timestamp.from(Instant.parse("2024-01-15T12:34:56.123456Z"));
        LocalDateTime expected = LocalDateTime.of(2024, 1, 15, 20, 34, 56, 123456000);
        when(resultSet.getObject(2, LocalDateTime.class)).thenReturn(expected);
        try (MockedConstruction<ResultSetMapper> ignored = mockConstruction(ResultSetMapper.class, (mock, context) -> {
            when(mock.load(resultSet, 1)).thenReturn(datetime);
            when(mock.load(resultSet, 2)).thenReturn(timestamp);
        })) {
            Collection<MemoryQueryResultDataRow> actual = new QueryResultDataRowLoader(databaseType, true).load(2, resultSet);
            MemoryQueryResultDataRow actualRow = actual.iterator().next();
            assertThat(actualRow.getValue().get(0), sameInstance(datetime));
            TimestampWithOriginalLocalDateTime actualTimestamp = (TimestampWithOriginalLocalDateTime) actualRow.getValue().get(1);
            assertThat(actualTimestamp.toInstant(), is(timestamp.toInstant()));
            assertThat(actualTimestamp.getOriginalLocalDateTime(), is(expected));
            verify(resultSet).getMetaData();
            verify(resultSet, never()).getObject(1, LocalDateTime.class);
        }
    }
}
