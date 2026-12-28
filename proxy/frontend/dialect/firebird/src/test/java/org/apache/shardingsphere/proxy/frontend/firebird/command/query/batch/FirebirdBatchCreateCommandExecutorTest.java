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
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.exception.core.exception.protocol.DatabaseProtocolException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.BatchAlreadyOpenedException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.BatchParametersRequiredException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidBatchMessageFormatException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidBatchParameterVersionException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidBatchStatementTypeException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidStatementHandleException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.UnpreparedStatementException;
import org.apache.shardingsphere.database.protocol.firebird.err.FirebirdErrorPacketFactory;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.FirebirdBinaryColumnType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdBatchCreateCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdBatchRegistry;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdBatchStatement;
import org.apache.shardingsphere.database.protocol.firebird.packet.generic.FirebirdGenericResponsePacket;
import org.apache.shardingsphere.database.protocol.packet.DatabasePacket;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.parser.config.SQLParserRuleConfiguration;
import org.apache.shardingsphere.parser.rule.SQLParserRule;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.FirebirdServerPreparedStatement;
import org.apache.shardingsphere.sql.parser.engine.api.CacheOption;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.ReturningSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.subquery.SubquerySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.ParameterMarkerSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.DeleteStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.InsertStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.MergeStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.UpdateStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.tcl.CommitStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.tcl.RollbackStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.tcl.SavepointStatement;
import org.firebirdsql.gds.BlrConstants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FirebirdBatchCreateCommandExecutorTest {
    
    private static final int CONNECTION_ID = 1;
    
    private static final int STATEMENT_ID = 11;
    
    private static final long DEFAULT_BUFFER_SIZE = 16L * 1024 * 1024;
    
    private static final long MAX_BUFFER_SIZE = 256L * 1024 * 1024;
    
    private static final int BATCH_VERSION_1 = 1;
    
    private static final int TAG_MULTIERROR = 1;
    
    private static final int TAG_RECORD_COUNTS = 2;
    
    private static final int TAG_BUFFER_BYTES_SIZE = 3;
    
    private static final int TAG_BLOB_POLICY = 4;
    
    private static final int BLOB_NONE = 0;
    
    private static final DatabaseType DATABASE_TYPE = TypedSPILoader.getService(DatabaseType.class, "Firebird");
    
    private static final SQLParserRule SQL_PARSER_RULE = new SQLParserRule(new SQLParserRuleConfiguration(new CacheOption(128, 1024L), new CacheOption(128, 1024L)));
    
    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ConnectionSession connectionSession;
    
    @Mock
    private FirebirdBatchCreateCommandPacket packet;
    
    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private FirebirdServerPreparedStatement preparedStatement;
    
    @AfterEach
    void tearDown() {
        FirebirdBatchRegistry.getInstance().unregisterConnection(CONNECTION_ID);
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("batchStatementArguments")
    void assertExecute(final String name, final SQLStatement sqlStatement) {
        mockPreparedStatement();
        when(preparedStatement.getSqlStatementContext().getSqlStatement()).thenReturn(sqlStatement);
        when(packet.getBatchBlr()).thenReturn(createBatchBlr());
        when(packet.getBatchMessageLength()).thenReturn(6L);
        when(packet.getBatchParametersBuffer()).thenReturn(Unpooled.EMPTY_BUFFER);
        Collection<DatabasePacket> actual = new FirebirdBatchCreateCommandExecutor(packet, connectionSession).execute();
        assertThat(actual.size(), is(1));
        DatabasePacket actualPacket = actual.iterator().next();
        assertThat(actualPacket, isA(FirebirdGenericResponsePacket.class));
        assertThat(((FirebirdGenericResponsePacket) actualPacket).getHandle(), is(STATEMENT_ID));
        FirebirdBatchStatement actualBatchStatement = FirebirdBatchRegistry.getInstance().getBatchStatement(CONNECTION_ID, STATEMENT_ID);
        assertNotNull(actualBatchStatement);
        assertThat(actualBatchStatement.getStatementHandle(), is(STATEMENT_ID));
        assertFalse(actualBatchStatement.isRecordCounts());
        assertFalse(actualBatchStatement.isMultiError());
        assertThat(actualBatchStatement.getColumnDescriptors().size(), is(1));
        assertThat(actualBatchStatement.getColumnDescriptors().get(0).getType(), is(FirebirdBinaryColumnType.LEGACY_TEXT));
        assertThat(actualBatchStatement.getColumnDescriptors().get(0).getLength(), is(4));
        assertThat(actualBatchStatement.getColumnDescriptors().get(0).getScale(), is(0));
        assertThat(actualBatchStatement.getColumnDescriptors().get(0).getOffset(), is(0));
    }
    
    private void mockPreparedStatement() {
        FirebirdBatchRegistry.getInstance().registerConnection(CONNECTION_ID);
        when(connectionSession.getConnectionId()).thenReturn(CONNECTION_ID);
        when(packet.getStatementHandle()).thenReturn(STATEMENT_ID);
        when(connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(STATEMENT_ID)).thenReturn(preparedStatement);
    }
    
    @Test
    void assertSimpleCaseParameterIndexesFollowSourceOrder() {
        SQLStatement sqlStatement = parseSQL("DELETE FROM foo_tbl WHERE id = CASE ? WHEN ? THEN ? ELSE ? END");
        List<ParameterMarkerSegment> actual = new ArrayList<>(sqlStatement.getParameterMarkers());
        assertThat(actual.size(), is(4));
        for (int i = 0; i < actual.size(); i++) {
            assertThat(actual.get(i).getParameterIndex(), is(i));
            if (i > 0) {
                assertTrue(actual.get(i).getStartIndex() > actual.get(i - 1).getStartIndex());
            }
        }
    }
    
    @Test
    void assertExecuteWithRecordCounts() {
        mockParameterizedPreparedStatement();
        when(packet.getBatchBlr()).thenReturn(createBatchBlr());
        when(packet.getBatchMessageLength()).thenReturn(6L);
        when(packet.getBatchParametersBuffer()).thenReturn(createBatchParametersBuffer(TAG_RECORD_COUNTS, 1));
        new FirebirdBatchCreateCommandExecutor(packet, connectionSession).execute();
        assertTrue(FirebirdBatchRegistry.getInstance().getBatchStatement(CONNECTION_ID, STATEMENT_ID).isRecordCounts());
    }
    
    private void mockParameterizedPreparedStatement() {
        mockPreparedStatement();
        InsertStatement sqlStatement = mock(InsertStatement.class);
        when(sqlStatement.getParameterCount()).thenReturn(1);
        when(preparedStatement.getSqlStatementContext().getSqlStatement()).thenReturn(sqlStatement);
    }
    
    @Test
    void assertExecuteWithMultiError() {
        mockParameterizedPreparedStatement();
        when(packet.getBatchBlr()).thenReturn(createBatchBlr());
        when(packet.getBatchMessageLength()).thenReturn(6L);
        when(packet.getBatchParametersBuffer()).thenReturn(createBatchParametersBuffer(TAG_MULTIERROR, 1));
        new FirebirdBatchCreateCommandExecutor(packet, connectionSession).execute();
        assertTrue(FirebirdBatchRegistry.getInstance().getBatchStatement(CONNECTION_ID, STATEMENT_ID).isMultiError());
    }
    
    @Test
    void assertExecuteWhenBatchAlreadyOpen() {
        mockPreparedStatement();
        FirebirdBatchStatement expectedBatchStatement = new FirebirdBatchStatement(STATEMENT_ID);
        FirebirdBatchRegistry.getInstance().registerBatchStatement(CONNECTION_ID, STATEMENT_ID, expectedBatchStatement);
        assertThrows(BatchAlreadyOpenedException.class, () -> new FirebirdBatchCreateCommandExecutor(packet, connectionSession).execute());
        assertThat(FirebirdBatchRegistry.getInstance().getBatchStatement(CONNECTION_ID, STATEMENT_ID), is(expectedBatchStatement));
    }
    
    @Test
    void assertExecuteWhenStatementDoesNotExist() {
        FirebirdBatchRegistry.getInstance().registerConnection(CONNECTION_ID);
        when(packet.getStatementHandle()).thenReturn(STATEMENT_ID);
        when(connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(STATEMENT_ID)).thenReturn(null);
        assertThrows(InvalidStatementHandleException.class, () -> new FirebirdBatchCreateCommandExecutor(packet, connectionSession).execute());
        verify(packet, never()).getBatchBlr();
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("selectBatchArguments")
    void assertExecuteWithSelect(final String name, final ByteBuf batchBlr, final long messageLength, final String batchParamsHex) {
        mockPreparedStatement();
        when(preparedStatement.getSqlStatementContext().getSqlStatement()).thenReturn(mock(SelectStatement.class));
        when(packet.getBatchBlr()).thenReturn(batchBlr);
        when(packet.getBatchMessageLength()).thenReturn(messageLength);
        ByteBuf batchParamsBuffer = Unpooled.wrappedBuffer(ByteBufUtil.decodeHexDump(batchParamsHex));
        when(packet.getBatchParametersBuffer()).thenReturn(batchParamsBuffer);
        assertThrows(InvalidBatchStatementTypeException.class, () -> new FirebirdBatchCreateCommandExecutor(packet, connectionSession).execute());
        assertNull(FirebirdBatchRegistry.getInstance().getBatchStatement(CONNECTION_ID, STATEMENT_ID));
        assertThat(FirebirdBatchRegistry.getInstance().getMessageFormat(CONNECTION_ID, STATEMENT_ID).size(), is(1));
        assertThat(batchParamsBuffer.readerIndex(), is(0));
    }
    
    @Test
    void assertExecuteWithSelectWithoutParameters() {
        mockPreparedStatement();
        when(preparedStatement.getSqlStatementContext().getSqlStatement()).thenReturn(mock(SelectStatement.class));
        when(packet.getBatchBlr()).thenReturn(createEmptyBatchBlr());
        when(packet.getBatchParametersBuffer()).thenReturn(Unpooled.EMPTY_BUFFER);
        assertThrows(InvalidBatchStatementTypeException.class, () -> new FirebirdBatchCreateCommandExecutor(packet, connectionSession).execute());
        assertNull(FirebirdBatchRegistry.getInstance().getBatchStatement(CONNECTION_ID, STATEMENT_ID));
        assertTrue(FirebirdBatchRegistry.getInstance().getMessageFormat(CONNECTION_ID, STATEMENT_ID).isEmpty());
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidSelectParametersArguments")
    void assertExecuteWithSelectAndMalformedParameters(final String name, final String batchParamsHex) {
        mockPreparedStatement();
        when(preparedStatement.getSqlStatementContext().getSqlStatement()).thenReturn(mock(SelectStatement.class));
        when(packet.getBatchBlr()).thenReturn(createIntegerBatchBlr());
        when(packet.getBatchMessageLength()).thenReturn(6L);
        when(packet.getBatchParametersBuffer()).thenReturn(Unpooled.wrappedBuffer(ByteBufUtil.decodeHexDump(batchParamsHex)));
        assertThrows(DatabaseProtocolException.class, () -> new FirebirdBatchCreateCommandExecutor(packet, connectionSession).execute());
        assertNull(FirebirdBatchRegistry.getInstance().getBatchStatement(CONNECTION_ID, STATEMENT_ID));
        assertThat(FirebirdBatchRegistry.getInstance().getMessageFormat(CONNECTION_ID, STATEMENT_ID).size(), is(1));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("returningCursorBatchArguments")
    void assertExecuteWithReturningCursor(final String name, final SQLStatement sqlStatement, final ByteBuf batchBlr, final long messageLength, final String batchParamsHex) {
        mockPreparedStatement();
        when(preparedStatement.getSqlStatementContext().getSqlStatement()).thenReturn(sqlStatement);
        when(packet.getBatchBlr()).thenReturn(batchBlr);
        when(packet.getBatchMessageLength()).thenReturn(messageLength);
        ByteBuf batchParamsBuffer = Unpooled.wrappedBuffer(ByteBufUtil.decodeHexDump(batchParamsHex));
        when(packet.getBatchParametersBuffer()).thenReturn(batchParamsBuffer);
        assertThrows(InvalidBatchStatementTypeException.class, () -> new FirebirdBatchCreateCommandExecutor(packet, connectionSession).execute());
        assertNull(FirebirdBatchRegistry.getInstance().getBatchStatement(CONNECTION_ID, STATEMENT_ID));
        assertThat(FirebirdBatchRegistry.getInstance().getMessageFormat(CONNECTION_ID, STATEMENT_ID).size(), is(1));
        assertThat(batchParamsBuffer.readerIndex(), is(0));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("nonDMLBatchArguments")
    void assertExecuteWithNonDML(final String name, final SQLStatement sqlStatement, final ByteBuf batchBlr, final long messageLength, final String batchParamsHex) {
        mockPreparedStatement();
        when(preparedStatement.getSqlStatementContext().getSqlStatement()).thenReturn(sqlStatement);
        when(packet.getBatchBlr()).thenReturn(batchBlr);
        when(packet.getBatchMessageLength()).thenReturn(messageLength);
        ByteBuf batchParamsBuffer = Unpooled.wrappedBuffer(ByteBufUtil.decodeHexDump(batchParamsHex));
        when(packet.getBatchParametersBuffer()).thenReturn(batchParamsBuffer);
        assertThrows(UnpreparedStatementException.class, () -> new FirebirdBatchCreateCommandExecutor(packet, connectionSession).execute());
        assertNull(FirebirdBatchRegistry.getInstance().getBatchStatement(CONNECTION_ID, STATEMENT_ID));
        assertThat(FirebirdBatchRegistry.getInstance().getMessageFormat(CONNECTION_ID, STATEMENT_ID).size(), is(1));
        assertThat(batchParamsBuffer.readerIndex(), is(0));
    }
    
    @Test
    void assertExecuteWithNonDMLWithoutParameters() {
        mockPreparedStatement();
        when(preparedStatement.getSqlStatementContext().getSqlStatement()).thenReturn(new CommitStatement(DATABASE_TYPE));
        when(packet.getBatchBlr()).thenReturn(createEmptyBatchBlr());
        when(packet.getBatchParametersBuffer()).thenReturn(Unpooled.EMPTY_BUFFER);
        assertThrows(UnpreparedStatementException.class, () -> new FirebirdBatchCreateCommandExecutor(packet, connectionSession).execute());
        assertNull(FirebirdBatchRegistry.getInstance().getBatchStatement(CONNECTION_ID, STATEMENT_ID));
        assertTrue(FirebirdBatchRegistry.getInstance().getMessageFormat(CONNECTION_ID, STATEMENT_ID).isEmpty());
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("parameterlessBatchArguments")
    void assertExecuteWithoutParameters(final String name, final SQLStatement sqlStatement, final ByteBuf batchBlr, final long messageLength, final String batchParamsHex) {
        mockPreparedStatement();
        when(preparedStatement.getSqlStatementContext().getSqlStatement()).thenReturn(sqlStatement);
        when(packet.getBatchBlr()).thenReturn(batchBlr);
        when(packet.getBatchMessageLength()).thenReturn(messageLength);
        ByteBuf batchParamsBuffer = Unpooled.wrappedBuffer(ByteBufUtil.decodeHexDump(batchParamsHex));
        when(packet.getBatchParametersBuffer()).thenReturn(batchParamsBuffer);
        assertThrows(BatchParametersRequiredException.class, () -> new FirebirdBatchCreateCommandExecutor(packet, connectionSession).execute());
        assertNull(FirebirdBatchRegistry.getInstance().getBatchStatement(CONNECTION_ID, STATEMENT_ID));
        assertThat(FirebirdBatchRegistry.getInstance().getMessageFormat(CONNECTION_ID, STATEMENT_ID).size(), is(1));
        assertThat(batchParamsBuffer.readerIndex(), is(0));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("rejectedBatchStatementArguments")
    void assertExecuteWithRejectedStatementAndInvalidParameterVersion(final String name, final SQLStatement sqlStatement) {
        mockPreparedStatement();
        when(preparedStatement.getSqlStatementContext().getSqlStatement()).thenReturn(sqlStatement);
        when(packet.getBatchBlr()).thenReturn(createIntegerBatchBlr());
        when(packet.getBatchMessageLength()).thenReturn(6L);
        when(packet.getBatchParametersBuffer()).thenReturn(Unpooled.wrappedBuffer(new byte[]{2}));
        assertThrows(InvalidBatchParameterVersionException.class, () -> new FirebirdBatchCreateCommandExecutor(packet, connectionSession).execute());
        assertNull(FirebirdBatchRegistry.getInstance().getBatchStatement(CONNECTION_ID, STATEMENT_ID));
        assertThat(FirebirdBatchRegistry.getInstance().getMessageFormat(CONNECTION_ID, STATEMENT_ID).size(), is(1));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("rejectedBatchInvalidMessageLengthArguments")
    void assertExecuteWithRejectedStatementAndInvalidMessageLength(final String name, final SQLStatement sqlStatement, final long messageLength) {
        mockPreparedStatement();
        when(preparedStatement.getSqlStatementContext().getSqlStatement()).thenReturn(sqlStatement);
        when(packet.getBatchBlr()).thenReturn(createIntegerBatchBlr());
        when(packet.getBatchMessageLength()).thenReturn(messageLength);
        assertThrows(InvalidBatchMessageFormatException.class, () -> new FirebirdBatchCreateCommandExecutor(packet, connectionSession).execute());
        assertNull(FirebirdBatchRegistry.getInstance().getBatchStatement(CONNECTION_ID, STATEMENT_ID));
        assertNull(FirebirdBatchRegistry.getInstance().getMessageFormat(CONNECTION_ID, STATEMENT_ID));
    }
    
    @Test
    void assertExecuteWhenBatchBlrHasNoFields() {
        mockParameterizedPreparedStatement();
        when(packet.getBatchBlr()).thenReturn(createEmptyBatchBlr());
        assertThrows(BatchParametersRequiredException.class, () -> new FirebirdBatchCreateCommandExecutor(packet, connectionSession).execute());
    }
    
    @Test
    void assertExecuteWhenMessageLengthMismatched() {
        mockParameterizedPreparedStatement();
        when(packet.getBatchBlr()).thenReturn(createBatchBlr());
        when(packet.getBatchMessageLength()).thenReturn(5L);
        assertThrows(InvalidBatchMessageFormatException.class, () -> new FirebirdBatchCreateCommandExecutor(packet, connectionSession).execute());
    }
    
    @Test
    void assertExecuteWhenBatchBlrContainsBlob() {
        mockParameterizedPreparedStatement();
        when(packet.getBatchBlr()).thenReturn(createBlobBatchBlr());
        DatabaseProtocolException actual = assertThrows(DatabaseProtocolException.class, () -> new FirebirdBatchCreateCommandExecutor(packet, connectionSession).execute());
        assertThat(actual.getMessage(), is("BLOB fields are not supported in Firebird batch operations"));
        assertNull(FirebirdBatchRegistry.getInstance().getBatchStatement(CONNECTION_ID, STATEMENT_ID));
    }
    
    @Test
    void assertBlobBatchCreateProducesFirebirdErrorResponseWithoutClosingChannel() {
        mockParameterizedPreparedStatement();
        when(packet.getBatchBlr()).thenReturn(createBlobBatchBlr());
        DatabaseProtocolException cause = assertThrows(DatabaseProtocolException.class, () -> new FirebirdBatchCreateCommandExecutor(packet, connectionSession).execute());
        FirebirdGenericResponsePacket errorPacket = (FirebirdGenericResponsePacket) FirebirdErrorPacketFactory.newInstance(cause);
        assertThat(errorPacket.getErrorMessage(), containsString("BLOB fields are not supported in Firebird batch operations"));
        assertNull(FirebirdBatchRegistry.getInstance().getBatchStatement(CONNECTION_ID, STATEMENT_ID));
    }
    
    @Test
    void assertParseBatchParametersWithEmptyBuffer() {
        FirebirdBatchCreateCommandExecutor.BatchParameters actual = FirebirdBatchCreateCommandExecutor.BatchParameters.parse(Unpooled.EMPTY_BUFFER);
        assertThat(actual.getVersion(), is(BATCH_VERSION_1));
        assertThat(actual.getBufferSize(), is(DEFAULT_BUFFER_SIZE));
        assertFalse(actual.isRecordCounts());
        assertFalse(actual.isMultiError());
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("bufferSizeArguments")
    void assertParseBatchParametersWithBufferSize(final String name, final int requestedBufferSize, final long expectedBufferSize) {
        assertThat(FirebirdBatchCreateCommandExecutor.BatchParameters.parse(createBatchParametersBuffer(TAG_BUFFER_BYTES_SIZE, requestedBufferSize)).getBufferSize(), is(expectedBufferSize));
    }
    
    @Test
    void assertParseBatchParametersWithRecordCounts() {
        FirebirdBatchCreateCommandExecutor.BatchParameters actual = FirebirdBatchCreateCommandExecutor.BatchParameters.parse(createBatchParametersBuffer(TAG_RECORD_COUNTS, 1));
        assertTrue(actual.isRecordCounts());
    }
    
    @Test
    void assertParseBatchParametersWithMultiError() {
        FirebirdBatchCreateCommandExecutor.BatchParameters actual = FirebirdBatchCreateCommandExecutor.BatchParameters.parse(createBatchParametersBuffer(TAG_MULTIERROR, 1));
        assertTrue(actual.isMultiError());
    }
    
    @Test
    void assertParseBatchParametersWithDisabledMultiError() {
        FirebirdBatchCreateCommandExecutor.BatchParameters actual = FirebirdBatchCreateCommandExecutor.BatchParameters.parse(createBatchParametersBuffer(TAG_MULTIERROR, 0));
        assertFalse(actual.isMultiError());
    }
    
    @Test
    void assertParseBatchParametersWithBlobPolicy() {
        DatabaseProtocolException actual = assertThrows(DatabaseProtocolException.class,
                () -> FirebirdBatchCreateCommandExecutor.BatchParameters.parse(createBatchParametersBuffer(TAG_BLOB_POLICY, BLOB_NONE)));
        assertThat(actual.getMessage(), is("BLOB policy is not supported in Firebird batch operations"));
    }
    
    @Test
    void assertParseBatchParametersWhenVersionInvalid() {
        assertThrows(InvalidBatchParameterVersionException.class, () -> FirebirdBatchCreateCommandExecutor.BatchParameters.parse(Unpooled.wrappedBuffer(new byte[]{2})));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidBatchParametersBufferArguments")
    void assertParseBatchParametersWithInvalidBuffer(final String name, final ByteBuf batchParametersBuffer) {
        assertThrows(DatabaseProtocolException.class, () -> FirebirdBatchCreateCommandExecutor.BatchParameters.parse(batchParametersBuffer));
    }
    
    @Test
    void assertParseBatchParametersWithUnknownTag() {
        FirebirdBatchCreateCommandExecutor.BatchParameters actual =
                FirebirdBatchCreateCommandExecutor.BatchParameters.parse(Unpooled.buffer().writeByte(BATCH_VERSION_1).writeByte(99).writeIntLE(1).writeByte(1));
        assertThat(actual.getVersion(), is(BATCH_VERSION_1));
        assertThat(actual.getBufferSize(), is(DEFAULT_BUFFER_SIZE));
        assertFalse(actual.isRecordCounts());
    }
    
    private static ByteBuf createBatchBlr() {
        return Unpooled.wrappedBuffer(new byte[]{
                (byte) BlrConstants.blr_version5, (byte) BlrConstants.blr_begin, (byte) BlrConstants.blr_message, 0,
                2, 0, (byte) BlrConstants.blr_text, 4, 0, (byte) BlrConstants.blr_short, 0, (byte) BlrConstants.blr_end, (byte) BlrConstants.blr_eoc});
    }
    
    private ByteBuf createEmptyBatchBlr() {
        return Unpooled.wrappedBuffer(new byte[]{
                (byte) BlrConstants.blr_version5, (byte) BlrConstants.blr_begin, (byte) BlrConstants.blr_message, 0, 0, 0, (byte) BlrConstants.blr_end, (byte) BlrConstants.blr_eoc});
    }
    
    private static ByteBuf createBlobBatchBlr() {
        return Unpooled.wrappedBuffer(new byte[]{
                (byte) BlrConstants.blr_version5, (byte) BlrConstants.blr_begin, (byte) BlrConstants.blr_message, 0,
                2, 0, (byte) BlrConstants.blr_blob2, 0, 0, 0, 0, (byte) BlrConstants.blr_short, 0, (byte) BlrConstants.blr_end, (byte) BlrConstants.blr_eoc});
    }
    
    private static ByteBuf createIntegerBatchBlr() {
        return Unpooled.wrappedBuffer(ByteBufUtil.decodeHexDump("05020400020008000700ff4c"));
    }
    
    private ByteBuf createBatchParametersBuffer(final int tag, final int value) {
        return Unpooled.buffer().writeByte(BATCH_VERSION_1).writeByte(tag).writeIntLE(4).writeIntLE(value);
    }
    
    private static Stream<Arguments> batchStatementArguments() {
        MergeStatement parameterizedMerge = mock(MergeStatement.class);
        when(parameterizedMerge.getParameterCount()).thenReturn(1);
        return Stream.of(
                Arguments.of("insert", parseSQL("INSERT INTO foo_tbl (id) VALUES (?)")),
                Arguments.of("insert_values_returning", parseSQL("INSERT INTO foo_tbl (id) VALUES (?) RETURNING id")),
                Arguments.of("insert_unary_cast", parseSQL("INSERT INTO foo_tbl (id) VALUES (-CAST(? AS INTEGER))")),
                Arguments.of("update", parseSQL("UPDATE foo_tbl SET id = ? WHERE id = 1")),
                Arguments.of("delete", parseSQL("DELETE FROM foo_tbl WHERE id = ?")),
                Arguments.of("delete_cast", parseSQL("DELETE FROM foo_tbl WHERE id = CAST(? AS INTEGER)")),
                Arguments.of("delete_unary_minus_cast", parseSQL("DELETE FROM foo_tbl WHERE id = -CAST(? AS INTEGER)")),
                Arguments.of("delete_unary_plus_cast", parseSQL("DELETE FROM foo_tbl WHERE id = +CAST(? AS INTEGER)")),
                Arguments.of("delete_searched_case", parseSQL("DELETE FROM foo_tbl WHERE id = CASE WHEN id = ? THEN 1 ELSE 0 END")),
                Arguments.of("delete_simple_case", parseSQL("DELETE FROM foo_tbl WHERE id = CASE ? WHEN ? THEN ? ELSE ? END")),
                Arguments.of("delete_position", parseSQL("DELETE FROM foo_tbl WHERE POSITION(? IN content) > 0")),
                Arguments.of("delete_substring", parseSQL("DELETE FROM foo_tbl WHERE SUBSTRING(? FROM 1 FOR 3) = 'foo'")),
                Arguments.of("delete_extract_year", parseSQL("DELETE FROM foo_tbl WHERE EXTRACT(YEAR FROM ?) = 2026")),
                Arguments.of("delete_extract_timezone_hour", parseSQL("DELETE FROM foo_tbl WHERE EXTRACT(TIMEZONE_HOUR FROM ?) = 0")),
                Arguments.of("delete_trim", parseSQL("DELETE FROM foo_tbl WHERE TRIM(?) = 'foo'")),
                Arguments.of("delete_convert", parseSQL("DELETE FROM foo_tbl WHERE CONVERT(? USING foo_charset) = 'foo'")),
                Arguments.of("delete_collate", parseSQL("DELETE FROM foo_tbl WHERE content = ? COLLATE UTF8")),
                Arguments.of("delete_window_function_argument", parseSQL("DELETE FROM foo_tbl WHERE id IN (SELECT LEAD(?, 1) OVER (ORDER BY id) FROM foo_tbl)")),
                Arguments.of("delete_window_over_partition", parseSQL("DELETE FROM foo_tbl WHERE id IN (SELECT ROW_NUMBER() OVER (PARTITION BY ? ORDER BY id) FROM foo_tbl)")),
                Arguments.of("delete_aggregation_over_order", parseSQL("DELETE FROM foo_tbl WHERE id IN (SELECT SUM(id) OVER (ORDER BY CASE WHEN id = ? THEN 1 ELSE 0 END) FROM foo_tbl)")),
                Arguments.of("delete_subquery_rows_parameter", parseSQL("DELETE FROM foo_tbl WHERE id IN (SELECT id FROM foo_tbl ROWS ?)")),
                Arguments.of("delete_subquery_rows_range_parameter", parseSQL("DELETE FROM foo_tbl WHERE id IN (SELECT id FROM foo_tbl ROWS 1 TO ?)")),
                Arguments.of("delete_subquery_rows_cast_parameter", parseSQL("DELETE FROM foo_tbl WHERE id IN (SELECT id FROM foo_tbl ROWS CAST(? AS INTEGER))")),
                Arguments.of("merge", parameterizedMerge),
                Arguments.of("execute_block_semicolon", parseSQL("EXECUTE BLOCK (n INTEGER = ?) AS BEGIN END;")),
                Arguments.of("execute_block_without_semicolon", parseSQL("EXECUTE BLOCK (n INTEGER = ?) AS BEGIN END")),
                Arguments.of("execute_procedure_parenthesized", parseSQL("EXECUTE PROCEDURE foo_proc(?)")),
                Arguments.of("execute_procedure_unparenthesized", parseSQL("EXECUTE PROCEDURE foo_proc ?")),
                Arguments.of("execute_procedure_nested_unary", parseSQL("EXECUTE PROCEDURE foo_proc(-CAST(? AS INTEGER))")),
                Arguments.of("execute_procedure_packaged", parseSQL("EXECUTE PROCEDURE foo_pkg.foo_proc(?)")));
    }
    
    private static SQLStatement parseSQL(final String sql) {
        return SQL_PARSER_RULE.getSQLParserEngine(DATABASE_TYPE).parse(sql, false);
    }
    
    private static Stream<Arguments> bufferSizeArguments() {
        return Stream.of(Arguments.of("requested_buffer_size", 1024, 1024L), Arguments.of("maximum_buffer_size", 0, MAX_BUFFER_SIZE), Arguments.of("too_large_buffer_size", -1, MAX_BUFFER_SIZE));
    }
    
    private static Stream<Arguments> invalidBatchParametersBufferArguments() {
        return Stream.of(
                Arguments.of("clumplet_truncated", Unpooled.wrappedBuffer(new byte[]{BATCH_VERSION_1, TAG_BUFFER_BYTES_SIZE})),
                Arguments.of("value_truncated", Unpooled.buffer().writeByte(BATCH_VERSION_1).writeByte(TAG_BUFFER_BYTES_SIZE).writeIntLE(4)),
                Arguments.of("integer_length_invalid", Unpooled.buffer().writeByte(BATCH_VERSION_1).writeByte(TAG_BUFFER_BYTES_SIZE).writeIntLE(1).writeByte(1)));
    }
    
    private static Stream<Arguments> invalidSelectParametersArguments() {
        return Stream.of(
                Arguments.of("truncated_header", "0102"),
                Arguments.of("truncated_value", "01020400000001"),
                Arguments.of("record_counts_integer_too_long", "0102050000000100000000"),
                Arguments.of("blob_policy_integer_too_long", "0104050000000000000000"),
                Arguments.of("unknown_tag_truncated_header", "0163"));
    }
    
    private static Stream<Arguments> selectBatchArguments() {
        return Stream.of(
                Arguments.of("text", createBatchBlr(), 6L, ""),
                Arguments.of("blob_metadata", createBlobBatchBlr(), 10L, "01"),
                Arguments.of("blob_policy", createIntegerBatchBlr(), 6L, "01040400000000000000"),
                Arguments.of("short_wire_integer", createIntegerBatchBlr(), 6L, "01020100000001"),
                Arguments.of("unknown_tag", createIntegerBatchBlr(), 6L, "01630100000001"),
                Arguments.of("deferred_integer_option", createIntegerBatchBlr(), 6L, "0101050000000100000000"));
    }
    
    private static Stream<Arguments> returningCursorBatchArguments() {
        return Stream.of(
                Arguments.of("delete_returning", parseSQL("DELETE FROM foo_tbl WHERE id = 1 RETURNING id"), createIntegerBatchBlr(), 6L, "01"),
                Arguments.of("parameterized_delete_returning", parseSQL("DELETE FROM foo_tbl WHERE id = ? RETURNING id"), createIntegerBatchBlr(), 6L, "01"),
                Arguments.of("update_returning", parseSQL("UPDATE foo_tbl SET id = 1 WHERE id = 1 RETURNING id"), createIntegerBatchBlr(), 6L, "01020400000001000000"),
                Arguments.of("insert_select_returning",
                        InsertStatement.builder().databaseType(DATABASE_TYPE).insertSelect(mock(SubquerySegment.class)).returning(mock(ReturningSegment.class)).build(), createBlobBatchBlr(), 10L,
                        "01"),
                Arguments.of("merge_returning", MergeStatement.builder().databaseType(DATABASE_TYPE).returning(mock(ReturningSegment.class)).build(), createIntegerBatchBlr(), 6L,
                        "01040400000000000000"),
                Arguments.of("selectable_execute_block_with_parameter", parseSQL("EXECUTE BLOCK (n INTEGER = ?) RETURNS (r INTEGER) AS BEGIN r = n; SUSPEND; END;"), createIntegerBatchBlr(), 6L,
                        "01"),
                Arguments.of("selectable_execute_block_without_parameter", parseSQL("EXECUTE BLOCK RETURNS (r INTEGER) AS BEGIN r = 1; SUSPEND; END;"), createIntegerBatchBlr(), 6L, "01"));
    }
    
    private static Stream<Arguments> nonDMLBatchArguments() {
        return Stream.of(
                Arguments.of("commit", parseSQL("COMMIT"), createIntegerBatchBlr(), 6L, "01"),
                Arguments.of("create_table", parseSQL("CREATE TABLE bar_tbl (id INTEGER)"), createIntegerBatchBlr(), 6L, "01020400000001000000"),
                Arguments.of("rollback_blob_metadata", new RollbackStatement(DATABASE_TYPE), createBlobBatchBlr(), 10L, "01"),
                Arguments.of("savepoint_blob_policy", new SavepointStatement(DATABASE_TYPE, "foo_sp"), createIntegerBatchBlr(), 6L, "01040400000000000000"));
    }
    
    private static Stream<Arguments> parameterlessBatchArguments() {
        return Stream.of(
                Arguments.of("delete_record_counts", parseSQL("DELETE FROM foo_tbl WHERE id = 1"), createIntegerBatchBlr(), 6L, "01020400000001000000"),
                Arguments.of("insert_blob_metadata", parseSQL("INSERT INTO foo_tbl (id) VALUES (1)"), createBlobBatchBlr(), 10L, "01"),
                Arguments.of("insert_values_returning", parseSQL("INSERT INTO foo_tbl (id) VALUES (1) RETURNING id"), createIntegerBatchBlr(), 6L, "01"),
                Arguments.of("insert_select", InsertStatement.builder().databaseType(DATABASE_TYPE).insertSelect(mock(SubquerySegment.class)).build(), createIntegerBatchBlr(), 6L, "01"),
                Arguments.of("update_blob_policy", parseSQL("UPDATE foo_tbl SET id = 1 WHERE id = 1"), createIntegerBatchBlr(), 6L, "01040400000000000000"),
                Arguments.of("delete_short_wire_integer", mock(DeleteStatement.class), createIntegerBatchBlr(), 6L, "01020100000001"),
                Arguments.of("insert_unknown_tag", mock(InsertStatement.class), createIntegerBatchBlr(), 6L, "01630100000001"),
                Arguments.of("update_deferred_integer_option", mock(UpdateStatement.class), createIntegerBatchBlr(), 6L, "0101050000000100000000"),
                Arguments.of("execute_block_without_parameters", parseSQL("EXECUTE BLOCK AS BEGIN END;"), createIntegerBatchBlr(), 6L, "01"),
                Arguments.of("execute_procedure_without_arguments", parseSQL("EXECUTE PROCEDURE foo_proc"), createIntegerBatchBlr(), 6L, "01"),
                Arguments.of("execute_procedure_with_literal_argument", parseSQL("EXECUTE PROCEDURE foo_proc(1)"), createIntegerBatchBlr(), 6L, "01"));
    }
    
    private static Stream<Arguments> rejectedBatchStatementArguments() {
        return Stream.of(
                Arguments.of("select", parseSQL("SELECT id FROM foo_tbl")),
                Arguments.of("selectable_execute_block", parseSQL("EXECUTE BLOCK (n INTEGER = ?) RETURNS (r INTEGER) AS BEGIN r = n; SUSPEND; END;")),
                Arguments.of("non_dml", parseSQL("CREATE TABLE bar_tbl (id INTEGER)")),
                Arguments.of("parameterless_dml", parseSQL("DELETE FROM foo_tbl WHERE id = 1")),
                Arguments.of("parameterless_execute_block", parseSQL("EXECUTE BLOCK AS BEGIN END;")));
    }
    
    private static Stream<Arguments> rejectedBatchInvalidMessageLengthArguments() {
        return Stream.of(
                Arguments.of("select_zero_length", mock(SelectStatement.class), 0L),
                Arguments.of("select_short_length", mock(SelectStatement.class), 5L),
                Arguments.of("select_long_length", mock(SelectStatement.class), 7L),
                Arguments.of("non_dml_short_length", new CommitStatement(DATABASE_TYPE), 5L),
                Arguments.of("parameterless_dml_zero_length", mock(DeleteStatement.class), 0L),
                Arguments.of("parameterless_dml_short_length", mock(DeleteStatement.class), 5L),
                Arguments.of("parameterless_dml_long_length", mock(DeleteStatement.class), 7L));
    }
}
