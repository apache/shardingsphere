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

package org.apache.shardingsphere.proxy.frontend.firebird.command.databases.end;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.util.DefaultAttributeMap;
import org.apache.shardingsphere.database.protocol.firebird.constant.FirebirdConstant;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdCommandPacketType;
import org.apache.shardingsphere.database.protocol.firebird.packet.commonresponses.generic.FirebirdGenericResponsePacket;
import org.apache.shardingsphere.database.protocol.firebird.payload.FirebirdPacketPayload;
import org.apache.shardingsphere.database.protocol.packet.DatabasePacket;
import org.apache.shardingsphere.proxy.backend.connector.ProxyDatabaseConnectionManager;
import org.apache.shardingsphere.proxy.backend.exception.BackendConnectionException;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.frontend.firebird.command.transactions.FirebirdTransactionIdGenerator;
import org.apache.shardingsphere.proxy.frontend.firebird.establishingconnection.FirebirdConnectionResourceManager;
import org.apache.shardingsphere.test.infra.framework.extension.mock.AutoMockExtension;
import org.apache.shardingsphere.test.infra.framework.extension.mock.StaticMockSettings;
import org.firebirdsql.gds.ISCConstants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.Collection;
import java.util.Collections;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(AutoMockExtension.class)
@StaticMockSettings({FirebirdTransactionIdGenerator.class, FirebirdConnectionResourceManager.class})
class FirebirdEndDatabaseCommandExecutorTest {
    
    @BeforeEach
    void setUp() {
        FirebirdTransactionIdGenerator transactionIdGenerator = mock(FirebirdTransactionIdGenerator.class);
        FirebirdConnectionResourceManager resourceManager = mock(FirebirdConnectionResourceManager.class);
        when(FirebirdTransactionIdGenerator.getInstance()).thenReturn(transactionIdGenerator);
        when(FirebirdConnectionResourceManager.getInstance()).thenReturn(resourceManager);
    }
    
    @Test
    void assertExecute() throws Exception {
        ConnectionSession connectionSession = mock(ConnectionSession.class, RETURNS_DEEP_STUBS);
        DefaultAttributeMap attributes = new DefaultAttributeMap();
        when(connectionSession.getAttributeMap()).thenReturn(attributes);
        when(connectionSession.getConnectionId()).thenReturn(1);
        Collection<DatabasePacket> actual = new FirebirdEndDatabaseCommandExecutor(connectionSession).execute();
        assertTrue(attributes.attr(FirebirdConstant.DATABASE_DETACHED).get());
        verify(connectionSession.getDatabaseConnectionManager()).closeExecutionResources();
        verify(FirebirdConnectionResourceManager.getInstance()).releaseAttachmentResources(1);
        verify(connectionSession.getServerPreparedStatementRegistry()).clear();
        verify(connectionSession.getConnectionContext()).close();
        assertThat(actual.size(), is(1));
        ByteBuf buffer = Unpooled.buffer();
        try {
            actual.iterator().next().write(new FirebirdPacketPayload(buffer, StandardCharsets.UTF_8));
            assertThat(buffer.readInt(), is(FirebirdCommandPacketType.RESPONSE.getValue()));
            assertThat(buffer.readInt(), is(0));
            assertThat(buffer.readLong(), is(0L));
            assertThat(buffer.readInt(), is(0));
            assertThat(buffer.readInt(), is(ISCConstants.isc_arg_end));
            assertThat(buffer.readableBytes(), is(0));
        } finally {
            buffer.release();
        }
    }
    
    @Test
    void assertExecuteWithOpenTransaction() throws Exception {
        ConnectionSession connectionSession = mock(ConnectionSession.class, RETURNS_DEEP_STUBS);
        DefaultAttributeMap attributes = new DefaultAttributeMap();
        when(connectionSession.getAttributeMap()).thenReturn(attributes);
        when(connectionSession.getConnectionId()).thenReturn(1);
        when(FirebirdTransactionIdGenerator.getInstance().hasActiveTransaction(1)).thenReturn(true);
        FirebirdGenericResponsePacket actual = (FirebirdGenericResponsePacket) new FirebirdEndDatabaseCommandExecutor(connectionSession).execute().iterator().next();
        assertThat(actual.getErrorCode(), is(ISCConstants.isc_open_trans));
        assertNull(attributes.attr(FirebirdConstant.DATABASE_DETACHED).get());
        verify(connectionSession.getDatabaseConnectionManager(), never()).closeExecutionResources();
        verify(FirebirdConnectionResourceManager.getInstance(), never()).releaseAttachmentResources(1);
    }
    
    @Test
    void assertExecuteRetryAfterBackendCloseFailure() throws Exception {
        ConnectionSession connectionSession = mock(ConnectionSession.class, RETURNS_DEEP_STUBS);
        DefaultAttributeMap attributes = new DefaultAttributeMap();
        when(connectionSession.getAttributeMap()).thenReturn(attributes);
        when(connectionSession.getConnectionId()).thenReturn(1);
        SQLException closeError = new SQLException("invalid database handle (no active connection)", "08003", ISCConstants.isc_bad_db_handle);
        ProxyDatabaseConnectionManager databaseConnectionManager = connectionSession.getDatabaseConnectionManager();
        doThrow(new BackendConnectionException(Collections.singleton(closeError))).doNothing().when(databaseConnectionManager).closeExecutionResources();
        FirebirdGenericResponsePacket actual = (FirebirdGenericResponsePacket) new FirebirdEndDatabaseCommandExecutor(connectionSession).execute().iterator().next();
        assertThat(actual.getErrorCode(), is(ISCConstants.isc_bad_db_handle));
        assertNull(attributes.attr(FirebirdConstant.DATABASE_DETACHED).get());
        verify(FirebirdConnectionResourceManager.getInstance(), never()).releaseAttachmentResources(1);
        verify(connectionSession.getServerPreparedStatementRegistry(), never()).clear();
        verify(connectionSession.getConnectionContext(), never()).close();
        FirebirdGenericResponsePacket actualRetry = (FirebirdGenericResponsePacket) new FirebirdEndDatabaseCommandExecutor(connectionSession).execute().iterator().next();
        assertThat(actualRetry.getErrorCode(), is(-1));
        assertTrue(attributes.attr(FirebirdConstant.DATABASE_DETACHED).get());
        verify(FirebirdConnectionResourceManager.getInstance()).releaseAttachmentResources(1);
    }
}
