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

import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.QueryResultValueConverter;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.executor.callback.DialectQueryResultValueConverterFactory;

import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;

/**
 * Query result value converter factory for MySQL.
 */
public final class MySQLQueryResultValueConverterFactory implements DialectQueryResultValueConverterFactory {
    
    @HighFrequencyInvocation
    @Override
    public QueryResultValueConverter create(final ResultSet resultSet, final DatabaseType storageType) throws SQLException {
        return "MySQL".equals(storageType.getType()) ? new MySQLQueryResultValueConverter(resultSet) : QueryResultValueConverter.IDENTITY;
    }
    
    @Override
    public String getDatabaseType() {
        return "MySQL";
    }
    
    @HighFrequencyInvocation
    private static final class MySQLQueryResultValueConverter implements QueryResultValueConverter {
        
        private final ResultSet resultSet;
        
        private final boolean[] timestampColumns;
        
        private MySQLQueryResultValueConverter(final ResultSet resultSet) throws SQLException {
            this.resultSet = resultSet;
            ResultSetMetaData metaData = resultSet.getMetaData();
            timestampColumns = new boolean[metaData.getColumnCount()];
            for (int i = 0; i < timestampColumns.length; i++) {
                timestampColumns[i] = Types.TIMESTAMP == metaData.getColumnType(i + 1) && "TIMESTAMP".equalsIgnoreCase(metaData.getColumnTypeName(i + 1));
            }
        }
        
        @Override
        public Object convert(final int columnIndex, final Object value) throws SQLException {
            return null == value || !timestampColumns[columnIndex - 1] ? value : new MySQLTimestampWithOriginalLocalDateTime((Timestamp) value, resultSet.getObject(columnIndex, LocalDateTime.class));
        }
    }
}
