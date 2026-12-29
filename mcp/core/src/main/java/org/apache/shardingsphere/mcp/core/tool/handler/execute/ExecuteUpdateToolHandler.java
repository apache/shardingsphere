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

package org.apache.shardingsphere.mcp.core.tool.handler.execute;

import org.apache.shardingsphere.mcp.api.capability.tool.MCPToolHandler;
import org.apache.shardingsphere.mcp.api.payload.MCPSuccessPayload;
import org.apache.shardingsphere.mcp.core.protocol.exception.MCPExecutionModeRequiredException;
import org.apache.shardingsphere.mcp.core.protocol.exception.MCPInvalidExecutionModeException;
import org.apache.shardingsphere.mcp.core.tool.payload.SQLExecutionPayload;
import org.apache.shardingsphere.mcp.core.tool.request.MCPToolArguments;
import org.apache.shardingsphere.mcp.support.MCPFeatureRequestContext;
import org.apache.shardingsphere.mcp.support.descriptor.CoreToolNames;
import org.apache.shardingsphere.mcp.support.protocol.MCPNextActionUtils;
import org.apache.shardingsphere.mcp.support.protocol.MCPPayloadFieldNames;
import org.apache.shardingsphere.mcp.support.protocol.MCPResourceHintUtils;
import org.apache.shardingsphere.mcp.support.protocol.MCPResponseMode;
import org.apache.shardingsphere.mcp.support.protocol.payload.MCPMapPayload;
import org.apache.shardingsphere.mcp.support.resource.MCPUriPathSegmentUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Execute side-effecting SQL tool handler.
 */
public final class ExecuteUpdateToolHandler implements MCPToolHandler<MCPFeatureRequestContext> {
    
    private static final String EXECUTION_MODE_EXECUTE = "execute";
    
    private static final String EXECUTION_MODE_PREVIEW = "preview";
    
    private static final List<String> EXECUTION_MODES = List.of(EXECUTION_MODE_EXECUTE, EXECUTION_MODE_PREVIEW);
    
    private static final String RESULT_KIND_PREVIEW = "preview";
    
    private static final String PREVIEW_REVIEW_GUIDANCE = "Review normalized_sql and side_effect_scope before execution. "
            + "This preview performs database-aware validation and classification; it does not guarantee rule validation, algorithm initialization, affected rows, or runtime success.";
    
    private static final String RULE_DIST_SQL_PREVIEW_REVIEW_GUIDANCE = PREVIEW_REVIEW_GUIDANCE
            + " For natural-language rule changes, prefer the matching database_gateway_plan_* workflow tool before raw execution.";
    
    private static final String PREVIEW_CONFIRMATION_REASON = "Confirm that normalized_sql and side_effect_scope still match the intended side effect before execution.";
    
    private static final String PREVIEW_EXECUTION_REASON = "Execute only after reviewing normalized_sql and side_effect_scope; preview did not validate runtime executability.";
    
    @Override
    public Class<MCPFeatureRequestContext> getContextType() {
        return MCPFeatureRequestContext.class;
    }
    
    @Override
    public String getToolName() {
        return CoreToolNames.EXECUTE_UPDATE;
    }
    
    @Override
    public MCPSuccessPayload handle(final MCPFeatureRequestContext requestContext, final Map<String, Object> arguments) {
        MCPToolArguments toolArgs = new MCPToolArguments(arguments);
        String executionMode = resolveExecutionMode(toolArgs);
        SQLExecutionToolHandlerSupport.checkExecutionArguments(toolArgs, CoreToolNames.EXECUTE_UPDATE);
        String sql = toolArgs.getStringArgument("sql");
        ClassificationResult classificationResult = checkUpdateStatement(requestContext, toolArgs, sql);
        if (EXECUTION_MODE_PREVIEW.equals(executionMode)) {
            return createPreviewResponse(toolArgs, classificationResult);
        }
        return SQLExecutionPayload.executed(requestContext.getExecutionFacade().execute(
                SQLExecutionToolHandlerSupport.createExecutionRequest(requestContext.getSessionIdentity().getSessionId(), toolArgs, sql, CoreToolNames.EXECUTE_UPDATE)));
    }
    
    private String resolveExecutionMode(final MCPToolArguments toolArgs) {
        String result = toolArgs.getStringArgument(MCPPayloadFieldNames.EXECUTION_MODE);
        if (result.isEmpty()) {
            throw new MCPExecutionModeRequiredException(CoreToolNames.EXECUTE_UPDATE, EXECUTION_MODES, createPreviewSuggestedArguments(toolArgs));
        }
        if (EXECUTION_MODE_EXECUTE.equals(result) || EXECUTION_MODE_PREVIEW.equals(result)) {
            return result;
        }
        throw new MCPInvalidExecutionModeException(CoreToolNames.EXECUTE_UPDATE, EXECUTION_MODES, createPreviewSuggestedArguments(toolArgs));
    }
    
    private Map<String, Object> createPreviewSuggestedArguments(final MCPToolArguments toolArgs) {
        Map<String, Object> result = new LinkedHashMap<>(4, 1F);
        SQLExecutionToolHandlerSupport.putIfNotEmpty(result, "database", toolArgs.getStringArgument("database"));
        SQLExecutionToolHandlerSupport.putIfNotEmpty(result, "schema", toolArgs.getStringArgument("schema"));
        SQLExecutionToolHandlerSupport.putIfNotEmpty(result, "sql", toolArgs.getStringArgument("sql"));
        result.put(MCPPayloadFieldNames.EXECUTION_MODE, EXECUTION_MODE_PREVIEW);
        return result;
    }
    
    private ClassificationResult checkUpdateStatement(final MCPFeatureRequestContext requestContext, final MCPToolArguments toolArgs, final String sql) {
        ClassificationResult classificationResult = SQLExecutionToolHandlerSupport.analyze(requestContext, toolArgs, sql);
        if (SQLExecutionToolHandlerSupport.isQueryStatement(classificationResult)) {
            throw new SQLToolMismatchException("database_gateway_execute_update does not accept read-only SQL. Use database_gateway_execute_query for read-only SQL.", CoreToolNames.EXECUTE_UPDATE,
                    CoreToolNames.EXECUTE_QUERY, classificationResult, createQuerySuggestedArguments(toolArgs, classificationResult));
        }
        return classificationResult;
    }
    
    private Map<String, Object> createQuerySuggestedArguments(final MCPToolArguments toolArgs, final ClassificationResult classificationResult) {
        Map<String, Object> result = new LinkedHashMap<>(3, 1F);
        SQLExecutionToolHandlerSupport.putIfNotEmpty(result, "database", toolArgs.getStringArgument("database"));
        SQLExecutionToolHandlerSupport.putIfNotEmpty(result, "schema", toolArgs.getStringArgument("schema"));
        result.put("sql", classificationResult.getNormalizedSql());
        return result;
    }
    
    private MCPSuccessPayload createPreviewResponse(final MCPToolArguments toolArgs, final ClassificationResult classificationResult) {
        Map<String, Object> result = new LinkedHashMap<>(17, 1F);
        result.put("response_mode", MCPResponseMode.PREVIEW);
        result.put("result_kind", RESULT_KIND_PREVIEW);
        result.put(MCPPayloadFieldNames.EXECUTION_MODE, EXECUTION_MODE_PREVIEW);
        result.put("preview_semantics", "classification_only");
        result.put("affected_rows_estimated", false);
        result.put("status", "PREVIEWED");
        result.put("would_execute", false);
        result.put("statement_class", classificationResult.getStatementClass().name().toLowerCase(Locale.ENGLISH));
        result.put("statement_type", classificationResult.getStatementType());
        result.put("normalized_sql", classificationResult.getNormalizedSql());
        result.put("side_effect_scope", createSideEffectScope(classificationResult));
        classificationResult.getTargetObjectName().ifPresent(optional -> result.put("target_object", optional));
        classificationResult.getSavepointName().ifPresent(optional -> result.put("savepoint", optional));
        result.put("review_guidance", createReviewGuidance(classificationResult));
        String reviewSummary = createReviewSummary(classificationResult);
        result.put(MCPPayloadFieldNames.SUMMARY, reviewSummary);
        Map<String, Object> suggestedArgs = createSuggestedArguments(toolArgs, classificationResult);
        result.put("suggested_arguments", suggestedArgs);
        result.put(MCPPayloadFieldNames.RESOURCES_TO_READ, createResourcesToRead(toolArgs));
        result.put("argument_provenance", createArgumentProvenance(suggestedArgs));
        result.put(MCPPayloadFieldNames.NEXT_ACTIONS, createPreviewNextActions(suggestedArgs));
        return new MCPMapPayload(result);
    }
    
    private List<Map<String, Object>> createPreviewNextActions(final Map<String, Object> suggestedArgs) {
        return MCPNextActionUtils.ordered(
                MCPNextActionUtils.askUser(PREVIEW_CONFIRMATION_REASON, List.of("execution_approved")),
                MCPNextActionUtils.dependsOn(MCPNextActionUtils.callTool(CoreToolNames.EXECUTE_UPDATE, PREVIEW_EXECUTION_REASON, suggestedArgs), 1));
    }
    
    private String createReviewSummary(final ClassificationResult classificationResult) {
        return String.format("Previewed %s statement with side-effect scope %s. It has not been executed.", classificationResult.getStatementType(),
                String.join(", ", createSideEffectScope(classificationResult)));
    }
    
    private String createReviewGuidance(final ClassificationResult classificationResult) {
        return classificationResult.isRuleDistSQL() ? RULE_DIST_SQL_PREVIEW_REVIEW_GUIDANCE : PREVIEW_REVIEW_GUIDANCE;
    }
    
    private List<String> createSideEffectScope(final ClassificationResult classificationResult) {
        return List.of(classificationResult.getSideEffectScope());
    }
    
    private Map<String, Object> createSuggestedArguments(final MCPToolArguments toolArgs, final ClassificationResult classificationResult) {
        Map<String, Object> result = new LinkedHashMap<>(6, 1F);
        result.put("database", toolArgs.getStringArgument("database"));
        String schema = toolArgs.getStringArgument("schema");
        if (!schema.isEmpty()) {
            result.put("schema", schema);
        }
        result.put("sql", classificationResult.getNormalizedSql());
        result.put(MCPPayloadFieldNames.EXECUTION_MODE, EXECUTION_MODE_EXECUTE);
        return result;
    }
    
    private Map<String, Object> createArgumentProvenance(final Map<String, Object> suggestedArgs) {
        Map<String, Object> result = new LinkedHashMap<>(suggestedArgs.size(), 1F);
        if (suggestedArgs.containsKey("database")) {
            result.put("database", "user_provided");
        }
        if (suggestedArgs.containsKey("schema")) {
            result.put("schema", "user_provided");
        }
        result.put("sql", "server_generated");
        result.put(MCPPayloadFieldNames.EXECUTION_MODE, "server_defaulted");
        return result;
    }
    
    private List<Map<String, Object>> createResourcesToRead(final MCPToolArguments toolArgs) {
        String database = toolArgs.getStringArgument("database");
        if (database.isEmpty()) {
            return List.of(MCPResourceHintUtils.create("shardingsphere://databases", "logical-database", "read_first", "Read logical databases before execution.",
                    MCPPayloadFieldNames.RESOURCES_TO_READ));
        }
        return List.of(MCPResourceHintUtils.create(String.format("shardingsphere://databases/%s/capabilities", MCPUriPathSegmentUtils.encodePathSegment(database)), "logical-database-capability",
                "read_first", "Read logical database capabilities before execution.", MCPPayloadFieldNames.RESOURCES_TO_READ));
    }
    
}
