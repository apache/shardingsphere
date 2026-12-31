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

package org.apache.shardingsphere.proxy.backend.connector.jdbc.executor.callback.impl;

import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.ConnectionMode;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.QueryResult;
import org.apache.shardingsphere.infra.executor.sql.execute.result.update.UpdateResult;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.Statement;
import java.util.Optional;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProxyStatementExecutorCallbackTest {
    
    private static final DatabaseType DATABASE_TYPE = TypedSPILoader.getService(DatabaseType.class, "SQL92");
    
    @Mock
    private Statement statement;
    
    @Test
    void assertExecuteSQLWithGeneratedKeys() throws SQLException {
        String sql = "SELECT 1";
        when(statement.execute(sql, Statement.RETURN_GENERATED_KEYS)).thenReturn(true);
        ResultSet resultSet = mock(ResultSet.class, RETURNS_DEEP_STUBS);
        when(statement.getResultSet()).thenReturn(resultSet);
        ProxyStatementExecutorCallback callback = new ProxyStatementExecutorCallback(DATABASE_TYPE, mock(), mock(), mock(), true, true, false, ignored -> Optional.empty());
        QueryResult actual = (QueryResult) callback.executeSQL(sql, statement, ConnectionMode.MEMORY_STRICTLY, DATABASE_TYPE);
        assertThat(actual.getJDBCResultSet().get(), sameInstance(resultSet));
        verify(statement).execute(sql, Statement.RETURN_GENERATED_KEYS);
    }
    
    @Test
    void assertExecuteSQLWithoutGeneratedKeys() throws SQLException {
        String sql = "SELECT 1";
        when(statement.getUpdateCount()).thenReturn(1);
        ProxyStatementExecutorCallback callback = new ProxyStatementExecutorCallback(DATABASE_TYPE, mock(), mock(), mock(), false, false, false, ignored -> Optional.empty());
        UpdateResult actual = (UpdateResult) callback.executeSQL(sql, statement, ConnectionMode.MEMORY_STRICTLY, DATABASE_TYPE);
        assertThat(actual.getUpdateCount(), is(1));
        assertThat(actual.getLastInsertId(), is(0L));
        verify(statement).execute(sql, Statement.NO_GENERATED_KEYS);
    }
    
    @Test
    void assertExecuteSQLFallbackWhenFeatureNotSupported() throws SQLException {
        String sql = "SELECT 1";
        when(statement.execute(sql, Statement.RETURN_GENERATED_KEYS)).thenThrow(new SQLFeatureNotSupportedException());
        when(statement.execute(sql)).thenReturn(true);
        ResultSet resultSet = mock(ResultSet.class, RETURNS_DEEP_STUBS);
        when(statement.getResultSet()).thenReturn(resultSet);
        ProxyStatementExecutorCallback callback = new ProxyStatementExecutorCallback(DATABASE_TYPE, mock(), mock(), mock(), true, false, false, ignored -> Optional.empty());
        QueryResult actual = (QueryResult) callback.executeSQL(sql, statement, ConnectionMode.MEMORY_STRICTLY, DATABASE_TYPE);
        assertThat(actual.getJDBCResultSet().get(), sameInstance(resultSet));
        verify(statement).execute(sql, Statement.RETURN_GENERATED_KEYS);
        verify(statement).execute(sql);
    }
}
