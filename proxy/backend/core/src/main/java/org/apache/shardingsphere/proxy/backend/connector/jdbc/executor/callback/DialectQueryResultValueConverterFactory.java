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

package org.apache.shardingsphere.proxy.backend.connector.jdbc.executor.callback;

import org.apache.shardingsphere.database.connector.core.spi.DatabaseTypedSPI;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.QueryResultValueConverter;
import org.apache.shardingsphere.infra.spi.annotation.SingletonSPI;

import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * Query result value converter factory for a frontend protocol.
 */
@SingletonSPI
public interface DialectQueryResultValueConverterFactory extends DatabaseTypedSPI {
    
    /**
     * Create a value converter for one result set.
     * The converter borrows the result set and must not advance or close it.
     *
     * @param resultSet original JDBC result set
     * @param storageType storage database type
     * @return value converter, or identity conversion when no adaptation is needed
     * @throws SQLException SQL exception
     */
    QueryResultValueConverter create(ResultSet resultSet, DatabaseType storageType) throws SQLException;
}
