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

package org.apache.shardingsphere.mcp.feature.encrypt.tool.model;

import lombok.Getter;
import lombok.Setter;
import org.apache.shardingsphere.mcp.feature.encrypt.EncryptFeatureDefinition;
import org.apache.shardingsphere.mcp.support.workflow.model.SecretReferenceValue;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Shared encrypt workflow options.
 */
@Getter
@Setter
public final class EncryptWorkflowOptions {
    
    private Boolean requiresDecrypt;
    
    private Boolean requiresEqualityFilter;
    
    private Boolean requiresLikeQuery;
    
    private String assistedQueryAlgorithmType = "";
    
    private String likeQueryAlgorithmType = "";
    
    private String cipherColumnName = "";
    
    private String assistedQueryColumnName = "";
    
    private String likeQueryColumnName = "";
    
    private final Map<String, String> assistedQueryAlgorithmProperties = new LinkedHashMap<>(8, 1F);
    
    private final Map<String, String> likeQueryAlgorithmProperties = new LinkedHashMap<>(8, 1F);
    
    private final Map<String, SecretReferenceValue> assistedQueryAlgorithmSecretReferences = new LinkedHashMap<>(8, 1F);
    
    private final Map<String, SecretReferenceValue> likeQueryAlgorithmSecretReferences = new LinkedHashMap<>(8, 1F);
    
    /**
     * Set the assisted query algorithm type.
     *
     * @param assistedQueryAlgorithmType assisted query algorithm type, or {@code null} for an empty string
     */
    public void setAssistedQueryAlgorithmType(final String assistedQueryAlgorithmType) {
        this.assistedQueryAlgorithmType = normalize(assistedQueryAlgorithmType);
    }
    
    /**
     * Set the LIKE query algorithm type.
     *
     * @param likeQueryAlgorithmType LIKE query algorithm type, or {@code null} for an empty string
     */
    public void setLikeQueryAlgorithmType(final String likeQueryAlgorithmType) {
        this.likeQueryAlgorithmType = normalize(likeQueryAlgorithmType);
    }
    
    /**
     * Set the cipher column name.
     *
     * @param cipherColumnName cipher column name, or {@code null} for an empty string
     */
    public void setCipherColumnName(final String cipherColumnName) {
        this.cipherColumnName = normalize(cipherColumnName);
    }
    
    /**
     * Set the assisted query column name.
     *
     * @param assistedQueryColumnName assisted query column name, or {@code null} for an empty string
     */
    public void setAssistedQueryColumnName(final String assistedQueryColumnName) {
        this.assistedQueryColumnName = normalize(assistedQueryColumnName);
    }
    
    /**
     * Set the LIKE query column name.
     *
     * @param likeQueryColumnName LIKE query column name, or {@code null} for an empty string
     */
    public void setLikeQueryColumnName(final String likeQueryColumnName) {
        this.likeQueryColumnName = normalize(likeQueryColumnName);
    }
    
    Map<String, String> getAlgorithmProperties(final String algorithmRole) {
        if (EncryptFeatureDefinition.ALGORITHM_ROLE_ASSISTED_QUERY.equals(algorithmRole)) {
            return assistedQueryAlgorithmProperties;
        }
        if (EncryptFeatureDefinition.ALGORITHM_ROLE_LIKE_QUERY.equals(algorithmRole)) {
            return likeQueryAlgorithmProperties;
        }
        return Map.of();
    }
    
    Map<String, SecretReferenceValue> getSecretReferences(final String algorithmRole) {
        if (EncryptFeatureDefinition.ALGORITHM_ROLE_ASSISTED_QUERY.equals(algorithmRole)) {
            return assistedQueryAlgorithmSecretReferences;
        }
        if (EncryptFeatureDefinition.ALGORITHM_ROLE_LIKE_QUERY.equals(algorithmRole)) {
            return likeQueryAlgorithmSecretReferences;
        }
        return Map.of();
    }
    
    EncryptWorkflowOptions copy() {
        EncryptWorkflowOptions result = new EncryptWorkflowOptions();
        copyTo(result);
        return result;
    }
    
    void copyTo(final EncryptWorkflowOptions target) {
        target.setRequiresDecrypt(requiresDecrypt);
        target.setRequiresEqualityFilter(requiresEqualityFilter);
        target.setRequiresLikeQuery(requiresLikeQuery);
        target.setAssistedQueryAlgorithmType(assistedQueryAlgorithmType);
        target.setLikeQueryAlgorithmType(likeQueryAlgorithmType);
        target.setCipherColumnName(cipherColumnName);
        target.setAssistedQueryColumnName(assistedQueryColumnName);
        target.setLikeQueryColumnName(likeQueryColumnName);
        target.getAssistedQueryAlgorithmProperties().clear();
        target.getAssistedQueryAlgorithmProperties().putAll(assistedQueryAlgorithmProperties);
        target.getLikeQueryAlgorithmProperties().clear();
        target.getLikeQueryAlgorithmProperties().putAll(likeQueryAlgorithmProperties);
        target.getAssistedQueryAlgorithmSecretReferences().clear();
        target.getAssistedQueryAlgorithmSecretReferences().putAll(assistedQueryAlgorithmSecretReferences);
        target.getLikeQueryAlgorithmSecretReferences().clear();
        target.getLikeQueryAlgorithmSecretReferences().putAll(likeQueryAlgorithmSecretReferences);
    }
    
    void overlayTo(final EncryptWorkflowOptions target) {
        if (null != requiresDecrypt) {
            target.setRequiresDecrypt(requiresDecrypt);
        }
        if (null != requiresEqualityFilter) {
            target.setRequiresEqualityFilter(requiresEqualityFilter);
        }
        if (null != requiresLikeQuery) {
            target.setRequiresLikeQuery(requiresLikeQuery);
        }
        if (hasText(assistedQueryAlgorithmType)) {
            target.setAssistedQueryAlgorithmType(assistedQueryAlgorithmType);
        }
        if (hasText(likeQueryAlgorithmType)) {
            target.setLikeQueryAlgorithmType(likeQueryAlgorithmType);
        }
        if (hasText(cipherColumnName)) {
            target.setCipherColumnName(cipherColumnName);
        }
        if (hasText(assistedQueryColumnName)) {
            target.setAssistedQueryColumnName(assistedQueryColumnName);
        }
        if (hasText(likeQueryColumnName)) {
            target.setLikeQueryColumnName(likeQueryColumnName);
        }
        target.getAssistedQueryAlgorithmProperties().putAll(assistedQueryAlgorithmProperties);
        target.getLikeQueryAlgorithmProperties().putAll(likeQueryAlgorithmProperties);
        target.getAssistedQueryAlgorithmSecretReferences().putAll(assistedQueryAlgorithmSecretReferences);
        target.getLikeQueryAlgorithmSecretReferences().putAll(likeQueryAlgorithmSecretReferences);
    }
    
    private static boolean hasText(final String value) {
        return !value.isEmpty();
    }
    
    private static String normalize(final String value) {
        return null == value ? "" : value.trim();
    }
}
