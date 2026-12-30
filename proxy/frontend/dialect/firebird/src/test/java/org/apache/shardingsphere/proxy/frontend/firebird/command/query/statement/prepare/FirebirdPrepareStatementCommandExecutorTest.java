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

package org.apache.shardingsphere.proxy.frontend.firebird.command.query.statement.prepare;

import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.connector.firebird.metadata.data.FirebirdBlobInfoRegistry;
import org.apache.shardingsphere.database.connector.firebird.metadata.data.FirebirdNonFixedLengthColumnSizeRegistry;
import org.apache.shardingsphere.database.exception.core.exception.syntax.database.NoDatabaseSelectedException;
import org.apache.shardingsphere.database.exception.core.exception.syntax.database.UnknownDatabaseException;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.FirebirdBinaryColumnType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.info.type.sql.FirebirdSQLInfoPacketType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.info.type.sql.FirebirdSQLInfoReturnValue;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.prepare.FirebirdPrepareStatementPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.prepare.FirebirdPrepareStatementReturnPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.prepare.FirebirdReturnColumnPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.generic.FirebirdGenericResponsePacket;
import org.apache.shardingsphere.database.protocol.firebird.payload.FirebirdPacketPayload;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.SelectStatementContext;
import org.apache.shardingsphere.infra.config.props.ConfigurationProperties;
import org.apache.shardingsphere.infra.exception.generic.UnsupportedSQLOperationException;
import org.apache.shardingsphere.infra.exception.kernel.metadata.TableNotFoundException;
import org.apache.shardingsphere.infra.hint.HintValueContext;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.resource.ResourceMetaData;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.metadata.database.schema.builder.SystemSchemaBuilder;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereColumn;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.apache.shardingsphere.infra.metadata.statistics.ShardingSphereStatistics;
import org.apache.shardingsphere.infra.metadata.user.Grantee;
import org.apache.shardingsphere.infra.rule.ShardingSphereRule;
import org.apache.shardingsphere.infra.rule.attribute.RuleAttributes;
import org.apache.shardingsphere.infra.rule.attribute.datanode.DataNodeRuleAttribute;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.infra.util.props.PropertiesBuilder;
import org.apache.shardingsphere.mode.metadata.MetaDataContexts;
import org.apache.shardingsphere.parser.config.SQLParserRuleConfiguration;
import org.apache.shardingsphere.parser.rule.SQLParserRule;
import org.apache.shardingsphere.proxy.backend.context.ProxyContext;
import org.apache.shardingsphere.proxy.backend.handler.ProxyBackendHandler;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.backend.session.ServerPreparedStatementRegistry;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.FirebirdServerPreparedStatement;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.statement.FirebirdStatementResourceCleaner;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.statement.fetch.FirebirdFetchStatementCache;
import org.apache.shardingsphere.sql.parser.engine.api.CacheOption;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.ddl.database.DropDatabaseStatement;
import org.apache.shardingsphere.test.infra.framework.extension.mock.AutoMockExtension;
import org.apache.shardingsphere.test.infra.framework.extension.mock.StaticMockSettings;
import org.firebirdsql.gds.ISCConstants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(AutoMockExtension.class)
@StaticMockSettings(ProxyContext.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class FirebirdPrepareStatementCommandExecutorTest {
    
    private static final int CONNECTION_ID = 1;
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "Firebird");
    
    @Mock
    private FirebirdPrepareStatementPacket packet;
    
    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ConnectionSession connectionSession;
    
    @Mock
    private ProxyBackendHandler proxyBackendHandler;
    
    @BeforeEach
    void setUp() {
        FirebirdFetchStatementCache.getInstance().registerConnection(CONNECTION_ID);
        when(connectionSession.getServerPreparedStatementRegistry()).thenReturn(new ServerPreparedStatementRegistry());
        when(connectionSession.getCurrentDatabaseName()).thenReturn("foo_db");
        when(connectionSession.getConnectionContext().getGrantee()).thenReturn(new Grantee("foo_user"));
        when(connectionSession.getConnectionId()).thenReturn(CONNECTION_ID);
        when(packet.getSQL()).thenReturn("SELECT 1");
        when(packet.getHintValueContext()).thenReturn(new HintValueContext());
        when(packet.isValidStatementHandle()).thenReturn(true);
        when(packet.getStatementId()).thenReturn(1);
        when(packet.nextItem()).thenReturn(true, false);
        when(packet.getCurrentItem()).thenReturn(FirebirdSQLInfoPacketType.STMT_TYPE);
        MetaDataContexts metaDataContexts = createMetaDataContexts();
        when(ProxyContext.getInstance().getContextManager().getMetaDataContexts()).thenReturn(metaDataContexts);
        when(ProxyContext.getInstance().getContextManager().getDatabase("foo_db")).thenReturn(metaDataContexts.getMetaData().getDatabase("foo_db"));
        when(ProxyContext.getInstance().getContextManager().getDatabase(null)).thenThrow(NoDatabaseSelectedException.class);
    }
    
    private MetaDataContexts createMetaDataContexts() {
        SQLParserRule parserRule = new SQLParserRule(new SQLParserRuleConfiguration(new CacheOption(128, 1024L), new CacheOption(128, 1024L)));
        RuleMetaData globalRuleMetaData = new RuleMetaData(Collections.singleton(parserRule));
        ShardingSphereColumn column = new ShardingSphereColumn("id", Types.INTEGER, false, false, true, true, false, true);
        ShardingSphereColumn blobColumn = new ShardingSphereColumn("content", Types.BLOB, false, false, true, true, false, true);
        ShardingSphereTable table = new ShardingSphereTable("foo_tbl", Arrays.asList(column, blobColumn), Collections.emptyList(), Collections.emptyList());
        ShardingSphereSchema schema = new ShardingSphereSchema("foo_db", databaseType, Collections.singleton(table), Collections.emptyList());
        ShardingSphereDatabase database = spy(new ShardingSphereDatabase("foo_db", databaseType, new ResourceMetaData(Collections.emptyMap()), new RuleMetaData(Collections.emptyList()),
                Collections.singleton(schema), new ConfigurationProperties(new Properties())));
        doReturn(Optional.of(schema)).when(database).findDefaultSchema();
        doReturn(null).when(database).getSchema("FOO_DB");
        ShardingSphereMetaData metaData = new ShardingSphereMetaData(Collections.singleton(database), new ResourceMetaData(Collections.emptyMap()), globalRuleMetaData,
                new ConfigurationProperties(new Properties()));
        return new MetaDataContexts(metaData, new ShardingSphereStatistics());
    }
    
    @AfterEach
    void tearDown() {
        FirebirdFetchStatementCache.getInstance().unregisterConnection(CONNECTION_ID);
        FirebirdBlobInfoRegistry.refreshTable("foo_db", "foo_tbl", Collections.emptyMap());
        FirebirdBlobInfoRegistry.refreshTable("foo_db", "foo_tbl_0", Collections.emptyMap());
        FirebirdNonFixedLengthColumnSizeRegistry.refreshTable("foo_db", "octets_tbl", Collections.emptyMap());
    }
    
    @Test
    void assertExecute() throws Exception {
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getType(), is(FirebirdSQLInfoReturnValue.SELECT));
        FirebirdServerPreparedStatement preparedStatement = connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(1);
        assertThat(preparedStatement.getSql(), is("SELECT 1"));
        assertThat(preparedStatement.getSqlStatementContext(), isA(SelectStatementContext.class));
    }
    
    @Test
    void assertExecuteWithUnsupportedStatement() {
        when(packet.getSQL()).thenReturn("DROP ROLE foo_role");
        assertThrows(UnsupportedSQLOperationException.class, () -> new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
        assertNull(connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(1));
    }
    
    @Test
    void assertExecuteWithUnsupportedReplacementStatement() {
        connectionSession.getServerPreparedStatementRegistry().addPreparedStatement(1, new FirebirdServerPreparedStatement("SELECT 0", mock(SelectStatementContext.class), new HintValueContext()));
        when(packet.getSQL()).thenReturn("DROP ROLE foo_role");
        assertThrows(UnsupportedSQLOperationException.class, () -> new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
        assertNull(connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(1));
    }
    
    private FirebirdPrepareStatementReturnPacket executeAndGetReturnPacket() throws SQLException {
        return (FirebirdPrepareStatementReturnPacket) ((FirebirdGenericResponsePacket) new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute().iterator().next()).getData();
    }
    
    @Test
    void assertExecuteDropDatabaseWithoutNameResolvesCurrentDatabase() throws Exception {
        when(packet.getSQL()).thenReturn("DROP DATABASE");
        when(connectionSession.getUsedDatabaseName()).thenReturn("foo_db");
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getType(), is(FirebirdSQLInfoReturnValue.DDL));
        FirebirdServerPreparedStatement preparedStatement = connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(1);
        assertThat(((DropDatabaseStatement) preparedStatement.getSqlStatementContext().getSqlStatement()).getDatabaseName(), is("foo_db"));
    }
    
    @Test
    void assertDescribeParametersOfUnionWithTwoBranches() throws Exception {
        FirebirdPrepareStatementReturnPacket actual = describeBind("SELECT id FROM foo_tbl WHERE content = ? UNION ALL SELECT id FROM foo_tbl WHERE id = ?");
        assertThat(actual.getDescribeBind().size(), is(2));
        assertParameterType(actual.getDescribeBind().get(0), FirebirdBinaryColumnType.BLOB);
        assertParameterType(actual.getDescribeBind().get(1), FirebirdBinaryColumnType.LONG);
    }
    
    private FirebirdPrepareStatementReturnPacket describeBind(final String sql) throws Exception {
        when(packet.getSQL()).thenReturn(sql);
        when(packet.nextItem()).thenReturn(true, true, true, true, true, false);
        when(packet.getCurrentItem()).thenReturn(
                FirebirdSQLInfoPacketType.STMT_TYPE,
                FirebirdSQLInfoPacketType.BIND,
                FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.DESCRIBE_END,
                FirebirdSQLInfoPacketType.DESCRIBE_END);
        FirebirdPrepareStatementCommandExecutor executor = new FirebirdPrepareStatementCommandExecutor(packet, connectionSession);
        return (FirebirdPrepareStatementReturnPacket) ((FirebirdGenericResponsePacket) executor.execute().iterator().next()).getData();
    }
    
    private void assertParameterType(final FirebirdReturnColumnPacket actual, final FirebirdBinaryColumnType expected) {
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actual.write(payload);
        verify(payload).writeInt4LE(expected.getValue() + 1);
    }
    
    @Test
    void assertDescribeParametersOfUnionWithThreeBranches() throws Exception {
        String sql = "SELECT id FROM foo_tbl WHERE id = ? UNION ALL SELECT id FROM foo_tbl WHERE content = ? UNION ALL SELECT id FROM foo_tbl WHERE id = ?";
        FirebirdPrepareStatementReturnPacket actual = describeBind(sql);
        assertThat(actual.getDescribeBind().size(), is(3));
        assertParameterType(actual.getDescribeBind().get(0), FirebirdBinaryColumnType.LONG);
        assertParameterType(actual.getDescribeBind().get(1), FirebirdBinaryColumnType.BLOB);
        assertParameterType(actual.getDescribeBind().get(2), FirebirdBinaryColumnType.LONG);
    }
    
    @Test
    void assertExecuteDropDatabaseWithoutNameAndCurrentDatabase() {
        when(packet.getSQL()).thenReturn("DROP DATABASE");
        FirebirdPrepareStatementCommandExecutor executor = new FirebirdPrepareStatementCommandExecutor(packet, connectionSession);
        assertThrows(NoDatabaseSelectedException.class, executor::execute);
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("unionColumnPositionArguments")
    void assertDescribeUnionColumnPositions(final String projection) throws Exception {
        ShardingSphereDatabase database = ProxyContext.getInstance().getContextManager().getDatabase("foo_db");
        ShardingSphereColumn column = new ShardingSphereColumn("big_id", Types.BIGINT, false, false, true, true, false, true);
        database.findDefaultSchema().get().putTable(new ShardingSphereTable("bar_tbl", Collections.singleton(column), Collections.emptyList(), Collections.emptyList()));
        when(packet.getSQL()).thenReturn("SELECT foo_tbl.id, foo_tbl.id AS foo_id FROM foo_tbl UNION SELECT CAST(1 AS INTEGER), " + projection);
        when(packet.getHintValueContext()).thenReturn(createDataSourceHintValueContext());
        when(packet.nextItem()).thenReturn(true, true, true, true, true, true, true, false);
        when(packet.getCurrentItem()).thenReturn(FirebirdSQLInfoPacketType.STMT_TYPE, FirebirdSQLInfoPacketType.SELECT, FirebirdSQLInfoPacketType.TYPE, FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.ALIAS, FirebirdSQLInfoPacketType.ALIAS, FirebirdSQLInfoPacketType.DESCRIBE_END,
                FirebirdSQLInfoPacketType.DESCRIBE_END);
        FirebirdPrepareStatementCommandExecutor executor = new FirebirdPrepareStatementCommandExecutor(packet, connectionSession);
        FirebirdPrepareStatementReturnPacket actual = (FirebirdPrepareStatementReturnPacket) ((FirebirdGenericResponsePacket) executor.execute().iterator().next()).getData();
        assertThat(actual.getDescribeSelect().size(), is(2));
        FirebirdPacketPayload first = mock(FirebirdPacketPayload.class);
        when(first.getCharset()).thenReturn(StandardCharsets.UTF_8);
        actual.getDescribeSelect().get(0).write(first);
        verify(first).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
        verify(first).writeInt4LE(4);
        FirebirdPacketPayload second = mock(FirebirdPacketPayload.class);
        when(second.getCharset()).thenReturn(StandardCharsets.UTF_8);
        actual.getDescribeSelect().get(1).write(second);
        verify(second).writeInt4LE(FirebirdBinaryColumnType.INT64.getValue() + 1);
        verify(second).writeInt4LE(8);
        verify(second).writeBytes("foo_id".getBytes(StandardCharsets.UTF_8));
    }
    
    private static Stream<String> unionColumnPositionArguments() {
        return Stream.of("bar_tbl.* FROM bar_tbl", "big_id FROM bar_tbl", "b.big_id FROM bar_tbl b");
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("unionColumnOwnerArguments")
    void assertDescribeUnionColumnOwner(final String sql, final HintValueContext hintValueContext) throws Exception {
        ShardingSphereDatabase database = ProxyContext.getInstance().getContextManager().getDatabase("foo_db");
        ShardingSphereColumn column = new ShardingSphereColumn("id", Types.BIGINT, false, false, true, true, false, true);
        database.findDefaultSchema().get().putTable(new ShardingSphereTable("bar_tbl", Collections.singleton(column), Collections.emptyList(), Collections.emptyList()));
        when(packet.getSQL()).thenReturn(sql);
        when(packet.getHintValueContext()).thenReturn(hintValueContext);
        mockDescribeRequest(FirebirdSQLInfoPacketType.SELECT);
        FirebirdPrepareStatementCommandExecutor executor = new FirebirdPrepareStatementCommandExecutor(packet, connectionSession);
        FirebirdPrepareStatementReturnPacket actual = (FirebirdPrepareStatementReturnPacket) ((FirebirdGenericResponsePacket) executor.execute().iterator().next()).getData();
        assertThat(actual.getDescribeSelect().size(), is(1));
        assertParameterType(actual.getDescribeSelect().get(0), FirebirdBinaryColumnType.LONG);
    }
    
    private static Stream<Arguments> unionColumnOwnerArguments() {
        return Stream.of(
                Arguments.of("SELECT id FROM foo_tbl UNION ALL SELECT (SELECT foo_tbl.id FROM bar_tbl) FROM foo_tbl", new HintValueContext()),
                Arguments.of("SELECT id FROM foo_tbl UNION ALL SELECT (SELECT f.id FROM bar_tbl foo_tbl) FROM foo_tbl f", new HintValueContext()),
                Arguments.of("SELECT foo_tbl.id FROM foo_tbl UNION ALL SELECT bar_tbl.id FROM (SELECT id FROM foo_tbl) bar_tbl", createDataSourceHintValueContext()),
                Arguments.of("SELECT foo_tbl.id FROM foo_tbl UNION ALL SELECT (SELECT bar_tbl.id FROM foo_tbl) FROM foo_tbl bar_tbl", createDataSourceHintValueContext()),
                Arguments.of("WITH tmp AS (SELECT id FROM foo_tbl) SELECT foo_tbl.id FROM foo_tbl UNION ALL SELECT * FROM tmp", createDataSourceHintValueContext()));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("unionDerivedTableArguments")
    void assertDescribeUnionOverDerivedTable(final String name, final String sql, final HintValueContext hintValueContext) throws Exception {
        when(packet.getSQL()).thenReturn(sql);
        when(packet.getHintValueContext()).thenReturn(hintValueContext);
        mockDescribeRequest(FirebirdSQLInfoPacketType.SELECT);
        FirebirdPrepareStatementCommandExecutor executor = new FirebirdPrepareStatementCommandExecutor(packet, connectionSession);
        FirebirdPrepareStatementReturnPacket actual = (FirebirdPrepareStatementReturnPacket) ((FirebirdGenericResponsePacket) executor.execute().iterator().next()).getData();
        assertThat(actual.getDescribeSelect().size(), is(2));
        assertParameterType(actual.getDescribeSelect().get(0), FirebirdBinaryColumnType.LONG);
        assertParameterType(actual.getDescribeSelect().get(1), FirebirdBinaryColumnType.INT64);
    }
    
    private static Stream<Arguments> unionDerivedTableArguments() {
        String explicit = "SELECT id, id FROM foo_tbl UNION ALL SELECT CAST(1 AS INTEGER), CAST(1 AS BIGINT) FROM (SELECT CAST(1 AS BIGINT) AS foo_id, 1 AS bar_id FROM foo_tbl) d";
        String shorthand = "SELECT foo_tbl.id, 3000000000 FROM foo_tbl UNION ALL SELECT CAST(1 AS INTEGER), d.* FROM (SELECT CAST(1 AS BIGINT) AS foo_id FROM foo_tbl) d";
        return Stream.of(
                Arguments.of("Explicit casts", explicit, new HintValueContext()),
                Arguments.of("Bound derived shorthand", shorthand, new HintValueContext()),
                Arguments.of("Hinted derived shorthand", shorthand, createDataSourceHintValueContext()));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("unionProjectionArguments")
    void assertDescribeUnionProjection(final String sql) throws Exception {
        addSystemSchema(ProxyContext.getInstance().getContextManager().getDatabase("foo_db"));
        when(packet.getSQL()).thenReturn(sql);
        mockDescribeRequest(FirebirdSQLInfoPacketType.SELECT);
        FirebirdPrepareStatementCommandExecutor executor = new FirebirdPrepareStatementCommandExecutor(packet, connectionSession);
        FirebirdPrepareStatementReturnPacket actual = (FirebirdPrepareStatementReturnPacket) ((FirebirdGenericResponsePacket) executor.execute().iterator().next()).getData();
        assertThat(actual.getDescribeSelect().size(), is(1));
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actual.getDescribeSelect().get(0).write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.INT64.getValue() + 1);
    }
    
    private static Stream<String> unionProjectionArguments() {
        return Stream.of(
                "SELECT id FROM foo_tbl WHERE id = -1 UNION ALL SELECT CAST(1 AS BIGINT) FROM RDB$DATABASE",
                "SELECT CAST(3000000000 AS BIGINT) FROM RDB$DATABASE UNION SELECT id FROM foo_tbl",
                "SELECT 1 FROM RDB$DATABASE UNION ALL SELECT cast(1 as bigint) FROM RDB$DATABASE UNION ALL SELECT 2 FROM RDB$DATABASE",
                "SELECT id FROM foo_tbl UNION ALL SELECT 3000000000 FROM RDB$DATABASE",
                "SELECT 3000000000 FROM RDB$DATABASE UNION ALL SELECT ABS(id) FROM foo_tbl",
                "SELECT id FROM foo_tbl UNION ALL SELECT COUNT(*) FROM foo_tbl",
                "SELECT id FROM foo_tbl UNION ALL SELECT ? FROM RDB$DATABASE UNION ALL SELECT CAST(1 AS BIGINT) FROM RDB$DATABASE",
                "SELECT id FROM foo_tbl UNION ALL SELECT (SELECT CAST(1 AS BIGINT) FROM RDB$DATABASE) FROM RDB$DATABASE",
                "SELECT MAX(id) FROM foo_tbl UNION ALL SELECT GEN_ID(foo_seq, 0) FROM RDB$DATABASE",
                "SELECT (SELECT 1 FROM RDB$DATABASE) AS foo_id FROM RDB$DATABASE UNION ALL SELECT CAST(1 AS BIGINT) FROM RDB$DATABASE",
                "SELECT id + 1 FROM foo_tbl UNION ALL SELECT CAST(1 AS BIGINT) FROM RDB$DATABASE");
    }
    
    @ParameterizedTest(name = "{0}, hint={1}")
    @MethodSource("unionIntegerTypeArguments")
    void assertDescribeUnionIntegerTypes(final String sql, final boolean hinted, final Collection<FirebirdBinaryColumnType> expected) throws SQLException {
        ShardingSphereDatabase database = ProxyContext.getInstance().getContextManager().getDatabase("foo_db");
        addSystemSchema(database);
        ShardingSphereColumn column = new ShardingSphereColumn("id", Types.BIGINT, false, false, true, true, false, true);
        database.findDefaultSchema().get().putTable(new ShardingSphereTable("bar_tbl", Collections.singleton(column), Collections.emptyList(), Collections.emptyList()));
        ShardingSphereColumn integerColumn = new ShardingSphereColumn("ID", Types.INTEGER, false, false, true, true, false, true);
        database.findDefaultSchema().get().putTable(new ShardingSphereTable("int_tbl", Collections.singleton(integerColumn), Collections.emptyList(), Collections.emptyList()));
        when(packet.getSQL()).thenReturn(sql);
        when(packet.getHintValueContext()).thenReturn(hinted ? createDataSourceHintValueContext() : new HintValueContext());
        when(packet.nextItem()).thenReturn(true, true, true, true, true, true, false);
        when(packet.getCurrentItem()).thenReturn(FirebirdSQLInfoPacketType.STMT_TYPE, FirebirdSQLInfoPacketType.SELECT, FirebirdSQLInfoPacketType.TYPE, FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.DESCRIBE_END, FirebirdSQLInfoPacketType.DESCRIBE_END);
        FirebirdPrepareStatementCommandExecutor executor = new FirebirdPrepareStatementCommandExecutor(packet, connectionSession);
        FirebirdPrepareStatementReturnPacket actual = (FirebirdPrepareStatementReturnPacket) ((FirebirdGenericResponsePacket) executor.execute().iterator().next()).getData();
        assertThat(actual.getDescribeSelect().size(), is(expected.size()));
        int index = 0;
        for (FirebirdBinaryColumnType each : expected) {
            FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
            actual.getDescribeSelect().get(index++).write(payload);
            verify(payload).writeInt4LE(each.getValue() + 1);
            verify(payload).writeInt4LE(each.getLength());
        }
    }
    
    private static Stream<Arguments> unionIntegerTypeArguments() {
        Collection<FirebirdBinaryColumnType> integer = Collections.singletonList(FirebirdBinaryColumnType.LONG);
        Collection<FirebirdBinaryColumnType> bigint = Collections.singletonList(FirebirdBinaryColumnType.INT64);
        String firstBranch = "SELECT 1 FROM RDB$DATABASE UNION ALL SELECT ";
        return Stream.of(
                Arguments.of("SELECT foo_tbl.id FROM foo_tbl UNION ALL SELECT (SELECT FIRST 1 \"x\".id FROM bar_tbl \"X\") FROM foo_tbl \"x\"", false, integer),
                Arguments.of("SELECT foo_tbl.id FROM foo_tbl UNION ALL SELECT (SELECT FIRST 1 \"x\".id FROM bar_tbl \"X\") FROM foo_tbl \"x\"", true, integer),
                Arguments.of("SELECT foo_tbl.id FROM foo_tbl UNION ALL SELECT (SELECT b.id FROM RDB$DATABASE) FROM bar_tbl b", false, bigint),
                Arguments.of("SELECT foo_tbl.id FROM foo_tbl UNION ALL SELECT (SELECT b.id FROM RDB$DATABASE) FROM bar_tbl b", true, bigint),
                Arguments.of("SELECT 1 FROM RDB$DATABASE UNION ALL SELECT (SELECT FIRST 1 \"X\".id FROM foo_tbl \"x\") FROM bar_tbl \"X\"", true, bigint),
                Arguments.of("SELECT 1 FROM RDB$DATABASE UNION ALL SELECT (SELECT FIRST 1 x.id FROM foo_tbl x) FROM bar_tbl x", true, integer),
                Arguments.of("WITH t AS (SELECT 1 AS n FROM RDB$DATABASE) SELECT 1 FROM t UNION ALL SELECT id FROM bar_tbl", false, bigint),
                Arguments.of("WITH t AS (SELECT 1 AS n FROM RDB$DATABASE) SELECT 1 FROM t UNION ALL SELECT id FROM bar_tbl", true, bigint),
                Arguments.of("WITH bar_tbl AS (SELECT 1 AS id FROM RDB$DATABASE) SELECT 1 FROM RDB$DATABASE UNION ALL SELECT id FROM bar_tbl", true, integer),
                Arguments.of("WITH t AS (SELECT CAST(1 AS BIGINT) AS id FROM RDB$DATABASE) SELECT 1 FROM RDB$DATABASE UNION ALL SELECT t.id FROM t", false, bigint),
                Arguments.of("WITH t AS (SELECT CAST(1 AS BIGINT) AS id FROM RDB$DATABASE) SELECT 1 FROM RDB$DATABASE UNION ALL SELECT t.* FROM t", true, bigint),
                Arguments.of("SELECT 1, 1 FROM RDB$DATABASE UNION ALL SELECT CAST(1 AS BIGINT), d.* FROM (SELECT 1 AS id FROM RDB$DATABASE) d", true,
                        Arrays.asList(FirebirdBinaryColumnType.INT64, FirebirdBinaryColumnType.LONG)),
                Arguments.of("SELECT 1, 1, 1 FROM RDB$DATABASE UNION ALL SELECT 1, d.*, 1 FROM (SELECT CAST(1 AS BIGINT) AS id FROM RDB$DATABASE) d", true,
                        Arrays.asList(FirebirdBinaryColumnType.LONG, FirebirdBinaryColumnType.INT64, FirebirdBinaryColumnType.LONG)),
                Arguments.of("SELECT 1, 1 FROM RDB$DATABASE UNION ALL SELECT d.*, CAST(1 AS BIGINT) FROM (SELECT 1 AS id FROM RDB$DATABASE) d", true,
                        Arrays.asList(FirebirdBinaryColumnType.LONG, FirebirdBinaryColumnType.INT64)),
                Arguments.of("SELECT 1 FROM RDB$DATABASE UNION ALL SELECT d.x FROM (SELECT CAST(1 AS BIGINT) AS x FROM RDB$DATABASE) d", false, bigint),
                Arguments.of("SELECT 1 FROM RDB$DATABASE UNION ALL SELECT d.x FROM (SELECT CAST(1 AS BIGINT) AS x FROM RDB$DATABASE) d", true, bigint),
                Arguments.of("SELECT 1 FROM RDB$DATABASE UNION ALL SELECT d.* FROM (SELECT CAST(1 AS BIGINT) AS x FROM RDB$DATABASE) d", false, bigint),
                Arguments.of("SELECT 1 FROM RDB$DATABASE UNION ALL SELECT d.* FROM (SELECT CAST(1 AS BIGINT) AS x FROM RDB$DATABASE) d", true, bigint),
                Arguments.of("SELECT 1, 1 FROM RDB$DATABASE UNION ALL SELECT d.y, d.x FROM (SELECT 1 AS x, CAST(1 AS BIGINT) AS y FROM RDB$DATABASE) d", false,
                        Arrays.asList(FirebirdBinaryColumnType.INT64, FirebirdBinaryColumnType.LONG)),
                Arguments.of("SELECT 1 FROM RDB$DATABASE UNION ALL SELECT d.x FROM (SELECT 1 AS x FROM RDB$DATABASE UNION ALL SELECT CAST(2 AS BIGINT) FROM RDB$DATABASE) d", false, bigint),
                Arguments.of("SELECT 1 FROM RDB$DATABASE UNION ALL SELECT (SELECT 1 FROM RDB$DATABASE WHERE 1 = 0 UNION ALL SELECT CAST(1 AS BIGINT) FROM RDB$DATABASE) FROM RDB$DATABASE", false,
                        bigint),
                Arguments.of("SELECT 1 FROM RDB$DATABASE UNION ALL SELECT (SELECT 1 FROM RDB$DATABASE WHERE 1 = 0 UNION ALL SELECT CAST(1 AS BIGINT) FROM RDB$DATABASE) FROM RDB$DATABASE", true,
                        bigint),
                Arguments.of("SELECT 1, 1, 1, 1 FROM RDB$DATABASE UNION ALL SELECT SUM(id), AVG(id), MAX(id), MIN(id) FROM foo_tbl", false,
                        Arrays.asList(FirebirdBinaryColumnType.INT64, FirebirdBinaryColumnType.INT64, FirebirdBinaryColumnType.LONG, FirebirdBinaryColumnType.LONG)),
                Arguments.of("SELECT 1, 1 FROM RDB$DATABASE UNION ALL SELECT MIN(id), MAX(id) FROM bar_tbl", true, Arrays.asList(FirebirdBinaryColumnType.INT64, FirebirdBinaryColumnType.INT64)),
                Arguments.of("SELECT COALESCE(CAST(1 AS BIGINT), 1) FROM RDB$DATABASE UNION ALL SELECT 1 FROM RDB$DATABASE", false, bigint),
                Arguments.of("SELECT COALESCE(1, 2) FROM RDB$DATABASE UNION ALL SELECT CAST(1 AS BIGINT) FROM RDB$DATABASE", false, bigint),
                Arguments.of(firstBranch + "SUM(1) FROM RDB$DATABASE", false, bigint),
                Arguments.of(firstBranch + "AVG(1) FROM RDB$DATABASE", false, bigint),
                Arguments.of(firstBranch + "MAX(CAST(1 AS BIGINT)) FROM RDB$DATABASE", false, bigint),
                Arguments.of(firstBranch + "MIN(1) FROM RDB$DATABASE", false, integer),
                Arguments.of(firstBranch + "MAX(CAST(1 AS INTEGER)) FROM RDB$DATABASE", false, integer),
                Arguments.of(firstBranch + "1 + 1 FROM RDB$DATABASE", false, bigint),
                Arguments.of(firstBranch + "2 - 1 FROM RDB$DATABASE", false, bigint),
                Arguments.of(firstBranch + "2 * 2 FROM RDB$DATABASE", false, bigint),
                Arguments.of(firstBranch + "2 / 1 FROM RDB$DATABASE", false, bigint),
                Arguments.of(firstBranch + "ABS(1) FROM RDB$DATABASE", false, bigint),
                Arguments.of("SELECT 1 FROM RDB$DATABASE UNION ALL SELECT COALESCE(CAST(1 AS BIGINT), 1) FROM RDB$DATABASE", false, bigint),
                Arguments.of("SELECT 1 FROM RDB$DATABASE UNION ALL SELECT COALESCE(1, CAST(1 AS BIGINT)) FROM RDB$DATABASE", false, bigint),
                Arguments.of(firstBranch + "COALESCE(1, 2) FROM RDB$DATABASE", false, integer),
                Arguments.of(firstBranch + "CAST(1 + 1 AS INTEGER) FROM RDB$DATABASE", false, integer),
                Arguments.of(firstBranch + "-2147483648 FROM RDB$DATABASE", false, integer),
                Arguments.of(firstBranch + "-2147483647 FROM RDB$DATABASE", false, integer),
                Arguments.of(firstBranch + "-2147483649 FROM RDB$DATABASE", false, bigint),
                Arguments.of("SELECT 1 FROM RDB$DATABASE UNION ALL SELECT CAST(-2147483648 AS INTEGER) FROM RDB$DATABASE", false, integer),
                Arguments.of(firstBranch + "2147483647 FROM RDB$DATABASE", false, integer),
                Arguments.of("SELECT 1 FROM RDB$DATABASE UNION ALL SELECT CAST(-2147483648 AS BIGINT) FROM RDB$DATABASE", false, bigint),
                Arguments.of("SELECT 1 FROM RDB$DATABASE UNION ALL SELECT 2147483648 FROM RDB$DATABASE", false, bigint),
                Arguments.of("SELECT COALESCE(1, 2) FROM RDB$DATABASE UNION ALL SELECT 3 FROM RDB$DATABASE", false, integer),
                Arguments.of("SELECT d.x FROM (SELECT CAST(1 AS BIGINT) AS x FROM RDB$DATABASE) d UNION ALL SELECT 1 FROM RDB$DATABASE", false, bigint),
                Arguments.of("SELECT d.x FROM (SELECT CAST(1 AS BIGINT) AS x FROM RDB$DATABASE) d UNION ALL SELECT 1 FROM RDB$DATABASE", true, bigint),
                Arguments.of("SELECT d.* FROM (SELECT CAST(1 AS BIGINT) AS x FROM RDB$DATABASE) d UNION ALL SELECT 1 FROM RDB$DATABASE", false, bigint),
                Arguments.of("SELECT d.* FROM (SELECT CAST(1 AS BIGINT) AS x FROM RDB$DATABASE) d UNION ALL SELECT 1 FROM RDB$DATABASE", true, bigint),
                Arguments.of("SELECT d.y, d.x FROM (SELECT CAST(1 AS BIGINT) AS x, 1 AS y FROM RDB$DATABASE) d UNION ALL SELECT 1, 1 FROM RDB$DATABASE", false,
                        Arrays.asList(FirebirdBinaryColumnType.LONG, FirebirdBinaryColumnType.INT64)),
                Arguments.of("SELECT d.y, d.x FROM (SELECT CAST(1 AS BIGINT) AS x, 1 AS y FROM RDB$DATABASE) d UNION ALL SELECT 1, 1 FROM RDB$DATABASE", true,
                        Arrays.asList(FirebirdBinaryColumnType.LONG, FirebirdBinaryColumnType.INT64)),
                Arguments.of("WITH t AS (SELECT CAST(1 AS BIGINT) AS id FROM RDB$DATABASE) SELECT id FROM t UNION ALL SELECT 1 FROM RDB$DATABASE", false, bigint),
                Arguments.of("WITH t AS (SELECT CAST(1 AS BIGINT) AS id FROM RDB$DATABASE) SELECT id FROM t UNION ALL SELECT 1 FROM RDB$DATABASE", true, bigint),
                Arguments.of("WITH t(n) AS (SELECT CAST(1 AS BIGINT) FROM RDB$DATABASE) SELECT 1 FROM RDB$DATABASE UNION ALL SELECT n FROM t", true, bigint),
                Arguments.of("SELECT 1, 1 FROM RDB$DATABASE UNION ALL SELECT d.\"x\", d.\"X\" FROM (SELECT 1 AS \"X\", CAST(1 AS BIGINT) AS \"x\" FROM RDB$DATABASE) d", true,
                        Arrays.asList(FirebirdBinaryColumnType.INT64, FirebirdBinaryColumnType.LONG)),
                Arguments.of("SELECT 1 FROM RDB$DATABASE UNION ALL SELECT b.id FROM foo_tbl f JOIN bar_tbl b ON 1=1", true, bigint),
                Arguments.of("SELECT 1 FROM RDB$DATABASE UNION ALL SELECT (SELECT FIRST 1 x.id FROM foo_tbl \"x\") FROM bar_tbl \"X\"", true, bigint),
                Arguments.of("SELECT 1 FROM RDB$DATABASE UNION ALL SELECT ABS((SELECT 1 FROM RDB$DATABASE)) FROM RDB$DATABASE", true, bigint),
                Arguments.of("SELECT 1 FROM RDB$DATABASE UNION ALL SELECT COALESCE(id,1) FROM bar_tbl", true, bigint),
                Arguments.of("SELECT 1 FROM RDB$DATABASE UNION ALL SELECT b.* FROM bar_tbl b", true, bigint),
                Arguments.of("SELECT 1 FROM RDB$DATABASE UNION ALL SELECT d.\"id\" FROM (SELECT * FROM bar_tbl) d", true, bigint),
                Arguments.of("WITH d AS (SELECT * FROM bar_tbl) SELECT 1 FROM RDB$DATABASE UNION ALL SELECT d.\"id\" FROM d", true, bigint),
                Arguments.of("SELECT * FROM int_tbl UNION ALL SELECT id FROM bar_tbl", true, bigint),
                Arguments.of("SELECT * FROM bar_tbl UNION ALL SELECT id FROM int_tbl", true, bigint),
                Arguments.of("SELECT f.* FROM int_tbl f UNION ALL SELECT f.id FROM bar_tbl f", true, bigint),
                Arguments.of("SELECT * FROM int_tbl f JOIN bar_tbl b ON 1 = 1 UNION ALL SELECT 1, 1 FROM RDB$DATABASE", true,
                        Arrays.asList(FirebirdBinaryColumnType.LONG, FirebirdBinaryColumnType.INT64)),
                Arguments.of("SELECT * FROM int_tbl f JOIN (SELECT id AS x FROM bar_tbl) d ON 1 = 1 UNION ALL SELECT 1, 1 FROM bar_tbl", true,
                        Arrays.asList(FirebirdBinaryColumnType.LONG, FirebirdBinaryColumnType.INT64)),
                Arguments.of("SELECT * FROM (SELECT id AS x FROM bar_tbl) d JOIN int_tbl f ON 1 = 1 UNION ALL SELECT 1, 1 FROM bar_tbl", true,
                        Arrays.asList(FirebirdBinaryColumnType.INT64, FirebirdBinaryColumnType.LONG)),
                Arguments.of("SELECT d.* FROM (SELECT id AS x FROM bar_tbl) d JOIN int_tbl f ON 1 = 1 UNION ALL SELECT 1 FROM bar_tbl", true, bigint),
                Arguments.of("WITH d AS (SELECT id AS x FROM bar_tbl) SELECT d.* FROM int_tbl f JOIN d ON 1 = 1 UNION ALL SELECT 1 FROM bar_tbl", true, bigint),
                Arguments.of("SELECT * FROM int_tbl f JOIN (SELECT id AS x, 1 AS n FROM bar_tbl) d ON 1 = 1 UNION ALL SELECT 1, 1, 1 FROM bar_tbl", false,
                        Arrays.asList(FirebirdBinaryColumnType.LONG, FirebirdBinaryColumnType.INT64, FirebirdBinaryColumnType.LONG)),
                Arguments.of("SELECT * FROM int_tbl f JOIN (SELECT id AS x, 1 AS n FROM bar_tbl) d ON 1 = 1 UNION ALL SELECT 1, 1, 1 FROM bar_tbl", true,
                        Arrays.asList(FirebirdBinaryColumnType.LONG, FirebirdBinaryColumnType.INT64, FirebirdBinaryColumnType.LONG)),
                Arguments.of(firstBranch + "COUNT(id) FROM foo_tbl", false, bigint),
                Arguments.of(firstBranch + "COALESCE(MAX(id), 1) FROM bar_tbl", false, bigint),
                Arguments.of(firstBranch + "COALESCE(MAX(id), 1) FROM foo_tbl", true, integer),
                Arguments.of(firstBranch + "b.* FROM bar_tbl b", false, bigint),
                Arguments.of(firstBranch + "b.id FROM foo_tbl f JOIN bar_tbl b ON 1 = 1", false, bigint),
                Arguments.of(firstBranch + "id FROM bar_tbl JOIN RDB$DATABASE ON 1 = 1", false, bigint),
                Arguments.of("SELECT 1, 1 FROM RDB$DATABASE UNION ALL SELECT CAST(1 AS BIGINT), u.* FROM unknown_tbl u", true,
                        Arrays.asList(FirebirdBinaryColumnType.INT64, FirebirdBinaryColumnType.LONG)),
                Arguments.of("SELECT 1, 1 FROM RDB$DATABASE UNION ALL SELECT u.*, CAST(1 AS BIGINT) FROM unknown_tbl u", true,
                        Arrays.asList(FirebirdBinaryColumnType.LONG, FirebirdBinaryColumnType.INT64)),
                Arguments.of("SELECT 1, 1, 1 FROM RDB$DATABASE UNION ALL SELECT u.*, CAST(1 AS BIGINT) FROM unknown_tbl u", true,
                        Arrays.asList(FirebirdBinaryColumnType.LONG, FirebirdBinaryColumnType.LONG, FirebirdBinaryColumnType.INT64)),
                Arguments.of("SELECT 1, 1 FROM RDB$DATABASE UNION ALL SELECT * FROM (SELECT 1 AS x FROM RDB$DATABASE) f JOIN bar_tbl b ON 1 = 1", true,
                        Arrays.asList(FirebirdBinaryColumnType.LONG, FirebirdBinaryColumnType.INT64)),
                Arguments.of("SELECT 1, 1 FROM RDB$DATABASE UNION ALL SELECT * FROM bar_tbl b JOIN (SELECT 1 AS x FROM RDB$DATABASE) f ON 1 = 1", true,
                        Arrays.asList(FirebirdBinaryColumnType.INT64, FirebirdBinaryColumnType.LONG)),
                Arguments.of(firstBranch + "id FROM bar_tbl JOIN RDB$DATABASE ON 1 = 1", true, bigint),
                Arguments.of(firstBranch + "MIN(id) FROM RDB$DATABASE JOIN bar_tbl ON 1 = 1", true, bigint),
                Arguments.of(firstBranch + "id FROM foo_tbl JOIN RDB$DATABASE ON 1 = 1", true, integer),
                Arguments.of("SELECT (WITH bar_tbl AS (SELECT 1 AS id FROM RDB$DATABASE) SELECT id FROM bar_tbl) FROM RDB$DATABASE UNION ALL SELECT id FROM bar_tbl", true, bigint),
                Arguments.of(firstBranch + "(SELECT id FROM RDB$DATABASE) FROM bar_tbl", true, bigint),
                Arguments.of(firstBranch + "MAX(1 + 1) FROM RDB$DATABASE", false, bigint));
    }
    
    @Test
    void assertDescribeCountReturnsBigintType() throws Exception {
        when(packet.getSQL()).thenReturn("SELECT COUNT(*) FROM foo_tbl");
        mockDescribeRequest(FirebirdSQLInfoPacketType.SELECT);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(1));
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        FirebirdReturnColumnPacket actualColumnPacket = actualReturnPacket.getDescribeSelect().get(0);
        actualColumnPacket.write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.INT64.getValue() + 1);
    }
    
    @Test
    void assertDescribeCurrentConnection() throws Exception {
        FirebirdReturnColumnPacket actualColumnPacket = describeSingleColumn("SELECT CURRENT_CONNECTION FROM foo_tbl");
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actualColumnPacket.write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.INT64.getValue() + 1);
    }
    
    @Test
    void assertDescribeCurrentTransaction() throws Exception {
        FirebirdReturnColumnPacket actualColumnPacket = describeSingleColumn("SELECT CURRENT_TRANSACTION FROM foo_tbl");
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actualColumnPacket.write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.INT64.getValue() + 1);
    }
    
    @Test
    void assertDescribeBlobColumnRegisteredInBlobInfoRegistryReturnsBlobTypeAndSubtype() throws Exception {
        FirebirdBlobInfoRegistry.refreshTable("foo_db", "foo_tbl", Collections.singletonMap("id", 7));
        FirebirdReturnColumnPacket columnPacket = describeSingleColumn("SELECT id FROM foo_tbl");
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        columnPacket.write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.BLOB.getValue() + 1);
        verify(payload).writeInt4LE(7);
    }
    
    @Test
    void assertDescribeBlobColumnOfShardingTable() throws Exception {
        DataNodeRuleAttribute dataNodeRuleAttribute = mock(DataNodeRuleAttribute.class);
        when(dataNodeRuleAttribute.findFirstActualTable("foo_tbl")).thenReturn(Optional.of("foo_tbl_0"));
        ShardingSphereRule rule = mock(ShardingSphereRule.class);
        when(rule.getAttributes()).thenReturn(new RuleAttributes(dataNodeRuleAttribute));
        ShardingSphereDatabase database = ProxyContext.getInstance().getContextManager().getMetaDataContexts().getMetaData().getDatabase("foo_db");
        doReturn(new RuleMetaData(Collections.singleton(rule))).when(database).getRuleMetaData();
        FirebirdBlobInfoRegistry.refreshTable("foo_db", "foo_tbl_0", Collections.singletonMap("id", 7));
        FirebirdReturnColumnPacket actualColumnPacket = describeSingleColumn("SELECT id FROM foo_tbl");
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actualColumnPacket.write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.BLOB.getValue() + 1);
        verify(payload).writeInt4LE(7);
    }
    
    @Test
    void assertDescribeBlobTypeColumnWithoutRegistryEntryReturnsBlobTypeAndDefaultSubtype() throws Exception {
        FirebirdReturnColumnPacket columnPacket = describeSingleColumn("SELECT content FROM foo_tbl");
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        columnPacket.write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.BLOB.getValue() + 1);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.BLOB.getSubtype());
    }
    
    @Test
    void assertDescribeDerivedTableSelect() throws Exception {
        when(packet.getSQL()).thenReturn("SELECT * FROM (SELECT id FROM foo_tbl) derived_tbl");
        mockDescribeRequest(FirebirdSQLInfoPacketType.SELECT);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getType(), is(FirebirdSQLInfoReturnValue.SELECT));
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(1));
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        FirebirdReturnColumnPacket actualColumnPacket = actualReturnPacket.getDescribeSelect().get(0);
        actualColumnPacket.write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
    }
    
    private FirebirdReturnColumnPacket describeSingleColumn(final String sql) throws Exception {
        when(packet.getSQL()).thenReturn(sql);
        when(packet.nextItem()).thenReturn(true, true, true, true, true, true, false);
        when(packet.getCurrentItem()).thenReturn(
                FirebirdSQLInfoPacketType.STMT_TYPE,
                FirebirdSQLInfoPacketType.SELECT,
                FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.SUB_TYPE,
                FirebirdSQLInfoPacketType.SUB_TYPE,
                FirebirdSQLInfoPacketType.DESCRIBE_END,
                FirebirdSQLInfoPacketType.DESCRIBE_END);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(1));
        return actualReturnPacket.getDescribeSelect().get(0);
    }
    
    @Test
    void assertDescribeBinaryExpressions() throws Exception {
        when(packet.getSQL()).thenReturn("SELECT 'foo' || 'bar', 1 + 2 FROM foo_tbl");
        when(packet.nextItem()).thenReturn(true, true, true, true, true, true, false);
        when(packet.getCurrentItem()).thenReturn(
                FirebirdSQLInfoPacketType.STMT_TYPE,
                FirebirdSQLInfoPacketType.SELECT,
                FirebirdSQLInfoPacketType.FIELD,
                FirebirdSQLInfoPacketType.FIELD,
                FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.DESCRIBE_END,
                FirebirdSQLInfoPacketType.DESCRIBE_END);
        FirebirdPrepareStatementCommandExecutor executor = new FirebirdPrepareStatementCommandExecutor(packet, connectionSession);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = (FirebirdPrepareStatementReturnPacket) ((FirebirdGenericResponsePacket) executor.execute().iterator().next()).getData();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(2));
        FirebirdPacketPayload concatenationPayload = mock(FirebirdPacketPayload.class);
        when(concatenationPayload.getCharset()).thenReturn(StandardCharsets.UTF_8);
        actualReturnPacket.getDescribeSelect().get(0).write(concatenationPayload);
        verify(concatenationPayload).writeBytes("CONCATENATION".getBytes(StandardCharsets.UTF_8));
        verify(concatenationPayload).writeInt4LE(FirebirdBinaryColumnType.VARYING.getValue() + 1);
        FirebirdPacketPayload arithmeticPayload = mock(FirebirdPacketPayload.class);
        when(arithmeticPayload.getCharset()).thenReturn(StandardCharsets.UTF_8);
        actualReturnPacket.getDescribeSelect().get(1).write(arithmeticPayload);
        verify(arithmeticPayload).writeBytes("+".getBytes(StandardCharsets.UTF_8));
        verify(arithmeticPayload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
    }
    
    @Test
    void assertDescribeLiterals() throws Exception {
        when(packet.getSQL()).thenReturn("SELECT 'it''s', 1 AS one FROM foo_tbl");
        when(packet.nextItem()).thenReturn(true, true, true, true, true, true, true, false);
        when(packet.getCurrentItem()).thenReturn(
                FirebirdSQLInfoPacketType.STMT_TYPE,
                FirebirdSQLInfoPacketType.SELECT,
                FirebirdSQLInfoPacketType.FIELD,
                FirebirdSQLInfoPacketType.FIELD,
                FirebirdSQLInfoPacketType.ALIAS,
                FirebirdSQLInfoPacketType.ALIAS,
                FirebirdSQLInfoPacketType.LENGTH,
                FirebirdSQLInfoPacketType.LENGTH,
                FirebirdSQLInfoPacketType.DESCRIBE_END,
                FirebirdSQLInfoPacketType.DESCRIBE_END);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(2));
        FirebirdPacketPayload stringPayload = mock(FirebirdPacketPayload.class);
        when(stringPayload.getCharset()).thenReturn(StandardCharsets.UTF_8);
        actualReturnPacket.getDescribeSelect().get(0).write(stringPayload);
        verify(stringPayload, times(2)).writeBytes("CONSTANT".getBytes(StandardCharsets.UTF_8));
        verify(stringPayload).writeInt4LE(4);
        FirebirdPacketPayload numberPayload = mock(FirebirdPacketPayload.class);
        when(numberPayload.getCharset()).thenReturn(StandardCharsets.UTF_8);
        actualReturnPacket.getDescribeSelect().get(1).write(numberPayload);
        verify(numberPayload).writeBytes("CONSTANT".getBytes(StandardCharsets.UTF_8));
        verify(numberPayload).writeBytes("one".getBytes(StandardCharsets.UTF_8));
    }
    
    @Test
    void assertExecuteWithValidStatementHandleCleansPreviousPreparedStatementResources() throws Exception {
        connectionSession.getServerPreparedStatementRegistry().addPreparedStatement(1, new FirebirdServerPreparedStatement("SELECT 0", mock(SelectStatementContext.class), new HintValueContext()));
        FirebirdFetchStatementCache.getInstance().registerStatement(CONNECTION_ID, 1, proxyBackendHandler);
        FirebirdPrepareStatementCommandExecutor executor = new FirebirdPrepareStatementCommandExecutor(packet, connectionSession);
        executor.execute();
        verify(connectionSession).invalidatePreparedStatementCache(FirebirdStatementResourceCleaner.createPreparedStatementCacheKey(1));
        assertThat(connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(1).getSql(), is("SELECT 1"));
        assertThat(FirebirdFetchStatementCache.getInstance().getFetchBackendHandler(CONNECTION_ID, 1), is((ProxyBackendHandler) null));
    }
    
    @Test
    void assertExecuteWithValidStatementHandleWithoutFetchHandler() throws Exception {
        FirebirdPrepareStatementCommandExecutor executor = new FirebirdPrepareStatementCommandExecutor(packet, connectionSession);
        executor.execute();
        verify(connectionSession).invalidatePreparedStatementCache(FirebirdStatementResourceCleaner.createPreparedStatementCacheKey(1));
    }
    
    @Test
    void assertDescribeLiteralWithoutDatabase() throws Exception {
        when(connectionSession.getCurrentDatabaseName()).thenReturn(null);
        mockDescribeRequest(FirebirdSQLInfoPacketType.SELECT);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(1));
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeSelect().get(0).write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
    }
    
    private void mockDescribeRequest(final FirebirdSQLInfoPacketType describeType) {
        when(packet.nextItem()).thenReturn(true, true, true, true, true, false);
        when(packet.getCurrentItem()).thenReturn(FirebirdSQLInfoPacketType.STMT_TYPE, describeType, FirebirdSQLInfoPacketType.TYPE, FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.DESCRIBE_END, FirebirdSQLInfoPacketType.DESCRIBE_END);
    }
    
    @Test
    void assertDescribeParameterWithoutDatabase() throws Exception {
        when(connectionSession.getCurrentDatabaseName()).thenReturn(null);
        when(packet.getSQL()).thenReturn("SELECT ?");
        mockDescribeRequest(FirebirdSQLInfoPacketType.BIND);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeBind().size(), is(1));
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeBind().get(0).write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.VARYING.getValue() + 1);
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("describeTableArguments")
    void assertDescribeTable(final String name, final String sql, final boolean defaultSchemaPresent, final FirebirdBinaryColumnType columnType) throws Exception {
        ShardingSphereDatabase database = ProxyContext.getInstance().getContextManager().getDatabase("foo_db");
        addSystemSchema(database);
        if (!defaultSchemaPresent) {
            database.dropSchema("foo_db");
            doReturn(Optional.empty()).when(database).findDefaultSchema();
        }
        when(packet.getSQL()).thenReturn(sql);
        mockDescribeRequest(FirebirdSQLInfoPacketType.SELECT);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(1));
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeSelect().get(0).write(payload);
        verify(payload).writeInt4LE(columnType.getValue() + 1);
    }
    
    private void addSystemSchema(final ShardingSphereDatabase database) {
        ShardingSphereColumn column = new ShardingSphereColumn("RDB$RELATION_ID", Types.SMALLINT, false, false, false, true, false, true);
        ShardingSphereTable table = new ShardingSphereTable("RDB$DATABASE", Collections.singleton(column), Collections.emptyList(), Collections.emptyList());
        database.addSchema(new ShardingSphereSchema("system_tables", databaseType, Collections.singleton(table), Collections.emptyList()));
    }
    
    private static Stream<Arguments> describeTableArguments() {
        return Stream.of(
                Arguments.of("Default schema table", "SELECT id FROM foo_tbl", true, FirebirdBinaryColumnType.LONG),
                Arguments.of("System table with default schema", "SELECT RDB$RELATION_ID FROM RDB$DATABASE", true, FirebirdBinaryColumnType.SHORT),
                Arguments.of("System table without default schema", "SELECT RDB$RELATION_ID FROM RDB$DATABASE", false, FirebirdBinaryColumnType.SHORT));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("systemTextColumnArguments")
    void assertDescribeSystemTextColumnWithoutUserTables(final String name, final String sql) throws Exception {
        ShardingSphereDatabase database = ProxyContext.getInstance().getContextManager().getDatabase("foo_db");
        database.dropSchema("foo_db");
        doReturn(Optional.empty()).when(database).findDefaultSchema();
        SystemSchemaBuilder.build("foo_db", databaseType, new ConfigurationProperties(PropertiesBuilder.build())).values().forEach(database::addSchema);
        assertThat(database.getSchema("system_tables").getTable("RDB$PROCEDURES").getColumn("RDB$ENGINE_NAME").getDataType(), is(Types.CHAR));
        when(packet.getSQL()).thenReturn(sql);
        when(packet.nextItem()).thenReturn(true, true, true, true, true, false);
        when(packet.getCurrentItem()).thenReturn(FirebirdSQLInfoPacketType.STMT_TYPE, FirebirdSQLInfoPacketType.SELECT, FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.LENGTH,
                FirebirdSQLInfoPacketType.DESCRIBE_END, FirebirdSQLInfoPacketType.DESCRIBE_END);
        FirebirdPrepareStatementReturnPacket actual = executeAndGetReturnPacket();
        assertThat(actual.getDescribeSelect().size(), is(1));
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actual.getDescribeSelect().get(0).write(payload);
        verify(payload).writeInt1(FirebirdSQLInfoPacketType.LENGTH.getCode());
        verify(payload).writeInt4LE(63);
    }
    
    private static Stream<Arguments> systemTextColumnArguments() {
        return Stream.of(
                Arguments.of("procedure engine", "SELECT RDB$ENGINE_NAME FROM RDB$PROCEDURES"),
                Arguments.of("empty result", "SELECT RDB$ENGINE_NAME FROM RDB$PROCEDURES WHERE 1 = 0"),
                Arguments.of("aliased procedure engine", "SELECT p.RDB$ENGINE_NAME AS foo_engine FROM RDB$PROCEDURES p"));
    }
    
    @Test
    void assertDescribeSystemTableParameterWithoutDefaultSchema() throws Exception {
        ShardingSphereDatabase database = ProxyContext.getInstance().getContextManager().getDatabase("foo_db");
        addSystemSchema(database);
        database.dropSchema("foo_db");
        doReturn(Optional.empty()).when(database).findDefaultSchema();
        when(packet.getSQL()).thenReturn("SELECT RDB$RELATION_ID FROM RDB$DATABASE WHERE RDB$RELATION_ID = ?");
        mockDescribeRequest(FirebirdSQLInfoPacketType.BIND);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeBind().size(), is(1));
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeBind().get(0).write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.SHORT.getValue() + 1);
    }
    
    @Test
    void assertDescribeInsertParameter() throws Exception {
        when(packet.getSQL()).thenReturn("INSERT INTO foo_tbl (id) VALUES (?)");
        mockDescribeRequest(FirebirdSQLInfoPacketType.BIND);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeBind().size(), is(1));
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeBind().get(0).write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
    }
    
    @Test
    void assertDescribeOctetsColumns() throws Exception {
        addOctetsTable();
        when(packet.getSQL()).thenReturn("SELECT vo, co FROM octets_tbl");
        mockOctetsDescribeRequest(FirebirdSQLInfoPacketType.SELECT);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(2));
        assertOctetsColumn(actualReturnPacket.getDescribeSelect().get(0), FirebirdBinaryColumnType.VARYING, 10);
        assertOctetsColumn(actualReturnPacket.getDescribeSelect().get(1), FirebirdBinaryColumnType.TEXT, 4);
    }
    
    private void addOctetsTable() {
        ShardingSphereDatabase database = ProxyContext.getInstance().getContextManager().getDatabase("foo_db");
        ShardingSphereColumn idColumn = new ShardingSphereColumn("id", Types.INTEGER, false, false, true, true, false, true);
        ShardingSphereColumn varyingColumn = new ShardingSphereColumn("vo", Types.VARBINARY, false, false, true, true, false, true);
        ShardingSphereColumn textColumn = new ShardingSphereColumn("co", Types.BINARY, false, false, true, true, false, true);
        ShardingSphereTable table = new ShardingSphereTable("octets_tbl", Arrays.asList(idColumn, varyingColumn, textColumn), Collections.emptyList(), Collections.emptyList());
        database.addSchema(new ShardingSphereSchema("foo_db", databaseType, Collections.singleton(table), Collections.emptyList()));
        when(database.findDefaultSchema()).thenCallRealMethod();
        Map<String, Integer> columnSizes = new HashMap<>(2, 1F);
        columnSizes.put("vo", 10);
        columnSizes.put("co", 4);
        FirebirdNonFixedLengthColumnSizeRegistry.refreshTable("foo_db", "octets_tbl", columnSizes);
    }
    
    private void mockOctetsDescribeRequest(final FirebirdSQLInfoPacketType describeType) {
        when(packet.nextItem()).thenReturn(true, true, true, true, true, true, true, false);
        when(packet.getCurrentItem()).thenReturn(FirebirdSQLInfoPacketType.STMT_TYPE, describeType, FirebirdSQLInfoPacketType.TYPE, FirebirdSQLInfoPacketType.TYPE, FirebirdSQLInfoPacketType.SUB_TYPE,
                FirebirdSQLInfoPacketType.SUB_TYPE, FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.DESCRIBE_END, FirebirdSQLInfoPacketType.DESCRIBE_END);
    }
    
    private void assertOctetsColumn(final FirebirdReturnColumnPacket actual, final FirebirdBinaryColumnType expectedType, final int expectedLength) {
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actual.write(payload);
        verify(payload).writeInt4LE(expectedType.getValue() + 1);
        verify(payload).writeInt4LE(ISCConstants.CS_BINARY);
        verify(payload).writeInt4LE(expectedLength);
    }
    
    @Test
    void assertDescribeOctetsInsertParameters() throws Exception {
        addOctetsTable();
        when(packet.getSQL()).thenReturn("INSERT INTO octets_tbl (id, vo, co) VALUES (?, ?, ?)");
        mockOctetsDescribeRequest(FirebirdSQLInfoPacketType.BIND);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeBind().size(), is(3));
        assertParameterType(actualReturnPacket.getDescribeBind().get(0), FirebirdBinaryColumnType.LONG);
        assertOctetsColumn(actualReturnPacket.getDescribeBind().get(1), FirebirdBinaryColumnType.VARYING, 10);
        assertOctetsColumn(actualReturnPacket.getDescribeBind().get(2), FirebirdBinaryColumnType.TEXT, 4);
    }
    
    @Test
    void assertDescribeOctetsUpdateParameters() throws Exception {
        addOctetsTable();
        when(packet.getSQL()).thenReturn("UPDATE octets_tbl SET co = ? WHERE vo = ?");
        mockOctetsDescribeRequest(FirebirdSQLInfoPacketType.BIND);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeBind().size(), is(2));
        assertOctetsColumn(actualReturnPacket.getDescribeBind().get(0), FirebirdBinaryColumnType.TEXT, 4);
        assertOctetsColumn(actualReturnPacket.getDescribeBind().get(1), FirebirdBinaryColumnType.VARYING, 10);
    }
    
    @Test
    void assertDescribeReturningShorthand() throws Exception {
        when(packet.getSQL()).thenReturn("INSERT INTO foo_tbl (id) VALUES (1) RETURNING *");
        mockDescribeRequest(FirebirdSQLInfoPacketType.SELECT);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(2));
        FirebirdPacketPayload idPayload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeSelect().get(0).write(idPayload);
        verify(idPayload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
        FirebirdPacketPayload contentPayload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeSelect().get(1).write(contentPayload);
        verify(contentPayload).writeInt4LE(FirebirdBinaryColumnType.BLOB.getValue() + 1);
    }
    
    @Test
    void assertDescribeHintedOrdinaryTableWildcard() throws Exception {
        when(packet.getSQL()).thenReturn("SELECT * FROM foo_tbl");
        when(packet.getHintValueContext()).thenReturn(createDataSourceHintValueContext());
        mockDescribeRequest(FirebirdSQLInfoPacketType.SELECT);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(2));
        FirebirdPacketPayload idPayload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeSelect().get(0).write(idPayload);
        verify(idPayload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
    }
    
    @Test
    void assertDescribeHintedQualifiedWildcard() throws Exception {
        when(packet.getSQL()).thenReturn("SELECT foo_tbl.* FROM foo_tbl");
        when(packet.getHintValueContext()).thenReturn(createDataSourceHintValueContext());
        mockDescribeRequest(FirebirdSQLInfoPacketType.SELECT);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(2));
        FirebirdPacketPayload idPayload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeSelect().get(0).write(idPayload);
        verify(idPayload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
    }
    
    @Test
    void assertDescribeHintedJoinWithQualifiedWildcard() throws Exception {
        ShardingSphereDatabase database = ProxyContext.getInstance().getContextManager().getDatabase("foo_db");
        addSystemSchema(database);
        ShardingSphereColumn idColumn = new ShardingSphereColumn("id", Types.INTEGER, false, false, true, true, false, true);
        ShardingSphereColumn blobColumn = new ShardingSphereColumn("content", Types.BLOB, false, false, true, true, false, true);
        ShardingSphereColumn nameColumn = new ShardingSphereColumn("name", Types.VARCHAR, false, false, true, true, false, true);
        ShardingSphereTable fooTable = new ShardingSphereTable("foo_tbl", Arrays.asList(idColumn, blobColumn), Collections.emptyList(), Collections.emptyList());
        ShardingSphereTable barTable = new ShardingSphereTable("bar_tbl", Arrays.asList(idColumn, nameColumn), Collections.emptyList(), Collections.emptyList());
        database.addSchema(new ShardingSphereSchema("foo_db", databaseType, Arrays.asList(fooTable, barTable), Collections.emptyList()));
        when(database.findDefaultSchema()).thenCallRealMethod();
        when(packet.getSQL()).thenReturn("SELECT bar_tbl.* FROM foo_tbl JOIN bar_tbl ON foo_tbl.id = bar_tbl.id");
        when(packet.getHintValueContext()).thenReturn(createDataSourceHintValueContext());
        mockDescribeRequest(FirebirdSQLInfoPacketType.SELECT);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(2));
        FirebirdPacketPayload idPayload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeSelect().get(0).write(idPayload);
        verify(idPayload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
        FirebirdPacketPayload namePayload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeSelect().get(1).write(namePayload);
        verify(namePayload).writeInt4LE(FirebirdBinaryColumnType.VARYING.getValue() + 1);
    }
    
    @Test
    void assertDescribeDerivedTableShorthand() throws Exception {
        ShardingSphereDatabase database = ProxyContext.getInstance().getContextManager().getDatabase("foo_db");
        ShardingSphereColumn idColumn = new ShardingSphereColumn("id", Types.INTEGER, false, false, true, true, false, true);
        ShardingSphereTable originalTable = new ShardingSphereTable("foo_tbl", Arrays.asList(idColumn, new ShardingSphereColumn("content", Types.BLOB, false, false, true, true, false, true)),
                Collections.emptyList(), Collections.emptyList());
        ShardingSphereTable derivedTable = new ShardingSphereTable("s", Collections.singleton(idColumn), Collections.emptyList(), Collections.emptyList());
        database.addSchema(new ShardingSphereSchema("foo_db", databaseType, Arrays.asList(originalTable, derivedTable), Collections.emptyList()));
        when(database.findDefaultSchema()).thenCallRealMethod();
        when(packet.getSQL()).thenReturn("SELECT s.* FROM (SELECT id FROM foo_tbl) s");
        when(packet.getHintValueContext()).thenReturn(createDataSourceHintValueContext());
        mockDescribeRequest(FirebirdSQLInfoPacketType.SELECT);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(1));
    }
    
    @Test
    void assertDescribeUnqualifiedDerivedTableShorthand() throws Exception {
        ShardingSphereDatabase database = ProxyContext.getInstance().getContextManager().getDatabase("foo_db");
        ShardingSphereColumn idColumn = new ShardingSphereColumn("id", Types.INTEGER, false, false, true, true, false, true);
        ShardingSphereTable originalTable = new ShardingSphereTable("foo_tbl", Arrays.asList(idColumn, new ShardingSphereColumn("content", Types.BLOB, false, false, true, true, false, true)),
                Collections.emptyList(), Collections.emptyList());
        ShardingSphereTable derivedTable = new ShardingSphereTable("s", Collections.singleton(idColumn), Collections.emptyList(), Collections.emptyList());
        database.addSchema(new ShardingSphereSchema("foo_db", databaseType, Arrays.asList(originalTable, derivedTable), Collections.emptyList()));
        when(database.findDefaultSchema()).thenCallRealMethod();
        when(packet.getSQL()).thenReturn("SELECT * FROM (SELECT id FROM foo_tbl) s");
        when(packet.getHintValueContext()).thenReturn(createDataSourceHintValueContext());
        mockDescribeRequest(FirebirdSQLInfoPacketType.SELECT);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(1));
    }
    
    private static HintValueContext createDataSourceHintValueContext() {
        HintValueContext result = new HintValueContext();
        result.setDataSourceName("foo_ds");
        return result;
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("describeWithSchemaReplacementArguments")
    void assertDescribeWithSchemaReplacement(final String name, final String sql, final FirebirdSQLInfoPacketType describeType) throws Exception {
        ShardingSphereDatabase database = ProxyContext.getInstance().getContextManager().getMetaDataContexts().getMetaData().getDatabase("foo_db");
        ShardingSphereColumn idColumn = new ShardingSphereColumn("id", Types.INTEGER, false, false, true, true, false, true);
        ShardingSphereColumn codeColumn = new ShardingSphereColumn("code", Types.BIGINT, false, false, true, true, false, true);
        ShardingSphereTable originalTable = new ShardingSphereTable("foo_tbl", Arrays.asList(idColumn, codeColumn), Collections.emptyList(), Collections.emptyList());
        database.addSchema(new ShardingSphereSchema("foo_db", databaseType, Collections.singleton(originalTable), Collections.emptyList()));
        when(database.findDefaultSchema()).thenCallRealMethod();
        ShardingSphereTable replacementTable = new ShardingSphereTable("foo_tbl", Collections.singleton(idColumn), Collections.emptyList(), Collections.emptyList());
        ShardingSphereSchema replacementSchema = new ShardingSphereSchema("foo_db", databaseType, Collections.singleton(replacementTable), Collections.emptyList());
        when(ProxyContext.getInstance().getContextManager().getDatabase("foo_db")).thenReturn(database).thenAnswer(invocation -> {
            database.addSchema(replacementSchema);
            return database;
        }).thenReturn(database);
        when(packet.getSQL()).thenReturn(sql);
        when(packet.nextItem()).thenReturn(true, true, true, true, true, true, false);
        when(packet.getCurrentItem()).thenReturn(FirebirdSQLInfoPacketType.STMT_TYPE, describeType, FirebirdSQLInfoPacketType.TYPE, FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.FIELD, FirebirdSQLInfoPacketType.FIELD, FirebirdSQLInfoPacketType.DESCRIBE_END, FirebirdSQLInfoPacketType.DESCRIBE_END);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        List<FirebirdReturnColumnPacket> actualColumns = FirebirdSQLInfoPacketType.BIND == describeType ? actualReturnPacket.getDescribeBind() : actualReturnPacket.getDescribeSelect();
        assertThat(actualColumns.size(), is(2));
        FirebirdPacketPayload idPayload = mock(FirebirdPacketPayload.class);
        when(idPayload.getCharset()).thenReturn(StandardCharsets.UTF_8);
        actualColumns.get(0).write(idPayload);
        verify(idPayload).writeBytes("id".getBytes(StandardCharsets.UTF_8));
        verify(idPayload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
        FirebirdPacketPayload codePayload = mock(FirebirdPacketPayload.class);
        when(codePayload.getCharset()).thenReturn(StandardCharsets.UTF_8);
        actualColumns.get(1).write(codePayload);
        verify(codePayload).writeBytes("code".getBytes(StandardCharsets.UTF_8));
        verify(codePayload).writeInt4LE(FirebirdBinaryColumnType.INT64.getValue() + 1);
    }
    
    private static Stream<Arguments> describeWithSchemaReplacementArguments() {
        return Stream.of(
                Arguments.of("Select columns", "SELECT id, code FROM foo_tbl", FirebirdSQLInfoPacketType.SELECT),
                Arguments.of("Bind parameters", "SELECT id, code FROM foo_tbl WHERE id = ? AND code = ?", FirebirdSQLInfoPacketType.BIND),
                Arguments.of("Returning shorthand", "INSERT INTO foo_tbl (id, code) VALUES (1, 2) RETURNING *", FirebirdSQLInfoPacketType.SELECT));
    }
    
    @Test
    void assertDescribeReturningOldAndNewShorthandColumnTypes() throws Exception {
        when(packet.getSQL()).thenReturn("UPDATE foo_tbl SET id = 1 RETURNING OLD.*, NEW.*");
        mockDescribeRequest(FirebirdSQLInfoPacketType.SELECT);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(4));
        FirebirdPacketPayload oldIdPayload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeSelect().get(0).write(oldIdPayload);
        verify(oldIdPayload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
        FirebirdPacketPayload oldContentPayload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeSelect().get(1).write(oldContentPayload);
        verify(oldContentPayload).writeInt4LE(FirebirdBinaryColumnType.BLOB.getValue() + 1);
        FirebirdPacketPayload newIdPayload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeSelect().get(2).write(newIdPayload);
        verify(newIdPayload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
        FirebirdPacketPayload newContentPayload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeSelect().get(3).write(newContentPayload);
        verify(newContentPayload).writeInt4LE(FirebirdBinaryColumnType.BLOB.getValue() + 1);
    }
    
    @Test
    void assertDescribeWithDatabaseRemoved() {
        when(packet.getSQL()).thenReturn("SELECT id FROM foo_tbl");
        mockDescribeRequest(FirebirdSQLInfoPacketType.SELECT);
        UnknownDatabaseException expected = new UnknownDatabaseException("foo_db");
        when(ProxyContext.getInstance().getContextManager().getDatabase("foo_db")).thenThrow(expected);
        FirebirdPrepareStatementCommandExecutor executor = new FirebirdPrepareStatementCommandExecutor(packet, connectionSession);
        assertThat(assertThrows(UnknownDatabaseException.class, executor::execute), sameInstance(expected));
    }
    
    @Test
    void assertDescribeBlobWithDatabaseRemoved() {
        ShardingSphereDatabase database = ProxyContext.getInstance().getContextManager().getDatabase("foo_db");
        when(packet.getSQL()).thenReturn("SELECT content FROM foo_tbl");
        mockDescribeRequest(FirebirdSQLInfoPacketType.SELECT);
        UnknownDatabaseException expected = new UnknownDatabaseException("foo_db");
        when(ProxyContext.getInstance().getContextManager().getDatabase("foo_db")).thenReturn(database).thenThrow(expected);
        FirebirdPrepareStatementCommandExecutor executor = new FirebirdPrepareStatementCommandExecutor(packet, connectionSession);
        assertThat(assertThrows(UnknownDatabaseException.class, executor::execute), sameInstance(expected));
    }
    
    @Test
    void assertDescribeWithTableRemoved() {
        ShardingSphereDatabase database = ProxyContext.getInstance().getContextManager().getDatabase("foo_db");
        addSystemSchema(database);
        when(packet.getSQL()).thenReturn("SELECT id FROM foo_tbl");
        mockDescribeRequest(FirebirdSQLInfoPacketType.SELECT);
        when(ProxyContext.getInstance().getContextManager().getDatabase("foo_db")).thenAnswer(invocation -> {
            database.getSchema("foo_db").removeTable("foo_tbl");
            return database;
        });
        FirebirdPrepareStatementCommandExecutor executor = new FirebirdPrepareStatementCommandExecutor(packet, connectionSession);
        TableNotFoundException actual = assertThrows(TableNotFoundException.class, executor::execute);
        assertThat(actual.getMessage(), is("Table or view 'foo_tbl' does not exist."));
    }
}
