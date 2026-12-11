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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FirebirdNumericColumnScaleRegistryTest {
    
    private Map<String, Map<String, Integer>> columnScales;
    
    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() throws ReflectiveOperationException {
        columnScales = (Map<String, Map<String, Integer>>) Plugins.getMemberAccessor()
                .get(FirebirdNumericColumnScaleRegistry.class.getDeclaredField("COLUMN_SCALES"), FirebirdNumericColumnScaleRegistry.class);
        columnScales.clear();
    }
    
    @AfterEach
    void tearDown() {
        columnScales.clear();
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("refreshTableRemoveCases")
    void assertRefreshTableRemovesEntry(final String name, final String schemaName, final String tableName, final Map<String, Integer> newColumnScales, final String tableKey) {
        columnScales.put(tableKey, Collections.singletonMap("EXISTING_COL", 2));
        FirebirdNumericColumnScaleRegistry.refreshTable(schemaName, tableName, newColumnScales);
        assertFalse(columnScales.containsKey(tableKey));
    }
    
    @Test
    void assertRefreshTableWhenTableNameIsNull() {
        columnScales.put("SENTINEL", Collections.singletonMap("EXISTING_COL", 2));
        FirebirdNumericColumnScaleRegistry.refreshTable("schema_a", null, Collections.singletonMap("amount_col", 4));
        assertThat(columnScales.keySet(), is(Collections.singleton("SENTINEL")));
    }
    
    @Test
    void assertRefreshTable() {
        Map<String, Integer> newColumnScales = new HashMap<>(2, 1F);
        newColumnScales.put("amount_col", 2);
        newColumnScales.put(null, 4);
        FirebirdNumericColumnScaleRegistry.refreshTable("schema_c", "table_x", newColumnScales);
        Map<String, Integer> actual = columnScales.get("SCHEMA_C.TABLE_X");
        assertThat(actual, is(Collections.singletonMap("AMOUNT_COL", 2)));
        assertThrows(UnsupportedOperationException.class, () -> actual.put("ANOTHER", 1));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("findColumnScaleEmptyCases")
    void assertFindColumnScaleWhenAbsent(final String name, final String tableName, final String columnName, final boolean registerTable, final boolean registerColumn) {
        if (registerTable) {
            columnScales.put("SCHEMA_A.TABLE_A", Collections.singletonMap(registerColumn ? "AMOUNT_COL" : "OTHER_COL", 2));
        }
        assertFalse(FirebirdNumericColumnScaleRegistry.findColumnScale("schema_a", tableName, columnName).isPresent());
    }
    
    @Test
    void assertFindColumnScale() {
        columnScales.put(".TABLE_A", Collections.singletonMap("AMOUNT_COL", 0));
        OptionalInt actual = FirebirdNumericColumnScaleRegistry.findColumnScale(null, "table_a", "amount_col");
        assertTrue(actual.isPresent());
        assertThat(actual.getAsInt(), is(0));
    }
    
    private static Stream<Arguments> refreshTableRemoveCases() {
        return Stream.of(
                Arguments.of("empty_column_scales", "schema_a", "table_a", Collections.emptyMap(), "SCHEMA_A.TABLE_A"),
                Arguments.of("empty_column_scales_without_schema", null, "table_a", Collections.emptyMap(), ".TABLE_A"),
                Arguments.of("all_column_names_are_null", "schema_b", "table_b", Collections.singletonMap(null, 2), "SCHEMA_B.TABLE_B"));
    }
    
    private static Stream<Arguments> findColumnScaleEmptyCases() {
        return Stream.of(
                Arguments.of("null_table_name", null, "amount_col", false, false),
                Arguments.of("null_column_name", "table_a", null, true, true),
                Arguments.of("table_not_registered", "table_a", "amount_col", false, false),
                Arguments.of("column_not_registered", "table_a", "amount_col", true, false));
    }
}
