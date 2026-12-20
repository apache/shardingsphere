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

package org.apache.shardingsphere.mode.manager;

import org.apache.shardingsphere.database.connector.core.exception.RuleAndStorageMetaDataMismatchedException;
import org.apache.shardingsphere.database.connector.core.metadata.data.loader.MetaDataLoader;
import org.apache.shardingsphere.database.connector.core.metadata.data.loader.MetaDataLoaderMaterial;
import org.apache.shardingsphere.database.connector.core.metadata.data.model.SchemaMetaData;
import org.apache.shardingsphere.database.connector.core.metadata.data.model.TableMetaData;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierCasePolicyFactory;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierCasePolicySet;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.exception.core.exception.syntax.database.NoDatabaseSelectedException;
import org.apache.shardingsphere.database.exception.core.exception.syntax.database.UnknownDatabaseException;
import org.apache.shardingsphere.infra.config.mode.ModeConfiguration;
import org.apache.shardingsphere.infra.config.props.ConfigurationProperties;
import org.apache.shardingsphere.infra.config.props.temporary.TemporaryConfigurationProperties;
import org.apache.shardingsphere.infra.config.rule.RuleConfiguration;
import org.apache.shardingsphere.infra.database.DatabaseTypeEngine;
import org.apache.shardingsphere.infra.datanode.DataNode;
import org.apache.shardingsphere.infra.instance.ComputeNodeInstance;
import org.apache.shardingsphere.infra.instance.ComputeNodeInstanceContext;
import org.apache.shardingsphere.infra.instance.metadata.jdbc.JDBCInstanceMetaData;
import org.apache.shardingsphere.infra.instance.metadata.proxy.ProxyInstanceMetaData;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.resource.ResourceMetaData;
import org.apache.shardingsphere.infra.metadata.database.resource.unit.StorageUnit;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.metadata.database.schema.builder.GenericSchemaBuilder;
import org.apache.shardingsphere.infra.metadata.database.schema.builder.GenericSchemaBuilderMaterial;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereColumn;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereView;
import org.apache.shardingsphere.infra.metadata.identifier.DatabaseIdentifierContext;
import org.apache.shardingsphere.infra.metadata.identifier.DatabaseIdentifierContextFactory;
import org.apache.shardingsphere.infra.rule.ShardingSphereRule;
import org.apache.shardingsphere.infra.rule.attribute.RuleAttributes;
import org.apache.shardingsphere.infra.rule.attribute.datanode.DataNodeRuleAttribute;
import org.apache.shardingsphere.infra.rule.attribute.datanode.MutableDataNodeRuleAttribute;
import org.apache.shardingsphere.infra.rule.attribute.table.TableMapperRuleAttribute;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.mode.exception.LoadTableMetaDataFailedException;
import org.apache.shardingsphere.mode.metadata.MetaDataContexts;
import org.apache.shardingsphere.mode.metadata.factory.MetaDataContextsFactory;
import org.apache.shardingsphere.mode.metadata.manager.MetaDataContextManager;
import org.apache.shardingsphere.mode.metadata.manager.resource.SwitchingResource;
import org.apache.shardingsphere.mode.metadata.persist.metadata.service.SchemaMetaDataPersistService;
import org.apache.shardingsphere.mode.persist.PersistServiceFacade;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.apache.shardingsphere.test.infra.fixture.jdbc.MockedDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.mockito.internal.configuration.plugins.Plugins;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Optional;
import java.util.Properties;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ContextManagerTest {
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "FIXTURE");
    
    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private MetaDataContexts metaDataContexts;
    
    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ComputeNodeInstanceContext computeNodeInstanceContext;
    
    private ShardingSphereDatabase database;
    
    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private PersistServiceFacade persistServiceFacade;
    
    @Mock
    private SwitchingResource switchingResource;
    
    private ContextManager contextManager;
    
    @BeforeEach
    void setUp() throws SQLException, ReflectiveOperationException {
        when(metaDataContexts.getMetaData().getProps()).thenReturn(new ConfigurationProperties(new Properties()));
        when(metaDataContexts.getMetaData().getTemporaryProps()).thenReturn(new TemporaryConfigurationProperties(new Properties()));
        database = mockDatabase();
        when(metaDataContexts.getMetaData().getDatabase("foo_db")).thenReturn(database);
        when(metaDataContexts.getMetaData().getDatabase("bar_db")).thenReturn(null);
        when(metaDataContexts.getMetaData().getAllDatabases()).thenReturn(Collections.singleton(database));
        when(computeNodeInstanceContext.getInstance()).thenReturn(new ComputeNodeInstance(new ProxyInstanceMetaData("foo_id", 3307)));
        when(computeNodeInstanceContext.getModeConfiguration()).thenReturn(new ModeConfiguration("FIXTURE", mock()));
        contextManager = new ContextManager(metaDataContexts, computeNodeInstanceContext, mock(), mock());
        MetaDataContextManager manager = mock(MetaDataContextManager.class, RETURNS_DEEP_STUBS);
        when(manager.getResourceSwitchManager().switchByAlterStorageUnit(any(ResourceMetaData.class), anyMap(), anyBoolean())).thenReturn(switchingResource);
        when(persistServiceFacade.getMetaDataFacade().getDataSourceUnitService().load("foo_db")).thenReturn(Collections.emptyMap());
        Plugins.getMemberAccessor().set(ContextManager.class.getDeclaredField("persistServiceFacade"), contextManager, persistServiceFacade);
        Plugins.getMemberAccessor().set(ContextManager.class.getDeclaredField("metaDataContextManager"), contextManager, manager);
    }
    
    private ShardingSphereDatabase mockDatabase() throws SQLException {
        ShardingSphereDatabase result = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        when(result.getName()).thenReturn("foo_db");
        when(result.getProtocolType()).thenReturn(databaseType);
        MutableDataNodeRuleAttribute ruleAttribute = mock(MutableDataNodeRuleAttribute.class);
        when(ruleAttribute.findTableDataNode("foo_schema", "foo_tbl")).thenReturn(Optional.of(mock(DataNode.class)));
        ShardingSphereRule rule = mock(ShardingSphereRule.class);
        when(rule.getAttributes()).thenReturn(new RuleAttributes(ruleAttribute));
        when(result.getRuleMetaData()).thenReturn(new RuleMetaData(Collections.singleton(rule)));
        when(result.containsSchema("foo_schema")).thenReturn(true);
        ShardingSphereTable table = new ShardingSphereTable("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSphereSchema schema = new ShardingSphereSchema("foo_schema", databaseType, Collections.singleton(table), Collections.emptyList());
        when(result.getAllSchemas()).thenReturn(Collections.singleton(schema));
        when(result.getSchemaByActualName("foo_schema")).thenReturn(schema);
        StorageUnit storageUnit = mock(StorageUnit.class, RETURNS_DEEP_STUBS);
        when(storageUnit.getStorageType()).thenReturn(databaseType);
        Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        ResultSet resultSet = mock(ResultSet.class);
        when(resultSet.next()).thenReturn(true, false);
        when(connection.getMetaData().getTables(null, null, "foo_tbl", null)).thenReturn(resultSet);
        when(storageUnit.getDataSource()).thenReturn(new MockedDataSource(connection));
        when(result.getResourceMetaData().getStorageUnits()).thenReturn(Collections.singletonMap("foo_ds", storageUnit));
        return result;
    }
    
    @Test
    void assertGetDatabaseType() {
        ResourceMetaData resourceMetaData = new ResourceMetaData(Collections.emptyMap(), Collections.emptyMap());
        ShardingSphereDatabase emptyDatabase =
                new ShardingSphereDatabase("bar_db", databaseType, resourceMetaData, mock(RuleMetaData.class), Collections.emptyList(), new ConfigurationProperties(new Properties()));
        when(metaDataContexts.getMetaData().getAllDatabases()).thenReturn(Collections.singleton(emptyDatabase));
        assertThat(contextManager.getDatabaseType(), is(DatabaseTypeEngine.getDefaultStorageType()));
    }
    
    @Test
    void assertGetAllDatabaseNames() {
        assertThat(contextManager.getAllDatabaseNames(), is(Collections.singletonList("foo_db")));
    }
    
    @Test
    void assertGetDatabase() {
        assertNotNull(contextManager.getDatabase("foo_db"));
    }
    
    @Test
    void assertGetDatabaseWithNull() {
        assertThrows(NoDatabaseSelectedException.class, () -> contextManager.getDatabase(null));
    }
    
    @Test
    void assertGetDatabaseWhenNotExisted() {
        assertThrows(UnknownDatabaseException.class, () -> contextManager.getDatabase("bar_db"));
    }
    
    @Test
    void assertGetStorageUnits() {
        ResourceMetaData resourceMetaData = new ResourceMetaData(Collections.singletonMap("foo_ds", new MockedDataSource()));
        ShardingSphereDatabase database =
                new ShardingSphereDatabase("foo_db", mock(DatabaseType.class), resourceMetaData, mock(RuleMetaData.class), Collections.emptyList(), new ConfigurationProperties(new Properties()));
        when(metaDataContexts.getMetaData().getDatabase("foo_db")).thenReturn(database);
        assertThat(contextManager.getStorageUnits("foo_db").size(), is(1));
    }
    
    @Test
    void assertReloadDatabase() {
        MetaDataContexts reloaded = mock(MetaDataContexts.class, RETURNS_DEEP_STUBS);
        try (MockedConstruction<MetaDataContextsFactory> ignored = mockReload(reloaded)) {
            contextManager.reloadDatabase(database);
        }
        verify(persistServiceFacade.getMetaDataFacade().getDatabaseMetaDataFacade().getSchema()).drop("foo_db", "foo_schema");
        verify(metaDataContexts).update(reloaded);
        verify(switchingResource).closeStaleDataSources();
        verify(switchingResource, never()).closeNewDataSources();
        verify(persistServiceFacade.getMetaDataFacade().getDatabaseMetaDataFacade().getSchema()).alterByRefresh(eq("foo_db"), any(ShardingSphereSchema.class));
    }
    
    private MockedConstruction<MetaDataContextsFactory> mockReload(final MetaDataContexts reloaded) {
        when(reloaded.getMetaData().getDatabase("foo_db").getSchemaByActualName("foo_schema")).thenReturn(null);
        return mockConstruction(MetaDataContextsFactory.class, (mock, context) -> when(mock.createByReload("foo_db", switchingResource, metaDataContexts)).thenReturn(reloaded));
    }
    
    @Test
    void assertReloadDatabaseClosesNewResourcesOnDropFailure() {
        IllegalStateException expected = new IllegalStateException("repository unavailable");
        SchemaMetaDataPersistService schemaService = persistServiceFacade.getMetaDataFacade().getDatabaseMetaDataFacade().getSchema();
        doThrow(expected).when(schemaService).drop("foo_db", "foo_schema");
        MetaDataContexts reloaded = mock(MetaDataContexts.class, RETURNS_DEEP_STUBS);
        try (MockedConstruction<MetaDataContextsFactory> ignored = mockReload(reloaded)) {
            assertThat(assertThrows(IllegalStateException.class, () -> contextManager.reloadDatabase(database)), sameInstance(expected));
        }
        verify(metaDataContexts, never()).update(any());
        verify(switchingResource).closeNewDataSources();
        verify(switchingResource, never()).closeStaleDataSources();
    }
    
    @Test
    void assertReloadDatabaseWhenSQLExceptionThrown() {
        SQLException expected = new SQLException("metadata unavailable");
        try (
                MockedConstruction<MetaDataContextsFactory> ignored = mockConstruction(MetaDataContextsFactory.class,
                        (mock, context) -> when(mock.createByReload("foo_db", switchingResource, metaDataContexts)).thenThrow(expected))) {
            assertThat(assertThrows(LoadTableMetaDataFailedException.class, () -> contextManager.reloadDatabase(database)).getCause(), sameInstance(expected));
        }
        verify(metaDataContexts, never()).update(any());
        verify(switchingResource).closeNewDataSources();
        verify(switchingResource, never()).closeStaleDataSources();
    }
    
    @Test
    void assertReloadSchemaWhenNoTablesFound() {
        mockReloadableSchemaRule();
        reloadSchema(new ShardingSphereSchema("foo_schema", databaseType));
        verify(persistServiceFacade.getModeFacade().getMetaDataManagerService()).dropSchema(database, Collections.singleton("foo_schema"));
    }
    
    private void reloadSchema(final ShardingSphereSchema schema) {
        try (MockedStatic<GenericSchemaBuilder> schemaBuilderMock = mockStatic(GenericSchemaBuilder.class)) {
            schemaBuilderMock.when(() -> GenericSchemaBuilder.buildForRefresh(anyCollection(), any(DatabaseType.class), any(GenericSchemaBuilderMaterial.class)))
                    .thenReturn(Collections.singletonMap("foo_schema", schema));
            contextManager.reloadSchema(database, "foo_schema", "foo_ds");
        }
    }
    
    private MutableDataNodeRuleAttribute mockReloadableSchemaRule() {
        RuleMetaData ruleMetaData = database.getRuleMetaData();
        when(database.createReloadedRuleMetaData(any(RuleMetaData.class))).thenReturn(ruleMetaData);
        ShardingSphereRule rule = ruleMetaData.getRules().iterator().next();
        MutableDataNodeRuleAttribute ruleAttribute = rule.getAttributes().getAttribute(MutableDataNodeRuleAttribute.class);
        when(rule.getConfiguration()).thenReturn(mock(RuleConfiguration.class));
        TableMapperRuleAttribute tableMapper = mock(TableMapperRuleAttribute.class);
        when(tableMapper.getLogicTableNames()).thenReturn(Collections.singleton("foo_tbl"));
        when(rule.getAttributes()).thenReturn(new RuleAttributes(ruleAttribute, tableMapper));
        when(ruleAttribute.reloadRule(any(), anyString(), anyMap(), anyCollection())).thenReturn(rule);
        return ruleAttribute;
    }
    
    @Test
    void assertReloadSchemaPreservesViewsWhenAllSelectedTablesWereDropped() {
        mockReloadableSchemaRule();
        ShardingSphereTable selectedTable = new ShardingSphereTable("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSphereSchema currentSchema = new ShardingSphereSchema("foo_schema", databaseType, Collections.singleton(selectedTable),
                Collections.singleton(new ShardingSphereView("foo_view", "SELECT 1")));
        when(database.getSchemaByActualName("foo_schema")).thenReturn(currentSchema);
        when(database.getAllSchemas()).thenReturn(Collections.singleton(currentSchema));
        reloadSchema(new ShardingSphereSchema("foo_schema", databaseType));
        verify(persistServiceFacade.getModeFacade().getMetaDataManagerService()).dropTables(database, "foo_schema", Collections.singletonList("foo_tbl"));
        verify(persistServiceFacade.getModeFacade().getMetaDataManagerService(), never()).dropSchema(any(), any());
        verify(persistServiceFacade.getModeFacade().getMetaDataManagerService(), never()).alterViews(any(), anyString(), any());
    }
    
    @Test
    void assertReloadSchemaWithTables() {
        mockReloadableSchemaRule();
        ShardingSphereColumn column = new ShardingSphereColumn("foo_col", Types.INTEGER, false, false, false, true, false, true);
        ShardingSphereTable table = new ShardingSphereTable("foo_tbl", Collections.singleton(column), Collections.emptyList(), Collections.emptyList());
        ShardingSphereSchema reloadedSchema = new ShardingSphereSchema("foo_schema", mock(DatabaseType.class), Collections.singleton(table), Collections.emptyList());
        reloadSchema(reloadedSchema);
        verify(persistServiceFacade.getModeFacade().getMetaDataManagerService()).alterTables(eq(database), eq("foo_schema"),
                argThat(tables -> 1 == tables.size() && table == tables.iterator().next()));
    }
    
    @Test
    void assertReloadSchemaRefreshesMutableRulesWhenStructureIsUnchanged() {
        mockReloadableSchemaRule();
        reloadSchema(database.getSchemaByActualName("foo_schema"));
        RuleMetaData expected = database.getRuleMetaData();
        verify(database).publishReloadedRules(any(RuleMetaData.class), eq(expected));
        verify(persistServiceFacade.getModeFacade().getMetaDataManagerService(), never()).alterTables(any(), anyString(), any());
        verify(persistServiceFacade.getModeFacade().getMetaDataManagerService(), never()).dropTables(any(), anyString(), any());
        verify(persistServiceFacade.getModeFacade().getMetaDataManagerService(), never()).dropSchema(any(), any());
    }
    
    @Test
    void assertReloadSchemaWithSQLException() {
        mockReloadableSchemaRule();
        SQLException expectedException = new SQLException("metadata unavailable");
        try (MockedStatic<GenericSchemaBuilder> schemaBuilderMock = mockStatic(GenericSchemaBuilder.class)) {
            schemaBuilderMock.when(() -> GenericSchemaBuilder.buildForRefresh(anyCollection(), any(DatabaseType.class), any(GenericSchemaBuilderMaterial.class))).thenThrow(expectedException);
            LoadTableMetaDataFailedException actual = assertThrows(LoadTableMetaDataFailedException.class, () -> contextManager.reloadSchema(database, "foo_schema", "foo_ds"));
            assertThat(actual.getCause(), sameInstance(expectedException));
        }
        verify(database, never()).publishReloadedRules(any(), any());
        verify(persistServiceFacade.getModeFacade().getMetaDataManagerService(), never()).dropSchema(any(), any());
        verify(persistServiceFacade.getModeFacade().getMetaDataManagerService(), never()).alterTables(any(), anyString(), any());
        verify(persistServiceFacade.getModeFacade().getMetaDataManagerService(), never()).dropTables(any(), anyString(), any());
    }
    
    @ParameterizedTest(name = "{0} selects {1} and preserves {2}")
    @CsvSource({"foo_tbl,foo_tbl,bar_tbl", "FOO_TBL,foo_tbl,bar_tbl", "Foo_Tbl,Foo_Tbl,foo_tbl"})
    void assertReloadSchemaPreservesUnrelatedTables(final String logicName, final String selectedName, final String unrelatedName) {
        ShardingSphereColumn column = new ShardingSphereColumn("Bar_Col", Types.INTEGER, false, false, false, true, false, true);
        ShardingSphereTable unrelatedTable = new ShardingSphereTable(unrelatedName, Collections.singleton(column), Collections.emptyList(), Collections.emptyList());
        ShardingSphereTable selectedTable = new ShardingSphereTable(selectedName, Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSphereSchema currentSchema = new ShardingSphereSchema("foo_schema", databaseType, Arrays.asList(selectedTable, unrelatedTable), Collections.emptyList());
        currentSchema.refreshIdentifierContext(new DatabaseIdentifierContext(IdentifierCasePolicyFactory.newLowerCasePolicySet()));
        assertFalse(unrelatedTable.containsColumn("bar_col"));
        when(database.getSchemaByActualName("foo_schema")).thenReturn(currentSchema);
        when(database.getAllSchemas()).thenReturn(Collections.singleton(currentSchema));
        TableMapperRuleAttribute tableMapper = mock(TableMapperRuleAttribute.class);
        when(tableMapper.getLogicTableNames()).thenReturn(Arrays.asList(logicName, unrelatedName));
        DataNodeRuleAttribute dataNodes = mock(DataNodeRuleAttribute.class);
        when(dataNodes.getDataNodesByTableName(logicName)).thenReturn(Collections.singleton(new DataNode("foo_ds", "foo_schema", selectedName)));
        when(dataNodes.getDataNodesByTableName(unrelatedName)).thenReturn(Collections.singleton(new DataNode("bar_ds", "foo_schema", unrelatedName)));
        ShardingSphereRule rule = mock(ShardingSphereRule.class);
        when(rule.getAttributes()).thenReturn(new RuleAttributes(tableMapper, dataNodes));
        RuleMetaData ruleMetaData = new RuleMetaData(Collections.singleton(rule));
        when(database.getRuleMetaData()).thenReturn(ruleMetaData);
        when(database.createReloadedRuleMetaData(any(RuleMetaData.class))).thenReturn(ruleMetaData);
        try (MockedStatic<GenericSchemaBuilder> schemaBuilderMock = mockStatic(GenericSchemaBuilder.class)) {
            schemaBuilderMock.when(() -> GenericSchemaBuilder.buildForRefresh(eq(Collections.singleton(logicName)), any(DatabaseType.class), any(GenericSchemaBuilderMaterial.class)))
                    .thenReturn(Collections.emptyMap());
            contextManager.reloadSchema(database, "foo_schema", "foo_ds");
        }
        verify(persistServiceFacade.getModeFacade().getMetaDataManagerService()).dropTables(database, "foo_schema", Collections.singletonList(selectedName));
        assertFalse(unrelatedTable.containsColumn("bar_col"));
        verify(persistServiceFacade.getModeFacade().getMetaDataManagerService(), never()).dropSchema(any(), any());
        verify(persistServiceFacade.getModeFacade().getMetaDataManagerService(), never()).alterTables(any(), anyString(), any());
    }
    
    @Test
    void assertReloadTable() {
        ShardingSphereTable table = mock(ShardingSphereTable.class);
        when(table.getName()).thenReturn("foo_tbl");
        ShardingSphereSchema schema = new ShardingSphereSchema("foo_schema", databaseType, Collections.singleton(table), Collections.emptyList());
        try (MockedStatic<GenericSchemaBuilder> schemaBuilderMock = mockStatic(GenericSchemaBuilder.class)) {
            schemaBuilderMock.when(() -> GenericSchemaBuilder.buildForRefresh(anyCollection(), any(DatabaseType.class), any(GenericSchemaBuilderMaterial.class)))
                    .thenReturn(Collections.singletonMap("foo_schema", schema));
            contextManager.reloadTable(database, "foo_schema", "foo_tbl");
        }
        verify(persistServiceFacade.getModeFacade().getMetaDataManagerService()).alterTables(database, "foo_schema", Collections.singleton(table));
    }
    
    @Test
    void assertReloadTableWithQuotedIdentifier() {
        ShardingSphereTable table = mock(ShardingSphereTable.class);
        when(table.getName()).thenReturn("FOO_TBL");
        ShardingSphereSchema schema = new ShardingSphereSchema("foo_schema", databaseType, Collections.singleton(table), Collections.emptyList());
        try (MockedStatic<GenericSchemaBuilder> schemaBuilderMock = mockStatic(GenericSchemaBuilder.class)) {
            schemaBuilderMock.when(() -> GenericSchemaBuilder.buildForRefresh(anyCollection(), any(DatabaseType.class), any(GenericSchemaBuilderMaterial.class)))
                    .thenReturn(Collections.singletonMap("foo_schema", schema));
            contextManager.reloadTable(database, "foo_schema", new IdentifierValue("\"FOO_TBL\""));
        }
        verify(persistServiceFacade.getModeFacade().getMetaDataManagerService()).alterTables(database, "foo_schema", Collections.singleton(table));
    }
    
    @ParameterizedTest(name = "{0} resolves to {1}")
    @CsvSource({"Foo_Tbl,foo_tbl", "FOO_TBL,foo_tbl", "\"Foo_Tbl\",Foo_Tbl"})
    void assertReloadTableWithCaseDistinctNames(final String identifier, final String expectedTableName) {
        ShardingSphereTable lowerCaseTable = new ShardingSphereTable("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSphereTable mixedCaseTable = new ShardingSphereTable("Foo_Tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSphereSchema schema = new ShardingSphereSchema("foo_schema", databaseType, Arrays.asList(lowerCaseTable, mixedCaseTable), Collections.emptyList());
        schema.refreshIdentifierContext(new DatabaseIdentifierContext(IdentifierCasePolicyFactory.newLowerCasePolicySet()));
        when(database.getSchemaByActualName("foo_schema")).thenReturn(schema);
        when(database.getAllSchemas()).thenReturn(Collections.singleton(schema));
        try (MockedStatic<GenericSchemaBuilder> schemaBuilderMock = mockStatic(GenericSchemaBuilder.class)) {
            schemaBuilderMock.when(() -> GenericSchemaBuilder.buildForRefresh(anyCollection(), any(DatabaseType.class), any(GenericSchemaBuilderMaterial.class))).thenReturn(Collections.emptyMap());
            contextManager.reloadTable(database, "foo_schema", new IdentifierValue(identifier));
            verify(persistServiceFacade.getModeFacade().getMetaDataManagerService()).dropTables(database, "foo_schema", Collections.singleton(expectedTableName));
            schemaBuilderMock.verify(() -> GenericSchemaBuilder.buildForRefresh(eq(Collections.singleton(expectedTableName)), any(DatabaseType.class), any(GenericSchemaBuilderMaterial.class)));
        }
    }
    
    @Test
    void assertReloadTableWithDataSourceName() {
        ShardingSphereSchema schema = new ShardingSphereSchema("foo_schema", mock(DatabaseType.class));
        try (MockedStatic<GenericSchemaBuilder> schemaBuilderMock = mockStatic(GenericSchemaBuilder.class)) {
            schemaBuilderMock.when(() -> GenericSchemaBuilder.buildForRefresh(anyCollection(), any(DatabaseType.class), any(GenericSchemaBuilderMaterial.class)))
                    .thenReturn(Collections.singletonMap("foo_schema", schema));
            contextManager.reloadTable(database, "foo_schema", "foo_ds", "foo_tbl");
        }
        verify(persistServiceFacade.getModeFacade().getMetaDataManagerService()).dropTables(database, "foo_schema", Collections.singleton("foo_tbl"));
    }
    
    @Test
    void assertReloadTableSkipsUnrelatedStorageUnit() {
        DataNodeRuleAttribute nodes = mock(DataNodeRuleAttribute.class);
        when(nodes.getDataNodesByTableName("foo_tbl")).thenReturn(Collections.singleton(new DataNode("bar_ds", "foo_schema", "foo_tbl_0")));
        ShardingSphereRule rule = mock(ShardingSphereRule.class);
        when(rule.getAttributes()).thenReturn(new RuleAttributes(nodes));
        when(database.getRuleMetaData()).thenReturn(new RuleMetaData(Collections.singleton(rule)));
        try (MockedStatic<GenericSchemaBuilder> builder = mockStatic(GenericSchemaBuilder.class)) {
            contextManager.reloadTable(database, "foo_schema", "foo_ds", "foo_tbl");
            builder.verifyNoInteractions();
        }
    }
    
    @Test
    void assertReloadSchemaWithQuotedSchemaName() {
        MutableDataNodeRuleAttribute attribute = mockReloadableSchemaRule();
        DatabaseType protocolType = TypedSPILoader.getService(DatabaseType.class, "PostgreSQL");
        ShardingSphereTable table = new ShardingSphereTable("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSphereSchema schema = new ShardingSphereSchema("Foo_Schema", protocolType, Collections.singleton(table), Collections.emptyList());
        ShardingSphereDatabase currentDatabase = new ShardingSphereDatabase("foo_db", protocolType, new ResourceMetaData(Collections.emptyMap()), database.getRuleMetaData(),
                Collections.emptyList(), new ConfigurationProperties(new Properties()));
        IdentifierCasePolicySet policies = IdentifierCasePolicyFactory.newLowerCasePolicySet();
        currentDatabase.getIdentifierContext().refresh(policies, policies, policies, false);
        currentDatabase.addSchema(schema);
        RuleMetaData previous = currentDatabase.getRuleMetaData();
        try (MockedStatic<GenericSchemaBuilder> schemaBuilderMock = mockStatic(GenericSchemaBuilder.class)) {
            schemaBuilderMock.when(() -> GenericSchemaBuilder.buildForRefresh(anyCollection(), any(DatabaseType.class), any(GenericSchemaBuilderMaterial.class))).thenReturn(Collections.emptyMap());
            contextManager.reloadSchema(currentDatabase, schema.getName(), "foo_ds");
        }
        assertThat(currentDatabase.getRuleMetaData(), not(sameInstance(previous)));
        verify(attribute).reloadRule(any(), anyString(), anyMap(), anyCollection());
        verify(persistServiceFacade.getModeFacade().getMetaDataManagerService()).dropSchema(currentDatabase, Collections.singleton("Foo_Schema"));
    }
    
    @Test
    void assertReloadSchemaWithCanonicalSchemaName() {
        DatabaseType protocolType = TypedSPILoader.getService(DatabaseType.class, "MySQL");
        DatabaseType storageType = TypedSPILoader.getService(DatabaseType.class, "PostgreSQL");
        StorageUnit storageUnit = mock(StorageUnit.class);
        when(storageUnit.getStorageType()).thenReturn(storageType);
        when(storageUnit.getDataSource()).thenReturn(new MockedDataSource());
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        when(database.getName()).thenReturn("foo_db");
        when(database.getProtocolType()).thenReturn(protocolType);
        when(database.getResourceMetaData().getStorageUnits()).thenReturn(Collections.singletonMap("foo_ds", storageUnit));
        TableMapperRuleAttribute tableMapperRuleAttribute = mock(TableMapperRuleAttribute.class);
        when(tableMapperRuleAttribute.getLogicTableNames()).thenReturn(Collections.singleton("foo_tbl"));
        ShardingSphereRule rule = mock(ShardingSphereRule.class);
        when(rule.getAttributes()).thenReturn(new RuleAttributes(tableMapperRuleAttribute));
        RuleMetaData ruleMetaData = new RuleMetaData(Collections.singleton(rule));
        when(database.getRuleMetaData()).thenReturn(ruleMetaData);
        when(database.createReloadedRuleMetaData(any(RuleMetaData.class))).thenReturn(ruleMetaData);
        when(database.getIdentifierContext()).thenReturn(DatabaseIdentifierContextFactory.createDefault());
        ShardingSphereSchema currentSchema = new ShardingSphereSchema("FOO_DB", protocolType);
        when(database.getAllSchemas()).thenReturn(Collections.singleton(currentSchema));
        when(database.getSchemaByActualName("FOO_DB")).thenReturn(currentSchema);
        TableMetaData tableMetaData = new TableMetaData("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        try (MockedStatic<MetaDataLoader> metaDataLoader = mockStatic(MetaDataLoader.class)) {
            metaDataLoader.when(() -> MetaDataLoader.load(any())).thenAnswer(invocation -> {
                Collection<MetaDataLoaderMaterial> loaderMaterials = invocation.getArgument(0);
                String storageSchemaName = loaderMaterials.iterator().next().getDefaultSchemaName();
                return Collections.singletonMap(storageSchemaName, new SchemaMetaData(storageSchemaName, Collections.singleton(tableMetaData)));
            });
            contextManager.reloadSchema(database, "FOO_DB", "foo_ds");
        }
        verify(persistServiceFacade.getModeFacade().getMetaDataManagerService()).alterTables(eq(database), eq("FOO_DB"),
                argThat(tables -> 1 == tables.size() && "foo_tbl".equals(tables.iterator().next().getName())));
    }
    
    @ParameterizedTest
    @CsvSource({",foo_tbl", "foo_ds,foo_tbl", "foo_ds,\"Foo_Tbl\""})
    void assertReloadTableWithSQLException(final String storageUnit, final String tableName) {
        SQLException expectedException = new SQLException("metadata unavailable");
        try (MockedStatic<GenericSchemaBuilder> schemaBuilderMock = mockStatic(GenericSchemaBuilder.class)) {
            schemaBuilderMock.when(() -> GenericSchemaBuilder.buildForRefresh(anyCollection(), any(DatabaseType.class), any(GenericSchemaBuilderMaterial.class))).thenThrow(expectedException);
            LoadTableMetaDataFailedException actual = assertThrows(LoadTableMetaDataFailedException.class,
                    () -> contextManager.reloadTable(database, "foo_schema", storageUnit, new IdentifierValue(tableName)));
            assertThat(actual.getCause(), sameInstance(expectedException));
        }
        verify(persistServiceFacade.getModeFacade().getMetaDataManagerService(), never()).alterTables(any(), anyString(), any());
        verify(persistServiceFacade.getModeFacade().getMetaDataManagerService(), never()).dropTables(any(), anyString(), any());
    }
    
    @Test
    void assertReloadTableFromStorageUnitWithInconsistentMetadata() {
        RuleAndStorageMetaDataMismatchedException expectedException = new RuleAndStorageMetaDataMismatchedException("inconsistent columns");
        try (MockedStatic<GenericSchemaBuilder> schemaBuilderMock = mockStatic(GenericSchemaBuilder.class)) {
            schemaBuilderMock.when(() -> GenericSchemaBuilder.buildForRefresh(anyCollection(), any(DatabaseType.class), any(GenericSchemaBuilderMaterial.class))).thenThrow(expectedException);
            assertThat(assertThrows(RuleAndStorageMetaDataMismatchedException.class, () -> contextManager.reloadTable(database, "foo_schema", "foo_ds", "foo_tbl")), sameInstance(expectedException));
        }
        verify(persistServiceFacade.getModeFacade().getMetaDataManagerService(), never()).alterTables(any(), anyString(), any());
        verify(persistServiceFacade.getModeFacade().getMetaDataManagerService(), never()).dropTables(any(), anyString(), any());
    }
    
    @Test
    void assertGetPreSelectedDatabaseNameWithJDBC() {
        when(computeNodeInstanceContext.getInstance()).thenReturn(new ComputeNodeInstance(new JDBCInstanceMetaData("foo_id", "foo_db")));
        ShardingSphereDatabase database =
                new ShardingSphereDatabase("foo_db", databaseType, mock(ResourceMetaData.class), mock(RuleMetaData.class), Collections.emptyList(), new ConfigurationProperties(new Properties()));
        when(metaDataContexts.getMetaData().getAllDatabases()).thenReturn(Collections.singleton(database));
        assertThat(contextManager.getPreSelectedDatabaseName(), is("foo_db"));
    }
    
    @Test
    void assertGetPreSelectedDatabaseNameWithProxy() {
        assertNull(contextManager.getPreSelectedDatabaseName());
    }
    
    @Test
    void assertClose() {
        contextManager.close();
        verify(metaDataContexts.getMetaData()).close();
    }
    
}
