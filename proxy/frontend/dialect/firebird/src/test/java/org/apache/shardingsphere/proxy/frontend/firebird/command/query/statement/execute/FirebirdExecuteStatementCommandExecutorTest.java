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

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidSegstrHandleException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidSegstrIdException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidStatementHandleException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidTransactionHandleException;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.FirebirdBinaryColumnType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.blob.FirebirdCloseBlobCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.blob.FirebirdCreateBlobCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.blob.FirebirdPutBlobSegmentCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.execute.FirebirdExecuteStatementPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.execute.protocol.FirebirdBlobBinaryProtocolValue;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.transaction.FirebirdCommitTransactionPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.transaction.FirebirdRollbackTransactionPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.generic.FirebirdGenericResponsePacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.generic.FirebirdSQLResponsePacket;
import org.apache.shardingsphere.database.protocol.firebird.payload.FirebirdPacketPayload;
import org.apache.shardingsphere.database.protocol.packet.DatabasePacket;
import org.apache.shardingsphere.infra.binder.context.segment.table.TablesContext;
import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.SelectStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.UpdateStatementContext;
import org.apache.shardingsphere.infra.config.props.ConfigurationProperties;
import org.apache.shardingsphere.infra.executor.sql.execute.result.update.UpdateResult;
import org.apache.shardingsphere.infra.hint.HintValueContext;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.resource.ResourceMetaData;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.session.connection.ConnectionContext;
import org.apache.shardingsphere.infra.session.query.QueryContext;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.transaction.ProxyBackendTransactionManager;
import org.apache.shardingsphere.proxy.backend.context.ProxyContext;
import org.apache.shardingsphere.proxy.backend.handler.ProxyBackendHandler;
import org.apache.shardingsphere.proxy.backend.handler.ProxyBackendHandlerFactory;
import org.apache.shardingsphere.proxy.backend.response.data.QueryResponseCell;
import org.apache.shardingsphere.proxy.backend.response.data.QueryResponseRow;
import org.apache.shardingsphere.proxy.backend.response.header.query.QueryHeader;
import org.apache.shardingsphere.proxy.backend.response.header.query.QueryResponseHeader;
import org.apache.shardingsphere.proxy.backend.response.header.update.UpdateResponseHeader;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.backend.session.ServerPreparedStatementRegistry;
import org.apache.shardingsphere.proxy.frontend.command.executor.ResponseType;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.FirebirdServerPreparedStatement;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob.FirebirdCloseBlobCommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob.FirebirdCreateBlobCommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob.FirebirdPutBlobSegmentCommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob.cache.FirebirdBlobReadCache;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob.cache.FirebirdBlobWriteCache;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob.generator.FirebirdBlobHandleGenerator;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob.generator.FirebirdBlobIdGenerator;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.statement.FirebirdStatementResourceCleaner;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.statement.fetch.FirebirdFetchStatementCache;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.transaction.FirebirdCommitTransactionCommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.transaction.FirebirdRollbackTransactionCommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.transaction.FirebirdTransactionIdGenerator;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.UpdateStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.tcl.CommitStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.tcl.RollbackStatement;
import org.apache.shardingsphere.test.infra.framework.extension.mock.AutoMockExtension;
import org.apache.shardingsphere.test.infra.framework.extension.mock.ConstructionMockSettings;
import org.apache.shardingsphere.test.infra.framework.extension.mock.StaticMockSettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Properties;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(AutoMockExtension.class)
@StaticMockSettings({ProxyBackendHandlerFactory.class, ProxyContext.class})
@ConstructionMockSettings(ProxyBackendTransactionManager.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class FirebirdExecuteStatementCommandExecutorTest {
    
    private static final DatabaseType DATABASE_TYPE = TypedSPILoader.getService(DatabaseType.class, "Firebird");
    
    private static final int CONNECTION_ID = 1;
    
    private static final int STATEMENT_ID = 1;
    
    @Mock
    private FirebirdExecuteStatementPacket packet;
    
    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ConnectionSession connectionSession;
    
    @Mock
    private ProxyBackendHandler proxyBackendHandler;
    
    @Mock
    private ConnectionContext connectionContext;
    
    @Mock
    private QueryHeader queryHeader;
    
    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private UpdateStatementContext updateContext;
    
    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private SelectStatementContext selectContext;
    
    private FirebirdExecuteStatementCommandExecutor executor;
    
    private int transactionId;
    
    @BeforeEach
    void setUp() {
        FirebirdFetchStatementCache.getInstance().registerConnection(CONNECTION_ID);
        FirebirdBlobWriteCache.getInstance().registerConnection(CONNECTION_ID);
        FirebirdBlobReadCache.getInstance().registerConnection(CONNECTION_ID);
        FirebirdBlobHandleGenerator.getInstance().registerConnection(CONNECTION_ID);
        FirebirdBlobIdGenerator.getInstance().registerConnection(CONNECTION_ID);
        FirebirdTransactionIdGenerator.getInstance().registerConnection(CONNECTION_ID);
        transactionId = FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID);
        when(connectionSession.getConnectionId()).thenReturn(CONNECTION_ID);
        when(packet.getStatementId()).thenReturn(STATEMENT_ID);
        when(packet.getTransactionId()).thenReturn(transactionId);
        ServerPreparedStatementRegistry registry = new ServerPreparedStatementRegistry();
        when(connectionSession.getServerPreparedStatementRegistry()).thenReturn(registry);
        when(connectionSession.getConnectionContext()).thenReturn(connectionContext);
        when(ProxyContext.getInstance().getContextManager().getMetaDataContexts().getMetaData()).thenReturn(new ShardingSphereMetaData(Collections.emptyList(),
                new ResourceMetaData(Collections.emptyMap()), new RuleMetaData(Collections.emptyList()), new ConfigurationProperties(new Properties())));
        when(selectContext.getSqlStatement()).thenReturn(SelectStatement.builder().databaseType(DATABASE_TYPE).build());
        registry.addPreparedStatement(1, new FirebirdServerPreparedStatement("SELECT * FROM tbl", selectContext, new HintValueContext()));
        when(updateContext.getSqlStatement()).thenReturn(UpdateStatement.builder().databaseType(DATABASE_TYPE).build());
        registry.addPreparedStatement(2, new FirebirdServerPreparedStatement("UPDATE tbl SET col=1", updateContext, new HintValueContext()));
        TablesContext tablesContext = mock(TablesContext.class);
        when(tablesContext.getDatabaseNames()).thenReturn(Collections.emptyList());
        SQLStatementContext commitContext = mock(SQLStatementContext.class);
        when(commitContext.getTablesContext()).thenReturn(tablesContext);
        when(commitContext.getSqlStatement()).thenReturn(new CommitStatement(DATABASE_TYPE));
        registry.addPreparedStatement(3, new FirebirdServerPreparedStatement("COMMIT", commitContext, new HintValueContext()));
        SQLStatementContext rollbackContext = mock(SQLStatementContext.class);
        when(rollbackContext.getTablesContext()).thenReturn(tablesContext);
        when(rollbackContext.getSqlStatement()).thenReturn(new RollbackStatement(DATABASE_TYPE));
        registry.addPreparedStatement(4, new FirebirdServerPreparedStatement("ROLLBACK", rollbackContext, new HintValueContext()));
        SQLStatementContext rollbackToSavepointContext = mock(SQLStatementContext.class);
        when(rollbackToSavepointContext.getTablesContext()).thenReturn(tablesContext);
        when(rollbackToSavepointContext.getSqlStatement()).thenReturn(new RollbackStatement(DATABASE_TYPE, "sp"));
        registry.addPreparedStatement(5, new FirebirdServerPreparedStatement("ROLLBACK TO SAVEPOINT sp", rollbackToSavepointContext, new HintValueContext()));
    }
    
    @AfterEach
    void tearDown() {
        FirebirdFetchStatementCache.getInstance().unregisterConnection(CONNECTION_ID);
        FirebirdBlobWriteCache.getInstance().unregisterConnection(CONNECTION_ID);
        FirebirdBlobReadCache.getInstance().unregisterConnection(CONNECTION_ID);
        FirebirdBlobHandleGenerator.getInstance().unregisterConnection(CONNECTION_ID);
        FirebirdBlobIdGenerator.getInstance().unregisterConnection(CONNECTION_ID);
        FirebirdBlobBinaryProtocolValue.unregisterConnection(CONNECTION_ID);
        FirebirdTransactionIdGenerator.getInstance().unregisterConnection(CONNECTION_ID);
    }
    
    @Test
    void assertExecuteWithUnknownStatementId() {
        when(packet.getStatementId()).thenReturn(99);
        executor = new FirebirdExecuteStatementCommandExecutor(packet, connectionSession);
        assertThrows(InvalidStatementHandleException.class, executor::execute);
    }
    
    @Test
    void assertExecuteWithClosedTransactionHandle() {
        when(packet.getStatementId()).thenReturn(2);
        FirebirdTransactionIdGenerator.getInstance().closeTransaction(CONNECTION_ID, transactionId);
        FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID);
        executor = new FirebirdExecuteStatementCommandExecutor(packet, connectionSession);
        assertThrows(InvalidTransactionHandleException.class, executor::execute);
        verify(connectionSession).finishPreparedStatementCache();
    }
    
    @Test
    void assertSqlCommitClosesTransactionHandle() throws SQLException {
        assertTransactionClosedAfterSqlStatement(3);
    }
    
    @Test
    void assertSqlRollbackClosesTransactionHandle() throws SQLException {
        assertTransactionClosedAfterSqlStatement(4);
    }
    
    private void assertTransactionClosedAfterSqlStatement(final int statementId) throws SQLException {
        when(packet.getStatementId()).thenReturn(statementId);
        when(proxyBackendHandler.execute()).thenReturn(new UpdateResponseHeader(UpdateStatement.builder().databaseType(DATABASE_TYPE).build()));
        when(ProxyBackendHandlerFactory.newInstance(eq(DATABASE_TYPE), any(QueryContext.class), eq(connectionSession), eq(true))).thenReturn(proxyBackendHandler);
        Collection<DatabasePacket> actual = new FirebirdExecuteStatementCommandExecutor(packet, connectionSession).execute();
        assertThat(actual.iterator().next(), isA(FirebirdGenericResponsePacket.class));
        assertFalse(FirebirdTransactionIdGenerator.getInstance().isTransactionActive(CONNECTION_ID, transactionId));
        assertThrows(InvalidTransactionHandleException.class, () -> new FirebirdExecuteStatementCommandExecutor(packet, connectionSession).execute());
    }
    
    @Test
    void assertSqlRollbackToSavepointKeepsTransactionHandle() throws SQLException {
        when(packet.getStatementId()).thenReturn(5);
        when(proxyBackendHandler.execute()).thenReturn(new UpdateResponseHeader(UpdateStatement.builder().databaseType(DATABASE_TYPE).build()));
        when(ProxyBackendHandlerFactory.newInstance(eq(DATABASE_TYPE), any(QueryContext.class), eq(connectionSession), eq(true))).thenReturn(proxyBackendHandler);
        new FirebirdExecuteStatementCommandExecutor(packet, connectionSession).execute();
        assertTrue(FirebirdTransactionIdGenerator.getInstance().isTransactionActive(CONNECTION_ID, transactionId));
    }
    
    @Test
    void assertIsQueryResponse() throws SQLException {
        when(packet.isStoredProcedure()).thenReturn(true);
        executor = new FirebirdExecuteStatementCommandExecutor(packet, connectionSession);
        when(proxyBackendHandler.execute()).thenReturn(new QueryResponseHeader(Collections.singletonList(queryHeader)));
        when(proxyBackendHandler.next()).thenReturn(true);
        QueryResponseRow row = new QueryResponseRow(Collections.singletonList(new QueryResponseCell(Types.INTEGER, 1)));
        when(proxyBackendHandler.getRowData()).thenReturn(row);
        when(ProxyBackendHandlerFactory.newInstance(eq(DATABASE_TYPE), any(QueryContext.class), eq(connectionSession), eq(true))).thenReturn(proxyBackendHandler);
        Collection<DatabasePacket> actual = executor.execute();
        Iterator<DatabasePacket> iterator = actual.iterator();
        assertThat(executor.getResponseType(), is(ResponseType.QUERY));
        assertThat(iterator.next(), isA(FirebirdSQLResponsePacket.class));
        assertThat(iterator.next(), isA(FirebirdGenericResponsePacket.class));
        assertFalse(iterator.hasNext());
        assertThat(FirebirdFetchStatementCache.getInstance().getFetchBackendHandler(CONNECTION_ID, STATEMENT_ID), is(proxyBackendHandler));
        verify(connectionSession).beginPreparedStatementCache(FirebirdStatementResourceCleaner.createPreparedStatementCacheKey(1));
        verify(connectionSession).finishPreparedStatementCache();
    }
    
    @Test
    void assertIsUpdateResponse() throws SQLException {
        when(packet.getStatementId()).thenReturn(2);
        executor = new FirebirdExecuteStatementCommandExecutor(packet, connectionSession);
        when(proxyBackendHandler.execute()).thenReturn(new UpdateResponseHeader(UpdateStatement.builder().databaseType(DATABASE_TYPE).build(), Collections.singleton(new UpdateResult(7, 0L))));
        when(ProxyBackendHandlerFactory.newInstance(eq(DATABASE_TYPE), any(QueryContext.class), eq(connectionSession), eq(true))).thenReturn(proxyBackendHandler);
        Collection<DatabasePacket> actual = executor.execute();
        assertThat(executor.getResponseType(), is(ResponseType.UPDATE));
        assertThat(actual.iterator().next(), isA(FirebirdGenericResponsePacket.class));
        FirebirdServerPreparedStatement preparedStatement = connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(2);
        assertThat(preparedStatement.getAffectedRows(), is(7L));
        assertNull(FirebirdFetchStatementCache.getInstance().getFetchBackendHandler(CONNECTION_ID, STATEMENT_ID));
        verify(connectionSession).beginPreparedStatementCache(FirebirdStatementResourceCleaner.createPreparedStatementCacheKey(2));
        verify(connectionSession).finishPreparedStatementCache();
    }
    
    @Test
    void assertRejectUnclosedBlobParameter() {
        int blobHandle = 7;
        long blobId = 11L;
        FirebirdBlobWriteCache.getInstance().registerBlob(CONNECTION_ID, blobHandle, blobId, transactionId, false);
        FirebirdBlobWriteCache.getInstance().appendSegment(CONNECTION_ID, blobHandle, new byte[]{1, 2});
        mockParameter(FirebirdBinaryColumnType.BLOB, blobId);
        executor = new FirebirdExecuteStatementCommandExecutor(packet, connectionSession);
        assertThrows(InvalidSegstrIdException.class, () -> executor.execute());
    }
    
    private void mockParameter(final FirebirdBinaryColumnType parameterType, final Object parameterValue) {
        when(packet.getStatementId()).thenReturn(2);
        when(packet.getParameterTypes()).thenReturn(Collections.singletonList(parameterType));
        when(packet.getParameterValues()).thenReturn(new ArrayList<>(Collections.singletonList(parameterValue)));
    }
    
    @Test
    void assertRejectUnknownBlobParameter() {
        long blobId = 13L;
        mockParameter(FirebirdBinaryColumnType.BLOB, blobId);
        executor = new FirebirdExecuteStatementCommandExecutor(packet, connectionSession);
        assertThrows(InvalidSegstrIdException.class, () -> executor.execute());
    }
    
    @Test
    void assertSkipNonBlobParameter() throws SQLException {
        mockParameter(FirebirdBinaryColumnType.LONG, 9);
        List<Object> actualParams = executeAndGetParameters();
        assertThat(actualParams.size(), is(1));
        assertThat(actualParams.get(0), is(9));
    }
    
    private List<Object> executeAndGetParameters() throws SQLException {
        ArgumentCaptor<QueryContext> queryContextCaptor = ArgumentCaptor.forClass(QueryContext.class);
        when(proxyBackendHandler.execute()).thenReturn(new UpdateResponseHeader(UpdateStatement.builder().databaseType(DATABASE_TYPE).build()));
        when(ProxyBackendHandlerFactory.newInstance(eq(DATABASE_TYPE), queryContextCaptor.capture(), eq(connectionSession), eq(true))).thenReturn(proxyBackendHandler);
        new FirebirdExecuteStatementCommandExecutor(packet, connectionSession).execute();
        return queryContextCaptor.getValue().getParameters();
    }
    
    @Test
    void assertSkipBlobParameterWhenNotLong() throws SQLException {
        mockParameter(FirebirdBinaryColumnType.BLOB, "text");
        List<Object> actualParams = executeAndGetParameters();
        assertThat(actualParams.size(), is(1));
        assertNull(actualParams.get(0));
    }
    
    @Test
    void assertBindEmptyBlobParameterWhenZeroBlobId() throws SQLException {
        mockParameter(FirebirdBinaryColumnType.BLOB, 0L);
        List<Object> actualParams = executeAndGetParameters();
        assertThat(actualParams.size(), is(1));
        assertThat(actualParams.get(0), is(new byte[0]));
    }
    
    @Test
    void assertRejectUnknownResultBlobParameter() {
        mockParameter(FirebirdBinaryColumnType.BLOB, -1L);
        executor = new FirebirdExecuteStatementCommandExecutor(packet, connectionSession);
        assertThrows(InvalidSegstrIdException.class, () -> executor.execute());
    }
    
    @Test
    void assertBindResultBlobParameter() throws SQLException {
        ByteBuf byteBuf = Unpooled.buffer();
        FirebirdPacketPayload payload = new FirebirdPacketPayload(byteBuf, StandardCharsets.UTF_8);
        payload.setConnectionId(CONNECTION_ID);
        new FirebirdBlobBinaryProtocolValue().write(payload, new byte[]{5, 6});
        long resultBlobId = byteBuf.getLong(0);
        mockParameter(FirebirdBinaryColumnType.BLOB, resultBlobId);
        assertThat((byte[]) executeAndGetParameters().get(0), is(new byte[]{5, 6}));
    }
    
    @Test
    void assertBindBlobParameter() throws SQLException {
        int blobHandle = 13;
        long blobId = 17L;
        byte[] expectedBytes = new byte[]{3, 4};
        FirebirdBlobWriteCache.getInstance().registerBlob(CONNECTION_ID, blobHandle, blobId, transactionId, false);
        FirebirdBlobWriteCache.getInstance().appendSegment(CONNECTION_ID, blobHandle, expectedBytes);
        FirebirdBlobWriteCache.getInstance().closeWrite(CONNECTION_ID, blobHandle);
        mockParameter(FirebirdBinaryColumnType.BLOB, blobId);
        List<Object> actualParams = executeAndGetParameters();
        assertThat(actualParams.size(), is(1));
        assertThat(actualParams.get(0), is(expectedBytes));
    }
    
    @Test
    void assertBindBlobParameterRepeatedlyInSameTransaction() throws SQLException {
        byte[] expectedBytes = new byte[]{1, 2, 3};
        long blobId = createClosedBlob(transactionId, expectedBytes);
        mockParameter(FirebirdBinaryColumnType.BLOB, blobId);
        assertThat(executeAndGetParameters().get(0), is(expectedBytes));
        mockParameter(FirebirdBinaryColumnType.BLOB, blobId);
        assertThat(executeAndGetParameters().get(0), is(expectedBytes));
    }
    
    private long createClosedBlob(final int blobTransactionId, final byte[] content) {
        FirebirdGenericResponsePacket createdResponse = createOpenBlob(blobTransactionId, content);
        FirebirdCloseBlobCommandPacket closePacket = mock(FirebirdCloseBlobCommandPacket.class);
        when(closePacket.getBlobHandle()).thenReturn(createdResponse.getHandle());
        new FirebirdCloseBlobCommandExecutor(closePacket, connectionSession).execute();
        return createdResponse.getId();
    }
    
    private FirebirdGenericResponsePacket createOpenBlob(final int blobTransactionId, final byte[] content) {
        FirebirdCreateBlobCommandPacket createPacket = mock(FirebirdCreateBlobCommandPacket.class);
        when(createPacket.getTransactionId()).thenReturn(blobTransactionId);
        FirebirdGenericResponsePacket result = (FirebirdGenericResponsePacket) new FirebirdCreateBlobCommandExecutor(createPacket, connectionSession).execute().iterator().next();
        FirebirdPutBlobSegmentCommandPacket putPacket = mock(FirebirdPutBlobSegmentCommandPacket.class);
        when(putPacket.getBlobHandle()).thenReturn(result.getHandle());
        when(putPacket.getSegment()).thenReturn(content);
        new FirebirdPutBlobSegmentCommandExecutor(putPacket, connectionSession).execute();
        return result;
    }
    
    @Test
    void assertRejectBlobParameterOfCommittedTransaction() throws SQLException {
        long blobId = createClosedBlob(transactionId, new byte[]{1, 2, 3});
        commitTransaction(transactionId);
        when(packet.getTransactionId()).thenReturn(FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID));
        mockParameter(FirebirdBinaryColumnType.BLOB, blobId);
        assertThrows(InvalidSegstrIdException.class, () -> new FirebirdExecuteStatementCommandExecutor(packet, connectionSession).execute());
    }
    
    private void commitTransaction(final int endTransactionId) throws SQLException {
        FirebirdCommitTransactionPacket commitPacket = mock(FirebirdCommitTransactionPacket.class);
        when(commitPacket.getTransactionId()).thenReturn(endTransactionId);
        new FirebirdCommitTransactionCommandExecutor(commitPacket, connectionSession).execute();
    }
    
    @Test
    void assertRejectBlobParameterOfRolledBackTransaction() throws SQLException {
        long blobId = createClosedBlob(transactionId, new byte[]{1, 2, 3});
        rollbackTransaction(transactionId);
        when(packet.getTransactionId()).thenReturn(FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID));
        mockParameter(FirebirdBinaryColumnType.BLOB, blobId);
        assertThrows(InvalidSegstrIdException.class, () -> new FirebirdExecuteStatementCommandExecutor(packet, connectionSession).execute());
    }
    
    private void rollbackTransaction(final int endTransactionId) throws SQLException {
        FirebirdRollbackTransactionPacket rollbackPacket = mock(FirebirdRollbackTransactionPacket.class);
        when(rollbackPacket.getTransactionId()).thenReturn(endTransactionId);
        new FirebirdRollbackTransactionCommandExecutor(rollbackPacket, connectionSession).execute();
    }
    
    @Test
    void assertRejectBlobParameterOfOtherActiveTransaction() throws SQLException {
        long blobId = createClosedBlob(transactionId, new byte[]{1, 2, 3});
        when(packet.getTransactionId()).thenReturn(FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID));
        mockParameter(FirebirdBinaryColumnType.BLOB, blobId);
        assertThrows(InvalidSegstrIdException.class, () -> new FirebirdExecuteStatementCommandExecutor(packet, connectionSession).execute());
    }
    
    @Test
    void assertPutSegmentToUnclosedBlobHandleOfCommittedTransaction() throws SQLException {
        int blobHandle = createOpenBlob(transactionId, new byte[]{1}).getHandle();
        commitTransaction(transactionId);
        assertThrows(InvalidSegstrHandleException.class, () -> putSegment(blobHandle));
    }
    
    private void putSegment(final int blobHandle) {
        FirebirdPutBlobSegmentCommandPacket putPacket = mock(FirebirdPutBlobSegmentCommandPacket.class);
        when(putPacket.getBlobHandle()).thenReturn(blobHandle);
        when(putPacket.getSegment()).thenReturn(new byte[]{2});
        new FirebirdPutBlobSegmentCommandExecutor(putPacket, connectionSession).execute();
    }
    
    @Test
    void assertPutSegmentToUnclosedBlobHandleOfRolledBackTransaction() throws SQLException {
        int blobHandle = createOpenBlob(transactionId, new byte[]{1}).getHandle();
        rollbackTransaction(transactionId);
        assertThrows(InvalidSegstrHandleException.class, () -> putSegment(blobHandle));
    }
    
    @Test
    void assertStoredProcedureWithoutResult() throws SQLException {
        when(packet.isStoredProcedure()).thenReturn(true);
        executor = new FirebirdExecuteStatementCommandExecutor(packet, connectionSession);
        when(proxyBackendHandler.execute()).thenReturn(new QueryResponseHeader(Collections.singletonList(queryHeader)));
        when(ProxyBackendHandlerFactory.newInstance(eq(DATABASE_TYPE), any(QueryContext.class), eq(connectionSession), eq(true))).thenReturn(proxyBackendHandler);
        Collection<DatabasePacket> actual = executor.execute();
        Iterator<DatabasePacket> iterator = actual.iterator();
        assertThat(executor.getResponseType(), is(ResponseType.QUERY));
        assertThat(iterator.next(), isA(FirebirdGenericResponsePacket.class));
        assertFalse(iterator.hasNext());
        assertThat(FirebirdFetchStatementCache.getInstance().getFetchBackendHandler(CONNECTION_ID, STATEMENT_ID), is(proxyBackendHandler));
    }
}
