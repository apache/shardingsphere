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

package org.apache.shardingsphere.proxy.backend.response.header.query;

import org.apache.shardingsphere.database.connector.core.spi.DatabaseTypedSPI;
import org.apache.shardingsphere.driver.jdbc.core.resultset.ShardingSphereResultSetMetaData;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.QueryResult;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.spi.annotation.SingletonSPI;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.Optional;

/**
 * Query header builder.
 */
@SingletonSPI
public interface QueryHeaderBuilder extends DatabaseTypedSPI {
    
    /**
     * Build query header.
     *
     * @param resultSetMetaData result set meta data
     * @param database database
     * @param columnName column name
     * @param columnLabel column label
     * @param columnIndex column index
     * @return query header
     * @throws SQLException SQL exception
     */
    QueryHeader build(ShardingSphereResultSetMetaData resultSetMetaData, ShardingSphereDatabase database, String columnName, String columnLabel, int columnIndex) throws SQLException;
    
    /**
     * Append protocol attributes to query headers.
     *
     * @param queryHeaders query headers
     * @param resultSet JDBC result set
     * @throws SQLException SQL exception
     */
    default void appendProtocolAttributes(final Collection<QueryHeader> queryHeaders, final ResultSet resultSet) throws SQLException {
    }
    
    /**
     * Append protocol attributes using the query result selected for this execution.
     *
     * @param queryHeaders query headers
     * @param queryResult actual query result
     * @throws SQLException SQL exception
     */
    @HighFrequencyInvocation
    default void appendQueryResultProtocolAttributes(final Collection<QueryHeader> queryHeaders, final QueryResult queryResult) throws SQLException {
        Optional<ResultSet> resultSet = queryResult.getJDBCResultSet();
        if (resultSet.isPresent()) {
            appendProtocolAttributes(queryHeaders, resultSet.get());
        }
    }
}
