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

package org.apache.shardingsphere.single.decorator;

import org.apache.shardingsphere.database.connector.core.metadata.database.metadata.DialectDatabaseMetaData;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.DefaultSchemaNameResolver;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.connector.core.type.DatabaseTypeRegistry;
import org.apache.shardingsphere.infra.config.rule.decorator.RuleConfigurationDecorator;
import org.apache.shardingsphere.infra.database.DatabaseTypeEngine;
import org.apache.shardingsphere.infra.datanode.DataNode;
import org.apache.shardingsphere.infra.rule.ShardingSphereRule;
import org.apache.shardingsphere.infra.rule.attribute.RuleAttributes;
import org.apache.shardingsphere.infra.rule.attribute.datasource.DataSourceMapperRuleAttribute;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.single.config.SingleRuleConfiguration;
import org.apache.shardingsphere.single.constant.SingleTableConstants;
import org.apache.shardingsphere.single.datanode.SingleTableDataNodeLoader;
import org.apache.shardingsphere.single.exception.InvalidSingleRuleConfigurationException;
import org.apache.shardingsphere.single.exception.SingleTableNotFoundException;
import org.apache.shardingsphere.single.util.SingleTableLoadUtils;
import org.apache.shardingsphere.test.infra.fixture.jdbc.MockedDataSource;
import org.apache.shardingsphere.test.infra.framework.extension.mock.AutoMockExtension;
import org.apache.shardingsphere.test.infra.framework.extension.mock.StaticMockSettings;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedConstruction;

import javax.sql.DataSource;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

@ExtendWith(AutoMockExtension.class)
@StaticMockSettings({DatabaseTypeEngine.class, DefaultSchemaNameResolver.class, SingleTableDataNodeLoader.class, SingleTableLoadUtils.class})
class SingleRuleConfigurationDecoratorTest {
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "FIXTURE");
    
    private final SingleRuleConfigurationDecorator decorator = (SingleRuleConfigurationDecorator) TypedSPILoader.getService(RuleConfigurationDecorator.class, SingleRuleConfiguration.class);
    
    @BeforeEach
    void setUp() {
        when(DatabaseTypeEngine.getDefaultStorageType()).thenReturn(databaseType);
        when(DatabaseTypeEngine.getStorageType(any(DataSource.class))).thenReturn(databaseType);
        when(DefaultSchemaNameResolver.resolveStorage(any(DatabaseType.class), any(DataSource.class), anyString())).thenReturn("foo_db");
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("assertDecorateDefaultDataSourceArguments")
    void assertDecorateDefaultDataSource(final String name, final String defaultDataSource, final String expectedDefaultDataSource) {
        SingleRuleConfiguration ruleConfig = new SingleRuleConfiguration(Collections.emptyList(), defaultDataSource);
        SingleRuleConfiguration actual = decorator.decorate("foo_db", Collections.emptyMap(), Collections.emptyList(), ruleConfig);
        assertTrue(actual.getTables().isEmpty());
        assertThat(actual.getDefaultDataSource().orElse(null), is(expectedDefaultDataSource));
    }
    
    @Test
    void assertDecorateLoadsTablesWhenRulesPresentButConfigEmpty() {
        Map<String, Collection<DataNode>> actualDataNodes = Collections.singletonMap("t_order", Collections.singleton(new DataNode("foo_ds", "foo_schema", "t_order")));
        when(SingleTableDataNodeLoader.load(anyString(), anyMap(), anyCollection(), anyCollection(), anyMap())).thenReturn(actualDataNodes);
        mockSplitAndConvert(Collections.singleton(SingleTableConstants.ALL_TABLES), Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        Map<String, DataSource> dataSources = Collections.singletonMap("foo_ds", new MockedDataSource());
        SingleRuleConfiguration ruleConfig = new SingleRuleConfiguration(Collections.emptyList(), null);
        assertThat(decorator.decorate("foo_db", dataSources, Collections.singleton(mock(ShardingSphereRule.class, RETURNS_DEEP_STUBS)), ruleConfig).getTables(), contains("foo_ds.t_order"));
    }
    
    @Test
    void assertDecorateReturnsSplitTablesWhenNoExpansionRequired() {
        Collection<String> tables = Arrays.asList("foo_ds.foo_tbl", "bar_ds.bar_tbl");
        mockSplitAndConvert(tables, Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        SingleRuleConfiguration ruleConfig = new SingleRuleConfiguration(tables, null);
        assertThat(decorator.decorate("foo_db", Collections.emptyMap(), Collections.emptyList(), ruleConfig).getTables(), contains("foo_ds.foo_tbl", "bar_ds.bar_tbl"));
    }
    
    @Test
    void assertDecorateLoadsAllSchemaTablesWhenSchemaSupported() {
        Map<String, Collection<DataNode>> actualDataNodes = Collections.singletonMap("t_order", Collections.singleton(new DataNode("foo_ds", "public", "t_order")));
        when(SingleTableDataNodeLoader.load(anyString(), anyMap(), anyCollection(), anyCollection(), anyMap())).thenReturn(actualDataNodes);
        mockSplitAndConvert(Collections.singleton(SingleTableConstants.ALL_SCHEMA_TABLES), Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        Map<String, DataSource> dataSources = Collections.singletonMap("foo_ds", new MockedDataSource());
        SingleRuleConfiguration ruleConfig = new SingleRuleConfiguration(Collections.singleton(SingleTableConstants.ALL_SCHEMA_TABLES), null);
        try (MockedConstruction<DatabaseTypeRegistry> ignored = mockSchemaRegistry(true)) {
            assertThat(decorator.decorate("foo_db", dataSources, Collections.emptyList(), ruleConfig).getTables(), contains("foo_ds.public.t_order"));
        }
    }
    
    @Test
    void assertDecorateUsesFirstDataSourceDefaultSchema() {
        DataSource firstDataSource = new MockedDataSource();
        DatabaseType firstDatabaseType = mock(DatabaseType.class);
        when(DatabaseTypeEngine.getStorageType(firstDataSource)).thenReturn(firstDatabaseType);
        DataSource secondDataSource = new MockedDataSource();
        when(DatabaseTypeEngine.getStorageType(secondDataSource)).thenReturn(mock(DatabaseType.class));
        Map<String, DataSource> dataSources = new LinkedHashMap<>(2, 1F);
        dataSources.put("foo_ds", firstDataSource);
        dataSources.put("bar_ds", secondDataSource);
        when(DefaultSchemaNameResolver.resolveStorage(firstDatabaseType, firstDataSource, "foo_db")).thenReturn("foo_schema");
        Map<String, Collection<DataNode>> actualDataNodes = Collections.singletonMap("foo_tbl", Collections.singleton(new DataNode("foo_ds", "foo_schema", "foo_tbl")));
        when(SingleTableDataNodeLoader.load(anyString(), anyMap(), anyCollection(), anyCollection(), anyMap())).thenReturn(actualDataNodes);
        Collection<String> splitTables = Collections.singleton("foo_ds.*");
        when(SingleTableLoadUtils.splitTableLines(anyCollection())).thenReturn(splitTables);
        when(SingleTableLoadUtils.getExcludedTables(anyCollection())).thenReturn(Collections.emptyList());
        when(SingleTableLoadUtils.getFeatureRequiredSingleTables(anyCollection())).thenReturn(Collections.emptyList());
        when(SingleTableLoadUtils.convertToDataNodesWithDefaultSchemaName(anyString(), any(DatabaseType.class), anyCollection())).thenAnswer(invocation -> {
            assertThat(invocation.<String>getArgument(0), is("foo_schema"));
            assertThat(invocation.<DatabaseType>getArgument(1), is(firstDatabaseType));
            assertThat(invocation.<Collection<String>>getArgument(2), contains("foo_ds.*"));
            return Collections.singleton(new DataNode("foo_ds", "foo_schema", "*"));
        });
        SingleRuleConfiguration ruleConfig = new SingleRuleConfiguration(splitTables, null);
        try (MockedConstruction<DatabaseTypeRegistry> ignored = mockSchemaRegistry(true)) {
            assertThat(decorator.decorate("foo_db", dataSources, Collections.emptyList(), ruleConfig).getTables(), contains("foo_ds.foo_schema.foo_tbl"));
        }
    }
    
    @Test
    void assertDecorateUsesDefaultStorageTypeWhenNoDataSourceConfigured() {
        DataNode dataNode = new DataNode("foo_ds", "foo_schema", "t_order");
        Map<String, Collection<DataNode>> actualDataNodes = Collections.singletonMap(dataNode.getTableName(), Collections.singleton(dataNode));
        Collection<String> splitTables = Collections.singleton("*.foo_schema.t_order");
        Collection<DataNode> configuredDataNodes = Collections.singleton(new DataNode("foo_ds", "foo_schema", "t_order"));
        when(SingleTableDataNodeLoader.load(anyString(), anyMap(), anyCollection(), anyCollection(), anyMap())).thenReturn(actualDataNodes);
        when(SingleTableLoadUtils.splitTableLines(anyCollection())).thenReturn(splitTables);
        when(SingleTableLoadUtils.getExcludedTables(anyCollection())).thenReturn(Collections.emptyList());
        when(DefaultSchemaNameResolver.resolveProtocol(databaseType, "foo_db")).thenReturn("foo_schema");
        when(SingleTableLoadUtils.convertToDataNodesWithDefaultSchemaName("foo_schema", databaseType, splitTables)).thenReturn(configuredDataNodes);
        when(SingleTableLoadUtils.getFeatureRequiredSingleTables(anyCollection())).thenReturn(Collections.emptyList());
        SingleRuleConfiguration ruleConfig = new SingleRuleConfiguration(Collections.singleton("*.foo_schema.t_order"), null);
        try (MockedConstruction<DatabaseTypeRegistry> ignored = mockSchemaRegistry(true)) {
            assertThat(decorator.decorate("foo_db", Collections.emptyMap(), Collections.singleton(mock(ShardingSphereRule.class, RETURNS_DEEP_STUBS)), ruleConfig).getTables(),
                    contains("foo_ds.foo_schema.t_order"));
        }
    }
    
    @Test
    void assertDecorateWithAggregatedDataSource() {
        DataSource dataSource = new MockedDataSource();
        DatabaseType storageType = TypedSPILoader.getService(DatabaseType.class, "H2");
        when(DatabaseTypeEngine.getStorageType(dataSource)).thenReturn(storageType);
        DataSourceMapperRuleAttribute ruleAttribute = mock(DataSourceMapperRuleAttribute.class);
        when(ruleAttribute.getDataSourceMapper()).thenReturn(Collections.singletonMap("ds", Collections.singleton("foo_ds")));
        ShardingSphereRule rule = mock(ShardingSphereRule.class);
        when(rule.getAttributes()).thenReturn(new RuleAttributes(ruleAttribute));
        Collection<String> splitTables = Collections.singleton("missing_ds.*");
        when(SingleTableLoadUtils.splitTableLines(anyCollection())).thenReturn(splitTables);
        when(SingleTableLoadUtils.getExcludedTables(anyCollection())).thenReturn(Collections.emptyList());
        when(SingleTableLoadUtils.getFeatureRequiredSingleTables(anyCollection())).thenReturn(Collections.emptyList());
        when(DefaultSchemaNameResolver.resolveStorage(storageType, dataSource, "foo_db")).thenReturn("PUBLIC");
        when(SingleTableLoadUtils.convertToDataNodesWithDefaultSchemaName(anyString(), any(DatabaseType.class), anyCollection())).thenCallRealMethod();
        when(SingleTableDataNodeLoader.load(anyString(), anyMap(), anyCollection(), anyCollection(), anyMap())).thenReturn(Collections.emptyMap());
        SingleRuleConfiguration ruleConfig = new SingleRuleConfiguration(splitTables, null);
        SingleRuleConfiguration actual = decorator.decorate("foo_db", Collections.singletonMap("foo_ds", dataSource), Collections.singleton(rule), ruleConfig);
        assertTrue(actual.getTables().isEmpty());
    }
    
    @Test
    void assertDecorateThrowsWhenSpecifiedTableMismatch() {
        Map<String, Collection<DataNode>> actualDataNodes = new LinkedHashMap<>(2, 1F);
        actualDataNodes.put("expanded_tbl", Collections.singleton(new DataNode("expand_ds", "foo_schema", "expanded_tbl")));
        actualDataNodes.put("t_order", Collections.singleton(new DataNode("foo_ds", "bar_schema", "t_order")));
        Collection<String> splitTables = Arrays.asList("expand_ds.foo_schema.*", "foo_ds.foo_schema.t_order");
        Collection<DataNode> configuredDataNodes = Arrays.asList(new DataNode("expand_ds", "foo_schema", SingleTableConstants.ASTERISK), new DataNode("foo_ds", "foo_schema", "t_order"));
        when(SingleTableDataNodeLoader.load(anyString(), anyMap(), anyCollection(), anyCollection(), anyMap())).thenReturn(actualDataNodes);
        mockSplitAndConvert(splitTables, configuredDataNodes, Collections.emptyList(), Collections.emptyList());
        Map<String, DataSource> dataSources = Collections.singletonMap("foo_ds", new MockedDataSource());
        SingleRuleConfiguration ruleConfig = new SingleRuleConfiguration(splitTables, null);
        try (MockedConstruction<DatabaseTypeRegistry> ignored = mockSchemaRegistry(true)) {
            assertThrows(InvalidSingleRuleConfigurationException.class,
                    () -> decorator.decorate("foo_db", dataSources, Collections.singleton(mock(ShardingSphereRule.class, RETURNS_DEEP_STUBS)), ruleConfig));
        }
    }
    
    @Test
    void assertDecorateLoadsSpecifiedTablesWithExpand() {
        Map<String, Collection<DataNode>> actualDataNodes = new LinkedHashMap<>(3, 1F);
        actualDataNodes.put("feature_tbl", Collections.singleton(new DataNode("skip_ds", "foo_schema", "feature_tbl")));
        actualDataNodes.put("expanded_tbl", Collections.singleton(new DataNode("expand_ds", "foo_schema", "expanded_tbl")));
        actualDataNodes.put("matched_tbl", Collections.singleton(new DataNode("bar_ds", "dbo", "matched_tbl")));
        when(SingleTableDataNodeLoader.load(anyString(), anyMap(), anyCollection(), anyCollection(), anyMap())).thenReturn(actualDataNodes);
        Collection<String> splitTables = Arrays.asList("expand_ds.*", "bar_ds.matched_tbl");
        Collection<DataNode> configuredDataNodes = Arrays.asList(
                new DataNode("expand_ds", SingleTableConstants.ASTERISK, SingleTableConstants.ASTERISK),
                new DataNode("bar_ds", SingleTableConstants.ASTERISK, "matched_tbl"));
        mockSplitAndConvert(splitTables, configuredDataNodes, Collections.emptyList(), Collections.singleton("feature_tbl"));
        SingleRuleConfiguration ruleConfig = new SingleRuleConfiguration(splitTables, null);
        Map<String, DataSource> dataSources = Collections.singletonMap("foo_ds", new MockedDataSource());
        try (MockedConstruction<DatabaseTypeRegistry> ignored = mockSchemaRegistry(false)) {
            assertThat(decorator.decorate("foo_db", dataSources, Collections.singleton(mock(ShardingSphereRule.class, RETURNS_DEEP_STUBS)), ruleConfig).getTables(),
                    contains("expand_ds.expanded_tbl", "bar_ds.matched_tbl"));
        }
    }
    
    @Test
    void assertDecorateIgnoresUnexpectedTablesDuringExpand() {
        Map<String, Collection<DataNode>> actualDataNodes = new LinkedHashMap<>(3, 1F);
        actualDataNodes.put("expanded_tbl", Collections.singleton(new DataNode("expand_ds", "foo_schema", "expanded_tbl")));
        actualDataNodes.put("ignored_tbl", Collections.singleton(new DataNode("ignored_ds", "foo_schema", "ignored_tbl")));
        actualDataNodes.put("matched_tbl", Collections.singleton(new DataNode("bar_ds", "foo_schema", "matched_tbl")));
        when(SingleTableDataNodeLoader.load(anyString(), anyMap(), anyCollection(), anyCollection(), anyMap())).thenReturn(actualDataNodes);
        Collection<String> splitTables = Arrays.asList("expand_ds.*", "bar_ds.bar_tbl");
        Collection<DataNode> configuredDataNodes = Arrays.asList(new DataNode("expand_ds", "foo_schema", SingleTableConstants.ASTERISK), new DataNode("bar_ds", "foo_schema", "matched_tbl"));
        mockSplitAndConvert(splitTables, configuredDataNodes, Collections.emptyList(), Collections.emptyList());
        SingleRuleConfiguration ruleConfig = new SingleRuleConfiguration(Arrays.asList("expand_ds.*", "bar_ds.bar_tbl"), null);
        Map<String, DataSource> dataSources = Collections.singletonMap("foo_ds", new MockedDataSource());
        assertThat(decorator.decorate("foo_db", dataSources, Collections.singleton(mock(ShardingSphereRule.class, RETURNS_DEEP_STUBS)), ruleConfig).getTables(),
                contains("expand_ds.expanded_tbl", "bar_ds.matched_tbl"));
    }
    
    @Test
    void assertDecorateThrowsWhenExpandedNodeMismatch() {
        Collection<String> emptyTables = Collections.emptySet();
        Map<String, Collection<DataNode>> actualDataNodes = Collections.singletonMap("t_order", Collections.singleton(new DataNode("other_ds", "dbo", "t_order")));
        when(SingleTableDataNodeLoader.load(anyString(), anyMap(), anyCollection(), anyCollection(), anyMap())).thenReturn(actualDataNodes);
        Collection<String> splitTables = Arrays.asList("expand_ds.*", "expand_ds.t_order");
        Collection<DataNode> configuredDataNodes = Arrays.asList(
                new DataNode("expand_ds", SingleTableConstants.ASTERISK, SingleTableConstants.ASTERISK),
                new DataNode("expand_ds", SingleTableConstants.ASTERISK, "t_order"));
        mockSplitAndConvert(splitTables, configuredDataNodes, emptyTables, emptyTables);
        SingleRuleConfiguration ruleConfig = new SingleRuleConfiguration(Arrays.asList("expand_ds.*", "expand_ds.t_order"), null);
        Map<String, DataSource> dataSources = Collections.singletonMap("foo_ds", new MockedDataSource());
        try (MockedConstruction<DatabaseTypeRegistry> ignored = mockSchemaRegistry(false)) {
            assertThrows(InvalidSingleRuleConfigurationException.class,
                    () -> decorator.decorate("foo_db", dataSources, Collections.singleton(mock(ShardingSphereRule.class, RETURNS_DEEP_STUBS)), ruleConfig));
        }
    }
    
    @Test
    void assertDecorateLoadsSpecifiedTablesByDataSourceExpand() {
        DataNode dataNode = new DataNode("expand_ds", "foo_schema", "expanded_tbl");
        Map<String, Collection<DataNode>> actualDataNodes = Collections.singletonMap(dataNode.getTableName(), Collections.singleton(dataNode));
        Collection<String> splitTables = Collections.singleton("expand_ds.*.*");
        Collection<DataNode> configuredDataNodes = Collections.singleton(new DataNode("expand_ds", SingleTableConstants.ASTERISK, SingleTableConstants.ASTERISK));
        when(SingleTableDataNodeLoader.load(anyString(), anyMap(), anyCollection(), anyCollection(), anyMap())).thenReturn(actualDataNodes);
        mockSplitAndConvert(splitTables, configuredDataNodes, Collections.emptyList(), Collections.emptyList());
        SingleRuleConfiguration ruleConfig = new SingleRuleConfiguration(Collections.singleton("expand_ds.*.*"), null);
        Map<String, DataSource> dataSources = Collections.singletonMap("foo_ds", new MockedDataSource());
        try (MockedConstruction<DatabaseTypeRegistry> ignored = mockSchemaRegistry(false)) {
            assertThat(decorator.decorate("foo_db", dataSources, Collections.singleton(mock(ShardingSphereRule.class, RETURNS_DEEP_STUBS)), ruleConfig).getTables(),
                    contains("expand_ds.expanded_tbl"));
        }
    }
    
    @Test
    void assertDecorateSkipsSchemaExpandWhenSchemaNotMatched() {
        DataNode dataNode = new DataNode("schema_ds", "bar_schema", "ignored_tbl");
        Map<String, Collection<DataNode>> actualDataNodes = Collections.singletonMap(dataNode.getTableName(), Collections.singleton(dataNode));
        when(SingleTableDataNodeLoader.load(anyString(), anyMap(), anyCollection(), anyCollection(), anyMap())).thenReturn(actualDataNodes);
        Collection<String> splitTables = Collections.singleton("schema_ds.foo_schema.*");
        Collection<DataNode> configuredDataNodes = Collections.singleton(new DataNode("schema_ds", "foo_schema", SingleTableConstants.ASTERISK));
        mockSplitAndConvert(splitTables, configuredDataNodes, Collections.emptyList(), Collections.emptyList());
        SingleRuleConfiguration ruleConfig = new SingleRuleConfiguration(Collections.singleton("schema_ds.foo_schema.*"), null);
        Map<String, DataSource> dataSources = Collections.singletonMap("foo_ds", new MockedDataSource());
        assertTrue(decorator.decorate("foo_db", dataSources, Collections.singleton(mock(ShardingSphereRule.class, RETURNS_DEEP_STUBS)), ruleConfig).getTables().isEmpty());
    }
    
    @Test
    void assertDecorateThrowsWhenSpecifiedTableNotFound() {
        DataNode dataNode = new DataNode("foo_ds", "foo_schema", "t_order");
        Map<String, Collection<DataNode>> actualDataNodes = Collections.singletonMap(dataNode.getTableName(), Collections.singleton(dataNode));
        when(SingleTableDataNodeLoader.load(anyString(), anyMap(), anyCollection(), anyCollection(), anyMap())).thenReturn(actualDataNodes);
        Collection<String> splitTables = Collections.singleton("*.foo_schema.missing_tbl");
        Collection<DataNode> configuredDataNodes = Collections.singleton(new DataNode("foo_ds", "foo_schema", "missing_tbl"));
        mockSplitAndConvert(splitTables, configuredDataNodes, Collections.emptyList(), Collections.emptyList());
        SingleRuleConfiguration ruleConfig = new SingleRuleConfiguration(Collections.singleton("*.foo_schema.missing_tbl"), null);
        Map<String, DataSource> dataSources = Collections.singletonMap("foo_ds", new MockedDataSource());
        assertThrows(SingleTableNotFoundException.class, () -> decorator.decorate("foo_db", dataSources, Collections.singleton(mock(ShardingSphereRule.class, RETURNS_DEEP_STUBS)), ruleConfig));
    }
    
    private MockedConstruction<DatabaseTypeRegistry> mockSchemaRegistry(final boolean schemaAvailable) {
        DialectDatabaseMetaData dialectDatabaseMetaData = mock(DialectDatabaseMetaData.class, RETURNS_DEEP_STUBS);
        when(dialectDatabaseMetaData.getSchemaOption().isSchemaAvailable()).thenReturn(schemaAvailable);
        return mockConstruction(DatabaseTypeRegistry.class, (mock, context) -> {
            when(mock.getDialectDatabaseMetaData()).thenReturn(dialectDatabaseMetaData);
        });
    }
    
    private void mockSplitAndConvert(final Collection<String> splitTables, final Collection<DataNode> configuredDataNodes, final Collection<String> excludedTables,
                                     final Collection<String> featureRequiredTables) {
        when(SingleTableLoadUtils.splitTableLines(anyCollection())).thenReturn(splitTables);
        when(SingleTableLoadUtils.getExcludedTables(anyCollection())).thenReturn(excludedTables);
        when(SingleTableLoadUtils.convertToDataNodes(anyString(), any(DatabaseType.class), anyCollection())).thenReturn(configuredDataNodes);
        when(SingleTableLoadUtils.convertToDataNodesWithDefaultSchemaName(anyString(), any(DatabaseType.class), anyCollection())).thenReturn(configuredDataNodes);
        when(SingleTableLoadUtils.getFeatureRequiredSingleTables(anyCollection())).thenReturn(featureRequiredTables);
    }
    
    private static Stream<Arguments> assertDecorateDefaultDataSourceArguments() {
        return Stream.of(
                Arguments.of("without default data source", null, null),
                Arguments.of("with foo default data source", "foo_ds", "foo_ds"),
                Arguments.of("with bar default data source", "bar_ds", "bar_ds"));
    }
}
