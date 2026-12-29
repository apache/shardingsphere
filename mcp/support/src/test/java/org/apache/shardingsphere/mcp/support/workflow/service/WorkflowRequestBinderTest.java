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

package org.apache.shardingsphere.mcp.support.workflow.service;

import org.apache.shardingsphere.mcp.support.workflow.model.WorkflowRequest;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

class WorkflowRequestBinderTest {
    
    @Test
    void assertBindPlanningRequestBindsCommonFieldsAndFeatureCallbacks() {
        Map<String, Object> args = new LinkedHashMap<>(14);
        args.put("plan_id", "plan-1");
        args.put("database", "logic_db");
        args.put("schema", "public");
        args.put("table", "t_order");
        args.put("column", "user_id");
        args.put("operation_type", "create");
        args.put("natural_language_intent", "encrypt the user id");
        args.put("delivery_mode", "step-by-step");
        args.put("execution_mode", "manual-only");
        args.put("algorithm_type", "MD5");
        AtomicReference<String> actualFeatureAlgorithm = new AtomicReference<>();
        WorkflowRequest actual = WorkflowRequestBinder.bindPlanningRequest(args, (request, workflowPlanningArgs) -> {
            request.setAlgorithmType(workflowPlanningArgs.getStringArgument("algorithm_type"));
            actualFeatureAlgorithm.set(workflowPlanningArgs.getStringArgument("algorithm_type"));
        });
        assertThat(actual.getPlanId(), is("plan-1"));
        assertThat(actual.getDatabase(), is("logic_db"));
        assertThat(actual.getSchema(), is("public"));
        assertThat(actual.getTable(), is("t_order"));
        assertThat(actual.getColumn(), is("user_id"));
        assertThat(actual.getOperationType(), is("create"));
        assertThat(actual.getNaturalLanguageIntent(), is("encrypt the user id"));
        assertThat(actual.getDeliveryMode(), is("step-by-step"));
        assertThat(actual.getExecutionMode(), is("manual-only"));
        assertThat(actual.getAlgorithmType(), is("MD5"));
        assertThat(actualFeatureAlgorithm.get(), is("MD5"));
    }
    
    @Test
    void assertBindPlanningRequestKeepsPlanIdValue() {
        WorkflowRequest actual = WorkflowRequestBinder.bindPlanningRequest(Map.of("plan_id", "plan_id", "database", "logic_db"), (request, workflowPlanningArgs) -> {
        });
        assertThat(actual.getPlanId(), is("plan_id"));
        assertThat(actual.getDatabase(), is("logic_db"));
    }
    
}
