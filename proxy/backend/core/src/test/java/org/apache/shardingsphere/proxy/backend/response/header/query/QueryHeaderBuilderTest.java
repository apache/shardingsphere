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

import org.apache.shardingsphere.infra.executor.sql.execute.result.query.QueryResult;
import org.junit.jupiter.api.Test;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.Collections;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class QueryHeaderBuilderTest {
    
    @Test
    void assertAppendQueryResultProtocolAttributesWithJDBCResultSet() throws SQLException {
        QueryHeaderBuilder queryHeaderBuilder = mock(QueryHeaderBuilder.class, CALLS_REAL_METHODS);
        QueryResult queryResult = mock(QueryResult.class);
        ResultSet resultSet = mock(ResultSet.class);
        when(queryResult.getJDBCResultSet()).thenReturn(Optional.of(resultSet));
        Collection<QueryHeader> queryHeaders = Collections.singleton(mock(QueryHeader.class));
        queryHeaderBuilder.appendQueryResultProtocolAttributes(queryHeaders, queryResult);
        verify(queryHeaderBuilder).appendProtocolAttributes(queryHeaders, resultSet);
    }
    
    @Test
    void assertAppendQueryResultProtocolAttributesWithoutJDBCResultSet() throws SQLException {
        QueryHeaderBuilder queryHeaderBuilder = mock(QueryHeaderBuilder.class, CALLS_REAL_METHODS);
        QueryResult queryResult = mock(QueryResult.class);
        queryHeaderBuilder.appendQueryResultProtocolAttributes(Collections.emptyList(), queryResult);
        verify(queryHeaderBuilder, never()).appendProtocolAttributes(anyCollection(), any());
    }
}
