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

package org.apache.shardingsphere.mode.metadata.manager.rule;

import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.config.props.ConfigurationProperties;
import org.apache.shardingsphere.infra.config.props.temporary.TemporaryConfigurationProperties;
import org.apache.shardingsphere.infra.config.props.temporary.TemporaryConfigurationPropertyKey;
import org.apache.shardingsphere.infra.config.rule.RuleConfiguration;
import org.apache.shardingsphere.infra.config.rule.validator.RuleConfigurationValidator;
import org.apache.shardingsphere.infra.exception.kernel.metadata.rule.InvalidRuleConfigurationException;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.resource.ResourceMetaData;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereColumn;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.apache.shardingsphere.infra.metadata.statistics.ShardingSphereStatistics;
import org.apache.shardingsphere.infra.rule.ShardingSphereRule;
import org.apache.shardingsphere.infra.rule.builder.global.GlobalRulesBuilder;
import org.apache.shardingsphere.infra.spi.ShardingSphereServiceLoader;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.infra.util.props.PropertiesBuilder;
import org.apache.shardingsphere.infra.util.props.PropertiesBuilder.Property;
import org.apache.shardingsphere.mode.manager.listener.StatisticsCollectJobCronUpdateListener;
import org.apache.shardingsphere.mode.metadata.MetaDataContexts;
import org.apache.shardingsphere.mode.metadata.persist.MetaDataPersistFacade;
import org.apache.shardingsphere.mode.metadata.persist.statistics.StatisticsPersistService;
import org.apache.shardingsphere.test.infra.framework.extension.mock.AutoMockExtension;
import org.apache.shardingsphere.test.infra.framework.extension.mock.StaticMockSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.MockedStatic;

import java.io.Serializable;
import java.sql.Types;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

@ExtendWith(AutoMockExtension.class)
@StaticMockSettings({ShardingSphereServiceLoader.class, GlobalRulesBuilder.class})
class GlobalConfigurationManagerTest {
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "FIXTURE");
    
    @Test
    void assertAlterGlobalRuleConfigurationWithNullValue() {
        MetaDataContexts metaDataContexts = mock(MetaDataContexts.class);
        GlobalConfigurationManager manager = new GlobalConfigurationManager(metaDataContexts, mock(MetaDataPersistFacade.class));
        manager.alterGlobalRuleConfiguration(null);
        verify(metaDataContexts, never()).update(any(ShardingSphereMetaData.class), any(MetaDataPersistFacade.class));
    }
    
    @Test
    void assertAlterGlobalRuleConfigurationWithInvalidConfiguration() {
        RuleConfiguration ruleConfig = mock(RuleConfiguration.class);
        MetaDataContexts metaDataContexts = mock(MetaDataContexts.class);
        GlobalConfigurationManager manager = new GlobalConfigurationManager(metaDataContexts, mock(MetaDataPersistFacade.class));
        try (MockedStatic<RuleConfigurationValidator> mockedValidator = mockStatic(RuleConfigurationValidator.class)) {
            mockedValidator.when(() -> RuleConfigurationValidator.validate(ruleConfig)).thenThrow(new InvalidRuleConfigurationException("fixture", "invalid"));
            assertThrows(InvalidRuleConfigurationException.class, () -> manager.alterGlobalRuleConfiguration(ruleConfig));
        }
        verify(metaDataContexts, never()).getMetaData();
        verify(metaDataContexts, never()).update(any(ShardingSphereMetaData.class), any(MetaDataPersistFacade.class));
    }
    
    @Test
    void assertAlterGlobalRuleConfigurationReplacesRules() {
        RuleConfiguration newConfig = mock(RuleConfiguration.class, withSettings().extraInterfaces(Serializable.class));
        ShardingSphereRule closableRule = mock(ShardingSphereRule.class, withSettings().extraInterfaces(AutoCloseable.class));
        when(closableRule.getConfiguration()).thenReturn(mock(RuleConfiguration.class, withSettings().extraInterfaces(Serializable.class)));
        ShardingSphereRule remainedRule = mock(ShardingSphereRule.class);
        when(remainedRule.getConfiguration()).thenReturn(mock(RuleConfiguration.class, withSettings().extraInterfaces(Cloneable.class)));
        ShardingSphereMetaData metaData = createMetaData(new RuleMetaData(Arrays.asList(closableRule, remainedRule)), new TemporaryConfigurationProperties(new Properties()));
        MetaDataContexts metaDataContexts = mock(MetaDataContexts.class);
        when(metaDataContexts.getMetaData()).thenReturn(metaData);
        ShardingSphereRule builtRule = mock(ShardingSphereRule.class);
        when(GlobalRulesBuilder.buildSingleRules(eq(newConfig), any(), any(ConfigurationProperties.class))).thenReturn(Collections.singleton(builtRule));
        GlobalConfigurationManager manager = new GlobalConfigurationManager(metaDataContexts, mock(MetaDataPersistFacade.class));
        assertDoesNotThrow(() -> manager.alterGlobalRuleConfiguration(newConfig));
        assertDoesNotThrow(() -> verify((AutoCloseable) closableRule).close());
        Collection<ShardingSphereRule> rules = metaDataContexts.getMetaData().getGlobalRuleMetaData().getRules();
        verify(metaDataContexts).update(any(ShardingSphereMetaData.class), any(MetaDataPersistFacade.class));
        assertTrue(rules.contains(builtRule));
        assertTrue(rules.contains(remainedRule));
    }
    
    @Test
    void assertAlterGlobalRuleConfigurationRemovesNonClosableAssignableRule() {
        RuleConfiguration newConfig = mock(RuleConfiguration.class, withSettings().extraInterfaces(Serializable.class));
        ShardingSphereRule nonClosableAssignableRule = mock(ShardingSphereRule.class);
        when(nonClosableAssignableRule.getConfiguration()).thenReturn(mock(RuleConfiguration.class, withSettings().extraInterfaces(Serializable.class)));
        ShardingSphereMetaData metaData = createMetaData(new RuleMetaData(Collections.singleton(nonClosableAssignableRule)), new TemporaryConfigurationProperties(new Properties()));
        MetaDataContexts metaDataContexts = mock(MetaDataContexts.class, RETURNS_DEEP_STUBS);
        when(metaDataContexts.getMetaData()).thenReturn(metaData);
        ShardingSphereRule builtRule = mock(ShardingSphereRule.class);
        when(GlobalRulesBuilder.buildSingleRules(eq(newConfig), any(), any(ConfigurationProperties.class))).thenReturn(Collections.singleton(builtRule));
        new GlobalConfigurationManager(metaDataContexts, mock(MetaDataPersistFacade.class)).alterGlobalRuleConfiguration(newConfig);
        assertFalse(metaDataContexts.getMetaData().getGlobalRuleMetaData().getRules().contains(nonClosableAssignableRule));
        assertTrue(metaDataContexts.getMetaData().getGlobalRuleMetaData().getRules().contains(builtRule));
    }
    
    @Test
    void assertAlterGlobalRuleConfigurationThrowsWhenCloseFailed() throws Exception {
        RuleConfiguration newConfig = mock(RuleConfiguration.class, withSettings().extraInterfaces(Serializable.class));
        ShardingSphereRule closableRule = mock(ShardingSphereRule.class, withSettings().extraInterfaces(AutoCloseable.class));
        when(closableRule.getConfiguration()).thenReturn(newConfig);
        doThrow(Exception.class).when((AutoCloseable) closableRule).close();
        RuleMetaData globalRuleMetaData = new RuleMetaData(Collections.singleton(closableRule));
        ShardingSphereMetaData metaData = createMetaData(globalRuleMetaData, new TemporaryConfigurationProperties(new Properties()));
        MetaDataContexts metaDataContexts = mock(MetaDataContexts.class, RETURNS_DEEP_STUBS);
        when(metaDataContexts.getMetaData()).thenReturn(metaData);
        when(GlobalRulesBuilder.buildSingleRules(eq(newConfig), any(), any(ConfigurationProperties.class))).thenReturn(Collections.emptyList());
        assertThrows(Exception.class, () -> new GlobalConfigurationManager(metaDataContexts, mock(MetaDataPersistFacade.class)).alterGlobalRuleConfiguration(newConfig));
    }
    
    @Test
    void assertAlterPropertiesWithCronChanged() {
        ShardingSphereMetaData metaData = createMetaData(new RuleMetaData(Collections.emptyList()),
                new TemporaryConfigurationProperties(PropertiesBuilder.build(new Property(TemporaryConfigurationPropertyKey.PROXY_META_DATA_COLLECTOR_CRON.getKey(), "0/10 * * * * ?"))));
        MetaDataContexts metaDataContexts = mock(MetaDataContexts.class, RETURNS_DEEP_STUBS);
        when(metaDataContexts.getMetaData()).thenReturn(metaData);
        StatisticsCollectJobCronUpdateListener listener = mock(StatisticsCollectJobCronUpdateListener.class);
        when(ShardingSphereServiceLoader.getServiceInstances(StatisticsCollectJobCronUpdateListener.class)).thenReturn(Collections.singleton(listener));
        GlobalConfigurationManager manager = new GlobalConfigurationManager(metaDataContexts, mock(MetaDataPersistFacade.class));
        manager.alterProperties(PropertiesBuilder.build(new Property(TemporaryConfigurationPropertyKey.PROXY_META_DATA_COLLECTOR_CRON.getKey(), "0/20 * * * * ?")));
        verify(metaDataContexts).update(any(ShardingSphereMetaData.class), any(MetaDataPersistFacade.class));
        verify(listener).updated();
    }
    
    @Test
    void assertAlterPropertiesWithoutCronChange() {
        MetaDataContexts metaDataContexts = mock(MetaDataContexts.class, RETURNS_DEEP_STUBS);
        when(metaDataContexts.getMetaData().getTemporaryProps().getValue(TemporaryConfigurationPropertyKey.PROXY_META_DATA_COLLECTOR_CRON)).thenReturn("0/10 * * * * ?");
        when(metaDataContexts.getMetaData().getProtocolType()).thenReturn(databaseType);
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class);
        when(database.getName()).thenReturn("foo_db");
        when(metaDataContexts.getMetaData().getAllDatabases()).thenReturn(Collections.singleton(database));
        when(metaDataContexts.getMetaData().getGlobalRuleMetaData()).thenReturn(new RuleMetaData(Collections.emptyList()));
        when(metaDataContexts.getMetaData().getProps()).thenReturn(new ConfigurationProperties(new Properties()));
        GlobalConfigurationManager manager = new GlobalConfigurationManager(metaDataContexts, mock(MetaDataPersistFacade.class));
        manager.alterProperties(PropertiesBuilder.build(new Property(TemporaryConfigurationPropertyKey.PROXY_META_DATA_COLLECTOR_CRON.getKey(), "0/10 * * * * ?")));
        verify(metaDataContexts).update(any(ShardingSphereMetaData.class), any(MetaDataPersistFacade.class));
    }
    
    @Test
    void assertAlterPropertiesWithConcurrentDatabaseReplacement() throws Exception {
        ShardingSphereTable previousTable = new ShardingSphereTable("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        MetaDataContexts metaDataContexts = new MetaDataContexts(createBindingMetaData(previousTable), new ShardingSphereStatistics());
        MetaDataPersistFacade persistFacade = mock(MetaDataPersistFacade.class, RETURNS_DEEP_STUBS);
        StatisticsPersistService statisticsPersistService = persistFacade.getStatisticsService();
        CountDownLatch loadingStatistics = new CountDownLatch(1);
        CountDownLatch publish = new CountDownLatch(1);
        doAnswer(invocation -> {
            loadingStatistics.countDown();
            assertTrue(publish.await(5L, TimeUnit.SECONDS));
            return new ShardingSphereStatistics();
        }).when(statisticsPersistService).load(any(ShardingSphereMetaData.class));
        GlobalConfigurationManager manager = new GlobalConfigurationManager(metaDataContexts, persistFacade);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            CompletableFuture<Void> alterProperties = CompletableFuture.runAsync(() -> manager.alterProperties(new Properties()), executor);
            assertTrue(loadingStatistics.await(5L, TimeUnit.SECONDS));
            ShardingSphereTable changedTable = new ShardingSphereTable("foo_tbl",
                    Collections.singleton(new ShardingSphereColumn("foo_col", Types.INTEGER, false, false, false, true, false, true)), Collections.emptyList(), Collections.emptyList());
            ShardingSphereStatistics changedStatistics = new ShardingSphereStatistics();
            metaDataContexts.update(new MetaDataContexts(createBindingMetaData(changedTable), changedStatistics));
            publish.countDown();
            alterProperties.get(5L, TimeUnit.SECONDS);
            assertTrue(previousTable.isBindingInvalidated());
            ShardingSphereTable actualTable = metaDataContexts.getMetaData().getDatabase("foo_db").getSchema("foo_schema").getTable("foo_tbl");
            assertTrue(actualTable.containsColumn("foo_col"));
            assertFalse(changedTable.isBindingInvalidated());
            assertThat(actualTable, sameInstance(changedTable));
            assertThat(metaDataContexts.getStatistics(), sameInstance(changedStatistics));
        } finally {
            publish.countDown();
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(5L, TimeUnit.SECONDS));
        }
    }
    
    private ShardingSphereMetaData createBindingMetaData(final ShardingSphereTable table) {
        ShardingSphereDatabase database = new ShardingSphereDatabase("foo_db", databaseType, new ResourceMetaData(Collections.emptyMap()), new RuleMetaData(Collections.emptyList()),
                Collections.singleton(new ShardingSphereSchema("foo_schema", databaseType, Collections.singleton(table), Collections.emptyList())),
                new ConfigurationProperties(new Properties()));
        return new ShardingSphereMetaData(Collections.singleton(database),
                new ResourceMetaData(Collections.emptyMap()), new RuleMetaData(Collections.emptyList()), new ConfigurationProperties(new Properties()));
    }
    
    private ShardingSphereMetaData createMetaData(final RuleMetaData globalRuleMetaData, final TemporaryConfigurationProperties temporaryProps) {
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class);
        doReturn("foo_db").when(database).getName();
        doReturn(databaseType).when(database).getProtocolType();
        ShardingSphereMetaData result = new ShardingSphereMetaData(Collections.singleton(database), mock(ResourceMetaData.class), globalRuleMetaData, new ConfigurationProperties(new Properties()));
        result.getTemporaryProps().getProps().putAll(temporaryProps.getProps());
        return result;
    }
}
