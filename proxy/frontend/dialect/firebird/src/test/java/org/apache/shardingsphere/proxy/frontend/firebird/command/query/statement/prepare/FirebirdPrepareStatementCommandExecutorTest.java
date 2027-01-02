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
        ShardingSphereColumn upperCaseColumn = new ShardingSphereColumn("ID", Types.INTEGER, false, false, true, true, false, true);
        ShardingSphereTable upperCaseTable = new ShardingSphereTable("bar_tbl", Collections.singletonList(upperCaseColumn), Collections.emptyList(), Collections.emptyList());
        ShardingSphereColumn bigintColumn = new ShardingSphereColumn("ID", Types.BIGINT, false, false, true, true, false, true);
        ShardingSphereColumn nameColumn = new ShardingSphereColumn("NAME", Types.VARCHAR, false, false, true, true, false, true);
        ShardingSphereTable bigintTable = new ShardingSphereTable("baz_tbl", Arrays.asList(bigintColumn, nameColumn), Collections.emptyList(), Collections.emptyList());
        ShardingSphereSchema schema = new ShardingSphereSchema("foo_db", databaseType, Arrays.asList(table, upperCaseTable, bigintTable), Collections.emptyList());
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
        FirebirdNonFixedLengthColumnSizeRegistry.refreshTable("foo_db", "baz_tbl", Collections.emptyMap());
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
    
    @Test
    void assertDescribeRecursiveCommonTableExpressionSelect() throws Exception {
        FirebirdReturnColumnPacket actualColumnPacket =
                describeSingleColumn("WITH RECURSIVE foo_cte (n) AS (SELECT 1 FROM foo_tbl UNION ALL SELECT n + 1 FROM foo_cte WHERE n < 3) SELECT n FROM foo_cte");
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actualColumnPacket.write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
    }
    
    @Test
    void assertDescribeCommonTableExpressionWithoutColumnListSelect() throws Exception {
        FirebirdReturnColumnPacket actualColumnPacket = describeSingleColumn("WITH foo_cte AS (SELECT 'foo' AS bar_col FROM foo_tbl) SELECT bar_col FROM foo_cte");
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actualColumnPacket.write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.VARYING.getValue() + 1);
    }
    
    @Test
    void assertDescribeCommonTableExpressionReferencedByFromSelect() throws Exception {
        FirebirdReturnColumnPacket actualColumnPacket = describeSingleColumn("WITH foo_cte (n) AS (SELECT 1 FROM foo_tbl), bar_cte (n) AS (SELECT 'foo' FROM foo_cte) SELECT n FROM bar_cte");
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actualColumnPacket.write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.VARYING.getValue() + 1);
    }
    
    @Test
    void assertDescribeAliasedCommonTableExpressionSelect() throws Exception {
        FirebirdReturnColumnPacket actualColumnPacket = describeSingleColumn("WITH foo_cte (n) AS (SELECT 'foo' FROM foo_tbl) SELECT foo_alias.n FROM foo_cte foo_alias");
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actualColumnPacket.write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.VARYING.getValue() + 1);
    }
    
    @Test
    void assertDescribeAliasedCommonTableExpressionShorthandSelect() throws Exception {
        FirebirdReturnColumnPacket actualColumnPacket = describeSingleColumn("WITH foo_cte (n) AS (SELECT 'foo' FROM foo_tbl) SELECT foo_alias.* FROM foo_cte foo_alias");
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actualColumnPacket.write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.VARYING.getValue() + 1);
    }
    
    @Test
    void assertDescribeAliasedCommonTableExpressionShorthandWithCollidingAliasSelect() throws Exception {
        FirebirdReturnColumnPacket actualColumnPacket = describeSingleColumn(
                "WITH foo_cte (n) AS (SELECT 1 FROM foo_tbl), bar_cte (n) AS (SELECT 'foo' FROM foo_tbl) SELECT foo_alias.* FROM foo_cte foo_alias JOIN bar_cte foo_cte ON 1 = 1");
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actualColumnPacket.write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
    }
    
    @Test
    void assertDescribeAliasedCommonTableExpressionWithCollidingAliasSelect() throws Exception {
        FirebirdReturnColumnPacket actualColumnPacket = describeSingleColumn(
                "WITH foo_cte (n) AS (SELECT 1 FROM foo_tbl), bar_cte (n) AS (SELECT 'foo' FROM foo_tbl) SELECT foo_cte.n FROM foo_cte foo_alias JOIN bar_cte foo_cte ON 1 = 1");
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actualColumnPacket.write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.VARYING.getValue() + 1);
    }
    
    @Test
    void assertDescribeCommonTableExpressionWithDerivedTableSelect() throws Exception {
        FirebirdReturnColumnPacket actualColumnPacket = describeSingleColumn("WITH foo_cte (n) AS (SELECT derived_tbl.n FROM (SELECT 'foo' AS n FROM foo_tbl) derived_tbl) SELECT n FROM foo_cte");
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actualColumnPacket.write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.VARYING.getValue() + 1);
    }
    
    @Test
    void assertDescribeDerivedTableFromCommonTableExpressionSelect() throws Exception {
        FirebirdReturnColumnPacket actualColumnPacket = describeSingleColumn("WITH foo_cte (n) AS (SELECT 'foo' FROM foo_tbl) SELECT derived_tbl.n FROM (SELECT n FROM foo_cte) derived_tbl");
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actualColumnPacket.write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.VARYING.getValue() + 1);
    }
    
    @Test
    void assertDescribeDerivedTableWithScalarSubquerySelect() throws Exception {
        when(packet.getSQL()).thenReturn("SELECT (SELECT 2 AS m FROM foo_tbl) AS m, derived_tbl.n FROM (SELECT 'foo' AS n FROM foo_tbl) derived_tbl");
        mockDescribeTypeAndAliasRequest();
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(2));
        FirebirdPacketPayload scalarSubqueryPayload = mock(FirebirdPacketPayload.class);
        when(scalarSubqueryPayload.getCharset()).thenReturn(StandardCharsets.UTF_8);
        actualReturnPacket.getDescribeSelect().get(0).write(scalarSubqueryPayload);
        verify(scalarSubqueryPayload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
        verify(scalarSubqueryPayload).writeBytes("m".getBytes(StandardCharsets.UTF_8));
        FirebirdPacketPayload derivedColumnPayload = mock(FirebirdPacketPayload.class);
        when(derivedColumnPayload.getCharset()).thenReturn(StandardCharsets.UTF_8);
        actualReturnPacket.getDescribeSelect().get(1).write(derivedColumnPayload);
        verify(derivedColumnPayload).writeInt4LE(FirebirdBinaryColumnType.VARYING.getValue() + 1);
        verify(derivedColumnPayload).writeBytes("n".getBytes(StandardCharsets.UTF_8));
    }
    
    @Test
    void assertDescribeRenamedDerivedTableColumnSelect() throws Exception {
        when(packet.getSQL()).thenReturn("SELECT derived_tbl.n, derived_tbl.* FROM (SELECT id AS n FROM foo_tbl) derived_tbl");
        mockDescribeTypeAndAliasRequest();
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(2));
        FirebirdPacketPayload explicitColumnPayload = mock(FirebirdPacketPayload.class);
        when(explicitColumnPayload.getCharset()).thenReturn(StandardCharsets.UTF_8);
        actualReturnPacket.getDescribeSelect().get(0).write(explicitColumnPayload);
        verify(explicitColumnPayload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
        verify(explicitColumnPayload).writeBytes("n".getBytes(StandardCharsets.UTF_8));
        FirebirdPacketPayload shorthandColumnPayload = mock(FirebirdPacketPayload.class);
        when(shorthandColumnPayload.getCharset()).thenReturn(StandardCharsets.UTF_8);
        actualReturnPacket.getDescribeSelect().get(1).write(shorthandColumnPayload);
        verify(shorthandColumnPayload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
        verify(shorthandColumnPayload).writeBytes("n".getBytes(StandardCharsets.UTF_8));
    }
    
    @Test
    void assertDescribeCaseOnlyRenamedDerivedTableColumnSelect() throws Exception {
        when(packet.getSQL()).thenReturn("SELECT derived_tbl.\"ID\", derived_tbl.* FROM (SELECT id AS \"ID\" FROM foo_tbl) derived_tbl");
        mockDescribeTypeAndAliasRequest();
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(2));
        FirebirdPacketPayload explicitColumnPayload = mock(FirebirdPacketPayload.class);
        when(explicitColumnPayload.getCharset()).thenReturn(StandardCharsets.UTF_8);
        actualReturnPacket.getDescribeSelect().get(0).write(explicitColumnPayload);
        verify(explicitColumnPayload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
        verify(explicitColumnPayload).writeBytes("ID".getBytes(StandardCharsets.UTF_8));
        FirebirdPacketPayload shorthandColumnPayload = mock(FirebirdPacketPayload.class);
        when(shorthandColumnPayload.getCharset()).thenReturn(StandardCharsets.UTF_8);
        actualReturnPacket.getDescribeSelect().get(1).write(shorthandColumnPayload);
        verify(shorthandColumnPayload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
        verify(shorthandColumnPayload).writeBytes("ID".getBytes(StandardCharsets.UTF_8));
    }
    
    @Test
    void assertDescribeSpecialCharacterRenamedDerivedTableColumnSelect() throws Exception {
        when(packet.getSQL()).thenReturn("SELECT derived_tbl.\"[n]\", derived_tbl.* FROM (SELECT id AS \"[n]\" FROM foo_tbl) derived_tbl");
        mockDescribeTypeAndAliasRequest();
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(2));
        FirebirdPacketPayload explicitColumnPayload = mock(FirebirdPacketPayload.class);
        when(explicitColumnPayload.getCharset()).thenReturn(StandardCharsets.UTF_8);
        actualReturnPacket.getDescribeSelect().get(0).write(explicitColumnPayload);
        verify(explicitColumnPayload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
        verify(explicitColumnPayload).writeBytes("[n]".getBytes(StandardCharsets.UTF_8));
        FirebirdPacketPayload shorthandColumnPayload = mock(FirebirdPacketPayload.class);
        when(shorthandColumnPayload.getCharset()).thenReturn(StandardCharsets.UTF_8);
        actualReturnPacket.getDescribeSelect().get(1).write(shorthandColumnPayload);
        verify(shorthandColumnPayload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
        verify(shorthandColumnPayload).writeBytes("[n]".getBytes(StandardCharsets.UTF_8));
    }
    
    @Test
    void assertDescribeCaseOnlyDifferentDerivedTableColumnsSelect() throws Exception {
        when(packet.getSQL()).thenReturn("SELECT derived_tbl.\"a\", derived_tbl.\"A\" FROM (SELECT 1 AS \"a\", 'foo' AS \"A\" FROM foo_tbl) derived_tbl");
        mockDescribeTypeAndAliasRequest();
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(2));
        FirebirdPacketPayload lowerCaseColumnPayload = mock(FirebirdPacketPayload.class);
        when(lowerCaseColumnPayload.getCharset()).thenReturn(StandardCharsets.UTF_8);
        actualReturnPacket.getDescribeSelect().get(0).write(lowerCaseColumnPayload);
        verify(lowerCaseColumnPayload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
        verify(lowerCaseColumnPayload).writeBytes("a".getBytes(StandardCharsets.UTF_8));
        FirebirdPacketPayload upperCaseColumnPayload = mock(FirebirdPacketPayload.class);
        when(upperCaseColumnPayload.getCharset()).thenReturn(StandardCharsets.UTF_8);
        actualReturnPacket.getDescribeSelect().get(1).write(upperCaseColumnPayload);
        verify(upperCaseColumnPayload).writeInt4LE(FirebirdBinaryColumnType.VARYING.getValue() + 1);
        verify(upperCaseColumnPayload).writeBytes("A".getBytes(StandardCharsets.UTF_8));
    }
    
    @Test
    void assertDescribeCaseOnlyDifferentDerivedTableColumnsShorthandSelect() throws Exception {
        when(packet.getSQL()).thenReturn("SELECT * FROM (SELECT 1 AS \"a\", 'foo' AS \"A\" FROM foo_tbl) derived_tbl");
        mockDescribeTypeAndAliasRequest();
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(2));
        FirebirdPacketPayload lowerCaseColumnPayload = mock(FirebirdPacketPayload.class);
        when(lowerCaseColumnPayload.getCharset()).thenReturn(StandardCharsets.UTF_8);
        actualReturnPacket.getDescribeSelect().get(0).write(lowerCaseColumnPayload);
        verify(lowerCaseColumnPayload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
        verify(lowerCaseColumnPayload).writeBytes("a".getBytes(StandardCharsets.UTF_8));
        FirebirdPacketPayload upperCaseColumnPayload = mock(FirebirdPacketPayload.class);
        when(upperCaseColumnPayload.getCharset()).thenReturn(StandardCharsets.UTF_8);
        actualReturnPacket.getDescribeSelect().get(1).write(upperCaseColumnPayload);
        verify(upperCaseColumnPayload).writeInt4LE(FirebirdBinaryColumnType.VARYING.getValue() + 1);
        verify(upperCaseColumnPayload).writeBytes("A".getBytes(StandardCharsets.UTF_8));
    }
    
    @Test
    void assertDescribeDerivedTableColumnWithDataSourceHintSelect() throws Exception {
        HintValueContext hintValueContext = new HintValueContext();
        hintValueContext.setDataSourceName("foo_ds");
        when(packet.getHintValueContext()).thenReturn(hintValueContext);
        FirebirdReturnColumnPacket actualColumnPacket = describeSingleColumn("SELECT derived_tbl.id FROM (SELECT id FROM foo_tbl) derived_tbl");
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actualColumnPacket.write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
    }
    
    @Test
    void assertDescribeUnquotedCaseVariantDerivedTableColumnSelect() throws Exception {
        FirebirdReturnColumnPacket actualColumnPacket = describeSingleColumn("SELECT derived_tbl.a FROM (SELECT 1 AS \"a\", 'foo' AS \"A\" FROM foo_tbl) derived_tbl");
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actualColumnPacket.write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.VARYING.getValue() + 1);
    }
    
    @Test
    void assertDescribeUnquotedCaseVariantCommonTableExpressionColumnsSelect() throws Exception {
        when(packet.getSQL()).thenReturn("WITH foo_cte (\"a\", \"A\") AS (SELECT 1, 'foo' FROM foo_tbl) SELECT a, A FROM foo_cte");
        mockDescribeTypeAndAliasRequest();
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(2));
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(0), FirebirdBinaryColumnType.VARYING, "A");
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(1), FirebirdBinaryColumnType.VARYING, "A");
    }
    
    @Test
    void assertDescribeUnquotedColumnMatchingLaterJoinedCommonTableExpressionSelect() throws Exception {
        when(packet.getSQL()).thenReturn("WITH foo_cte (\"a\") AS (SELECT 1 FROM foo_tbl), bar_cte (\"A\") AS (SELECT 'foo' FROM foo_tbl) SELECT a FROM foo_cte JOIN bar_cte ON 1 = 1");
        mockDescribeTypeAndAliasRequest();
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(1));
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(0), FirebirdBinaryColumnType.VARYING, "A");
    }
    
    @Test
    void assertDescribeCaseOnlyDifferentNaturalJoinColumnsShorthandSelect() throws Exception {
        when(packet.getSQL()).thenReturn("WITH foo_cte (\"A\", \"a\") AS (SELECT 'foo', 1 FROM foo_tbl) SELECT * FROM foo_cte NATURAL JOIN (SELECT 'bar' AS \"A\" FROM foo_tbl) derived_tbl");
        mockDescribeTypeAndAliasRequest();
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(2));
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(0), FirebirdBinaryColumnType.VARYING, "A");
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(1), FirebirdBinaryColumnType.LONG, "a");
    }
    
    @Test
    void assertDescribeUsingJoinColumnWithDifferentTypesShorthandSelect() throws Exception {
        when(packet.getSQL()).thenReturn("WITH foo_cte (n) AS (SELECT 1 FROM foo_tbl), bar_cte (n) AS (SELECT 2147483648 FROM foo_tbl) SELECT * FROM foo_cte JOIN bar_cte USING (n)");
        mockDescribeTypeAndAliasRequest();
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(1));
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(0), FirebirdBinaryColumnType.INT64, "n");
    }
    
    @Test
    void assertDescribeUsingJoinColumnWithDifferentTypesSelect() throws Exception {
        when(packet.getSQL()).thenReturn("WITH foo_cte (n) AS (SELECT 1 FROM foo_tbl), bar_cte (n) AS (SELECT 2147483648 FROM foo_tbl) SELECT n, foo_cte.n FROM foo_cte JOIN bar_cte USING (n)");
        mockDescribeTypeAndAliasRequest();
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(2));
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(0), FirebirdBinaryColumnType.INT64, "n");
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(1), FirebirdBinaryColumnType.LONG, "n");
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("assertDescribeMergedColumnTypeArguments")
    void assertDescribeMergedColumnType(final String name, final String sql, final FirebirdBinaryColumnType expectedType, final String expectedAlias) throws Exception {
        when(packet.getSQL()).thenReturn(sql);
        mockDescribeTypeAndAliasRequest();
        assertColumnTypeAndAlias(executeAndGetReturnPacket().getDescribeSelect().get(0), expectedType, expectedAlias);
    }
    
    private static Stream<Arguments> assertDescribeMergedColumnTypeArguments() {
        return Stream.of(
                Arguments.of("wildcard_with_physical_right_source", "WITH foo_cte (id) AS (SELECT 1 FROM foo_tbl) SELECT * FROM foo_cte JOIN baz_tbl USING (id)", FirebirdBinaryColumnType.INT64, "ID"),
                Arguments.of("wildcard_with_physical_left_source", "WITH foo_cte (id) AS (SELECT 1 FROM foo_tbl) SELECT * FROM baz_tbl RIGHT JOIN foo_cte USING (id)",
                        FirebirdBinaryColumnType.INT64, "ID"),
                Arguments.of("wildcard_with_physical_natural_join", "WITH foo_cte (id) AS (SELECT 1 FROM foo_tbl) SELECT * FROM foo_cte NATURAL JOIN baz_tbl", FirebirdBinaryColumnType.INT64, "ID"),
                Arguments.of("wildcard_with_chained_physical_source", "WITH foo_cte (id) AS (SELECT 1 FROM foo_tbl) SELECT * FROM foo_cte JOIN bar_tbl USING (id) JOIN baz_tbl USING (id)",
                        FirebirdBinaryColumnType.INT64, "ID"),
                Arguments.of("column_with_physical_right_source", "WITH foo_cte (id) AS (SELECT 1 FROM foo_tbl) SELECT id FROM foo_cte JOIN baz_tbl USING (id)", FirebirdBinaryColumnType.INT64, "ID"),
                Arguments.of("column_with_physical_left_source", "WITH foo_cte (id) AS (SELECT 2147483648 FROM foo_tbl) SELECT id FROM bar_tbl JOIN foo_cte USING (id)",
                        FirebirdBinaryColumnType.INT64, "ID"),
                Arguments.of("wildcard_with_chained_using_join", "WITH a (n) AS (SELECT 1 FROM foo_tbl), b (n) AS (SELECT 2147483648 FROM foo_tbl), c (n) AS (SELECT 2 FROM foo_tbl)"
                        + " SELECT * FROM a JOIN b USING (n) JOIN c USING (n)", FirebirdBinaryColumnType.INT64, "n"),
                Arguments.of("wildcard_with_chained_natural_join", "WITH a (n) AS (SELECT 1 FROM foo_tbl), b (n) AS (SELECT 2147483648 FROM foo_tbl), c (n) AS (SELECT 2 FROM foo_tbl)"
                        + " SELECT * FROM a NATURAL JOIN b NATURAL JOIN c", FirebirdBinaryColumnType.INT64, "n"),
                Arguments.of("common_table_expression_with_union", "WITH a (n) AS (SELECT 1 FROM foo_tbl UNION ALL SELECT 2147483648 FROM foo_tbl) SELECT n FROM a",
                        FirebirdBinaryColumnType.INT64, "n"),
                Arguments.of("common_table_expression_with_three_unions", "WITH a (n) AS (SELECT 1 FROM foo_tbl UNION ALL SELECT 2 FROM foo_tbl UNION ALL SELECT 2147483648 FROM foo_tbl)"
                        + " SELECT * FROM a", FirebirdBinaryColumnType.INT64, "n"),
                Arguments.of("derived_table_with_union", "SELECT d.n FROM (SELECT 1 AS n FROM foo_tbl UNION ALL SELECT 2147483648 FROM foo_tbl) d", FirebirdBinaryColumnType.INT64, "n"),
                Arguments.of("recursive_common_table_expression", "WITH RECURSIVE a (n) AS (SELECT 1 FROM foo_tbl UNION ALL SELECT 2147483648 FROM a WHERE n < 3) SELECT n FROM a",
                        FirebirdBinaryColumnType.LONG, "n"),
                Arguments.of("recursive_with_clause_without_self_reference", "WITH RECURSIVE a (n) AS (SELECT 1 FROM foo_tbl UNION ALL SELECT 2147483648 FROM foo_tbl) SELECT n FROM a",
                        FirebirdBinaryColumnType.INT64, "n"),
                Arguments.of("outer_union", "WITH a (n) AS (SELECT 1 FROM foo_tbl) SELECT n FROM a UNION ALL SELECT 2147483648 FROM foo_tbl", FirebirdBinaryColumnType.INT64, "n"),
                Arguments.of("number_with_text", "WITH a (n) AS (SELECT 1 FROM foo_tbl UNION ALL SELECT name FROM baz_tbl) SELECT n FROM a", FirebirdBinaryColumnType.VARYING, "n"),
                Arguments.of("null_with_number", "WITH a (n) AS (SELECT NULL FROM foo_tbl UNION ALL SELECT 1 FROM foo_tbl) SELECT n FROM a", FirebirdBinaryColumnType.LONG, "n"),
                Arguments.of("boolean_literals", "WITH a (n) AS (SELECT TRUE FROM foo_tbl UNION ALL SELECT FALSE FROM foo_tbl) SELECT n FROM a", FirebirdBinaryColumnType.BOOLEAN, "n"));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("assertDescribeMergedColumnLengthArguments")
    void assertDescribeMergedColumnLength(final String name, final String sql, final int expectedLength) throws Exception {
        FirebirdNonFixedLengthColumnSizeRegistry.refreshTable("foo_db", "baz_tbl", Collections.singletonMap("NAME", 20));
        when(packet.getSQL()).thenReturn(sql);
        when(packet.nextItem()).thenReturn(true, true, true, true, true, true, false);
        when(packet.getCurrentItem()).thenReturn(FirebirdSQLInfoPacketType.STMT_TYPE, FirebirdSQLInfoPacketType.SELECT, FirebirdSQLInfoPacketType.TYPE, FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.DESCRIBE_END, FirebirdSQLInfoPacketType.DESCRIBE_END);
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        executeAndGetReturnPacket().getDescribeSelect().get(0).write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.VARYING.getValue() + 1);
        verify(payload).writeInt4LE(expectedLength);
    }
    
    private static Stream<Arguments> assertDescribeMergedColumnLengthArguments() {
        return Stream.of(
                Arguments.of("full_join", "WITH a (n) AS (SELECT 'x' FROM foo_tbl), b (n) AS (SELECT 'long' FROM foo_tbl) SELECT * FROM a FULL JOIN b USING (n)", 4),
                Arguments.of("union", "WITH a (n) AS (SELECT 'long' FROM foo_tbl UNION ALL SELECT 'x' FROM foo_tbl) SELECT n FROM a", 4),
                Arguments.of("literal_with_physical_column", "WITH a (name) AS (SELECT 'x' FROM foo_tbl) SELECT * FROM a JOIN baz_tbl USING (name)", 20),
                Arguments.of("physical_column_with_literal", "WITH a (n) AS (SELECT name FROM baz_tbl UNION ALL SELECT 'x' FROM foo_tbl) SELECT n FROM a", 20),
                Arguments.of("literal_with_concatenation", "WITH a (n) AS (SELECT 'x' FROM foo_tbl UNION ALL SELECT 'a' || 'bc' FROM foo_tbl) SELECT n FROM a", 3),
                Arguments.of("concatenation_with_literal", "WITH a (n) AS (SELECT 'a' || 'bc' FROM foo_tbl UNION ALL SELECT 'x' FROM foo_tbl) SELECT n FROM a", 3),
                Arguments.of("concatenated_column_and_number", "WITH a (n) AS (SELECT name || 1 FROM baz_tbl) SELECT n FROM a", 31),
                Arguments.of("number_with_physical_column", "WITH a (n) AS (SELECT 1 FROM foo_tbl UNION ALL SELECT name FROM baz_tbl) SELECT n FROM a", 20),
                Arguments.of("physical_column_with_number", "WITH a (n) AS (SELECT name FROM baz_tbl UNION ALL SELECT 1 FROM foo_tbl) SELECT n FROM a", 20),
                Arguments.of("number_with_short_text", "WITH a (n) AS (SELECT 'x' FROM foo_tbl UNION ALL SELECT 1 FROM foo_tbl) SELECT n FROM a", 11),
                Arguments.of("outer_union", "WITH a (n) AS (SELECT 'x' FROM foo_tbl) SELECT n FROM a UNION ALL SELECT 'long' FROM foo_tbl", 4),
                Arguments.of("cast", "WITH a (n) AS (SELECT CAST(1 AS VARCHAR(8)) FROM foo_tbl) SELECT n FROM a", 8),
                Arguments.of("case", "WITH a (n) AS (SELECT CASE WHEN id = 1 THEN 'x' ELSE 'long' END FROM foo_tbl) SELECT n FROM a", 4),
                Arguments.of("upper", "WITH a (n) AS (SELECT UPPER(name) FROM baz_tbl) SELECT n FROM a", 20),
                Arguments.of("unknown_width", "WITH a (n) AS (SELECT CURRENT_USER FROM foo_tbl) SELECT n FROM a", 32765));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("assertDescribeColumnsArguments")
    void assertDescribeColumns(final String name, final String sql, final List<FirebirdBinaryColumnType> expectedTypes, final List<String> expectedAliases) throws Exception {
        when(packet.getSQL()).thenReturn(sql);
        assertDescribedColumns(expectedTypes, expectedAliases);
    }
    
    private void assertDescribedColumns(final List<FirebirdBinaryColumnType> expectedTypes, final List<String> expectedAliases) throws SQLException {
        mockDescribeTypeAndAliasRequest();
        List<FirebirdReturnColumnPacket> actual = executeAndGetReturnPacket().getDescribeSelect();
        assertThat(actual.size(), is(expectedTypes.size()));
        for (int i = 0; i < expectedTypes.size(); i++) {
            assertColumnTypeAndAlias(actual.get(i), expectedTypes.get(i), expectedAliases.get(i));
        }
    }
    
    private static Stream<Arguments> assertDescribeColumnsArguments() {
        return Stream.of(
                Arguments.of("using_join", "WITH a (x, n) AS (SELECT 'x', 1 FROM foo_tbl), b (n) AS (SELECT 2147483648 FROM foo_tbl) SELECT * FROM a JOIN b USING (n)",
                        Arrays.asList(FirebirdBinaryColumnType.VARYING, FirebirdBinaryColumnType.INT64), Arrays.asList("x", "n")),
                Arguments.of("natural_join", "WITH a (x, n) AS (SELECT 'x', 1 FROM foo_tbl), b (n) AS (SELECT 2147483648 FROM foo_tbl) SELECT * FROM a NATURAL JOIN b",
                        Arrays.asList(FirebirdBinaryColumnType.VARYING, FirebirdBinaryColumnType.INT64), Arrays.asList("x", "n")),
                Arguments.of("right_join", "WITH a (x, n) AS (SELECT 'x', 1 FROM foo_tbl), b (n, y) AS (SELECT 2147483648, 2 FROM foo_tbl) SELECT * FROM a RIGHT JOIN b USING (n)",
                        Arrays.asList(FirebirdBinaryColumnType.VARYING, FirebirdBinaryColumnType.INT64, FirebirdBinaryColumnType.LONG), Arrays.asList("x", "n", "y")),
                Arguments.of("using_join_in_declared_columns",
                        "WITH a (x, n) AS (SELECT 'x', 1 FROM foo_tbl), b (n) AS (SELECT 2147483648 FROM foo_tbl), c (f, g) AS (SELECT * FROM a JOIN b USING (n)) SELECT * FROM c",
                        Arrays.asList(FirebirdBinaryColumnType.VARYING, FirebirdBinaryColumnType.INT64), Arrays.asList("f", "g")),
                Arguments.of("using_join_with_unquoted_aliases", "WITH a AS (SELECT 1 AS n FROM foo_tbl), b AS (SELECT 2147483648 AS n FROM foo_tbl) SELECT * FROM a JOIN b USING (n)",
                        Collections.singletonList(FirebirdBinaryColumnType.INT64), Collections.singletonList("n")),
                Arguments.of("natural_join_with_case_distinct_column", "WITH a (\"id\") AS (SELECT 1 FROM foo_tbl) SELECT * FROM a NATURAL JOIN baz_tbl",
                        Arrays.asList(FirebirdBinaryColumnType.LONG, FirebirdBinaryColumnType.INT64, FirebirdBinaryColumnType.VARYING), Arrays.asList("id", "ID", "NAME")),
                Arguments.of("reversed_natural_join_with_case_distinct_column", "WITH a (\"id\") AS (SELECT 1 FROM foo_tbl) SELECT * FROM baz_tbl NATURAL JOIN a",
                        Arrays.asList(FirebirdBinaryColumnType.INT64, FirebirdBinaryColumnType.VARYING, FirebirdBinaryColumnType.LONG), Arrays.asList("ID", "NAME", "id")),
                Arguments.of("case_distinct_columns", "WITH a (\"id\") AS (SELECT 'x' FROM foo_tbl) SELECT \"id\", ID FROM baz_tbl JOIN a ON 1 = 1",
                        Arrays.asList(FirebirdBinaryColumnType.VARYING, FirebirdBinaryColumnType.INT64), Arrays.asList("id", "ID")),
                Arguments.of("case_distinct_columns_with_reversed_sources", "WITH a (\"id\") AS (SELECT 'x' FROM foo_tbl) SELECT \"id\", ID FROM a JOIN baz_tbl ON 1 = 1",
                        Arrays.asList(FirebirdBinaryColumnType.VARYING, FirebirdBinaryColumnType.INT64), Arrays.asList("id", "ID")),
                Arguments.of("case_expression", "WITH a (n) AS (SELECT CASE WHEN id = 1 THEN 1 ELSE 0 END FROM foo_tbl) SELECT n FROM a", Collections.singletonList(FirebirdBinaryColumnType.LONG),
                        Collections.singletonList("n")),
                Arguments.of("case_expression_with_literal", "WITH a (n) AS (SELECT CASE WHEN id = 1 THEN 1 ELSE 0 END FROM foo_tbl) SELECT n, 2 AS y FROM a",
                        Arrays.asList(FirebirdBinaryColumnType.LONG, FirebirdBinaryColumnType.LONG), Arrays.asList("n", "y")),
                Arguments.of("simple_case_expression", "WITH a (n) AS (SELECT CASE id WHEN 1 THEN 1 WHEN 2 THEN 2147483648 END FROM foo_tbl) SELECT n FROM a",
                        Collections.singletonList(FirebirdBinaryColumnType.INT64), Collections.singletonList("n")),
                Arguments.of("predicates", "SELECT id = 1 AS a, id IN (1, 2) AS b, NOT (id = 1) AS c, id BETWEEN 1 AND 2 AS d FROM bar_tbl",
                        Arrays.asList(FirebirdBinaryColumnType.BOOLEAN, FirebirdBinaryColumnType.BOOLEAN, FirebirdBinaryColumnType.BOOLEAN, FirebirdBinaryColumnType.BOOLEAN),
                        Arrays.asList("a", "b", "c", "d")),
                Arguments.of("scalar_subqueries", "WITH a (n) AS (SELECT (SELECT 2147483648 AS m FROM foo_tbl) FROM foo_tbl) SELECT n, (SELECT name FROM baz_tbl) AS y FROM a",
                        Arrays.asList(FirebirdBinaryColumnType.INT64, FirebirdBinaryColumnType.VARYING), Arrays.asList("n", "y")),
                Arguments.of("correlated_scalar_subquery", "SELECT (SELECT t.id FROM foo_tbl) AS n FROM baz_tbl t", Collections.singletonList(FirebirdBinaryColumnType.INT64),
                        Collections.singletonList("n")),
                Arguments.of("unsupported_expression", "WITH a (n) AS (SELECT -1 FROM foo_tbl) SELECT n, 2 AS y FROM a", Arrays.asList(FirebirdBinaryColumnType.LONG, FirebirdBinaryColumnType.LONG),
                        Arrays.asList("n", "y")));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("assertDescribeColumnsWithDataSourceHintArguments")
    void assertDescribeColumnsWithDataSourceHint(final String name, final String sql, final List<FirebirdBinaryColumnType> expectedTypes, final List<String> expectedAliases) throws Exception {
        when(packet.getSQL()).thenReturn(sql);
        when(packet.getHintValueContext()).thenReturn(createDataSourceHintValueContext());
        assertDescribedColumns(expectedTypes, expectedAliases);
    }
    
    private static Stream<Arguments> assertDescribeColumnsWithDataSourceHintArguments() {
        return Stream.of(
                Arguments.of("wildcard", "WITH a (n) AS (SELECT 1 FROM foo_tbl) SELECT * FROM a", Collections.singletonList(FirebirdBinaryColumnType.LONG), Collections.singletonList("n")),
                Arguments.of("qualified_wildcard", "WITH a (n) AS (SELECT 1 FROM foo_tbl) SELECT a.* FROM a", Collections.singletonList(FirebirdBinaryColumnType.LONG), Collections.singletonList("n")),
                Arguments.of("physical_origin", "WITH a (n) AS (SELECT id FROM baz_tbl) SELECT a.n FROM a", Collections.singletonList(FirebirdBinaryColumnType.INT64), Collections.singletonList("n")),
                Arguments.of("aliased_physical_origin", "WITH a (n) AS (SELECT t.id FROM baz_tbl t) SELECT a.n FROM a", Collections.singletonList(FirebirdBinaryColumnType.INT64),
                        Collections.singletonList("n")),
                Arguments.of("unqualified_wildcard_over_physical_origin", "WITH a AS (SELECT * FROM baz_tbl) SELECT * FROM a",
                        Arrays.asList(FirebirdBinaryColumnType.INT64, FirebirdBinaryColumnType.VARYING), Arrays.asList("ID", "NAME")));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("assertDescribeExpressionTypeArguments")
    void assertDescribeExpressionType(final String name, final String expression, final FirebirdBinaryColumnType expectedType) throws Exception {
        when(packet.getSQL()).thenReturn(String.format("WITH a (n) AS (SELECT %s FROM bar_tbl) SELECT n FROM a", expression));
        assertDescribedColumns(Collections.singletonList(expectedType), Collections.singletonList("n"));
    }
    
    private static Stream<Arguments> assertDescribeExpressionTypeArguments() {
        return Stream.of(
                Arguments.of("cast", "CAST(1 AS BIGINT)", FirebirdBinaryColumnType.INT64),
                Arguments.of("cast_to_boolean", "CAST(1 AS BOOLEAN)", FirebirdBinaryColumnType.BOOLEAN),
                Arguments.of("cast_to_double", "CAST(1 AS DOUBLE PRECISION)", FirebirdBinaryColumnType.DOUBLE),
                Arguments.of("cast_to_text_blob", "CAST('x' AS BLOB SUB_TYPE TEXT)", FirebirdBinaryColumnType.BLOB),
                Arguments.of("sum_of_integer", "SUM(id)", FirebirdBinaryColumnType.INT64),
                Arguments.of("average", "AVG(id)", FirebirdBinaryColumnType.INT64),
                Arguments.of("maximum", "MAX(id)", FirebirdBinaryColumnType.LONG),
                Arguments.of("sum_of_double", "SUM(CAST(id AS DOUBLE PRECISION))", FirebirdBinaryColumnType.DOUBLE),
                Arguments.of("coalesce", "COALESCE(id, 2147483648)", FirebirdBinaryColumnType.INT64),
                Arguments.of("iif", "IIF(id = 1, 'x', 'y')", FirebirdBinaryColumnType.VARYING),
                Arguments.of("nullif", "NULLIF(id, 1)", FirebirdBinaryColumnType.LONG),
                Arguments.of("boolean", "TRUE", FirebirdBinaryColumnType.BOOLEAN));
    }
    
    @Test
    void assertDescribeUnquotedReferenceToQuotedDerivedTableColumnSelect() throws Exception {
        when(packet.getSQL()).thenReturn("SELECT derived_tbl.n FROM (SELECT id AS \"N\" FROM bar_tbl) derived_tbl");
        mockDescribeTypeAndAliasRequest();
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(1));
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(0), FirebirdBinaryColumnType.LONG, "N");
    }
    
    private void mockDescribeTypeAndAliasRequest() {
        when(packet.nextItem()).thenReturn(true, true, true, true, true, true, false);
        when(packet.getCurrentItem()).thenReturn(FirebirdSQLInfoPacketType.STMT_TYPE, FirebirdSQLInfoPacketType.SELECT, FirebirdSQLInfoPacketType.TYPE, FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.ALIAS, FirebirdSQLInfoPacketType.ALIAS, FirebirdSQLInfoPacketType.DESCRIBE_END, FirebirdSQLInfoPacketType.DESCRIBE_END);
    }
    
    private void assertColumnTypeAndAlias(final FirebirdReturnColumnPacket actual, final FirebirdBinaryColumnType expectedType, final String expectedAlias) {
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        when(payload.getCharset()).thenReturn(StandardCharsets.UTF_8);
        actual.write(payload);
        verify(payload).writeInt4LE(expectedType.getValue() + 1);
        verify(payload).writeBytes(expectedAlias.getBytes(StandardCharsets.UTF_8));
    }
    
    @Test
    void assertDescribeCaseOnlyDifferentDerivedTablePhysicalColumnsSelect() throws Exception {
        when(packet.getSQL()).thenReturn("SELECT derived_tbl.\"a\", derived_tbl.\"A\" FROM (SELECT id AS \"a\", content AS \"A\" FROM foo_tbl) derived_tbl");
        mockDescribeTypeAndAliasRequest();
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(2));
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(0), FirebirdBinaryColumnType.LONG, "a");
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(1), FirebirdBinaryColumnType.BLOB, "A");
    }
    
    @Test
    void assertDescribeCaseOnlyDifferentCommonTableExpressionColumnsShorthandSelect() throws Exception {
        when(packet.getSQL()).thenReturn("WITH foo_cte (\"a\", \"A\") AS (SELECT 1, 'foo' FROM foo_tbl) SELECT foo_cte.* FROM foo_cte");
        mockDescribeTypeAndAliasRequest();
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(2));
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(0), FirebirdBinaryColumnType.LONG, "a");
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(1), FirebirdBinaryColumnType.VARYING, "A");
    }
    
    @Test
    void assertDescribeCaseOnlyDifferentCommonTableExpressionColumnsJoinShorthandSelect() throws Exception {
        when(packet.getSQL()).thenReturn("WITH foo_cte (\"a\", \"A\") AS (SELECT 1, 'foo' FROM foo_tbl) SELECT * FROM foo_cte JOIN foo_tbl ON 1 = 1");
        mockDescribeTypeAndAliasRequest();
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(4));
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(0), FirebirdBinaryColumnType.LONG, "a");
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(1), FirebirdBinaryColumnType.VARYING, "A");
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(2), FirebirdBinaryColumnType.LONG, "id");
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(3), FirebirdBinaryColumnType.BLOB, "content");
    }
    
    @Test
    void assertDescribeCaseOnlyDifferentCommonTableExpressionColumnsUsingJoinShorthandSelect() throws Exception {
        when(packet.getSQL()).thenReturn("WITH foo_cte (\"a\", \"A\", id) AS (SELECT 1, 'foo', id FROM foo_tbl) SELECT * FROM foo_cte JOIN foo_tbl USING (id)");
        mockDescribeTypeAndAliasRequest();
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(4));
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(0), FirebirdBinaryColumnType.LONG, "a");
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(1), FirebirdBinaryColumnType.VARYING, "A");
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(2), FirebirdBinaryColumnType.LONG, "id");
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(3), FirebirdBinaryColumnType.BLOB, "content");
    }
    
    @Test
    void assertDescribeCaseOnlyDifferentCommonTableExpressionColumnsNaturalJoinShorthandSelect() throws Exception {
        when(packet.getSQL()).thenReturn("WITH foo_cte (\"a\", \"A\", id) AS (SELECT 1, 'foo', id FROM bar_tbl) SELECT * FROM foo_cte NATURAL JOIN baz_tbl");
        mockDescribeTypeAndAliasRequest();
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(4));
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(0), FirebirdBinaryColumnType.LONG, "a");
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(1), FirebirdBinaryColumnType.VARYING, "A");
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(2), FirebirdBinaryColumnType.INT64, "ID");
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(3), FirebirdBinaryColumnType.VARYING, "NAME");
    }
    
    @Test
    void assertDescribeCaseOnlyDifferentCommonTableExpressionColumnsThroughIntermediateShorthandSelect() throws Exception {
        when(packet.getSQL()).thenReturn("WITH foo_cte (\"a\", \"A\") AS (SELECT 1, 'foo' FROM foo_tbl), bar_cte AS (SELECT * FROM foo_cte) SELECT * FROM bar_cte");
        mockDescribeTypeAndAliasRequest();
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(2));
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(0), FirebirdBinaryColumnType.LONG, "a");
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(1), FirebirdBinaryColumnType.VARYING, "A");
    }
    
    @Test
    void assertDescribeCaseOnlyDifferentCommonTableExpressionColumnsThroughIntermediateShorthandExplicitSelect() throws Exception {
        when(packet.getSQL()).thenReturn("WITH foo_cte (\"a\", \"A\") AS (SELECT 1, 'foo' FROM foo_tbl), bar_cte AS (SELECT * FROM foo_cte) SELECT bar_cte.\"a\", bar_cte.\"A\" FROM bar_cte");
        mockDescribeTypeAndAliasRequest();
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(2));
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(0), FirebirdBinaryColumnType.LONG, "a");
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(1), FirebirdBinaryColumnType.VARYING, "A");
    }
    
    @Test
    void assertDescribeCaseOnlyDifferentQuotedDerivedTableAliasesShorthandSelect() throws Exception {
        when(packet.getSQL()).thenReturn("SELECT \"A\".* FROM (SELECT 1 AS n FROM foo_tbl) \"a\" JOIN (SELECT 'foo' AS n FROM foo_tbl) \"A\" ON 1 = 1");
        mockDescribeTypeAndAliasRequest();
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(1));
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(0), FirebirdBinaryColumnType.VARYING, "n");
    }
    
    @Test
    void assertDescribeDerivedTableWithOwnCommonTableExpressionSelect() throws Exception {
        FirebirdReturnColumnPacket actualColumnPacket = describeSingleColumn("SELECT derived_tbl.n FROM (WITH foo_cte (n) AS (SELECT 'foo' FROM foo_tbl) SELECT n FROM foo_cte) derived_tbl");
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actualColumnPacket.write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.VARYING.getValue() + 1);
    }
    
    @Test
    void assertDescribeUpperCaseMetadataDerivedTableColumnSelect() throws Exception {
        when(packet.getSQL()).thenReturn("SELECT derived_tbl.id, derived_tbl.* FROM (SELECT id FROM bar_tbl) derived_tbl");
        mockDescribeTypeAndAliasRequest();
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(2));
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(0), FirebirdBinaryColumnType.LONG, "ID");
        assertColumnTypeAndAlias(actualReturnPacket.getDescribeSelect().get(1), FirebirdBinaryColumnType.LONG, "ID");
    }
    
    @Test
    void assertDescribeCommonTableExpressionWithShorthandSelect() throws Exception {
        FirebirdReturnColumnPacket actualColumnPacket = describeSingleColumn("WITH foo_cte (a, b, n) AS (SELECT foo_tbl.*, 'foo' FROM foo_tbl) SELECT n FROM foo_cte");
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actualColumnPacket.write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.VARYING.getValue() + 1);
    }
    
    @Test
    void assertDescribeChainedCommonTableExpressionSelect() throws Exception {
        when(packet.getSQL()).thenReturn("WITH foo_cte (n) AS (SELECT 1 FROM foo_tbl), bar_cte (m) AS (SELECT n FROM foo_cte) SELECT bar_cte.m FROM bar_cte");
        mockDescribeTypeAndAliasRequest();
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(1));
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        when(payload.getCharset()).thenReturn(StandardCharsets.UTF_8);
        actualReturnPacket.getDescribeSelect().get(0).write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
        verify(payload).writeBytes("m".getBytes(StandardCharsets.UTF_8));
    }
    
    @Test
    void assertDescribeUpdateReturningTargetAndOldAndNewColumns() throws Exception {
        when(packet.getSQL()).thenReturn("UPDATE baz_tbl SET name = 'foo' WHERE id = -1 RETURNING id, OLD.name, NEW.name");
        assertDescribedColumns(Arrays.asList(FirebirdBinaryColumnType.INT64, FirebirdBinaryColumnType.VARYING, FirebirdBinaryColumnType.VARYING), Arrays.asList("ID", "NAME", "NAME"));
    }
    
    @Test
    void assertDescribeUpdateReturningOldAndNewColumns() throws Exception {
        when(packet.getSQL()).thenReturn("UPDATE foo_tbl SET id = 1 WHERE id = -1 RETURNING OLD.id, NEW.id");
        mockDescribeRequest(FirebirdSQLInfoPacketType.SELECT);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getType(), is(FirebirdSQLInfoReturnValue.EXEC_PROCEDURE));
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(2));
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeSelect().get(0).write(payload);
        actualReturnPacket.getDescribeSelect().get(1).write(payload);
        verify(payload, times(2)).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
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
    
    private HintValueContext createDataSourceHintValueContext() {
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
