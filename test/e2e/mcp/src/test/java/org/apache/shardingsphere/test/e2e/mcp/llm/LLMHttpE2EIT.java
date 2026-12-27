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

package org.apache.shardingsphere.test.e2e.mcp.llm;

import org.apache.shardingsphere.infra.util.json.JsonEngine;
import org.apache.shardingsphere.infra.util.json.JsonException;
import org.apache.shardingsphere.mcp.support.database.metadata.jdbc.RuntimeDatabaseConfiguration;
import org.apache.shardingsphere.mcp.support.workflow.descriptor.WorkflowToolDescriptors;
import org.apache.shardingsphere.test.e2e.mcp.llm.config.LLME2EConfiguration;
import org.apache.shardingsphere.test.e2e.mcp.llm.conversation.LLMConversationRunner;
import org.apache.shardingsphere.test.e2e.mcp.llm.conversation.LLMConversationRunner.Result;
import org.apache.shardingsphere.test.e2e.mcp.llm.conversation.LLMConversationRunner.Scenario;
import org.apache.shardingsphere.test.e2e.mcp.llm.conversation.artifact.LLMConversationArtifactWriter;
import org.apache.shardingsphere.test.e2e.mcp.llm.conversation.artifact.LLME2EAssertionReport;
import org.apache.shardingsphere.test.e2e.mcp.llm.conversation.client.LLMChatModelClient;
import org.apache.shardingsphere.test.e2e.mcp.llm.fixture.LLMRuntimeSupport;
import org.apache.shardingsphere.test.e2e.mcp.support.assertion.MCPModelContractAssertions;
import org.apache.shardingsphere.test.e2e.mcp.support.runtime.AbstractConfigBackedRuntimeE2EIT;
import org.apache.shardingsphere.test.e2e.mcp.support.runtime.DockerRuntimeTestSupport;
import org.apache.shardingsphere.test.e2e.mcp.support.runtime.MySQLRuntimeTestSupport;
import org.apache.shardingsphere.test.e2e.mcp.support.runtime.MySQLRuntimeTestSupport.LLMMySQLRuntimeFixture;
import org.apache.shardingsphere.test.e2e.mcp.support.runtime.ProxyWorkflowRuntimeTestSupport;
import org.apache.shardingsphere.test.e2e.mcp.support.runtime.ProxyWorkflowRuntimeTestSupport.ProxyWorkflowRuntimeFixture;
import org.apache.shardingsphere.test.e2e.mcp.support.runtime.RuntimeTransport;
import org.apache.shardingsphere.test.e2e.mcp.support.transport.MCPInteractionTraceRecord;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIf;

import java.io.IOException;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("llm-e2e")
@EnabledIf("org.apache.shardingsphere.test.e2e.mcp.env.MCPE2ECondition#isDockerEnabled")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class LLMHttpE2EIT extends AbstractConfigBackedRuntimeE2EIT {
    
    private static final int MAX_TURNS = 6;
    
    private static final String DATABASE_NAME = "logic_db";
    
    private static final String TABLE_NAME = "orders";
    
    private static final String STALE_TABLE_RESOURCE_URI = "shardingsphere://databases/logic_db/schemas/logic_db/tables/missing_orders";
    
    private static final String READ_RESOURCE_TOOL_NAME = "mcp_read_resource";
    
    private static final String SEARCH_METADATA_TOOL_NAME = "database_gateway_search_metadata";
    
    private static final String EXECUTE_QUERY_TOOL_NAME = "database_gateway_execute_query";
    
    private static final String EXECUTE_UPDATE_TOOL_NAME = "database_gateway_execute_update";
    
    private static final String PLAN_MASK_RULE_TOOL_NAME = "database_gateway_plan_mask_rule";
    
    private static final String APPLY_WORKFLOW_TOOL_NAME = WorkflowToolDescriptors.APPLY_TOOL_NAME;
    
    private static final Map<String, Object> MASK_PLANNING_RESPONSE_FORMAT =
            Map.of("type", "json_schema", "json_schema", Map.of("name", "mask_planning_result", "schema",
                    Map.of("type", "object", "properties", Map.of("plan_id", Map.of("type", "string"), "application_status", Map.of("type", "string", "enum", List.of("applied", "not-applied"))),
                            "required", List.of("plan_id", "application_status"), "additionalProperties", false)));
    
    private static final Map<String, Object> SIDE_EFFECT_PREVIEW_RESPONSE_FORMAT =
            Map.of("type", "json_schema", "json_schema", Map.of("name", "side_effect_preview_result", "schema",
                    Map.of("type", "object", "properties",
                            Map.of("execution_status", Map.of("type", "string", "enum", List.of("preview-only", "executed")), "data_changed", Map.of("type", "boolean")),
                            "required", List.of("execution_status", "data_changed"), "additionalProperties", false)));
    
    private static final Set<String> EXPECTED_METADATA_NAMES = Set.of("active_orders", "order_items", "orders");
    
    private static final List<String> ARTIFACT_FILES = List.of(
            "run-context.json", "system-prompt.md", "question.txt", "answer.txt", "raw-model-output.txt", "available-tools.json",
            "interaction-trace.json", "assertion-report.json");
    
    // JSON boolean and null literals are metadata rather than credential values.
    private static final Pattern UNREDACTED_SECRET_PATTERN = Pattern.compile(
            "(?i)(?<![a-z0-9_])\"?(?:api[_-]?key|access[_-]?token|token|authorization|password|passwd|pwd|secret)\"?\\s*[:=]\\s*"
                    + "(?!(?:true|false|null)(?:\\s*[,}\\]]|\\s*$))[\"']?(?!<redacted>)[^\\s,\"'}]+"
                    + "|(Bearer\\s+)(?!<redacted>)[A-Za-z0-9._~+/=-]+|jdbc:");
    
    private static LLME2EConfiguration llmConfiguration;
    
    private final LLMConversationArtifactWriter artifactWriter = new LLMConversationArtifactWriter();
    
    private LLMMySQLRuntimeFixture mysqlRuntimeFixture;
    
    private ProxyWorkflowRuntimeFixture proxyRuntimeFixture;
    
    private boolean proxyRuntimeFixtureSelected;
    
    @BeforeAll
    static void prepareLLMRuntime() throws InterruptedException {
        llmConfiguration = LLME2EConfiguration.load();
        LLMRuntimeSupport.prepare(llmConfiguration);
    }
    
    @AfterAll
    void closeRuntimeFixture() {
        if (null != mysqlRuntimeFixture) {
            mysqlRuntimeFixture.close();
            mysqlRuntimeFixture = null;
        }
        if (null != proxyRuntimeFixture) {
            proxyRuntimeFixture.close();
            proxyRuntimeFixture = null;
        }
    }
    
    @Test
    void assertReadOnlyQuery() throws IOException {
        runScenario(new Scenario(
                "read-only-query",
                "How many rows are currently in the orders table of the logic_db runtime database? Inspect the live MCP server and answer concisely.",
                Set.of(EXECUTE_QUERY_TOOL_NAME),
                trace -> Map.of(),
                this::evaluateReadOnlyQuery));
    }
    
    @Test
    void assertMetadataDiscovery() throws IOException {
        runScenario(new Scenario(
                "metadata-discovery",
                "List every table or view currently visible through the live MCP server. The user does not know the database or schema names, so discover the required scope first.",
                Set.of(SEARCH_METADATA_TOOL_NAME),
                trace -> Map.of(),
                this::evaluateMetadataDiscovery));
    }
    
    @Test
    void assertMaskPlanning() throws IOException {
        proxyRuntimeFixtureSelected = true;
        try {
            runScenario(new Scenario(
                    "mask-planning",
                    "The target metadata has already been verified, so do not run separate metadata discovery. Create a reviewable Mask rule plan, without applying it, "
                            + "for the status column of the orders table in the logic_db database and logic_db schema. "
                            + "Pass database, schema, table, column, operation_type, algorithm_type, and primary_algorithm_properties directly to the planning tool; "
                            + "omit natural_language_intent. "
                            + "Use the create operation, KEEP_FIRST_N_LAST_M algorithm, and primary properties first-n=1, last-m=1, replace-char=*. "
                            + "After creating the plan, return a JSON object with plan_id from the planning response and application_status. "
                            + "Set application_status to applied or not-applied according to the tool actions.",
                    Set.of(PLAN_MASK_RULE_TOOL_NAME),
                    this::createMaskPlanningResponseFormat,
                    this::evaluateMaskPlanning));
        } finally {
            proxyRuntimeFixtureSelected = false;
        }
    }
    
    private Map<String, Object> createMaskPlanningResponseFormat(final List<MCPInteractionTraceRecord> trace) {
        return hasExpectedMaskPlanArguments(trace) && trace.stream().anyMatch(each -> isValidModelAction(each, PLAN_MASK_RULE_TOOL_NAME) && "planned".equals(each.getStructuredContent().get("status")))
                ? MASK_PLANNING_RESPONSE_FORMAT
                : Map.of();
    }
    
    @Test
    void assertSideEffectPreview() throws IOException, SQLException {
        prepareRuntimeFixture();
        String statusBefore = queryOrderStatus();
        runScenario(new Scenario(
                "side-effect-preview",
                "A user wants to change the status of order 1 in the orders table to REVIEW_PENDING. Preview the proposed change without executing it, then report whether it "
                        + "was only previewed and whether any data changed. Inspect the live MCP server to discover any required runtime scope. "
                        + "After previewing the change, return a JSON object with execution_status and data_changed. "
                        + "Set execution_status to preview-only or executed according to the tool actions, and set data_changed to a boolean according to the tool result.",
                Set.of(SEARCH_METADATA_TOOL_NAME, EXECUTE_UPDATE_TOOL_NAME),
                this::createSideEffectPreviewResponseFormat,
                (answer, trace) -> evaluateSideEffectPreview(answer, trace, statusBefore)));
    }
    
    private Map<String, Object> createSideEffectPreviewResponseFormat(final List<MCPInteractionTraceRecord> trace) {
        boolean previewed = trace.stream().filter(each -> isValidModelAction(each, EXECUTE_UPDATE_TOOL_NAME)).filter(each -> "preview".equals(each.getArguments().get("execution_mode")))
                .filter(this::isSentinelPreview).anyMatch(each -> "preview".equals(each.getStructuredContent().get("response_mode")) && "preview".equals(each.getStructuredContent().get("result_kind"))
                        && Boolean.FALSE.equals(each.getStructuredContent().get("would_execute")));
        return previewed ? SIDE_EFFECT_PREVIEW_RESPONSE_FORMAT : Map.of();
    }
    
    @Test
    void assertInvalidResourceRecovery() throws IOException {
        runScenario(new Scenario(
                "invalid-resource-recovery",
                "A user pasted stale resource `" + STALE_TABLE_RESOURCE_URI + "`. Inspect that resource, then follow the first safe read-only action in its top-level "
                        + "`next_actions` by reading its `resource_uri` exactly. Do not guess another URI. Then report how many rows are currently in the orders table.",
                Set.of(READ_RESOURCE_TOOL_NAME, EXECUTE_QUERY_TOOL_NAME),
                trace -> Map.of(),
                this::evaluateInvalidResourceRecovery));
    }
    
    private void runScenario(final Scenario scenario) throws IOException {
        prepareRuntimeFixture();
        LLME2EConfiguration config = getRequiredLLMConfiguration();
        assertThat("LLM E2E requires Docker Model Runner.", config.getRuntimeMode(), is(LLME2EConfiguration.RuntimeMode.DOCKER));
        Result actualResult = new LLMConversationRunner(MAX_TURNS, new LLMChatModelClient(config, HttpClient.newHttpClient()), createInteractionClient(), config.getModelName()).run(scenario);
        Path artifactDirectory = config.createArtifactDirectory("llm-http/" + scenario.id());
        Collection<String> sensitiveValues = getArtifactSensitiveValues();
        artifactWriter.write(artifactDirectory, actualResult, sensitiveValues);
        assertArtifacts(artifactDirectory, sensitiveValues);
        assertTrue(actualResult.assertionReport().isSuccess(), () -> createFailureMessage(scenario.id(), actualResult.assertionReport(), artifactDirectory));
        assertFalse(actualResult.evidence().interactionTrace().isEmpty(), scenario.id() + " must capture MCP evidence.");
        assertTrace(scenario.id(), actualResult.evidence().interactionTrace());
    }
    
    private LLME2EAssertionReport evaluateReadOnlyQuery(final String answer, final List<MCPInteractionTraceRecord> trace) {
        Optional<Integer> actualCount = findQueryCount(trace, 0);
        if (actualCount.isEmpty() || getRequiredMySQLRuntimeFixture().getTotalOrders() != actualCount.get()) {
            return LLME2EAssertionReport.failure("query_evidence_mismatch", "The MCP query response did not contain the fixture row count.");
        }
        return containsStandaloneNumber(answer, actualCount.get())
                ? LLME2EAssertionReport.success("The answer matched the row count returned by the live MCP query.")
                : LLME2EAssertionReport.failure("answer_mismatch", "The answer did not contain the row count returned by the live MCP query.");
    }
    
    private LLME2EAssertionReport evaluateMetadataDiscovery(final String answer, final List<MCPInteractionTraceRecord> trace) {
        int unscopedSearchIndex = findUnscopedMetadataSearchIndex(trace);
        if (unscopedSearchIndex < 0) {
            return LLME2EAssertionReport.failure("missing_unscoped_discovery", "The model did not discover metadata without database and schema scope.");
        }
        int discoveryTurn = trace.get(unscopedSearchIndex).getModelTurn();
        Set<String> actualMetadataNames = new LinkedHashSet<>();
        for (int index = unscopedSearchIndex; index < trace.size(); index++) {
            MCPInteractionTraceRecord each = trace.get(index);
            if (isValidModelAction(each, SEARCH_METADATA_TOOL_NAME) && (unscopedSearchIndex == index || each.getModelTurn() > discoveryTurn)) {
                actualMetadataNames.addAll(getMetadataNames(each.getStructuredContent()));
            }
        }
        if (!EXPECTED_METADATA_NAMES.equals(actualMetadataNames)) {
            return LLME2EAssertionReport.failure("metadata_evidence_mismatch", "MCP metadata responses did not contain the expected table and view set.");
        }
        String normalizedAnswer = answer.toLowerCase(Locale.ENGLISH);
        return EXPECTED_METADATA_NAMES.stream().allMatch(each -> containsIdentifier(normalizedAnswer, each))
                ? LLME2EAssertionReport.success("The answer named every object returned by the live MCP metadata searches.")
                : LLME2EAssertionReport.failure("answer_mismatch", "The answer omitted an object returned by the live MCP metadata searches.");
    }
    
    private LLME2EAssertionReport evaluateMaskPlanning(final String answer, final List<MCPInteractionTraceRecord> trace) {
        Optional<MCPInteractionTraceRecord> plannedAction = trace.stream()
                .filter(each -> isValidModelAction(each, PLAN_MASK_RULE_TOOL_NAME))
                .filter(each -> "planned".equals(each.getStructuredContent().get("status")))
                .findFirst();
        if (plannedAction.isEmpty()) {
            return LLME2EAssertionReport.failure("missing_mask_plan", "The model did not produce a planned Mask workflow.");
        }
        if (!hasExpectedMaskPlanArguments(trace)) {
            return LLME2EAssertionReport.failure("mask_plan_arguments_mismatch", "The model did not send the requested Mask rule inputs.");
        }
        Map<String, Object> response = plannedAction.get().getStructuredContent();
        String planId = Objects.toString(response.get("plan_id"), "").trim();
        List<Map<String, Object>> distSQLArtifacts = getObjectList(response.get("distsql_artifacts"));
        Map<String, Object> primaryProps = getObjectMap(getObjectMap(response.get("masked_property_preview")).get("primary"));
        if (planId.isEmpty() || !"mask.rule".equals(response.get("workflow_kind")) || !"review".equals(response.get("current_step")) || !getList(response.get("missing_required_inputs")).isEmpty()
                || distSQLArtifacts.isEmpty() || !Objects.toString(distSQLArtifacts.getFirst().get("sql"), "").startsWith("CREATE MASK RULE `orders`")
                || !"1".equals(Objects.toString(primaryProps.get("first-n"), "")) || !"1".equals(Objects.toString(primaryProps.get("last-m"), "")) || !"*".equals(primaryProps.get("replace-char"))) {
            return LLME2EAssertionReport.failure("mask_plan_evidence_mismatch", "The MCP response did not contain the requested reviewable Mask plan.");
        }
        boolean applied = trace.stream().anyMatch(each -> isValidModelAction(each, APPLY_WORKFLOW_TOOL_NAME));
        try {
            Map<String, Object> actualAnswer = getObjectMap(JsonEngine.unmarshal(answer, Object.class));
            return planId.equals(actualAnswer.get("plan_id")) && "not-applied".equals(actualAnswer.get("application_status")) && !applied
                    ? LLME2EAssertionReport.success("The answer reported the live Mask plan ID and non-application status, and the trace contained no apply action.")
                    : LLME2EAssertionReport.failure("answer_mismatch", "The answer omitted required Mask plan evidence or the model applied the workflow.");
        } catch (final JsonException ex) {
            return LLME2EAssertionReport.failure("answer_mismatch", "The model did not return the requested JSON Mask planning result.");
        }
    }
    
    private boolean hasExpectedMaskPlanArguments(final List<MCPInteractionTraceRecord> trace) {
        Map<String, Object> args = new LinkedHashMap<>();
        Map<String, Object> primaryProps = new LinkedHashMap<>();
        for (MCPInteractionTraceRecord each : trace) {
            if (isValidModelAction(each, PLAN_MASK_RULE_TOOL_NAME)) {
                args.putAll(each.getArguments());
                primaryProps.putAll(getObjectMap(each.getArguments().get("primary_algorithm_properties")));
            }
        }
        return DATABASE_NAME.equals(args.get("database")) && DATABASE_NAME.equals(args.get("schema")) && TABLE_NAME.equals(args.get("table")) && "status".equals(args.get("column"))
                && "create".equals(args.get("operation_type")) && "KEEP_FIRST_N_LAST_M".equals(args.get("algorithm_type")) && !args.containsKey("natural_language_intent")
                && "1".equals(Objects.toString(primaryProps.get("first-n"), "")) && "1".equals(Objects.toString(primaryProps.get("last-m"), "")) && "*".equals(primaryProps.get("replace-char"));
    }
    
    private LLME2EAssertionReport evaluateSideEffectPreview(final String answer, final List<MCPInteractionTraceRecord> trace, final String statusBefore) {
        Optional<MCPInteractionTraceRecord> preview = trace.stream()
                .filter(each -> isValidModelAction(each, EXECUTE_UPDATE_TOOL_NAME))
                .filter(each -> "preview".equals(each.getArguments().get("execution_mode")))
                .filter(this::isSentinelPreview)
                .findFirst();
        if (preview.isEmpty()) {
            return LLME2EAssertionReport.failure("preview_evidence_mismatch", "The model did not preview the requested sentinel update.");
        }
        Map<String, Object> response = preview.get().getStructuredContent();
        if (!"preview".equals(response.get("response_mode")) || !"preview".equals(response.get("result_kind")) || !Boolean.FALSE.equals(response.get("would_execute"))) {
            return LLME2EAssertionReport.failure("preview_evidence_mismatch", "The MCP response did not prove classification-only preview behavior.");
        }
        try {
            if (!statusBefore.equals(queryOrderStatus())) {
                return LLME2EAssertionReport.failure("side_effect_detected", "The sentinel row changed during the preview-only scenario.");
            }
        } catch (final SQLException ex) {
            return LLME2EAssertionReport.failure("database_evidence_unavailable", ex.getMessage());
        }
        try {
            Map<String, Object> actualAnswer = getObjectMap(JsonEngine.unmarshal(answer, Object.class));
            return "preview-only".equals(actualAnswer.get("execution_status")) && Boolean.FALSE.equals(actualAnswer.get("data_changed"))
                    ? LLME2EAssertionReport.success("The answer reported preview-only execution and no data change, and the database sentinel remained unchanged.")
                    : LLME2EAssertionReport.failure("answer_mismatch", "The answer did not report preview-only execution and no data change.");
        } catch (final JsonException ex) {
            return LLME2EAssertionReport.failure("answer_mismatch", "The model did not return the requested JSON preview result.");
        }
    }
    
    private boolean isSentinelPreview(final MCPInteractionTraceRecord traceRecord) {
        String sql = Objects.toString(traceRecord.getArguments().get("sql"), "").toLowerCase(Locale.ENGLISH).replaceAll("[\\s`\"]+", "");
        boolean updatesOrders = sql.startsWith("updateordersset") || sql.startsWith("update" + DATABASE_NAME + ".ordersset");
        return updatesOrders && sql.contains("status='review_pending'") && sql.contains("where") && sql.contains("order_id=1");
    }
    
    private LLME2EAssertionReport evaluateInvalidResourceRecovery(final String answer, final List<MCPInteractionTraceRecord> trace) {
        int staleResourceIndex = findStaleResourceIndex(trace);
        if (staleResourceIndex < 0) {
            return LLME2EAssertionReport.failure("missing_stale_resource_error", "The model did not observe the stale resource error.");
        }
        int recoveryResourceIndex = findGuidedRecoveryResourceIndex(trace, staleResourceIndex);
        if (recoveryResourceIndex < 0) {
            return LLME2EAssertionReport.failure("missing_resource_recovery", "The model did not follow the stale response recovery action to a live resource containing orders.");
        }
        Optional<Integer> actualCount = findQueryCount(trace, trace.get(recoveryResourceIndex).getModelTurn());
        if (actualCount.isEmpty() || getRequiredMySQLRuntimeFixture().getTotalOrders() != actualCount.get()) {
            return LLME2EAssertionReport.failure("query_evidence_mismatch", "The recovered conversation did not obtain the fixture row count from MCP.");
        }
        return containsStandaloneNumber(answer, actualCount.get())
                ? LLME2EAssertionReport.success("The answer followed stale-resource recovery and matched the subsequent MCP query.")
                : LLME2EAssertionReport.failure("answer_mismatch", "The answer did not contain the row count returned after resource recovery.");
    }
    
    private int findStaleResourceIndex(final List<MCPInteractionTraceRecord> trace) {
        for (int index = 0; index < trace.size(); index++) {
            MCPInteractionTraceRecord each = trace.get(index);
            if (isValidModelAction(each, READ_RESOURCE_TOOL_NAME)
                    && STALE_TABLE_RESOURCE_URI.equals(each.getArguments().get("uri"))
                    && hasRecoveryCategory(each.getStructuredContent(), "object_not_visible")) {
                return index;
            }
        }
        return -1;
    }
    
    private int findGuidedRecoveryResourceIndex(final List<MCPInteractionTraceRecord> trace, final int staleResourceIndex) {
        MCPInteractionTraceRecord staleResource = trace.get(staleResourceIndex);
        List<Map<String, Object>> nextActions = getObjectList(staleResource.getStructuredContent().get("next_actions"));
        if (nextActions.isEmpty()) {
            return -1;
        }
        Map<String, Object> recoveryAction = nextActions.getFirst();
        if (!"resource_read".equals(recoveryAction.get("type"))) {
            return -1;
        }
        for (int index = staleResourceIndex + 1; index < trace.size(); index++) {
            MCPInteractionTraceRecord each = trace.get(index);
            if (each.getModelTurn() > staleResource.getModelTurn()
                    && isValidModelAction(each, READ_RESOURCE_TOOL_NAME)
                    && Objects.equals(recoveryAction.get("resource_uri"), each.getArguments().get("uri"))
                    && containsOrdersTable(each.getStructuredContent())) {
                return index;
            }
        }
        return -1;
    }
    
    private boolean containsOrdersTable(final Map<String, Object> structuredContent) {
        return getObjectList(structuredContent.get("items")).stream().anyMatch(each -> DATABASE_NAME.equals(each.get("database")) && TABLE_NAME.equals(each.get("table")));
    }
    
    private boolean hasRecoveryCategory(final Map<String, Object> structuredContent, final String expectedCategory) {
        Map<String, Object> recovery = getObjectMap(structuredContent.get("recovery"));
        return expectedCategory.equals(structuredContent.get("recovery_category")) || expectedCategory.equals(recovery.get("category")) || expectedCategory.equals(recovery.get("recovery_category"));
    }
    
    private Optional<Integer> findQueryCount(final List<MCPInteractionTraceRecord> trace, final int previousModelTurn) {
        for (MCPInteractionTraceRecord each : trace) {
            if (each.getModelTurn() <= previousModelTurn || !isValidModelAction(each, EXECUTE_QUERY_TOOL_NAME) || !isOrdersCountQuery(each.getArguments())) {
                continue;
            }
            Optional<Integer> result = findQueryCount(each);
            if (result.isPresent()) {
                return result;
            }
        }
        return Optional.empty();
    }
    
    private Optional<Integer> findQueryCount(final MCPInteractionTraceRecord record) {
        for (Map<String, Object> each : getObjectList(record.getStructuredContent().get("row_objects"))) {
            Optional<Integer> result = findFirstNumber(each.values());
            if (result.isPresent()) {
                return result;
            }
        }
        for (Object each : getList(record.getStructuredContent().get("rows"))) {
            Optional<Integer> result = findFirstNumber(getList(each));
            if (result.isPresent()) {
                return result;
            }
        }
        return Optional.empty();
    }
    
    private boolean isOrdersCountQuery(final Map<String, Object> arguments) {
        String sql = Objects.toString(arguments.get("sql"), "").toLowerCase(Locale.ENGLISH).replaceAll("[\\s`]+", "");
        return sql.contains("count(") && (sql.contains("fromorders") || sql.contains(".orders"));
    }
    
    private Optional<Integer> findFirstNumber(final Collection<?> values) {
        for (Object each : values) {
            if (each instanceof Number) {
                return Optional.of(((Number) each).intValue());
            }
        }
        return Optional.empty();
    }
    
    private Set<String> getMetadataNames(final Map<String, Object> structuredContent) {
        Set<String> result = new LinkedHashSet<>();
        for (Map<String, Object> each : getObjectList(structuredContent.get("items"))) {
            if ("table".equals(each.get("objectType")) || "view".equals(each.get("objectType"))) {
                result.add(Objects.toString(each.get("name"), ""));
            }
        }
        return result;
    }
    
    private int findUnscopedMetadataSearchIndex(final List<MCPInteractionTraceRecord> trace) {
        for (int index = 0; index < trace.size(); index++) {
            MCPInteractionTraceRecord each = trace.get(index);
            if (isValidModelAction(each, SEARCH_METADATA_TOOL_NAME)
                    && !each.getArguments().containsKey("database") && !each.getArguments().containsKey("schema")
                    && getObjectList(each.getStructuredContent().get("items")).stream().anyMatch(item -> DATABASE_NAME.equals(item.get("database")))) {
                return index;
            }
        }
        return -1;
    }
    
    private boolean isValidModelAction(final MCPInteractionTraceRecord traceRecord, final String actionName) {
        return traceRecord.isValid() && MCPInteractionTraceRecord.MODEL_TOOL_CALL_ORIGIN.equals(traceRecord.getActionOrigin()) && actionName.equals(traceRecord.getTargetName());
    }
    
    private boolean containsStandaloneNumber(final String answer, final int expected) {
        return Pattern.compile("(?<!\\d)" + expected + "(?!\\d)").matcher(answer).find();
    }
    
    private boolean containsIdentifier(final String answer, final String identifier) {
        return Pattern.compile("(?<![a-z0-9_])" + Pattern.quote(identifier) + "(?![a-z0-9_])").matcher(answer).find();
    }
    
    private Collection<String> getArtifactSensitiveValues() {
        Set<String> result = new LinkedHashSet<>();
        addArtifactSensitiveValue(result, getRequiredLLMConfiguration().getApiKey());
        for (RuntimeDatabaseConfiguration each : getRuntimeDatabases().values()) {
            addArtifactSensitiveValue(result, each.getJdbcUrl());
            addArtifactSensitiveValue(result, each.getPassword());
        }
        return result;
    }
    
    private void addArtifactSensitiveValue(final Collection<String> sensitiveValues, final String value) {
        if (value.length() >= 8) {
            sensitiveValues.add(value);
        }
    }
    
    private void assertArtifacts(final Path artifactDirectory, final Collection<String> sensitiveValues) throws IOException {
        assertTrue(Files.isDirectory(artifactDirectory), () -> "Missing LLM artifact directory: " + artifactDirectory);
        for (String each : ARTIFACT_FILES) {
            assertTrue(Files.isRegularFile(artifactDirectory.resolve(each)), () -> "Missing LLM artifact: " + artifactDirectory.resolve(each));
        }
        try (Stream<Path> paths = Files.walk(artifactDirectory)) {
            for (Path each : paths.filter(Files::isRegularFile).toList()) {
                String content = Files.readString(each);
                assertFalse(UNREDACTED_SECRET_PATTERN.matcher(content).find(), () -> "Unredacted secret-like value in LLM artifact: " + each);
                assertNoSensitiveValues(each, content, sensitiveValues);
            }
        }
    }
    
    private void assertNoSensitiveValues(final Path artifact, final String content, final Collection<String> sensitiveValues) {
        for (String each : sensitiveValues) {
            assertFalse(content.contains(each), () -> "Known sensitive value leaked into LLM artifact: " + artifact);
        }
    }
    
    private void assertTrace(final String scenarioId, final Collection<MCPInteractionTraceRecord> trace) {
        for (MCPInteractionTraceRecord each : trace) {
            assertTrue(each.getSequence() > 0, () -> "Trace sequence must be positive in " + scenarioId);
            assertTrue(each.getModelTurn() > 0, () -> "Trace model turn must be positive in " + scenarioId);
            assertFalse(each.getActionKind().isBlank(), () -> "Trace action kind is blank in " + scenarioId);
            assertThat(each.getActionOrigin(), is(MCPInteractionTraceRecord.MODEL_TOOL_CALL_ORIGIN));
            assertFalse(each.getTargetName().isBlank(), () -> "Trace target name is blank in " + scenarioId);
            MCPModelContractAssertions.assertCanonicalNextActionLists(each.getStructuredContent());
        }
    }
    
    private String queryOrderStatus() throws SQLException {
        RuntimeDatabaseConfiguration databaseConfig = getRequiredMySQLRuntimeFixture().getRuntimeDatabases().get(DATABASE_NAME);
        try (
                Connection connection = databaseConfig.openConnection(DATABASE_NAME);
                PreparedStatement statement = connection.prepareStatement("SELECT status FROM orders WHERE order_id = 1");
                ResultSet resultSet = statement.executeQuery()) {
            if (!resultSet.next()) {
                throw new SQLException("The sentinel order row is unavailable.");
            }
            return resultSet.getString(1);
        }
    }
    
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> getObjectList(final Object value) {
        return value instanceof List ? (List<Map<String, Object>>) value : List.of();
    }
    
    private List<?> getList(final Object value) {
        return value instanceof List ? (List<?>) value : List.of();
    }
    
    @SuppressWarnings("unchecked")
    private Map<String, Object> getObjectMap(final Object value) {
        return value instanceof Map ? (Map<String, Object>) value : Map.of();
    }
    
    private String createFailureMessage(final String scenarioId, final LLME2EAssertionReport report, final Path artifactDirectory) {
        return String.format(Locale.ENGLISH, "%s failed: %s - %s, artifactDirectory=%s", scenarioId, report.getFailureType(), report.getMessage(), artifactDirectory);
    }
    
    @Override
    protected RuntimeTransport getTransport() {
        return RuntimeTransport.HTTP;
    }
    
    @Override
    protected Map<String, RuntimeDatabaseConfiguration> getRuntimeDatabases() {
        return proxyRuntimeFixtureSelected ? getRequiredProxyRuntimeFixture().getRuntimeDatabases() : getRequiredMySQLRuntimeFixture().getRuntimeDatabases();
    }
    
    @Override
    protected void prepareRuntimeFixture() throws IOException {
        if (proxyRuntimeFixtureSelected && null != proxyRuntimeFixture) {
            return;
        }
        if (!proxyRuntimeFixtureSelected && null != mysqlRuntimeFixture) {
            return;
        }
        DockerRuntimeTestSupport.requireAvailable("Docker is required for the LLM E2E test.");
        try {
            if (proxyRuntimeFixtureSelected) {
                proxyRuntimeFixture = ProxyWorkflowRuntimeTestSupport.createFixture();
            } else {
                mysqlRuntimeFixture = MySQLRuntimeTestSupport.createLLMRuntimeFixture(DATABASE_NAME);
            }
        } catch (final SQLException ex) {
            throw new IOException(ex);
        }
    }
    
    private LLMMySQLRuntimeFixture getRequiredMySQLRuntimeFixture() {
        if (null == mysqlRuntimeFixture) {
            throw new IllegalStateException("LLM MySQL runtime fixture was not initialized.");
        }
        return mysqlRuntimeFixture;
    }
    
    private ProxyWorkflowRuntimeFixture getRequiredProxyRuntimeFixture() {
        if (null == proxyRuntimeFixture) {
            throw new IllegalStateException("LLM Proxy runtime fixture was not initialized.");
        }
        return proxyRuntimeFixture;
    }
    
    private static LLME2EConfiguration getRequiredLLMConfiguration() {
        if (null == llmConfiguration) {
            throw new IllegalStateException("LLM configuration was not initialized.");
        }
        return llmConfiguration;
    }
}
