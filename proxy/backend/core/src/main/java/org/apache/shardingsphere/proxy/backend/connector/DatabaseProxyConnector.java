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

package org.apache.shardingsphere.proxy.backend.connector;

import org.apache.shardingsphere.infra.executor.sql.execute.result.update.UpdateResult;
import org.apache.shardingsphere.proxy.backend.connector.records.ExecutionRecordCounts;
import org.apache.shardingsphere.proxy.backend.handler.data.DatabaseProxyBackendHandler;

import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Optional;

/**
 * Database proxy connector.
 */
public interface DatabaseProxyConnector extends DatabaseProxyBackendHandler {
    
    /**
     * Add statement.
     *
     * @param statement statement to be added
     */
    void add(Statement statement);
    
    /**
     * Add result set.
     *
     * @param resultSet result set to be added
     */
    void add(ResultSet resultSet);
    
    /**
     * Add execution record counts of an update result.
     *
     * @param updateResult update result
     * @param recordCounts execution record counts of the update result
     */
    void add(UpdateResult updateResult, ExecutionRecordCounts recordCounts);
    
    /**
     * Get execution record counts.
     *
     * @return execution record counts, empty if the executed statement did not report any
     */
    Optional<ExecutionRecordCounts> getExecutionRecordCounts();
}
