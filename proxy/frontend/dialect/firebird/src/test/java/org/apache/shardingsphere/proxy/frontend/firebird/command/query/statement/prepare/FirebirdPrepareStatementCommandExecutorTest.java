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

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.apache.shardingsphere.database.connector.core.metadata.database.datatype.DataTypeRegistry;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.connector.firebird.metadata.data.FirebirdBlobInfoRegistry;
import org.apache.shardingsphere.database.connector.firebird.metadata.data.FirebirdNonFixedLengthColumnSizeRegistry;
import org.apache.shardingsphere.database.connector.firebird.metadata.data.FirebirdNonFixedLengthColumnSizeRegistry.NumericColumn;
import org.apache.shardingsphere.database.exception.core.exception.syntax.database.NoDatabaseSelectedException;
import org.apache.shardingsphere.database.exception.core.exception.syntax.database.UnknownDatabaseException;
import org.apache.shardingsphere.database.protocol.firebird.constant.FirebirdConstant;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.FirebirdBinaryColumnType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdBatchColumnDescriptor;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdBatchExecuteCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdBatchRegistry;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdBatchStatement;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdParseBatchBlr;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.info.type.sql.FirebirdSQLInfoPacketType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.info.type.sql.FirebirdSQLInfoReturnValue;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.prepare.FirebirdPrepareStatementPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.prepare.FirebirdPrepareStatementReturnPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.prepare.FirebirdReturnColumnPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.generic.FirebirdGenericResponsePacket;
import org.apache.shardingsphere.database.protocol.firebird.payload.FirebirdPacketPayload;
import org.apache.shardingsphere.database.protocol.packet.DatabasePacket;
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
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.batch.FirebirdBatchCompletion;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.batch.FirebirdBatchExecuteCommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.batch.FirebirdBatchedStatementsExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob.FirebirdBlobParameterConverter;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.statement.FirebirdStatementResourceCleaner;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.statement.fetch.FirebirdFetchStatementCache;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.transaction.FirebirdTransactionIdGenerator;
import org.apache.shardingsphere.sql.parser.engine.api.CacheOption;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.ddl.database.DropDatabaseStatement;
import org.apache.shardingsphere.test.infra.framework.extension.mock.AutoMockExtension;
import org.apache.shardingsphere.test.infra.framework.extension.mock.StaticMockSettings;
import org.firebirdsql.gds.BlrConstants;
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
import org.mockito.MockedConstruction;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Statement preparation with batch constructor argument checks unavailable in AutoMockExtension.
 */
@ExtendWith(AutoMockExtension.class)
@StaticMockSettings({ProxyContext.class, DataTypeRegistry.class})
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
    
    @AfterEach
    void tearDown() {
        FirebirdFetchStatementCache.getInstance().unregisterConnection(CONNECTION_ID);
        FirebirdBlobInfoRegistry.refreshTable("foo_db", "foo_tbl", Collections.emptyMap());
        FirebirdBlobInfoRegistry.refreshTable("foo_db", "foo_tbl_0", Collections.emptyMap());
        FirebirdNonFixedLengthColumnSizeRegistry.refreshTable("foo_db", "octets_tbl", Collections.emptyMap());
        FirebirdNonFixedLengthColumnSizeRegistry.refreshNumericColumns("foo_db", "foo_amounts", Collections.emptyMap());
    }
    
    private MetaDataContexts createMetaDataContexts() {
        SQLParserRule parserRule = new SQLParserRule(new SQLParserRuleConfiguration(new CacheOption(128, 1024L), new CacheOption(128, 1024L)));
        RuleMetaData globalRuleMetaData = new RuleMetaData(Collections.singleton(parserRule));
        ShardingSphereColumn column = new ShardingSphereColumn("id", Types.INTEGER, false, false, true, true, false, true);
        ShardingSphereColumn blobColumn = new ShardingSphereColumn("content", Types.BLOB, false, false, true, true, false, true);
        ShardingSphereTable table = new ShardingSphereTable("foo_tbl", Arrays.asList(column, blobColumn), Collections.emptyList(), Collections.emptyList());
        ShardingSphereColumn amount = new ShardingSphereColumn("amount", Types.NUMERIC, false, false, true, true, false, true);
        ShardingSphereTable amounts = new ShardingSphereTable("foo_amounts", Collections.singleton(amount), Collections.emptyList(), Collections.emptyList());
        ShardingSphereSchema schema = new ShardingSphereSchema("foo_db", databaseType, Arrays.asList(table, amounts), Collections.emptyList());
        ShardingSphereDatabase database = spy(new ShardingSphereDatabase(
                "foo_db", databaseType, new ResourceMetaData(Collections.emptyMap()), new RuleMetaData(Collections.emptyList()), Collections.singleton(schema),
                new ConfigurationProperties(new Properties())));
        doReturn(Optional.of(schema)).when(database).findDefaultSchema();
        doReturn(null).when(database).getSchema("FOO_DB");
        ShardingSphereMetaData metaData = new ShardingSphereMetaData(
                Collections.singleton(database), new ResourceMetaData(Collections.emptyMap()), globalRuleMetaData, new ConfigurationProperties(new Properties()));
        return new MetaDataContexts(metaData, new ShardingSphereStatistics());
    }
    
    @Test
    void assertExecute() throws Exception {
        FirebirdPrepareStatementReturnPacket actualReturnPacket = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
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
    
    private FirebirdPrepareStatementReturnPacket getReturnPacket(final Collection<DatabasePacket> response) {
        return (FirebirdPrepareStatementReturnPacket) ((FirebirdGenericResponsePacket) response.iterator().next()).getData();
    }
    
    @Test
    void assertExecuteDropDatabaseWithoutNameResolvesCurrentDatabase() throws Exception {
        when(packet.getSQL()).thenReturn("DROP DATABASE");
        when(connectionSession.getUsedDatabaseName()).thenReturn("foo_db");
        FirebirdPrepareStatementReturnPacket actualReturnPacket = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
        assertThat(actualReturnPacket.getType(), is(FirebirdSQLInfoReturnValue.DDL));
        FirebirdServerPreparedStatement preparedStatement = connectionSession.getServerPreparedStatementRegistry().getPreparedStatement(1);
        assertThat(((DropDatabaseStatement) preparedStatement.getSqlStatementContext().getSqlStatement()).getDatabaseName(), is("foo_db"));
    }
    
    @Test
    void assertDescribeParametersOfUnionWithTwoBranches() throws Exception {
        mockDescribeBind("SELECT id FROM foo_tbl WHERE content = ? UNION ALL SELECT id FROM foo_tbl WHERE id = ?");
        FirebirdPrepareStatementReturnPacket actual = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
        assertThat(actual.getDescribeBind().size(), is(2));
        assertParameterType(actual.getDescribeBind().get(0), FirebirdBinaryColumnType.BLOB);
        assertParameterType(actual.getDescribeBind().get(1), FirebirdBinaryColumnType.LONG);
    }
    
    private void mockDescribeBind(final String sql) {
        when(packet.getSQL()).thenReturn(sql);
        when(packet.nextItem()).thenReturn(true, true, true, true, true, false);
        when(packet.getCurrentItem()).thenReturn(
                FirebirdSQLInfoPacketType.STMT_TYPE,
                FirebirdSQLInfoPacketType.BIND,
                FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.DESCRIBE_END,
                FirebirdSQLInfoPacketType.DESCRIBE_END);
    }
    
    private void assertParameterType(final FirebirdReturnColumnPacket actual, final FirebirdBinaryColumnType expected) {
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actual.write(payload);
        verify(payload).writeInt4LE(expected.getValue() + 1);
    }
    
    @Test
    void assertDescribeParametersOfUnionWithThreeBranches() throws Exception {
        String sql = "SELECT id FROM foo_tbl WHERE id = ? UNION ALL SELECT id FROM foo_tbl WHERE content = ? UNION ALL SELECT id FROM foo_tbl WHERE id = ?";
        mockDescribeBind(sql);
        FirebirdPrepareStatementReturnPacket actual = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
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
        FirebirdPrepareStatementReturnPacket actualReturnPacket = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(1));
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        FirebirdReturnColumnPacket actualColumnPacket = actualReturnPacket.getDescribeSelect().get(0);
        actualColumnPacket.write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.INT64.getValue() + 1);
    }
    
    @Test
    void assertDescribeBlobColumnRegisteredInBlobInfoRegistryReturnsBlobTypeAndSubtype() throws Exception {
        FirebirdBlobInfoRegistry.refreshTable("foo_db", "foo_tbl", Collections.singletonMap("id", 7));
        mockSingleColumn("SELECT id FROM foo_tbl");
        FirebirdReturnColumnPacket actualColumnPacket = getSingleColumn(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actualColumnPacket.write(payload);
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
        mockSingleColumn("SELECT id FROM foo_tbl");
        FirebirdReturnColumnPacket actualColumnPacket = getSingleColumn(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actualColumnPacket.write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.BLOB.getValue() + 1);
        verify(payload).writeInt4LE(7);
    }
    
    @Test
    void assertDescribeBlobTypeColumnWithoutRegistryEntryReturnsBlobTypeAndDefaultSubtype() throws Exception {
        mockSingleColumn("SELECT content FROM foo_tbl");
        FirebirdReturnColumnPacket actualColumnPacket = getSingleColumn(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actualColumnPacket.write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.BLOB.getValue() + 1);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.BLOB.getSubtype());
    }
    
    @Test
    void assertDescribeDerivedTableSelect() throws Exception {
        when(packet.getSQL()).thenReturn("SELECT * FROM (SELECT id FROM foo_tbl) derived_tbl");
        mockDescribeRequest(FirebirdSQLInfoPacketType.SELECT);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
        assertThat(actualReturnPacket.getType(), is(FirebirdSQLInfoReturnValue.SELECT));
        assertThat(actualReturnPacket.getDescribeSelect().size(), is(1));
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        FirebirdReturnColumnPacket actualColumnPacket = actualReturnPacket.getDescribeSelect().get(0);
        actualColumnPacket.write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
    }
    
    private void mockSingleColumn(final String sql) {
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
    }
    
    private FirebirdReturnColumnPacket getSingleColumn(final Collection<DatabasePacket> response) {
        FirebirdPrepareStatementReturnPacket actualReturnPacket = getReturnPacket(response);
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
        FirebirdPrepareStatementReturnPacket actualReturnPacket = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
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
    void assertDescribeBind() throws Exception {
        when(packet.getSQL()).thenReturn("INSERT INTO foo_tbl (id, content) VALUES (?, ?)");
        when(packet.nextItem()).thenReturn(true, true, true, true, true, false);
        when(packet.getCurrentItem()).thenReturn(
                FirebirdSQLInfoPacketType.STMT_TYPE,
                FirebirdSQLInfoPacketType.BIND,
                FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.TYPE,
                FirebirdSQLInfoPacketType.DESCRIBE_END,
                FirebirdSQLInfoPacketType.DESCRIBE_END);
        Collection<DatabasePacket> actual = new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute();
        FirebirdPrepareStatementReturnPacket actualReturnPacket = (FirebirdPrepareStatementReturnPacket) ((FirebirdGenericResponsePacket) actual.iterator().next()).getData();
        List<FirebirdReturnColumnPacket> actualParameterColumns = connectionSession.getServerPreparedStatementRegistry().<FirebirdServerPreparedStatement>getPreparedStatement(1).getParameterColumns();
        assertThat(actualParameterColumns, is(actualReturnPacket.getDescribeBind()));
        assertThat(actualParameterColumns.get(0).getColumnType(), is(FirebirdBinaryColumnType.LONG));
        assertThat(actualParameterColumns.get(1).getColumnType(), is(FirebirdBinaryColumnType.BLOB));
    }
    
    @Test
    void assertExecuteWithParametersWithoutDescribeBind() throws Exception {
        when(packet.getSQL()).thenReturn("INSERT INTO foo_tbl (id, content) VALUES (?, ?)");
        FirebirdPrepareStatementReturnPacket actualReturnPacket = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
        List<FirebirdReturnColumnPacket> actual = connectionSession.getServerPreparedStatementRegistry().<FirebirdServerPreparedStatement>getPreparedStatement(1).getParameterColumns();
        assertTrue(actualReturnPacket.getDescribeBind().isEmpty());
        assertThat(actual.size(), is(2));
        assertThat(actual.get(0).getColumnType(), is(FirebirdBinaryColumnType.LONG));
        assertThat(actual.get(1).getColumnType(), is(FirebirdBinaryColumnType.BLOB));
    }
    
    @Test
    void assertExecuteWithParametersWithoutInfo() throws Exception {
        when(packet.getSQL()).thenReturn("INSERT INTO foo_tbl (id) VALUES (?)");
        when(packet.nextItem()).thenReturn(false);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
        List<FirebirdReturnColumnPacket> actual = connectionSession.getServerPreparedStatementRegistry().<FirebirdServerPreparedStatement>getPreparedStatement(1).getParameterColumns();
        assertTrue(actualReturnPacket.getDescribeBind().isEmpty());
        assertThat(actual.size(), is(1));
        assertThat(actual.get(0).getColumnType(), is(FirebirdBinaryColumnType.LONG));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("expressionParameterInfoArguments")
    void assertPrepareExpressionParametersForBatch(final String name, final String sql, final boolean describeBind, final boolean noInfo, final int blobColumnIndex) throws Exception {
        mockBatchRequest(sql, describeBind, noInfo);
        new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute();
        assertBatchParameters(blobColumnIndex);
    }
    
    @Test
    void assertPrepareNumericColumnForBatch() throws SQLException {
        FirebirdNonFixedLengthColumnSizeRegistry.refreshNumericColumns("foo_db", "foo_amounts", Collections.singletonMap("amount", new NumericColumn(4, 2)));
        when(packet.getSQL()).thenReturn("INSERT INTO foo_amounts (amount) VALUES (?)");
        new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute();
        FirebirdReturnColumnPacket actual = connectionSession.getServerPreparedStatementRegistry().<FirebirdServerPreparedStatement>getPreparedStatement(1).getParameterColumns().get(0);
        assertThat(actual.getStorageType(), is(FirebirdBinaryColumnType.SHORT));
        assertThat(actual.getScale(), is(2));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("blobCastArguments")
    void assertPrepareBlobCastParameterForBatch(final String target, final int expectedSubType) throws SQLException {
        when(packet.getSQL()).thenReturn("INSERT INTO foo_tbl (content) VALUES (CAST(? AS " + target + "))");
        when(packet.nextItem()).thenReturn(false);
        new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute();
        List<FirebirdReturnColumnPacket> actual = connectionSession.getServerPreparedStatementRegistry().<FirebirdServerPreparedStatement>getPreparedStatement(1).getParameterColumns();
        assertThat(actual.size(), is(1));
        assertThat(actual.get(0).getColumnType(), is(FirebirdBinaryColumnType.BLOB));
        assertThat(actual.get(0).findBlobSubType(), is(Optional.of(expectedSubType)));
    }
    
    private static Stream<Arguments> blobCastArguments() {
        return Stream.of(
                Arguments.of("BLOB", 0),
                Arguments.of("BLOB SUB_TYPE TEXT", 1),
                Arguments.of("BLOB SUB_TYPE /* comment, ok */ TEXT", 1),
                Arguments.of("BLOB SUB_TYPE /* text */ TEXT", 1),
                Arguments.of("BLOB SUB_TYPE - /* sign */ 2", -2),
                Arguments.of("BLOB (80, /* text */ 1)", 1),
                Arguments.of("BLOB (80, /* signed */ -2)", -2),
                Arguments.of("BLOB SEGMENT /* , TEXT */ SIZE 80", 0),
                Arguments.of("BLOB SUB_TYPE -2", -2),
                Arguments.of("BLOB SUB_TYPE - 2", -2),
                Arguments.of("BLOB (80, 1)", 1),
                Arguments.of("BLOB (80, - 2)", -2),
                Arguments.of("BLOB CHARACTER SET UTF8", 1),
                Arguments.of("BLOB CHARACTER  SET UTF8", 1));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("binaryCastArguments")
    void assertPrepareBinaryCastForBatch(final String target, final FirebirdBinaryColumnType expectedType) throws SQLException {
        when(packet.getSQL()).thenReturn("INSERT INTO foo_tbl (content) VALUES (CAST(? AS " + target + "))");
        new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute();
        FirebirdReturnColumnPacket actual = connectionSession.getServerPreparedStatementRegistry().<FirebirdServerPreparedStatement>getPreparedStatement(1).getParameterColumns().get(0);
        assertThat(actual.getColumnType(), is(expectedType));
        FirebirdBatchColumnDescriptor field = new FirebirdBatchColumnDescriptor(FirebirdBinaryColumnType.BLOB, Long.BYTES, 0, 0);
        byte[] expected = {65, 0, 10, 66};
        assertThat((byte[]) new FirebirdBlobParameterConverter(4).convert(expected.clone(), field, actual), is(expected));
    }
    
    private static Stream<Arguments> binaryCastArguments() {
        return Stream.of(
                Arguments.of("BLOB SUB_TYPE 0", FirebirdBinaryColumnType.BLOB),
                Arguments.of("BLOB SUB_TYPE BINARY SEGMENT SIZE 80", FirebirdBinaryColumnType.BLOB),
                Arguments.of("VARCHAR(8) CHARACTER SET OCTETS", FirebirdBinaryColumnType.VARYING),
                Arguments.of("CHAR(4) CHARACTER SET OCTETS", FirebirdBinaryColumnType.TEXT),
                Arguments.of("VARCHAR(8) CHARACTER SET \"OCTETS\"", FirebirdBinaryColumnType.VARYING),
                Arguments.of("CHAR(4) CHARACTER SET \"OCTETS\"", FirebirdBinaryColumnType.TEXT),
                Arguments.of("VARBINARY(8)", FirebirdBinaryColumnType.VARYING));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("nationalCharacterCastArguments")
    void assertPrepareNationalCharacterCast(final String target, final int expectedLength) throws SQLException {
        when(packet.getSQL()).thenReturn("INSERT INTO foo_tbl (content) VALUES (CAST(? AS " + target + "))");
        new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute();
        FirebirdReturnColumnPacket actual = connectionSession.getServerPreparedStatementRegistry().<FirebirdServerPreparedStatement>getPreparedStatement(1).getParameterColumns().get(0);
        assertThat(actual.getColumnType(), is(FirebirdBinaryColumnType.VARYING));
        assertThat(actual.findColumnLength(), is(Optional.of(expectedLength)));
    }
    
    private static Stream<Arguments> nationalCharacterCastArguments() {
        return Stream.of(
                Arguments.of("NCHAR", 1),
                Arguments.of("NCHAR(1)", 1),
                Arguments.of("NATIONAL CHAR(2)", 2),
                Arguments.of("NATIONAL CHARACTER(3)", 3),
                Arguments.of("NATIONAL CHAR VARYING(4)", 4),
                Arguments.of("NATIONAL CHARACTER VARYING(5)", 5));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("scalarCastArguments")
    void assertPrepareScalarCastForBatch(final String target, final String type, final int jdbcType, final FirebirdBinaryColumnType expectedType, final int expectedScale) throws SQLException {
        when(DataTypeRegistry.getDataType("Firebird", type)).thenReturn(Optional.of(jdbcType));
        when(packet.getSQL()).thenReturn("INSERT INTO foo_tbl (content) VALUES (CAST(? AS " + target + "))");
        new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute();
        FirebirdReturnColumnPacket actual = connectionSession.getServerPreparedStatementRegistry().<FirebirdServerPreparedStatement>getPreparedStatement(1).getParameterColumns().get(0);
        assertThat(actual.getStorageType(), is(expectedType));
        assertThat(actual.getScale(), is(expectedScale));
    }
    
    private static Stream<Arguments> scalarCastArguments() {
        return Stream.of(
                Arguments.of("DATE", "DATE", Types.DATE, FirebirdBinaryColumnType.DATE, 0),
                Arguments.of("TIMESTAMP", "TIMESTAMP", Types.TIMESTAMP, FirebirdBinaryColumnType.TIMESTAMP, 0),
                Arguments.of("DOUBLE PRECISION", "DOUBLE PRECISION", Types.DOUBLE, FirebirdBinaryColumnType.DOUBLE, 0),
                Arguments.of("NUMERIC(4,2)", "NUMERIC", Types.NUMERIC, FirebirdBinaryColumnType.SHORT, 2),
                Arguments.of("NUMERIC(10,2)", "NUMERIC", Types.NUMERIC, FirebirdBinaryColumnType.INT64, 2),
                Arguments.of("DECIMAL", "DECIMAL", Types.DECIMAL, FirebirdBinaryColumnType.LONG, 0),
                Arguments.of("INT128", "INT128", Types.NUMERIC, FirebirdBinaryColumnType.INT128, 0));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("floatCastArguments")
    void assertPrepareFloatCastForBatch(final String target, final Number expected) throws SQLException {
        when(packet.getSQL()).thenReturn("INSERT INTO foo_tbl (id) VALUES (CAST(? AS " + target + "))");
        new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute();
        FirebirdReturnColumnPacket parameter = connectionSession.getServerPreparedStatementRegistry().<FirebirdServerPreparedStatement>getPreparedStatement(1).getParameterColumns().get(0);
        FirebirdBatchColumnDescriptor field = new FirebirdBatchColumnDescriptor(FirebirdBinaryColumnType.BLOB, Long.BYTES, 0, 0);
        Object actual = new FirebirdBlobParameterConverter(4).convert("16777217".getBytes(StandardCharsets.US_ASCII), field, parameter);
        assertThat(actual, is(expected));
    }
    
    private static Stream<Arguments> floatCastArguments() {
        return Stream.of(Arguments.of("FLOAT", 16777216F), Arguments.of("FLOAT(24)", 16777216F), Arguments.of("FLOAT(25)", 16777217D), Arguments.of("FLOAT(53)", 16777217D));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("numericPredicateArguments")
    void assertPrepareNumericCastInPredicate(final String predicate) throws Exception {
        when(DataTypeRegistry.getDataType("Firebird", "NUMERIC")).thenReturn(Optional.of(Types.NUMERIC));
        mockDescribeBind("UPDATE foo_tbl SET content = ? WHERE " + predicate);
        FirebirdPrepareStatementReturnPacket actual = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
        assertThat(actual.getDescribeBind().get(0).getColumnType(), is(FirebirdBinaryColumnType.BLOB));
        assertThat(actual.getDescribeBind().get(1).getStorageType(), is(FirebirdBinaryColumnType.SHORT));
        assertThat(actual.getDescribeBind().get(1).getScale(), is(2));
    }
    
    private static Stream<String> numericPredicateArguments() {
        return Stream.of(
                "id IN (1, CAST(? AS NUMERIC(4,2)))",
                "id NOT IN (CAST(? AS NUMERIC(4,2)))",
                "id BETWEEN CAST(? AS NUMERIC(4,2)) AND 3",
                "id BETWEEN 1 AND CAST(? AS NUMERIC(4,2))",
                "NOT (CAST(? AS NUMERIC(4,2)) BETWEEN 1 AND 3)");
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("octetsExpressionArguments")
    void assertPrepareOctetsCastInExpression(final String sql, final int index) throws SQLException {
        when(packet.getSQL()).thenReturn(sql);
        when(packet.nextItem()).thenReturn(false);
        new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute();
        FirebirdReturnColumnPacket actual = connectionSession.getServerPreparedStatementRegistry().<FirebirdServerPreparedStatement>getPreparedStatement(1).getParameterColumns().get(index);
        assertTrue(actual.isOctetsColumn());
        assertThat(actual.findColumnLength(), is(Optional.of(8)));
        FirebirdBatchColumnDescriptor field = new FirebirdBatchColumnDescriptor(FirebirdBinaryColumnType.BLOB, Long.BYTES, 0, 0);
        byte[] expected = {65, 0, 10, 66};
        assertThat((byte[]) new FirebirdBlobParameterConverter(4).convert(expected.clone(), field, actual), is(expected));
    }
    
    private static Stream<Arguments> octetsExpressionArguments() {
        return Stream.of(
                Arguments.of("UPDATE foo_tbl SET content = ? WHERE CAST(? AS VARCHAR(8) CHARACTER SET OCTETS) IN ('xx', 'yy')", 1),
                Arguments.of("UPDATE foo_tbl SET content = (SELECT CAST(? AS VARCHAR(8) CHARACTER SET OCTETS) FROM foo_tbl WHERE id = 1)", 0),
                Arguments.of("INSERT INTO foo_tbl (content) VALUES ((SELECT CAST(? AS VARCHAR(8) CHARACTER SET OCTETS) FROM foo_tbl WHERE id = 1))", 0),
                Arguments.of("UPDATE foo_tbl SET content = (SELECT content FROM foo_tbl UNION ALL SELECT CAST(? AS VARCHAR(8) CHARACTER SET OCTETS) FROM foo_tbl)", 0),
                Arguments.of("UPDATE foo_tbl SET content = ? WHERE EXISTS (SELECT id FROM foo_tbl WHERE content = CAST(? AS VARCHAR(8) CHARACTER SET OCTETS))", 1),
                Arguments.of("UPDATE foo_tbl SET content = (SELECT MAX(CAST(? AS VARCHAR(8) CHARACTER SET OCTETS)) FROM foo_tbl)", 0),
                Arguments.of("UPDATE foo_tbl SET content = (SELECT MIN(CAST(? AS VARCHAR(8) CHARACTER SET OCTETS)) FROM foo_tbl a CROSS JOIN foo_tbl b ORDER BY 1)", 0),
                Arguments.of("UPDATE foo_tbl SET content = (SELECT d.x FROM (SELECT CAST(? AS VARCHAR(8) CHARACTER SET OCTETS) AS x FROM foo_tbl WHERE id = 1) d)", 0),
                Arguments.of("UPDATE foo_tbl SET content = (SELECT a.content FROM foo_tbl a JOIN foo_tbl b ON a.id=b.id AND b.content = CAST(? AS VARCHAR(8) CHARACTER SET OCTETS) WHERE a.id=1)", 0),
                Arguments.of("UPDATE foo_tbl SET content = ? WHERE EXISTS (SELECT id FROM foo_tbl GROUP BY id HAVING CAST(? AS VARCHAR(8) CHARACTER SET OCTETS) = 'xx')", 1),
                Arguments.of("UPDATE foo_tbl SET content = (SELECT MAX(content) FROM foo_tbl GROUP BY CAST(? AS VARCHAR(8) CHARACTER SET OCTETS))", 0),
                Arguments.of("UPDATE foo_tbl SET content = (SELECT content FROM foo_tbl WHERE id = 1 ORDER BY CAST(? AS VARCHAR(8) CHARACTER SET OCTETS))", 0),
                Arguments.of("UPDATE foo_tbl SET content = (WITH p AS (SELECT CAST(? AS VARCHAR(8) CHARACTER SET OCTETS) AS x FROM foo_tbl WHERE id = 1) SELECT x FROM p)", 0),
                Arguments.of("UPDATE foo_tbl SET content = (SELECT (SELECT CAST(? AS VARCHAR(8) CHARACTER SET OCTETS) FROM foo_tbl WHERE id = 1) FROM foo_tbl WHERE id = 2)", 0));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("castParameterInfoArguments")
    void assertPrepareCastParametersForBatch(final String name, final String sql, final boolean describeBind, final boolean noInfo, final int blobColumnIndex) throws Exception {
        when(DataTypeRegistry.getDataType("Firebird", "INTEGER")).thenReturn(Optional.of(Types.INTEGER));
        mockBatchRequest(sql, describeBind, noInfo);
        new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute();
        assertBatchParameters(blobColumnIndex);
    }
    
    private static Stream<Arguments> castParameterInfoArguments() {
        return Stream.of(
                Arguments.of("update_describe_bind", "UPDATE foo_tbl SET id = CAST(? AS INTEGER), content = ?", true, false, 1),
                Arguments.of("insert_no_info", "INSERT INTO foo_tbl(id, content) VALUES (CAST(? AS INTEGER), ?)", false, true, 1),
                Arguments.of("binary_blob", "INSERT INTO foo_tbl(id, content) VALUES (CAST(? AS INTEGER), CAST(? AS BLOB SUB_TYPE 0))", true, false, 1),
                Arguments.of("where_alias_no_info", "UPDATE foo_tbl SET content = ? WHERE id = CAST(? AS INT)", false, true, 0),
                Arguments.of("nested_statement_type_only", "UPDATE foo_tbl SET id = CAST(CAST(? AS INTEGER) AS INTEGER), content = ?", false, false, 1));
    }
    
    private void mockBatchRequest(final String sql, final boolean describeBind, final boolean noInfo) {
        if (describeBind) {
            mockDescribeBind(sql);
        } else {
            when(packet.getSQL()).thenReturn(sql);
            if (noInfo) {
                when(packet.nextItem()).thenReturn(false);
            }
        }
    }
    
    @SuppressWarnings("unchecked")
    private void assertBatchParameters(final int blobColumnIndex) throws Exception {
        List<FirebirdReturnColumnPacket> actualColumns = connectionSession.getServerPreparedStatementRegistry().<FirebirdServerPreparedStatement>getPreparedStatement(1).getParameterColumns();
        assertThat(actualColumns.size(), is(2));
        int integerColumnIndex = 1 - blobColumnIndex;
        assertThat(actualColumns.get(integerColumnIndex).getColumnType(), is(FirebirdBinaryColumnType.LONG));
        assertThat(actualColumns.get(blobColumnIndex).getColumnType(), is(FirebirdBinaryColumnType.BLOB));
        FirebirdBatchRegistry.getInstance().registerConnection(CONNECTION_ID);
        FirebirdTransactionIdGenerator.getInstance().registerConnection(CONNECTION_ID);
        when(connectionSession.getAttributeMap().attr(FirebirdConstant.CONNECTION_CHARSET_ID).get()).thenReturn(4);
        ByteBuf blr = Unpooled.buffer().writeByte(BlrConstants.blr_version5).writeByte(BlrConstants.blr_begin).writeByte(BlrConstants.blr_message).writeByte(0).writeShortLE(4);
        for (int i = 0; i < 2; i++) {
            blr.writeByte(BlrConstants.blr_blob2).writeShortLE(1).writeShortLE(4).writeByte(BlrConstants.blr_short).writeByte(0);
        }
        blr.writeByte(BlrConstants.blr_end).writeByte(BlrConstants.blr_eoc);
        FirebirdBatchStatement batch = new FirebirdBatchStatement(1, FirebirdParseBatchBlr.parse(blr, blr.readableBytes()).getFields(), 1024L, false, false, true);
        blr.release();
        batch.getStreamBlobContents().put(1L, "2.5".getBytes(StandardCharsets.UTF_8));
        batch.getStreamBlobContents().put(2L, "abc".getBytes(StandardCharsets.UTF_8));
        batch.addParameterValues(0 == blobColumnIndex ? Arrays.asList(2L, 1L) : Arrays.asList(1L, 2L));
        FirebirdBatchRegistry.getInstance().registerBatchStatement(CONNECTION_ID, 1, batch);
        FirebirdBatchExecuteCommandPacket executePacket = mock(FirebirdBatchExecuteCommandPacket.class);
        when(executePacket.getStatementHandle()).thenReturn(1);
        int transactionId = FirebirdTransactionIdGenerator.getInstance().nextTransactionId(CONNECTION_ID);
        when(executePacket.getTransactionHandle()).thenReturn(transactionId);
        List<List<Object>> actualParams = new ArrayList<>(1);
        try (MockedConstruction<FirebirdBatchedStatementsExecutor> ignored = mockConstruction(FirebirdBatchedStatementsExecutor.class, (mock, context) -> {
            actualParams.addAll((List<List<Object>>) context.arguments().get(2));
            when(mock.executeBatch()).thenReturn(new FirebirdBatchCompletion(1, new int[]{1}));
        })) {
            new FirebirdBatchExecuteCommandExecutor(executePacket, connectionSession).execute();
            assertThat(actualParams.size(), is(1));
            assertThat(actualParams.get(0).get(integerColumnIndex), is(3));
            assertThat((byte[]) actualParams.get(0).get(blobColumnIndex), is("abc".getBytes(StandardCharsets.UTF_8)));
        } finally {
            FirebirdBatchRegistry.getInstance().unregisterConnection(CONNECTION_ID);
            FirebirdTransactionIdGenerator.getInstance().unregisterConnection(CONNECTION_ID);
        }
    }
    
    private static Stream<Arguments> expressionParameterInfoArguments() {
        return Stream.of(
                Arguments.of("describe_bind_coalesce", "UPDATE foo_tbl SET id = COALESCE(?, id), content = ?", true, false, 1),
                Arguments.of("statement_type_only_coalesce", "UPDATE foo_tbl SET id = COALESCE(?, id), content = ?", false, false, 1),
                Arguments.of("no_info_coalesce", "UPDATE foo_tbl SET id = COALESCE(?, id), content = ?", false, true, 1),
                Arguments.of("describe_bind_reversed_predicate", "UPDATE foo_tbl SET content = ? WHERE ? = id", true, false, 0),
                Arguments.of("statement_type_only_reversed_predicate", "UPDATE foo_tbl SET content = ? WHERE ? = id", false, false, 0),
                Arguments.of("no_info_reversed_predicate", "UPDATE foo_tbl SET content = ? WHERE ? = id", false, true, 0));
    }
    
    @Test
    void assertDescribeBindKeepsFallbackParameterPosition() throws Exception {
        mockDescribeBind("SELECT COALESCE(?, 'x') FROM foo_tbl WHERE content = ?");
        FirebirdPrepareStatementReturnPacket actual = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
        assertThat(actual.getDescribeBind().size(), is(2));
        assertParameterType(actual.getDescribeBind().get(0), FirebirdBinaryColumnType.VARYING);
        assertParameterType(actual.getDescribeBind().get(1), FirebirdBinaryColumnType.BLOB);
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
        FirebirdPrepareStatementReturnPacket actualReturnPacket = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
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
        FirebirdPrepareStatementReturnPacket actualReturnPacket = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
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
        FirebirdPrepareStatementReturnPacket actualReturnPacket = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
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
        FirebirdPrepareStatementReturnPacket actual = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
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
        FirebirdPrepareStatementReturnPacket actualReturnPacket = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
        assertThat(actualReturnPacket.getDescribeBind().size(), is(1));
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actualReturnPacket.getDescribeBind().get(0).write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.SHORT.getValue() + 1);
    }
    
    @Test
    void assertDescribeInsertParameter() throws Exception {
        when(packet.getSQL()).thenReturn("INSERT INTO foo_tbl (id) VALUES (?)");
        mockDescribeRequest(FirebirdSQLInfoPacketType.BIND);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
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
        FirebirdPrepareStatementReturnPacket actualReturnPacket = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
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
        FirebirdPrepareStatementReturnPacket actualReturnPacket = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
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
        FirebirdPrepareStatementReturnPacket actualReturnPacket = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
        assertThat(actualReturnPacket.getDescribeBind().size(), is(2));
        assertOctetsColumn(actualReturnPacket.getDescribeBind().get(0), FirebirdBinaryColumnType.TEXT, 4);
        assertOctetsColumn(actualReturnPacket.getDescribeBind().get(1), FirebirdBinaryColumnType.VARYING, 10);
    }
    
    @Test
    void assertDescribeReturningShorthand() throws Exception {
        when(packet.getSQL()).thenReturn("INSERT INTO foo_tbl (id) VALUES (1) RETURNING *");
        mockDescribeRequest(FirebirdSQLInfoPacketType.SELECT);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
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
        FirebirdPrepareStatementReturnPacket actualReturnPacket = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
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
        FirebirdPrepareStatementReturnPacket actualReturnPacket = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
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
        FirebirdPrepareStatementReturnPacket actualReturnPacket = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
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
        FirebirdPrepareStatementReturnPacket actualReturnPacket = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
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
        FirebirdPrepareStatementReturnPacket actualReturnPacket = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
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
        FirebirdPrepareStatementReturnPacket actualReturnPacket = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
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
        FirebirdPrepareStatementReturnPacket actualReturnPacket = getReturnPacket(new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute());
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
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("insertExpressionArguments")
    void assertExecuteWithInsertExpression(final String sql, final FirebirdBinaryColumnType expectedType, final int expectedLength) throws SQLException {
        addExpressionTable();
        FirebirdPacketPayload response = new FirebirdPacketPayload(Unpooled.buffer(), StandardCharsets.UTF_8);
        try {
            DatabasePacket actual = new FirebirdPrepareStatementCommandExecutor(createBindRequest(sql), connectionSession).execute().iterator().next();
            actual.write(response);
            response.skipReserved(16);
            FirebirdPacketPayload payload = new FirebirdPacketPayload(response.readBuffer(), StandardCharsets.UTF_8);
            assertInfoItem(payload, FirebirdSQLInfoPacketType.STMT_TYPE, FirebirdSQLInfoReturnValue.INSERT.getCode());
            assertThat(payload.readInt1Unsigned(), is(FirebirdSQLInfoPacketType.SELECT.getCode()));
            assertInfoItem(payload, FirebirdSQLInfoPacketType.DESCRIBE_VARS, 0);
            assertThat(payload.readInt1Unsigned(), is(FirebirdSQLInfoPacketType.BIND.getCode()));
            assertInfoItem(payload, FirebirdSQLInfoPacketType.DESCRIBE_VARS, 1);
            assertInfoItem(payload, FirebirdSQLInfoPacketType.SQLDA_SEQ, 1);
            assertInfoItem(payload, FirebirdSQLInfoPacketType.TYPE, expectedType.getValue() + 1);
            assertInfoItem(payload, FirebirdSQLInfoPacketType.SUB_TYPE, 0);
            assertInfoItem(payload, FirebirdSQLInfoPacketType.SCALE, 0);
            assertInfoItem(payload, FirebirdSQLInfoPacketType.LENGTH, expectedLength);
            assertThat(payload.readInt1Unsigned(), is(FirebirdSQLInfoPacketType.DESCRIBE_END.getCode()));
            assertThat(payload.readInt1Unsigned(), is(ISCConstants.isc_info_end));
            assertThat(payload.getByteBuf().readableBytes(), is(0));
        } finally {
            response.getByteBuf().release();
        }
    }
    
    private void addExpressionTable() {
        ShardingSphereColumn id = new ShardingSphereColumn("id", Types.INTEGER, false, false, true, true, false, true);
        ShardingSphereColumn text = new ShardingSphereColumn("txt", Types.VARCHAR, false, false, true, true, false, true);
        ShardingSphereColumn active = new ShardingSphereColumn("active_flag", Types.BOOLEAN, false, false, true, true, false, true);
        ShardingSphereTable table = new ShardingSphereTable("foo_tbl", Arrays.asList(id, text, active), Collections.emptyList(), Collections.emptyList());
        ProxyContext.getInstance().getContextManager().getDatabase("foo_db").findDefaultSchema().get().putTable(table);
    }
    
    private FirebirdPrepareStatementPacket createBindRequest(final String sql) {
        FirebirdPacketPayload payload = new FirebirdPacketPayload(Unpooled.buffer(), StandardCharsets.UTF_8);
        try {
            payload.getByteBuf().writeZero(8).writeInt(1).writeInt(3);
            payload.writeString(sql);
            payload.writeBuffer(new byte[]{ISCConstants.isc_info_sql_stmt_type, ISCConstants.isc_info_sql_bind, ISCConstants.isc_info_sql_describe_vars, ISCConstants.isc_info_sql_sqlda_seq,
                    ISCConstants.isc_info_sql_type, ISCConstants.isc_info_sql_sub_type, ISCConstants.isc_info_sql_scale, ISCConstants.isc_info_sql_length, ISCConstants.isc_info_sql_describe_end});
            payload.writeInt4(1024);
            return new FirebirdPrepareStatementPacket(payload);
        } finally {
            payload.getByteBuf().release();
        }
    }
    
    private void assertInfoItem(final FirebirdPacketPayload payload, final FirebirdSQLInfoPacketType expectedItem, final int expectedValue) {
        assertThat(payload.readInt1Unsigned(), is(expectedItem.getCode()));
        assertThat(payload.readInt2LE(), is(Integer.BYTES));
        assertThat(payload.readInt4LE(), is(expectedValue));
    }
    
    private static Stream<Arguments> insertExpressionArguments() {
        return Stream.of(
                Arguments.of("INSERT INTO foo_tbl (txt) VALUES (CAST(? AS VARCHAR(10)))", FirebirdBinaryColumnType.VARYING, 10),
                Arguments.of("INSERT INTO foo_tbl (txt) VALUES (CAST(? AS CHAR VARYING(10)))", FirebirdBinaryColumnType.VARYING, 10),
                Arguments.of("INSERT INTO foo_tbl (txt) VALUES (CAST(? AS CHARACTER VARYING(10)))", FirebirdBinaryColumnType.VARYING, 10),
                Arguments.of("INSERT INTO foo_tbl (txt) VALUES (CAST(? AS CHAR(10)))", FirebirdBinaryColumnType.VARYING, 10),
                Arguments.of("INSERT INTO foo_tbl (txt) VALUES (CAST(? AS CHARACTER(10)))", FirebirdBinaryColumnType.VARYING, 10),
                Arguments.of("INSERT INTO foo_tbl (txt) VALUES (CAST(? AS CHAR))", FirebirdBinaryColumnType.VARYING, 1),
                Arguments.of("INSERT INTO foo_tbl (id) VALUES (COALESCE(?, 1))", FirebirdBinaryColumnType.LONG, 4),
                Arguments.of("INSERT INTO foo_tbl (id) VALUES (COALESCE(?, NULL, 1))", FirebirdBinaryColumnType.LONG, 4),
                Arguments.of("INSERT INTO foo_tbl (id) VALUES (COALESCE(?, 1, 2))", FirebirdBinaryColumnType.LONG, 4),
                Arguments.of("INSERT INTO foo_tbl (id) VALUES (COALESCE(?, 1, 2147483648))", FirebirdBinaryColumnType.INT64, 8),
                Arguments.of("INSERT INTO foo_tbl (id) VALUES (COALESCE(?, 2147483648, 1))", FirebirdBinaryColumnType.INT64, 8),
                Arguments.of("INSERT INTO foo_tbl (txt) VALUES (COALESCE(?, 1.25))", FirebirdBinaryColumnType.VARYING, 255),
                Arguments.of("INSERT INTO foo_tbl (active_flag) VALUES (COALESCE(?, TRUE))", FirebirdBinaryColumnType.BOOLEAN, 1),
                Arguments.of("INSERT INTO foo_tbl (txt) VALUES (COALESCE(?, 'first', 'x'))", FirebirdBinaryColumnType.VARYING, 5),
                Arguments.of("INSERT INTO foo_tbl (txt) VALUES (COALESCE('foo', ?))", FirebirdBinaryColumnType.VARYING, 3));
    }
    
    @Test
    void assertExecuteWithInsertExpressionsWithoutBind() throws SQLException {
        addExpressionTable();
        when(packet.getSQL()).thenReturn("INSERT INTO foo_tbl (id, txt) VALUES (COALESCE(?, ?, 1), CAST(? AS VARCHAR(17)))");
        when(packet.nextItem()).thenReturn(false);
        new FirebirdPrepareStatementCommandExecutor(packet, connectionSession).execute();
        List<FirebirdReturnColumnPacket> actual = connectionSession.getServerPreparedStatementRegistry().<FirebirdServerPreparedStatement>getPreparedStatement(1).getParameterColumns();
        assertThat(actual.size(), is(3));
        assertThat(actual.get(0).getColumnType(), is(FirebirdBinaryColumnType.LONG));
        assertThat(actual.get(1).getColumnType(), is(FirebirdBinaryColumnType.LONG));
        assertThat(actual.get(2).getColumnType(), is(FirebirdBinaryColumnType.VARYING));
        assertThat(actual.get(2).findColumnLength(), is(Optional.of(17)));
    }
}
