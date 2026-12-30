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

package org.apache.shardingsphere.mcp.support.descriptor;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.apache.shardingsphere.mcp.api.capability.tool.MCPToolDescriptor;
import org.apache.shardingsphere.mcp.support.protocol.MCPModelFacingPayloadContract;
import org.apache.shardingsphere.mcp.support.protocol.MCPPayloadFieldNames;
import org.apache.shardingsphere.mcp.support.workflow.model.WorkflowFieldNames;

import java.util.Collection;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;

/**
 * MCP tool descriptor validation utilities.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class MCPToolDescriptorValidationUtils {
    
    private static final Collection<String> REQUIRED_WORKFLOW_PLAN_OUTPUT_FIELDS = List.of(
            "response_mode",
            MCPPayloadFieldNames.SUMMARY,
            WorkflowFieldNames.PLAN_ID,
            "workflow_kind",
            "status",
            "missing_required_inputs",
            "clarification_questions",
            "elicitation_support",
            "fallback_reason",
            "issues",
            "global_steps",
            "current_step",
            "algorithm_recommendations",
            "property_requirements",
            "validation_strategy",
            "delivery_mode",
            "execution_mode",
            "intent_inference",
            "argument_provenance",
            "review_focus",
            "proxy_topology_hint",
            "distsql_artifacts",
            MCPPayloadFieldNames.RESOURCES_TO_READ,
            MCPPayloadFieldNames.NEXT_ACTIONS);
    
    private static final Collection<String> REQUIRED_WORKFLOW_PLAN_SCHEMA_FIELDS = List.of(
            "response_mode",
            WorkflowFieldNames.PLAN_ID,
            "workflow_kind",
            "status",
            "missing_required_inputs",
            MCPPayloadFieldNames.RESOURCES_TO_READ,
            MCPPayloadFieldNames.NEXT_ACTIONS);
    
    private static final Collection<String> REQUIRED_WORKFLOW_PLAN_META_FIELDS = List.of(
            "org.apache.shardingsphere/workflow-kind",
            "org.apache.shardingsphere/artifact-categories",
            "org.apache.shardingsphere/side-effect-scope",
            "org.apache.shardingsphere/related-resource-uris",
            "org.apache.shardingsphere/follow-up-tools");
    
    /**
     * Validate required workflow planning output fields.
     *
     * @param descriptor tool descriptor
     */
    public static void validateRequiredWorkflowPlanOutputFields(final MCPToolDescriptor descriptor) {
        validateRequiredOutputFields(descriptor, REQUIRED_WORKFLOW_PLAN_OUTPUT_FIELDS);
        validateRequiredWorkflowPlanSchemaFields(descriptor);
    }
    
    /**
     * Validate required workflow planning output fields with additional fields.
     *
     * @param descriptor tool descriptor
     * @param additionalFields additional required fields
     */
    public static void validateRequiredWorkflowPlanOutputFields(final MCPToolDescriptor descriptor, final Collection<String> additionalFields) {
        Collection<String> requiredFields = new LinkedList<>(REQUIRED_WORKFLOW_PLAN_OUTPUT_FIELDS);
        requiredFields.addAll(additionalFields);
        validateRequiredOutputFields(descriptor, requiredFields);
        validateRequiredWorkflowPlanSchemaFields(descriptor);
    }
    
    private static void validateRequiredWorkflowPlanSchemaFields(final MCPToolDescriptor descriptor) {
        Object required = descriptor.getOutputSchema().get("required");
        ShardingSpherePreconditions.checkState(required instanceof Collection,
                () -> new IllegalStateException(String.format("Tool `%s` outputSchema must declare required workflow fields.", descriptor.getName())));
        for (String each : REQUIRED_WORKFLOW_PLAN_SCHEMA_FIELDS) {
            ShardingSpherePreconditions.checkContains((Collection<?>) required, each,
                    () -> new IllegalStateException(String.format("Tool `%s` outputSchema must require `%s`.", descriptor.getName(), each)));
        }
    }
    
    /**
     * Validate required output fields.
     *
     * @param descriptor tool descriptor
     * @param requiredFields required fields
     */
    public static void validateRequiredOutputFields(final MCPToolDescriptor descriptor, final Collection<String> requiredFields) {
        Map<?, ?> props = (Map<?, ?>) descriptor.getOutputSchema().get("properties");
        for (String each : requiredFields) {
            ShardingSpherePreconditions.checkContainsKey(props, each, () -> new IllegalStateException(String.format("Tool `%s` outputSchema must declare `%s`.", descriptor.getName(), each)));
            Object property = props.get(each);
            ShardingSpherePreconditions.checkState(property instanceof Map,
                    () -> new IllegalStateException(String.format("Tool `%s` outputSchema property `%s` must be an object.", descriptor.getName(), each)));
            Object description = ((Map<?, ?>) property).get("description");
            checkDescription(null == description ? "" : description.toString(), String.format("Tool output field `%s.%s` description", descriptor.getName(), each));
        }
    }
    
    /**
     * Find input schema property.
     *
     * @param descriptor tool descriptor
     * @param fieldName field name
     * @return found input schema property
     */
    public static Optional<Map<?, ?>> findToolInputProperty(final MCPToolDescriptor descriptor, final String fieldName) {
        return findToolSchemaProperty(descriptor.getInputSchema(), fieldName);
    }
    
    /**
     * Find output schema property.
     *
     * @param descriptor tool descriptor
     * @param fieldName field name
     * @return found output schema property
     */
    public static Optional<Map<?, ?>> findToolOutputProperty(final MCPToolDescriptor descriptor, final String fieldName) {
        return findToolSchemaProperty(descriptor.getOutputSchema(), fieldName);
    }
    
    private static Optional<Map<?, ?>> findToolSchemaProperty(final Map<String, Object> schema, final String fieldName) {
        Object props = schema.get("properties");
        if (!(props instanceof Map)) {
            return Optional.empty();
        }
        Object property = ((Map<?, ?>) props).get(fieldName);
        return property instanceof Map ? Optional.of((Map<?, ?>) property) : Optional.empty();
    }
    
    /**
     * Check whether input schema property is required.
     *
     * @param descriptor tool descriptor
     * @param fieldName field name
     * @return whether input schema property is required
     */
    public static boolean isRequiredToolInput(final MCPToolDescriptor descriptor, final String fieldName) {
        Object required = descriptor.getInputSchema().get("required");
        return required instanceof Collection && ((Collection<?>) required).contains(fieldName);
    }
    
    /**
     * Validate that a model-facing schema does not use removed field aliases.
     *
     * @param descriptor tool descriptor
     * @param schema model-facing schema
     */
    static void validateModelFacingSchemaFields(final MCPToolDescriptor descriptor, final Map<String, Object> schema) {
        validateNoRemovedModelFacingFields(descriptor, schema);
    }
    
    private static void validateNoRemovedModelFacingFields(final MCPToolDescriptor descriptor, final Object value) {
        if (value instanceof Map) {
            validateNoRemovedModelFacingFieldMap(descriptor, (Map<?, ?>) value);
        } else if (value instanceof Collection) {
            for (Object each : (Collection<?>) value) {
                validateNoRemovedModelFacingFields(descriptor, each);
            }
        }
    }
    
    private static void validateNoRemovedModelFacingFieldMap(final MCPToolDescriptor descriptor, final Map<?, ?> value) {
        for (Entry<?, ?> entry : value.entrySet()) {
            String key = String.valueOf(entry.getKey());
            validateNoRemovedModelFacingField(descriptor, key);
            if ("required".equals(key)) {
                validateNoRemovedModelFacingRequiredFields(descriptor, entry.getValue());
            }
            validateNoRemovedModelFacingFields(descriptor, entry.getValue());
        }
    }
    
    private static void validateNoRemovedModelFacingRequiredFields(final MCPToolDescriptor descriptor, final Object value) {
        if (!(value instanceof Collection)) {
            return;
        }
        for (Object each : (Collection<?>) value) {
            validateNoRemovedModelFacingField(descriptor, String.valueOf(each));
        }
    }
    
    private static void validateNoRemovedModelFacingField(final MCPToolDescriptor descriptor, final String fieldName) {
        ShardingSpherePreconditions.checkState(!MCPModelFacingPayloadContract.isRemovedFieldName(fieldName),
                () -> new IllegalStateException(String.format("Tool `%s` model-facing contract must use canonical fields instead of removed `%s`.", descriptor.getName(), fieldName)));
    }
    
    /**
     * Validate required workflow planning metadata fields.
     *
     * @param descriptor tool descriptor
     */
    public static void validateRequiredWorkflowPlanMetaFields(final MCPToolDescriptor descriptor) {
        validateRequiredMetaFields(descriptor, REQUIRED_WORKFLOW_PLAN_META_FIELDS);
    }
    
    /**
     * Validate required metadata fields.
     *
     * @param descriptor tool descriptor
     * @param requiredFields required fields
     */
    public static void validateRequiredMetaFields(final MCPToolDescriptor descriptor, final Collection<String> requiredFields) {
        Map<String, Object> meta = descriptor.getMeta();
        for (String each : requiredFields) {
            ShardingSpherePreconditions.checkContainsKey(meta, each, () -> new IllegalStateException(String.format("Tool `%s` metadata must declare `%s`.", descriptor.getName(), each)));
        }
    }
    
    /**
     * Check description.
     *
     * @param value description value
     * @param label description label
     */
    public static void checkDescription(final String value, final String label) {
        ShardingSpherePreconditions.checkState(null != value && !value.isBlank(), () -> new IllegalStateException(String.format("%s is required.", label)));
    }
}
