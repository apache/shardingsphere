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

package org.apache.shardingsphere.infra.metadata.database;

import lombok.SneakyThrows;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierScope;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.config.props.ConfigurationProperties;
import org.apache.shardingsphere.infra.config.props.MetadataIdentifierCaseSensitivity;
import org.apache.shardingsphere.infra.config.props.temporary.TemporaryConfigurationPropertyKey;
import org.apache.shardingsphere.infra.config.rule.RuleConfiguration;
import org.apache.shardingsphere.infra.config.rule.decorator.RuleConfigurationDecorator;
import org.apache.shardingsphere.infra.datasource.pool.props.domain.DataSourcePoolProperties;
import org.apache.shardingsphere.infra.exception.kernel.metadata.resource.storageunit.MissingRequiredStorageUnitsException;
import org.apache.shardingsphere.infra.metadata.database.resource.ResourceMetaData;
import org.apache.shardingsphere.infra.metadata.database.resource.node.StorageNode;
import org.apache.shardingsphere.infra.metadata.database.resource.unit.StorageUnit;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereColumn;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.apache.shardingsphere.infra.metadata.identifier.DatabaseIdentifierContext;
import org.apache.shardingsphere.infra.rule.ShardingSphereRule;
import org.apache.shardingsphere.infra.rule.attribute.RuleAttributes;
import org.apache.shardingsphere.infra.rule.attribute.datanode.MutableDataNodeRuleAttribute;
import org.apache.shardingsphere.infra.rule.attribute.datasource.DataSourceMapperRuleAttribute;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.infra.util.props.PropertiesBuilder;
import org.apache.shardingsphere.infra.util.props.PropertiesBuilder.Property;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.apache.shardingsphere.test.infra.fixture.jdbc.MockedDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;
import org.mockito.internal.configuration.plugins.Plugins;

import javax.sql.DataSource;
import java.io.PrintWriter;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.Types;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.logging.Logger;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ShardingSphereDatabaseTest {
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "FIXTURE");
    
    private final DatabaseType postgreSQLDatabaseType = TypedSPILoader.getService(DatabaseType.class, "PostgreSQL");
    
    private final DatabaseType oracleDatabaseType = TypedSPILoader.getService(DatabaseType.class, "Oracle");
    
    private final DatabaseType mySQLDatabaseType = TypedSPILoader.getService(DatabaseType.class, "MySQL");
    
    @Test
    void assertGetAllSchemas() {
        ShardingSphereDatabase database = new ShardingSphereDatabase(
                "foo_db", databaseType, mock(ResourceMetaData.class), new RuleMetaData(Collections.emptyList()), Collections.singleton(new ShardingSphereSchema("foo_schema", databaseType)),
                new ConfigurationProperties(new Properties()));
        List<ShardingSphereSchema> actualSchemas = new LinkedList<>(database.getAllSchemas());
        assertThat(actualSchemas.size(), is(1));
        assertThat(actualSchemas.get(0).getName(), is("foo_schema"));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("containsSchemaArguments")
    void assertContainsSchema(final String name, final String schemaName, final boolean expectedContainsSchema) {
        ShardingSphereDatabase database = new ShardingSphereDatabase(
                "foo_db", databaseType, mock(ResourceMetaData.class), new RuleMetaData(Collections.emptyList()), Collections.singleton(new ShardingSphereSchema("foo_schema", databaseType)),
                new ConfigurationProperties(new Properties()));
        assertThat(database.containsSchema(schemaName), is(expectedContainsSchema));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("getSchemaArguments")
    void assertGetSchema(final String name, final String schemaName, final String expectedSchemaName) {
        ShardingSphereDatabase database = new ShardingSphereDatabase(
                "foo_db", databaseType, mock(ResourceMetaData.class), new RuleMetaData(Collections.emptyList()), Collections.singleton(new ShardingSphereSchema("foo_schema", databaseType)),
                new ConfigurationProperties(new Properties()));
        ShardingSphereSchema actualSchema = database.getSchema(schemaName);
        if (null == expectedSchemaName) {
            assertNull(actualSchema);
        } else {
            assertThat(actualSchema.getName(), is(expectedSchemaName));
        }
    }
    
    @Test
    void assertAddSchema() {
        ShardingSphereDatabase database = new ShardingSphereDatabase("foo_db", databaseType, mock(ResourceMetaData.class), new RuleMetaData(Collections.emptyList()), Collections.emptyList(),
                new ConfigurationProperties(new Properties()));
        ShardingSphereSchema schema = new ShardingSphereSchema("new_schema", databaseType);
        database.addSchema(schema);
        assertThat(database.getAllSchemas().size(), is(1));
        assertThat(database.getSchema("new_schema"), is(schema));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("dropSchemaArguments")
    void assertDropSchema(final String name, final String schemaName, final boolean expectedSchemaRetained) {
        ShardingSphereDatabase database = new ShardingSphereDatabase(
                "foo_db", databaseType, mock(ResourceMetaData.class), new RuleMetaData(Collections.emptyList()), Collections.singleton(new ShardingSphereSchema("foo_schema", databaseType)),
                new ConfigurationProperties(new Properties()));
        database.dropSchema(schemaName);
        assertThat(database.containsSchema("foo_schema"), is(expectedSchemaRetained));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("isCompleteArguments")
    void assertIsComplete(final String name, final ResourceMetaData resourceMetaData, final RuleMetaData ruleMetaData, final boolean expectedComplete) {
        ShardingSphereDatabase database = new ShardingSphereDatabase("foo_db", databaseType, resourceMetaData, ruleMetaData, Collections.emptyList(), new ConfigurationProperties(new Properties()));
        assertThat(database.isComplete(), is(expectedComplete));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("containsDataSourceArguments")
    void assertContainsDataSource(final String name, final ResourceMetaData resourceMetaData, final boolean expectedContainsDataSource) {
        ShardingSphereDatabase database = new ShardingSphereDatabase(
                "foo_db", databaseType, resourceMetaData, new RuleMetaData(Collections.singleton(mock(ShardingSphereRule.class))), Collections.emptyList(),
                new ConfigurationProperties(new Properties()));
        assertThat(database.containsDataSource(), is(expectedContainsDataSource));
    }
    
    @Test
    void assertReloadRules() {
        RuleConfiguration ruleConfig = mock(RuleConfiguration.class);
        MutableDataNodeRuleAttribute ruleAttribute = mock(MutableDataNodeRuleAttribute.class);
        ShardingSphereRule reloadedRule = mock(ShardingSphereRule.class);
        ShardingSphereRule mutableRule = createRule(ruleConfig, new RuleAttributes(ruleAttribute));
        ShardingSphereRule immutableRule = createRule(mock(RuleConfiguration.class), new RuleAttributes());
        when(ruleAttribute.reloadRule(eq(ruleConfig), eq("foo_db"), anyMap(), anyCollection())).thenReturn(reloadedRule);
        RuleMetaData ruleMetaData = new RuleMetaData(Arrays.asList(mutableRule, immutableRule));
        ShardingSphereDatabase database = new ShardingSphereDatabase(
                "foo_db", databaseType, new ResourceMetaData(Collections.singletonMap("ds", new MockedDataSource())), ruleMetaData, Collections.emptyList(),
                new ConfigurationProperties(new Properties()));
        RuleMetaData actualPreview = database.createReloadedRuleMetaData();
        assertTrue(actualPreview.getRules().contains(reloadedRule));
        assertThat(database.getRuleMetaData(), sameInstance(ruleMetaData));
        database.reloadRules();
        assertThat(database.getRuleMetaData(), not(sameInstance(ruleMetaData)));
        assertTrue(ruleMetaData.getRules().contains(mutableRule));
        Collection<ShardingSphereRule> actualRules = database.getRuleMetaData().getRules();
        assertThat(actualRules.size(), is(2));
        assertFalse(actualRules.contains(mutableRule));
        assertTrue(actualRules.contains(immutableRule));
        assertTrue(actualRules.contains(reloadedRule));
    }
    
    @Test
    void assertPutDataNode() {
        RuleMetaData original = mock(RuleMetaData.class);
        RuleMetaData updated = mock(RuleMetaData.class);
        when(original.copyAndPutDataNode("foo_ds", "foo_schema", "foo_tbl")).thenReturn(updated);
        ShardingSphereDatabase database = createDatabaseWithRuleMetaData(original);
        assertTrue(database.putDataNode("foo_ds", "foo_schema", "foo_tbl"));
        assertThat(database.getRuleMetaData(), sameInstance(updated));
    }
    
    @Test
    void assertPutDataNodeWhenUnchanged() {
        RuleMetaData original = mock(RuleMetaData.class);
        when(original.copyAndPutDataNode("foo_ds", "foo_schema", "foo_tbl")).thenReturn(original);
        ShardingSphereDatabase database = createDatabaseWithRuleMetaData(original);
        assertFalse(database.putDataNode("foo_ds", "foo_schema", "foo_tbl"));
        assertThat(database.getRuleMetaData(), sameInstance(original));
    }
    
    @Test
    void assertRemoveDataNode() {
        RuleMetaData original = mock(RuleMetaData.class);
        RuleMetaData updated = mock(RuleMetaData.class);
        when(original.copyAndRemoveDataNode("foo_schema", "foo_tbl")).thenReturn(updated);
        ShardingSphereDatabase database = createDatabaseWithRuleMetaData(original);
        assertTrue(database.removeDataNode("foo_schema", "foo_tbl"));
        assertThat(database.getRuleMetaData(), sameInstance(updated));
    }
    
    @Test
    void assertRemoveDataNodeWhenUnchanged() {
        RuleMetaData original = mock(RuleMetaData.class);
        when(original.copyAndRemoveDataNode("foo_schema", "foo_tbl")).thenReturn(original);
        ShardingSphereDatabase database = createDatabaseWithRuleMetaData(original);
        assertFalse(database.removeDataNode("foo_schema", "foo_tbl"));
        assertThat(database.getRuleMetaData(), sameInstance(original));
    }
    
    private ShardingSphereDatabase createDatabaseWithRuleMetaData(final RuleMetaData ruleMetaData) {
        return new ShardingSphereDatabase("foo_db", databaseType, mock(ResourceMetaData.class), ruleMetaData, Collections.emptyList(), new ConfigurationProperties(new Properties()));
    }
    
    @Test
    void assertReloadRulesWithoutMutableDataNodeRuleAttribute() {
        ShardingSphereRule rule = createRule(mock(RuleConfiguration.class), new RuleAttributes());
        ShardingSphereRule otherRule = createRule(mock(RuleConfiguration.class), new RuleAttributes());
        RuleMetaData ruleMetaData = new RuleMetaData(Arrays.asList(rule, otherRule));
        ShardingSphereDatabase database = new ShardingSphereDatabase(
                "foo_db", databaseType, new ResourceMetaData(Collections.singletonMap("ds", new MockedDataSource())), ruleMetaData, Collections.emptyList(),
                new ConfigurationProperties(new Properties()));
        database.reloadRules();
        Collection<ShardingSphereRule> actualRules = database.getRuleMetaData().getRules();
        assertThat(actualRules.size(), is(2));
        assertTrue(actualRules.contains(rule));
        assertTrue(actualRules.contains(otherRule));
    }
    
    @Test
    void assertCheckStorageUnitsExisted() {
        DataSourceMapperRuleAttribute ruleAttribute = mock(DataSourceMapperRuleAttribute.class);
        when(ruleAttribute.getDataSourceMapper()).thenReturn(Collections.singletonMap("logic_ds", Collections.singleton("actual_ds")));
        ShardingSphereDatabase database = new ShardingSphereDatabase(
                "foo_db", databaseType, new ResourceMetaData(Collections.emptyMap(), Collections.emptyMap()), createRuleMetaData(ruleAttribute), Collections.emptyList(),
                new ConfigurationProperties(new Properties()));
        assertDoesNotThrow(() -> database.checkStorageUnitsExisted(Collections.singleton("logic_ds")));
    }
    
    @Test
    void assertCheckStorageUnitsExistedWithMissingStorageUnits() {
        DataSourceMapperRuleAttribute ruleAttribute = mock(DataSourceMapperRuleAttribute.class);
        when(ruleAttribute.getDataSourceMapper()).thenReturn(Collections.singletonMap("logic_ds", Collections.singleton("actual_ds")));
        ShardingSphereDatabase database = new ShardingSphereDatabase(
                "foo_db", databaseType, new ResourceMetaData(Collections.emptyMap(), Collections.emptyMap()), createRuleMetaData(ruleAttribute), Collections.emptyList(),
                new ConfigurationProperties(new Properties()));
        MissingRequiredStorageUnitsException ex = assertThrows(MissingRequiredStorageUnitsException.class, () -> database.checkStorageUnitsExisted(Collections.singleton("missing_ds")));
        assertThat(ex.getMessage(), is("Storage units 'missing_ds' do not exist in database 'foo_db'."));
    }
    
    @Test
    void assertRefreshIdentifierContext() {
        ShardingSphereSchema schema = new ShardingSphereSchema("foo_schema", databaseType);
        ShardingSphereDatabase database = new ShardingSphereDatabase(
                "foo_db", databaseType, new ResourceMetaData(Collections.emptyMap(), Collections.emptyMap()), new RuleMetaData(Collections.emptyList()), Collections.singleton(schema),
                new ConfigurationProperties(new Properties()));
        database.refreshIdentifierContext(new ConfigurationProperties(
                PropertiesBuilder.build(new Property(TemporaryConfigurationPropertyKey.METADATA_IDENTIFIER_CASE_SENSITIVITY.getKey(), MetadataIdentifierCaseSensitivity.INSENSITIVE.name()))));
        DatabaseIdentifierContext actualIdentifierContext = getIdentifierContext(database);
        assertTrue(actualIdentifierContext.matchesMetaData(IdentifierScope.SCHEMA, "foo_schema", new IdentifierValue("FOO_SCHEMA")));
        assertThat(getIdentifierContext(schema), is(actualIdentifierContext));
    }
    
    @SneakyThrows(ReflectiveOperationException.class)
    private DatabaseIdentifierContext getIdentifierContext(final ShardingSphereDatabase database) {
        return (DatabaseIdentifierContext) Plugins.getMemberAccessor().get(ShardingSphereDatabase.class.getDeclaredField("identifierContext"), database);
    }
    
    @SneakyThrows(ReflectiveOperationException.class)
    private DatabaseIdentifierContext getIdentifierContext(final ShardingSphereSchema schema) {
        return (DatabaseIdentifierContext) Plugins.getMemberAccessor().get(ShardingSphereSchema.class.getDeclaredField("identifierContext"), schema);
    }
    
    @Test
    void assertDecorateRuleConfiguration() {
        RuleConfiguration ruleConfig = mock(RuleConfiguration.class);
        ShardingSphereDatabase database = new ShardingSphereDatabase(
                "foo_db", databaseType, new ResourceMetaData(Collections.emptyMap(), Collections.emptyMap()), new RuleMetaData(Collections.singleton(mock())), Collections.emptyList(),
                new ConfigurationProperties(new Properties()));
        try (MockedStatic<TypedSPILoader> mockedTypedSPILoader = mockStatic(TypedSPILoader.class)) {
            mockedTypedSPILoader.when(() -> TypedSPILoader.findService(RuleConfigurationDecorator.class, ruleConfig.getClass())).thenReturn(Optional.empty());
            RuleConfiguration actualRuleConfig = database.decorateRuleConfiguration(ruleConfig);
            assertThat(actualRuleConfig, is(ruleConfig));
        }
    }
    
    @Test
    void assertDecorateRuleConfigurationWithDecorator() {
        RuleConfiguration ruleConfig = mock(RuleConfiguration.class);
        @SuppressWarnings("unchecked")
        RuleConfigurationDecorator<RuleConfiguration> decorator = mock(RuleConfigurationDecorator.class);
        RuleConfiguration decoratedRuleConfig = mock(RuleConfiguration.class);
        RuleMetaData ruleMetaData = new RuleMetaData(Collections.singleton(mock(ShardingSphereRule.class)));
        ShardingSphereDatabase database = new ShardingSphereDatabase(
                "foo_db", databaseType, new ResourceMetaData(Collections.singletonMap("ds", new MockedDataSource())), ruleMetaData, Collections.emptyList(),
                new ConfigurationProperties(new Properties()));
        try (MockedStatic<TypedSPILoader> mockedTypedSPILoader = mockStatic(TypedSPILoader.class)) {
            mockedTypedSPILoader.when(() -> TypedSPILoader.findService(RuleConfigurationDecorator.class, ruleConfig.getClass())).thenReturn(Optional.of(decorator));
            when(decorator.decorate(eq("foo_db"), anyMap(), eq(ruleMetaData.getRules()), eq(ruleConfig))).thenReturn(decoratedRuleConfig);
            assertThat(database.decorateRuleConfiguration(ruleConfig), is(decoratedRuleConfig));
            verify(decorator).decorate(eq("foo_db"), anyMap(), eq(ruleMetaData.getRules()), eq(ruleConfig));
        }
    }
    
    @Test
    void assertGetDefaultSchemaNameWithFixedDefaultSchema() {
        ShardingSphereDatabase database = new ShardingSphereDatabase(
                "foo_db", postgreSQLDatabaseType, new ResourceMetaData(Collections.emptyMap(), Collections.emptyMap()), new RuleMetaData(Collections.emptyList()), Collections.emptyList(),
                new ConfigurationProperties(new Properties()));
        assertThat(database.getDefaultSchemaName(), is("public"));
    }
    
    @Test
    void assertGetDefaultSchemaNameWithNormalizedDatabaseName() {
        ShardingSphereDatabase database = new ShardingSphereDatabase(
                "foo_db", oracleDatabaseType, new ResourceMetaData(Collections.emptyMap(), Collections.emptyMap()), new RuleMetaData(Collections.emptyList()), Collections.emptyList(),
                new ConfigurationProperties(new Properties()));
        assertThat(database.getDefaultSchemaName(), is("FOO_DB"));
    }
    
    @Test
    void assertGetDefaultSchemaNameWithMatchedSchema() {
        ShardingSphereSchema schema = new ShardingSphereSchema("FOO_DB", mySQLDatabaseType);
        ShardingSphereDatabase database = new ShardingSphereDatabase(
                "foo_db", mySQLDatabaseType, new ResourceMetaData(Collections.emptyMap(), Collections.emptyMap()), new RuleMetaData(Collections.emptyList()), Collections.singleton(schema),
                new ConfigurationProperties(new Properties()));
        assertThat(database.getDefaultSchemaName(), is("FOO_DB"));
    }
    
    @Test
    void assertFindDefaultSchema() {
        ShardingSphereSchema schema = new ShardingSphereSchema("FOO_DB", oracleDatabaseType);
        ShardingSphereDatabase database = new ShardingSphereDatabase(
                "foo_db", oracleDatabaseType, new ResourceMetaData(Collections.emptyMap(), Collections.emptyMap()), new RuleMetaData(Collections.emptyList()), Collections.singleton(schema),
                new ConfigurationProperties(new Properties()));
        assertThat(database.findDefaultSchema(), is(Optional.of(schema)));
    }
    
    @Test
    void assertFindDefaultSchemaWhenMissing() {
        ShardingSphereDatabase database = new ShardingSphereDatabase(
                "foo_db", oracleDatabaseType, new ResourceMetaData(Collections.emptyMap(), Collections.emptyMap()), new RuleMetaData(Collections.emptyList()), Collections.emptyList(),
                new ConfigurationProperties(new Properties()));
        assertThat(database.findDefaultSchema(), is(Optional.empty()));
    }
    
    private static Stream<Arguments> containsSchemaArguments() {
        return Stream.of(
                Arguments.of("existing schema returns true", "foo_schema", true),
                Arguments.of("missing schema returns false", "missing_schema", false));
    }
    
    private static Stream<Arguments> getSchemaArguments() {
        return Stream.of(
                Arguments.of("existing schema returns schema", "foo_schema", "foo_schema"),
                Arguments.of("missing schema returns null", "missing_schema", null));
    }
    
    private static Stream<Arguments> dropSchemaArguments() {
        return Stream.of(
                Arguments.of("missing schema keeps schema", "missing_schema", true),
                Arguments.of("existing schema removes schema", "foo_schema", false));
    }
    
    private static Stream<Arguments> isCompleteArguments() {
        return Stream.of(
                Arguments.of("rules and storage units exist", createResourceMetaData("ds"), new RuleMetaData(Collections.singleton(mock(ShardingSphereRule.class))), true),
                Arguments.of("missing rules returns false", createResourceMetaData("ds"), new RuleMetaData(Collections.emptyList()), false),
                Arguments.of("missing storage units returns false",
                        new ResourceMetaData(Collections.emptyMap(), Collections.emptyMap()), new RuleMetaData(Collections.singleton(mock(ShardingSphereRule.class))), false));
    }
    
    private static Stream<Arguments> containsDataSourceArguments() {
        return Stream.of(
                Arguments.of("empty storage units return false", new ResourceMetaData(Collections.emptyMap(), Collections.emptyMap()), false),
                Arguments.of("single storage unit returns true", createResourceMetaData("ds"), true),
                Arguments.of("multiple storage units return true", createResourceMetaData("ds_0", "ds_1"), true));
    }
    
    private static RuleMetaData createRuleMetaData(final DataSourceMapperRuleAttribute ruleAttribute) {
        ShardingSphereRule rule = mock(ShardingSphereRule.class);
        when(rule.getAttributes()).thenReturn(new RuleAttributes(ruleAttribute));
        return new RuleMetaData(Collections.singleton(rule));
    }
    
    private static ShardingSphereRule createRule(final RuleConfiguration ruleConfig, final RuleAttributes attributes) {
        ShardingSphereRule result = mock(ShardingSphereRule.class);
        when(result.getConfiguration()).thenReturn(ruleConfig);
        when(result.getAttributes()).thenReturn(attributes);
        return result;
    }
    
    private static ResourceMetaData createResourceMetaData(final String... dataSourceNames) {
        Map<String, DataSource> dataSources = new LinkedHashMap<>(dataSourceNames.length, 1F);
        for (String each : dataSourceNames) {
            dataSources.put(each, new MockedDataSource());
        }
        return new ResourceMetaData(dataSources);
    }
    
    private ResourceMetaData createResourceMetaData() {
        return new ResourceMetaData(Collections.emptyMap(), Collections.emptyMap());
    }
    
    @Test
    void assertContainsSchemaByString() {
        assertTrue(createDatabase(postgreSQLDatabaseType, "foo_schema").containsSchema("FOO_SCHEMA"));
    }
    
    @Test
    void assertGetSchemaByString() {
        ShardingSphereSchema schema = createSchema("foo_schema", postgreSQLDatabaseType);
        assertThat(createDatabase(postgreSQLDatabaseType, schema).getSchema("FOO_SCHEMA"), is(schema));
    }
    
    @Test
    void assertAddUpperCaseSchema() {
        ShardingSphereSchema schema = createSchema("foo_schema", postgreSQLDatabaseType);
        ShardingSphereDatabase database = createDatabase(postgreSQLDatabaseType);
        database.addSchema(schema);
        assertThat(database.getSchema("FOO_SCHEMA"), is(schema));
    }
    
    @Test
    void assertDropUpperCaseSchema() {
        ShardingSphereDatabase database = createDatabase(postgreSQLDatabaseType, "foo_schema");
        database.dropSchema("FOO_SCHEMA");
        assertFalse(database.containsSchema("foo_schema"));
    }
    
    @Test
    void assertContainsSchemaWithOracleRule() {
        assertTrue(createDatabase(oracleDatabaseType, "FOO_SCHEMA").containsSchema("foo_schema"));
    }
    
    @Test
    void assertContainsProtocolDefaultSchemaWithOracleStorageRule() {
        ShardingSphereSchema schema = new ShardingSphereSchema("test_db", mySQLDatabaseType,
                Collections.singleton(new ShardingSphereTable("T_ORDER", Collections.emptyList(), Collections.emptyList(), Collections.emptyList())), Collections.emptyList());
        ShardingSphereDatabase database = new ShardingSphereDatabase("test_db", mySQLDatabaseType, createOracleResourceMetaData(),
                new RuleMetaData(Collections.emptyList()), Collections.singleton(schema), new ConfigurationProperties(new Properties()));
        assertTrue(database.containsSchema("TEST_DB"));
        assertTrue(database.getSchema("test_db").containsTable("t_order"));
    }
    
    @Test
    void assertAttachIdentifierContextToSchema() {
        ShardingSphereSchema schema = new ShardingSphereSchema("foo_schema", postgreSQLDatabaseType,
                Collections.singleton(new ShardingSphereTable("Foo_Tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList())), Collections.emptyList());
        ShardingSphereDatabase database = createDatabase(postgreSQLDatabaseType, schema);
        assertFalse(database.getSchema("foo_schema").containsTable("FOO_TBL"));
    }
    
    @Test
    void assertDefaultPropsUsePostgreSQLSchemaLookup() {
        ShardingSphereDatabase database = new ShardingSphereDatabase("foo_db", postgreSQLDatabaseType, createResourceMetaData(),
                new RuleMetaData(Collections.emptyList()), Collections.singleton(createSchema("FOO_SCHEMA", postgreSQLDatabaseType)), new ConfigurationProperties(new Properties()));
        assertFalse(database.containsSchema("foo_schema"));
    }
    
    @Test
    void assertRefreshIdentifierContextWithUpperCaseSchema() {
        ShardingSphereColumn column = new ShardingSphereColumn("foo_col", Types.INTEGER, false, true, false, true, false, false);
        ShardingSphereTable table = new ShardingSphereTable("foo_tbl", Collections.singleton(column), Collections.emptyList(), Collections.emptyList());
        ShardingSphereSchema schema = new ShardingSphereSchema("foo_schema", postgreSQLDatabaseType, Collections.singleton(table), Collections.emptyList());
        ShardingSphereDatabase database = createDatabase(postgreSQLDatabaseType, schema);
        Properties props = new Properties();
        props.setProperty(TemporaryConfigurationPropertyKey.METADATA_IDENTIFIER_CASE_SENSITIVITY.getKey(), MetadataIdentifierCaseSensitivity.INSENSITIVE.name());
        database.refreshIdentifierContext(new ConfigurationProperties(props));
        assertTrue(database.containsSchema("FOO_SCHEMA"));
        assertTrue(database.getSchema("foo_schema").containsTable("FOO_TBL"));
        assertTrue(database.getSchema("foo_schema").getTable("foo_tbl").containsColumn("FOO_COL"));
    }
    
    private ShardingSphereDatabase createDatabase(final DatabaseType databaseType, final String schemaName) {
        return createDatabase(databaseType, createSchema(schemaName, databaseType));
    }
    
    private ShardingSphereDatabase createDatabase(final DatabaseType databaseType, final ShardingSphereSchema schema) {
        return createDatabase(databaseType, new ConfigurationProperties(new Properties()), schema);
    }
    
    private ShardingSphereDatabase createDatabase(final DatabaseType databaseType, final ConfigurationProperties props, final ShardingSphereSchema schema) {
        return new ShardingSphereDatabase("foo_db", databaseType, createResourceMetaData(), new RuleMetaData(Collections.emptyList()), Collections.singleton(schema), props);
    }
    
    private ShardingSphereDatabase createDatabase(final DatabaseType databaseType) {
        return new ShardingSphereDatabase("foo_db", databaseType, createResourceMetaData(),
                new RuleMetaData(Collections.emptyList()), Collections.emptyList(), new ConfigurationProperties(new Properties()));
    }
    
    private ShardingSphereSchema createSchema(final String schemaName, final DatabaseType databaseType) {
        return new ShardingSphereSchema(schemaName, databaseType);
    }
    
    private ResourceMetaData createOracleResourceMetaData() {
        Map<String, Object> props = new LinkedHashMap<>(2, 1F);
        props.put("url", "jdbc:oracle:thin:@localhost:1521:xe");
        props.put("username", "root");
        Map<String, StorageUnit> storageUnits = new LinkedHashMap<>(1, 1F);
        storageUnits.put("ds_0", new StorageUnit(new StorageNode("ds_0"), new DataSourcePoolProperties("com.zaxxer.hikari.HikariDataSource", props), new FixtureDataSource()));
        return new ResourceMetaData(Collections.emptyMap(), storageUnits);
    }
    
    @Test
    void assertAddSchemaWithUnchangedTable() {
        ShardingSphereTable previousTable = new ShardingSphereTable("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSphereSchema previousSchema = new ShardingSphereSchema("foo_schema", databaseType, Collections.singleton(previousTable), Collections.emptyList());
        ShardingSphereDatabase database = createBindingDatabase(previousSchema);
        ShardingSphereTable equivalentTable = new ShardingSphereTable("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        database.addSchema(new ShardingSphereSchema("foo_schema", databaseType, Collections.singleton(equivalentTable), Collections.emptyList()));
        assertFalse(previousTable.isBindingInvalidated());
        database.getSchema("foo_schema").removeTable("foo_tbl");
        assertTrue(previousTable.isBindingInvalidated());
    }
    
    private ShardingSphereDatabase createBindingDatabase(final ShardingSphereSchema... schemas) {
        return new ShardingSphereDatabase("foo_db", databaseType, new ResourceMetaData(Collections.emptyMap()),
                new RuleMetaData(Collections.emptyList()), Arrays.asList(schemas), new ConfigurationProperties(new Properties()));
    }
    
    @Test
    void assertAddSchemaWithCaseDistinctNames() {
        ShardingSphereTable table = new ShardingSphereTable("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSphereSchema schema = new ShardingSphereSchema("foo_schema", postgreSQLDatabaseType, Collections.singleton(table), Collections.emptyList());
        ShardingSphereDatabase database = createDatabase(postgreSQLDatabaseType, schema);
        ShardingSphereSchema mixedCaseSchema = new ShardingSphereSchema("Foo_Schema", postgreSQLDatabaseType);
        database.addSchema(mixedCaseSchema);
        assertThat(database.getAllSchemas().size(), is(2));
        assertThat(database.getSchemaByActualName("Foo_Schema"), is(mixedCaseSchema));
        assertThat(database.getSchema("Foo_Schema"), is(schema));
        assertFalse(table.isBindingInvalidated());
    }
    
    @Test
    void assertDropSchemaWithBindings() {
        ShardingSphereTable table = new ShardingSphereTable("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSphereTable unrelatedTable = new ShardingSphereTable("bar_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSphereDatabase database = createBindingDatabase(
                new ShardingSphereSchema("foo_schema", databaseType, Collections.singleton(table), Collections.emptyList()),
                new ShardingSphereSchema("bar_schema", databaseType, Collections.singleton(unrelatedTable), Collections.emptyList()));
        database.dropSchema("FOO_SCHEMA");
        assertTrue(table.isBindingInvalidated());
        assertFalse(unrelatedTable.isBindingInvalidated());
    }
    
    @Test
    void assertInheritBindingsWithRemovedSchema() {
        ShardingSphereTable table = new ShardingSphereTable("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSphereDatabase previousDatabase = createBindingDatabase(new ShardingSphereSchema("foo_schema", databaseType, Collections.singleton(table), Collections.emptyList()));
        ShardingSphereDatabase database = createBindingDatabase();
        database.inheritBindings(previousDatabase);
        assertTrue(table.isBindingInvalidated());
    }
    
    @Test
    void assertInheritBindingsWithSameDatabase() {
        ShardingSphereTable table = new ShardingSphereTable("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSphereDatabase database = createBindingDatabase(new ShardingSphereSchema("foo_schema", databaseType, Collections.singleton(table), Collections.emptyList()));
        database.inheritBindings(database);
        assertFalse(table.isBindingInvalidated());
    }
    
    @Test
    void assertCopyIfBindingsInvalidatedWithoutLoadingIdentifierPolicies() throws SQLException {
        DataSource dataSource = mock(DataSource.class);
        StorageUnit storageUnit = mock(StorageUnit.class);
        when(storageUnit.getStorageType()).thenReturn(mySQLDatabaseType);
        when(storageUnit.getDataSource()).thenReturn(dataSource);
        ResourceMetaData resourceMetaData = new ResourceMetaData(Collections.emptyMap(), Collections.singletonMap("foo_ds", storageUnit));
        ShardingSphereTable table = new ShardingSphereTable("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSphereSchema schema = new ShardingSphereSchema("foo_schema", mySQLDatabaseType, Collections.singleton(table), Collections.emptyList());
        ShardingSphereDatabase database = new ShardingSphereDatabase("foo_db", mySQLDatabaseType, resourceMetaData,
                new RuleMetaData(Collections.emptyList()), Collections.singleton(schema), new ConfigurationProperties(new Properties()));
        database.invalidateBindings();
        ShardingSphereDatabase actual = database.copyIfBindingsInvalidated();
        assertTrue(table.isBindingInvalidated());
        assertThat(schema.getTable("foo_tbl"), sameInstance(table));
        assertFalse(actual.getSchema("foo_schema").getTable("foo_tbl").isBindingInvalidated());
        verify(dataSource).getConnection();
    }
    
    private static final class FixtureDataSource implements DataSource {
        
        @Override
        public Connection getConnection() throws SQLException {
            throw new SQLFeatureNotSupportedException("Not supported in fixture.");
        }
        
        @Override
        public Connection getConnection(final String username, final String password) throws SQLException {
            throw new SQLFeatureNotSupportedException("Not supported in fixture.");
        }
        
        @Override
        public PrintWriter getLogWriter() {
            return null;
        }
        
        @Override
        public void setLogWriter(final PrintWriter out) {
        }
        
        @Override
        public void setLoginTimeout(final int seconds) {
        }
        
        @Override
        public int getLoginTimeout() {
            return 0;
        }
        
        @Override
        public Logger getParentLogger() {
            return Logger.getGlobal();
        }
        
        @Override
        public <T> T unwrap(final Class<T> iface) throws SQLException {
            throw new SQLFeatureNotSupportedException("Not supported in fixture.");
        }
        
        @Override
        public boolean isWrapperFor(final Class<?> iface) {
            return false;
        }
    }
    
}
