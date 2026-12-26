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
import org.mockito.internal.configuration.plugins.Plugins;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FirebirdInt128ColumnRegistryTest {
    
    private Map<String, Map<String, FirebirdInt128Column>> int128Columns;
    
    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() throws ReflectiveOperationException {
        int128Columns = (Map<String, Map<String, FirebirdInt128Column>>) Plugins.getMemberAccessor().get(FirebirdInt128ColumnRegistry.class.getDeclaredField("INT128_COLUMNS"),
                FirebirdInt128ColumnRegistry.class);
        int128Columns.clear();
    }
    
    @AfterEach
    void tearDown() {
        int128Columns.clear();
    }
    
    @Test
    void assertRefreshTable() {
        FirebirdInt128Column column = FirebirdInt128Column.of(1, 4);
        FirebirdInt128ColumnRegistry.refreshTable("schema_a", "table_a", Collections.singletonMap("value128", column));
        Map<String, FirebirdInt128Column> actual = int128Columns.get("SCHEMA_A.TABLE_A");
        assertThat(actual.size(), is(1));
        assertThat(actual.get("VALUE128"), is(column));
        assertThrows(UnsupportedOperationException.class, () -> actual.put("ANOTHER_COL", column));
    }
    
    @Test
    void assertRefreshTableRemovesEntryWhenEmpty() {
        int128Columns.put("SCHEMA_A.TABLE_A", Collections.singletonMap("EXISTING_COL", FirebirdInt128Column.of(0, 0)));
        FirebirdInt128ColumnRegistry.refreshTable("schema_a", "table_a", Collections.emptyMap());
        assertFalse(int128Columns.containsKey("SCHEMA_A.TABLE_A"));
    }
    
    @Test
    void assertRefreshTableWhenTableNameIsNull() {
        int128Columns.put("SENTINEL", Collections.singletonMap("EXISTING_COL", FirebirdInt128Column.of(2, 2)));
        FirebirdInt128ColumnRegistry.refreshTable("schema_a", null, Collections.singletonMap("value128", FirebirdInt128Column.of(0, 0)));
        assertTrue(int128Columns.containsKey("SENTINEL"));
    }
    
    @Test
    void assertFindInt128Column() {
        FirebirdInt128ColumnRegistry.refreshTable("schema_a", "table_a", Collections.singletonMap("value128", FirebirdInt128Column.of(1, 4)));
        Optional<FirebirdInt128Column> actual = FirebirdInt128ColumnRegistry.findInt128Column("schema_a", "table_a", "value128");
        assertTrue(actual.isPresent());
        assertThat(actual.get().getSubtype(), is(1));
        assertThat(actual.get().getScale(), is(4));
    }
    
    @Test
    void assertFindInt128ColumnOfShardingTable() {
        FirebirdInt128ColumnRegistry.refreshTable("schema_a", "table_a_0", Collections.singletonMap("value128", FirebirdInt128Column.of(0, 0)));
        assertTrue(FirebirdInt128ColumnRegistry.findInt128Column("schema_a", "table_a", "value128").isPresent());
    }
    
    @Test
    void assertFindInt128ColumnWhenAbsent() {
        FirebirdInt128ColumnRegistry.refreshTable("schema_a", "table_a", Collections.singletonMap("value128", FirebirdInt128Column.of(0, 0)));
        assertFalse(FirebirdInt128ColumnRegistry.findInt128Column("schema_a", "table_a", "other_col").isPresent());
        assertFalse(FirebirdInt128ColumnRegistry.findInt128Column("schema_a", null, "value128").isPresent());
        assertFalse(FirebirdInt128ColumnRegistry.findInt128Column("schema_a", "table_a", null).isPresent());
    }
}
