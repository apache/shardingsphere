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

package org.apache.shardingsphere.proxy.backend.postgresql.connector.jdbc;

import org.apache.shardingsphere.database.connector.core.spi.DatabaseTypedSPILoader;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.exception.generic.UnsupportedSQLOperationException;
import org.apache.shardingsphere.infra.executor.sql.context.ExecutionUnit;
import org.apache.shardingsphere.infra.executor.sql.context.SQLUnit;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.executor.DialectJDBCResultMetadataChecker;
import org.junit.jupiter.api.Test;
import org.postgresql.PGStatement;
import org.postgresql.core.BaseConnection;
import org.postgresql.util.PSQLException;
import org.postgresql.util.PSQLState;

import java.sql.Connection;
import java.sql.ParameterMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

class PostgreSQLJDBCResultMetadataCheckerTest {
    
    private final DialectJDBCResultMetadataChecker checker = DatabaseTypedSPILoader.getService(
            DialectJDBCResultMetadataChecker.class, TypedSPILoader.getService(DatabaseType.class, "PostgreSQL"));
    
    @Test
    void assertCheckSingleExecutionUnit() throws SQLException {
        PreparedStatement statement = mock(PreparedStatement.class);
        checker.check(createExecutionUnits("ds_0"), statement, "SELECT record_value");
        verify(statement, never()).getMetaData();
    }
    
    @Test
    void assertCheckMultipleExecutionUnits() throws SQLException {
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSetMetaData metaData = createMetaData(Types.INTEGER);
        when(statement.getMetaData()).thenReturn(metaData);
        assertDoesNotThrow(() -> checker.check(createExecutionUnits("ds_0", "ds_1"), statement, "SELECT value"));
    }
    
    @Test
    void assertCheckMultipleExecutionUnitsInSameStorageUnit() throws SQLException {
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSetMetaData metaData = createMetaData(Types.STRUCT);
        when(statement.getMetaData()).thenReturn(metaData);
        assertDoesNotThrow(() -> checker.check(createExecutionUnits("ds_0", "ds_0"), statement, "SELECT record_value"));
        verify(statement, never()).getMetaData();
    }
    
    @Test
    void assertCheckCompositeTypeAcrossStorageUnits() throws SQLException {
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSetMetaData metaData = createMetaData(Types.STRUCT);
        when(statement.getMetaData()).thenReturn(metaData);
        UnsupportedSQLOperationException actual =
                assertThrows(UnsupportedSQLOperationException.class, () -> checker.check(createExecutionUnits("ds_0", "ds_1"), statement, "SELECT record_value"));
        assertThat(actual.getMessage(), is(
                "Unsupported SQL operation: Composite result columns cannot be returned because the query is routed to multiple storage units."));
    }
    
    @Test
    void assertCheckStatement() throws SQLException {
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        ResultSetMetaData metaData = createMetaData(Types.INTEGER);
        when(preparedStatement.getMetaData()).thenReturn(metaData);
        Connection connection = mock(Connection.class);
        when(connection.prepareStatement("SELECT value")).thenReturn(preparedStatement);
        Statement statement = mock(Statement.class);
        when(statement.getConnection()).thenReturn(connection);
        checker.check(createExecutionUnits("ds_0", "ds_1"), statement, "SELECT value");
        verify(preparedStatement).close();
    }
    
    @Test
    void assertCheckWithoutResultMetadata() {
        assertDoesNotThrow(() -> checker.check(createExecutionUnits("ds_0", "ds_1"), mock(PreparedStatement.class), "UPDATE foo SET value = 1"));
    }
    
    @Test
    void assertCheckCompositeTypeAfterCachedPlanInvalidation() throws SQLException {
        PSQLException failure = new PSQLException("cached plan must not change result type", PSQLState.NOT_IMPLEMENTED);
        PreparedStatement statement = mockRecoverableStatement(failure);
        ResultSetMetaData metaData = createMetaData(Types.STRUCT);
        when(statement.getMetaData()).thenThrow(failure).thenReturn(metaData);
        assertThrows(UnsupportedSQLOperationException.class, () -> checker.check(createExecutionUnits("ds_0", "ds_1"), statement, "SELECT record_value"));
    }
    
    private PreparedStatement mockRecoverableStatement(final PSQLException failure) throws SQLException {
        PreparedStatement result = mock(PreparedStatement.class, withSettings().extraInterfaces(PGStatement.class).defaultAnswer(RETURNS_DEEP_STUBS));
        when(result.getConnection().isWrapperFor(BaseConnection.class)).thenReturn(true);
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(result.getConnection().unwrap(BaseConnection.class)).thenReturn(connection);
        when(connection.getQueryExecutor().willHealOnRetry(failure)).thenReturn(true);
        return result;
    }
    
    @Test
    void assertGetResultSetMetaDataThroughPool() throws SQLException {
        PSQLException failure = new PSQLException("cached plan must not change result type", PSQLState.NOT_IMPLEMENTED);
        PreparedStatement delegate = mockRecoverableStatement(failure);
        ResultSetMetaData expected = mock(ResultSetMetaData.class);
        when(delegate.getMetaData()).thenThrow(failure).thenReturn(expected);
        PreparedStatement statement = mockPoolStatement((PGStatement) delegate);
        assertThat(PostgreSQLJDBCResultMetadataChecker.getResultSetMetaData(statement), sameInstance(expected));
        verify(statement, never()).getMetaData();
    }
    
    private PreparedStatement mockPoolStatement(final PGStatement delegate) throws SQLException {
        PreparedStatement result = mock(PreparedStatement.class);
        when(result.isWrapperFor(PGStatement.class)).thenReturn(true);
        when(result.unwrap(PGStatement.class)).thenReturn(delegate);
        return result;
    }
    
    @Test
    void assertGetResultSetMetaDataWithUnsupportedUnwrap() throws SQLException {
        PreparedStatement statement = mock(PreparedStatement.class);
        when(statement.isWrapperFor(PGStatement.class)).thenThrow(new SQLException("unwrap is unavailable"));
        ResultSetMetaData expected = mock(ResultSetMetaData.class);
        when(statement.getMetaData()).thenReturn(expected);
        assertThat(PostgreSQLJDBCResultMetadataChecker.getResultSetMetaData(statement), sameInstance(expected));
    }
    
    @Test
    void assertGetResultSetMetaDataWithExtensionOnly() throws SQLException {
        PreparedStatement statement = mockPoolStatement(mock(PGStatement.class));
        ResultSetMetaData expected = mock(ResultSetMetaData.class);
        when(statement.getMetaData()).thenReturn(expected);
        assertThat(PostgreSQLJDBCResultMetadataChecker.getResultSetMetaData(statement), sameInstance(expected));
    }
    
    @Test
    void assertGetResultSetMetaDataWithInvalidStatementName() throws SQLException {
        PreparedStatement statement = mock(PreparedStatement.class);
        PSQLException expected = new PSQLException("missing statement", PSQLState.INVALID_SQL_STATEMENT_NAME);
        when(statement.getMetaData()).thenThrow(expected);
        assertThat(assertThrows(PSQLException.class, () -> PostgreSQLJDBCResultMetadataChecker.getResultSetMetaData(statement)), sameInstance(expected));
        verify(statement, never()).getConnection();
    }
    
    @Test
    void assertGetResultSetMetaDataWithUnrecoverablePlan() throws SQLException {
        BaseConnection connection = mock(BaseConnection.class, RETURNS_DEEP_STUBS);
        when(connection.isWrapperFor(BaseConnection.class)).thenReturn(true);
        when(connection.unwrap(BaseConnection.class)).thenReturn(connection);
        PreparedStatement statement = mock(PreparedStatement.class);
        when(statement.getConnection()).thenReturn(connection);
        PSQLException expected = new PSQLException("cached plan must not change result type", PSQLState.NOT_IMPLEMENTED);
        when(statement.getMetaData()).thenThrow(expected).thenReturn(null);
        assertThat(assertThrows(PSQLException.class, () -> PostgreSQLJDBCResultMetadataChecker.getResultSetMetaData(statement)), sameInstance(expected));
    }
    
    @Test
    void assertGetResultSetMetaDataWithUnwrapFailure() throws SQLException {
        PreparedStatement statement = mock(PreparedStatement.class, RETURNS_DEEP_STUBS);
        PSQLException expected = new PSQLException("unsupported feature", PSQLState.NOT_IMPLEMENTED);
        when(statement.getMetaData()).thenThrow(expected);
        when(statement.getConnection().isWrapperFor(BaseConnection.class)).thenReturn(true);
        SQLException unwrapFailure = new SQLException("cannot unwrap");
        when(statement.getConnection().unwrap(BaseConnection.class)).thenThrow(unwrapFailure);
        assertThat(assertThrows(PSQLException.class, () -> PostgreSQLJDBCResultMetadataChecker.getResultSetMetaData(statement)), sameInstance(expected));
        assertThat(expected.getSuppressed(), is(new Throwable[]{unwrapFailure}));
    }
    
    @Test
    void assertGetParameterMetaDataAfterCachedPlanInvalidation() throws SQLException {
        PSQLException failure = new PSQLException("cached plan must not change result type", PSQLState.NOT_IMPLEMENTED);
        PreparedStatement statement = mockRecoverableStatement(failure);
        ParameterMetaData expected = mock(ParameterMetaData.class);
        when(statement.getParameterMetaData()).thenThrow(failure).thenReturn(expected);
        PreparedStatement wrapper = mockPoolStatement((PGStatement) statement);
        assertThat(PostgreSQLJDBCResultMetadataChecker.getParameterMetaData(wrapper), sameInstance(expected));
    }
    
    @Test
    void assertGetParameterMetaDataWithoutDriverAccess() throws SQLException {
        PreparedStatement statement = mock(PreparedStatement.class, RETURNS_DEEP_STUBS);
        PSQLException expected = new PSQLException("unsupported feature", PSQLState.NOT_IMPLEMENTED);
        when(statement.getParameterMetaData()).thenThrow(expected).thenReturn(null);
        assertThat(assertThrows(PSQLException.class, () -> PostgreSQLJDBCResultMetadataChecker.getParameterMetaData(statement)), sameInstance(expected));
    }
    
    @Test
    void assertGetParameterMetaDataWithRepeatedInvalidation() throws SQLException {
        PSQLException failure = new PSQLException("cached plan must not change result type", PSQLState.NOT_IMPLEMENTED);
        PreparedStatement statement = mockRecoverableStatement(failure);
        PSQLException expected = new PSQLException("cached plan changed again", PSQLState.NOT_IMPLEMENTED);
        when(statement.getParameterMetaData()).thenThrow(failure, expected).thenReturn(null);
        assertThat(assertThrows(PSQLException.class, () -> PostgreSQLJDBCResultMetadataChecker.getParameterMetaData(statement)), sameInstance(expected));
    }
    
    private Collection<ExecutionUnit> createExecutionUnits(final String... storageUnitNames) {
        ExecutionUnit[] result = new ExecutionUnit[storageUnitNames.length];
        for (int i = 0; i < storageUnitNames.length; i++) {
            result[i] = new ExecutionUnit(storageUnitNames[i], new SQLUnit("SELECT value", Collections.emptyList()));
        }
        return Arrays.asList(result);
    }
    
    private ResultSetMetaData createMetaData(final int columnType) throws SQLException {
        ResultSetMetaData result = mock(ResultSetMetaData.class);
        when(result.getColumnCount()).thenReturn(1);
        when(result.getColumnType(1)).thenReturn(columnType);
        return result;
    }
}
