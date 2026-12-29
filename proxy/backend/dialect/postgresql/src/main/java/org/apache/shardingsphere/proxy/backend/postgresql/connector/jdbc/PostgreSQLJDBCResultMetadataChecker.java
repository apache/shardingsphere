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

import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.apache.shardingsphere.infra.exception.generic.UnsupportedSQLOperationException;
import org.apache.shardingsphere.infra.executor.sql.context.ExecutionUnit;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.executor.DialectJDBCResultMetadataChecker;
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
import java.util.Collection;

/**
 * JDBC result metadata checker for PostgreSQL.
 */
public final class PostgreSQLJDBCResultMetadataChecker implements DialectJDBCResultMetadataChecker {
    
    @Override
    public void check(final Collection<ExecutionUnit> executionUnits, final Statement statement, final String sql) throws SQLException {
        if (executionUnits.size() <= 1 || isRoutedToSingleStorageUnit(executionUnits)) {
            return;
        }
        if (statement instanceof PreparedStatement) {
            checkCompositeType(getResultSetMetaData((PreparedStatement) statement));
            return;
        }
        try (PreparedStatement preparedStatement = statement.getConnection().prepareStatement(sql)) {
            checkCompositeType(getResultSetMetaData(preparedStatement));
        }
    }
    
    private boolean isRoutedToSingleStorageUnit(final Collection<ExecutionUnit> executionUnits) {
        String storageUnitName = executionUnits.iterator().next().getDataSourceName();
        for (ExecutionUnit each : executionUnits) {
            if (!storageUnitName.equals(each.getDataSourceName())) {
                return false;
            }
        }
        return true;
    }
    
    private void checkCompositeType(final ResultSetMetaData metaData) throws SQLException {
        if (null == metaData) {
            return;
        }
        int columnCount = metaData.getColumnCount();
        for (int columnIndex = 1; columnIndex <= columnCount; columnIndex++) {
            ShardingSpherePreconditions.checkState(Types.STRUCT != metaData.getColumnType(columnIndex),
                    () -> new UnsupportedSQLOperationException("Composite result columns cannot be returned because the query is routed to multiple storage units"));
        }
    }
    
    /**
     * Get result set metadata, retrying once after a recoverable cached plan change.
     *
     * @param statement prepared statement
     * @return result set metadata, or null if the statement has no result set
     * @throws SQLException SQL exception
     */
    @HighFrequencyInvocation
    public static ResultSetMetaData getResultSetMetaData(final PreparedStatement statement) throws SQLException {
        PreparedStatement metadataStatement = getMetadataStatement(statement);
        try {
            return metadataStatement.getMetaData();
        } catch (final PSQLException ex) {
            if (!canRetryMetadata(metadataStatement, ex)) {
                throw ex;
            }
            return metadataStatement.getMetaData();
        }
    }
    
    private static PreparedStatement getMetadataStatement(final PreparedStatement statement) {
        try {
            if (!statement.isWrapperFor(PGStatement.class)) {
                return statement;
            }
            PGStatement delegate = statement.unwrap(PGStatement.class);
            return delegate instanceof PreparedStatement ? (PreparedStatement) delegate : statement;
        } catch (final SQLException ignored) {
            return statement;
        }
    }
    
    private static boolean canRetryMetadata(final PreparedStatement statement, final PSQLException failure) {
        if (!PSQLState.NOT_IMPLEMENTED.getState().equals(failure.getSQLState())) {
            return false;
        }
        try {
            Connection connection = statement.getConnection();
            return connection.isWrapperFor(BaseConnection.class) && connection.unwrap(BaseConnection.class).getQueryExecutor().willHealOnRetry(failure);
        } catch (final SQLException ex) {
            failure.addSuppressed(ex);
            return false;
        }
    }
    
    /**
     * Get parameter metadata, retrying once after a recoverable cached plan change.
     *
     * @param statement prepared statement
     * @return parameter metadata
     * @throws SQLException SQL exception
     */
    @HighFrequencyInvocation
    public static ParameterMetaData getParameterMetaData(final PreparedStatement statement) throws SQLException {
        PreparedStatement metadataStatement = getMetadataStatement(statement);
        try {
            return metadataStatement.getParameterMetaData();
        } catch (final PSQLException ex) {
            if (!canRetryMetadata(metadataStatement, ex)) {
                throw ex;
            }
            return metadataStatement.getParameterMetaData();
        }
    }
    
    @Override
    public String getDatabaseType() {
        return "PostgreSQL";
    }
}
