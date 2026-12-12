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

package org.apache.shardingsphere.proxy.frontend.mysql.command.query.binary.execute;

import com.google.common.collect.ImmutableMultimap;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.exception.mysql.exception.UnsupportedPreparedStatementException;
import org.apache.shardingsphere.database.protocol.binary.BinaryCell;
import org.apache.shardingsphere.database.protocol.binary.BinaryRow;
import org.apache.shardingsphere.database.protocol.mysql.constant.MySQLBinaryColumnType;
import org.apache.shardingsphere.database.protocol.mysql.constant.MySQLCharacterSets;
import org.apache.shardingsphere.database.protocol.mysql.constant.MySQLConstants;
import org.apache.shardingsphere.database.protocol.mysql.constant.MySQLNewParametersBoundFlag;
import org.apache.shardingsphere.database.protocol.mysql.packet.MySQLPacket;
import org.apache.shardingsphere.database.protocol.mysql.packet.command.query.MySQLColumnDefinition41Packet;
import org.apache.shardingsphere.database.protocol.mysql.packet.command.query.MySQLFieldCountPacket;
import org.apache.shardingsphere.database.protocol.mysql.packet.command.query.binary.MySQLComStmtSendLongDataPacket;
import org.apache.shardingsphere.database.protocol.mysql.packet.command.query.binary.MySQLPreparedStatementParameterType;
import org.apache.shardingsphere.database.protocol.mysql.packet.command.query.binary.execute.MySQLBinaryResultSetRowPacket;
import org.apache.shardingsphere.database.protocol.mysql.packet.command.query.binary.execute.MySQLComStmtExecutePacket;
import org.apache.shardingsphere.database.protocol.mysql.packet.command.query.binary.execute.MySQLNullBitmap;
import org.apache.shardingsphere.database.protocol.mysql.packet.generic.MySQLEofPacket;
import org.apache.shardingsphere.database.protocol.mysql.packet.generic.MySQLOKPacket;
import org.apache.shardingsphere.database.protocol.mysql.payload.MySQLPacketPayload;
import org.apache.shardingsphere.database.protocol.packet.DatabasePacket;
import org.apache.shardingsphere.infra.binder.context.segment.table.TablesContext;
import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.CommonSQLStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.SelectStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.UpdateStatementContext;
import org.apache.shardingsphere.infra.config.props.ConfigurationProperties;
import org.apache.shardingsphere.infra.exception.kernel.metadata.StaleStatementMetadataException;
import org.apache.shardingsphere.infra.hint.HintValueContext;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.resource.ResourceMetaData;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.apache.shardingsphere.infra.session.connection.ConnectionContext;
import org.apache.shardingsphere.infra.session.query.QueryContext;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.proxy.backend.connector.ProxyDatabaseConnectionManager;
import org.apache.shardingsphere.proxy.backend.context.ProxyContext;
import org.apache.shardingsphere.proxy.backend.handler.ProxyBackendHandler;
import org.apache.shardingsphere.proxy.backend.handler.ProxyBackendHandlerFactory;
import org.apache.shardingsphere.proxy.backend.mysql.response.header.query.MySQLQueryHeaderBuilder;
import org.apache.shardingsphere.proxy.backend.response.data.QueryResponseCell;
import org.apache.shardingsphere.proxy.backend.response.data.QueryResponseRow;
import org.apache.shardingsphere.proxy.backend.response.header.query.QueryHeader;
import org.apache.shardingsphere.proxy.backend.response.header.query.QueryResponseHeader;
import org.apache.shardingsphere.proxy.backend.response.header.update.UpdateResponseHeader;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.frontend.command.executor.ResponseType;
import org.apache.shardingsphere.proxy.frontend.mysql.command.query.binary.MySQLComStmtSendLongDataExecutor;
import org.apache.shardingsphere.proxy.frontend.mysql.command.query.binary.MySQLServerPreparedStatement;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionsSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.UpdateStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.tcl.CommitStatement;
import org.apache.shardingsphere.test.infra.framework.extension.mock.AutoMockExtension;
import org.apache.shardingsphere.test.infra.framework.extension.mock.StaticMockSettings;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Date;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(AutoMockExtension.class)
@StaticMockSettings({ProxyBackendHandlerFactory.class, ProxyContext.class, MySQLQueryHeaderBuilder.class})
@MockitoSettings(strictness = Strictness.LENIENT)
class MySQLComStmtExecuteExecutorTest {
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "MySQL");
    
    @Mock
    private ProxyBackendHandler proxyBackendHandler;
    
    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ConnectionSession connectionSession;
    
    @Mock
    private ProxyDatabaseConnectionManager databaseConnectionManager;
    
    @BeforeEach
    void setUp() {
        when(connectionSession.getAttributeMap().attr(MySQLConstants.CHARACTER_SET_ATTRIBUTE_KEY).get()).thenReturn(MySQLCharacterSets.UTF8MB4_GENERAL_CI);
        when(connectionSession.getDatabaseConnectionManager()).thenReturn(databaseConnectionManager);
        SQLStatementContext selectStatementContext = prepareSelectStatementContext();
        when(connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(1))
                .thenReturn(new MySQLServerPreparedStatement("SELECT * FROM tbl WHERE id = ?", selectStatementContext, new HintValueContext()));
        UpdateStatementContext updateStatementContext = mock(UpdateStatementContext.class, RETURNS_DEEP_STUBS);
        when(updateStatementContext.getSqlStatement()).thenReturn(prepareUpdateStatement());
        when(updateStatementContext.getTablesContext().getDatabaseName()).thenReturn(Optional.empty());
        when(connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(2))
                .thenReturn(new MySQLServerPreparedStatement("UPDATE tbl SET col=1 WHERE id = ?", updateStatementContext, new HintValueContext()));
        when(connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(3))
                .thenReturn(
                        new MySQLServerPreparedStatement("COMMIT", new CommonSQLStatementContext(new CommitStatement(databaseType)), new HintValueContext()));
        ConnectionContext connectionContext = mockConnectionContext();
        when(connectionSession.getConnectionContext()).thenReturn(connectionContext);
        when(ProxyContext.getInstance().getContextManager().getMetaDataContexts().getMetaData()).thenReturn(new ShardingSphereMetaData(Collections.emptyList(),
                new ResourceMetaData(Collections.emptyMap()), new RuleMetaData(Collections.emptyList()), new ConfigurationProperties(new Properties())));
    }
    
    private SQLStatementContext prepareSelectStatementContext() {
        SelectStatementContext result = mock(SelectStatementContext.class, RETURNS_DEEP_STUBS);
        when(result.getTablesContext().getDatabaseName()).thenReturn(Optional.empty());
        when(result.getSqlStatement()).thenReturn(prepareSelectStatement());
        return result;
    }
    
    private ConnectionContext mockConnectionContext() {
        ConnectionContext result = mock(ConnectionContext.class);
        when(result.getCurrentDatabaseName()).thenReturn(Optional.of("foo_db"));
        return result;
    }
    
    private SelectStatement prepareSelectStatement() {
        return SelectStatement.builder().databaseType(databaseType).projections(new ProjectionsSegment(0, 0)).build();
    }
    
    private UpdateStatement prepareUpdateStatement() {
        return UpdateStatement.builder().databaseType(databaseType).build();
    }
    
    private MySQLServerPreparedStatement prepareLongDataStatement(final MySQLBinaryColumnType columnType) {
        MySQLServerPreparedStatement result = new MySQLServerPreparedStatement("SELECT ?", prepareSelectStatementContext(), new HintValueContext());
        result.getParameterTypes().add(new MySQLPreparedStatementParameterType(MySQLBinaryColumnType.STRING, 0));
        result.getParameterColumnTypes().add(columnType);
        return result;
    }
    
    private void sendLongData(final MySQLServerPreparedStatement preparedStatement, final int paramIndex, final byte[] data) {
        when(connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(4)).thenReturn(preparedStatement);
        MySQLComStmtSendLongDataPacket packet = mock(MySQLComStmtSendLongDataPacket.class);
        when(packet.getStatementId()).thenReturn(4);
        when(packet.getParamId()).thenReturn(paramIndex);
        when(packet.getData()).thenReturn(data);
        new MySQLComStmtSendLongDataExecutor(packet, connectionSession).execute();
    }
    
    @Test
    void assertRejectExecutionAfterMetadataRefresh() throws SQLException {
        ShardingSphereTable table = new ShardingSphereTable("tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSphereSchema schema = new ShardingSphereSchema("foo_db", databaseType, Collections.singleton(table), Collections.emptyList());
        TablesContext tablesContext = new TablesContext(Collections.emptyList());
        tablesContext.getBoundTables().add(table);
        SelectStatementContext statementContext = mock(SelectStatementContext.class);
        when(statementContext.getSqlStatement()).thenReturn(prepareSelectStatement());
        when(statementContext.getTablesContext()).thenReturn(tablesContext);
        when(connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(4))
                .thenReturn(new MySQLServerPreparedStatement("SELECT * FROM tbl", statementContext, new HintValueContext()));
        MySQLComStmtExecutePacket packet = mock(MySQLComStmtExecutePacket.class);
        when(packet.getStatementId()).thenReturn(4);
        schema.removeTable("tbl");
        assertThrows(StaleStatementMetadataException.class, () -> new MySQLComStmtExecuteExecutor(packet, connectionSession).execute());
        verify(statementContext, never()).bindParameters(anyList());
        verify(proxyBackendHandler, never()).execute();
    }
    
    @Test
    void assertIsQueryResponse() throws SQLException {
        MySQLComStmtExecutePacket packet = mock(MySQLComStmtExecutePacket.class);
        when(packet.getStatementId()).thenReturn(1);
        MySQLComStmtExecuteExecutor executor = new MySQLComStmtExecuteExecutor(packet, connectionSession);
        QueryHeader queryHeader = mock(QueryHeader.class);
        when(queryHeader.getColumnTypeName()).thenReturn("VARCHAR");
        when(proxyBackendHandler.execute()).thenReturn(new QueryResponseHeader(Collections.singletonList(queryHeader)));
        when(proxyBackendHandler.next()).thenReturn(true, false);
        when(proxyBackendHandler.getRowData()).thenReturn(new QueryResponseRow(Collections.singletonList(new QueryResponseCell(Types.INTEGER, 1))));
        when(ProxyBackendHandlerFactory.newInstance(eq(databaseType), any(QueryContext.class), eq(connectionSession), anyBoolean())).thenReturn(proxyBackendHandler);
        Iterator<DatabasePacket> actual = executor.execute().iterator();
        assertThat(executor.getResponseType(), is(ResponseType.QUERY));
        assertThat(actual.next(), isA(MySQLFieldCountPacket.class));
        assertThat(actual.next(), isA(MySQLColumnDefinition41Packet.class));
        assertThat(actual.next(), isA(MySQLEofPacket.class));
        assertFalse(actual.hasNext());
        assertTrue(executor.next());
        MySQLPacket actualQueryRowPacket = executor.getQueryRowPacket();
        assertThat(actualQueryRowPacket, isA(MySQLBinaryResultSetRowPacket.class));
        MySQLPacketPayload payload = mock(MySQLPacketPayload.class);
        actualQueryRowPacket.write(payload);
        verify(payload).writeInt4(1);
        executor.close();
        verify(proxyBackendHandler).close();
    }
    
    @ParameterizedTest(name = "{0}: {1}: native={2}")
    @MethodSource("yearValues")
    void assertGetQueryRowPacketWithYear(final int jdbcType, final Object year, final boolean nativeYear, final byte[] expected) throws SQLException {
        MySQLComStmtExecutePacket packet = mock(MySQLComStmtExecutePacket.class);
        when(packet.getStatementId()).thenReturn(1);
        QueryHeader yearHeader = createQueryHeader(jdbcType, "YEAR");
        if (nativeYear) {
            yearHeader.getProtocolAttributes().put(MySQLQueryHeaderBuilder.COLUMN_TYPE, MySQLBinaryColumnType.YEAR);
        }
        when(proxyBackendHandler.execute()).thenReturn(new QueryResponseHeader(Arrays.asList(
                yearHeader,
                createQueryHeader(Types.INTEGER, "INTEGER"),
                createQueryHeader(Types.VARCHAR, "VARCHAR"),
                createQueryHeader(Types.DATE, "DATE"),
                createQueryHeader(Types.SMALLINT, "SMALLINT"))));
        when(ProxyBackendHandlerFactory.newInstance(eq(databaseType), any(QueryContext.class), eq(connectionSession), anyBoolean())).thenReturn(proxyBackendHandler);
        when(proxyBackendHandler.getRowData()).thenReturn(new QueryResponseRow(Arrays.asList(
                new QueryResponseCell(jdbcType, year, "YEAR"),
                new QueryResponseCell(Types.INTEGER, 42),
                new QueryResponseCell(Types.VARCHAR, "foo"),
                new QueryResponseCell(Types.DATE, Date.valueOf("2023-01-02"), "DATE"),
                new QueryResponseCell(Types.SMALLINT, 7, "SMALLINT"))));
        MySQLComStmtExecuteExecutor executor = new MySQLComStmtExecuteExecutor(packet, connectionSession);
        executor.execute();
        DatabasePacket actual = executor.getQueryRowPacket();
        ByteBuf buffer = Unpooled.buffer();
        try {
            actual.write(new MySQLPacketPayload(buffer, StandardCharsets.UTF_8));
            assertThat(ByteBufUtil.getBytes(buffer), is(expected));
        } finally {
            buffer.release();
        }
    }
    
    private QueryHeader createQueryHeader(final int jdbcType, final String typeName) {
        return new QueryHeader("foo_db", "foo_table", "foo_column", "foo_column", jdbcType, typeName, 4, 0, false, false, false, false);
    }
    
    private static Stream<Arguments> yearValues() {
        return Stream.of(
                Arguments.of(Types.DATE, 0, true, new byte[]{0, 0, 0, 0, 42, 0, 0, 0, 3, 'f', 'o', 'o', 4, -25, 7, 1, 2, 7, 0}),
                Arguments.of(Types.DATE, 2000, true, new byte[]{0, 0, -48, 7, 42, 0, 0, 0, 3, 'f', 'o', 'o', 4, -25, 7, 1, 2, 7, 0}),
                Arguments.of(Types.SMALLINT, 2023, true, new byte[]{0, 0, -25, 7, 42, 0, 0, 0, 3, 'f', 'o', 'o', 4, -25, 7, 1, 2, 7, 0}),
                Arguments.of(Types.DATE, null, true, new byte[]{0, 4, 42, 0, 0, 0, 3, 'f', 'o', 'o', 4, -25, 7, 1, 2, 7, 0}),
                Arguments.of(Types.INTEGER, 0, false, new byte[]{0, 0, 0, 0, 0, 0, 42, 0, 0, 0, 3, 'f', 'o', 'o', 4, -25, 7, 1, 2, 7, 0}),
                Arguments.of(Types.SMALLINT, 2023, false, new byte[]{0, 0, -25, 7, 42, 0, 0, 0, 3, 'f', 'o', 'o', 4, -25, 7, 1, 2, 7, 0}),
                Arguments.of(Types.DATE, Date.valueOf("2023-01-02"), false, new byte[]{0, 0, 4, -25, 7, 1, 2, 42, 0, 0, 0, 3, 'f', 'o', 'o', 4, -25, 7, 1, 2, 7, 0}));
    }
    
    @Test
    void assertGetQueryRowPacketWithTimeZone() throws SQLException {
        TimeZone originalTimeZone = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"));
            MySQLComStmtExecutePacket packet = mock(MySQLComStmtExecutePacket.class);
            when(packet.getStatementId()).thenReturn(1);
            QueryHeader timestampHeader = new QueryHeader("foo_db", "foo_table", "foo_timestamp", "foo_timestamp", Types.TIMESTAMP, "TIMESTAMP", 26, 6, true, false, false, false);
            timestampHeader.getProtocolAttributes().put(MySQLQueryHeaderBuilder.TIMESTAMP_INSTANT, Boolean.TRUE);
            Connection connection = mock(Connection.class);
            when(databaseConnectionManager.getCachedConnections()).thenReturn(ImmutableMultimap.of("foo_db.foo_ds_0", connection));
            when(MySQLQueryHeaderBuilder.isTimestampInstantPreserved(connection)).thenReturn(true);
            QueryHeader datetimeHeader = new QueryHeader("foo_db", "foo_table", "foo_datetime", "foo_datetime", Types.TIMESTAMP, "DATETIME", 26, 6, true, false, false, false);
            QueryHeader integerHeader = new QueryHeader("foo_db", "foo_table", "foo_integer", "foo_integer", Types.INTEGER, "INTEGER", 10, 0, true, false, false, false);
            QueryHeader yearHeader = new QueryHeader("foo_db", "foo_table", "foo_year", "foo_year", Types.DATE, "YEAR", 4, 0, false, false, false, false);
            yearHeader.getProtocolAttributes().put(MySQLQueryHeaderBuilder.COLUMN_TYPE, MySQLBinaryColumnType.YEAR);
            when(proxyBackendHandler.execute()).thenReturn(new QueryResponseHeader(Arrays.asList(timestampHeader, datetimeHeader, yearHeader, integerHeader, integerHeader, timestampHeader)));
            LocalDateTime datetime = LocalDateTime.of(2023, 12, 31, 23, 59, 59, 654321000);
            when(proxyBackendHandler.getRowData()).thenReturn(new QueryResponseRow(Arrays.asList(
                    new QueryResponseCell(Types.TIMESTAMP, Timestamp.from(Instant.parse("2024-01-02T03:04:05.123456Z"))),
                    new QueryResponseCell(Types.TIMESTAMP, datetime),
                    new QueryResponseCell(Types.DATE, 0, "YEAR"),
                    new QueryResponseCell(Types.INTEGER, 7),
                    new QueryResponseCell(Types.INTEGER, 0),
                    new QueryResponseCell(Types.TIMESTAMP, null))));
            when(ProxyBackendHandlerFactory.newInstance(eq(databaseType), any(QueryContext.class), eq(connectionSession), anyBoolean())).thenReturn(proxyBackendHandler);
            MySQLComStmtExecuteExecutor executor = new MySQLComStmtExecuteExecutor(packet, connectionSession);
            executor.execute();
            MySQLPacket actual = executor.getQueryRowPacket();
            MySQLPacket expected = new MySQLBinaryResultSetRowPacket(new BinaryRow(Arrays.asList(
                    new BinaryCell(MySQLBinaryColumnType.TIMESTAMP, LocalDateTime.of(2024, 1, 2, 3, 4, 5, 123456000)),
                    new BinaryCell(MySQLBinaryColumnType.TIMESTAMP, datetime),
                    new BinaryCell(MySQLBinaryColumnType.YEAR, 0),
                    new BinaryCell(MySQLBinaryColumnType.LONG, 7),
                    new BinaryCell(MySQLBinaryColumnType.LONG, 0),
                    new BinaryCell(MySQLBinaryColumnType.TIMESTAMP, null))));
            ByteBuf actualBuffer = Unpooled.buffer();
            ByteBuf expectedBuffer = Unpooled.buffer();
            try {
                actual.write(new MySQLPacketPayload(actualBuffer, StandardCharsets.UTF_8));
                expected.write(new MySQLPacketPayload(expectedBuffer, StandardCharsets.UTF_8));
                assertThat(actualBuffer, is(expectedBuffer));
            } finally {
                actualBuffer.release();
                expectedBuffer.release();
            }
        } finally {
            TimeZone.setDefault(originalTimeZone);
        }
    }
    
    @Test
    void assertGetQueryRowPacketWithIneligibleConnection() throws SQLException {
        TimeZone originalTimeZone = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"));
            MySQLComStmtExecutePacket packet = mock(MySQLComStmtExecutePacket.class);
            when(packet.getStatementId()).thenReturn(1);
            QueryHeader header = new QueryHeader("foo_db", "foo_table", "foo_timestamp", "foo_timestamp", Types.TIMESTAMP, "TIMESTAMP", 26, 6, true, false, false, false);
            header.getProtocolAttributes().put(MySQLQueryHeaderBuilder.TIMESTAMP_INSTANT, Boolean.TRUE);
            Connection preservedConnection = mock(Connection.class);
            Connection ineligibleConnection = mock(Connection.class);
            when(databaseConnectionManager.getCachedConnections()).thenReturn(ImmutableMultimap.of("foo_db.foo_ds_0", preservedConnection, "bar_db.foo_ds_1", ineligibleConnection));
            when(MySQLQueryHeaderBuilder.isTimestampInstantPreserved(preservedConnection)).thenReturn(true);
            Timestamp timestamp = Timestamp.from(Instant.parse("2024-01-02T03:04:05.123456Z"));
            when(proxyBackendHandler.execute()).thenReturn(new QueryResponseHeader(Collections.singletonList(header)));
            when(proxyBackendHandler.getRowData()).thenReturn(new QueryResponseRow(Collections.singletonList(new QueryResponseCell(Types.TIMESTAMP, timestamp))));
            when(ProxyBackendHandlerFactory.newInstance(eq(databaseType), any(QueryContext.class), eq(connectionSession), anyBoolean())).thenReturn(proxyBackendHandler);
            MySQLComStmtExecuteExecutor executor = new MySQLComStmtExecuteExecutor(packet, connectionSession);
            executor.execute();
            MySQLPacket actual = executor.getQueryRowPacket();
            MySQLPacket expected = new MySQLBinaryResultSetRowPacket(new BinaryRow(Collections.singletonList(new BinaryCell(MySQLBinaryColumnType.TIMESTAMP, timestamp))));
            ByteBuf actualBuffer = Unpooled.buffer();
            ByteBuf expectedBuffer = Unpooled.buffer();
            try {
                actual.write(new MySQLPacketPayload(actualBuffer, StandardCharsets.UTF_8));
                expected.write(new MySQLPacketPayload(expectedBuffer, StandardCharsets.UTF_8));
                assertThat(actualBuffer, is(expectedBuffer));
            } finally {
                actualBuffer.release();
                expectedBuffer.release();
            }
        } finally {
            TimeZone.setDefault(originalTimeZone);
        }
    }
    
    @Test
    void assertIsUpdateResponse() throws SQLException {
        MySQLComStmtExecutePacket packet = mock(MySQLComStmtExecutePacket.class);
        when(packet.getStatementId()).thenReturn(2);
        when(packet.getNewParametersBoundFlag()).thenReturn(MySQLNewParametersBoundFlag.PARAMETER_TYPE_EXIST);
        when(packet.getNewParameterTypes()).thenReturn(Collections.singletonList(new MySQLPreparedStatementParameterType(MySQLBinaryColumnType.LONG, 0)));
        when(packet.readParameters(anyList(), any(), anyList())).thenReturn(Collections.singletonList(1));
        MySQLComStmtExecuteExecutor executor = new MySQLComStmtExecuteExecutor(packet, connectionSession);
        when(proxyBackendHandler.execute()).thenReturn(new UpdateResponseHeader(UpdateStatement.builder().databaseType(databaseType).build()));
        when(ProxyBackendHandlerFactory.newInstance(eq(databaseType), any(QueryContext.class), eq(connectionSession), anyBoolean())).thenReturn(proxyBackendHandler);
        Iterator<DatabasePacket> actual = executor.execute().iterator();
        assertThat(executor.getResponseType(), is(ResponseType.UPDATE));
        assertThat(actual.next(), isA(MySQLOKPacket.class));
        assertFalse(actual.hasNext());
    }
    
    @Test
    void assertExecutePreparedCommit() throws SQLException {
        MySQLComStmtExecutePacket packet = mock(MySQLComStmtExecutePacket.class);
        when(packet.getStatementId()).thenReturn(3);
        MySQLComStmtExecuteExecutor executor = new MySQLComStmtExecuteExecutor(packet, connectionSession);
        ProxyBackendHandler proxyBackendHandler = mock(ProxyBackendHandler.class);
        when(proxyBackendHandler.execute()).thenReturn(new UpdateResponseHeader(new CommitStatement(databaseType)));
        when(ProxyBackendHandlerFactory.newInstance(eq(databaseType), any(QueryContext.class), eq(connectionSession), eq(true))).thenReturn(proxyBackendHandler);
        Iterator<DatabasePacket> actual = executor.execute().iterator();
        assertThat(executor.getResponseType(), is(ResponseType.UPDATE));
        assertThat(actual.next(), isA(MySQLOKPacket.class));
        assertFalse(actual.hasNext());
        executor.close();
        verify(proxyBackendHandler).close();
    }
    
    @Test
    void assertSingleNullParameter() throws SQLException {
        MySQLComStmtExecutePacket packet = mock(MySQLComStmtExecutePacket.class);
        when(packet.getStatementId()).thenReturn(1);
        SelectStatement selectStatement = mock(SelectStatement.class);
        SelectStatementContext selectStatementContext = mock(SelectStatementContext.class, RETURNS_DEEP_STUBS);
        when(selectStatementContext.getSqlStatement()).thenReturn(selectStatement);
        when(selectStatementContext.getTablesContext().getDatabaseName()).thenReturn(Optional.empty());
        when(selectStatement.getParameterCount()).thenReturn(1);
        when(connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(1))
                .thenReturn(new MySQLServerPreparedStatement("SELECT * FROM tbl WHERE id = ?", selectStatementContext, new HintValueContext()));
        when(packet.getNewParameterTypes()).thenReturn(Collections.emptyList());
        when(packet.getNewParametersBoundFlag()).thenReturn(MySQLNewParametersBoundFlag.PARAMETER_TYPE_NOT_EXIST);
        MySQLNullBitmap nullBitmap = mock(MySQLNullBitmap.class);
        when(nullBitmap.isNullParameter(0)).thenReturn(true);
        when(packet.getNullBitmap()).thenReturn(nullBitmap);
        when(packet.readParameters(anyList(), any(), anyList())).thenAnswer(invocation -> Collections.singletonList(null));
        MySQLComStmtExecuteExecutor executor = new MySQLComStmtExecuteExecutor(packet, connectionSession);
        when(proxyBackendHandler.execute()).thenReturn(new UpdateResponseHeader(selectStatement));
        AtomicReference<QueryContext> actualQueryContext = new AtomicReference<>();
        when(ProxyBackendHandlerFactory.newInstance(eq(databaseType), any(QueryContext.class), eq(connectionSession), anyBoolean())).thenAnswer(invocation -> {
            actualQueryContext.set(invocation.getArgument(1));
            return proxyBackendHandler;
        });
        Iterator<DatabasePacket> actual = executor.execute().iterator();
        assertThat(actual.next(), isA(MySQLOKPacket.class));
        assertFalse(actual.hasNext());
        assertThat(actualQueryContext.get().getParameters(), contains((Object) null));
        ArgumentCaptor<List<MySQLPreparedStatementParameterType>> parameterTypesCaptor = ArgumentCaptor.forClass(List.class);
        verify(packet).readParameters(parameterTypesCaptor.capture(), any(), anyList());
        assertThat(parameterTypesCaptor.getValue().size(), is(1));
        assertThat(parameterTypesCaptor.getValue().get(0).getColumnType(), is(MySQLBinaryColumnType.NULL));
    }
    
    @Test
    void assertAllNullParameters() throws SQLException {
        MySQLComStmtExecutePacket packet = mock(MySQLComStmtExecutePacket.class);
        when(packet.getStatementId()).thenReturn(1);
        SelectStatement selectStatement = mock(SelectStatement.class);
        SelectStatementContext selectStatementContext = mock(SelectStatementContext.class, RETURNS_DEEP_STUBS);
        when(selectStatementContext.getSqlStatement()).thenReturn(selectStatement);
        when(selectStatementContext.getTablesContext().getDatabaseName()).thenReturn(Optional.empty());
        when(selectStatement.getParameterCount()).thenReturn(2);
        when(connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(1))
                .thenReturn(new MySQLServerPreparedStatement("SELECT * FROM tbl WHERE col1 = ? AND col2 = ?", selectStatementContext, new HintValueContext()));
        when(packet.getNewParameterTypes()).thenReturn(Collections.emptyList());
        when(packet.getNewParametersBoundFlag()).thenReturn(MySQLNewParametersBoundFlag.PARAMETER_TYPE_NOT_EXIST);
        MySQLNullBitmap nullBitmap = mock(MySQLNullBitmap.class);
        when(nullBitmap.isNullParameter(0)).thenReturn(true);
        when(nullBitmap.isNullParameter(1)).thenReturn(true);
        when(packet.getNullBitmap()).thenReturn(nullBitmap);
        when(packet.readParameters(anyList(), any(), anyList())).thenReturn(Arrays.asList(null, null));
        MySQLComStmtExecuteExecutor executor = new MySQLComStmtExecuteExecutor(packet, connectionSession);
        when(proxyBackendHandler.execute()).thenReturn(new UpdateResponseHeader(selectStatement));
        AtomicReference<QueryContext> actualQueryContext = new AtomicReference<>();
        when(ProxyBackendHandlerFactory.newInstance(eq(databaseType), any(QueryContext.class), eq(connectionSession), anyBoolean())).thenAnswer(invocation -> {
            actualQueryContext.set(invocation.getArgument(1));
            return proxyBackendHandler;
        });
        Iterator<DatabasePacket> actual = executor.execute().iterator();
        assertThat(actual.next(), isA(MySQLOKPacket.class));
        assertFalse(actual.hasNext());
        assertThat(actualQueryContext.get().getParameters(), contains((Object) null, null));
        ArgumentCaptor<List<MySQLPreparedStatementParameterType>> parameterTypesCaptor = ArgumentCaptor.forClass(List.class);
        verify(packet).readParameters(parameterTypesCaptor.capture(), any(), anyList());
        assertThat(parameterTypesCaptor.getValue().size(), is(2));
        assertThat(parameterTypesCaptor.getValue().get(0).getColumnType(), is(MySQLBinaryColumnType.NULL));
        assertThat(parameterTypesCaptor.getValue().get(1).getColumnType(), is(MySQLBinaryColumnType.NULL));
    }
    
    @Test
    void assertThrowExceptionWhenMissingTypesContainNonNullParameter() {
        MySQLComStmtExecutePacket packet = mock(MySQLComStmtExecutePacket.class);
        when(packet.getStatementId()).thenReturn(1);
        SelectStatement selectStatement = mock(SelectStatement.class);
        SelectStatementContext selectStatementContext = mock(SelectStatementContext.class, RETURNS_DEEP_STUBS);
        when(selectStatementContext.getSqlStatement()).thenReturn(selectStatement);
        when(selectStatementContext.getTablesContext().getDatabaseName()).thenReturn(Optional.empty());
        when(selectStatement.getParameterCount()).thenReturn(2);
        when(connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(1))
                .thenReturn(new MySQLServerPreparedStatement("SELECT * FROM tbl WHERE col1 = ? AND col2 = ?", selectStatementContext, new HintValueContext()));
        when(packet.getNewParameterTypes()).thenReturn(Collections.emptyList());
        when(packet.getNewParametersBoundFlag()).thenReturn(MySQLNewParametersBoundFlag.PARAMETER_TYPE_NOT_EXIST);
        MySQLNullBitmap nullBitmap = mock(MySQLNullBitmap.class);
        when(nullBitmap.isNullParameter(0)).thenReturn(true);
        when(nullBitmap.isNullParameter(1)).thenReturn(false);
        when(packet.getNullBitmap()).thenReturn(nullBitmap);
        assertThrows(UnsupportedPreparedStatementException.class, () -> new MySQLComStmtExecuteExecutor(packet, connectionSession).execute());
    }
    
    @Test
    void assertUseNewParameterTypesWhenPresent() throws SQLException {
        MySQLComStmtExecutePacket packet = mock(MySQLComStmtExecutePacket.class);
        when(packet.getStatementId()).thenReturn(1);
        when(packet.getNewParametersBoundFlag()).thenReturn(MySQLNewParametersBoundFlag.PARAMETER_TYPE_EXIST);
        List<MySQLPreparedStatementParameterType> expectedTypes = Collections.singletonList(new MySQLPreparedStatementParameterType(MySQLBinaryColumnType.LONG, 0));
        when(packet.getNewParameterTypes()).thenReturn(expectedTypes);
        when(packet.readParameters(anyList(), any(), anyList())).thenReturn(Collections.singletonList(1));
        MySQLComStmtExecuteExecutor executor = new MySQLComStmtExecuteExecutor(packet, connectionSession);
        when(proxyBackendHandler.execute()).thenReturn(new UpdateResponseHeader(UpdateStatement.builder().databaseType(databaseType).build()));
        when(ProxyBackendHandlerFactory.newInstance(eq(databaseType), any(QueryContext.class), eq(connectionSession), anyBoolean())).thenReturn(proxyBackendHandler);
        Iterator<DatabasePacket> actual = executor.execute().iterator();
        assertThat(actual.next(), isA(MySQLOKPacket.class));
        assertFalse(actual.hasNext());
        ArgumentCaptor<List<MySQLPreparedStatementParameterType>> parameterTypesCaptor = ArgumentCaptor.forClass(List.class);
        verify(packet).readParameters(parameterTypesCaptor.capture(), any(), anyList());
        assertThat(parameterTypesCaptor.getValue(), is(expectedTypes));
    }
    
    @Test
    void assertUseCachedParameterTypesWhenPresent() throws SQLException {
        MySQLComStmtExecutePacket packet = mock(MySQLComStmtExecutePacket.class);
        when(packet.getStatementId()).thenReturn(1);
        when(packet.getNewParametersBoundFlag()).thenReturn(MySQLNewParametersBoundFlag.PARAMETER_TYPE_NOT_EXIST);
        when(packet.getNewParameterTypes()).thenReturn(Collections.emptyList());
        when(packet.readParameters(anyList(), any(), anyList())).thenReturn(Collections.singletonList(1));
        MySQLPreparedStatementParameterType expectedType = new MySQLPreparedStatementParameterType(MySQLBinaryColumnType.LONG, 0);
        MySQLServerPreparedStatement preparedStatement = new MySQLServerPreparedStatement("SELECT * FROM tbl WHERE id = ?", prepareSelectStatementContext(), new HintValueContext());
        preparedStatement.getParameterTypes().add(expectedType);
        when(connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(1)).thenReturn(preparedStatement);
        MySQLComStmtExecuteExecutor executor = new MySQLComStmtExecuteExecutor(packet, connectionSession);
        when(proxyBackendHandler.execute()).thenReturn(new UpdateResponseHeader(UpdateStatement.builder().databaseType(databaseType).build()));
        when(ProxyBackendHandlerFactory.newInstance(eq(databaseType), any(QueryContext.class), eq(connectionSession), anyBoolean())).thenReturn(proxyBackendHandler);
        Iterator<DatabasePacket> actual = executor.execute().iterator();
        assertThat(actual.next(), isA(MySQLOKPacket.class));
        assertFalse(actual.hasNext());
        ArgumentCaptor<List<MySQLPreparedStatementParameterType>> parameterTypesCaptor = ArgumentCaptor.forClass(List.class);
        verify(packet).readParameters(parameterTypesCaptor.capture(), any(), anyList());
        assertThat(parameterTypesCaptor.getValue(), contains(expectedType));
    }
    
    @Test
    void assertExecuteWithCharacterLongData() throws SQLException {
        MySQLServerPreparedStatement preparedStatement = prepareLongDataStatement(MySQLBinaryColumnType.VAR_STRING);
        byte[] value = "中".getBytes(StandardCharsets.UTF_8);
        sendLongData(preparedStatement, 0, Arrays.copyOfRange(value, 0, 1));
        sendLongData(preparedStatement, 0, Arrays.copyOfRange(value, 1, value.length));
        MySQLComStmtExecutePacket packet = mock(MySQLComStmtExecutePacket.class);
        when(packet.getStatementId()).thenReturn(4);
        when(packet.readParameters(anyList(), any(), anyList())).thenReturn(new ArrayList<>(Collections.singletonList(null)));
        MySQLPacketPayload payload = mock(MySQLPacketPayload.class);
        when(payload.getCharset()).thenReturn(StandardCharsets.UTF_8);
        when(packet.getPayload()).thenReturn(payload);
        when(proxyBackendHandler.execute()).thenReturn(new UpdateResponseHeader(prepareSelectStatement()));
        AtomicReference<QueryContext> actualQueryContext = new AtomicReference<>();
        when(ProxyBackendHandlerFactory.newInstance(eq(databaseType), any(QueryContext.class), eq(connectionSession), anyBoolean())).thenAnswer(invocation -> {
            actualQueryContext.set(invocation.getArgument(1));
            return proxyBackendHandler;
        });
        new MySQLComStmtExecuteExecutor(packet, connectionSession).execute();
        assertThat(actualQueryContext.get().getParameters(), contains("中"));
        assertTrue(preparedStatement.getLongDataIndexes().isEmpty());
    }
    
    @Test
    void assertClearLongDataWhenReadingParametersFails() throws SQLException {
        MySQLServerPreparedStatement preparedStatement = prepareLongDataStatement(MySQLBinaryColumnType.BLOB);
        sendLongData(preparedStatement, 0, "foo_data".getBytes(StandardCharsets.UTF_8));
        MySQLComStmtExecutePacket packet = mock(MySQLComStmtExecutePacket.class);
        when(packet.getStatementId()).thenReturn(4);
        SQLException expected = new SQLException("expected");
        when(packet.readParameters(anyList(), any(), anyList())).thenThrow(expected);
        SQLException actual = assertThrows(SQLException.class, () -> new MySQLComStmtExecuteExecutor(packet, connectionSession).execute());
        assertThat(actual, is(expected));
        assertTrue(preparedStatement.getLongDataIndexes().isEmpty());
    }
    
    @Test
    void assertClearLongDataBeforeBackendFailure() throws SQLException {
        MySQLServerPreparedStatement preparedStatement = prepareLongDataStatement(MySQLBinaryColumnType.BLOB);
        sendLongData(preparedStatement, 0, "foo_data".getBytes(StandardCharsets.UTF_8));
        MySQLComStmtExecutePacket packet = mock(MySQLComStmtExecutePacket.class);
        when(packet.getStatementId()).thenReturn(4);
        when(packet.readParameters(anyList(), any(), anyList())).thenReturn(new ArrayList<>(Collections.singletonList(null)));
        MySQLPacketPayload payload = mock(MySQLPacketPayload.class);
        when(payload.getCharset()).thenReturn(StandardCharsets.UTF_8);
        when(packet.getPayload()).thenReturn(payload);
        SQLException expected = new SQLException("expected");
        when(proxyBackendHandler.execute()).thenThrow(expected);
        when(ProxyBackendHandlerFactory.newInstance(eq(databaseType), any(QueryContext.class), eq(connectionSession), anyBoolean())).thenReturn(proxyBackendHandler);
        SQLException actual = assertThrows(SQLException.class, () -> new MySQLComStmtExecuteExecutor(packet, connectionSession).execute());
        assertThat(actual, is(expected));
        assertTrue(preparedStatement.getLongDataIndexes().isEmpty());
    }
    
    @Test
    void assertKeepTooLargeLongDataErrorAfterExecute() throws SQLException {
        MySQLServerPreparedStatement preparedStatement = prepareLongDataStatement(MySQLBinaryColumnType.BLOB);
        byte[] chunk = new byte[1024 * 1024];
        for (int i = 0; i < 64; i++) {
            sendLongData(preparedStatement, 0, chunk);
        }
        sendLongData(preparedStatement, 0, new byte[1]);
        MySQLComStmtExecutePacket packet = mock(MySQLComStmtExecutePacket.class);
        when(packet.getStatementId()).thenReturn(4);
        assertThrows(SQLException.class, () -> new MySQLComStmtExecuteExecutor(packet, connectionSession).execute());
        assertThrows(SQLException.class, preparedStatement::getLongDataIndexes);
        verify(packet, never()).readParameters(anyList(), any(), anyList());
    }
}
