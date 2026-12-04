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

import org.apache.shardingsphere.database.connector.core.resultset.DialectResultSetMapper;
import org.apache.shardingsphere.database.connector.core.spi.DatabaseTypedSPILoader;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.impl.driver.jdbc.metadata.JDBCQueryResultMetaData;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.type.memory.AbstractMemoryQueryResult;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;

/**
 * JDBC query result for memory loading.
 */
public final class JDBCMemoryQueryResult extends AbstractMemoryQueryResult {
    
    private final ResultSet jdbcResultSet;
    
    public JDBCMemoryQueryResult(final ResultSet resultSet, final DatabaseType databaseType) throws SQLException {
        this(resultSet, databaseType, false);
    }
    
    public JDBCMemoryQueryResult(final ResultSet resultSet, final DatabaseType databaseType, final boolean containsJDBCResultSet) throws SQLException {
        super(new JDBCQueryResultMetaData(resultSet.getMetaData()), new QueryResultDataRowLoader(databaseType).load(resultSet.getMetaData().getColumnCount(), resultSet),
                isHexadecimalBinaryCharacterStream(databaseType), getAsciiStreamCharset(databaseType));
        jdbcResultSet = containsJDBCResultSet ? resultSet : null;
    }
    
    private static boolean isHexadecimalBinaryCharacterStream(final DatabaseType databaseType) {
        return DatabaseTypedSPILoader.findService(DialectResultSetMapper.class, databaseType).map(DialectResultSetMapper::isHexadecimalBinaryCharacterStream).orElse(false);
    }
    
    private static Charset getAsciiStreamCharset(final DatabaseType databaseType) {
        return DatabaseTypedSPILoader.findService(DialectResultSetMapper.class, databaseType).map(DialectResultSetMapper::getAsciiStreamCharset).orElse(StandardCharsets.US_ASCII);
    }
    
    @Override
    public Optional<ResultSet> getJDBCResultSet() {
        return Optional.ofNullable(jdbcResultSet);
    }
}
