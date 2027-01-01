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

package org.apache.shardingsphere.infra.metadata.identifier;

import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierCasePolicy;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierCasePolicyFactory;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierCasePolicySet;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierScope;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.LookupMode;
import org.apache.shardingsphere.infra.exception.kernel.metadata.AmbiguousIdentifierException;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShardingSphereMetaDataContainerTest {
    
    @Test
    void assertRebuild() {
        ShardingSphereMetaDataContainer<String> container = createContainer(createExactRule());
        container.rebuild(createSingleValueMap("Foo", "value_1"));
        container.rebuild(createSingleValueMap("Bar", "value_2"));
        Optional<String> actualValue = container.find(new IdentifierValue("\"Bar\""));
        assertThat(actualValue, is(Optional.of("value_2")));
    }
    
    @Test
    void assertGetAll() {
        ShardingSphereMetaDataContainer<String> container = createContainer(createExactRule());
        Map<String, String> values = new LinkedHashMap<>(2, 1F);
        values.put("Foo", "value_1");
        values.put("Bar", "value_2");
        container.rebuild(values);
        assertThat(container.getAll(), contains("value_1", "value_2"));
    }
    
    @Test
    void assertGetAllNames() {
        ShardingSphereMetaDataContainer<String> container = createContainer(createExactRule());
        Map<String, String> values = new LinkedHashMap<>(2, 1F);
        values.put("Foo", "value_1");
        values.put("Bar", "value_2");
        container.rebuild(values);
        assertThat(container.getAllNames(), contains("Foo", "Bar"));
    }
    
    @Test
    void assertFindWithExactLookup() {
        ShardingSphereMetaDataContainer<String> container = createContainer(createExactRule());
        container.rebuild(createSingleValueMap("Foo", "value_1"));
        Optional<String> actualValue = container.find(new IdentifierValue("\"Foo\""));
        assertThat(actualValue, is(Optional.of("value_1")));
    }
    
    @Test
    void assertPut() {
        ShardingSphereMetaDataContainer<String> container = createContainer(createExactRule());
        container.put("Foo", "value_1");
        assertThat(container.find(new IdentifierValue("\"Foo\"")), is(Optional.of("value_1")));
    }
    
    @Test
    void assertPutOverridesExistingValue() {
        ShardingSphereMetaDataContainer<String> container = createContainer(createExactRule());
        container.put("Foo", "value_1");
        container.put("Foo", "value_2");
        assertThat(container.find(new IdentifierValue("\"Foo\"")), is(Optional.of("value_2")));
    }
    
    @Test
    void assertPutWithAmbiguousNames() {
        ShardingSphereMetaDataContainer<String> container = createContainer(createMySQLInsensitiveRule());
        container.rebuild(createAmbiguousValueMap());
        Collection<String> actualPreviousValues = container.getAll();
        container.put("Foo", "value_3");
        assertThat(actualPreviousValues, contains("value_1", "value_2"));
        assertThat(container.getAll(), contains("value_3", "value_2"));
        AmbiguousIdentifierException actualException = assertThrows(AmbiguousIdentifierException.class, () -> container.get("FOO"));
        assertThat(actualException.getMessage(), is("Identifier 'FOO' is ambiguous, matched actual identifiers: foo, Foo."));
    }
    
    @Test
    void assertFindWithNormalizedLookup() {
        ShardingSphereMetaDataContainer<String> container = createContainer(createPostgreSQLRule());
        container.rebuild(createSingleValueMap("foo", "value_1"));
        Optional<String> actualValue = container.find(new IdentifierValue("FOO"));
        assertThat(actualValue, is(Optional.of("value_1")));
    }
    
    @Test
    void assertContainsWithNormalizedLookup() {
        ShardingSphereMetaDataContainer<String> container = createContainer(createPostgreSQLRule());
        container.rebuild(createSingleValueMap("foo", "value_1"));
        assertTrue(container.contains("FOO"));
    }
    
    @Test
    void assertContainsActualNameWithMixedCase() {
        ShardingSphereMetaDataContainer<String> container = createContainer(createPostgreSQLRule());
        container.rebuild(createSingleValueMap("Foo", "value_1"));
        assertTrue(container.contains("Foo"));
    }
    
    @Test
    void assertContainsWithExactLookupMiss() {
        ShardingSphereMetaDataContainer<String> container = createContainer(createExactRule());
        container.rebuild(createSingleValueMap("Foo", "value_1"));
        assertFalse(container.contains("foo"));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("getWithCaseFoldingArguments")
    void assertGetWithCaseFolding(final String name, final IdentifierCasePolicy policy, final String foldedName, final String lookupName, final String expected) {
        ShardingSphereMetaDataContainer<String> container = createContainer(policy);
        Map<String, String> values = new LinkedHashMap<>(2, 1F);
        values.put("Foo", "value_1");
        values.put(foldedName, "value_2");
        container.rebuild(values);
        assertThat(name, container.get(lookupName), is(expected));
    }
    
    private static Stream<Arguments> getWithCaseFoldingArguments() {
        IdentifierCasePolicy lowerCase = IdentifierCasePolicyFactory.newLowerCasePolicySet().getPolicy(IdentifierScope.TABLE);
        IdentifierCasePolicy upperCase = IdentifierCasePolicyFactory.newUpperCasePolicySet().getPolicy(IdentifierScope.TABLE);
        return Stream.of(
                Arguments.of("PostgreSQL prefers the actual name", lowerCase, "foo", "Foo", "value_1"),
                Arguments.of("PostgreSQL falls back to lower case", lowerCase, "foo", "FOO", "value_2"),
                Arguments.of("Oracle prefers the actual name", upperCase, "FOO", "Foo", "value_1"),
                Arguments.of("Oracle falls back to upper case", upperCase, "FOO", "foo", "value_2"));
    }
    
    @Test
    void assertGetWithNormalizedLookup() {
        ShardingSphereMetaDataContainer<String> container = createContainer(createPostgreSQLRule());
        container.rebuild(createSingleValueMap("foo", "value_1"));
        assertThat(container.get("FOO"), is("value_1"));
    }
    
    @Test
    void assertFindWithNormalizedLookupIgnoresNonMatchingStoredCase() {
        ShardingSphereMetaDataContainer<String> container = createContainer(createPostgreSQLRule());
        Map<String, String> values = new LinkedHashMap<>(2, 1F);
        values.put("Foo", "value_1");
        values.put("foo", "value_2");
        container.rebuild(values);
        Optional<String> actualValue = container.find(new IdentifierValue("FOO"));
        assertThat(actualValue, is(Optional.of("value_2")));
    }
    
    @Test
    void assertFindWithQuotedNormalizedLookup() {
        ShardingSphereMetaDataContainer<String> container = createContainer(createMySQLInsensitiveRule());
        container.rebuild(createSingleValueMap("t_mask", "value_1"));
        Optional<String> actualValue = container.find(new IdentifierValue("`T_MASK`"));
        assertThat(actualValue, is(Optional.of("value_1")));
    }
    
    @Test
    void assertFindPrefersExactIdentifierWhenNormalizedLookupMatchesMultipleValues() {
        ShardingSphereMetaDataContainer<String> container = createContainer(createMySQLInsensitiveRule());
        container.rebuild(createAmbiguousValueMap());
        Optional<String> actualValue = container.find(new IdentifierValue("foo"));
        assertThat(actualValue, is(Optional.of("value_2")));
    }
    
    @Test
    void assertGetPrefersExactIdentifierWhenNormalizedLookupMatchesMultipleValues() {
        ShardingSphereMetaDataContainer<String> container = createContainer(createMySQLInsensitiveRule());
        container.rebuild(createAmbiguousValueMap());
        assertThat(container.get("foo"), is("value_2"));
    }
    
    @Test
    void assertRemove() {
        ShardingSphereMetaDataContainer<String> container = createContainer(createExactRule());
        container.put("Foo", "value_1");
        String actualValue = container.remove("Foo");
        assertThat(actualValue, is("value_1"));
        assertThat(container.find(new IdentifierValue("\"Foo\"")), is(Optional.empty()));
    }
    
    @Test
    void assertRemoveReturnsNullWhenMissing() {
        ShardingSphereMetaDataContainer<String> container = createContainer(createExactRule());
        assertNull(container.remove("Foo"));
    }
    
    @Test
    void assertRemoveWithQuotedOnlyCandidate() {
        IdentifierCasePolicy policy = new IdentifierCasePolicy(LookupMode.NORMALIZED, LookupMode.NORMALIZED, each -> each, each -> each.toLowerCase(Locale.ENGLISH),
                each -> each.toLowerCase(Locale.ENGLISH), each -> each.equals(each.toLowerCase(Locale.ENGLISH)));
        ShardingSphereMetaDataContainer<String> container = createContainer(policy);
        container.rebuild(createAmbiguousValueMap());
        container.remove("foo");
        assertNull(container.get("FOO"));
        assertThat(container.find(new IdentifierValue("`FOO`")), is(Optional.of("value_1")));
    }
    
    @Test
    void assertFindReturnsEmpty() {
        ShardingSphereMetaDataContainer<String> container = createContainer(createPostgreSQLRule());
        container.rebuild(createSingleValueMap("foo", "value_1"));
        Optional<String> actualValue = container.find(new IdentifierValue("bar"));
        assertThat(actualValue, is(Optional.empty()));
    }
    
    @Test
    void assertIsEmpty() {
        ShardingSphereMetaDataContainer<String> container = createContainer(createExactRule());
        assertTrue(container.isEmpty());
        container.put("Foo", "value_1");
        assertFalse(container.isEmpty());
    }
    
    @Test
    void assertSize() {
        ShardingSphereMetaDataContainer<String> container = createContainer(createExactRule());
        assertThat(container.size(), is(0));
        container.put("Foo", "value_1");
        assertThat(container.size(), is(1));
    }
    
    @Test
    void assertFindThrowsAmbiguousIdentifierException() {
        ShardingSphereMetaDataContainer<String> container = createContainer(createMySQLInsensitiveRule());
        container.rebuild(createAmbiguousValueMap());
        AmbiguousIdentifierException actualException = assertThrows(AmbiguousIdentifierException.class, () -> container.find(new IdentifierValue("FOO")));
        assertThat(actualException.getMessage(), is("Identifier 'FOO' is ambiguous, matched actual identifiers: Foo, foo."));
    }
    
    @Test
    void assertGetThrowsAmbiguousIdentifierException() {
        ShardingSphereMetaDataContainer<String> container = createContainer(createMySQLInsensitiveRule());
        container.rebuild(createAmbiguousValueMap());
        AmbiguousIdentifierException actualException = assertThrows(AmbiguousIdentifierException.class, () -> container.get("FOO"));
        assertThat(actualException.getMessage(), is("Identifier 'FOO' is ambiguous, matched actual identifiers: Foo, foo."));
    }
    
    private ShardingSphereMetaDataContainer<String> createContainer(final IdentifierCasePolicy policy) {
        return new ShardingSphereMetaDataContainer<>(new DatabaseIdentifierContext(new IdentifierCasePolicySet(policy)), IdentifierScope.TABLE);
    }
    
    private IdentifierCasePolicy createExactRule() {
        return new IdentifierCasePolicy(LookupMode.EXACT, LookupMode.EXACT, each -> each, each -> each, each -> each, each -> true);
    }
    
    private IdentifierCasePolicy createPostgreSQLRule() {
        return new IdentifierCasePolicy(LookupMode.EXACT, LookupMode.NORMALIZED,
                each -> each, each -> each.toLowerCase(Locale.ENGLISH), each -> each.toLowerCase(Locale.ENGLISH),
                each -> each.equals(each.toLowerCase(Locale.ENGLISH)));
    }
    
    private IdentifierCasePolicy createMySQLInsensitiveRule() {
        return new IdentifierCasePolicy(LookupMode.NORMALIZED, LookupMode.NORMALIZED, each -> each, each -> each.toLowerCase(Locale.ENGLISH), each -> each.toLowerCase(Locale.ENGLISH), each -> true);
    }
    
    private Map<String, String> createSingleValueMap(final String key, final String value) {
        Map<String, String> result = new LinkedHashMap<>(1, 1F);
        result.put(key, value);
        return result;
    }
    
    private Map<String, String> createAmbiguousValueMap() {
        Map<String, String> result = new LinkedHashMap<>(2, 1F);
        result.put("Foo", "value_1");
        result.put("foo", "value_2");
        return result;
    }
}
