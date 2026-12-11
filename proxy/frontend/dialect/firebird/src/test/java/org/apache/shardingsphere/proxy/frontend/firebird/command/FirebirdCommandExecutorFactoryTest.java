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

package org.apache.shardingsphere.proxy.frontend.firebird.command;

import org.apache.shardingsphere.database.protocol.firebird.constant.FirebirdConstant;
import org.apache.shardingsphere.database.protocol.firebird.constant.protocol.FirebirdProtocolVersion;
import org.apache.shardingsphere.database.protocol.firebird.packet.batches.create.FirebirdBatchCreateCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.batches.execute.FirebirdBatchExecuteCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.batches.messages.FirebirdBatchMessageCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.blobs.open.FirebirdBlobCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.blobs.seek.FirebirdSeekBlobCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.blobs.segments.FirebirdSegmentCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdCommandPacketFactory;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdCommandPacketType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdSingleHandleCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.ping.FirebirdEmptyCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.commonrequests.FirebirdInfoCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.commonresponses.generic.FirebirdGenericResponsePacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.statements.execute.FirebirdExecuteStatementPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.statements.fetch.FirebirdFetchStatementPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.statements.free.FirebirdFreeStatementPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.statements.prepare.FirebirdPrepareStatementPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.transactions.start.FirebirdStartTransactionPacket;
import org.apache.shardingsphere.database.protocol.firebird.payload.FirebirdPacketPayload;
import org.apache.shardingsphere.database.protocol.packet.command.CommandPacket;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.frontend.command.executor.CommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.batches.cancel.FirebirdBatchCancelCommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.batches.create.FirebirdBatchCreateCommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.batches.execute.FirebirdBatchExecuteCommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.batches.messages.FirebirdBatchMessageCommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.batches.release.FirebirdBatchReleaseCommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.blobs.end.FirebirdEndBlobCommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.blobs.open.FirebirdOpenBlobCommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.blobs.seek.FirebirdSeekBlobCommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.blobs.segments.FirebirdGetSegmentCommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.blobs.segments.FirebirdPutSegmentCommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.info.FirebirdInfoCommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.ping.FirebirdPingConnectionCommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.statements.allocate.FirebirdAllocateStatementCommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.statements.execute.FirebirdExecuteStatementCommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.statements.fetch.FirebirdFetchCommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.statements.free.FirebirdEndStatementCommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.statements.prepare.FirebirdPrepareStatementCommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.transactions.end.FirebirdEndTransactionCommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.transactions.start.FirebirdStartTransactionCommandExecutor;
import org.firebirdsql.gds.ISCConstants;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.sql.SQLException;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FirebirdCommandExecutorFactoryTest {
    
    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ConnectionSession connectionSession;
    
    @Mock
    private FirebirdPacketPayload payload;
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("newInstanceArguments")
    void assertNewInstance(final String name, final FirebirdCommandPacketType commandPacketType, final Class<? extends CommandPacket> commandPacketClass,
                           final Class<? extends CommandExecutor> expectedExecutorClass) {
        assertThat(FirebirdCommandExecutorFactory.newInstance(commandPacketType, mock(commandPacketClass), connectionSession), isA(expectedExecutorClass));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("singleHandleArguments")
    void assertNewInstanceFromPacketFactory(final String name, final FirebirdCommandPacketType commandPacketType, final Class<? extends CommandExecutor> expectedExecutorClass) {
        CommandPacket packet = FirebirdCommandPacketFactory.newInstance(commandPacketType, payload, FirebirdProtocolVersion.PROTOCOL_VERSION13, 1);
        assertThat(packet, isA(FirebirdSingleHandleCommandPacket.class));
        assertThat(FirebirdCommandExecutorFactory.newInstance(commandPacketType, packet, connectionSession), isA(expectedExecutorClass));
    }
    
    @Test
    void assertNewInstanceWithDetachedDatabase() throws SQLException {
        when(connectionSession.getAttributeMap().attr(FirebirdConstant.DATABASE_DETACHED).get()).thenReturn(true);
        CommandExecutor executor = FirebirdCommandExecutorFactory.newInstance(FirebirdCommandPacketType.PING, mock(FirebirdEmptyCommandPacket.class), connectionSession);
        FirebirdGenericResponsePacket actual = (FirebirdGenericResponsePacket) executor.execute().iterator().next();
        assertThat(actual.getErrorCode(), is(ISCConstants.isc_bad_db_handle));
    }
    
    private static Stream<Arguments> newInstanceArguments() {
        return Stream.of(
                Arguments.of("ping", FirebirdCommandPacketType.PING, FirebirdEmptyCommandPacket.class, FirebirdPingConnectionCommandExecutor.class),
                Arguments.of("info_database", FirebirdCommandPacketType.INFO_DATABASE, FirebirdInfoCommandPacket.class, FirebirdInfoCommandExecutor.class),
                Arguments.of("info_blob", FirebirdCommandPacketType.INFO_BLOB, FirebirdInfoCommandPacket.class, FirebirdInfoCommandExecutor.class),
                Arguments.of("transaction", FirebirdCommandPacketType.TRANSACTION, FirebirdStartTransactionPacket.class, FirebirdStartTransactionCommandExecutor.class),
                Arguments.of("create_blob", FirebirdCommandPacketType.CREATE_BLOB, FirebirdBlobCommandPacket.class, FirebirdOpenBlobCommandExecutor.class),
                Arguments.of("create_blob2", FirebirdCommandPacketType.CREATE_BLOB2, FirebirdBlobCommandPacket.class, FirebirdOpenBlobCommandExecutor.class),
                Arguments.of("open_blob", FirebirdCommandPacketType.OPEN_BLOB, FirebirdBlobCommandPacket.class, FirebirdOpenBlobCommandExecutor.class),
                Arguments.of("open_blob2", FirebirdCommandPacketType.OPEN_BLOB2, FirebirdBlobCommandPacket.class, FirebirdOpenBlobCommandExecutor.class),
                Arguments.of("get_blob_segment", FirebirdCommandPacketType.GET_SEGMENT, FirebirdSegmentCommandPacket.class, FirebirdGetSegmentCommandExecutor.class),
                Arguments.of("put_blob_segment", FirebirdCommandPacketType.PUT_SEGMENT, FirebirdSegmentCommandPacket.class, FirebirdPutSegmentCommandExecutor.class),
                Arguments.of("batch_segments_with_blob", FirebirdCommandPacketType.BATCH_SEGMENTS, FirebirdSegmentCommandPacket.class, FirebirdPutSegmentCommandExecutor.class),
                Arguments.of("seek_blob", FirebirdCommandPacketType.SEEK_BLOB, FirebirdSeekBlobCommandPacket.class, FirebirdSeekBlobCommandExecutor.class),
                Arguments.of("cancel_blob", FirebirdCommandPacketType.CANCEL_BLOB, FirebirdSingleHandleCommandPacket.class, FirebirdEndBlobCommandExecutor.class),
                Arguments.of("close_blob", FirebirdCommandPacketType.CLOSE_BLOB, FirebirdSingleHandleCommandPacket.class, FirebirdEndBlobCommandExecutor.class),
                Arguments.of("allocate_statement", FirebirdCommandPacketType.ALLOCATE_STATEMENT, FirebirdSingleHandleCommandPacket.class, FirebirdAllocateStatementCommandExecutor.class),
                Arguments.of("prepare_statement", FirebirdCommandPacketType.PREPARE_STATEMENT, FirebirdPrepareStatementPacket.class, FirebirdPrepareStatementCommandExecutor.class),
                Arguments.of("execute_statement", FirebirdCommandPacketType.EXECUTE, FirebirdExecuteStatementPacket.class, FirebirdExecuteStatementCommandExecutor.class),
                Arguments.of("fetch", FirebirdCommandPacketType.FETCH, FirebirdFetchStatementPacket.class, FirebirdFetchCommandExecutor.class),
                Arguments.of("info_s_q_l", FirebirdCommandPacketType.INFO_SQL, FirebirdInfoCommandPacket.class, FirebirdInfoCommandExecutor.class),
                Arguments.of("commit", FirebirdCommandPacketType.COMMIT, FirebirdSingleHandleCommandPacket.class, FirebirdEndTransactionCommandExecutor.class),
                Arguments.of("rollback", FirebirdCommandPacketType.ROLLBACK, FirebirdSingleHandleCommandPacket.class, FirebirdEndTransactionCommandExecutor.class),
                Arguments.of("batch_create", FirebirdCommandPacketType.BATCH_CREATE, FirebirdBatchCreateCommandPacket.class, FirebirdBatchCreateCommandExecutor.class),
                Arguments.of("batch_message", FirebirdCommandPacketType.BATCH_MSG, FirebirdBatchMessageCommandPacket.class, FirebirdBatchMessageCommandExecutor.class),
                Arguments.of("batch_execute", FirebirdCommandPacketType.BATCH_EXEC, FirebirdBatchExecuteCommandPacket.class, FirebirdBatchExecuteCommandExecutor.class),
                Arguments.of("batch_release", FirebirdCommandPacketType.BATCH_RLS, FirebirdSingleHandleCommandPacket.class, FirebirdBatchReleaseCommandExecutor.class),
                Arguments.of("batch_cancel", FirebirdCommandPacketType.BATCH_CANCEL, FirebirdSingleHandleCommandPacket.class, FirebirdBatchCancelCommandExecutor.class),
                Arguments.of("free_statement", FirebirdCommandPacketType.FREE_STATEMENT, FirebirdFreeStatementPacket.class, FirebirdEndStatementCommandExecutor.class),
                Arguments.of("unsupported_command", FirebirdCommandPacketType.VOID, CommandPacket.class, FirebirdUnsupportedCommandExecutor.class));
    }
    
    private static Stream<Arguments> singleHandleArguments() {
        return Stream.of(
                Arguments.of("commit", FirebirdCommandPacketType.COMMIT, FirebirdEndTransactionCommandExecutor.class),
                Arguments.of("rollback", FirebirdCommandPacketType.ROLLBACK, FirebirdEndTransactionCommandExecutor.class),
                Arguments.of("cancel_blob", FirebirdCommandPacketType.CANCEL_BLOB, FirebirdEndBlobCommandExecutor.class),
                Arguments.of("close_blob", FirebirdCommandPacketType.CLOSE_BLOB, FirebirdEndBlobCommandExecutor.class),
                Arguments.of("allocate_statement", FirebirdCommandPacketType.ALLOCATE_STATEMENT, FirebirdAllocateStatementCommandExecutor.class));
    }
}
