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

package org.apache.shardingsphere.proxy.frontend.firebird.command.query.batch;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidBatchHandleException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidSegstrIdException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidTransactionHandleException;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.FirebirdBinaryColumnType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdBatchColumnDescriptor;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdBatchCreateCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdBatchExecuteCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdBatchRegistry;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdBatchStatement;
import org.apache.shardingsphere.database.protocol.firebird.packet.generic.FirebirdBatchCompletionStateResponse;
import org.apache.shardingsphere.database.protocol.firebird.packet.generic.FirebirdBatchCompletionStateResponse.DetailedError;
import org.apache.shardingsphere.database.protocol.packet.DatabasePacket;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.FirebirdServerPreparedStatement;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob.FirebirdBlobContentResolver;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.transaction.FirebirdTransactionIdGenerator;
import org.apache.shardingsphere.test.infra.framework.extension.mock.AutoMockExtension;
import org.apache.shardingsphere.test.infra.framework.extension.mock.StaticMockSettings;
import org.firebirdsql.gds.BlrConstants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.mockito.internal.configuration.plugins.Plugins;
import org.mockito.junit.jupiter.MockitoExtension;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FirebirdBatchExecuteCommandExecutorTest {
    
    private static final int CONNECTION_ID = 3;
    
    private static final int STATEMENT_ID = 33;
    
    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ConnectionSession connectionSession;
    
    @Mock
    private FirebirdBatchExecuteCommandPacket packet;
    
    @Mock
    private FirebirdBatchCreateCommandPacket createPacket;
    
    @Mock
    private FirebirdBatchRegistry batchRegistry;
    
    @Mock
    private FirebirdBatchStatement batchStatement;
    
    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private FirebirdServerPreparedStatement preparedStatement;
    
    private int transactionId;
    
    @BeforeEach
    void setUp() {
        FirebirdTransactionIdGenerator.getInstance().registerConnection(CONNECTION_ID);
        transactionId = FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID);
    }
    
    @AfterEach
    void tearDown() {
        FirebirdTransactionIdGenerator.getInstance().unregisterConnection(CONNECTION_ID);
    }
    
    @Test
    void assertExecuteWithoutRecordCounts() throws ReflectiveOperationException, SQLException {
        when(connectionSession.getConnectionId()).thenReturn(CONNECTION_ID);
        when(packet.getStatementHandle()).thenReturn(STATEMENT_ID);
        when(packet.getTransactionHandle()).thenReturn(transactionId);
        when(batchStatement.getStatementHandle()).thenReturn(STATEMENT_ID);
        when(batchStatement.getParameterValues()).thenReturn(Arrays.asList(Arrays.asList(1, "foo_1"), Arrays.asList(2, "foo_2")));
        when(connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(STATEMENT_ID)).thenReturn(preparedStatement);
        when(batchRegistry.getBatchStatement(CONNECTION_ID, STATEMENT_ID)).thenReturn(batchStatement);
        try (
                MockedStatic<FirebirdBatchRegistry> mockedRegistry = mockStatic(FirebirdBatchRegistry.class);
                MockedConstruction<FirebirdBatchedStatementsExecutor> ignored = mockConstruction(FirebirdBatchedStatementsExecutor.class,
                        (mock, context) -> when(mock.executeBatch()).thenReturn(new FirebirdBatchCompletion(2, new int[]{5, 5})))) {
            mockedRegistry.when(FirebirdBatchRegistry::getInstance).thenReturn(batchRegistry);
            Collection<DatabasePacket> actual = new FirebirdBatchExecuteCommandExecutor(packet, connectionSession).execute();
            assertThat(actual.size(), is(1));
            FirebirdBatchCompletionStateResponse actualResponse = (FirebirdBatchCompletionStateResponse) actual.iterator().next();
            assertThat(actualResponse, isA(FirebirdBatchCompletionStateResponse.class));
            assertThat(getRecordsCount(actualResponse), is(2L));
            assertThat(getUpdateCounts(actualResponse), is(new int[0]));
            verify(batchRegistry).getBatchStatement(CONNECTION_ID, STATEMENT_ID);
            verify(connectionSession.getServerPreparedStatementRegistry()).getPreparedStatement(STATEMENT_ID);
            verify(batchStatement).reset();
        }
    }
    
    @Test
    void assertExecuteWithRecordCounts() throws ReflectiveOperationException, SQLException {
        when(connectionSession.getConnectionId()).thenReturn(CONNECTION_ID);
        when(packet.getStatementHandle()).thenReturn(STATEMENT_ID);
        when(packet.getTransactionHandle()).thenReturn(transactionId);
        when(batchStatement.getStatementHandle()).thenReturn(STATEMENT_ID);
        when(batchStatement.isRecordCounts()).thenReturn(true);
        when(batchStatement.getParameterValues()).thenReturn(Arrays.asList(Arrays.asList(1, "foo_1"), Arrays.asList(2, "foo_2")));
        when(connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(STATEMENT_ID)).thenReturn(preparedStatement);
        when(batchRegistry.getBatchStatement(CONNECTION_ID, STATEMENT_ID)).thenReturn(batchStatement);
        try (
                MockedStatic<FirebirdBatchRegistry> mockedRegistry = mockStatic(FirebirdBatchRegistry.class);
                MockedConstruction<FirebirdBatchedStatementsExecutor> ignored = mockConstruction(FirebirdBatchedStatementsExecutor.class,
                        (mock, context) -> when(mock.executeBatch()).thenReturn(new FirebirdBatchCompletion(2, new int[]{5, 5})))) {
            mockedRegistry.when(FirebirdBatchRegistry::getInstance).thenReturn(batchRegistry);
            FirebirdBatchCompletionStateResponse actual = (FirebirdBatchCompletionStateResponse) new FirebirdBatchExecuteCommandExecutor(packet, connectionSession).execute().iterator().next();
            assertThat(getRecordsCount(actual), is(2L));
            assertThat(getUpdateCounts(actual), is(new int[]{5, 5}));
            verify(batchStatement).reset();
        }
    }
    
    @Test
    void assertExecuteEmptyBatch() throws ReflectiveOperationException, SQLException {
        when(connectionSession.getConnectionId()).thenReturn(CONNECTION_ID);
        when(packet.getStatementHandle()).thenReturn(STATEMENT_ID);
        when(packet.getTransactionHandle()).thenReturn(transactionId);
        when(createPacket.getStatementHandle()).thenReturn(STATEMENT_ID);
        when(createPacket.getBatchBlr()).thenReturn(createBatchBlr());
        when(createPacket.getBatchMessageLength()).thenReturn(6L);
        when(createPacket.getBatchParametersBuffer()).thenReturn(Unpooled.EMPTY_BUFFER);
        when(connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(STATEMENT_ID)).thenReturn(preparedStatement);
        FirebirdBatchRegistry.getInstance().registerConnection(CONNECTION_ID);
        try {
            new FirebirdBatchCreateCommandExecutor(createPacket, connectionSession).execute();
            clearInvocations(connectionSession.getServerPreparedStatementRegistry());
            FirebirdBatchCompletionStateResponse actual = (FirebirdBatchCompletionStateResponse) new FirebirdBatchExecuteCommandExecutor(packet, connectionSession).execute().iterator().next();
            assertThat(getRecordsCount(actual), is(0L));
            assertThat(getUpdateCounts(actual), is(new int[0]));
            verify(connectionSession.getServerPreparedStatementRegistry(), never()).getPreparedStatement(anyInt());
        } finally {
            FirebirdBatchRegistry.getInstance().unregisterConnection(CONNECTION_ID);
        }
    }
    
    @Test
    void assertExecuteWithFailedMessage() throws ReflectiveOperationException, SQLException {
        when(connectionSession.getConnectionId()).thenReturn(CONNECTION_ID);
        when(packet.getStatementHandle()).thenReturn(STATEMENT_ID);
        when(packet.getTransactionHandle()).thenReturn(transactionId);
        when(batchStatement.getStatementHandle()).thenReturn(STATEMENT_ID);
        when(batchStatement.isRecordCounts()).thenReturn(true);
        when(batchStatement.getParameterValues()).thenReturn(Arrays.asList(Arrays.asList(1, "foo_1"), Arrays.asList(2, "foo_2"), Arrays.asList(3, "foo_3")));
        when(connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(STATEMENT_ID)).thenReturn(preparedStatement);
        when(batchRegistry.getBatchStatement(CONNECTION_ID, STATEMENT_ID)).thenReturn(batchStatement);
        SQLException failureCause = new SQLException("violation of PRIMARY or UNIQUE KEY constraint", "23000", 335544665);
        FirebirdBatchCompletion completion = new FirebirdBatchCompletion(
                2, new int[]{1, FirebirdBatchCompletion.EXECUTE_FAILED}, Collections.singletonList(new FirebirdBatchCompletion.Failure(1, failureCause)));
        try (
                MockedStatic<FirebirdBatchRegistry> mockedRegistry = mockStatic(FirebirdBatchRegistry.class);
                MockedConstruction<FirebirdBatchedStatementsExecutor> ignored = mockConstruction(FirebirdBatchedStatementsExecutor.class,
                        (mock, context) -> when(mock.executeBatch()).thenReturn(completion))) {
            mockedRegistry.when(FirebirdBatchRegistry::getInstance).thenReturn(batchRegistry);
            FirebirdBatchCompletionStateResponse actual = (FirebirdBatchCompletionStateResponse) new FirebirdBatchExecuteCommandExecutor(packet, connectionSession).execute().iterator().next();
            assertThat(getRecordsCount(actual), is(2L));
            assertThat(getUpdateCounts(actual), is(new int[]{1, FirebirdBatchCompletion.EXECUTE_FAILED}));
            List<DetailedError> detailedErrors = getDetailedErrors(actual);
            assertThat(detailedErrors.size(), is(1));
            assertThat(detailedErrors.get(0).getElement(), is(1));
            verify(batchStatement).reset();
        }
    }
    
    @Test
    void assertExecuteWithFailedMessageWithoutRecordCounts() throws ReflectiveOperationException, SQLException {
        when(connectionSession.getConnectionId()).thenReturn(CONNECTION_ID);
        when(packet.getStatementHandle()).thenReturn(STATEMENT_ID);
        when(packet.getTransactionHandle()).thenReturn(transactionId);
        when(batchStatement.getStatementHandle()).thenReturn(STATEMENT_ID);
        when(batchStatement.getParameterValues()).thenReturn(Arrays.asList(Arrays.asList(1, "foo_1"), Arrays.asList(2, "foo_2")));
        when(connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(STATEMENT_ID)).thenReturn(preparedStatement);
        when(batchRegistry.getBatchStatement(CONNECTION_ID, STATEMENT_ID)).thenReturn(batchStatement);
        SQLException failureCause = new SQLException("violation", "23000", 335544665);
        FirebirdBatchCompletion completion = new FirebirdBatchCompletion(
                1, new int[]{FirebirdBatchCompletion.EXECUTE_FAILED}, Collections.singletonList(new FirebirdBatchCompletion.Failure(0, failureCause)));
        try (
                MockedStatic<FirebirdBatchRegistry> mockedRegistry = mockStatic(FirebirdBatchRegistry.class);
                MockedConstruction<FirebirdBatchedStatementsExecutor> ignored = mockConstruction(FirebirdBatchedStatementsExecutor.class,
                        (mock, context) -> when(mock.executeBatch()).thenReturn(completion))) {
            mockedRegistry.when(FirebirdBatchRegistry::getInstance).thenReturn(batchRegistry);
            FirebirdBatchCompletionStateResponse actual = (FirebirdBatchCompletionStateResponse) new FirebirdBatchExecuteCommandExecutor(packet, connectionSession).execute().iterator().next();
            assertThat(getRecordsCount(actual), is(1L));
            assertThat(getUpdateCounts(actual), is(new int[0]));
            List<DetailedError> detailedErrors = getDetailedErrors(actual);
            assertThat(detailedErrors.size(), is(1));
            assertThat(detailedErrors.get(0).getElement(), is(0));
            verify(batchStatement).reset();
        }
    }
    
    @Test
    void assertExecuteWhenBatchExecutionFailed() {
        when(connectionSession.getConnectionId()).thenReturn(CONNECTION_ID);
        when(packet.getStatementHandle()).thenReturn(STATEMENT_ID);
        when(packet.getTransactionHandle()).thenReturn(transactionId);
        when(batchStatement.getStatementHandle()).thenReturn(STATEMENT_ID);
        when(batchStatement.getParameterValues()).thenReturn(Collections.singletonList(Collections.singletonList("foo_value")));
        when(connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(STATEMENT_ID)).thenReturn(preparedStatement);
        when(batchRegistry.getBatchStatement(CONNECTION_ID, STATEMENT_ID)).thenReturn(batchStatement);
        SQLException expected = new SQLException("batch execution failed");
        try (
                MockedStatic<FirebirdBatchRegistry> mockedRegistry = mockStatic(FirebirdBatchRegistry.class);
                MockedConstruction<FirebirdBatchedStatementsExecutor> ignored = mockConstruction(FirebirdBatchedStatementsExecutor.class,
                        (mock, context) -> when(mock.executeBatch()).thenThrow(expected))) {
            mockedRegistry.when(FirebirdBatchRegistry::getInstance).thenReturn(batchRegistry);
            SQLException actual = assertThrows(SQLException.class, () -> new FirebirdBatchExecuteCommandExecutor(packet, connectionSession).execute());
            assertThat(actual, is(expected));
            verify(batchStatement, never()).reset();
        }
    }
    
    @Test
    void assertExecuteWithNoBatchStatement() {
        when(connectionSession.getConnectionId()).thenReturn(CONNECTION_ID);
        when(packet.getStatementHandle()).thenReturn(STATEMENT_ID);
        when(batchRegistry.getBatchStatement(CONNECTION_ID, STATEMENT_ID)).thenReturn(null);
        try (MockedStatic<FirebirdBatchRegistry> mockedRegistry = mockStatic(FirebirdBatchRegistry.class)) {
            mockedRegistry.when(FirebirdBatchRegistry::getInstance).thenReturn(batchRegistry);
            FirebirdBatchExecuteCommandExecutor executor = new FirebirdBatchExecuteCommandExecutor(packet, connectionSession);
            assertThrows(InvalidBatchHandleException.class, executor::execute);
            verify(batchRegistry).getBatchStatement(CONNECTION_ID, STATEMENT_ID);
            verify(connectionSession.getServerPreparedStatementRegistry(), never()).getPreparedStatement(anyInt());
        }
    }
    
    @Test
    void assertExecuteWithClosedTransactionHandle() {
        when(connectionSession.getConnectionId()).thenReturn(CONNECTION_ID);
        when(packet.getStatementHandle()).thenReturn(STATEMENT_ID);
        when(packet.getTransactionHandle()).thenReturn(transactionId);
        when(batchRegistry.getBatchStatement(CONNECTION_ID, STATEMENT_ID)).thenReturn(batchStatement);
        FirebirdTransactionIdGenerator.getInstance().closeTransaction(CONNECTION_ID, transactionId);
        FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID);
        try (MockedStatic<FirebirdBatchRegistry> mockedRegistry = mockStatic(FirebirdBatchRegistry.class)) {
            mockedRegistry.when(FirebirdBatchRegistry::getInstance).thenReturn(batchRegistry);
            FirebirdBatchExecuteCommandExecutor executor = new FirebirdBatchExecuteCommandExecutor(packet, connectionSession);
            assertThrows(InvalidTransactionHandleException.class, executor::execute);
            verify(connectionSession.getServerPreparedStatementRegistry(), never()).getPreparedStatement(anyInt());
        }
    }
    
    private long getRecordsCount(final FirebirdBatchCompletionStateResponse response) throws ReflectiveOperationException {
        return (Long) Plugins.getMemberAccessor().get(FirebirdBatchCompletionStateResponse.class.getDeclaredField("recordsCount"), response);
    }
    
    private int[] getUpdateCounts(final FirebirdBatchCompletionStateResponse response) throws ReflectiveOperationException {
        return (int[]) Plugins.getMemberAccessor().get(FirebirdBatchCompletionStateResponse.class.getDeclaredField("updateCounts"), response);
    }
    
    private ByteBuf createBatchBlr() {
        return Unpooled.wrappedBuffer(new byte[]{
                (byte) BlrConstants.blr_version5, (byte) BlrConstants.blr_begin, (byte) BlrConstants.blr_message, 0,
                2, 0, (byte) BlrConstants.blr_long, 0, (byte) BlrConstants.blr_short, 0, (byte) BlrConstants.blr_end, (byte) BlrConstants.blr_eoc});
    }
    
    @SuppressWarnings("unchecked")
    private List<DetailedError> getDetailedErrors(final FirebirdBatchCompletionStateResponse response) throws ReflectiveOperationException {
        return (List<DetailedError>) Plugins.getMemberAccessor().get(FirebirdBatchCompletionStateResponse.class.getDeclaredField("detailedErrors"), response);
    }
    
    @Nested
    @ExtendWith(AutoMockExtension.class)
    @StaticMockSettings({FirebirdBatchRegistry.class, FirebirdBlobContentResolver.class})
    class BlobParameters {
        
        @BeforeEach
        void setUpBlobBatch() {
            when(connectionSession.getConnectionId()).thenReturn(CONNECTION_ID);
            when(packet.getStatementHandle()).thenReturn(STATEMENT_ID);
            when(packet.getTransactionHandle()).thenReturn(transactionId);
            when(FirebirdBatchRegistry.getInstance().getBatchStatement(CONNECTION_ID, STATEMENT_ID)).thenReturn(batchStatement);
            when(batchStatement.getStatementHandle()).thenReturn(STATEMENT_ID);
            when(batchStatement.getColumnDescriptors()).thenReturn(Arrays.asList(new FirebirdBatchColumnDescriptor(FirebirdBinaryColumnType.INT64, Long.BYTES, 0, 0),
                    new FirebirdBatchColumnDescriptor(FirebirdBinaryColumnType.BLOB, Long.BYTES, 0, 12)));
            when(connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(STATEMENT_ID)).thenReturn(preparedStatement);
        }
        
        @Test
        @SuppressWarnings("unchecked")
        void assertExecuteWithBlobParameters() throws SQLException {
            when(batchStatement.getParameterValues()).thenReturn(Arrays.asList(Arrays.asList(11L, 11L), Arrays.asList(12L, null), Arrays.asList(13L, 0L)));
            byte[] expected = {1, 2, 3};
            when(FirebirdBlobContentResolver.resolve(CONNECTION_ID, transactionId, 11L)).thenReturn(expected);
            when(FirebirdBlobContentResolver.resolve(CONNECTION_ID, transactionId, 0L)).thenReturn(new byte[0]);
            List<List<Object>> actual = new ArrayList<>(3);
            try (MockedConstruction<FirebirdBatchedStatementsExecutor> ignored = mockConstruction(FirebirdBatchedStatementsExecutor.class, (mock, context) -> {
                actual.addAll((List<List<Object>>) context.arguments().get(2));
                when(mock.executeBatch()).thenReturn(new FirebirdBatchCompletion(3, new int[]{1, 1, 1}));
            })) {
                new FirebirdBatchExecuteCommandExecutor(packet, connectionSession).execute();
            }
            assertThat(actual.size(), is(3));
            assertThat(actual.get(0).get(0), is(11L));
            assertThat(actual.get(0).get(1), is(expected));
            assertNull(actual.get(1).get(1));
            assertThat(actual.get(2).get(1), is(new byte[0]));
            verify(batchStatement).reset();
        }
        
        @Test
        void assertExecuteWithInvalidBlobPreservesBatch() {
            List<Object> firstRow = Arrays.asList(1L, 11L);
            when(batchStatement.getParameterValues()).thenReturn(Arrays.asList(firstRow, Arrays.asList(2L, 12L)));
            when(FirebirdBlobContentResolver.resolve(CONNECTION_ID, transactionId, 11L)).thenReturn(new byte[]{1, 2});
            when(FirebirdBlobContentResolver.resolve(CONNECTION_ID, transactionId, 12L)).thenThrow(new InvalidSegstrIdException(12L));
            assertThrows(InvalidSegstrIdException.class, () -> new FirebirdBatchExecuteCommandExecutor(packet, connectionSession).execute());
            assertThat(firstRow.get(1), is(11L));
            verify(batchStatement, never()).reset();
        }
    }
}
