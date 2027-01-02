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

package org.apache.shardingsphere.proxy.frontend.postgresql.command.query.extended.describe;

import lombok.SneakyThrows;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.exception.core.exception.syntax.column.ColumnNotFoundException;
import org.apache.shardingsphere.database.protocol.packet.DatabasePacket;
import org.apache.shardingsphere.database.protocol.postgresql.constant.PostgreSQLValueFormat;
import org.apache.shardingsphere.database.protocol.postgresql.packet.command.query.PostgreSQLColumnDescription;
import org.apache.shardingsphere.database.protocol.postgresql.packet.command.query.PostgreSQLNoDataPacket;
import org.apache.shardingsphere.database.protocol.postgresql.packet.command.query.PostgreSQLParameterDescriptionPacket;
import org.apache.shardingsphere.database.protocol.postgresql.packet.command.query.PostgreSQLRowDescriptionPacket;
import org.apache.shardingsphere.database.protocol.postgresql.packet.command.query.extended.PostgreSQLBinaryColumnType;
import org.apache.shardingsphere.database.protocol.postgresql.packet.command.query.extended.describe.PostgreSQLComDescribePacket;
import org.apache.shardingsphere.database.protocol.postgresql.payload.PostgreSQLPacketPayload;
import org.apache.shardingsphere.database.protocol.postgresql.type.ColumnTypeOIDLoader;
import org.apache.shardingsphere.database.protocol.postgresql.type.ColumnTypeOIDResolver;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.Projection;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.ProjectionsContext;
import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.InsertStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.SelectStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.UpdateStatementContext;
import org.apache.shardingsphere.infra.config.props.ConfigurationProperties;
import org.apache.shardingsphere.infra.exception.generic.UnsupportedSQLOperationException;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.ConnectionMode;
import org.apache.shardingsphere.infra.hint.HintValueContext;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.resource.unit.StorageUnit;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereColumn;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.apache.shardingsphere.infra.parser.SQLParserEngine;
import org.apache.shardingsphere.infra.parser.ShardingSphereSQLParserEngine;
import org.apache.shardingsphere.infra.session.connection.ConnectionContext;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.mode.manager.ContextManager;
import org.apache.shardingsphere.proxy.backend.connector.ProxyDatabaseConnectionManager;
import org.apache.shardingsphere.proxy.backend.context.ProxyContext;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.backend.session.ServerPreparedStatementRegistry;
import org.apache.shardingsphere.proxy.frontend.postgresql.command.PortalContext;
import org.apache.shardingsphere.proxy.frontend.postgresql.command.query.extended.Portal;
import org.apache.shardingsphere.proxy.frontend.postgresql.command.query.extended.PostgreSQLServerPreparedStatement;
import org.apache.shardingsphere.sql.parser.engine.api.CacheOption;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.apache.shardingsphere.sqltranslator.rule.SQLTranslatorRule;
import org.apache.shardingsphere.sqltranslator.rule.builder.DefaultSQLTranslatorRuleConfigurationBuilder;
import org.apache.shardingsphere.test.infra.framework.extension.mock.AutoMockExtension;
import org.apache.shardingsphere.test.infra.framework.extension.mock.StaticMockSettings;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.internal.configuration.plugins.Plugins;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.sql.Connection;
import java.sql.ParameterMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.Properties;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(AutoMockExtension.class)
@StaticMockSettings({ProxyContext.class, ColumnTypeOIDLoader.class})
@MockitoSettings(strictness = Strictness.LENIENT)
class PostgreSQLComDescribeExecutorTest {
    
    private static final String DATABASE_NAME = "postgres";
    
    private static final String TABLE_NAME = "t_order";
    
    private static final DatabaseType DATABASE_TYPE = TypedSPILoader.getService(DatabaseType.class, "PostgreSQL");
    
    private static final SQLParserEngine SQL_PARSER_ENGINE = new ShardingSphereSQLParserEngine(DATABASE_TYPE, new CacheOption(2000, 65535L), new CacheOption(128, 1024L));
    
    @Mock
    private PortalContext portalContext;
    
    @Mock
    private PostgreSQLComDescribePacket packet;
    
    @Mock
    private ConnectionSession connectionSession;
    
    @Mock
    private ColumnTypeOIDResolver columnTypeOIDResolver;
    
    private Map<Integer, Integer> columnTypeOIDs;
    
    @InjectMocks
    private PostgreSQLComDescribeExecutor executor;
    
    @BeforeEach
    void setUp() throws SQLException {
        when(connectionSession.getProtocolType()).thenReturn(DATABASE_TYPE);
        columnTypeOIDs = Collections.emptyMap();
        when(ColumnTypeOIDLoader.load(any(Connection.class), any(ResultSetMetaData.class), any(ColumnTypeOIDResolver.class))).thenAnswer(ignored -> columnTypeOIDs);
    }
    
    @Test
    void assertDescribePortal() throws SQLException {
        when(packet.getType()).thenReturn('P');
        when(packet.getName()).thenReturn("P_1");
        Portal portal = mock(Portal.class);
        PostgreSQLRowDescriptionPacket expected = mock(PostgreSQLRowDescriptionPacket.class);
        when(portal.describe()).thenReturn(expected);
        when(portalContext.get("P_1")).thenReturn(portal);
        Collection<DatabasePacket> actual = executor.execute();
        assertThat(actual.size(), is(1));
        assertThat(actual.iterator().next(), is(expected));
    }
    
    @Test
    void assertDescribePreparedStatementWithExistingRowDescription() throws SQLException {
        when(packet.getType()).thenReturn('S');
        String statementId = "S_exist";
        when(packet.getName()).thenReturn(statementId);
        String sql = "SELECT 1";
        SQLStatement sqlStatement = SQL_PARSER_ENGINE.parse(sql, false);
        SQLStatementContext sqlStatementContext = mock(SelectStatementContext.class);
        when(sqlStatementContext.getSqlStatement()).thenReturn(sqlStatement);
        ServerPreparedStatementRegistry serverPreparedStatementRegistry = new ServerPreparedStatementRegistry();
        when(connectionSession.getServerPreparedStatementRegistry()).thenReturn(serverPreparedStatementRegistry);
        PostgreSQLServerPreparedStatement preparedStatement = new PostgreSQLServerPreparedStatement(sql, sqlStatementContext, new HintValueContext(), new ArrayList<>(), Collections.emptyList());
        preparedStatement.setRowDescription(PostgreSQLNoDataPacket.getInstance());
        serverPreparedStatementRegistry.addPreparedStatement(statementId, preparedStatement);
        Collection<DatabasePacket> actual = executor.execute();
        Iterator<DatabasePacket> actualIterator = actual.iterator();
        PostgreSQLParameterDescriptionPacket parameterDescription = (PostgreSQLParameterDescriptionPacket) actualIterator.next();
        PostgreSQLPacketPayload mockPayload = mock(PostgreSQLPacketPayload.class);
        parameterDescription.write(mockPayload);
        verify(mockPayload).writeInt2(0);
        assertThat(actualIterator.next(), is(PostgreSQLNoDataPacket.getInstance()));
    }
    
    @Test
    void assertDescribePreparedStatementWithExistingRowDescriptionAndUnspecifiedParameterType() throws SQLException {
        when(packet.getType()).thenReturn('S');
        String statementId = "S_existing_row_description";
        when(packet.getName()).thenReturn(statementId);
        String sql = "SELECT id FROM t_order WHERE id = ?";
        SQLStatement sqlStatement = SQL_PARSER_ENGINE.parse(sql, false);
        SQLStatementContext sqlStatementContext = mock(SelectStatementContext.class);
        when(sqlStatementContext.getSqlStatement()).thenReturn(sqlStatement);
        ContextManager contextManager = mockContextManager();
        when(ProxyContext.getInstance().getContextManager()).thenReturn(contextManager);
        ConnectionContext connectionContext = mock(ConnectionContext.class);
        when(connectionContext.getCurrentDatabaseName()).thenReturn(Optional.of(DATABASE_NAME));
        when(connectionSession.getConnectionContext()).thenReturn(connectionContext);
        prepareJdbcBackendConnectionWithParamTypes(sql, new int[]{Types.INTEGER}, new String[]{"int4"});
        PostgreSQLServerPreparedStatement preparedStatement = new PostgreSQLServerPreparedStatement(sql, sqlStatementContext, new HintValueContext(),
                new ArrayList<>(Collections.singletonList(PostgreSQLBinaryColumnType.UNSPECIFIED)), Collections.singletonList(0));
        preparedStatement.setRowDescription(PostgreSQLNoDataPacket.getInstance());
        connectionSession.getServerPreparedStatementRegistry().addPreparedStatement(statementId, preparedStatement);
        Collection<DatabasePacket> actual = executor.execute();
        Iterator<DatabasePacket> actualIterator = actual.iterator();
        PostgreSQLParameterDescriptionPacket parameterDescription = (PostgreSQLParameterDescriptionPacket) actualIterator.next();
        PostgreSQLPacketPayload mockPayload = mock(PostgreSQLPacketPayload.class);
        parameterDescription.write(mockPayload);
        verify(mockPayload).writeInt2(1);
        verify(mockPayload).writeInt4(PostgreSQLBinaryColumnType.INT4.getValue());
        assertThat(actualIterator.next(), is(PostgreSQLNoDataPacket.getInstance()));
    }
    
    @Test
    void assertDescribePreparedStatementTwiceWithRepeatedParameter() throws SQLException {
        when(packet.getType()).thenReturn('S');
        String statementId = "S_repeated_parameter";
        when(packet.getName()).thenReturn(statementId);
        String sql = "UPDATE t_order SET k = ? WHERE id = ?";
        SQLStatement sqlStatement = SQL_PARSER_ENGINE.parse(sql, false);
        SQLStatementContext sqlStatementContext = mock(UpdateStatementContext.class);
        when(sqlStatementContext.getSqlStatement()).thenReturn(sqlStatement);
        ContextManager contextManager = mockContextManager();
        when(ProxyContext.getInstance().getContextManager()).thenReturn(contextManager);
        when(connectionSession.getConnectionContext()).thenReturn(mock(ConnectionContext.class));
        prepareJdbcBackendConnectionWithParamTypes(sql, new int[]{Types.INTEGER, Types.INTEGER}, new String[]{"int4", "int4"});
        connectionSession.getServerPreparedStatementRegistry().addPreparedStatement(statementId, new PostgreSQLServerPreparedStatement(sql, sqlStatementContext, new HintValueContext(),
                Arrays.asList(PostgreSQLBinaryColumnType.UNSPECIFIED, PostgreSQLBinaryColumnType.UNSPECIFIED), Arrays.asList(0, 0)));
        executor.execute();
        executor.execute();
        verify(connectionSession.getDatabaseConnectionManager()).getConnections(any(), nullable(String.class), anyInt(), anyInt(), any(ConnectionMode.class));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("provideInsertMetaDataCases")
    void assertDescribePreparedStatementInsertByMetaData(final String testName, final String statementId, final String sql,
                                                         final int expectedParamCount, final int expectedInt4Count, final int expectedCharCount) throws SQLException {
        when(packet.getType()).thenReturn('S');
        when(packet.getName()).thenReturn(statementId);
        SQLStatement sqlStatement = SQL_PARSER_ENGINE.parse(sql, false);
        List<PostgreSQLBinaryColumnType> parameterTypes = new ArrayList<>(sqlStatement.getParameterCount());
        for (int i = 0; i < sqlStatement.getParameterCount(); i++) {
            parameterTypes.add(PostgreSQLBinaryColumnType.UNSPECIFIED);
        }
        SQLStatementContext sqlStatementContext = mock(InsertStatementContext.class);
        when(sqlStatementContext.getSqlStatement()).thenReturn(sqlStatement);
        ContextManager contextManager = mockContextManager();
        when(ProxyContext.getInstance().getContextManager()).thenReturn(contextManager);
        List<Integer> parameterIndexes = IntStream.range(0, sqlStatement.getParameterCount()).boxed().collect(Collectors.toList());
        connectionSession.getServerPreparedStatementRegistry().addPreparedStatement(statementId, new PostgreSQLServerPreparedStatement(sql, sqlStatementContext, new HintValueContext(), parameterTypes,
                parameterIndexes));
        Collection<DatabasePacket> actualPackets = executor.execute();
        Iterator<DatabasePacket> actualPacketsIterator = actualPackets.iterator();
        PostgreSQLParameterDescriptionPacket actualParameterDescription = (PostgreSQLParameterDescriptionPacket) actualPacketsIterator.next();
        PostgreSQLPacketPayload mockPayload = mock(PostgreSQLPacketPayload.class);
        actualParameterDescription.write(mockPayload);
        verify(mockPayload).writeInt2(expectedParamCount);
        verify(mockPayload, times(expectedInt4Count)).writeInt4(PostgreSQLBinaryColumnType.INT4.getValue());
        verify(mockPayload, times(expectedCharCount)).writeInt4(PostgreSQLBinaryColumnType.CHAR.getValue());
        assertThat(actualPacketsIterator.next(), is(PostgreSQLNoDataPacket.getInstance()));
    }
    
    @Test
    void assertDescribePreparedStatementInsertWithoutParameters() throws SQLException {
        when(packet.getType()).thenReturn('S');
        String statementId = "S_early_return";
        when(packet.getName()).thenReturn(statementId);
        String sql = "INSERT INTO t_order VALUES (1)";
        SQLStatement sqlStatement = SQL_PARSER_ENGINE.parse(sql, false);
        SQLStatementContext sqlStatementContext = mock(InsertStatementContext.class);
        when(sqlStatementContext.getSqlStatement()).thenReturn(sqlStatement);
        ServerPreparedStatementRegistry serverPreparedStatementRegistry = new ServerPreparedStatementRegistry();
        when(connectionSession.getServerPreparedStatementRegistry()).thenReturn(serverPreparedStatementRegistry);
        serverPreparedStatementRegistry.addPreparedStatement(statementId,
                new PostgreSQLServerPreparedStatement(sql, sqlStatementContext, new HintValueContext(), new ArrayList<>(), Collections.emptyList()));
        Collection<DatabasePacket> actualPackets = executor.execute();
        Iterator<DatabasePacket> actualIterator = actualPackets.iterator();
        PostgreSQLParameterDescriptionPacket parameterDescription = (PostgreSQLParameterDescriptionPacket) actualIterator.next();
        PostgreSQLPacketPayload mockPayload = mock(PostgreSQLPacketPayload.class);
        parameterDescription.write(mockPayload);
        verify(mockPayload).writeInt2(0);
        assertFalse(actualIterator.hasNext());
    }
    
    @Test
    void assertDescribePreparedStatementInsertWithSchemaAndMixedParameterTypes() throws SQLException {
        when(packet.getType()).thenReturn('S');
        String statementId = "S_schema";
        when(packet.getName()).thenReturn(statementId);
        String sql = "INSERT INTO public.t_small (col1, col2) VALUES (?, ?) RETURNING *, col1 + col2 expr_sum";
        SQLStatement sqlStatement = SQL_PARSER_ENGINE.parse(sql, false);
        SQLStatementContext sqlStatementContext = mock(InsertStatementContext.class);
        when(sqlStatementContext.getSqlStatement()).thenReturn(sqlStatement);
        ShardingSphereTable table = new ShardingSphereTable("t_small",
                Arrays.asList(
                        new ShardingSphereColumn("col1", Types.INTEGER, true, false, false, true, false, false),
                        new ShardingSphereColumn("col2", Types.SMALLINT, true, false, false, true, false, false)),
                Collections.emptyList(), Collections.emptyList());
        ContextManager contextManager = mockContextManager(table);
        when(ProxyContext.getInstance().getContextManager()).thenReturn(contextManager);
        prepareJdbcBackendConnectionForResultMetaData(sql, 3);
        List<PostgreSQLBinaryColumnType> parameterTypes = Arrays.asList(PostgreSQLBinaryColumnType.INT4, PostgreSQLBinaryColumnType.UNSPECIFIED);
        List<Integer> parameterIndexes = IntStream.range(0, sqlStatement.getParameterCount()).boxed().collect(Collectors.toList());
        connectionSession.getServerPreparedStatementRegistry().addPreparedStatement(statementId,
                new PostgreSQLServerPreparedStatement(sql, sqlStatementContext, new HintValueContext(), parameterTypes, parameterIndexes));
        Collection<DatabasePacket> actualPackets = executor.execute();
        Iterator<DatabasePacket> actualIterator = actualPackets.iterator();
        PostgreSQLParameterDescriptionPacket parameterDescription = (PostgreSQLParameterDescriptionPacket) actualIterator.next();
        PostgreSQLPacketPayload mockPayload = mock(PostgreSQLPacketPayload.class);
        parameterDescription.write(mockPayload);
        verify(mockPayload).writeInt2(2);
        verify(mockPayload).writeInt4(PostgreSQLBinaryColumnType.INT4.getValue());
        verify(mockPayload).writeInt4(PostgreSQLBinaryColumnType.INT2.getValue());
        PostgreSQLRowDescriptionPacket rowDescriptionPacket = (PostgreSQLRowDescriptionPacket) actualIterator.next();
        List<PostgreSQLColumnDescription> columnDescriptions = getColumnDescriptions(rowDescriptionPacket);
        assertThat(columnDescriptions.size(), is(3));
        assertThat(columnDescriptions.get(0).getColumnName(), is("col1"));
        assertThat(columnDescriptions.get(0).getColumnLength(), is(4));
        assertThat(columnDescriptions.get(1).getColumnName(), is("col2"));
        assertThat(columnDescriptions.get(1).getColumnLength(), is(2));
        assertThat(columnDescriptions.get(2).getColumnName(), is("expr_sum"));
        assertThat(columnDescriptions.get(2).getTypeOID(), is(PostgreSQLBinaryColumnType.VARCHAR.getValue()));
        assertThat(columnDescriptions.get(2).getColumnLength(), is(-1));
    }
    
    @Test
    void assertDescribePreparedStatementInsertWithCaseInsensitiveColumns() throws SQLException {
        when(packet.getType()).thenReturn('S');
        String statementId = "S_2";
        when(packet.getName()).thenReturn(statementId);
        String sql = "INSERT INTO t_order (iD, k, c, PaD) VALUES (1, ?, ?, ?), (?, 2, ?, '')";
        SQLStatement sqlStatement = SQL_PARSER_ENGINE.parse(sql, false);
        List<PostgreSQLBinaryColumnType> parameterTypes = new ArrayList<>(sqlStatement.getParameterCount());
        for (int i = 0; i < sqlStatement.getParameterCount(); i++) {
            parameterTypes.add(PostgreSQLBinaryColumnType.UNSPECIFIED);
        }
        SQLStatementContext sqlStatementContext = mock(InsertStatementContext.class);
        when(sqlStatementContext.getSqlStatement()).thenReturn(sqlStatement);
        ContextManager contextManager = mockContextManager();
        when(ProxyContext.getInstance().getContextManager()).thenReturn(contextManager);
        List<Integer> parameterIndexes = IntStream.range(0, sqlStatement.getParameterCount()).boxed().collect(Collectors.toList());
        connectionSession.getServerPreparedStatementRegistry().addPreparedStatement(statementId, new PostgreSQLServerPreparedStatement(sql, sqlStatementContext, new HintValueContext(), parameterTypes,
                parameterIndexes));
        Collection<DatabasePacket> actualPackets = executor.execute();
        assertThat(actualPackets.size(), is(2));
        Iterator<DatabasePacket> actualPacketsIterator = actualPackets.iterator();
        PostgreSQLParameterDescriptionPacket actualParameterDescription = (PostgreSQLParameterDescriptionPacket) actualPacketsIterator.next();
        PostgreSQLPacketPayload mockPayload = mock(PostgreSQLPacketPayload.class);
        actualParameterDescription.write(mockPayload);
        verify(mockPayload).writeInt2(5);
        verify(mockPayload, times(2)).writeInt4(23);
        verify(mockPayload, times(3)).writeInt4(18);
        assertThat(actualPacketsIterator.next(), is(PostgreSQLNoDataPacket.getInstance()));
    }
    
    @Test
    void assertDescribePreparedStatementInsertWithUndefinedColumns() {
        when(packet.getType()).thenReturn('S');
        String statementId = "S_2";
        when(packet.getName()).thenReturn(statementId);
        String sql = "INSERT INTO t_order (undefined_column, k, c, pad) VALUES (1, ?, ?, ?), (?, 2, ?, '')";
        SQLStatement sqlStatement = SQL_PARSER_ENGINE.parse(sql, false);
        List<PostgreSQLBinaryColumnType> parameterTypes = new ArrayList<>(sqlStatement.getParameterCount());
        for (int i = 0; i < sqlStatement.getParameterCount(); i++) {
            parameterTypes.add(PostgreSQLBinaryColumnType.UNSPECIFIED);
        }
        SQLStatementContext sqlStatementContext = mock(InsertStatementContext.class);
        when(sqlStatementContext.getSqlStatement()).thenReturn(sqlStatement);
        ContextManager contextManager = mockContextManager();
        when(ProxyContext.getInstance().getContextManager()).thenReturn(contextManager);
        List<Integer> parameterIndexes = IntStream.range(0, sqlStatement.getParameterCount()).boxed().collect(Collectors.toList());
        connectionSession.getServerPreparedStatementRegistry().addPreparedStatement(statementId,
                new PostgreSQLServerPreparedStatement(sql, sqlStatementContext, new HintValueContext(), parameterTypes, parameterIndexes));
        assertThrows(ColumnNotFoundException.class, () -> executor.execute());
    }
    
    @Test
    void assertDescribePreparedStatementInsertWithUnspecifiedTypesAndNoMarkers() throws SQLException {
        when(packet.getType()).thenReturn('S');
        String statementId = "S_mismatch";
        when(packet.getName()).thenReturn(statementId);
        String sql = "INSERT INTO t_order VALUES (1)";
        SQLStatement sqlStatement = SQL_PARSER_ENGINE.parse(sql, false);
        SQLStatementContext sqlStatementContext = mock(InsertStatementContext.class);
        when(sqlStatementContext.getSqlStatement()).thenReturn(sqlStatement);
        ContextManager contextManager = mockContextManager();
        when(ProxyContext.getInstance().getContextManager()).thenReturn(contextManager);
        List<PostgreSQLBinaryColumnType> parameterTypes = new ArrayList<>(Collections.singletonList(PostgreSQLBinaryColumnType.UNSPECIFIED));
        connectionSession.getServerPreparedStatementRegistry().addPreparedStatement(statementId,
                new PostgreSQLServerPreparedStatement(sql, sqlStatementContext, new HintValueContext(), parameterTypes, Collections.emptyList()));
        Collection<DatabasePacket> actualPackets = executor.execute();
        Iterator<DatabasePacket> actualIterator = actualPackets.iterator();
        PostgreSQLParameterDescriptionPacket parameterDescription = (PostgreSQLParameterDescriptionPacket) actualIterator.next();
        PostgreSQLPacketPayload mockPayload = mock(PostgreSQLPacketPayload.class);
        parameterDescription.write(mockPayload);
        verify(mockPayload).writeInt2(1);
        verify(mockPayload).writeInt4(PostgreSQLBinaryColumnType.UNSPECIFIED.getValue());
        assertThat(actualIterator.next(), is(PostgreSQLNoDataPacket.getInstance()));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("provideReturningCases")
    void assertDescribePreparedStatementInsertWithReturning(final String testName, final String statementId, final String sql,
                                                            final List<PostgreSQLBinaryColumnType> expectedParamTypes, final List<PostgreSQLColumnDescription> expectedColumns) throws SQLException {
        when(packet.getType()).thenReturn('S');
        when(packet.getName()).thenReturn(statementId);
        SQLStatement sqlStatement = SQL_PARSER_ENGINE.parse(sql, false);
        List<PostgreSQLBinaryColumnType> parameterTypes = new ArrayList<>(sqlStatement.getParameterCount());
        for (int i = 0; i < sqlStatement.getParameterCount(); i++) {
            parameterTypes.add(PostgreSQLBinaryColumnType.UNSPECIFIED);
        }
        SQLStatementContext sqlStatementContext = mock(InsertStatementContext.class);
        when(sqlStatementContext.getSqlStatement()).thenReturn(sqlStatement);
        ContextManager contextManager = mockContextManager();
        when(ProxyContext.getInstance().getContextManager()).thenReturn(contextManager);
        prepareJdbcBackendConnectionForResultMetaData(sql, expectedColumns.size());
        if ("returning complex columns".equals(testName)) {
            columnTypeOIDs = new HashMap<>(2, 1F);
            columnTypeOIDs.put(12, 2249);
            columnTypeOIDs.put(13, 2249);
        }
        List<Integer> parameterIndexes = IntStream.range(0, sqlStatement.getParameterCount()).boxed().collect(Collectors.toList());
        connectionSession.getServerPreparedStatementRegistry().addPreparedStatement(statementId,
                new PostgreSQLServerPreparedStatement(sql, sqlStatementContext, new HintValueContext(), parameterTypes, parameterIndexes));
        Collection<DatabasePacket> actualPackets = executor.execute();
        Iterator<DatabasePacket> actualIterator = actualPackets.iterator();
        PostgreSQLParameterDescriptionPacket parameterDescription = (PostgreSQLParameterDescriptionPacket) actualIterator.next();
        PostgreSQLPacketPayload mockPayload = mock(PostgreSQLPacketPayload.class);
        parameterDescription.write(mockPayload);
        verify(mockPayload).writeInt2(expectedParamTypes.size());
        Map<Integer, Long> expectedTypeCounts = expectedParamTypes.stream().collect(Collectors.groupingBy(PostgreSQLBinaryColumnType::getValue, Collectors.counting()));
        for (Entry<Integer, Long> entry : expectedTypeCounts.entrySet()) {
            verify(mockPayload, times(entry.getValue().intValue())).writeInt4(entry.getKey());
        }
        PostgreSQLRowDescriptionPacket rowDescriptionPacket = (PostgreSQLRowDescriptionPacket) actualIterator.next();
        List<PostgreSQLColumnDescription> actualColumnDescriptions = getColumnDescriptions(rowDescriptionPacket);
        assertThat(actualColumnDescriptions.size(), is(expectedColumns.size()));
        for (int i = 0; i < expectedColumns.size(); i++) {
            PostgreSQLColumnDescription expectedColumn = expectedColumns.get(i);
            PostgreSQLColumnDescription actualColumn = actualColumnDescriptions.get(i);
            assertThat(actualColumn.getColumnName(), is(expectedColumn.getColumnName()));
            assertThat(actualColumn.getTypeOID(), is(expectedColumn.getTypeOID()));
            assertThat(actualColumn.getColumnLength(), is(expectedColumn.getColumnLength()));
        }
    }
    
    @Test
    void assertDescribeSelectPreparedStatement() throws SQLException {
        when(packet.getType()).thenReturn('S');
        String statementId = "S_3";
        when(packet.getName()).thenReturn(statementId);
        String sql = "SELECT id, k, c, pad FROM t_order WHERE id = ?";
        SQLStatement sqlStatement = SQL_PARSER_ENGINE.parse(sql, false);
        SQLStatementContext sqlStatementContext = mock(SelectStatementContext.class);
        when(sqlStatementContext.getSqlStatement()).thenReturn(sqlStatement);
        prepareJdbcBackendConnection(sql);
        ContextManager contextManager = mockContextManager();
        when(ProxyContext.getInstance().getContextManager()).thenReturn(contextManager);
        ConnectionContext connectionContext = mock(ConnectionContext.class);
        when(connectionContext.getCurrentDatabaseName()).thenReturn(Optional.of(DATABASE_NAME));
        when(connectionSession.getConnectionContext()).thenReturn(connectionContext);
        columnTypeOIDs = Collections.singletonMap(1, 2249);
        List<PostgreSQLBinaryColumnType> parameterTypes = new ArrayList<>(Collections.singleton(PostgreSQLBinaryColumnType.UNSPECIFIED));
        List<Integer> parameterIndexes = IntStream.range(0, sqlStatement.getParameterCount()).boxed().collect(Collectors.toList());
        connectionSession.getServerPreparedStatementRegistry().addPreparedStatement(statementId,
                new PostgreSQLServerPreparedStatement(sql, sqlStatementContext, new HintValueContext(), parameterTypes, parameterIndexes));
        Collection<DatabasePacket> actual = executor.execute();
        assertThat(actual.size(), is(2));
        Iterator<DatabasePacket> actualPacketsIterator = actual.iterator();
        PostgreSQLParameterDescriptionPacket actualParameterDescription = (PostgreSQLParameterDescriptionPacket) actualPacketsIterator.next();
        assertThat(actualParameterDescription, isA(PostgreSQLParameterDescriptionPacket.class));
        PostgreSQLPacketPayload mockPayload = mock(PostgreSQLPacketPayload.class);
        actualParameterDescription.write(mockPayload);
        verify(mockPayload).writeInt2(1);
        verify(mockPayload).writeInt4(PostgreSQLBinaryColumnType.INT4.getValue());
        PostgreSQLRowDescriptionPacket actualRowDescription = (PostgreSQLRowDescriptionPacket) actualPacketsIterator.next();
        List<PostgreSQLColumnDescription> actualColumnDescriptions = getColumnDescriptions(actualRowDescription);
        List<String> expectedColumnNames = Arrays.asList("id", "k", "c", "pad");
        List<Integer> expectedTypeOIDs = Arrays.asList(2249, 23, 18, 18);
        List<Integer> expectedColumnLengths = Arrays.asList(-1, 4, 1, 1);
        for (int i = 0; i < expectedColumnNames.size(); i++) {
            PostgreSQLColumnDescription actualColumnDescription = actualColumnDescriptions.get(i);
            assertThat(actualColumnDescription.getColumnName(), is(expectedColumnNames.get(i)));
            assertThat(actualColumnDescription.getColumnIndex(), is(i + 1));
            assertThat(actualColumnDescription.getColumnLength(), is(expectedColumnLengths.get(i)));
            assertThat(actualColumnDescription.getTypeOID(), is(expectedTypeOIDs.get(i)));
            assertThat(actualColumnDescription.getTypeModifier(), is(-1));
            assertThat(actualColumnDescription.getDataFormat(), is(PostgreSQLValueFormat.TEXT.getCode()));
        }
    }
    
    @SuppressWarnings("JDBCResourceOpenedButNotSafelyClosed")
    private void prepareJdbcBackendConnection(final String sql) throws SQLException {
        ProxyDatabaseConnectionManager databaseConnectionManager = mock(ProxyDatabaseConnectionManager.class);
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        ParameterMetaData parameterMetaData = mock(ParameterMetaData.class);
        when(parameterMetaData.getParameterType(1)).thenReturn(Types.INTEGER);
        when(connection.prepareStatement(sql).getParameterMetaData()).thenReturn(parameterMetaData);
        ResultSetMetaData resultSetMetaData = prepareResultSetMetaData();
        when(connection.prepareStatement(sql).getMetaData()).thenReturn(resultSetMetaData);
        when(databaseConnectionManager.getConnections(any(), nullable(String.class), anyInt(), anyInt(), any(ConnectionMode.class))).thenReturn(Collections.singletonList(connection));
        when(connectionSession.getDatabaseConnectionManager()).thenReturn(databaseConnectionManager);
    }
    
    private ResultSetMetaData prepareResultSetMetaData() throws SQLException {
        ResultSetMetaData result = mock(ResultSetMetaData.class);
        when(result.getColumnCount()).thenReturn(4);
        when(result.getColumnName(anyInt())).thenReturn("id", "k", "c", "pad");
        when(result.getColumnType(anyInt())).thenReturn(Types.INTEGER, Types.INTEGER, Types.CHAR, Types.CHAR);
        when(result.getColumnDisplaySize(anyInt())).thenReturn(11, 11, 60, 120);
        when(result.getColumnTypeName(anyInt())).thenReturn("int4", "int4", "char", "char");
        return result;
    }
    
    @Test
    void assertDescribePreparedStatementWithUuidColumn() throws SQLException {
        when(packet.getType()).thenReturn('S');
        when(packet.getName()).thenReturn("foo_uuid");
        String sql = "SELECT foo_column FROM t_order";
        SelectStatementContext sqlStatementContext = mock(SelectStatementContext.class);
        when(sqlStatementContext.getSqlStatement()).thenReturn((SelectStatement) SQL_PARSER_ENGINE.parse(sql, false));
        ResultSetMetaData resultSetMetaData = mock(ResultSetMetaData.class);
        when(resultSetMetaData.getColumnCount()).thenReturn(1);
        when(resultSetMetaData.getColumnName(1)).thenReturn("foo_column");
        when(resultSetMetaData.getColumnType(1)).thenReturn(Types.OTHER);
        when(resultSetMetaData.getColumnTypeName(1)).thenReturn("uuid");
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        when(preparedStatement.getMetaData()).thenReturn(resultSetMetaData);
        Connection connection = mock(Connection.class);
        when(preparedStatement.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(sql)).thenReturn(preparedStatement);
        ProxyDatabaseConnectionManager databaseConnectionManager = mock(ProxyDatabaseConnectionManager.class);
        when(databaseConnectionManager.getConnections(any(), nullable(String.class), anyInt(), anyInt(), any(ConnectionMode.class))).thenReturn(Collections.singletonList(connection));
        when(connectionSession.getDatabaseConnectionManager()).thenReturn(databaseConnectionManager);
        ShardingSphereTable table = new ShardingSphereTable(TABLE_NAME, Collections.singletonList(new ShardingSphereColumn("foo_column", Types.OTHER, true, false, false, true, false, false)),
                Collections.emptyList(), Collections.emptyList());
        ContextManager contextManager = mockContextManager(table);
        when(contextManager.getDatabase(DATABASE_NAME).getDefaultSchemaName()).thenReturn("public");
        when(ProxyContext.getInstance().getContextManager()).thenReturn(contextManager);
        ConnectionContext connectionContext = mock(ConnectionContext.class);
        when(connectionContext.getCurrentDatabaseName()).thenReturn(Optional.of(DATABASE_NAME));
        when(connectionSession.getConnectionContext()).thenReturn(connectionContext);
        connectionSession.getServerPreparedStatementRegistry().addPreparedStatement("foo_uuid",
                new PostgreSQLServerPreparedStatement(sql, sqlStatementContext, new HintValueContext(), Collections.emptyList(), Collections.emptyList()));
        Iterator<DatabasePacket> actualPackets = executor.execute().iterator();
        actualPackets.next();
        PostgreSQLColumnDescription actual = getColumnDescriptions((PostgreSQLRowDescriptionPacket) actualPackets.next()).get(0);
        assertThat(actual.getColumnName(), is("foo_column"));
        assertThat(actual.getTypeOID(), is(2950));
        assertThat(actual.getColumnLength(), is(16));
        assertThat(actual.getTypeModifier(), is(-1));
        assertThat(actual.getDataFormat(), is(PostgreSQLValueFormat.TEXT.getCode()));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("returningColumnTypes")
    void assertDescribePreparedStatementReturningColumnTypes(final int jdbcType, final int expectedOID, final int expectedLength) throws SQLException {
        when(packet.getType()).thenReturn('S');
        when(packet.getName()).thenReturn("foo_returning");
        String sql = "INSERT INTO t_order (foo_column) VALUES (?) RETURNING foo_column";
        SQLStatement sqlStatement = SQL_PARSER_ENGINE.parse(sql, false);
        SQLStatementContext sqlStatementContext = mock(InsertStatementContext.class);
        when(sqlStatementContext.getSqlStatement()).thenReturn(sqlStatement);
        ShardingSphereTable table = new ShardingSphereTable(TABLE_NAME, Collections.singletonList(new ShardingSphereColumn("foo_column", jdbcType, true, false, false, true, false, false)),
                Collections.emptyList(), Collections.emptyList());
        ContextManager contextManager = mockContextManager(table);
        when(contextManager.getDatabase(DATABASE_NAME).getDefaultSchemaName()).thenReturn("public");
        when(ProxyContext.getInstance().getContextManager()).thenReturn(contextManager);
        prepareJdbcBackendConnectionForResultMetaData(sql, 1);
        connectionSession.getServerPreparedStatementRegistry().addPreparedStatement("foo_returning", new PostgreSQLServerPreparedStatement(sql, sqlStatementContext, new HintValueContext(),
                new ArrayList<>(Collections.singletonList(PostgreSQLBinaryColumnType.UNSPECIFIED)), Collections.singletonList(0)));
        Iterator<DatabasePacket> actualPackets = executor.execute().iterator();
        actualPackets.next();
        PostgreSQLColumnDescription actual = getColumnDescriptions((PostgreSQLRowDescriptionPacket) actualPackets.next()).get(0);
        assertThat(actual.getColumnName(), is("foo_column"));
        assertThat(actual.getTypeOID(), is(expectedOID));
        assertThat(actual.getColumnLength(), is(expectedLength));
        assertThat(actual.getTypeModifier(), is(-1));
        assertThat(actual.getDataFormat(), is(PostgreSQLValueFormat.TEXT.getCode()));
    }
    
    private static Stream<Arguments> returningColumnTypes() {
        return Stream.of(Arguments.of(Types.BOOLEAN, 16, 1), Arguments.of(Types.CHAR, 18, 1), Arguments.of(Types.DATE, 1082, 4));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("derivedProjections")
    void assertDescribeWithDerivedProjections(final String name, final String sql, final int visibleColumnCount, final int physicalColumnCount, final String firstColumnName) throws SQLException {
        when(packet.getType()).thenReturn('S');
        when(packet.getName()).thenReturn("foo_describe");
        SelectStatementContext sqlStatementContext = mock(SelectStatementContext.class);
        when(sqlStatementContext.getSqlStatement()).thenReturn((SelectStatement) SQL_PARSER_ENGINE.parse(sql, false));
        when(sqlStatementContext.containsDerivedProjections()).thenReturn(true);
        ProjectionsContext projectionsContext = mock(ProjectionsContext.class);
        when(projectionsContext.getExpandProjections()).thenReturn(Collections.nCopies(visibleColumnCount, mock(Projection.class)));
        when(sqlStatementContext.getProjectionsContext()).thenReturn(projectionsContext);
        Connection connection = mock(Connection.class);
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        ResultSetMetaData resultSetMetaData = mock(ResultSetMetaData.class);
        when(resultSetMetaData.getColumnCount()).thenReturn(physicalColumnCount);
        when(resultSetMetaData.getColumnName(anyInt())).thenAnswer(invocation -> 1 == (int) invocation.getArgument(0) ? firstColumnName : "foo_column_" + invocation.getArgument(0));
        when(resultSetMetaData.getColumnType(anyInt())).thenReturn(Types.INTEGER);
        when(resultSetMetaData.getColumnDisplaySize(anyInt())).thenReturn(11);
        when(resultSetMetaData.getColumnTypeName(anyInt())).thenReturn("int4");
        when(preparedStatement.getMetaData()).thenReturn(resultSetMetaData);
        when(preparedStatement.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(sql)).thenReturn(preparedStatement);
        ProxyDatabaseConnectionManager databaseConnectionManager = mock(ProxyDatabaseConnectionManager.class);
        when(databaseConnectionManager.getConnections(any(), nullable(String.class), anyInt(), anyInt(), any(ConnectionMode.class))).thenReturn(Collections.singletonList(connection));
        when(connectionSession.getDatabaseConnectionManager()).thenReturn(databaseConnectionManager);
        ContextManager contextManager = mockContextManager();
        when(ProxyContext.getInstance().getContextManager()).thenReturn(contextManager);
        ConnectionContext connectionContext = mock(ConnectionContext.class);
        when(connectionContext.getCurrentDatabaseName()).thenReturn(Optional.of(DATABASE_NAME));
        when(connectionSession.getConnectionContext()).thenReturn(connectionContext);
        connectionSession.getServerPreparedStatementRegistry().addPreparedStatement("foo_describe",
                new PostgreSQLServerPreparedStatement(sql, sqlStatementContext, new HintValueContext(), Collections.emptyList(), Collections.emptyList()));
        columnTypeOIDs = Collections.singletonMap(1, 2249);
        Iterator<DatabasePacket> actual = executor.execute().iterator();
        actual.next();
        List<PostgreSQLColumnDescription> actualColumns = getColumnDescriptions((PostgreSQLRowDescriptionPacket) actual.next());
        assertThat(actualColumns.size(), is(visibleColumnCount));
        assertThat(actualColumns.get(0).getColumnName(), is(firstColumnName));
        assertThat(actualColumns.get(0).getTypeOID(), is(2249));
        assertThat(actualColumns.get(0).getColumnLength(), is(-1));
        for (int i = 1; i < actualColumns.size(); i++) {
            assertThat(actualColumns.get(i).getColumnIndex(), is(i + 1));
            assertThat(actualColumns.get(i).getColumnName(), is("foo_column_" + (i + 1)));
            assertThat(actualColumns.get(i).getTypeOID(), is(PostgreSQLBinaryColumnType.INT4.getValue()));
            assertThat(actualColumns.get(i).getColumnLength(), is(4));
        }
    }
    
    private static Stream<Arguments> derivedProjections() {
        return Stream.of(
                Arguments.of("order by projection", "SELECT id FROM t_order ORDER BY k", 1, 2, "foo_id"),
                Arguments.of("aggregation projections", "SELECT AVG(id) FROM t_order", 1, 3, "foo_average"),
                Arguments.of("expanded shorthand", "SELECT * FROM t_order ORDER BY id + 1", 4, 5, "foo_id"),
                Arguments.of("user alias resembling a derived column", "SELECT id AS order_by_derived_0 FROM t_order ORDER BY k", 1, 2, "order_by_derived_0"));
    }
    
    @Test
    void assertDescribeWithUnexpandedShorthandUsesPhysicalColumnCount() throws SQLException {
        when(packet.getType()).thenReturn('S');
        when(packet.getName()).thenReturn("foo_shorthand");
        SelectStatementContext sqlStatementContext = mock(SelectStatementContext.class);
        when(sqlStatementContext.getSqlStatement()).thenReturn((SelectStatement) SQL_PARSER_ENGINE.parse("SELECT * FROM t_order", false));
        when(sqlStatementContext.containsDerivedProjections()).thenReturn(true);
        ProjectionsContext projectionsContext = mock(ProjectionsContext.class);
        when(projectionsContext.getExpandProjections()).thenReturn(Collections.nCopies(1, mock(Projection.class)));
        when(projectionsContext.containsUnexpandedShorthandProjection()).thenReturn(true);
        when(sqlStatementContext.getProjectionsContext()).thenReturn(projectionsContext);
        int physicalColumnCount = 4;
        Connection connection = mock(Connection.class);
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        ResultSetMetaData resultSetMetaData = mock(ResultSetMetaData.class);
        when(resultSetMetaData.getColumnCount()).thenReturn(physicalColumnCount);
        when(resultSetMetaData.getColumnName(anyInt())).thenAnswer(invocation -> "col_" + invocation.getArgument(0));
        when(resultSetMetaData.getColumnType(anyInt())).thenReturn(Types.INTEGER);
        when(resultSetMetaData.getColumnDisplaySize(anyInt())).thenReturn(11);
        when(resultSetMetaData.getColumnTypeName(anyInt())).thenReturn("int4");
        when(preparedStatement.getMetaData()).thenReturn(resultSetMetaData);
        when(preparedStatement.getConnection()).thenReturn(connection);
        when(connection.prepareStatement("SELECT * FROM t_order")).thenReturn(preparedStatement);
        ProxyDatabaseConnectionManager databaseConnectionManager = mock(ProxyDatabaseConnectionManager.class);
        when(databaseConnectionManager.getConnections(any(), nullable(String.class), anyInt(), anyInt(), any(ConnectionMode.class))).thenReturn(Collections.singletonList(connection));
        when(connectionSession.getDatabaseConnectionManager()).thenReturn(databaseConnectionManager);
        ContextManager contextManager = mockContextManager();
        when(ProxyContext.getInstance().getContextManager()).thenReturn(contextManager);
        ConnectionContext connectionContext = mock(ConnectionContext.class);
        when(connectionContext.getCurrentDatabaseName()).thenReturn(Optional.of(DATABASE_NAME));
        when(connectionSession.getConnectionContext()).thenReturn(connectionContext);
        connectionSession.getServerPreparedStatementRegistry().addPreparedStatement("foo_shorthand",
                new PostgreSQLServerPreparedStatement("SELECT * FROM t_order", sqlStatementContext, new HintValueContext(), Collections.emptyList(), Collections.emptyList()));
        columnTypeOIDs = Collections.emptyMap();
        Iterator<DatabasePacket> actual = executor.execute().iterator();
        actual.next();
        Collection<PostgreSQLColumnDescription> actualColumns = getColumnDescriptions((PostgreSQLRowDescriptionPacket) actual.next());
        assertThat(actualColumns.size(), is(physicalColumnCount));
    }
    
    @Test
    void assertDescribeSelectPreparedStatementWithNullMetaData() throws SQLException {
        when(packet.getType()).thenReturn('S');
        String statementId = "S_null_metadata";
        when(packet.getName()).thenReturn(statementId);
        String sql = "SELECT id, k FROM t_order";
        SQLStatement sqlStatement = SQL_PARSER_ENGINE.parse(sql, false);
        SQLStatementContext sqlStatementContext = mock(SelectStatementContext.class);
        when(sqlStatementContext.getSqlStatement()).thenReturn(sqlStatement);
        prepareJdbcBackendConnectionWithNullMetaData(sql);
        ContextManager contextManager = mockContextManager();
        when(ProxyContext.getInstance().getContextManager()).thenReturn(contextManager);
        List<PostgreSQLBinaryColumnType> parameterTypes = new ArrayList<>();
        List<Integer> parameterIndexes = Collections.emptyList();
        ConnectionContext connectionContext = mock(ConnectionContext.class);
        when(connectionContext.getCurrentDatabaseName()).thenReturn(Optional.of(DATABASE_NAME));
        when(connectionSession.getConnectionContext()).thenReturn(connectionContext);
        connectionSession.getServerPreparedStatementRegistry().addPreparedStatement(statementId,
                new PostgreSQLServerPreparedStatement(sql, sqlStatementContext, new HintValueContext(), parameterTypes, parameterIndexes));
        Collection<DatabasePacket> actual = executor.execute();
        Iterator<DatabasePacket> actualIterator = actual.iterator();
        PostgreSQLParameterDescriptionPacket parameterDescription = (PostgreSQLParameterDescriptionPacket) actualIterator.next();
        PostgreSQLPacketPayload mockPayload = mock(PostgreSQLPacketPayload.class);
        parameterDescription.write(mockPayload);
        verify(mockPayload).writeInt2(0);
        assertThat(actualIterator.next(), is(PostgreSQLNoDataPacket.getInstance()));
    }
    
    private void prepareJdbcBackendConnectionWithNullMetaData(final String sql) throws SQLException {
        ProxyDatabaseConnectionManager databaseConnectionManager = mock(ProxyDatabaseConnectionManager.class);
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        PreparedStatement preparedStatement = mock(PreparedStatement.class, RETURNS_DEEP_STUBS);
        when(preparedStatement.getMetaData()).thenReturn(null);
        when(connection.prepareStatement(sql)).thenReturn(preparedStatement);
        when(databaseConnectionManager.getConnections(any(), nullable(String.class), anyInt(), anyInt(), any(ConnectionMode.class))).thenReturn(Collections.singletonList(connection));
        when(connectionSession.getDatabaseConnectionManager()).thenReturn(databaseConnectionManager);
    }
    
    @SuppressWarnings("unchecked")
    @Test
    void assertDescribeSelectPreparedStatementWithPresetRowDescription() throws SQLException {
        when(packet.getType()).thenReturn('S');
        String statementId = "S_pre_described";
        when(packet.getName()).thenReturn(statementId);
        String sql = "SELECT id FROM t_order WHERE id = ?";
        SQLStatement sqlStatement = SQL_PARSER_ENGINE.parse(sql, false);
        SQLStatementContext sqlStatementContext = mock(SelectStatementContext.class);
        when(sqlStatementContext.getSqlStatement()).thenReturn(sqlStatement);
        List<PostgreSQLBinaryColumnType> parameterTypes = Collections.singletonList(PostgreSQLBinaryColumnType.INT4);
        List<Integer> parameterIndexes = IntStream.range(0, sqlStatement.getParameterCount()).boxed().collect(Collectors.toList());
        PostgreSQLServerPreparedStatement preparedStatement = mock(PostgreSQLServerPreparedStatement.class);
        when(preparedStatement.describeRows()).thenReturn(Optional.empty(), Optional.of(PostgreSQLNoDataPacket.getInstance()));
        when(preparedStatement.describeParameters()).thenReturn(new PostgreSQLParameterDescriptionPacket(parameterTypes));
        when(preparedStatement.getSql()).thenReturn(sql);
        when(preparedStatement.getSqlStatementContext()).thenReturn(sqlStatementContext);
        when(preparedStatement.getHintValueContext()).thenReturn(new HintValueContext());
        when(preparedStatement.getParameterTypes()).thenReturn(parameterTypes);
        when(preparedStatement.getActualParameterMarkerIndexes()).thenReturn(parameterIndexes);
        ContextManager contextManager = mockContextManager();
        when(ProxyContext.getInstance().getContextManager()).thenReturn(contextManager);
        ConnectionContext connectionContext = mock(ConnectionContext.class);
        when(connectionContext.getCurrentDatabaseName()).thenReturn(Optional.of(DATABASE_NAME));
        when(connectionSession.getConnectionContext()).thenReturn(connectionContext);
        prepareJdbcBackendConnectionWithPreparedStatement(sql);
        connectionSession.getServerPreparedStatementRegistry().addPreparedStatement(statementId, preparedStatement);
        Collection<DatabasePacket> actual = executor.execute();
        Iterator<DatabasePacket> actualIterator = actual.iterator();
        PostgreSQLParameterDescriptionPacket parameterDescription = (PostgreSQLParameterDescriptionPacket) actualIterator.next();
        PostgreSQLPacketPayload mockPayload = mock(PostgreSQLPacketPayload.class);
        parameterDescription.write(mockPayload);
        verify(mockPayload).writeInt2(1);
        verify(mockPayload).writeInt4(PostgreSQLBinaryColumnType.INT4.getValue());
        assertThat(actualIterator.next(), is(PostgreSQLNoDataPacket.getInstance()));
    }
    
    @Test
    void assertPopulateParameterTypesWithMixedSpecifiedAndUnspecified() throws SQLException {
        when(packet.getType()).thenReturn('S');
        String statementId = "S_mixed_params";
        when(packet.getName()).thenReturn(statementId);
        String sql = "SELECT id FROM t_order WHERE id = ? AND k = ?";
        SQLStatement sqlStatement = SQL_PARSER_ENGINE.parse(sql, false);
        SQLStatementContext sqlStatementContext = mock(SelectStatementContext.class);
        when(sqlStatementContext.getSqlStatement()).thenReturn(sqlStatement);
        prepareJdbcBackendConnectionWithParamTypes(sql, new int[]{Types.INTEGER, Types.SMALLINT}, new String[]{"int4", "int2"});
        List<PostgreSQLBinaryColumnType> parameterTypes = Arrays.asList(PostgreSQLBinaryColumnType.INT4, PostgreSQLBinaryColumnType.UNSPECIFIED);
        List<Integer> parameterIndexes = IntStream.range(0, sqlStatement.getParameterCount()).boxed().collect(Collectors.toList());
        ContextManager contextManager = mockContextManager();
        when(ProxyContext.getInstance().getContextManager()).thenReturn(contextManager);
        ConnectionContext connectionContext = mock(ConnectionContext.class);
        when(connectionContext.getCurrentDatabaseName()).thenReturn(Optional.of(DATABASE_NAME));
        when(connectionSession.getConnectionContext()).thenReturn(connectionContext);
        connectionSession.getServerPreparedStatementRegistry().addPreparedStatement(statementId,
                new PostgreSQLServerPreparedStatement(sql, sqlStatementContext, new HintValueContext(), parameterTypes, parameterIndexes));
        Collection<DatabasePacket> actual = executor.execute();
        Iterator<DatabasePacket> actualIterator = actual.iterator();
        PostgreSQLParameterDescriptionPacket parameterDescription = (PostgreSQLParameterDescriptionPacket) actualIterator.next();
        PostgreSQLPacketPayload mockPayload = mock(PostgreSQLPacketPayload.class);
        parameterDescription.write(mockPayload);
        verify(mockPayload).writeInt2(2);
        verify(mockPayload).writeInt4(PostgreSQLBinaryColumnType.INT4.getValue());
        verify(mockPayload).writeInt4(PostgreSQLBinaryColumnType.INT2.getValue());
    }
    
    private ContextManager mockContextManager() {
        ContextManager result = mock(ContextManager.class, RETURNS_DEEP_STUBS);
        when(result.getMetaDataContexts().getMetaData().getProps()).thenReturn(new ConfigurationProperties(new Properties()));
        when(connectionSession.getUsedDatabaseName()).thenReturn(DATABASE_NAME);
        when(connectionSession.getCurrentDatabaseName()).thenReturn(DATABASE_NAME);
        when(connectionSession.getServerPreparedStatementRegistry()).thenReturn(new ServerPreparedStatementRegistry());
        RuleMetaData globalRuleMetaData = new RuleMetaData(Collections.singleton(new SQLTranslatorRule(new DefaultSQLTranslatorRuleConfigurationBuilder().build())));
        when(result.getMetaDataContexts().getMetaData().getGlobalRuleMetaData()).thenReturn(globalRuleMetaData);
        ShardingSphereSchema schema = mock(ShardingSphereSchema.class);
        when(schema.getName()).thenReturn("public");
        when(result.getMetaDataContexts().getMetaData().getDatabase(DATABASE_NAME).getSchema("public")).thenReturn(schema);
        Collection<ShardingSphereColumn> columns = Arrays.asList(
                new ShardingSphereColumn("id", Types.INTEGER, true, false, false, true, false, false),
                new ShardingSphereColumn("k", Types.INTEGER, true, false, false, true, false, false),
                new ShardingSphereColumn("c", Types.CHAR, true, false, false, true, false, false),
                new ShardingSphereColumn("pad", Types.CHAR, true, false, false, true, false, false));
        when(schema.getTable(TABLE_NAME)).thenReturn(new ShardingSphereTable(TABLE_NAME, columns, Collections.emptyList(), Collections.emptyList()));
        when(result.getMetaDataContexts().getMetaData().getDatabase(DATABASE_NAME).getProtocolType()).thenReturn(DATABASE_TYPE);
        StorageUnit storageUnit = mock(StorageUnit.class, RETURNS_DEEP_STUBS);
        when(storageUnit.getStorageType()).thenReturn(DATABASE_TYPE);
        when(result.getMetaDataContexts().getMetaData().getDatabase(DATABASE_NAME).getResourceMetaData().getStorageUnits()).thenReturn(Collections.singletonMap("ds_0", storageUnit));
        when(result.getMetaDataContexts().getMetaData().containsDatabase(DATABASE_NAME)).thenReturn(true);
        when(result.getMetaDataContexts().getMetaData().containsDatabase(new IdentifierValue(DATABASE_NAME))).thenReturn(true);
        ShardingSphereDatabase database = result.getMetaDataContexts().getMetaData().getDatabase(DATABASE_NAME);
        when(result.getMetaDataContexts().getMetaData().getDatabase(new IdentifierValue(DATABASE_NAME))).thenReturn(database);
        when(database.getDefaultSchemaName()).thenReturn("public");
        when(database.getAllSchemas()).thenReturn(Collections.singleton(schema));
        when(database.containsSchema("public")).thenReturn(true);
        when(database.containsSchema(new IdentifierValue("public"))).thenReturn(true);
        when(database.getSchema("public")).thenReturn(schema);
        when(database.getSchema(new IdentifierValue("public"))).thenReturn(schema);
        when(schema.containsTable(TABLE_NAME)).thenReturn(true);
        when(schema.containsTable(new IdentifierValue(TABLE_NAME))).thenReturn(true);
        when(schema.getTable(new IdentifierValue(TABLE_NAME))).thenReturn(new ShardingSphereTable(TABLE_NAME, columns, Collections.emptyList(), Collections.emptyList()));
        when(result.getDatabase(DATABASE_NAME)).thenReturn(database);
        return result;
    }
    
    private ContextManager mockContextManager(final ShardingSphereTable table) {
        ContextManager result = mock(ContextManager.class, RETURNS_DEEP_STUBS);
        when(result.getMetaDataContexts().getMetaData().getProps()).thenReturn(new ConfigurationProperties(new Properties()));
        when(connectionSession.getUsedDatabaseName()).thenReturn(DATABASE_NAME);
        when(connectionSession.getCurrentDatabaseName()).thenReturn(DATABASE_NAME);
        when(connectionSession.getServerPreparedStatementRegistry()).thenReturn(new ServerPreparedStatementRegistry());
        RuleMetaData globalRuleMetaData = new RuleMetaData(Collections.singleton(new SQLTranslatorRule(new DefaultSQLTranslatorRuleConfigurationBuilder().build())));
        when(result.getMetaDataContexts().getMetaData().getGlobalRuleMetaData()).thenReturn(globalRuleMetaData);
        when(result.getMetaDataContexts().getMetaData().getDatabase(DATABASE_NAME).getProtocolType()).thenReturn(DATABASE_TYPE);
        StorageUnit storageUnit = mock(StorageUnit.class, RETURNS_DEEP_STUBS);
        when(storageUnit.getStorageType()).thenReturn(DATABASE_TYPE);
        when(result.getMetaDataContexts().getMetaData().getDatabase(DATABASE_NAME).getResourceMetaData().getStorageUnits()).thenReturn(Collections.singletonMap("ds_0", storageUnit));
        when(result.getMetaDataContexts().getMetaData().containsDatabase(DATABASE_NAME)).thenReturn(true);
        when(result.getMetaDataContexts().getMetaData().containsDatabase(new IdentifierValue(DATABASE_NAME))).thenReturn(true);
        ShardingSphereSchema schema = mock(ShardingSphereSchema.class);
        when(schema.getName()).thenReturn("public");
        ShardingSphereDatabase database = result.getMetaDataContexts().getMetaData().getDatabase(DATABASE_NAME);
        when(result.getMetaDataContexts().getMetaData().getDatabase(new IdentifierValue(DATABASE_NAME))).thenReturn(database);
        when(database.getAllSchemas()).thenReturn(Collections.singleton(schema));
        when(database.containsSchema("public")).thenReturn(true);
        when(database.containsSchema(new IdentifierValue("public"))).thenReturn(true);
        when(database.getSchema("public")).thenReturn(schema);
        when(database.getSchema(new IdentifierValue("public"))).thenReturn(schema);
        when(schema.containsTable(table.getName())).thenReturn(true);
        when(schema.containsTable(new IdentifierValue(table.getName()))).thenReturn(true);
        when(schema.getTable(table.getName())).thenReturn(table);
        when(schema.getTable(new IdentifierValue(table.getName()))).thenReturn(table);
        when(result.getDatabase(DATABASE_NAME)).thenReturn(database);
        return result;
    }
    
    private void prepareJdbcBackendConnectionWithPreparedStatement(final String sql) throws SQLException {
        ProxyDatabaseConnectionManager databaseConnectionManager = mock(ProxyDatabaseConnectionManager.class);
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        when(connection.prepareStatement(sql)).thenReturn(preparedStatement);
        when(databaseConnectionManager.getConnections(any(), nullable(String.class), anyInt(), anyInt(), any(ConnectionMode.class))).thenReturn(Collections.singletonList(connection));
        when(connectionSession.getDatabaseConnectionManager()).thenReturn(databaseConnectionManager);
    }
    
    private void prepareJdbcBackendConnectionForResultMetaData(final String sql, final int columnCount) throws SQLException {
        ProxyDatabaseConnectionManager databaseConnectionManager = mock(ProxyDatabaseConnectionManager.class);
        Connection connection = mock(Connection.class);
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        ResultSetMetaData metaData = mock(ResultSetMetaData.class);
        when(metaData.getColumnCount()).thenReturn(columnCount);
        when(preparedStatement.getMetaData()).thenReturn(metaData);
        when(preparedStatement.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(sql)).thenReturn(preparedStatement);
        when(databaseConnectionManager.getConnections(any(), nullable(String.class), anyInt(), anyInt(), any(ConnectionMode.class))).thenReturn(Collections.singletonList(connection));
        when(connectionSession.getDatabaseConnectionManager()).thenReturn(databaseConnectionManager);
    }
    
    private void prepareJdbcBackendConnectionWithParamTypes(final String sql, final int[] paramTypes, final String[] paramTypeNames) throws SQLException {
        ParameterMetaData parameterMetaData = mock(ParameterMetaData.class);
        for (int i = 0; i < paramTypes.length; i++) {
            int index = i + 1;
            when(parameterMetaData.getParameterType(index)).thenReturn(paramTypes[i]);
            when(parameterMetaData.getParameterTypeName(index)).thenReturn(paramTypeNames[i]);
        }
        PreparedStatement preparedStatement = mock(PreparedStatement.class, RETURNS_DEEP_STUBS);
        when(preparedStatement.getParameterMetaData()).thenReturn(parameterMetaData);
        ResultSetMetaData resultSetMetaData = prepareResultSetMetaDataForSingleColumn();
        when(preparedStatement.getMetaData()).thenReturn(resultSetMetaData);
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        when(connection.prepareStatement(sql)).thenReturn(preparedStatement);
        ProxyDatabaseConnectionManager databaseConnectionManager = mock(ProxyDatabaseConnectionManager.class);
        when(databaseConnectionManager.getConnections(any(), nullable(String.class), anyInt(), anyInt(), any(ConnectionMode.class))).thenReturn(Collections.singletonList(connection));
        when(connectionSession.getDatabaseConnectionManager()).thenReturn(databaseConnectionManager);
    }
    
    private ResultSetMetaData prepareResultSetMetaDataForSingleColumn() throws SQLException {
        ResultSetMetaData result = mock(ResultSetMetaData.class);
        when(result.getColumnCount()).thenReturn(1);
        when(result.getColumnName(1)).thenReturn("id");
        when(result.getColumnType(1)).thenReturn(Types.INTEGER);
        when(result.getColumnDisplaySize(1)).thenReturn(11);
        when(result.getColumnTypeName(1)).thenReturn("int4");
        return result;
    }
    
    @SuppressWarnings("unchecked")
    @SneakyThrows(ReflectiveOperationException.class)
    private List<PostgreSQLColumnDescription> getColumnDescriptions(final PostgreSQLRowDescriptionPacket packet) {
        return (List<PostgreSQLColumnDescription>) Plugins.getMemberAccessor().get(PostgreSQLRowDescriptionPacket.class.getDeclaredField("columnDescriptions"), packet);
    }
    
    @Test
    void assertDescribeUnknownType() {
        assertThrows(UnsupportedSQLOperationException.class, () -> new PostgreSQLComDescribeExecutor(portalContext, packet, connectionSession, columnTypeOIDResolver).execute());
    }
    
    private static Stream<Arguments> provideInsertMetaDataCases() {
        return Stream.of(
                Arguments.of("insert without columns", "S_meta_1", "INSERT INTO t_order VALUES (?, 0, 'char', ?), (2, ?, ?, '')", 4, 2, 2),
                Arguments.of("insert with columns", "S_meta_2", "INSERT INTO t_order (id, k, c, pad) VALUES (1, ?, ?, ?), (?, 2, ?, '')", 5, 2, 3),
                Arguments.of("insert with case-insensitive columns", "S_meta_3", "INSERT INTO t_order (iD, k, c, PaD) VALUES (1, ?, ?, ?), (?, 2, ?, '')", 5, 2, 3));
    }
    
    private static Stream<Arguments> provideReturningCases() {
        return Stream.of(
                Arguments.of("returning complex columns", "S_returning_complex",
                        "INSERT INTO t_order (k, c, pad) VALUES (?, ?, ?) RETURNING"
                                + " id, id alias_id, 'anonymous', 'OK' literal_string, 1 literal_int, 4294967296 literal_bigint, 1.1 literal_numeric, t_order.*, t_order, t_order alias_t_order",
                        Arrays.asList(PostgreSQLBinaryColumnType.INT4, PostgreSQLBinaryColumnType.CHAR, PostgreSQLBinaryColumnType.CHAR),
                        getExpectedReturningColumns()),
                Arguments.of("returning numeric literal", "S_numeric_returning",
                        "INSERT INTO t_order (k) VALUES (?) RETURNING 1.2 numeric_value",
                        Collections.singletonList(PostgreSQLBinaryColumnType.INT4),
                        Collections.singletonList(expectedColumn("numeric_value", Types.NUMERIC, -1, "numeric"))),
                Arguments.of("returning boolean literal", "S_boolean_returning",
                        "INSERT INTO t_order (k) VALUES (?) RETURNING true bool_value",
                        Collections.singletonList(PostgreSQLBinaryColumnType.INT4),
                        Collections.singletonList(expectedColumn("bool_value", Types.VARCHAR, -1, "varchar"))),
                Arguments.of("returning without parameters", "S_returning_only",
                        "INSERT INTO t_order VALUES (1) RETURNING id",
                        Collections.emptyList(),
                        Collections.singletonList(expectedColumn("id", Types.INTEGER, 4, "int4"))));
    }
    
    private static List<PostgreSQLColumnDescription> getExpectedReturningColumns() {
        return Arrays.asList(
                expectedColumn("id", Types.INTEGER, 4, "int4"),
                expectedColumn("alias_id", Types.INTEGER, 4, "int4"),
                expectedColumn("?column?", Types.VARCHAR, -1, "varchar"),
                expectedColumn("literal_string", Types.VARCHAR, -1, "varchar"),
                expectedColumn("literal_int", Types.INTEGER, 4, "int4"),
                expectedColumn("literal_bigint", Types.BIGINT, 8, "int8"),
                expectedColumn("literal_numeric", Types.NUMERIC, -1, "numeric"),
                expectedColumn("id", Types.INTEGER, 4, "int4"),
                expectedColumn("k", Types.INTEGER, 4, "int4"),
                expectedColumn("c", Types.CHAR, 1, "char"),
                expectedColumn("pad", Types.CHAR, 1, "char"),
                new PostgreSQLColumnDescription("t_order", 0, 2249, -1, PostgreSQLValueFormat.TEXT.getCode()),
                new PostgreSQLColumnDescription("alias_t_order", 0, 2249, -1, PostgreSQLValueFormat.TEXT.getCode()));
    }
    
    private static PostgreSQLColumnDescription expectedColumn(final String columnName, final int jdbcType, final int columnLength, final String columnTypeName) {
        return new PostgreSQLColumnDescription(columnName, 0, jdbcType, columnLength, columnTypeName);
    }
}
