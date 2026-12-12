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

package org.apache.shardingsphere.mode.metadata.manager.database;

import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierCasePolicyFactory;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierCasePolicySet;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.config.props.ConfigurationProperties;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.resource.ResourceMetaData;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereColumn;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereView;
import org.apache.shardingsphere.infra.metadata.statistics.ShardingSphereStatistics;
import org.apache.shardingsphere.infra.rule.scope.GlobalRule;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.mode.metadata.MetaDataContexts;
import org.apache.shardingsphere.mode.metadata.persist.MetaDataPersistFacade;
import org.apache.shardingsphere.mode.metadata.refresher.util.TableRefreshUtils;
import org.apache.shardingsphere.test.infra.framework.extension.mock.AutoMockExtension;
import org.apache.shardingsphere.test.infra.framework.extension.mock.StaticMockSettings;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
import org.mockito.Mock;

import java.sql.Types;
import java.util.Collections;
import java.util.Properties;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(AutoMockExtension.class)
@StaticMockSettings(TableRefreshUtils.class)
class DatabaseMetaDataManagerTest {
    
    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private MetaDataContexts metaDataContexts;
    
    @Mock
    private GlobalRule globalRule;
    
    private DatabaseMetaDataManager databaseMetaDataManager;
    
    @BeforeEach
    void setUp() {
        ShardingSphereDatabase database = mockDatabase();
        lenient().when(metaDataContexts.getMetaData().containsDatabase("foo_db")).thenReturn(true);
        lenient().when(metaDataContexts.getMetaData().getDatabase("foo_db")).thenReturn(database);
        lenient().when(metaDataContexts.getMetaData().getAllDatabases()).thenReturn(Collections.singleton(database));
        lenient().when(metaDataContexts.getMetaData().getGlobalRuleMetaData().getRules()).thenReturn(Collections.singleton(globalRule));
        databaseMetaDataManager = new DatabaseMetaDataManager(metaDataContexts, mock(MetaDataPersistFacade.class));
    }
    
    private ShardingSphereDatabase mockDatabase() {
        ShardingSphereDatabase result = mock(ShardingSphereDatabase.class);
        lenient().when(result.getName()).thenReturn("foo_db");
        lenient().when(result.getProtocolType()).thenReturn(TypedSPILoader.getService(DatabaseType.class, "FIXTURE"));
        lenient().when(result.getSchemaByActualName("foo_schema")).thenReturn(createToBeAlteredSchema());
        return result;
    }
    
    @Test
    void assertAddNotExistedDatabase() {
        databaseMetaDataManager.addDatabase("new_db");
        verify(metaDataContexts.getMetaData()).addDatabase(eq("new_db"), any(DatabaseType.class), any(ConfigurationProperties.class));
    }
    
    @Test
    void assertAddExistedDatabase() {
        when(metaDataContexts.getMetaData().containsDatabase("foo_db")).thenReturn(true);
        databaseMetaDataManager.addDatabase("foo_db");
        verify(metaDataContexts.getMetaData(), never()).addDatabase(eq("foo_db"), any(DatabaseType.class), any(ConfigurationProperties.class));
    }
    
    @Test
    void assertDropExistedDatabase() {
        when(metaDataContexts.getMetaData().getDatabase("foo_db").getName()).thenReturn("foo_db");
        when(metaDataContexts.getMetaData().containsDatabase("foo_db")).thenReturn(true);
        databaseMetaDataManager.dropDatabase("foo_db");
        verify(metaDataContexts.getMetaData()).dropDatabase("foo_db");
    }
    
    @Test
    void assertDropNotExistedDatabase() {
        databaseMetaDataManager.dropDatabase("not_existed_db");
        verify(metaDataContexts.getMetaData(), never()).dropDatabase("not_existed_db");
    }
    
    @Test
    void assertAddNotExistedSchema() {
        databaseMetaDataManager.addSchema("foo_db", "bar_schema");
        verify(metaDataContexts.getMetaData().getDatabase("foo_db")).addSchema(any(ShardingSphereSchema.class));
    }
    
    @Test
    void assertAddExistedSchema() {
        databaseMetaDataManager.addSchema("foo_db", "foo_schema");
        verify(metaDataContexts.getMetaData().getDatabase("foo_db"), never()).addSchema(any(ShardingSphereSchema.class));
    }
    
    @Test
    void assertDropSchemaWithNotExistedDatabase() {
        when(metaDataContexts.getMetaData().getDatabase("foo_db")).thenReturn(null);
        assertDoesNotThrow(() -> databaseMetaDataManager.dropSchema("foo_db", "foo_schema"));
        verifyNoInteractions(globalRule);
    }
    
    @Test
    void assertDropNotExistedSchema() {
        databaseMetaDataManager.dropSchema("foo_db", "bar_schema");
        verify(metaDataContexts.getMetaData().getDatabase("foo_db"), never()).dropSchema(anyString());
    }
    
    @Test
    void assertDropExistedSchema() {
        databaseMetaDataManager.dropSchema("foo_db", "foo_schema");
        verify(metaDataContexts.getMetaData().getDatabase("foo_db")).dropSchema("foo_schema");
    }
    
    @Test
    void assertDropExistedSchemaShouldNotNPEAfterSchemaDropped() {
        DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "FIXTURE");
        ShardingSphereSchema schema = new ShardingSphereSchema("foo_schema", databaseType);
        ShardingSphereDatabase realDatabase = new ShardingSphereDatabase("foo_db", databaseType, mock(ResourceMetaData.class),
                new RuleMetaData(Collections.emptyList()), Collections.singleton(schema), new ConfigurationProperties(new Properties()));
        when(metaDataContexts.getMetaData().getDatabase("foo_db")).thenReturn(realDatabase);
        assertDoesNotThrow(() -> databaseMetaDataManager.dropSchema("foo_db", "foo_schema"));
    }
    
    @Test
    void assertRefreshWithCaseDistinctSchemas() {
        DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "PostgreSQL");
        ShardingSphereTable table = new ShardingSphereTable("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSphereSchema schema = new ShardingSphereSchema("Foo_Schema", databaseType, Collections.singleton(table), Collections.emptyList());
        ShardingSphereSchema otherSchema = new ShardingSphereSchema("foo_schema", databaseType);
        ShardingSphereDatabase database = new ShardingSphereDatabase("foo_db", databaseType, new ResourceMetaData(Collections.emptyMap()),
                new RuleMetaData(Collections.emptyList()), Collections.emptyList(), new ConfigurationProperties(new Properties()));
        IdentifierCasePolicySet policies = IdentifierCasePolicyFactory.newLowerCasePolicySet();
        database.getIdentifierContext().refresh(policies, policies, policies, false);
        database.addSchema(schema);
        database.addSchema(otherSchema);
        when(metaDataContexts.getMetaData().getDatabase("foo_db")).thenReturn(database);
        ShardingSphereColumn column = new ShardingSphereColumn("foo_col", Types.INTEGER, false, false, false, true, false, true);
        ShardingSphereTable changedTable = new ShardingSphereTable("foo_tbl", Collections.singleton(column), Collections.emptyList(), Collections.emptyList());
        databaseMetaDataManager.alterTable("foo_db", "Foo_Schema", changedTable);
        assertTrue(table.isBindingInvalidated());
        assertTrue(otherSchema.isEmpty());
        databaseMetaDataManager.dropTable("foo_db", "Foo_Schema", "foo_tbl");
        assertTrue(changedTable.isBindingInvalidated());
        assertTrue(schema.isEmpty());
        databaseMetaDataManager.dropSchema("foo_db", "Foo_Schema");
        assertThat(database.getAllSchemas().size(), is(1));
        assertTrue(database.containsSchema("foo_schema"));
    }
    
    @Test
    void assertDropSchemaWithSingleTableRefreshRules() {
        ShardingSphereSchema schema = mock(ShardingSphereSchema.class);
        ShardingSphereTable singleTable = new ShardingSphereTable("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        when(schema.getAllTables()).thenReturn(Collections.singleton(singleTable));
        when(metaDataContexts.getMetaData().getDatabase("foo_db").getSchemaByActualName("foo_schema")).thenReturn(schema);
        when(TableRefreshUtils.isSingleTable("foo_tbl", metaDataContexts.getMetaData().getDatabase("foo_db"))).thenReturn(true);
        databaseMetaDataManager.dropSchema("foo_db", "foo_schema");
        verify(metaDataContexts.getMetaData().getDatabase("foo_db")).reloadRules();
    }
    
    @Test
    void assertRenameSchema() {
        ShardingSphereSchema schema = createToBeAlteredSchema();
        when(metaDataContexts.getMetaData().getDatabase("foo_db").getSchemaByActualName("foo_schema")).thenReturn(schema);
        databaseMetaDataManager.renameSchema("foo_db", "foo_schema", "bar_schema");
        verify(metaDataContexts.getMetaData().getDatabase("foo_db")).addSchema(any(ShardingSphereSchema.class));
        verify(metaDataContexts.getMetaData().getDatabase("foo_db")).dropSchema("foo_schema");
        verify(metaDataContexts.getMetaData().getDatabase("foo_db")).reloadRules();
    }
    
    @Test
    void assertAlterTableWithNotExistedSchema() {
        databaseMetaDataManager.alterTable("foo_db", "bar_schema", mock());
        verifyNoInteractions(globalRule);
    }
    
    @Test
    void assertAlterTable() {
        ShardingSphereSchema toBeAlteredSchema = createToBeAlteredSchema();
        when(metaDataContexts.getMetaData().getDatabase("foo_db").getSchemaByActualName("foo_schema")).thenReturn(toBeAlteredSchema);
        ShardingSphereColumn toBeChangedColumn = new ShardingSphereColumn("foo_col", Types.VARCHAR, false, false, false, true, false, false);
        ShardingSphereTable toBeChangedTable = new ShardingSphereTable("foo_tbl", Collections.singleton(toBeChangedColumn), Collections.emptyList(), Collections.emptyList());
        databaseMetaDataManager.alterTable("foo_db", "foo_schema", toBeChangedTable);
        ShardingSphereTable table = metaDataContexts.getMetaData().getDatabase("foo_db").getSchemaByActualName("foo_schema").getTable("foo_tbl");
        assertThat(table.getAllColumns().size(), is(1));
        assertTrue(table.containsColumn("foo_col"));
    }
    
    @Test
    void assertAlterTableWithSingleTableReloadRules() {
        ShardingSphereSchema toBeAlteredSchema = createToBeAlteredSchema();
        when(metaDataContexts.getMetaData().getDatabase("foo_db").getSchemaByActualName("foo_schema")).thenReturn(toBeAlteredSchema);
        when(TableRefreshUtils.isSingleTable("foo_tbl", metaDataContexts.getMetaData().getDatabase("foo_db"))).thenReturn(true);
        databaseMetaDataManager.alterTable("foo_db", "foo_schema", new ShardingSphereTable("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList()));
        verify(metaDataContexts.getMetaData().getDatabase("foo_db")).reloadRules();
    }
    
    @Test
    void assertAlterViewWithSingleTableReloadRules() {
        ShardingSphereSchema toBeAlteredSchema = createToBeAlteredSchema();
        when(metaDataContexts.getMetaData().getDatabase("foo_db").getSchemaByActualName("foo_schema")).thenReturn(toBeAlteredSchema);
        when(TableRefreshUtils.isSingleTable("foo_view", metaDataContexts.getMetaData().getDatabase("foo_db"))).thenReturn(true);
        databaseMetaDataManager.alterView("foo_db", "foo_schema", new ShardingSphereView("foo_view", ""));
        verify(metaDataContexts.getMetaData().getDatabase("foo_db")).reloadRules();
    }
    
    @Test
    void assertAlterView() {
        ShardingSphereSchema toBeAlteredSchema = createToBeAlteredSchema();
        when(metaDataContexts.getMetaData().getDatabase("foo_db").getSchemaByActualName("foo_schema")).thenReturn(toBeAlteredSchema);
        ShardingSphereView toBeChangedView = new ShardingSphereView("foo_view", "SELECT `foo_view`.`foo_view`.`id` AS `id` FROM `foo_view`.`foo_view`");
        databaseMetaDataManager.alterView("foo_db", "foo_schema", toBeChangedView);
        ShardingSphereView view = metaDataContexts.getMetaData().getDatabase("foo_db").getSchemaByActualName("foo_schema").getView("foo_view");
        assertThat(view.getName(), is("foo_view"));
        assertThat(view.getViewDefinition(), is("SELECT `foo_view`.`foo_view`.`id` AS `id` FROM `foo_view`.`foo_view`"));
    }
    
    @Test
    void assertDropTableWithNotExistedDatabase() {
        when(metaDataContexts.getMetaData().getDatabase("foo_db")).thenReturn(null);
        assertDoesNotThrow(() -> databaseMetaDataManager.dropTable("foo_db", "foo_schema", "foo_tbl"));
        verifyNoInteractions(globalRule);
    }
    
    @Test
    void assertDropTable() {
        databaseMetaDataManager.dropTable("foo_db", "foo_schema", "foo_tbl");
        assertFalse(metaDataContexts.getMetaData().getDatabase("foo_db").getSchemaByActualName("foo_schema").containsTable("foo_tbl"));
        verify(metaDataContexts.getMetaData().getDatabase("foo_db")).removeDataNode("foo_schema", "foo_tbl");
    }
    
    @Test
    void assertDropViewWithNotExistedDatabase() {
        when(metaDataContexts.getMetaData().getDatabase("foo_db")).thenReturn(null);
        assertDoesNotThrow(() -> databaseMetaDataManager.dropView("foo_db", "foo_schema", "foo_view"));
        verifyNoInteractions(globalRule);
    }
    
    @Test
    void assertDropView() {
        databaseMetaDataManager.dropView("foo_db", "foo_schema", "foo_view");
        assertFalse(metaDataContexts.getMetaData().getDatabase("foo_db").getSchemaByActualName("foo_schema").containsView("foo_view"));
        verify(metaDataContexts.getMetaData().getDatabase("foo_db")).removeDataNode("foo_schema", "foo_view");
    }
    
    @Test
    void assertDropTableWithNotExistedSchema() {
        when(metaDataContexts.getMetaData().getDatabase("foo_db").getSchemaByActualName("foo_schema")).thenReturn(null);
        databaseMetaDataManager.dropTable("foo_db", "foo_schema", "foo_tbl");
        verifyNoInteractions(globalRule);
    }
    
    @Test
    void assertDropViewWithNotExistedSchema() {
        when(metaDataContexts.getMetaData().getDatabase("foo_db").getSchemaByActualName("foo_schema")).thenReturn(null);
        databaseMetaDataManager.dropView("foo_db", "foo_schema", "foo_view");
        verifyNoInteractions(globalRule);
    }
    
    private ShardingSphereSchema createToBeAlteredSchema() {
        ShardingSphereTable beforeChangedTable = new ShardingSphereTable("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSphereView beforeChangedView = new ShardingSphereView("foo_view", "");
        return new ShardingSphereSchema("foo_schema", mock(DatabaseType.class), Collections.singleton(beforeChangedTable), Collections.singleton(beforeChangedView));
    }
    
    @Test
    void assertRenameSchemaWithPreparedBindings() {
        DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "FIXTURE");
        ShardingSphereTable previousTable = new ShardingSphereTable("foo_tbl",
                Collections.singleton(new ShardingSphereColumn("foo_col", Types.INTEGER, false, false, false, true, false, true)), Collections.emptyList(), Collections.emptyList());
        ShardingSphereSchema schema = new ShardingSphereSchema("foo_schema", databaseType, Collections.singleton(previousTable), Collections.emptyList());
        ShardingSphereDatabase database = new ShardingSphereDatabase("foo_db", databaseType, new ResourceMetaData(Collections.emptyMap()),
                new RuleMetaData(Collections.emptyList()), Collections.singleton(schema), new ConfigurationProperties(new Properties()));
        ShardingSphereMetaData metaData = new ShardingSphereMetaData(Collections.singleton(database),
                new ResourceMetaData(Collections.emptyMap()), new RuleMetaData(Collections.emptyList()), new ConfigurationProperties(new Properties()));
        DatabaseMetaDataManager manager = new DatabaseMetaDataManager(new MetaDataContexts(metaData, new ShardingSphereStatistics()), mock(MetaDataPersistFacade.class));
        manager.renameSchema("foo_db", "foo_schema", "bar_schema");
        assertTrue(previousTable.isBindingInvalidated());
        assertFalse(database.getSchema("bar_schema").getTable("foo_tbl").isBindingInvalidated());
        assertFalse(database.containsSchema("foo_schema"));
        assertThat(database.getSchema("bar_schema").getVisibleColumnNames("foo_tbl"), is(Collections.singletonList("foo_col")));
    }
}
