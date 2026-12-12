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

package org.apache.shardingsphere.infra.metadata;

import com.google.common.collect.ImmutableMap;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.config.props.ConfigurationProperties;
import org.apache.shardingsphere.infra.datasource.pool.props.domain.DataSourcePoolProperties;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabaseFactory;
import org.apache.shardingsphere.infra.metadata.database.resource.ResourceMetaData;
import org.apache.shardingsphere.infra.metadata.database.resource.node.StorageNode;
import org.apache.shardingsphere.infra.metadata.database.resource.unit.StorageUnit;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.apache.shardingsphere.infra.rule.ShardingSphereRule;
import org.apache.shardingsphere.infra.rule.attribute.RuleAttributes;
import org.apache.shardingsphere.infra.rule.attribute.datasource.StaticDataSourceRuleAttribute;
import org.apache.shardingsphere.infra.rule.scope.GlobalRule;
import org.apache.shardingsphere.infra.rule.scope.GlobalRule.GlobalRuleChangedType;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.test.infra.fixture.jdbc.MockedDataSource;
import org.apache.shardingsphere.test.infra.framework.extension.mock.AutoMockExtension;
import org.apache.shardingsphere.test.infra.framework.extension.mock.StaticMockSettings;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import javax.sql.DataSource;
import java.util.Arrays;
import java.util.Collections;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

@ExtendWith(AutoMockExtension.class)
@StaticMockSettings(ShardingSphereDatabaseFactory.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ShardingSphereMetaDataTest {
    
    private final DatabaseType postgreSQLDatabaseType = TypedSPILoader.getService(DatabaseType.class, "PostgreSQL");
    
    private final DatabaseType oracleDatabaseType = TypedSPILoader.getService(DatabaseType.class, "Oracle");
    
    @SuppressWarnings("resource")
    @Test
    void assertAddDatabase() {
        GlobalRule globalRule = mock(GlobalRule.class);
        ShardingSphereDatabase database = mockDatabase(mock(ResourceMetaData.class, RETURNS_DEEP_STUBS), new MockedDataSource(), globalRule);
        DatabaseType databaseType = database.getProtocolType();
        ConfigurationProperties configProps = new ConfigurationProperties(new Properties());
        when(ShardingSphereDatabaseFactory.create("foo_db", databaseType, configProps)).thenReturn(database);
        ShardingSphereMetaData metaData = new ShardingSphereMetaData(Collections.singleton(database), mock(ResourceMetaData.class), new RuleMetaData(Collections.singleton(globalRule)), configProps);
        metaData.addDatabase("foo_db", databaseType, configProps);
        assertThat(metaData.getDatabase("foo_db"), is(database));
    }
    
    @Test
    void assertAddDatabaseWithInsensitiveLookup() {
        ConfigurationProperties configProps = new ConfigurationProperties(new Properties());
        ShardingSphereDatabase database = mockDatabase("foo_db", postgreSQLDatabaseType);
        when(ShardingSphereDatabaseFactory.create("foo_db", postgreSQLDatabaseType, configProps)).thenReturn(database);
        ShardingSphereMetaData metaData = createMetaData(postgreSQLDatabaseType);
        metaData.addDatabase("foo_db", postgreSQLDatabaseType, configProps);
        assertTrue(metaData.containsDatabase("FOO_DB"));
    }
    
    @Test
    void assertDropDatabase() {
        ResourceMetaData resourceMetaData = mock(ResourceMetaData.class, RETURNS_DEEP_STUBS);
        GlobalRule globalRule = mock(GlobalRule.class);
        MockedDataSource dataSource = new MockedDataSource();
        StaticDataSourceRuleAttribute staticDataSourceRuleAttribute = mock(StaticDataSourceRuleAttribute.class);
        ShardingSphereRule databaseRule1 = mock(ShardingSphereRule.class);
        when(databaseRule1.getAttributes()).thenReturn(new RuleAttributes(staticDataSourceRuleAttribute));
        ShardingSphereRule databaseRule2 = mock(ShardingSphereRule.class, withSettings().extraInterfaces(AutoCloseable.class));
        when(databaseRule2.getAttributes()).thenReturn(new RuleAttributes());
        ShardingSphereMetaData metaData = new ShardingSphereMetaData(Collections.singleton(mockDatabase(resourceMetaData, dataSource, databaseRule1, databaseRule2)),
                mock(ResourceMetaData.class), new RuleMetaData(Collections.singleton(globalRule)), new ConfigurationProperties(new Properties()));
        metaData.dropDatabase("foo_db");
        assertTrue(metaData.getAllDatabases().isEmpty());
        Awaitility.await().pollDelay(10L, TimeUnit.MILLISECONDS).until(dataSource::isClosed);
        assertTrue(dataSource.isClosed());
        verify(globalRule).refresh(metaData.getAllDatabases(), GlobalRuleChangedType.DATABASE_CHANGED);
        verify(staticDataSourceRuleAttribute).cleanStorageNodeDataSources();
    }
    
    @Test
    void assertDropDatabaseWithInsensitiveLookup() {
        ShardingSphereMetaData metaData = createMetaData(postgreSQLDatabaseType, mockDatabase("foo_db", postgreSQLDatabaseType));
        metaData.dropDatabase("FOO_DB");
        assertFalse(metaData.containsDatabase("foo_db"));
    }
    
    @SuppressWarnings("resource")
    @Test
    void assertContainsDatabase() {
        ShardingSphereRule globalRule = mock(ShardingSphereRule.class);
        ShardingSphereDatabase database = mockDatabase(mock(ResourceMetaData.class, RETURNS_DEEP_STUBS), new MockedDataSource(), globalRule);
        ConfigurationProperties configProps = new ConfigurationProperties(new Properties());
        ShardingSphereMetaData metaData = new ShardingSphereMetaData(Collections.singleton(database), mock(ResourceMetaData.class), new RuleMetaData(Collections.singleton(globalRule)), configProps);
        assertTrue(metaData.containsDatabase("foo_db"));
    }
    
    @Test
    void assertContainsDatabaseWithInsensitiveLookup() {
        assertTrue(createMetaData(postgreSQLDatabaseType, mockDatabase("foo_db", postgreSQLDatabaseType)).containsDatabase("FOO_DB"));
    }
    
    @Test
    void assertContainsDatabaseWithOracleRule() {
        assertTrue(createMetaData(oracleDatabaseType, mockDatabase("FOO_DB", oracleDatabaseType)).containsDatabase("foo_db"));
    }
    
    @Test
    void assertContainsLowerCaseLogicalDatabaseWithOracleProtocol() {
        assertTrue(createMetaData(oracleDatabaseType, mockDatabase("foo_db", oracleDatabaseType)).containsDatabase("FOO_DB"));
    }
    
    @SuppressWarnings("resource")
    @Test
    void assertGetAllDatabases() {
        ShardingSphereRule globalRule = mock(ShardingSphereRule.class);
        ShardingSphereDatabase database = mockDatabase(mock(ResourceMetaData.class, RETURNS_DEEP_STUBS), new MockedDataSource(), globalRule);
        ShardingSphereMetaData metaData = new ShardingSphereMetaData(Collections.singleton(database),
                mock(ResourceMetaData.class), new RuleMetaData(Collections.singleton(globalRule)), new ConfigurationProperties(new Properties()));
        assertThat(metaData.getAllDatabases().size(), is(1));
        assertTrue(metaData.getAllDatabases().contains(database));
    }
    
    @SuppressWarnings("resource")
    @Test
    void assertNotContainsDatabase() {
        ShardingSphereMetaData metaData = new ShardingSphereMetaData(Collections.emptyList(), new ResourceMetaData(Collections.emptyMap()),
                new RuleMetaData(Collections.emptyList()), new ConfigurationProperties(new Properties()));
        assertFalse(metaData.containsDatabase("foo_db"));
    }
    
    @SuppressWarnings("resource")
    @Test
    void assertGetDatabase() {
        ShardingSphereRule globalRule = mock(ShardingSphereRule.class);
        ShardingSphereDatabase database = mockDatabase(mock(ResourceMetaData.class, RETURNS_DEEP_STUBS), new MockedDataSource(), globalRule);
        ConfigurationProperties configProps = new ConfigurationProperties(new Properties());
        ShardingSphereMetaData metaData = new ShardingSphereMetaData(Collections.singleton(database), mock(ResourceMetaData.class), new RuleMetaData(Collections.singleton(globalRule)), configProps);
        assertThat(metaData.getDatabase("foo_db"), is(database));
    }
    
    @Test
    void assertGetDatabaseWithInsensitiveLookup() {
        ShardingSphereDatabase database = mockDatabase("foo_db", postgreSQLDatabaseType);
        assertThat(createMetaData(postgreSQLDatabaseType, database).getDatabase("FOO_DB"), is(database));
    }
    
    @Test
    void assertGetDatabaseWithOracleRule() {
        ShardingSphereDatabase database = mockDatabase("FOO_DB", oracleDatabaseType);
        assertThat(createMetaData(oracleDatabaseType, database).getDatabase("foo_db"), is(database));
    }
    
    @Test
    void assertGetLowerCaseLogicalDatabaseWithOracleProtocol() {
        ShardingSphereDatabase database = mockDatabase("foo_db", oracleDatabaseType);
        assertThat(createMetaData(oracleDatabaseType, database).getDatabase("FOO_DB"), is(database));
    }
    
    @SuppressWarnings("resource")
    @Test
    void assertPutDatabase() {
        ShardingSphereMetaData metaData = new ShardingSphereMetaData(Collections.emptyList(), new ResourceMetaData(Collections.emptyMap()),
                new RuleMetaData(Collections.emptyList()), new ConfigurationProperties(new Properties()));
        ShardingSphereDatabase database = mockDatabase(mock(), new MockedDataSource(), mock(ShardingSphereRule.class));
        metaData.putDatabase(database);
        assertThat(metaData.getDatabase("foo_db"), is(database));
    }
    
    @Test
    void assertPutDatabaseWithInsensitiveLookup() {
        ShardingSphereMetaData metaData = createMetaData(postgreSQLDatabaseType);
        ShardingSphereDatabase database = mockDatabase("foo_db", postgreSQLDatabaseType);
        metaData.putDatabase(database);
        assertThat(metaData.getDatabase("FOO_DB"), is(database));
    }
    
    @Test
    void assertLegacyConstructorUsesInsensitiveLookup() {
        ShardingSphereMetaData metaData = new ShardingSphereMetaData(Collections.singleton(mockDatabase("foo_db", postgreSQLDatabaseType)),
                new ResourceMetaData(Collections.emptyMap()), new RuleMetaData(Collections.emptyList()), new ConfigurationProperties(new Properties()));
        assertTrue(metaData.containsDatabase("FOO_DB"));
    }
    
    @Test
    void assertCloseClosesAllRules() throws Exception {
        GlobalRule closableGlobalRule = mock(GlobalRule.class, withSettings().extraInterfaces(AutoCloseable.class));
        MockedDataSource dataSource = new MockedDataSource();
        ShardingSphereDatabase database = mockDatabase(mock(ResourceMetaData.class), dataSource, mock(ShardingSphereRule.class));
        ShardingSphereMetaData metaData = new ShardingSphereMetaData(
                Collections.singleton(database), mock(), new RuleMetaData(Collections.singleton(closableGlobalRule)), new ConfigurationProperties(new Properties()));
        metaData.close();
        verify((AutoCloseable) closableGlobalRule).close();
    }
    
    private ShardingSphereMetaData createMetaData(final DatabaseType databaseType, final ShardingSphereDatabase database) {
        return new ShardingSphereMetaData(Collections.singleton(database),
                new ResourceMetaData(Collections.emptyMap()), new RuleMetaData(Collections.emptyList()), new ConfigurationProperties(new Properties()), databaseType);
    }
    
    private ShardingSphereMetaData createMetaData(final DatabaseType databaseType) {
        return new ShardingSphereMetaData(Collections.emptyList(),
                new ResourceMetaData(Collections.emptyMap()), new RuleMetaData(Collections.emptyList()), new ConfigurationProperties(new Properties()), databaseType);
    }
    
    private ShardingSphereDatabase mockDatabase(final String databaseName, final DatabaseType databaseType) {
        ShardingSphereDatabase result = mock(ShardingSphereDatabase.class);
        when(result.getName()).thenReturn(databaseName);
        when(result.getProtocolType()).thenReturn(databaseType);
        when(result.getRuleMetaData()).thenReturn(new RuleMetaData(Collections.emptyList()));
        return result;
    }
    
    private ShardingSphereDatabase mockDatabase(final ResourceMetaData resourceMetaData, final DataSource dataSource, final ShardingSphereRule... rules) {
        ShardingSphereDatabase result = mock(ShardingSphereDatabase.class);
        when(result.getName()).thenReturn("foo_db");
        when(result.getResourceMetaData()).thenReturn(resourceMetaData);
        DataSourcePoolProperties dataSourcePoolProps = mock(DataSourcePoolProperties.class, RETURNS_DEEP_STUBS);
        when(dataSourcePoolProps.getConnectionPropertySynonyms().getStandardProperties()).thenReturn(ImmutableMap.of("url", "jdbc:mock://127.0.0.1/foo_ds", "username", "test"));
        StorageUnit storageUnit = new StorageUnit(mock(StorageNode.class), dataSourcePoolProps, dataSource);
        when(result.getResourceMetaData().getStorageUnits()).thenReturn(Collections.singletonMap("foo_db", storageUnit));
        when(result.getRuleMetaData()).thenReturn(new RuleMetaData(Arrays.asList(rules)));
        when(result.getProtocolType()).thenReturn(storageUnit.getStorageType());
        return result;
    }
    
    @Test
    void assertPutDatabaseWithUnchangedTable() {
        ShardingSphereTable previousTable = new ShardingSphereTable("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSphereMetaData metaData = createMetaData(postgreSQLDatabaseType, createBindingDatabase("foo_db", previousTable));
        ShardingSphereTable equivalentTable = new ShardingSphereTable("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        metaData.putDatabase(createBindingDatabase("foo_db", equivalentTable));
        assertFalse(previousTable.isBindingInvalidated());
        metaData.getDatabase("foo_db").dropSchema("foo_schema");
        assertTrue(previousTable.isBindingInvalidated());
    }
    
    private ShardingSphereDatabase createBindingDatabase(final String databaseName, final ShardingSphereTable table) {
        return new ShardingSphereDatabase(databaseName, postgreSQLDatabaseType, new ResourceMetaData(Collections.emptyMap()), new RuleMetaData(Collections.emptyList()),
                Collections.singleton(new ShardingSphereSchema("foo_schema", postgreSQLDatabaseType, Collections.singleton(table), Collections.emptyList())),
                new ConfigurationProperties(new Properties()));
    }
    
    @Test
    void assertPutDatabaseWithCaseDistinctNames() {
        ShardingSphereTable table = new ShardingSphereTable("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSphereMetaData metaData = createMetaData(postgreSQLDatabaseType, createBindingDatabase("foo_db", table));
        metaData.putDatabase(createBindingDatabase("Foo_Db", new ShardingSphereTable("bar_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList())));
        assertThat(metaData.getAllDatabases().size(), is(2));
        assertFalse(table.isBindingInvalidated());
    }
    
    @Test
    void assertDropDatabaseWithBindings() {
        ShardingSphereTable table = new ShardingSphereTable("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSphereTable unrelatedTable = new ShardingSphereTable("bar_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSphereMetaData metaData = new ShardingSphereMetaData(Arrays.asList(createBindingDatabase("foo_db", table), createBindingDatabase("bar_db", unrelatedTable)),
                new ResourceMetaData(Collections.emptyMap()), new RuleMetaData(Collections.emptyList()), new ConfigurationProperties(new Properties()));
        metaData.dropDatabase("FOO_DB");
        assertTrue(table.isBindingInvalidated());
        assertFalse(unrelatedTable.isBindingInvalidated());
    }
    
    @Test
    void assertInheritBindingsWithRemovedDatabase() {
        ShardingSphereTable table = new ShardingSphereTable("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSphereMetaData previousMetaData = createMetaData(postgreSQLDatabaseType, createBindingDatabase("foo_db", table));
        ShardingSphereMetaData metaData = createMetaData(postgreSQLDatabaseType);
        metaData.inheritBindings(previousMetaData);
        assertTrue(table.isBindingInvalidated());
    }
    
    @Test
    void assertInheritBindingsWithSameMetaData() {
        ShardingSphereTable table = new ShardingSphereTable("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSphereMetaData metaData = createMetaData(postgreSQLDatabaseType, createBindingDatabase("foo_db", table));
        metaData.inheritBindings(metaData);
        assertFalse(table.isBindingInvalidated());
    }
    
    @Test
    void assertCopyIfBindingsInvalidatedPreservesUnchangedDatabases() {
        ShardingSphereTable table = new ShardingSphereTable("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSphereDatabase database = createBindingDatabase("foo_db", table);
        ShardingSphereTable unrelatedTable = new ShardingSphereTable("bar_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSphereDatabase unrelatedDatabase = createBindingDatabase("bar_db", unrelatedTable);
        ShardingSphereMetaData metaData = new ShardingSphereMetaData(Arrays.asList(database, unrelatedDatabase),
                new ResourceMetaData(Collections.emptyMap()), new RuleMetaData(Collections.emptyList()), new ConfigurationProperties(new Properties()), postgreSQLDatabaseType);
        assertThat(metaData.copyIfBindingsInvalidated(), sameInstance(metaData));
        database.invalidateBindings();
        ShardingSphereMetaData actual = metaData.copyIfBindingsInvalidated();
        assertThat(actual.getDatabase("bar_db"), sameInstance(unrelatedDatabase));
        assertThat(database.getSchema("foo_schema").getTable("foo_tbl"), sameInstance(table));
        assertTrue(table.isBindingInvalidated());
        assertFalse(actual.getDatabase("foo_db").getSchema("foo_schema").getTable("foo_tbl").isBindingInvalidated());
        assertFalse(unrelatedTable.isBindingInvalidated());
    }
    
}
