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

import org.apache.shardingsphere.database.connector.core.metadata.data.loader.MetaDataLoader;
import org.apache.shardingsphere.database.connector.core.metadata.data.loader.MetaDataLoaderMaterial;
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
import org.apache.shardingsphere.infra.metadata.database.resource.unit.StorageUnit;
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
import org.mockito.internal.configuration.plugins.Plugins;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(AutoMockExtension.class)
@StaticMockSettings({ProxyContext.class, MetaDataLoader.class})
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
    
    private Map<String, Map<String, Integer>> originalBlobColumns;
    
    private Map<String, Map<String, Integer>> originalColumnSizes;
    
    private Map<String, Map<String, Integer>> originalColumnScales;
    
    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        originalBlobColumns = new HashMap<>(getRegisteredColumns(FirebirdBlobInfoRegistry.class, "BLOB_COLUMNS"));
        originalColumnSizes = new HashMap<>(getRegisteredColumns(FirebirdNonFixedLengthColumnSizeRegistry.class, "COLUMN_SIZES"));
        originalColumnScales = new HashMap<>(getRegisteredColumns(FirebirdNumericColumnScaleRegistry.class, "COLUMN_SCALES"));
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
    
    @SuppressWarnings("unchecked")
    private Map<String, Map<String, Integer>> getRegisteredColumns(final Class<?> registryClass, final String fieldName) throws ReflectiveOperationException {
        return (Map<String, Map<String, Integer>>) Plugins.getMemberAccessor().get(registryClass.getDeclaredField(fieldName), registryClass);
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
    void tearDown() throws ReflectiveOperationException {
        FirebirdFetchStatementCache.getInstance().unregisterConnection(CONNECTION_ID);
        restoreRegisteredColumns(FirebirdBlobInfoRegistry.class, "BLOB_COLUMNS", originalBlobColumns);
        restoreRegisteredColumns(FirebirdNonFixedLengthColumnSizeRegistry.class, "COLUMN_SIZES", originalColumnSizes);
        restoreRegisteredColumns(FirebirdNumericColumnScaleRegistry.class, "COLUMN_SCALES", originalColumnScales);
    }
    
    private void restoreRegisteredColumns(final Class<?> registryClass, final String fieldName, final Map<String, Map<String, Integer>> originalColumns) throws ReflectiveOperationException {
        Map<String, Map<String, Integer>> registeredColumns = getRegisteredColumns(registryClass, fieldName);
        registeredColumns.clear();
        registeredColumns.putAll(originalColumns);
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
        mockActualTable("foo_tbl", "foo_tbl_0");
        FirebirdBlobInfoRegistry.refreshTable("foo_db", "foo_tbl_0", Collections.singletonMap("id", 7));
        FirebirdReturnColumnPacket actualColumnPacket = describeSingleColumn("SELECT id FROM foo_tbl");
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        actualColumnPacket.write(payload);
        verify(payload).writeInt4LE(FirebirdBinaryColumnType.BLOB.getValue() + 1);
        verify(payload).writeInt4LE(7);
    }
    
    private void mockActualTable(final String logicTableName, final String actualTableName) {
        DataNodeRuleAttribute dataNodeRuleAttribute = mock(DataNodeRuleAttribute.class);
        when(dataNodeRuleAttribute.findFirstActualTable(logicTableName)).thenReturn(Optional.of(actualTableName));
        ShardingSphereRule rule = mock(ShardingSphereRule.class);
        when(rule.getAttributes()).thenReturn(new RuleAttributes(dataNodeRuleAttribute));
        ShardingSphereDatabase database = ProxyContext.getInstance().getContextManager().getMetaDataContexts().getMetaData().getDatabase("foo_db");
        doReturn(new RuleMetaData(Collections.singleton(rule))).when(database).getRuleMetaData();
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
        mockTypeSubTypeAndLengthDescribeRequest(FirebirdSQLInfoPacketType.SELECT);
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
    
    private void mockTypeSubTypeAndLengthDescribeRequest(final FirebirdSQLInfoPacketType describeType) {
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
        mockTypeSubTypeAndLengthDescribeRequest(FirebirdSQLInfoPacketType.BIND);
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
        mockTypeSubTypeAndLengthDescribeRequest(FirebirdSQLInfoPacketType.BIND);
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
        verify(projectionPayload).writeInt4LE(FirebirdBinaryColumnType.LONG.getValue() + 1);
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
        mockConnectionCharset(StandardCharsets.UTF_8);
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
    
    private void mockConnectionCharset(final Charset charset) {
        when(connectionSession.getAttributeMap().attr(CommonConstants.CHARSET_ATTRIBUTE_KEY).get()).thenReturn(charset);
    }
    
    @Test
    void assertDescribeBetweenAndInCastParameters() throws Exception {
        mockConnectionCharset(StandardCharsets.UTF_8);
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
        mockConnectionCharset(StandardCharsets.UTF_8);
        when(packet.getSQL()).thenReturn("SELECT CAST(? AS VARCHAR(5) CHARACTER SET UTF8), CAST(? AS CHAR), CAST(? AS VARCHAR(10000)), CAST(? AS CHAR(32767) CHARACTER SET ISO8859_1) FROM foo_tbl");
        mockTypeSubTypeAndLengthDescribeRequest(FirebirdSQLInfoPacketType.BIND);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeBind().size(), is(4));
        int varyingType = FirebirdBinaryColumnType.VARYING.getValue() + 1;
        int textType = FirebirdBinaryColumnType.TEXT.getValue() + 1;
        assertThat(getWrittenIntegers(actualReturnPacket.getDescribeBind().get(0)), is(Arrays.asList(varyingType, 4, 20)));
        assertThat(getWrittenIntegers(actualReturnPacket.getDescribeBind().get(1)), is(Arrays.asList(textType, 4, 4)));
        assertThat(getWrittenIntegers(actualReturnPacket.getDescribeBind().get(2)), is(Arrays.asList(varyingType, 4, 32765)));
        assertThat(getWrittenIntegers(actualReturnPacket.getDescribeBind().get(3)), is(Arrays.asList(textType, 4, 32767)));
        Map<Integer, Integer> expectedFixedLengths = new HashMap<>(2, 1F);
        expectedFixedLengths.put(1, 1);
        expectedFixedLengths.put(3, 32767);
        assertThat(connectionSession.getServerPreparedStatementRegistry().<FirebirdServerPreparedStatement>getPreparedStatement(1).getFixedLengthParameterLengths(), is(expectedFixedLengths));
    }
    
    private List<Integer> getWrittenIntegers(final FirebirdReturnColumnPacket packet) {
        FirebirdPacketPayload payload = mock(FirebirdPacketPayload.class);
        packet.write(payload);
        ArgumentCaptor<Integer> captor = ArgumentCaptor.forClass(Integer.class);
        verify(payload, atLeastOnce()).writeInt4LE(captor.capture());
        return captor.getAllValues();
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("characterCastConnectionCharsetArguments")
    void assertDescribeCharacterCastParametersWithConnectionCharset(final String name, final Charset charset, final int expectedSubType, final int expectedLength) throws Exception {
        mockConnectionCharset(charset);
        when(packet.getSQL()).thenReturn("SELECT CAST(? AS VARCHAR(20)), CAST(? AS CHAR(20)) FROM foo_tbl");
        mockTypeSubTypeAndLengthDescribeRequest(FirebirdSQLInfoPacketType.BIND);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeBind().size(), is(2));
        assertThat(getWrittenIntegers(actualReturnPacket.getDescribeBind().get(0)), is(Arrays.asList(FirebirdBinaryColumnType.VARYING.getValue() + 1, expectedSubType, expectedLength)));
        assertThat(getWrittenIntegers(actualReturnPacket.getDescribeBind().get(1)), is(Arrays.asList(FirebirdBinaryColumnType.TEXT.getValue() + 1, expectedSubType, expectedLength)));
    }
    
    private static Stream<Arguments> characterCastConnectionCharsetArguments() {
        return Stream.of(
                Arguments.of("UTF8", StandardCharsets.UTF_8, 4, 80),
                Arguments.of("ISO8859_1", StandardCharsets.ISO_8859_1, 21, 20),
                Arguments.of("BIG_5", Charset.forName("Big5"), 56, 40),
                Arguments.of("GB_2312", Charset.forName("GB2312"), 57, 40),
                Arguments.of("KSC_5601", Charset.forName("x-windows-949"), 44, 40),
                Arguments.of("SJIS_0208", Charset.forName("windows-31j"), 5, 40),
                Arguments.of("charset without Firebird character set", StandardCharsets.UTF_16, 0, 20));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("characterCastDeclaredCharacterSetArguments")
    void assertDescribeCharacterCastParameterWithDeclaredCharacterSet(final String name, final String dataType, final FirebirdBinaryColumnType expectedType, final int expectedSubType,
                                                                      final int expectedLength) throws Exception {
        mockConnectionCharset(StandardCharsets.UTF_8);
        when(packet.getSQL()).thenReturn(String.format("SELECT CAST(? AS %s) FROM foo_tbl", dataType));
        mockTypeSubTypeAndLengthDescribeRequest(FirebirdSQLInfoPacketType.BIND);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeBind().size(), is(1));
        assertThat(getWrittenIntegers(actualReturnPacket.getDescribeBind().get(0)), is(Arrays.asList(expectedType.getValue() + 1, expectedSubType, expectedLength)));
    }
    
    private static Stream<Arguments> characterCastDeclaredCharacterSetArguments() {
        return Stream.of(
                Arguments.of("varying OCTETS", "VARCHAR(20) CHARACTER SET OCTETS", FirebirdBinaryColumnType.VARYING, 1, 20),
                Arguments.of("fixed OCTETS", "CHAR(20) CHARACTER SET OCTETS", FirebirdBinaryColumnType.TEXT, 1, 20),
                Arguments.of("VARBINARY", "VARBINARY(20)", FirebirdBinaryColumnType.VARYING, 1, 20),
                Arguments.of("varying NONE", "VARCHAR(20) CHARACTER SET NONE", FirebirdBinaryColumnType.VARYING, 0, 20),
                Arguments.of("transliterated WIN1252", "VARCHAR(20) CHARACTER SET WIN1252", FirebirdBinaryColumnType.VARYING, 4, 80));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("negativeBlobSubTypeArguments")
    void assertDescribeBlobCastParameterWithNegativeSubType(final String name, final String dataType, final int expectedSubType) throws Exception {
        when(packet.getSQL()).thenReturn(String.format("SELECT CAST(? AS %s) FROM foo_tbl", dataType));
        mockTypeSubTypeAndLengthDescribeRequest(FirebirdSQLInfoPacketType.BIND);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(actualReturnPacket.getDescribeBind().size(), is(1));
        assertThat(getWrittenIntegers(actualReturnPacket.getDescribeBind().get(0)),
                is(Arrays.asList(FirebirdBinaryColumnType.BLOB.getValue() + 1, expectedSubType, FirebirdBinaryColumnType.BLOB.getLength())));
    }
    
    private static Stream<Arguments> negativeBlobSubTypeArguments() {
        return Stream.of(
                Arguments.of("SUB_TYPE clause", "BLOB SUB_TYPE -1", -1),
                Arguments.of("SUB_TYPE clause with separated sign", "BLOB SUB_TYPE - 15 SEGMENT SIZE 80", -15),
                Arguments.of("abbreviated attributes", "BLOB(80,-2)", -2));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("nestedExpressionParameterArguments")
    void assertDescribeNestedExpressionParameters(final String name, final String sql, final List<FirebirdBinaryColumnType> expectedTypes) throws Exception {
        addCharacterTable();
        mockConnectionCharset(StandardCharsets.UTF_8);
        FirebirdPrepareStatementReturnPacket actual = describeBind(sql);
        assertThat(actual.getDescribeBind().size(), is(expectedTypes.size()));
        for (int i = 0; i < expectedTypes.size(); i++) {
            assertParameterType(actual.getDescribeBind().get(i), expectedTypes.get(i));
        }
    }
    
    private void addCharacterTable() {
        ShardingSphereColumn idColumn = new ShardingSphereColumn("bar_id", Types.BIGINT, false, false, true, true, false, true);
        ShardingSphereColumn varyingColumn = new ShardingSphereColumn("vc", Types.VARCHAR, false, false, true, true, false, true);
        ShardingSphereColumn fixedColumn = new ShardingSphereColumn("fc", Types.CHAR, false, false, true, true, false, true);
        ShardingSphereColumn binaryColumn = new ShardingSphereColumn("vo", Types.VARBINARY, false, false, true, true, false, true);
        ProxyContext.getInstance().getContextManager().getDatabase("foo_db").getSchema("foo_db")
                .putTable(new ShardingSphereTable("bar_tbl", Arrays.asList(idColumn, varyingColumn, fixedColumn, binaryColumn), Collections.emptyList(), Collections.emptyList()));
    }
    
    private static Stream<Arguments> nestedExpressionParameterArguments() {
        FirebirdBinaryColumnType integerType = FirebirdBinaryColumnType.LONG;
        FirebirdBinaryColumnType bigintType = FirebirdBinaryColumnType.INT64;
        FirebirdBinaryColumnType varcharType = FirebirdBinaryColumnType.VARYING;
        return Stream.of(
                Arguments.of("searched CASE", "INSERT INTO foo_tbl (id) SELECT CASE WHEN id = ? THEN 1 ELSE 2 END FROM foo_tbl WHERE id = ?", Arrays.asList(integerType, integerType)),
                Arguments.of("simple CASE", "SELECT CASE id WHEN ? THEN CAST(? AS DATE) ELSE ? END FROM foo_tbl", Arrays.asList(integerType, FirebirdBinaryColumnType.DATE, varcharType)),
                Arguments.of("negation", "INSERT INTO foo_tbl (id) SELECT -CAST(? AS INTEGER) FROM bar_tbl WHERE bar_id = -?", Arrays.asList(integerType, bigintType)),
                Arguments.of("POSITION", "INSERT INTO foo_tbl (id) SELECT POSITION(CAST(? AS VARCHAR(4)) IN vc) FROM bar_tbl WHERE bar_id = ?", Arrays.asList(varcharType, bigintType)),
                Arguments.of("EXTRACT and SUBSTRING and TRIM", "SELECT EXTRACT(WEEKDAY FROM CAST(? AS DATE)), SUBSTRING(CAST(? AS VARCHAR(4)) FROM 1), TRIM(CAST(? AS CHAR(4))) FROM foo_tbl",
                        Arrays.asList(FirebirdBinaryColumnType.DATE, varcharType, FirebirdBinaryColumnType.TEXT)),
                Arguments.of("window function", "SELECT ROW_NUMBER() OVER (PARTITION BY CAST(? AS INTEGER) ORDER BY id + ?), SUM(id) OVER (PARTITION BY CAST(? AS BIGINT)) FROM foo_tbl",
                        Arrays.asList(integerType, integerType, bigintType)),
                Arguments.of("arithmetic", "SELECT bar_id FROM bar_tbl WHERE bar_id = (? * 2) - ?", Arrays.asList(bigintType, bigintType)),
                Arguments.of("ROWS", "INSERT INTO foo_tbl (id) SELECT id FROM foo_tbl WHERE id = ? ROWS ?", Arrays.asList(integerType, bigintType)),
                Arguments.of("ROWS TO", "INSERT INTO foo_tbl (id) SELECT id FROM foo_tbl WHERE id = ? ROWS ? TO ? + 1", Arrays.asList(integerType, bigintType, bigintType)),
                Arguments.of("FIRST and SKIP", "INSERT INTO foo_tbl (id) SELECT FIRST ? SKIP ? id FROM foo_tbl WHERE id = ?", Arrays.asList(bigintType, bigintType, integerType)),
                Arguments.of("OFFSET and FETCH", "SELECT id FROM foo_tbl WHERE id = ? OFFSET ? ROWS FETCH FIRST ? ROWS ONLY", Arrays.asList(integerType, bigintType, bigintType)),
                Arguments.of("pagination in derived table", "SELECT id FROM (SELECT FIRST ? id FROM foo_tbl) t WHERE id = ?", Arrays.asList(bigintType, integerType)),
                Arguments.of("nested CAST", "SELECT CAST(CAST(? AS INTEGER) AS BIGINT) FROM foo_tbl", Collections.singletonList(integerType)),
                Arguments.of("aggregation", "SELECT MAX(CAST(? AS INTEGER)) FROM foo_tbl", Collections.singletonList(integerType)),
                Arguments.of("NOT", "SELECT id FROM foo_tbl WHERE NOT (id = CAST(? AS BIGINT)) AND NOT (id = ?)", Arrays.asList(bigintType, integerType)),
                Arguments.of("derived table projection", "SELECT id FROM (SELECT CAST(? AS INTEGER) id FROM bar_tbl) t", Collections.singletonList(integerType)),
                Arguments.of("scalar subquery projection", "SELECT (SELECT CAST(? AS INTEGER) FROM bar_tbl) FROM foo_tbl", Collections.singletonList(integerType)),
                Arguments.of("IN and EXISTS subqueries", "SELECT id FROM foo_tbl WHERE id IN (SELECT bar_id FROM bar_tbl WHERE bar_id = ?) AND EXISTS (SELECT 1 FROM bar_tbl WHERE bar_id < ?)",
                        Arrays.asList(bigintType, bigintType)),
                Arguments.of("common table expression", "WITH c AS (SELECT bar_id FROM bar_tbl WHERE bar_id = ?) SELECT bar_id FROM c", Collections.singletonList(bigintType)),
                Arguments.of("join condition", "SELECT f.id FROM foo_tbl f JOIN bar_tbl b ON b.bar_id = ? AND f.id = CAST(? AS INTEGER)", Arrays.asList(bigintType, integerType)),
                Arguments.of("HAVING and ORDER BY", "SELECT id FROM foo_tbl GROUP BY id HAVING id < ? ORDER BY CASE WHEN id = CAST(? AS BIGINT) THEN 1 ELSE 2 END",
                        Arrays.asList(integerType, bigintType)),
                Arguments.of("computed derived column", "SELECT cnt FROM (SELECT COUNT(*) cnt FROM foo_tbl) t WHERE cnt = ?", Collections.singletonList(varcharType)),
                Arguments.of("INSERT VALUES", "INSERT INTO foo_tbl (id, content) VALUES (CAST(? AS BIGINT), ?), (?, ?) RETURNING CAST(? AS INTEGER)",
                        Arrays.asList(bigintType, FirebirdBinaryColumnType.BLOB, integerType, FirebirdBinaryColumnType.BLOB, integerType)),
                Arguments.of("INSERT SELECT RETURNING", "INSERT INTO foo_tbl (id) SELECT bar_id FROM bar_tbl WHERE bar_id = ? RETURNING CAST(? AS INTEGER)", Arrays.asList(bigintType, integerType)),
                Arguments.of("UPDATE RETURNING", "UPDATE foo_tbl SET id = CAST(? AS BIGINT) WHERE id = ? RETURNING CAST(? AS INTEGER)", Arrays.asList(bigintType, integerType, integerType)),
                Arguments.of("DELETE RETURNING", "DELETE FROM foo_tbl WHERE id = ? RETURNING CAST(? AS BIGINT)", Arrays.asList(integerType, bigintType)));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("matchedCharacterColumnParameterArguments")
    void assertDescribeMatchedCharacterColumnParameters(final String name, final String sql, final List<List<Integer>> expected) throws Exception {
        addCharacterTable();
        mockActualTable("bar_tbl", "bar_tbl_west");
        Map<String, Integer> columnSizes = new HashMap<>(3, 1F);
        columnSizes.put("vc", 20);
        columnSizes.put("fc", 10);
        columnSizes.put("vo", 8);
        FirebirdNonFixedLengthColumnSizeRegistry.refreshTable("foo_db", "bar_tbl_west", columnSizes);
        mockConnectionCharset(StandardCharsets.UTF_8);
        when(packet.getSQL()).thenReturn(sql);
        mockTypeSubTypeAndLengthDescribeRequest(FirebirdSQLInfoPacketType.BIND);
        List<List<Integer>> actual = executeAndGetReturnPacket().getDescribeBind().stream().map(this::getWrittenIntegers).collect(Collectors.toList());
        assertThat(actual, is(expected));
    }
    
    private static Stream<Arguments> matchedCharacterColumnParameterArguments() {
        List<Integer> varyingColumn = Arrays.asList(FirebirdBinaryColumnType.VARYING.getValue() + 1, 4, 80);
        List<Integer> fixedColumn = Arrays.asList(FirebirdBinaryColumnType.VARYING.getValue() + 1, 4, 40);
        List<Integer> binaryColumn = Arrays.asList(FirebirdBinaryColumnType.VARYING.getValue() + 1, 1, 8);
        return Stream.of(
                Arguments.of("equality", "INSERT INTO foo_tbl (id) SELECT bar_id FROM bar_tbl WHERE vc = ? AND vo = ?", Arrays.asList(varyingColumn, binaryColumn)),
                Arguments.of("BETWEEN", "INSERT INTO foo_tbl (id) SELECT bar_id FROM bar_tbl WHERE fc BETWEEN ? AND ?", Arrays.asList(fixedColumn, fixedColumn)),
                Arguments.of("IN", "INSERT INTO foo_tbl (id) SELECT bar_id FROM bar_tbl WHERE vc IN (?, ?)", Arrays.asList(varyingColumn, varyingColumn)),
                Arguments.of("INSERT VALUES", "INSERT INTO bar_tbl (vc, fc, vo) VALUES (?, ?, ?)", Arrays.asList(varyingColumn, fixedColumn, binaryColumn)));
    }
    
    @Test
    void assertDescribeMatchedCharacterColumnParameterWithoutRegisteredSize() throws Exception {
        addCharacterTable();
        mockConnectionCharset(StandardCharsets.UTF_8);
        when(packet.getSQL()).thenReturn("INSERT INTO foo_tbl (id) SELECT bar_id FROM bar_tbl WHERE vc = ?");
        mockTypeSubTypeAndLengthDescribeRequest(FirebirdSQLInfoPacketType.BIND);
        FirebirdPrepareStatementReturnPacket actualReturnPacket = executeAndGetReturnPacket();
        assertThat(getWrittenIntegers(actualReturnPacket.getDescribeBind().get(0)), is(Arrays.asList(FirebirdBinaryColumnType.VARYING.getValue() + 1, 4, 32765)));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("columnMetaDataArguments")
    void assertExecuteWithColumnMetaData(final String name, final boolean initialized, final int columnScale, final List<Object> expectedParams) throws Exception {
        ShardingSphereColumn amountColumn = new ShardingSphereColumn("amount", Types.NUMERIC, false, false, true, true, false, true);
        ShardingSphereDatabase database = ProxyContext.getInstance().getContextManager().getDatabase("foo_db");
        database.getSchema("foo_db").putTable(new ShardingSphereTable("bar_tbl", Collections.singleton(amountColumn), Collections.emptyList(), Collections.emptyList()));
        StorageUnit storageUnit = mock(StorageUnit.class, RETURNS_DEEP_STUBS);
        when(storageUnit.getStorageType()).thenReturn(databaseType);
        doReturn(new ResourceMetaData(Collections.emptyMap(), Collections.singletonMap("foo_ds", storageUnit))).when(database).getResourceMetaData();
        FirebirdNumericColumnScaleRegistry.refreshTable("foo_db", "foo_tbl", Collections.emptyMap());
        if (initialized) {
            FirebirdNumericColumnScaleRegistry.refreshTable("foo_db", "bar_tbl", Collections.singletonMap("amount", columnScale));
        }
        Collection<String> actualLoadedTables = new LinkedList<>();
        when(MetaDataLoader.load(any())).thenAnswer(invocation -> {
            MetaDataLoaderMaterial material = invocation.<Collection<MetaDataLoaderMaterial>>getArgument(0).iterator().next();
            actualLoadedTables.addAll(material.getActualTableNames());
            FirebirdNumericColumnScaleRegistry.refreshTable(material.getDefaultSchemaName(), "bar_tbl", Collections.singletonMap("amount", columnScale));
            return Collections.emptyMap();
        });
        describeBind("INSERT INTO foo_tbl (id) SELECT 1 FROM bar_tbl WHERE amount = ?");
        describeBind("INSERT INTO foo_tbl (id) SELECT 1 FROM bar_tbl WHERE amount = ?");
        List<Object> actualParams = new ArrayList<>(Collections.singleton("12.345"));
        connectionSession.getServerPreparedStatementRegistry().<FirebirdServerPreparedStatement>getPreparedStatement(1).convertParameters(actualParams);
        assertThat(actualParams, is(expectedParams));
        assertThat(actualLoadedTables, is(initialized ? Collections.emptyList() : Collections.singletonList("bar_tbl")));
    }
    
    private static Stream<Arguments> columnMetaDataArguments() {
        return Stream.of(
                Arguments.of("cold with integral scale", false, 0, Collections.singletonList(12L)),
                Arguments.of("cold with fractional scale", false, 2, Collections.singletonList(new BigDecimal("12.35"))),
                Arguments.of("initialized", true, 2, Collections.singletonList(new BigDecimal("12.35"))));
    }
    
    @Test
    void assertDescribeWindowedAggregation() throws Exception {
        assertParameterType(describeSingleColumn("SELECT COUNT(id) OVER (PARTITION BY id) FROM foo_tbl"), FirebirdBinaryColumnType.INT64);
    }
    
    @Test
    void assertDescribeBlobAndDomainCastParameters() throws Exception {
        when(packet.getSQL()).thenReturn("SELECT CAST(? AS BLOB SUB_TYPE TEXT), CAST(? AS BLOB), CAST(? AS BLOB (80, 1)), CAST(? AS BLOB CHARACTER SET UTF8), CAST(? AS BLOB_NUMBER) FROM foo_tbl");
        mockTypeSubTypeAndLengthDescribeRequest(FirebirdSQLInfoPacketType.BIND);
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
