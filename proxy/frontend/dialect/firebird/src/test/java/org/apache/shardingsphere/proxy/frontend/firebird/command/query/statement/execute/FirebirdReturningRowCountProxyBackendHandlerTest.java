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

package org.apache.shardingsphere.proxy.frontend.firebird.command.query.statement.execute;

import org.apache.shardingsphere.proxy.backend.handler.ProxyBackendHandler;
import org.apache.shardingsphere.proxy.backend.response.data.QueryResponseRow;
import org.apache.shardingsphere.proxy.backend.response.header.ResponseHeader;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.FirebirdServerPreparedStatement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.sql.SQLException;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FirebirdReturningRowCountProxyBackendHandlerTest {
    
    @Mock
    private ProxyBackendHandler delegate;
    
    @Mock
    private FirebirdServerPreparedStatement preparedStatement;
    
    @Mock
    private ResponseHeader responseHeader;
    
    @Mock
    private QueryResponseRow queryResponseRow;
    
    @InjectMocks
    private FirebirdReturningRowCountProxyBackendHandler handler;
    
    @Test
    void assertExecute() throws SQLException {
        when(delegate.execute()).thenReturn(responseHeader);
        assertThat(handler.execute(), is(responseHeader));
    }
    
    @Test
    void assertNextIncrementsAffectedRows() throws SQLException {
        when(delegate.next()).thenReturn(true);
        when(preparedStatement.getAffectedRows()).thenReturn(3L);
        assertTrue(handler.next());
        verify(preparedStatement).setAffectedRows(4L);
    }
    
    @Test
    void assertNextWithoutRowDoesNotIncrementAffectedRows() throws SQLException {
        when(delegate.next()).thenReturn(false);
        assertFalse(handler.next());
        verifyNoInteractions(preparedStatement);
    }
    
    @Test
    void assertGetRowData() throws SQLException {
        when(delegate.getRowData()).thenReturn(queryResponseRow);
        assertThat(handler.getRowData(), is(queryResponseRow));
    }
    
    @Test
    void assertClose() throws SQLException {
        handler.close();
        verify(delegate).close();
    }
}
