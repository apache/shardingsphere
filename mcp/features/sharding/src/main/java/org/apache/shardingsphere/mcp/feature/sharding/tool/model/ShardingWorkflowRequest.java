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

package org.apache.shardingsphere.mcp.feature.sharding.tool.model;

import lombok.Getter;
import org.apache.shardingsphere.mcp.support.workflow.model.WorkflowRequest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Sharding workflow request.
 */
@Getter
public final class ShardingWorkflowRequest extends WorkflowRequest {
    
    private String ruleName = "";
    
    private String dataNodes = "";
    
    private String storageUnits = "";
    
    private String strategyType = "";
    
    private String shardingColumns = "";
    
    private String defaultStrategyType = "";
    
    private String keyGenerateColumn = "";
    
    private String keyGeneratorName = "";
    
    private String keyGeneratorType = "";
    
    private String sequenceName = "";
    
    private String keyGenerateStrategyName = "";
    
    private String componentType = "";
    
    private String componentName = "";
    
    private String allowHintDisable = "";
    
    private final List<String> referenceTables = new ArrayList<>();
    
    private final List<String> auditorNames = new ArrayList<>();
    
    private final Map<String, String> keyGeneratorProperties = new LinkedHashMap<>(8, 1F);
    
    /**
     * Merge previous and current requests.
     *
     * @param previous previous request
     * @param current current request
     * @return merged request
     */
    public static ShardingWorkflowRequest merge(final WorkflowRequest previous, final ShardingWorkflowRequest current) {
        ShardingWorkflowRequest result = copyPreviousRequest(previous);
        current.overlayTo(result);
        return result;
    }
    
    private static ShardingWorkflowRequest copyPreviousRequest(final WorkflowRequest previous) {
        return previous instanceof ShardingWorkflowRequest request ? request.copy() : copyFieldsTo(previous, new ShardingWorkflowRequest());
    }
    
    @Override
    public ShardingWorkflowRequest copy() {
        ShardingWorkflowRequest result = copyFieldsTo(this, new ShardingWorkflowRequest());
        result.setRuleName(ruleName);
        result.setDataNodes(dataNodes);
        result.setStorageUnits(storageUnits);
        result.setStrategyType(strategyType);
        result.setShardingColumns(shardingColumns);
        result.setDefaultStrategyType(defaultStrategyType);
        result.setKeyGenerateColumn(keyGenerateColumn);
        result.setKeyGeneratorName(keyGeneratorName);
        result.setKeyGeneratorType(keyGeneratorType);
        result.setSequenceName(sequenceName);
        result.setKeyGenerateStrategyName(keyGenerateStrategyName);
        result.setComponentType(componentType);
        result.setComponentName(componentName);
        result.setAllowHintDisable(allowHintDisable);
        result.getReferenceTables().addAll(referenceTables);
        result.getAuditorNames().addAll(auditorNames);
        result.getKeyGeneratorProperties().putAll(keyGeneratorProperties);
        return result;
    }
    
    /**
     * Set the sharding rule name.
     *
     * @param ruleName sharding rule name, or {@code null} for an empty string
     */
    public void setRuleName(final String ruleName) {
        this.ruleName = normalizeShardingValue(ruleName);
    }
    
    /**
     * Set the data node expression.
     *
     * @param dataNodes data node expression, or {@code null} for an empty string
     */
    public void setDataNodes(final String dataNodes) {
        this.dataNodes = normalizeShardingValue(dataNodes);
    }
    
    /**
     * Set the storage units.
     *
     * @param storageUnits storage units, or {@code null} for an empty string
     */
    public void setStorageUnits(final String storageUnits) {
        this.storageUnits = normalizeShardingValue(storageUnits);
    }
    
    /**
     * Set the sharding strategy type.
     *
     * @param strategyType sharding strategy type, or {@code null} for an empty string
     */
    public void setStrategyType(final String strategyType) {
        this.strategyType = normalizeShardingValue(strategyType);
    }
    
    /**
     * Set the sharding columns.
     *
     * @param shardingColumns sharding columns, or {@code null} for an empty string
     */
    public void setShardingColumns(final String shardingColumns) {
        this.shardingColumns = normalizeShardingValue(shardingColumns);
    }
    
    /**
     * Set the default sharding strategy type.
     *
     * @param defaultStrategyType default sharding strategy type, or {@code null} for an empty string
     */
    public void setDefaultStrategyType(final String defaultStrategyType) {
        this.defaultStrategyType = normalizeShardingValue(defaultStrategyType);
    }
    
    /**
     * Set the generated key column.
     *
     * @param keyGenerateColumn generated key column, or {@code null} for an empty string
     */
    public void setKeyGenerateColumn(final String keyGenerateColumn) {
        this.keyGenerateColumn = normalizeShardingValue(keyGenerateColumn);
    }
    
    /**
     * Set the key generator name.
     *
     * @param keyGeneratorName key generator name, or {@code null} for an empty string
     */
    public void setKeyGeneratorName(final String keyGeneratorName) {
        this.keyGeneratorName = normalizeShardingValue(keyGeneratorName);
    }
    
    /**
     * Set the key generator type.
     *
     * @param keyGeneratorType key generator type, or {@code null} for an empty string
     */
    public void setKeyGeneratorType(final String keyGeneratorType) {
        this.keyGeneratorType = normalizeShardingValue(keyGeneratorType);
    }
    
    /**
     * Set the sequence name.
     *
     * @param sequenceName sequence name, or {@code null} for an empty string
     */
    public void setSequenceName(final String sequenceName) {
        this.sequenceName = normalizeShardingValue(sequenceName);
    }
    
    /**
     * Set the key generation strategy name.
     *
     * @param keyGenerateStrategyName key generation strategy name, or {@code null} for an empty string
     */
    public void setKeyGenerateStrategyName(final String keyGenerateStrategyName) {
        this.keyGenerateStrategyName = normalizeShardingValue(keyGenerateStrategyName);
    }
    
    /**
     * Set the sharding component type.
     *
     * @param componentType sharding component type, or {@code null} for an empty string
     */
    public void setComponentType(final String componentType) {
        this.componentType = normalizeShardingValue(componentType);
    }
    
    /**
     * Set the sharding component name.
     *
     * @param componentName sharding component name, or {@code null} for an empty string
     */
    public void setComponentName(final String componentName) {
        this.componentName = normalizeShardingValue(componentName);
    }
    
    /**
     * Set the hint disable setting.
     *
     * @param allowHintDisable hint disable setting, or {@code null} for an empty string
     */
    public void setAllowHintDisable(final String allowHintDisable) {
        this.allowHintDisable = normalizeShardingValue(allowHintDisable);
    }
    
    /**
     * Put primary sharding algorithm properties.
     *
     * @param props algorithm properties
     */
    public void putAlgorithmProperties(final Map<String, String> props) {
        getPrimaryAlgorithmProperties().putAll(props);
    }
    
    /**
     * Put sharding key generator properties.
     *
     * @param props key generator properties
     */
    public void putKeyGeneratorProperties(final Map<String, String> props) {
        keyGeneratorProperties.putAll(props);
    }
    
    @Override
    public Map<String, String> getAlgorithmProperties(final String algorithmRole) {
        return "key_generator".equals(algorithmRole) ? keyGeneratorProperties : super.getAlgorithmProperties(algorithmRole);
    }
    
    private void overlayTo(final ShardingWorkflowRequest target) {
        super.overlayTo(target);
        target.setRuleName(resolveShardingValue(target.getRuleName(), ruleName));
        target.setDataNodes(resolveShardingValue(target.getDataNodes(), dataNodes));
        target.setStorageUnits(resolveShardingValue(target.getStorageUnits(), storageUnits));
        target.setStrategyType(resolveShardingValue(target.getStrategyType(), strategyType));
        target.setShardingColumns(resolveShardingValue(target.getShardingColumns(), shardingColumns));
        target.setDefaultStrategyType(resolveShardingValue(target.getDefaultStrategyType(), defaultStrategyType));
        target.setKeyGenerateColumn(resolveShardingValue(target.getKeyGenerateColumn(), keyGenerateColumn));
        target.setKeyGeneratorName(resolveShardingValue(target.getKeyGeneratorName(), keyGeneratorName));
        target.setKeyGeneratorType(resolveShardingValue(target.getKeyGeneratorType(), keyGeneratorType));
        target.setSequenceName(resolveShardingValue(target.getSequenceName(), sequenceName));
        target.setKeyGenerateStrategyName(resolveShardingValue(target.getKeyGenerateStrategyName(), keyGenerateStrategyName));
        target.setComponentType(resolveShardingValue(target.getComponentType(), componentType));
        target.setComponentName(resolveShardingValue(target.getComponentName(), componentName));
        target.setAllowHintDisable(resolveShardingValue(target.getAllowHintDisable(), allowHintDisable));
        if (!referenceTables.isEmpty()) {
            target.getReferenceTables().clear();
            target.getReferenceTables().addAll(referenceTables);
        }
        if (!auditorNames.isEmpty()) {
            target.getAuditorNames().clear();
            target.getAuditorNames().addAll(auditorNames);
        }
        target.getKeyGeneratorProperties().putAll(keyGeneratorProperties);
    }
    
    private String resolveShardingValue(final String previousValue, final String currentValue) {
        return currentValue.isEmpty() ? previousValue : currentValue;
    }
    
    private String normalizeShardingValue(final String value) {
        return null == value ? "" : value.trim();
    }
}
