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

import com.google.common.io.ByteStreams;
import com.google.common.io.CharStreams;
import org.apache.shardingsphere.database.connector.core.resultset.DialectResultSetMapper;
import org.apache.shardingsphere.database.connector.core.spi.DatabaseTypedSPILoader;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.test.infra.framework.extension.mock.AutoMockExtension;
import org.apache.shardingsphere.test.infra.framework.extension.mock.StaticMockSettings;
import org.hamcrest.core.Is;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Array;
import java.sql.Blob;
import java.sql.Clob;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.SQLXML;
import java.sql.Time;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.Calendar;
import java.util.Optional;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(AutoMockExtension.class)
@StaticMockSettings(DatabaseTypedSPILoader.class)
class JDBCMemoryQueryResultTest {
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "FIXTURE");
    
    @BeforeEach
    void setUp() {
        when(DatabaseTypedSPILoader.findService(DialectResultSetMapper.class, databaseType)).thenReturn(Optional.empty());
    }
    
    @Test
    void assertConstructorWithSqlException() throws SQLException {
        ResultSet resultSet = mock(ResultSet.class, RETURNS_DEEP_STUBS);
        when(resultSet.next()).thenThrow(new SQLException(""));
        assertThrows(SQLException.class, () -> new JDBCMemoryQueryResult(resultSet, databaseType));
    }
    
    @Test
    void assertNext() throws SQLException {
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(mockResultSet(), databaseType);
        assertTrue(queryResult.next());
        assertFalse(queryResult.next());
    }
    
    @Test
    void assertGetValueByNull() throws SQLException {
        ResultSet resultSet = mock(ResultSet.class);
        when(resultSet.next()).thenReturn(true, false);
        when(resultSet.wasNull()).thenReturn(true);
        ResultSetMetaData resultSetMetaData = mock(ResultSetMetaData.class);
        when(resultSetMetaData.getColumnCount()).thenReturn(1);
        when(resultSet.getMetaData()).thenReturn(resultSetMetaData);
        JDBCMemoryQueryResult actual = new JDBCMemoryQueryResult(resultSet, databaseType);
        assertTrue(actual.next());
        assertNull(actual.getValue(1, boolean.class));
        assertFalse(actual.next());
    }
    
    @Test
    void assertGetValueByBoolean() throws SQLException {
        ResultSet resultSet = getMockedResultSet(Types.BOOLEAN);
        when(resultSet.getBoolean(1)).thenReturn(true);
        JDBCMemoryQueryResult actual = new JDBCMemoryQueryResult(resultSet, databaseType);
        assertTrue(actual.next());
        assertTrue((boolean) actual.getValue(1, boolean.class));
        assertFalse(actual.next());
    }
    
    @Test
    void assertGetValueByTinyInt() throws SQLException {
        ResultSet resultSet = getMockedResultSet(Types.TINYINT);
        when(resultSet.getInt(1)).thenReturn(1);
        JDBCMemoryQueryResult actual = new JDBCMemoryQueryResult(resultSet, databaseType);
        assertTrue(actual.next());
        assertThat(actual.getValue(1, int.class), is(1));
        assertFalse(actual.next());
    }
    
    @Test
    void assertGetValueBySmallInt() throws SQLException {
        ResultSet resultSet = getMockedResultSet(Types.SMALLINT);
        when(resultSet.getInt(1)).thenReturn(1);
        JDBCMemoryQueryResult actual = new JDBCMemoryQueryResult(resultSet, databaseType);
        assertTrue(actual.next());
        assertThat(actual.getValue(1, int.class), is(1));
        assertFalse(actual.next());
    }
    
    @Test
    void assertGetValueBySignedInteger() throws SQLException {
        ResultSet resultSet = getMockedResultSet(Types.INTEGER);
        when(resultSet.getInt(1)).thenReturn(1);
        when(resultSet.getMetaData().isSigned(1)).thenReturn(true);
        JDBCMemoryQueryResult actual = new JDBCMemoryQueryResult(resultSet, databaseType);
        assertTrue(actual.next());
        assertThat(actual.getValue(1, int.class), is(1));
        assertFalse(actual.next());
    }
    
    @Test
    void assertGetValueByUnsignedInteger() throws SQLException {
        ResultSet resultSet = getMockedResultSet(Types.INTEGER);
        when(resultSet.getLong(1)).thenReturn(1L);
        when(resultSet.getMetaData().isSigned(1)).thenReturn(false);
        JDBCMemoryQueryResult actual = new JDBCMemoryQueryResult(resultSet, databaseType);
        assertTrue(actual.next());
        assertThat(actual.getValue(1, int.class), is(1L));
        assertFalse(actual.next());
    }
    
    @Test
    void assertGetValueBySignedBigInt() throws SQLException {
        ResultSet resultSet = getMockedResultSet(Types.BIGINT);
        when(resultSet.getLong(1)).thenReturn(1L);
        when(resultSet.getMetaData().isSigned(1)).thenReturn(true);
        JDBCMemoryQueryResult actual = new JDBCMemoryQueryResult(resultSet, databaseType);
        assertTrue(actual.next());
        assertThat(actual.getValue(1, long.class), is(1L));
        assertFalse(actual.next());
    }
    
    @Test
    void assertGetValueByUnsignedBigInt() throws SQLException {
        ResultSet resultSet = getMockedResultSet(Types.BIGINT);
        when(resultSet.getBigDecimal(1)).thenReturn(new BigDecimal("1"));
        when(resultSet.getMetaData().isSigned(1)).thenReturn(false);
        JDBCMemoryQueryResult actual = new JDBCMemoryQueryResult(resultSet, databaseType);
        assertTrue(actual.next());
        assertThat(actual.getValue(1, long.class), is(new BigDecimal("1").toBigInteger()));
        assertFalse(actual.next());
    }
    
    @Test
    void assertGetValueByNumeric() throws SQLException {
        ResultSet resultSet = getMockedResultSet(Types.NUMERIC);
        when(resultSet.getBigDecimal(1)).thenReturn(new BigDecimal("1"));
        JDBCMemoryQueryResult actual = new JDBCMemoryQueryResult(resultSet, databaseType);
        assertTrue(actual.next());
        assertThat(actual.getValue(1, BigDecimal.class), is(new BigDecimal("1")));
        assertFalse(actual.next());
    }
    
    @Test
    void assertGetValueByDecimal() throws SQLException {
        ResultSet resultSet = getMockedResultSet(Types.DECIMAL);
        when(resultSet.getBigDecimal(1)).thenReturn(new BigDecimal("1"));
        JDBCMemoryQueryResult actual = new JDBCMemoryQueryResult(resultSet, databaseType);
        assertTrue(actual.next());
        assertThat(actual.getValue(1, BigDecimal.class), is(new BigDecimal("1")));
        assertFalse(actual.next());
    }
    
    @Test
    void assertGetValueByFloat() throws SQLException {
        ResultSet resultSet = getMockedResultSet(Types.FLOAT);
        when(resultSet.getDouble(1)).thenReturn(1.0D);
        JDBCMemoryQueryResult actual = new JDBCMemoryQueryResult(resultSet, databaseType);
        assertTrue(actual.next());
        assertThat(actual.getValue(1, double.class), is(1.0D));
        assertFalse(actual.next());
    }
    
    @Test
    void assertGetValueByDouble() throws SQLException {
        ResultSet resultSet = getMockedResultSet(Types.DOUBLE);
        when(resultSet.getDouble(1)).thenReturn(1.0D);
        JDBCMemoryQueryResult actual = new JDBCMemoryQueryResult(resultSet, databaseType);
        assertTrue(actual.next());
        assertThat(actual.getValue(1, double.class), is(1.0D));
        assertFalse(actual.next());
    }
    
    @Test
    void assertGetValueByChar() throws SQLException {
        ResultSet resultSet = getMockedResultSet(Types.CHAR);
        when(resultSet.getString(1)).thenReturn("value");
        JDBCMemoryQueryResult actual = new JDBCMemoryQueryResult(resultSet, databaseType);
        assertTrue(actual.next());
        assertThat(actual.getValue(1, String.class), is("value"));
        assertFalse(actual.next());
    }
    
    @Test
    void assertGetValueByVarchar() throws SQLException {
        ResultSet resultSet = getMockedResultSet(Types.VARCHAR);
        when(resultSet.getString(1)).thenReturn("value");
        JDBCMemoryQueryResult actual = new JDBCMemoryQueryResult(resultSet, databaseType);
        assertTrue(actual.next());
        assertThat(actual.getValue(1, String.class), is("value"));
        assertFalse(actual.next());
    }
    
    @Test
    void assertGetValueByLongVarchar() throws SQLException {
        ResultSet resultSet = getMockedResultSet(Types.LONGVARCHAR);
        when(resultSet.getString(1)).thenReturn("value");
        JDBCMemoryQueryResult actual = new JDBCMemoryQueryResult(resultSet, databaseType);
        assertTrue(actual.next());
        assertThat(actual.getValue(1, String.class), is("value"));
        assertFalse(actual.next());
    }
    
    @Test
    void assertGetValueByDate() throws SQLException {
        ResultSet resultSet = getMockedResultSet(Types.DATE);
        when(resultSet.getDate(1)).thenReturn(new Date(0L));
        JDBCMemoryQueryResult actual = new JDBCMemoryQueryResult(resultSet, databaseType);
        assertTrue(actual.next());
        assertThat(actual.getValue(1, Date.class), is(new Date(0L)));
        assertFalse(actual.next());
    }
    
    @Test
    void assertGetValueByTime() throws SQLException {
        ResultSet resultSet = getMockedResultSet(Types.TIME);
        when(resultSet.getTime(1)).thenReturn(new Time(0L));
        JDBCMemoryQueryResult actual = new JDBCMemoryQueryResult(resultSet, databaseType);
        assertTrue(actual.next());
        assertThat(actual.getValue(1, Time.class), is(new Time(0L)));
        assertFalse(actual.next());
    }
    
    @Test
    void assertGetValueByTimestamp() throws SQLException {
        ResultSet resultSet = getMockedResultSet(Types.TIMESTAMP);
        when(resultSet.getTimestamp(1)).thenReturn(new Timestamp(0L));
        JDBCMemoryQueryResult actual = new JDBCMemoryQueryResult(resultSet, databaseType);
        assertTrue(actual.next());
        assertThat(actual.getValue(1, Timestamp.class), is(new Timestamp(0L)));
        assertFalse(actual.next());
    }
    
    @Test
    void assertGetValueByClob() throws SQLException {
        ResultSet resultSet = getMockedResultSet(Types.CLOB);
        Clob value = mock(Clob.class);
        when(resultSet.getClob(1)).thenReturn(value);
        JDBCMemoryQueryResult actual = new JDBCMemoryQueryResult(resultSet, databaseType);
        assertTrue(actual.next());
        assertThat(actual.getValue(1, Clob.class), is(value));
        assertFalse(actual.next());
    }
    
    @Test
    void assertGetValueByBlob() throws SQLException {
        ResultSet resultSet = getMockedResultSet(Types.BLOB);
        Blob value = mock(Blob.class);
        when(resultSet.getBlob(1)).thenReturn(value);
        JDBCMemoryQueryResult actual = new JDBCMemoryQueryResult(resultSet, databaseType);
        assertTrue(actual.next());
        assertThat(actual.getValue(1, Blob.class), is(value));
        assertFalse(actual.next());
    }
    
    @Test
    void assertGetValueByBinary() throws SQLException {
        ResultSet resultSet = getMockedResultSet(Types.BINARY);
        byte[] value = new byte[10];
        when(resultSet.getBytes(1)).thenReturn(value);
        JDBCMemoryQueryResult actual = new JDBCMemoryQueryResult(resultSet, databaseType);
        assertTrue(actual.next());
        assertThat(actual.getValue(1, byte[].class), is(value));
        assertFalse(actual.next());
    }
    
    @Test
    void assertGetValueByVarBinary() throws SQLException {
        ResultSet resultSet = getMockedResultSet(Types.VARBINARY);
        byte[] value = new byte[10];
        when(resultSet.getBytes(1)).thenReturn(value);
        JDBCMemoryQueryResult actual = new JDBCMemoryQueryResult(resultSet, databaseType);
        assertTrue(actual.next());
        assertThat(actual.getValue(1, byte[].class), is(value));
        assertFalse(actual.next());
    }
    
    @Test
    void assertGetValueByLongVarBinary() throws SQLException {
        ResultSet resultSet = getMockedResultSet(Types.LONGVARBINARY);
        byte[] value = new byte[10];
        when(resultSet.getBytes(1)).thenReturn(value);
        JDBCMemoryQueryResult actual = new JDBCMemoryQueryResult(resultSet, databaseType);
        assertTrue(actual.next());
        assertThat(actual.getValue(1, byte[].class), is(value));
        assertFalse(actual.next());
    }
    
    @Test
    void assertGetValueByArray() throws SQLException {
        ResultSet resultSet = getMockedResultSet(Types.ARRAY);
        Array value = mock(Array.class);
        when(resultSet.getArray(1)).thenReturn(value);
        JDBCMemoryQueryResult actual = new JDBCMemoryQueryResult(resultSet, databaseType);
        assertTrue(actual.next());
        assertThat(actual.getValue(1, Array.class), is(value));
        assertFalse(actual.next());
    }
    
    private ResultSet getMockedResultSet(final int columnTypes) throws SQLException {
        ResultSet resultSet = mock(ResultSet.class);
        when(resultSet.next()).thenReturn(true, false);
        ResultSetMetaData resultSetMetaData = mock(ResultSetMetaData.class);
        when(resultSetMetaData.getColumnCount()).thenReturn(1);
        when(resultSetMetaData.getColumnType(1)).thenReturn(columnTypes);
        when(resultSet.getMetaData()).thenReturn(resultSetMetaData);
        return resultSet;
    }
    
    @Test
    void assertGetCalendarValue() throws SQLException {
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(mockResultSet(), databaseType);
        queryResult.next();
        assertThat(queryResult.getCalendarValue(1, Integer.class, Calendar.getInstance()), Is.is(1));
    }
    
    @Test
    void assertGetInputStream() throws SQLException, IOException {
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(mockResultSet(), databaseType);
        queryResult.next();
        assertThat(ByteStreams.toByteArray(queryResult.getInputStream(1, "Unicode")), is("1".getBytes(StandardCharsets.UTF_16BE)));
    }
    
    @Test
    void assertGetInputStreamWithVarchar() throws SQLException, IOException {
        ResultSet resultSet = getMockedResultSet(Types.VARCHAR);
        when(resultSet.getString(1)).thenReturn("foo_value");
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(resultSet, databaseType);
        queryResult.next();
        assertThat(ByteStreams.toByteArray(queryResult.getInputStream(1, "Ascii")), is("foo_value".getBytes(StandardCharsets.UTF_8)));
        assertFalse(queryResult.wasNull());
    }
    
    @Test
    void assertGetInputStreamWithNonAsciiVarchar() throws SQLException, IOException {
        ResultSet resultSet = getMockedResultSet(Types.VARCHAR);
        when(resultSet.getString(1)).thenReturn("é");
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(resultSet, databaseType);
        queryResult.next();
        assertThat(ByteStreams.toByteArray(queryResult.getInputStream(1, "Unicode")), is(new byte[]{0x00, (byte) 0xE9}));
    }
    
    @Test
    void assertGetAsciiInputStreamWithNonAsciiVarchar() throws SQLException, IOException {
        ResultSet resultSet = getMockedResultSet(Types.VARCHAR);
        when(resultSet.getString(1)).thenReturn("é");
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(resultSet, databaseType);
        queryResult.next();
        assertThat(ByteStreams.toByteArray(queryResult.getInputStream(1, "Ascii")), is(new byte[]{'?'}));
    }
    
    @Test
    void assertGetAsciiInputStreamWithNonAsciiVarcharAndDialectAsciiStreamCharset() throws SQLException, IOException {
        ResultSet resultSet = getMockedResultSet(Types.VARCHAR);
        when(resultSet.getString(1)).thenReturn("é");
        DialectResultSetMapper dialectResultSetMapper = mock(DialectResultSetMapper.class);
        when(dialectResultSetMapper.getAsciiStreamCharset()).thenReturn(StandardCharsets.ISO_8859_1);
        when(DatabaseTypedSPILoader.findService(DialectResultSetMapper.class, databaseType)).thenReturn(Optional.of(dialectResultSetMapper));
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(resultSet, databaseType);
        queryResult.next();
        assertThat(ByteStreams.toByteArray(queryResult.getInputStream(1, "Ascii")), is(new byte[]{(byte) 0xE9}));
    }
    
    @Test
    void assertGetBinaryInputStreamWithDriverCharacterStream() throws SQLException, IOException {
        assertThat(getDriverCharacterStreamBytes("Binary"), is(new byte[]{(byte) 0xE9}));
    }
    
    @Test
    void assertGetAsciiInputStreamWithDriverCharacterStream() throws SQLException, IOException {
        assertThat(getDriverCharacterStreamBytes("Ascii"), is(new byte[]{'e'}));
    }
    
    @Test
    void assertGetUnicodeInputStreamWithDriverCharacterStream() throws SQLException, IOException {
        assertThat(getDriverCharacterStreamBytes("Unicode"), is(new byte[]{0x00, (byte) 0xE9}));
    }
    
    private byte[] getDriverCharacterStreamBytes(final String type) throws SQLException, IOException {
        ResultSet resultSet = getMockedResultSet(Types.VARCHAR);
        when(resultSet.getString(1)).thenReturn("é");
        when(resultSet.getAsciiStream(1)).thenReturn(new ByteArrayInputStream(new byte[]{'e'}));
        when(resultSet.getBytes(1)).thenReturn(new byte[]{(byte) 0xE9});
        DialectResultSetMapper dialectResultSetMapper = mock(DialectResultSetMapper.class);
        when(dialectResultSetMapper.isDriverCharacterStreamRequired(Types.VARCHAR)).thenReturn(true);
        when(dialectResultSetMapper.getAsciiStreamCharset()).thenReturn(StandardCharsets.ISO_8859_1);
        when(DatabaseTypedSPILoader.findService(DialectResultSetMapper.class, databaseType)).thenReturn(Optional.of(dialectResultSetMapper));
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(resultSet, databaseType, true);
        queryResult.next();
        return ByteStreams.toByteArray(queryResult.getInputStream(1, type));
    }
    
    @Test
    void assertGetInputStreamWithVarBinary() throws SQLException, IOException {
        ResultSet resultSet = getMockedResultSet(Types.VARBINARY);
        when(resultSet.getBytes(1)).thenReturn(new byte[]{1, 2, 3});
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(resultSet, databaseType);
        queryResult.next();
        assertThat(ByteStreams.toByteArray(queryResult.getInputStream(1, "Binary")), is(new byte[]{1, 2, 3}));
        assertFalse(queryResult.wasNull());
    }
    
    @Test
    void assertGetAsciiInputStreamWithVarBinary() throws SQLException, IOException {
        ResultSet resultSet = getMockedResultSet(Types.VARBINARY);
        when(resultSet.getBytes(1)).thenReturn(new byte[]{(byte) 0xCA, (byte) 0xFE});
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(resultSet, databaseType);
        queryResult.next();
        assertThat(ByteStreams.toByteArray(queryResult.getInputStream(1, "Ascii")), is(new byte[]{(byte) 0xCA, (byte) 0xFE}));
    }
    
    @Test
    void assertGetAsciiInputStreamWithHexadecimalVarBinary() throws SQLException, IOException {
        assertThat(getHexadecimalVarBinaryInputStreamBytes("Ascii"), is("CAFE".getBytes(StandardCharsets.US_ASCII)));
    }
    
    @Test
    void assertGetUnicodeInputStreamWithHexadecimalVarBinary() throws SQLException, IOException {
        assertThat(getHexadecimalVarBinaryInputStreamBytes("Unicode"), is("CAFE".getBytes(StandardCharsets.UTF_16BE)));
    }
    
    @Test
    void assertGetBinaryInputStreamWithHexadecimalVarBinary() throws SQLException, IOException {
        assertThat(getHexadecimalVarBinaryInputStreamBytes("Binary"), is(new byte[]{(byte) 0xCA, (byte) 0xFE}));
    }
    
    private byte[] getHexadecimalVarBinaryInputStreamBytes(final String type) throws SQLException, IOException {
        ResultSet resultSet = getMockedResultSet(Types.VARBINARY);
        when(resultSet.getBytes(1)).thenReturn(new byte[]{(byte) 0xCA, (byte) 0xFE});
        DialectResultSetMapper dialectResultSetMapper = mock(DialectResultSetMapper.class);
        lenient().when(dialectResultSetMapper.getBinaryCharacterStreamText(new byte[]{(byte) 0xCA, (byte) 0xFE})).thenReturn(Optional.of("CAFE"));
        when(DatabaseTypedSPILoader.findService(DialectResultSetMapper.class, databaseType)).thenReturn(Optional.of(dialectResultSetMapper));
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(resultSet, databaseType);
        queryResult.next();
        return ByteStreams.toByteArray(queryResult.getInputStream(1, type));
    }
    
    @Test
    void assertGetInputStreamWithBlob() throws SQLException, IOException {
        ResultSet resultSet = getMockedResultSet(Types.BLOB);
        Blob blob = mock(Blob.class);
        when(blob.getBinaryStream()).thenReturn(new ByteArrayInputStream(new byte[]{1, 2, 3}));
        when(resultSet.getBlob(1)).thenReturn(blob);
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(resultSet, databaseType);
        queryResult.next();
        assertThat(ByteStreams.toByteArray(queryResult.getInputStream(1, "Binary")), is(new byte[]{1, 2, 3}));
    }
    
    @Test
    void assertGetInputStreamWithClob() throws SQLException, IOException {
        ResultSet resultSet = getMockedResultSet(Types.CLOB);
        Clob clob = mock(Clob.class);
        when(clob.getAsciiStream()).thenReturn(new ByteArrayInputStream("foo_value".getBytes(StandardCharsets.US_ASCII)));
        when(resultSet.getClob(1)).thenReturn(clob);
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(resultSet, databaseType);
        queryResult.next();
        assertThat(ByteStreams.toByteArray(queryResult.getInputStream(1, "Ascii")), is("foo_value".getBytes(StandardCharsets.US_ASCII)));
    }
    
    @Test
    void assertGetInputStreamWithSQLXML() throws SQLException, IOException {
        ResultSet resultSet = getMockedResultSet(Types.SQLXML);
        SQLXML sqlXML = mock(SQLXML.class);
        when(sqlXML.getBinaryStream()).thenReturn(new ByteArrayInputStream("<foo>bar</foo>".getBytes(StandardCharsets.UTF_8)));
        when(resultSet.getObject(1)).thenReturn(sqlXML);
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(resultSet, databaseType);
        queryResult.next();
        assertThat(ByteStreams.toByteArray(queryResult.getInputStream(1, "Binary")), is("<foo>bar</foo>".getBytes(StandardCharsets.UTF_8)));
    }
    
    @Test
    void assertGetUnicodeInputStreamWithClob() throws SQLException, IOException {
        ResultSet resultSet = getMockedResultSet(Types.CLOB);
        Clob clob = mock(Clob.class);
        when(clob.length()).thenReturn(1L);
        when(clob.getSubString(1L, 1)).thenReturn("é");
        when(resultSet.getClob(1)).thenReturn(clob);
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(resultSet, databaseType);
        queryResult.next();
        assertThat(ByteStreams.toByteArray(queryResult.getInputStream(1, "Unicode")), is(new byte[]{0x00, (byte) 0xE9}));
    }
    
    @Test
    void assertGetAsciiInputStreamWithNonAsciiSQLXML() throws SQLException, IOException {
        ResultSet resultSet = getMockedResultSet(Types.SQLXML);
        SQLXML sqlXML = mock(SQLXML.class);
        when(sqlXML.getString()).thenReturn("<foo>é</foo>");
        when(resultSet.getObject(1)).thenReturn(sqlXML);
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(resultSet, databaseType);
        queryResult.next();
        assertThat(ByteStreams.toByteArray(queryResult.getInputStream(1, "Ascii")), is("<foo>?</foo>".getBytes(StandardCharsets.US_ASCII)));
    }
    
    @Test
    void assertGetUnicodeInputStreamWithNonAsciiSQLXML() throws SQLException, IOException {
        ResultSet resultSet = getMockedResultSet(Types.SQLXML);
        SQLXML sqlXML = mock(SQLXML.class);
        when(sqlXML.getString()).thenReturn("<foo>é</foo>");
        when(resultSet.getObject(1)).thenReturn(sqlXML);
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(resultSet, databaseType);
        queryResult.next();
        assertThat(ByteStreams.toByteArray(queryResult.getInputStream(1, "Unicode")), is("<foo>é</foo>".getBytes(StandardCharsets.UTF_16BE)));
    }
    
    @Test
    void assertGetInputStreamWithNull() throws SQLException {
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(mockResultSetForWasNull(true), databaseType);
        queryResult.next();
        assertNull(queryResult.getInputStream(1, "Binary"));
        assertTrue(queryResult.wasNull());
    }
    
    @Test
    void assertGetCharacterStreamWithVarchar() throws SQLException, IOException {
        ResultSet resultSet = getMockedResultSet(Types.VARCHAR);
        when(resultSet.getString(1)).thenReturn("foo_value");
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(resultSet, databaseType);
        queryResult.next();
        assertThat(CharStreams.toString(queryResult.getCharacterStream(1)), is("foo_value"));
        assertFalse(queryResult.wasNull());
    }
    
    @Test
    void assertGetCharacterStreamWithClob() throws SQLException {
        ResultSet resultSet = getMockedResultSet(Types.CLOB);
        Clob clob = mock(Clob.class);
        Reader expectedReader = new StringReader("foo_value");
        when(clob.getCharacterStream()).thenReturn(expectedReader);
        when(resultSet.getClob(1)).thenReturn(clob);
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(resultSet, databaseType);
        queryResult.next();
        assertThat(queryResult.getCharacterStream(1), sameInstance(expectedReader));
    }
    
    @Test
    void assertGetCharacterStreamWithSQLXML() throws SQLException {
        ResultSet resultSet = getMockedResultSet(Types.SQLXML);
        SQLXML sqlXML = mock(SQLXML.class);
        Reader expectedReader = new StringReader("<foo>bar</foo>");
        when(sqlXML.getCharacterStream()).thenReturn(expectedReader);
        when(resultSet.getObject(1)).thenReturn(sqlXML);
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(resultSet, databaseType);
        queryResult.next();
        assertThat(queryResult.getCharacterStream(1), sameInstance(expectedReader));
    }
    
    @Test
    void assertGetCharacterStreamWithVarBinary() throws SQLException, IOException {
        ResultSet resultSet = getMockedResultSet(Types.VARBINARY);
        when(resultSet.getBytes(1)).thenReturn("foo_value".getBytes(StandardCharsets.US_ASCII));
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(resultSet, databaseType);
        queryResult.next();
        assertThat(CharStreams.toString(queryResult.getCharacterStream(1)), is("foo_value"));
    }
    
    @Test
    void assertGetCharacterStreamWithNonAsciiVarBinary() throws SQLException, IOException {
        ResultSet resultSet = getMockedResultSet(Types.VARBINARY);
        when(resultSet.getBytes(1)).thenReturn(new byte[]{(byte) 0xC3, (byte) 0xA9});
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(resultSet, databaseType);
        queryResult.next();
        assertThat(CharStreams.toString(queryResult.getCharacterStream(1)), is("é"));
    }
    
    @Test
    void assertGetCharacterStreamWithBlob() throws SQLException, IOException {
        ResultSet resultSet = getMockedResultSet(Types.BLOB);
        Blob blob = mock(Blob.class);
        when(blob.getBinaryStream()).thenReturn(new ByteArrayInputStream("foo_value".getBytes(StandardCharsets.US_ASCII)));
        when(resultSet.getBlob(1)).thenReturn(blob);
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(resultSet, databaseType);
        queryResult.next();
        assertThat(CharStreams.toString(queryResult.getCharacterStream(1)), is("foo_value"));
    }
    
    @Test
    void assertGetCharacterStreamWithNonAsciiBlob() throws SQLException, IOException {
        ResultSet resultSet = getMockedResultSet(Types.BLOB);
        Blob blob = mock(Blob.class);
        when(blob.getBinaryStream()).thenReturn(new ByteArrayInputStream(new byte[]{(byte) 0xC3, (byte) 0xA9}));
        when(resultSet.getBlob(1)).thenReturn(blob);
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(resultSet, databaseType);
        queryResult.next();
        assertThat(CharStreams.toString(queryResult.getCharacterStream(1)), is("é"));
    }
    
    @Test
    void assertGetCharacterStreamWithNull() throws SQLException {
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(mockResultSetForWasNull(true), databaseType);
        queryResult.next();
        assertNull(queryResult.getCharacterStream(1));
        assertTrue(queryResult.wasNull());
    }
    
    @Test
    void assertWasNullTrue() throws SQLException {
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(mockResultSetForWasNull(true), databaseType);
        queryResult.next();
        queryResult.getValue(1, int.class);
        assertTrue(queryResult.wasNull());
    }
    
    @Test
    void assertWasNullFalse() throws SQLException {
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(mockResultSetForWasNull(false), databaseType);
        queryResult.next();
        queryResult.getValue(1, int.class);
        assertFalse(queryResult.wasNull());
    }
    
    private ResultSet mockResultSetForWasNull(final boolean wasNull) throws SQLException {
        ResultSet result = getMockedResultSet(Types.INTEGER);
        when(result.getInt(1)).thenReturn(0);
        when(result.getMetaData().isSigned(1)).thenReturn(true);
        when(result.wasNull()).thenReturn(wasNull);
        return result;
    }
    
    @Test
    void assertGetRowCount() throws SQLException {
        JDBCMemoryQueryResult queryResult = new JDBCMemoryQueryResult(mockResultSet(), databaseType);
        assertThat(queryResult.getRowCount(), is(1L));
        queryResult.next();
        assertThat(queryResult.getRowCount(), is(0L));
        queryResult.next();
        assertThat(queryResult.getRowCount(), is(0L));
    }
    
    private ResultSet mockResultSet() throws SQLException {
        ResultSet result = mock(ResultSet.class);
        when(result.next()).thenReturn(true).thenReturn(false);
        when(result.getInt(1)).thenReturn(1);
        when(result.wasNull()).thenReturn(false);
        doReturn(mockResultSetMetaData()).when(result).getMetaData();
        return result;
    }
    
    private ResultSetMetaData mockResultSetMetaData() throws SQLException {
        ResultSetMetaData result = mock(ResultSetMetaData.class);
        when(result.getColumnCount()).thenReturn(1);
        when(result.getColumnType(1)).thenReturn(Types.INTEGER);
        when(result.isSigned(1)).thenReturn(true);
        return result;
    }
}
