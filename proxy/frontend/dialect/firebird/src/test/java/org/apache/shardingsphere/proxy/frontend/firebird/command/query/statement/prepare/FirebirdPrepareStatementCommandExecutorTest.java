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
import org.apache.shardingsphere.database.connector.firebird.metadata.data.FirebirdNumericColumnScaleRegistry;
import org.apache.shardingsphere.database.exception.core.exception.syntax.database.NoDatabaseSelectedException;
import org.apache.shardingsphere.database.exception.core.exception.syntax.database.UnknownDatabaseException;
import org.apache.shardingsphere.database.protocol.constant.CommonConstants;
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
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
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
import static org.mockito.Mockito.atLeastOnce;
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
        when(connectionSession.getAttributeMap().attr(CommonConstants.CHARSET_ATTRIBUTE_KEY).get()).thenReturn(StandardCharsets.UTF_8);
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
        FirebirdNumericColumnScaleRegistry.refreshTable("foo_db", "bar_tbl", Collections.emptyMap());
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
    void assertDescribeInsertSelectParameters() throws Exception {
        when(packet.getSQL()).thenReturn("INSERT INTO foo_tbl (id) SELECT id + ? FROM foo_tbl WHERE id BETWEEN ? AND ?");
        when(packet.nextItem()).thenReturn(true, true, true, true, true, true, false);
        when(packet.getCurrentItem()).thenReturn(FirebirdSQLInfoPacketType.STMT_TYPE, FirebirdSQLInfoPacketType.BIND, FirebirdSQLInfoPacketType.TYPE, FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.DESCRIBE_END, FirebirdSQLInfoPacketType.DESCRIBE_END);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeBind().size(), is(3));
        FirebirdPacketPayload projectionPayload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeBind().get(0).write(projectionPayload);
        verify(projectionPayload).writeInt4LE(FirebirdBinaryColumnType.VARYING.getValue() + 1);
        verify(projectionPayload).writeInt4LE(32765);
        FirebirdPacketPayload lowerBoundPayload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeBind().get(1).write(lowerBoundPayload);
        verify(lowerBoundPayload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
        FirebirdPacketPayload upperBoundPayload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeBind().get(2).write(upperBoundPayload);
        verify(upperBoundPayload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
    }
    
    @Test
    void assertDescribeInsertSelectInParameters() throws Exception {
        when(packet.getSQL()).thenReturn("INSERT INTO foo_tbl (id) SELECT id + 2 FROM foo_tbl WHERE id IN (?, ?)");
        when(packet.nextItem()).thenReturn(true, true, true, true, true, true, false);
        when(packet.getCurrentItem()).thenReturn(FirebirdSQLInfoPacketType.STMT_TYPE, FirebirdSQLInfoPacketType.BIND, FirebirdSQLInfoPacketType.TYPE, FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.DESCRIBE_END, FirebirdSQLInfoPacketType.DESCRIBE_END);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeBind().size(), is(2));
        for (FirebirdReturnColumnPacket each : actualReturnPacket.getDescribeBind()) {
            FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
            each.write(payload);
            verify(payload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
        }
    }
    
    @Test
    void assertDescribeInsertSelectReversedComparisonParameters() throws Exception {
        ShardingSphereColumn idColumn = new ShardingSphereColumn("id", Types.INTEGER, false, false, true, true, false, true);
        ShardingSphereColumn amountColumn = new ShardingSphereColumn("amount", Types.DECIMAL, false, false, true, true, false, true);
        ProxyContext.getInstance().getContextManager().getDatabase("foo_db").getSchema("foo_db")
                .putTable(new ShardingSphereTable("bar_tbl", Arrays.asList(idColumn, amountColumn), Collections.emptyList(), Collections.emptyList()));
        when(packet.getSQL()).thenReturn("INSERT INTO foo_tbl (id) SELECT id + 2 FROM bar_tbl WHERE ? = id AND ? < amount");
        when(packet.nextItem()).thenReturn(true, true, true, true, true, true, false);
        when(packet.getCurrentItem()).thenReturn(FirebirdSQLInfoPacketType.STMT_TYPE, FirebirdSQLInfoPacketType.BIND, FirebirdSQLInfoPacketType.TYPE, FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.DESCRIBE_END, FirebirdSQLInfoPacketType.DESCRIBE_END);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeBind().size(), is(2));
        FirebirdPacketPayload idPayload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeBind().get(0).write(idPayload);
        verify(idPayload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
        FirebirdPacketPayload amountPayload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeBind().get(1).write(amountPayload);
        verify(amountPayload).writeInt4LE(FirebirdBinaryColumnType.VARYING.getValue() + 1);
        verify(amountPayload).writeInt4LE(32765);
        FirebirdServerPreparedStatement actualPreparedStatement = connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(1);
        assertThat(actualPreparedStatement.getExactNumericParameterIndexes(), is(Collections.singleton(1)));
    }
    
    @Test
    void assertDescribeConcatenationParametersAsVarchar() throws Exception {
        when(packet.getSQL()).thenReturn("INSERT INTO foo_tbl (id) SELECT id + 2 FROM foo_tbl WHERE ? || id = 'foo1' AND id || ? = 'foo1'");
        when(packet.nextItem()).thenReturn(true, true, true, true, true, true, false);
        when(packet.getCurrentItem()).thenReturn(FirebirdSQLInfoPacketType.STMT_TYPE, FirebirdSQLInfoPacketType.BIND, FirebirdSQLInfoPacketType.TYPE, FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.DESCRIBE_END, FirebirdSQLInfoPacketType.DESCRIBE_END);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeBind().size(), is(2));
        for (FirebirdReturnColumnPacket each : actualReturnPacket.getDescribeBind()) {
            FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
            each.write(payload);
            verify(payload).writeInt4LE(FirebirdBinaryColumnType.VARYING.getValue() + 1);
            verify(payload).writeInt4LE(32765);
        }
    }
    
    @Test
    void assertDescribeInsertSelectCastParameters() throws Exception {
        when(packet.getSQL()).thenReturn("INSERT INTO foo_tbl (id, content) SELECT CAST(? AS INTEGER), CAST(? AS VARCHAR(20)) FROM foo_tbl");
        when(packet.nextItem()).thenReturn(true, true, true, true, true, true, false);
        when(packet.getCurrentItem()).thenReturn(FirebirdSQLInfoPacketType.STMT_TYPE, FirebirdSQLInfoPacketType.BIND, FirebirdSQLInfoPacketType.TYPE, FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.DESCRIBE_END, FirebirdSQLInfoPacketType.DESCRIBE_END);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeBind().size(), is(2));
        FirebirdPacketPayload integerPayload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeBind().get(0).write(integerPayload);
        verify(integerPayload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
        FirebirdPacketPayload varcharPayload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeBind().get(1).write(varcharPayload);
        verify(varcharPayload).writeInt4LE(FirebirdBinaryColumnType.VARYING.getValue() + 1);
        verify(varcharPayload).writeInt4LE(80);
    }
    
    @Test
    void assertDescribeBetweenAndInCastParameters() throws Exception {
        when(packet.getSQL()).thenReturn(
                "INSERT INTO foo_tbl (id) SELECT id FROM foo_tbl WHERE id BETWEEN CAST(? AS INTEGER) AND CAST(? AS INTEGER) OR id IN (CAST(? AS INTEGER), CAST(? AS VARCHAR(5)))");
        when(packet.nextItem()).thenReturn(true, true, true, true, true, true, false);
        when(packet.getCurrentItem()).thenReturn(FirebirdSQLInfoPacketType.STMT_TYPE, FirebirdSQLInfoPacketType.BIND, FirebirdSQLInfoPacketType.TYPE, FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.DESCRIBE_END, FirebirdSQLInfoPacketType.DESCRIBE_END);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeBind().size(), is(4));
        assertParameterType(actualReturnPacket.getDescribeBind().get(0), FirebirdBinaryColumnType.LONG);
        assertParameterType(actualReturnPacket.getDescribeBind().get(1), FirebirdBinaryColumnType.LONG);
        assertParameterType(actualReturnPacket.getDescribeBind().get(2), FirebirdBinaryColumnType.LONG);
        FirebirdPacketPayload varcharPayload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeBind().get(3).write(varcharPayload);
        verify(varcharPayload).writeInt4LE(FirebirdBinaryColumnType.VARYING.getValue() + 1);
        verify(varcharPayload).writeInt4LE(20);
    }
    
    @Test
    void assertDescribeCharacterCastParametersWithMultibyteLength() throws Exception {
        when(packet.getSQL()).thenReturn("SELECT CAST(? AS VARCHAR(5) CHARACTER SET UTF8), CAST(? AS CHAR), CAST(? AS VARCHAR(10000)), CAST(? AS CHAR(32767) CHARACTER SET ISO8859_1) FROM foo_tbl");
        mockDescribeBindTypeSubTypeAndLength();
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeBind().size(), is(4));
        int varyingType = FirebirdBinaryColumnType.VARYING.getValue() + 1;
        assertThat(getWrittenIntegers(actualReturnPacket.getDescribeBind().get(0)), is(Arrays.asList(varyingType, 4, 20)));
        assertThat(getWrittenIntegers(actualReturnPacket.getDescribeBind().get(1)), is(Arrays.asList(varyingType, 4, 4)));
        assertThat(getWrittenIntegers(actualReturnPacket.getDescribeBind().get(2)), is(Arrays.asList(varyingType, 4, 32765)));
        assertThat(getWrittenIntegers(actualReturnPacket.getDescribeBind().get(3)), is(Arrays.asList(varyingType, 4, 32767)));
    }
    
    private void mockDescribeBindTypeSubTypeAndLength() {
        when(packet.nextItem()).thenReturn(true, true, true, true, true, true, true, false);
        when(packet.getCurrentItem()).thenReturn(FirebirdSQLInfoPacketType.STMT_TYPE, FirebirdSQLInfoPacketType.BIND, FirebirdSQLInfoPacketType.TYPE, FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.SUB_TYPE, FirebirdSQLInfoPacketType.SUB_TYPE, FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.LENGTH,
                FirebirdSQLInfoPacketType.DESCRIBE_END, FirebirdSQLInfoPacketType.DESCRIBE_END);
    }
    
    private List<Integer> getWrittenIntegers(final FirebirdReturnColumnPacket packet) {
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        packet.write(payload);
        ArgumentCaptor<Integer> captor = ArgumentCaptor.forClass(Integer.class);
        verify(payload, atLeastOnce()).writeInt4LE(captor.capture());
        return captor.getAllValues();
    }
    
    @Test
    void assertDescribeCharacterCastParametersWithSingleByteConnectionCharset() throws Exception {
        when(connectionSession.getAttributeMap().attr(CommonConstants.CHARSET_ATTRIBUTE_KEY).get()).thenReturn(StandardCharsets.ISO_8859_1);
        when(packet.getSQL()).thenReturn("SELECT CAST(? AS VARCHAR(20)), CAST(? AS CHAR), CAST(? AS CHAR(32767)) FROM foo_tbl");
        mockDescribeBindTypeSubTypeAndLength();
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeBind().size(), is(3));
        int varyingType = FirebirdBinaryColumnType.VARYING.getValue() + 1;
        assertThat(getWrittenIntegers(actualReturnPacket.getDescribeBind().get(0)), is(Arrays.asList(varyingType, 0, 20)));
        assertThat(getWrittenIntegers(actualReturnPacket.getDescribeBind().get(1)), is(Arrays.asList(varyingType, 0, 1)));
        assertThat(getWrittenIntegers(actualReturnPacket.getDescribeBind().get(2)), is(Arrays.asList(varyingType, 0, 32767)));
    }
    
    @Test
    void assertDescribeBlobAndDomainCastParameters() throws Exception {
        when(packet.getSQL()).thenReturn("SELECT CAST(? AS BLOB SUB_TYPE TEXT), CAST(? AS BLOB), CAST(? AS BLOB (80, 1)), CAST(? AS BLOB CHARACTER SET UTF8), CAST(? AS BLOB_NUMBER) FROM foo_tbl");
        when(packet.nextItem()).thenReturn(true, true, true, true, true, true, true, false);
        when(packet.getCurrentItem()).thenReturn(FirebirdSQLInfoPacketType.STMT_TYPE, FirebirdSQLInfoPacketType.BIND, FirebirdSQLInfoPacketType.TYPE, FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.SUB_TYPE, FirebirdSQLInfoPacketType.SUB_TYPE, FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.LENGTH,
                FirebirdSQLInfoPacketType.DESCRIBE_END, FirebirdSQLInfoPacketType.DESCRIBE_END);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeBind().size(), is(5));
        FirebirdPacketPayload textBlobPayload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeBind().get(0).write(textBlobPayload);
        verify(textBlobPayload).writeInt4LE(FirebirdBinaryColumnType.BLOB.getValue() + 1);
        verify(textBlobPayload).writeInt4LE(1);
        FirebirdPacketPayload binaryBlobPayload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeBind().get(1).write(binaryBlobPayload);
        verify(binaryBlobPayload).writeInt4LE(FirebirdBinaryColumnType.BLOB.getValue() + 1);
        verify(binaryBlobPayload).writeInt4LE(0);
        FirebirdPacketPayload abbreviatedTextBlobPayload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeBind().get(2).write(abbreviatedTextBlobPayload);
        verify(abbreviatedTextBlobPayload).writeInt4LE(1);
        FirebirdPacketPayload characterSetBlobPayload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeBind().get(3).write(characterSetBlobPayload);
        verify(characterSetBlobPayload).writeInt4LE(1);
        FirebirdPacketPayload domainPayload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeBind().get(4).write(domainPayload);
        verify(domainPayload).writeInt4LE(FirebirdBinaryColumnType.VARYING.getValue() + 1);
        verify(domainPayload).writeInt4LE(32765);
    }
    
    @Test
    void assertDescribeExactNumericAndTimeWithTimeZoneColumnParametersAsVarchar() throws Exception {
        ShardingSphereColumn amountColumn = new ShardingSphereColumn("amount", Types.DECIMAL, false, false, true, true, false, true);
        ShardingSphereColumn startTimeColumn = new ShardingSphereColumn("start_time", Types.TIME_WITH_TIMEZONE, false, false, true, true, false, true);
        ProxyContext.getInstance().getContextManager().getDatabase("foo_db").getSchema("foo_db")
                .putTable(new ShardingSphereTable("bar_tbl", Arrays.asList(amountColumn, startTimeColumn), Collections.emptyList(), Collections.emptyList()));
        FirebirdNumericColumnScaleRegistry.refreshTable("foo_db", "bar_tbl", Collections.singletonMap("amount", 2));
        when(packet.getSQL()).thenReturn("INSERT INTO foo_tbl (id) SELECT 1 FROM bar_tbl WHERE amount BETWEEN ? AND ? AND start_time = ?");
        when(packet.nextItem()).thenReturn(true, true, true, true, true, true, false);
        when(packet.getCurrentItem()).thenReturn(FirebirdSQLInfoPacketType.STMT_TYPE, FirebirdSQLInfoPacketType.BIND, FirebirdSQLInfoPacketType.TYPE, FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.DESCRIBE_END, FirebirdSQLInfoPacketType.DESCRIBE_END);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeBind().size(), is(3));
        for (FirebirdReturnColumnPacket each : actualReturnPacket.getDescribeBind()) {
            FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
            each.write(payload);
            verify(payload).writeInt4LE(FirebirdBinaryColumnType.VARYING.getValue() + 1);
            verify(payload).writeInt4LE(32765);
        }
        FirebirdServerPreparedStatement actualPreparedStatement = connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(1);
        assertThat(actualPreparedStatement.getExactNumericParameterIndexes(), is(new HashSet<>(Arrays.asList(0, 1))));
        Map<Integer, Integer> expectedScales = new HashMap<>(2, 1F);
        expectedScales.put(0, 2);
        expectedScales.put(1, 2);
        assertThat(actualPreparedStatement.getExactNumericParameterScales(), is(expectedScales));
    }
    
    @Test
    void assertDescribeExactNumericAndTimeWithTimeZoneCastParametersAsVarchar() throws Exception {
        when(packet.getSQL()).thenReturn("SELECT CAST(? AS DECIMAL(10,2)), CAST(? AS NUMERIC(38,4)), CAST(? AS TIME WITH TIME ZONE) FROM foo_tbl");
        when(packet.nextItem()).thenReturn(true, true, true, true, true, true, false);
        when(packet.getCurrentItem()).thenReturn(FirebirdSQLInfoPacketType.STMT_TYPE, FirebirdSQLInfoPacketType.BIND, FirebirdSQLInfoPacketType.TYPE, FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.DESCRIBE_END, FirebirdSQLInfoPacketType.DESCRIBE_END);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeBind().size(), is(3));
        for (FirebirdReturnColumnPacket each : actualReturnPacket.getDescribeBind()) {
            FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
            each.write(payload);
            verify(payload).writeInt4LE(FirebirdBinaryColumnType.VARYING.getValue() + 1);
            verify(payload).writeInt4LE(32765);
        }
    }
    
    @Test
    void assertDescribeFloatCastParametersByPrecision() throws Exception {
        when(packet.getSQL()).thenReturn("SELECT CAST(? AS FLOAT(24)), CAST(? AS FLOAT(53)) FROM foo_tbl");
        when(packet.nextItem()).thenReturn(true, true, true, true, true, true, false);
        when(packet.getCurrentItem()).thenReturn(FirebirdSQLInfoPacketType.STMT_TYPE, FirebirdSQLInfoPacketType.BIND, FirebirdSQLInfoPacketType.TYPE, FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.LENGTH, FirebirdSQLInfoPacketType.DESCRIBE_END, FirebirdSQLInfoPacketType.DESCRIBE_END);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeBind().size(), is(2));
        FirebirdPacketPayload floatPayload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeBind().get(0).write(floatPayload);
        verify(floatPayload).writeInt4LE(FirebirdBinaryColumnType.FLOAT.getValue() + 1);
        verify(floatPayload).writeInt4LE(FirebirdBinaryColumnType.FLOAT.getLength());
        FirebirdPacketPayload doublePayload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeBind().get(1).write(doublePayload);
        verify(doublePayload).writeInt4LE(FirebirdBinaryColumnType.DOUBLE.getValue() + 1);
        verify(doublePayload).writeInt4LE(FirebirdBinaryColumnType.DOUBLE.getLength());
    }
    
    @Test
    void assertDescribeInsertSelectParametersOfUnionWithThreeBranches() throws Exception {
        String sql = "INSERT INTO foo_tbl (id) SELECT id FROM foo_tbl WHERE id = ? UNION ALL SELECT id FROM foo_tbl WHERE content = ? UNION ALL SELECT id FROM foo_tbl WHERE id = ?";
        FirebirdPrepareStatementReturnPacket actual = describeBind(sql);
        assertThat(actual.getDescribeBind().size(), is(3));
        assertParameterType(actual.getDescribeBind().get(0), FirebirdBinaryColumnType.LONG);
        assertParameterType(actual.getDescribeBind().get(1), FirebirdBinaryColumnType.BLOB);
        assertParameterType(actual.getDescribeBind().get(2), FirebirdBinaryColumnType.LONG);
    }
    
    @Test
    void assertDescribeInsertSelectReturningShorthand() throws Exception {
        ShardingSphereColumn column = new ShardingSphereColumn("bar_id", Types.INTEGER, false, false, true, true, false, true);
        ProxyContext.getInstance().getContextManager().getDatabase("foo_db").getSchema("foo_db")
                .putTable(new ShardingSphereTable("bar_tbl", Collections.singleton(column), Collections.emptyList(), Collections.emptyList()));
        when(packet.getSQL()).thenReturn("INSERT INTO foo_tbl (id) SELECT bar_id FROM bar_tbl RETURNING *");
        mockDescribeRequest(FirebirdSQLInfoPacketType.SELECT);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getType(), is(FirebirdSQLInfoReturnValue.SELECT));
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
