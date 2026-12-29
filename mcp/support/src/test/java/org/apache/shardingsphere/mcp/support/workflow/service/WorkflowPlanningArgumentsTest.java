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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkflowPlanningArgumentsTest {
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("getStringArgumentCases")
    void assertGetStringArgument(final String name, final Map<String, Object> rawArgs, final String expectedValue) {
        assertThat(new WorkflowPlanningArguments(rawArgs).getStringArgument("name"), is(expectedValue));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("getBooleanArgumentCases")
    void assertGetBooleanArgument(final String name, final Map<String, Object> rawArgs, final Boolean expectedValue) {
        assertThat(new WorkflowPlanningArguments(rawArgs).getBooleanArgument("enabled"), is(expectedValue));
    }
    
    @Test
    void assertApplyStringArgument() {
        AtomicReference<String> actual = new AtomicReference<>("unchanged");
        new WorkflowPlanningArguments(Map.of("name", " foo_name ")).applyStringArgument("name", actual::set);
        assertThat(actual.get(), is("foo_name"));
    }
    
    @Test
    void assertApplyStringArgumentWithMissingArgument() {
        AtomicReference<String> actual = new AtomicReference<>("unchanged");
        new WorkflowPlanningArguments(Map.of()).applyStringArgument("name", actual::set);
        assertThat(actual.get(), is("unchanged"));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("getMapArgumentCases")
    void assertGetMapArgument(final String name, final Map<String, Object> rawArgs, final Map<String, String> expectedValue) {
        assertThat(new WorkflowPlanningArguments(rawArgs).getMapArgument("props"), is(expectedValue));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("getAlgorithmPropertyMapArgumentCases")
    void assertGetAlgorithmPropertyMapArgument(final String name, final Map<String, Object> rawArgs, final Map<String, String> expectedValue) {
        assertThat(new WorkflowPlanningArguments(rawArgs).getAlgorithmPropertyMapArgument("props", "primary"), is(expectedValue));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("getSecretReferenceMapArgumentCases")
    void assertGetSecretReferenceMapArgument(final String name, final Map<String, Object> rawArgs, final boolean expectedMalformed) {
        assertTrue(new WorkflowPlanningArguments(rawArgs).getSecretReferenceMapArgument("props").get("aes-key-value").isMalformed() == expectedMalformed);
    }
    
    private static Stream<Arguments> getStringArgumentCases() {
        return Stream.of(
                Arguments.of("missing string", Map.of(), ""),
                Arguments.of("trimmed string", Map.of("name", " foo_name "), "foo_name"),
                Arguments.of("number string", Map.of("name", 42), "42"));
    }
    
    private static Stream<Arguments> getBooleanArgumentCases() {
        return Stream.of(Arguments.of("missing boolean", Map.of(), null), Arguments.of("true boolean", Map.of("enabled", true), true), Arguments.of("false boolean", Map.of("enabled", false), false));
    }
    
    private static Stream<Arguments> getMapArgumentCases() {
        return Stream.of(
                Arguments.of("missing map", Map.of(), Map.of()),
                Arguments.of("map argument", Map.of("props", Map.of("aes-key-value", "123456", "digest-algorithm-name", "SHA-1")), Map.of("aes-key-value", "123456", "digest-algorithm-name", "SHA-1")),
                Arguments.of("empty map", Map.of("props", Map.of()), Map.of()));
    }
    
    private static Stream<Arguments> getAlgorithmPropertyMapArgumentCases() {
        return Stream.of(
                Arguments.of("secret reference object", Map.of("props", Map.of("aes-key-value", Map.of("secret_ref", "placeholder://secret-value-1"))),
                        Map.of("aes-key-value", "secret_reference:primary.aes-key-value")),
                Arguments.of("literal map argument", Map.of("props", Map.of("digest-algorithm-name", "SHA-256")), Map.of("digest-algorithm-name", "SHA-256")),
                Arguments.of("missing properties", Map.of(), Map.of()));
    }
    
    private static Stream<Arguments> getSecretReferenceMapArgumentCases() {
        return Stream.of(
                Arguments.of("valid secret reference", Map.of("props", Map.of("aes-key-value", Map.of("secret_ref", "placeholder://secret-value-1"))), false),
                Arguments.of("malformed secret reference", Map.of("props", Map.of("aes-key-value", Map.of("label", "placeholder"))), true),
                Arguments.of("empty secret reference", Map.of("props", Map.of("aes-key-value", Map.of("secret_ref", ""))), true));
    }
}
