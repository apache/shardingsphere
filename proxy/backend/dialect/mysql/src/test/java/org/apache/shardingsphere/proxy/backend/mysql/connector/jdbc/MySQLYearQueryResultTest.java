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

package org.apache.shardingsphere.proxy.backend.mysql.connector.jdbc;

import org.apache.shardingsphere.database.connector.core.resultset.DialectResultSetMapper;
import org.apache.shardingsphere.database.connector.core.resultset.ResultSetMapper;
import org.apache.shardingsphere.database.connector.core.resultset.ResultSetTimeValueReader;
import org.apache.shardingsphere.database.connector.core.spi.DatabaseTypedSPILoader;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.ConnectionMode;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.test.infra.framework.extension.mock.AutoMockExtension;
import org.apache.shardingsphere.test.infra.framework.extension.mock.StaticMockSettings;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.MockedConstruction;

import java.io.InputStream;
import java.io.Reader;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Types;
import java.util.BitSet;
import java.util.Calendar;
import java.util.Optional;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(AutoMockExtension.class)
@StaticMockSettings(DatabaseTypedSPILoader.class)
class MySQLYearQueryResultTest {
    
    private final DatabaseType storageType = TypedSPILoader.getService(DatabaseType.class, "MySQL");
    
    private ResultSet resultSet;
    
    private ResultSetMetaData metaData;
    
    private final BitSet yearColumnIndexes = new BitSet();
    
    @BeforeEach
    void setUp() throws SQLException {
        resultSet = mock(ResultSet.class);
        metaData = mock(ResultSetMetaData.class);
        when(resultSet.getMetaData()).thenReturn(metaData);
        yearColumnIndexes.set(1);
    }
    
    @ParameterizedTest(name = "YEAR: {0}")
    @ValueSource(ints = {0, 1901, 2000, 2023, 2155})
    void assertGetValueWithYearInteger(final int expected) throws SQLException {
        when(DatabaseTypedSPILoader.findService(DialectResultSetMapper.class, storageType)).thenReturn(Optional.empty());
        when(resultSet.getInt(1)).thenReturn(expected);
        MySQLYearQueryResult actual = new MySQLYearQueryResult(resultSet, ConnectionMode.MEMORY_STRICTLY, storageType, yearColumnIndexes);
        assertThat(actual.getValue(1, Object.class), is(expected));
        verify(resultSet, never()).getObject(1);
    }
    
    @Test
    void assertGetValueWithNullYear() throws SQLException {
        when(DatabaseTypedSPILoader.findService(DialectResultSetMapper.class, storageType)).thenReturn(Optional.empty());
        when(resultSet.wasNull()).thenReturn(true);
        MySQLYearQueryResult actual = new MySQLYearQueryResult(resultSet, ConnectionMode.MEMORY_STRICTLY, storageType, yearColumnIndexes);
        assertNull(actual.getValue(1, Object.class));
        assertTrue(actual.wasNull());
        InOrder inOrder = inOrder(resultSet);
        inOrder.verify(resultSet).getInt(1);
        inOrder.verify(resultSet, times(2)).wasNull();
    }
    
    @Test
    void assertGetValueWithUnselectedDate() throws SQLException {
        when(DatabaseTypedSPILoader.findService(DialectResultSetMapper.class, storageType)).thenReturn(Optional.empty());
        Date expected = Date.valueOf("2000-01-01");
        when(resultSet.getObject(2)).thenReturn(expected);
        MySQLYearQueryResult actual = new MySQLYearQueryResult(resultSet, ConnectionMode.MEMORY_STRICTLY, storageType, yearColumnIndexes);
        assertThat(actual.getValue(2, Object.class), sameInstance(expected));
    }
    
    @Test
    void assertGetValueWithYearDate() throws SQLException {
        when(DatabaseTypedSPILoader.findService(DialectResultSetMapper.class, storageType)).thenReturn(Optional.empty());
        Date expected = Date.valueOf("2000-01-01");
        Calendar calendar = Calendar.getInstance();
        when(resultSet.getDate(1)).thenReturn(expected);
        when(resultSet.getDate(1, calendar)).thenReturn(expected);
        MySQLYearQueryResult actual = new MySQLYearQueryResult(resultSet, ConnectionMode.MEMORY_STRICTLY, storageType, yearColumnIndexes);
        assertThat(actual.getValue(1, Date.class), sameInstance(expected));
        assertThat(actual.getCalendarValue(1, Date.class, calendar), sameInstance(expected));
    }
    
    @Test
    void assertGetValueWithYearShort() throws SQLException {
        when(DatabaseTypedSPILoader.findService(DialectResultSetMapper.class, storageType)).thenReturn(Optional.empty());
        when(resultSet.getShort(1)).thenReturn((short) 2000);
        MySQLYearQueryResult actual = new MySQLYearQueryResult(resultSet, ConnectionMode.MEMORY_STRICTLY, storageType, yearColumnIndexes);
        assertThat(actual.getValue(1, short.class), is((short) 2000));
    }
    
    @Test
    void assertGetValueWithAssignableType() throws SQLException {
        when(DatabaseTypedSPILoader.findService(DialectResultSetMapper.class, storageType)).thenReturn(Optional.empty());
        Date expected = Date.valueOf("2000-01-01");
        when(resultSet.getObject(1)).thenReturn(expected);
        MySQLYearQueryResult actual = new MySQLYearQueryResult(resultSet, ConnectionMode.MEMORY_STRICTLY, storageType, yearColumnIndexes);
        assertThat(actual.getValue(1, Comparable.class), sameInstance(expected));
    }
    
    @Test
    void assertGetValueWithTimeColumn() throws SQLException {
        DialectResultSetMapper mapper = mock(DialectResultSetMapper.class);
        ResultSetTimeValueReader timeValueReader = mock(ResultSetTimeValueReader.class);
        when(DatabaseTypedSPILoader.findService(DialectResultSetMapper.class, storageType)).thenReturn(Optional.of(mapper));
        when(mapper.createTimeValueReader()).thenReturn(Optional.of(timeValueReader));
        when(metaData.getColumnType(2)).thenReturn(Types.TIME);
        Object expected = new Object();
        when(timeValueReader.read(resultSet, 2)).thenReturn(expected);
        MySQLYearQueryResult actual = new MySQLYearQueryResult(resultSet, ConnectionMode.MEMORY_STRICTLY, storageType, yearColumnIndexes);
        assertThat(actual.getValue(2, Object.class), sameInstance(expected));
    }
    
    @Test
    void assertMemoryYearRows() throws SQLException {
        when(DatabaseTypedSPILoader.findService(DialectResultSetMapper.class, storageType)).thenReturn(Optional.empty());
        when(metaData.getColumnCount()).thenReturn(4);
        yearColumnIndexes.set(1, 5);
        when(resultSet.next()).thenReturn(true, false);
        when(resultSet.getInt(1)).thenReturn(0);
        when(resultSet.getInt(2)).thenReturn(0);
        when(resultSet.getInt(3)).thenReturn(2000);
        when(resultSet.getInt(4)).thenReturn(0);
        when(resultSet.wasNull()).thenReturn(true, false, false, true);
        MySQLYearQueryResult actual = new MySQLYearQueryResult(resultSet, ConnectionMode.CONNECTION_STRICTLY, storageType, yearColumnIndexes);
        assertTrue(actual.next());
        assertNull(actual.getValue(1, Object.class));
        assertTrue(actual.wasNull());
        assertThat(actual.getValue(2, Object.class), is(0));
        assertFalse(actual.wasNull());
        assertThat(actual.getValue(3, Object.class), is(2000));
        assertNull(actual.getValue(4, Object.class));
        assertTrue(actual.wasNull());
        assertFalse(actual.next());
        InOrder inOrder = inOrder(resultSet);
        for (int columnIndex = 1; columnIndex <= 4; columnIndex++) {
            inOrder.verify(resultSet).getInt(columnIndex);
            inOrder.verify(resultSet).wasNull();
        }
    }
    
    @Test
    void assertMemoryRowsWithMappedColumns() throws SQLException {
        when(metaData.getColumnCount()).thenReturn(3);
        when(resultSet.next()).thenReturn(true, true, false);
        when(resultSet.getInt(1)).thenReturn(0, 2000);
        when(resultSet.wasNull()).thenReturn(false, true, false, false, false, false);
        Date expectedDate = Date.valueOf("2000-01-01");
        Object expectedTime = new Object();
        try (MockedConstruction<ResultSetMapper> mocked = mockConstruction(ResultSetMapper.class, (mock, context) -> {
            when(mock.load(resultSet, 2)).thenReturn(expectedDate);
            when(mock.load(resultSet, 3)).thenReturn(expectedTime);
        })) {
            MySQLYearQueryResult actual = new MySQLYearQueryResult(resultSet, ConnectionMode.CONNECTION_STRICTLY, storageType, yearColumnIndexes);
            assertTrue(actual.next());
            assertThat(actual.getValue(1, Object.class), is(0));
            assertNull(actual.getValue(2, Object.class));
            assertThat(actual.getValue(3, Object.class), sameInstance(expectedTime));
            assertTrue(actual.next());
            assertThat(actual.getValue(1, Object.class), is(2000));
            assertThat(actual.getValue(2, Object.class), sameInstance(expectedDate));
            assertThat(actual.getValue(3, Object.class), sameInstance(expectedTime));
            assertFalse(actual.next());
            assertThat(mocked.constructed().size(), is(1));
            verify(mocked.constructed().get(0), never()).load(resultSet, 1);
        }
    }
    
    @Test
    void assertMemoryLifecycleWithoutRows() throws Exception {
        when(metaData.getColumnCount()).thenReturn(1);
        try (MockedConstruction<ResultSetMapper> mocked = mockConstruction(ResultSetMapper.class)) {
            MySQLYearQueryResult actual = new MySQLYearQueryResult(resultSet, ConnectionMode.CONNECTION_STRICTLY, storageType, yearColumnIndexes);
            assertFalse(actual.next());
            assertThat(actual.getJDBCResultSet().get(), sameInstance(resultSet));
            assertThat(actual.getMetaData().getResultSetMetaData(), sameInstance(metaData));
            actual.close();
            assertTrue(mocked.constructed().isEmpty());
            verify(resultSet, never()).close();
        }
    }
    
    @Test
    void assertStreamLifecycle() throws Exception {
        when(DatabaseTypedSPILoader.findService(DialectResultSetMapper.class, storageType)).thenReturn(Optional.empty());
        when(resultSet.next()).thenReturn(true, false);
        when(metaData.getColumnType(1)).thenReturn(Types.DATE);
        InputStream expectedInputStream = mock(InputStream.class);
        Reader expectedReader = mock(Reader.class);
        when(resultSet.getBinaryStream(1)).thenReturn(expectedInputStream);
        when(resultSet.getCharacterStream(1)).thenReturn(expectedReader);
        MySQLYearQueryResult actual = new MySQLYearQueryResult(resultSet, ConnectionMode.MEMORY_STRICTLY, storageType, yearColumnIndexes);
        assertTrue(actual.next());
        assertThat(actual.getInputStream(1, "Binary"), sameInstance(expectedInputStream));
        assertThat(actual.getCharacterStream(1), sameInstance(expectedReader));
        assertThat(actual.getMetaData().getColumnType(1), is(Types.DATE));
        assertThat(actual.getMetaData().getResultSetMetaData(), sameInstance(metaData));
        assertThat(actual.getJDBCResultSet().get(), sameInstance(resultSet));
        assertFalse(actual.next());
        actual.close();
        verify(resultSet).close();
    }
}
