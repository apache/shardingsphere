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

package org.apache.shardingsphere.mode.metadata.factory;

import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.config.database.DatabaseConfiguration;
import org.apache.shardingsphere.infra.config.database.impl.DataSourceProvidedDatabaseConfiguration;
import org.apache.shardingsphere.infra.config.props.ConfigurationProperties;
import org.apache.shardingsphere.infra.config.props.temporary.TemporaryConfigurationPropertyKey;
import org.apache.shardingsphere.infra.config.rule.RuleConfiguration;
import org.apache.shardingsphere.infra.database.DatabaseTypeEngine;
import org.apache.shardingsphere.infra.datasource.pool.props.domain.DataSourcePoolProperties;
import org.apache.shardingsphere.infra.instance.ComputeNodeInstanceContext;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabaseFactory;
import org.apache.shardingsphere.infra.metadata.database.resource.ResourceMetaData;
import org.apache.shardingsphere.infra.metadata.database.resource.node.StorageNode;
import org.apache.shardingsphere.infra.metadata.database.resource.unit.StorageUnit;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.metadata.statistics.builder.ShardingSphereStatisticsFactory;
import org.apache.shardingsphere.infra.rule.builder.global.GlobalRulesBuilder;
import org.apache.shardingsphere.mode.manager.builder.ContextManagerBuilderParameter;
import org.apache.shardingsphere.mode.metadata.MetaDataContexts;
import org.apache.shardingsphere.mode.metadata.factory.init.MetaDataContextsInitFactory;
import org.apache.shardingsphere.mode.metadata.factory.init.type.LocalConfigurationMetaDataContextsInitFactory;
import org.apache.shardingsphere.mode.metadata.factory.init.type.RegisterCenterMetaDataContextsInitFactory;
import org.apache.shardingsphere.mode.metadata.manager.resource.SwitchingResource;
import org.apache.shardingsphere.mode.metadata.persist.MetaDataPersistFacade;
import org.apache.shardingsphere.mode.metadata.persist.metadata.service.DatabaseMetaDataPersistService;
import org.apache.shardingsphere.mode.spi.repository.PersistRepository;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.stream.Collectors;

/**
 * Meta data contexts factory.
 */
@RequiredArgsConstructor
public final class MetaDataContextsFactory {
    
    private final MetaDataPersistFacade persistFacade;
    
    private final ComputeNodeInstanceContext instanceContext;
    
    /**
     * Create meta data contexts.
     *
     * @param param context manager builder parameter
     * @return meta data contexts result
     * @throws SQLException SQL exception
     */
    public MetaDataContexts create(final ContextManagerBuilderParameter param) throws SQLException {
        MetaDataContextsInitFactory initFactory = containsRegisteredDatabases(persistFacade.getRepository())
                ? new RegisterCenterMetaDataContextsInitFactory(persistFacade.getRepository(), instanceContext)
                : new LocalConfigurationMetaDataContextsInitFactory(persistFacade.getRepository(), instanceContext);
        return initFactory.create(param);
    }
    
    private boolean containsRegisteredDatabases(final PersistRepository repository) {
        return !new DatabaseMetaDataPersistService(repository).loadAllDatabaseNames().isEmpty();
    }
    
    /**
     * Create meta data contexts by switch resource.
     *
     * @param databaseName database name
     * @param switchingResource switching resource
     * @param originalMetaDataContexts original meta data contexts
     * @return meta data contexts
     */
    public MetaDataContexts createBySwitchResource(final String databaseName, final SwitchingResource switchingResource,
                                                   final MetaDataContexts originalMetaDataContexts) {
        ShardingSphereDatabase changedDatabase = createChangedDatabase(databaseName, switchingResource, null, originalMetaDataContexts);
        return createMetaDataContexts(originalMetaDataContexts.getMetaData(), changedDatabase);
    }
    
    /**
     * Create meta data contexts by alter rule.
     *
     * @param databaseName database name
     * @param ruleConfigs rule configs
     * @param originalMetaDataContexts original meta data contexts
     * @return meta data contexts
     */
    public MetaDataContexts createByAlterRule(final String databaseName, final Collection<RuleConfiguration> ruleConfigs,
                                              final MetaDataContexts originalMetaDataContexts) {
        ShardingSphereDatabase changedDatabase = createChangedDatabase(databaseName, null, ruleConfigs, originalMetaDataContexts);
        return createMetaDataContexts(originalMetaDataContexts.getMetaData(), changedDatabase);
    }
    
    /**
     * Rebuild a database using persisted configuration and validated physical tables.
     *
     * @param databaseName database name
     * @param switchingResource switching resource
     * @param original current contexts
     * @return unpublished contexts
     * @throws SQLException if loading metadata fails
     */
    public MetaDataContexts createByReload(final String databaseName, final SwitchingResource switchingResource, final MetaDataContexts original) throws SQLException {
        ShardingSphereDatabase changed = createChangedDatabaseByRebuild(databaseName, switchingResource, persistFacade.getDatabaseRuleService().load(databaseName), original);
        ConfigurationProperties props = new ConfigurationProperties(persistFacade.getPropsService().load());
        return createMetaDataContexts(original.getMetaData(), changed, persistFacade.getGlobalRuleService().load(), props);
    }
    
    private MetaDataContexts createMetaDataContexts(final ShardingSphereMetaData original, final ShardingSphereDatabase changed) {
        return createMetaDataContexts(original, changed, original.getGlobalRuleMetaData().getConfigurations(), original.getProps());
    }
    
    private MetaDataContexts createMetaDataContexts(final ShardingSphereMetaData original, final ShardingSphereDatabase changed, final Collection<RuleConfiguration> globalRuleConfigs,
                                                    final ConfigurationProperties props) {
        Collection<ShardingSphereDatabase> databases = original.getAllDatabases().stream().filter(each -> !each.getName().equals(changed.getName())).collect(Collectors.toList());
        databases.add(changed);
        RuleMetaData globalRules = new RuleMetaData(Collections.emptyList());
        ShardingSphereMetaData metaData = new ShardingSphereMetaData(databases, original.getGlobalResourceMetaData(), globalRules, props, original.getProtocolType());
        globalRules.getRules().addAll(GlobalRulesBuilder.buildRules(globalRuleConfigs, metaData.getAllDatabases(), props));
        return new MetaDataContexts(metaData, ShardingSphereStatisticsFactory.create(metaData, persistFacade.getStatisticsService().load(metaData)));
    }
    
    private ShardingSphereDatabase createChangedDatabase(final String databaseName, final SwitchingResource switchingResource, final Collection<RuleConfiguration> ruleConfigs,
                                                         final MetaDataContexts originalMetaDataContext) {
        ShardingSphereDatabase database = originalMetaDataContext.getMetaData().getDatabase(databaseName);
        ResourceMetaData effectiveResourceMetaData = getEffectiveResourceMetaData(database, switchingResource);
        Collection<RuleConfiguration> toBeCreatedRuleConfigs = null == ruleConfigs ? database.getRuleMetaData().getConfigurations() : ruleConfigs;
        DatabaseConfiguration toBeCreatedDatabaseConfig = getDatabaseConfiguration(effectiveResourceMetaData, switchingResource, toBeCreatedRuleConfigs, originalMetaDataContext);
        return createChangedDatabaseByLoad(database.getName(), toBeCreatedDatabaseConfig, originalMetaDataContext);
    }
    
    private ShardingSphereDatabase createChangedDatabaseByLoad(final String databaseName, final DatabaseConfiguration databaseConfig, final MetaDataContexts originalMetaDataContext) {
        ConfigurationProperties props = originalMetaDataContext.getMetaData().getProps();
        DatabaseType protocolType = DatabaseTypeEngine.getProtocolType(databaseConfig, props);
        Collection<ShardingSphereSchema> schemas = persistFacade.getDatabaseMetaDataFacade().getSchema().load(databaseName, protocolType);
        return ShardingSphereDatabaseFactory.create(databaseName, protocolType, databaseConfig, props, instanceContext, schemas);
    }
    
    /**
     * Create changed database by reloading schema from data sources.
     *
     * @param databaseName database name
     * @param switchingResource switching resource
     * @param ruleConfigs rule configurations
     * @param originalMetaDataContext original meta data contexts
     * @return changed database
     * @throws SQLException SQL exception
     */
    public ShardingSphereDatabase createChangedDatabaseByRebuild(final String databaseName, final SwitchingResource switchingResource, final Collection<RuleConfiguration> ruleConfigs,
                                                                 final MetaDataContexts originalMetaDataContext) throws SQLException {
        ShardingSphereDatabase database = originalMetaDataContext.getMetaData().getDatabase(databaseName);
        ResourceMetaData effectiveResourceMetaData = getEffectiveResourceMetaData(database, switchingResource);
        Collection<RuleConfiguration> toBeCreatedRuleConfigs = null == ruleConfigs ? database.getRuleMetaData().getConfigurations() : ruleConfigs;
        DatabaseConfiguration toBeCreatedDatabaseConfig = getDatabaseConfiguration(effectiveResourceMetaData, switchingResource, toBeCreatedRuleConfigs, originalMetaDataContext);
        return createChangedDatabaseByRebuild(databaseName, toBeCreatedDatabaseConfig, originalMetaDataContext);
    }
    
    private ShardingSphereDatabase createChangedDatabaseByRebuild(final String databaseName, final DatabaseConfiguration databaseConfig,
                                                                  final MetaDataContexts originalMetaDataContext) throws SQLException {
        ConfigurationProperties props = originalMetaDataContext.getMetaData().getProps();
        DatabaseType protocolType = DatabaseTypeEngine.getProtocolType(databaseConfig, props);
        return ShardingSphereDatabaseFactory.createForRefresh(databaseName, protocolType, databaseConfig, props, instanceContext,
                originalMetaDataContext.getMetaData().getDatabase(databaseName).getAllSchemas());
    }
    
    private ResourceMetaData getEffectiveResourceMetaData(final ShardingSphereDatabase database, final SwitchingResource switchingResource) {
        Map<StorageNode, DataSource> storageNodes = getStorageNodes(database.getResourceMetaData().getDataSources(), switchingResource);
        Map<String, StorageUnit> storageUnits = getStorageUnits(database.getResourceMetaData().getStorageUnits(), switchingResource);
        return new ResourceMetaData(storageNodes, storageUnits);
    }
    
    private Map<StorageNode, DataSource> getStorageNodes(final Map<StorageNode, DataSource> currentStorageNodes, final SwitchingResource switchingResource) {
        return currentStorageNodes.entrySet().stream()
                .filter(entry -> null == switchingResource || !switchingResource.getStaleDataSources().containsKey(entry.getKey()))
                .collect(Collectors.toMap(Entry::getKey, Entry::getValue, (oldValue, currentValue) -> currentValue, () -> new LinkedHashMap<>(currentStorageNodes.size(), 1F)));
    }
    
    private Map<String, StorageUnit> getStorageUnits(final Map<String, StorageUnit> currentStorageUnits, final SwitchingResource switchingResource) {
        return currentStorageUnits.entrySet().stream()
                .filter(entry -> null == switchingResource || !switchingResource.getStaleStorageUnitNames().contains(entry.getKey()))
                .collect(Collectors.toMap(Entry::getKey, Entry::getValue, (oldValue, currentValue) -> currentValue, () -> new LinkedHashMap<>(currentStorageUnits.size(), 1F)));
    }
    
    private DatabaseConfiguration getDatabaseConfiguration(final ResourceMetaData currentResourceMetaData, final SwitchingResource switchingResource,
                                                           final Collection<RuleConfiguration> toBeCreatedRuleConfigs, final MetaDataContexts metaDataContexts) {
        Map<String, DataSourcePoolProperties> propsMap = null == switchingResource ? currentResourceMetaData.getStorageUnits().entrySet().stream()
                .collect(Collectors.toMap(Entry::getKey, entry -> entry.getValue().getDataSourcePoolProperties(), (oldValue, currentValue) -> oldValue, LinkedHashMap::new))
                : switchingResource.getMergedDataSourcePoolPropertiesMap();
        boolean isInstanceConnectionEnabled = metaDataContexts.getMetaData().getTemporaryProps().<Boolean>getValue(TemporaryConfigurationPropertyKey.INSTANCE_CONNECTION_ENABLED);
        Map<StorageNode, DataSource> storageNodeDataSources = getMergedStorageNodeDataSources(currentResourceMetaData, switchingResource);
        return new DataSourceProvidedDatabaseConfiguration(storageNodeDataSources, toBeCreatedRuleConfigs, propsMap, isInstanceConnectionEnabled);
    }
    
    private Map<StorageNode, DataSource> getMergedStorageNodeDataSources(final ResourceMetaData currentResourceMetaData, final SwitchingResource switchingResource) {
        Map<StorageNode, DataSource> result = new LinkedHashMap<>(currentResourceMetaData.getDataSources());
        if (null != switchingResource && !switchingResource.getNewDataSources().isEmpty()) {
            result.putAll(switchingResource.getNewDataSources());
        }
        return result;
    }
}
