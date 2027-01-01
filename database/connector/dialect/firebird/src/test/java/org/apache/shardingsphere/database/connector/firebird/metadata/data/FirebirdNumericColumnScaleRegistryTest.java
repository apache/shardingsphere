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

package org.apache.shardingsphere.database.connector.firebird.metadata.data;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.internal.configuration.plugins.Plugins;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.OptionalInt;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FirebirdNumericColumnScaleRegistryTest {
    
    private Map<String, Map<String, Integer>> columnScales;
    
    private Map<String, Map<String, Integer>> originalColumnScales;
    
    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() throws ReflectiveOperationException {
        columnScales = (Map<String, Map<String, Integer>>) Plugins.getMemberAccessor()
                .get(FirebirdNumericColumnScaleRegistry.class.getDeclaredField("COLUMN_SCALES"), FirebirdNumericColumnScaleRegistry.class);
        originalColumnScales = new HashMap<>(columnScales);
    }
    
    @AfterEach
    void tearDown() {
        columnScales.clear();
        columnScales.putAll(originalColumnScales);
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("refreshTableArguments")
    void assertRefreshTable(final String name, final Map<String, Integer> newColumnScales, final OptionalInt expectedFooScale, final OptionalInt expectedBarScale) {
        FirebirdNumericColumnScaleRegistry.refreshTable("foo_refresh_db", "foo_tbl", Collections.singletonMap("foo_col", 2));
        FirebirdNumericColumnScaleRegistry.refreshTable("foo_refresh_db", "foo_tbl", newColumnScales);
        assertThat(FirebirdNumericColumnScaleRegistry.findColumnScale("foo_refresh_db", "foo_tbl", "foo_col"), is(expectedFooScale));
        assertThat(FirebirdNumericColumnScaleRegistry.findColumnScale("foo_refresh_db", "foo_tbl", "bar_col"), is(expectedBarScale));
    }
    
    @Test
    void assertIsLoaded() {
        assertFalse(FirebirdNumericColumnScaleRegistry.isLoaded("foo_loaded_db", "foo_tbl"));
        FirebirdNumericColumnScaleRegistry.refreshTable("foo_loaded_db", "foo_tbl", Collections.emptyMap());
        assertTrue(FirebirdNumericColumnScaleRegistry.isLoaded("FOO_LOADED_DB", "FOO_TBL"));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("findColumnScaleArguments")
    void assertFindColumnScale(final String name, final String schemaName, final String tableName, final String columnName, final OptionalInt expected) {
        FirebirdNumericColumnScaleRegistry.refreshTable("foo_find_db", "foo_tbl", Collections.singletonMap("foo_col", 0));
        assertThat(FirebirdNumericColumnScaleRegistry.findColumnScale(schemaName, tableName, columnName), is(expected));
    }
    
    private static Stream<Arguments> refreshTableArguments() {
        return Stream.of(
                Arguments.of("replaces scale", Collections.singletonMap("FOO_COL", 4), OptionalInt.of(4), OptionalInt.empty()),
                Arguments.of("replaces column", Collections.singletonMap("bar_col", 3), OptionalInt.empty(), OptionalInt.of(3)),
                Arguments.of("removes columns", Collections.emptyMap(), OptionalInt.empty(), OptionalInt.empty()));
    }
    
    private static Stream<Arguments> findColumnScaleArguments() {
        return Stream.of(
                Arguments.of("same case", "foo_find_db", "foo_tbl", "foo_col", OptionalInt.of(0)),
                Arguments.of("different case", "FOO_FIND_DB", "Foo_Tbl", "FOO_COL", OptionalInt.of(0)),
                Arguments.of("schema not registered", "bar_find_db", "foo_tbl", "foo_col", OptionalInt.empty()),
                Arguments.of("table not registered", "foo_find_db", "bar_tbl", "foo_col", OptionalInt.empty()),
                Arguments.of("column not registered", "foo_find_db", "foo_tbl", "bar_col", OptionalInt.empty()));
    }
}
