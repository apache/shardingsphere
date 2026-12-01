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

import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.ConnectionMode;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.QueryResult;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.executor.DialectJDBCQueryResultFactory;

import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.BitSet;
import java.util.Optional;

/**
 * JDBC query result factory for native MySQL YEAR values.
 */
public final class MySQLJDBCQueryResultFactory implements DialectJDBCQueryResultFactory {
    
    @Override
    @HighFrequencyInvocation
    public Optional<QueryResult> create(final ResultSet resultSet, final ConnectionMode connectionMode, final DatabaseType storageType) throws SQLException {
        if (!"MySQL".equals(storageType.getType())) {
            return Optional.empty();
        }
        ResultSetMetaData metaData = resultSet.getMetaData();
        int columnCount = metaData.getColumnCount();
        int firstYearColumnIndex = findFirstYearColumnIndex(metaData, columnCount);
        if (0 == firstYearColumnIndex) {
            return Optional.empty();
        }
        BitSet yearColumnIndexes = new BitSet(columnCount + 1);
        yearColumnIndexes.set(firstYearColumnIndex);
        for (int columnIndex = firstYearColumnIndex + 1; columnIndex <= columnCount; columnIndex++) {
            if ("YEAR".equalsIgnoreCase(metaData.getColumnTypeName(columnIndex))) {
                yearColumnIndexes.set(columnIndex);
            }
        }
        return Optional.of(new MySQLYearQueryResult(resultSet, connectionMode, storageType, yearColumnIndexes));
    }
    
    private int findFirstYearColumnIndex(final ResultSetMetaData metaData, final int columnCount) throws SQLException {
        for (int columnIndex = 1; columnIndex <= columnCount; columnIndex++) {
            if ("YEAR".equalsIgnoreCase(metaData.getColumnTypeName(columnIndex))) {
                return columnIndex;
            }
        }
        return 0;
    }
    
    @Override
    public String getDatabaseType() {
        return "MySQL";
    }
}
