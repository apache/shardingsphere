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

import org.apache.shardingsphere.database.connector.core.spi.DatabaseTypedSPILoader;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.ConnectionMode;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.QueryResult;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.executor.DialectJDBCQueryResultFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.Optional;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.isA;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MySQLJDBCQueryResultFactoryTest {
    
    private final DatabaseType mysqlStorageType = TypedSPILoader.getService(DatabaseType.class, "MySQL");
    
    private final DialectJDBCQueryResultFactory factory = DatabaseTypedSPILoader.getService(DialectJDBCQueryResultFactory.class, mysqlStorageType);
    
    @ParameterizedTest(name = "storage: {0}")
    @ValueSource(strings = {"PostgreSQL", "MariaDB", "openGauss"})
    void assertCreateWithoutMySQLStorage(final String storageTypeName) throws SQLException {
        ResultSet resultSet = mock(ResultSet.class);
        DatabaseType storageType = mock(DatabaseType.class);
        when(storageType.getType()).thenReturn(storageTypeName);
        assertFalse(factory.create(resultSet, ConnectionMode.MEMORY_STRICTLY, storageType).isPresent());
        verifyNoInteractions(resultSet);
    }
    
    @Test
    void assertCreateWithoutYearColumns() throws SQLException {
        ResultSet resultSet = mock(ResultSet.class);
        ResultSetMetaData metaData = mock(ResultSetMetaData.class);
        when(resultSet.getMetaData()).thenReturn(metaData);
        when(metaData.getColumnCount()).thenReturn(3);
        when(metaData.getColumnTypeName(1)).thenReturn("DATE");
        when(metaData.getColumnTypeName(2)).thenReturn("SMALLINT");
        when(metaData.getColumnTypeName(3)).thenReturn("VARCHAR");
        assertFalse(factory.create(resultSet, ConnectionMode.CONNECTION_STRICTLY, mysqlStorageType).isPresent());
        verify(resultSet, never()).next();
        verify(resultSet, never()).close();
    }
    
    @Test
    void assertCreateWithYearColumns() throws SQLException {
        ResultSet resultSet = mock(ResultSet.class);
        ResultSetMetaData metaData = mock(ResultSetMetaData.class);
        when(resultSet.getMetaData()).thenReturn(metaData);
        when(metaData.getColumnCount()).thenReturn(4);
        when(metaData.getColumnTypeName(1)).thenReturn("DATE");
        when(metaData.getColumnTypeName(2)).thenReturn("YEAR");
        when(metaData.getColumnTypeName(3)).thenReturn("SMALLINT");
        when(metaData.getColumnTypeName(4)).thenReturn("year");
        Optional<QueryResult> actual = factory.create(resultSet, ConnectionMode.MEMORY_STRICTLY, mysqlStorageType);
        assertTrue(actual.isPresent());
        assertThat(actual.get(), isA(MySQLYearQueryResult.class));
        MySQLYearQueryResult actualQueryResult = (MySQLYearQueryResult) actual.get();
        assertFalse(actualQueryResult.isYearColumn(1));
        assertTrue(actualQueryResult.isYearColumn(2));
        assertFalse(actualQueryResult.isYearColumn(3));
        assertTrue(actualQueryResult.isYearColumn(4));
        verify(resultSet, never()).next();
    }
    
    @Test
    void assertCreateWithMemoryResult() throws SQLException {
        ResultSet resultSet = mock(ResultSet.class);
        ResultSetMetaData metaData = mock(ResultSetMetaData.class);
        when(resultSet.getMetaData()).thenReturn(metaData);
        when(metaData.getColumnCount()).thenReturn(1);
        when(metaData.getColumnTypeName(1)).thenReturn("YEAR");
        assertTrue(factory.create(resultSet, ConnectionMode.CONNECTION_STRICTLY, mysqlStorageType).isPresent());
        verify(resultSet).next();
        verify(resultSet, never()).close();
    }
}
