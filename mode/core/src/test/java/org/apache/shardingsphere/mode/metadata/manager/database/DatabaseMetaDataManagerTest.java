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

import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.config.props.ConfigurationProperties;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.resource.ResourceMetaData;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereColumn;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereView;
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
import java.util.stream.Collectors;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(AutoMockExtension.class)
@StaticMockSettings(TableRefreshUtils.class)
class DatabaseMetaDataManagerTest {
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "FIXTURE");
    
    private final ShardingSphereSchema schema = createSchema("foo_schema");
    
    private final ShardingSphereDatabase database = spy(new ShardingSphereDatabase("foo_db", databaseType, mock(ResourceMetaData.class), new RuleMetaData(Collections.emptyList()),
            Collections.singleton(schema), new ConfigurationProperties(new Properties())));
    
    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private MetaDataContexts metaDataContexts;
    
    @Mock
    private GlobalRule globalRule;
    
    private DatabaseMetaDataManager databaseMetaDataManager;
    
    @BeforeEach
    void setUp() {
        lenient().when(metaDataContexts.getMetaData().containsDatabase("foo_db")).thenReturn(true);
        lenient().when(metaDataContexts.getMetaData().getDatabase("foo_db")).thenReturn(database);
        lenient().when(metaDataContexts.getMetaData().getAllDatabases()).thenReturn(Collections.singleton(database));
        lenient().when(metaDataContexts.getMetaData().getGlobalRuleMetaData().getRules()).thenReturn(Collections.singleton(globalRule));
        databaseMetaDataManager = new DatabaseMetaDataManager(metaDataContexts, mock(MetaDataPersistFacade.class));
    }
    
    @Test
    void assertAddDatabaseWithProtocolType() {
        DatabaseType newDatabaseType = TypedSPILoader.getService(DatabaseType.class, "test");
        when(metaDataContexts.getMetaData().getProtocolType()).thenReturn(newDatabaseType);
        databaseMetaDataManager.addDatabase("test");
        verify(metaDataContexts.getMetaData()).addDatabase(eq("test"), eq(newDatabaseType), any());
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
        databaseMetaDataManager.addSchema("foo_db", "FOO_SCHEMA");
        assertThat(database.getAllSchemas().stream().map(ShardingSphereSchema::getName).collect(Collectors.toList()), containsInAnyOrder("foo_schema", "FOO_SCHEMA"));
    }
    
    @Test
    void assertAddExistedSchema() {
        databaseMetaDataManager.addSchema("foo_db", "foo_schema");
        verify(database, never()).addSchema(any(ShardingSphereSchema.class));
        verifyNoInteractions(globalRule);
    }
    
    @Test
    void assertDropSchemaWithNotExistedDatabase() {
        when(metaDataContexts.getMetaData().getDatabase("foo_db")).thenReturn(null);
        assertDoesNotThrow(() -> databaseMetaDataManager.dropSchema("foo_db", "foo_schema"));
        verifyNoInteractions(globalRule);
    }
    
    @Test
    void assertDropNotExistedSchema() {
        databaseMetaDataManager.dropSchema("foo_db", "FOO_SCHEMA");
        assertThat(database.getAllSchemas(), contains(schema));
        verifyNoInteractions(globalRule);
    }
    
    @Test
    void assertDropExistedSchema() {
        databaseMetaDataManager.dropSchema("foo_db", "foo_schema");
        assertTrue(database.getAllSchemas().isEmpty());
    }
    
    @Test
    void assertDropSchemaWithCaseDistinctNames() {
        database.addSchema(new ShardingSphereSchema("FOO_SCHEMA", databaseType));
        databaseMetaDataManager.dropSchema("foo_db", "FOO_SCHEMA");
        assertThat(database.getAllSchemas(), contains(schema));
    }
    
    @Test
    void assertDropSchemaWithSingleTableRefreshRules() {
        when(TableRefreshUtils.isSingleTable("foo_tbl", database)).thenReturn(true);
        databaseMetaDataManager.dropSchema("foo_db", "foo_schema");
        verify(database).reloadRules();
    }
    
    @Test
    void assertRenameSchema() {
        databaseMetaDataManager.renameSchema("foo_db", "foo_schema", "bar_schema");
        verify(database).addSchema(any(ShardingSphereSchema.class));
        verify(database).dropSchema("foo_schema");
        verify(database).reloadRules();
    }
    
    @Test
    void assertAlterTableWithNotExistedSchema() {
        databaseMetaDataManager.alterTable("foo_db", "FOO_SCHEMA", new ShardingSphereTable("bar_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList()));
        assertFalse(schema.containsTable("bar_tbl"));
        verifyNoInteractions(globalRule);
    }
    
    @Test
    void assertAlterTable() {
        ShardingSphereSchema upperCaseSchema = createSchema("FOO_SCHEMA");
        database.addSchema(upperCaseSchema);
        ShardingSphereColumn toBeChangedColumn = new ShardingSphereColumn("foo_col", Types.VARCHAR, false, false, false, true, false, false);
        ShardingSphereTable toBeChangedTable = new ShardingSphereTable("foo_tbl", Collections.singleton(toBeChangedColumn), Collections.emptyList(), Collections.emptyList());
        databaseMetaDataManager.alterTable("foo_db", "FOO_SCHEMA", toBeChangedTable);
        assertFalse(schema.getTable("foo_tbl").containsColumn("foo_col"));
        ShardingSphereTable actualTable = upperCaseSchema.getTable("foo_tbl");
        assertThat(actualTable.getAllColumns().size(), is(1));
        assertTrue(actualTable.containsColumn("foo_col"));
    }
    
    @Test
    void assertAlterTableWithSingleTableReloadRules() {
        when(TableRefreshUtils.isSingleTable("foo_tbl", database)).thenReturn(true);
        databaseMetaDataManager.alterTable("foo_db", "foo_schema", new ShardingSphereTable("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList()));
        verify(database).reloadRules();
    }
    
    @Test
    void assertAlterViewWithSingleTableReloadRules() {
        when(TableRefreshUtils.isSingleTable("foo_view", database)).thenReturn(true);
        databaseMetaDataManager.alterView("foo_db", "foo_schema", new ShardingSphereView("foo_view", ""));
        verify(database).reloadRules();
    }
    
    @Test
    void assertAlterView() {
        ShardingSphereView toBeChangedView = new ShardingSphereView("foo_view", "SELECT `foo_view`.`foo_view`.`id` AS `id` FROM `foo_view`.`foo_view`");
        databaseMetaDataManager.alterView("foo_db", "foo_schema", toBeChangedView);
        ShardingSphereView actualView = schema.getView("foo_view");
        assertThat(actualView.getName(), is("foo_view"));
        assertThat(actualView.getViewDefinition(), is("SELECT `foo_view`.`foo_view`.`id` AS `id` FROM `foo_view`.`foo_view`"));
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
        assertFalse(schema.containsTable("foo_tbl"));
        verify(database).removeDataNode("foo_schema", "foo_tbl");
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
        assertFalse(schema.containsView("foo_view"));
        verify(database).removeDataNode("foo_schema", "foo_view");
    }
    
    @Test
    void assertDropViewWithCaseDistinctSchemas() {
        ShardingSphereSchema upperCaseSchema = createSchema("FOO_SCHEMA");
        database.addSchema(upperCaseSchema);
        databaseMetaDataManager.dropView("foo_db", "FOO_SCHEMA", "foo_view");
        assertTrue(schema.containsView("foo_view"));
        assertFalse(upperCaseSchema.containsView("foo_view"));
    }
    
    @Test
    void assertDropTableWithNotExistedSchema() {
        databaseMetaDataManager.dropTable("foo_db", "FOO_SCHEMA", "foo_tbl");
        assertTrue(schema.containsTable("foo_tbl"));
        verify(database, never()).removeDataNode("FOO_SCHEMA", "foo_tbl");
    }
    
    @Test
    void assertDropViewWithNotExistedSchema() {
        databaseMetaDataManager.dropView("foo_db", "FOO_SCHEMA", "foo_view");
        assertTrue(schema.containsView("foo_view"));
        verify(database, never()).removeDataNode("FOO_SCHEMA", "foo_view");
    }
    
    private ShardingSphereSchema createSchema(final String name) {
        ShardingSphereTable beforeChangedTable = new ShardingSphereTable("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSphereView beforeChangedView = new ShardingSphereView("foo_view", "");
        return new ShardingSphereSchema(name, databaseType, Collections.singleton(beforeChangedTable), Collections.singleton(beforeChangedView));
    }
}
