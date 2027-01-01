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

package org.apache.shardingsphere.data.pipeline.core.ingest.dumper.mapper;

import org.apache.shardingsphere.infra.exception.kernel.metadata.AmbiguousIdentifierException;
import org.apache.shardingsphere.infra.metadata.database.schema.QualifiedTable;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TableAndSchemaNameMapperTest {
    
    @Test
    void assertConstructFromNull() {
        assertDoesNotThrow(() -> new TableAndSchemaNameMapper((Map<String, String>) null));
    }
    
    @Test
    void assertConstructFromValueNullMap() {
        assertNull(new TableAndSchemaNameMapper(Collections.singletonMap("t_order", null)).getSchemaName("t_order"));
    }
    
    @Test
    void assertConstructFromMap() {
        assertThat(new TableAndSchemaNameMapper(Collections.singletonMap("t_order", "public")).getSchemaName("t_order"), is("public"));
    }
    
    @Test
    void assertConstructFromCollection() {
        assertThat(new TableAndSchemaNameMapper(Arrays.asList("public.t_order", "t_order_item")).getSchemaName("t_order"), is("public"));
    }
    
    @ParameterizedTest(name = "{0} in {1}")
    @CsvSource({"Orders, east", "orders, west", "ITEMS, east"})
    void assertGetSchemaNameByTableName(final String tableName, final String expectedSchemaName) {
        TableAndSchemaNameMapper mapper = new TableAndSchemaNameMapper(Arrays.asList("east.Orders", "west.orders", "east.items"));
        assertThat(mapper.getSchemaName(tableName), is(expectedSchemaName));
    }
    
    @Test
    void assertGetSchemaNameWithAmbiguousTableName() {
        TableAndSchemaNameMapper mapper = new TableAndSchemaNameMapper(Arrays.asList("east.Orders", "west.orders"));
        assertThrows(AmbiguousIdentifierException.class, () -> mapper.getSchemaName("ORDERS"));
    }
    
    @ParameterizedTest(name = "No schema for {0}")
    @NullSource
    @ValueSource(strings = {"Orders", "unknown"})
    void assertGetSchemaNameWithoutSchema(@Nullable final String tableName) {
        Map<String, String> schemas = new HashMap<>(2, 1F);
        schemas.put("Orders", null);
        schemas.put("orders", "west");
        assertNull(new TableAndSchemaNameMapper(schemas).getSchemaName(tableName));
    }
    
    @Test
    void assertGetQualifiedTables() {
        TableAndSchemaNameMapper tableAndSchemaNameMapper = new TableAndSchemaNameMapper(Collections.singletonMap("foo_tbl", "foo_schema"));
        assertThat(tableAndSchemaNameMapper.getQualifiedTables(), is(Collections.singletonList(new QualifiedTable("foo_schema", "foo_tbl"))));
    }
    
    @Test
    void assertGetQualifiedTablesWithCaseDistinctNames() {
        Map<String, String> schemas = new HashMap<>(3, 1F);
        schemas.put("Orders", "east");
        schemas.put("orders", "west");
        schemas.put("items", null);
        TableAndSchemaNameMapper mapper = new TableAndSchemaNameMapper(schemas);
        assertThat(mapper.getQualifiedTables().stream().map(QualifiedTable::format).collect(Collectors.toList()), containsInAnyOrder("east.Orders", "west.orders"));
    }
}
