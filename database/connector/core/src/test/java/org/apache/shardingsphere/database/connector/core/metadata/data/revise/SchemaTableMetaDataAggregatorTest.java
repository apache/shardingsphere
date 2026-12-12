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

package org.apache.shardingsphere.database.connector.core.metadata.data.revise;

import org.apache.shardingsphere.database.connector.core.exception.RuleAndStorageMetaDataMismatchedException;
import org.apache.shardingsphere.database.connector.core.metadata.data.model.ColumnMetaData;
import org.apache.shardingsphere.database.connector.core.metadata.data.model.ConstraintMetaData;
import org.apache.shardingsphere.database.connector.core.metadata.data.model.IndexMetaData;
import org.apache.shardingsphere.database.connector.core.metadata.data.model.TableMetaData;
import org.apache.shardingsphere.database.connector.core.metadata.database.enums.TableType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.sql.Types;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SchemaTableMetaDataAggregatorTest {
    
    @Test
    void assertAggregate() {
        SchemaTableMetaDataAggregator aggregator = new SchemaTableMetaDataAggregator(false);
        Map<String, Collection<TableMetaData>> input = new LinkedHashMap<>(2, 1F);
        input.put("foo_tbl", Arrays.asList(createTableMetaData("foo_tbl_a", "foo_col_a"), createTableMetaData("foo_tbl_b", "foo_col_b")));
        input.put("bar_tbl", Collections.singletonList(createTableMetaData("bar_tbl_a", "bar_col_a")));
        Collection<TableMetaData> actual = aggregator.aggregate(input);
        Collection<String> actualNames = actual.stream().map(TableMetaData::getName).collect(Collectors.toList());
        assertThat(actualNames.size(), is(2));
        assertThat(actualNames, hasItems("foo_tbl_a", "bar_tbl_a"));
    }
    
    private TableMetaData createTableMetaData(final String tableName, final String columnName) {
        return createTableMetaData(tableName, columnName, null);
    }
    
    private TableMetaData createTableMetaData(final String tableName, final String columnName, final String storageUnitName) {
        ColumnMetaData columnMetaData = new ColumnMetaData(columnName, Types.INTEGER, true, false, true, true, false, false);
        TableMetaData result = new TableMetaData(tableName, Collections.singleton(columnMetaData), Collections.emptyList(), Collections.emptyList());
        result.setStorageUnitName(storageUnitName);
        return result;
    }
    
    private static TableMetaData createTableMetaData(final String tableName, final Collection<IndexMetaData> indexes, final Collection<ConstraintMetaData> constraints) {
        ColumnMetaData columnMetaData = new ColumnMetaData("foo_col", Types.INTEGER, true, false, true, true, false, false);
        return new TableMetaData(tableName, Collections.singleton(columnMetaData), indexes, constraints);
    }
    
    @Test
    void assertAggregateWithViolationThrowsException() {
        SchemaTableMetaDataAggregator aggregator = new SchemaTableMetaDataAggregator(true);
        Map<String, Collection<TableMetaData>> input = Collections.singletonMap("foo_tbl",
                Arrays.asList(createTableMetaData("foo_tbl_a", "foo_col_a"), createTableMetaData("foo_tbl_b", "foo_col_b")));
        RuleAndStorageMetaDataMismatchedException actual = assertThrows(RuleAndStorageMetaDataMismatchedException.class, () -> aggregator.aggregate(input));
        assertTrue(actual.getMessage().contains("foo_tbl"));
        assertTrue(actual.getMessage().contains("foo_tbl_b"));
    }
    
    @Test
    void assertAggregateWithSameStructureDifferentStorageUnitNames() {
        SchemaTableMetaDataAggregator aggregator = new SchemaTableMetaDataAggregator(true);
        TableMetaData firstTableMetaData = createTableMetaData("foo_tbl", "foo_col", "ds_0");
        TableMetaData secondTableMetaData = createTableMetaData("foo_tbl", "foo_col", "ds_1");
        Map<String, Collection<TableMetaData>> input = Collections.singletonMap("foo_tbl", Arrays.asList(firstTableMetaData, secondTableMetaData));
        Collection<TableMetaData> actual = aggregator.aggregate(input);
        assertThat(actual.size(), is(1));
        assertThat(actual.iterator().next().getName(), is("foo_tbl"));
    }
    
    @Test
    void assertAggregateWithSameStructureAndDifferentIndexOrder() {
        SchemaTableMetaDataAggregator aggregator = new SchemaTableMetaDataAggregator(true);
        TableMetaData firstTableMetaData = createTableMetaData("foo_tbl", Arrays.asList(createIndexMetaData("foo_idx_a"), createIndexMetaData("foo_idx_b")), Collections.emptyList());
        TableMetaData secondTableMetaData = createTableMetaData("foo_tbl", Arrays.asList(createIndexMetaData("foo_idx_b"), createIndexMetaData("foo_idx_a")), Collections.emptyList());
        Collection<TableMetaData> actual = aggregator.aggregate(Collections.singletonMap("foo_tbl", Arrays.asList(firstTableMetaData, secondTableMetaData)));
        assertThat(actual.size(), is(1));
        assertThat(actual.iterator().next(), sameInstance(firstTableMetaData));
        assertThat(firstTableMetaData.getIndexes(), is(Arrays.asList(createIndexMetaData("foo_idx_a"), createIndexMetaData("foo_idx_b"))));
        assertThat(secondTableMetaData.getIndexes(), is(Arrays.asList(createIndexMetaData("foo_idx_b"), createIndexMetaData("foo_idx_a"))));
    }
    
    private static IndexMetaData createIndexMetaData(final String indexName) {
        return new IndexMetaData(indexName, Collections.singletonList("foo_col"));
    }
    
    @Test
    void assertAggregateWithSameStructureAndDifferentConstraintOrder() {
        SchemaTableMetaDataAggregator aggregator = new SchemaTableMetaDataAggregator(true);
        TableMetaData firstTableMetaData = createTableMetaData("foo_tbl", Collections.emptyList(),
                Arrays.asList(new ConstraintMetaData("foo_fk_a", "foo_ref_tbl"), new ConstraintMetaData("foo_fk_b", "foo_ref_tbl")));
        TableMetaData secondTableMetaData = createTableMetaData("foo_tbl", Collections.emptyList(),
                Arrays.asList(new ConstraintMetaData("foo_fk_b", "foo_ref_tbl"), new ConstraintMetaData("foo_fk_a", "foo_ref_tbl")));
        Collection<TableMetaData> actual = aggregator.aggregate(Collections.singletonMap("foo_tbl", Arrays.asList(firstTableMetaData, secondTableMetaData)));
        assertThat(actual.size(), is(1));
        assertThat(actual.iterator().next(), sameInstance(firstTableMetaData));
        assertThat(firstTableMetaData.getConstraints(), is(Arrays.asList(new ConstraintMetaData("foo_fk_a", "foo_ref_tbl"), new ConstraintMetaData("foo_fk_b", "foo_ref_tbl"))));
        assertThat(secondTableMetaData.getConstraints(), is(Arrays.asList(new ConstraintMetaData("foo_fk_b", "foo_ref_tbl"), new ConstraintMetaData("foo_fk_a", "foo_ref_tbl"))));
    }
    
    @Test
    void assertAggregateWithSameStructureAndIdentityComparedCollection() {
        SchemaTableMetaDataAggregator aggregator = new SchemaTableMetaDataAggregator(true);
        TableMetaData firstTableMetaData = createTableMetaData("foo_tbl",
                Collections.unmodifiableCollection(Arrays.asList(createIndexMetaData("foo_idx_a"), createIndexMetaData("foo_idx_b"))), Collections.emptyList());
        TableMetaData secondTableMetaData = createTableMetaData("foo_tbl", Arrays.asList(createIndexMetaData("foo_idx_a"), createIndexMetaData("foo_idx_b")), Collections.emptyList());
        Collection<TableMetaData> actual = aggregator.aggregate(Collections.singletonMap("foo_tbl", Arrays.asList(firstTableMetaData, secondTableMetaData)));
        assertThat(actual.size(), is(1));
    }
    
    @Test
    void assertAggregateWithDifferentIndexThrowsException() {
        SchemaTableMetaDataAggregator aggregator = new SchemaTableMetaDataAggregator(true);
        TableMetaData firstTableMetaData = createTableMetaData("foo_tbl", Collections.singletonList(createIndexMetaData("foo_idx_a")), Collections.emptyList());
        IndexMetaData uniqueIndexMetaData = createIndexMetaData("foo_idx_a");
        uniqueIndexMetaData.setUnique(true);
        TableMetaData secondTableMetaData = createTableMetaData("foo_tbl", Collections.singletonList(uniqueIndexMetaData), Collections.emptyList());
        RuleAndStorageMetaDataMismatchedException actual = assertThrows(RuleAndStorageMetaDataMismatchedException.class,
                () -> aggregator.aggregate(Collections.singletonMap("foo_tbl", Arrays.asList(firstTableMetaData, secondTableMetaData))));
        assertTrue(actual.getMessage().contains("foo_tbl"));
    }
    
    @Test
    void assertAggregateWithDifferentConstraintThrowsException() {
        SchemaTableMetaDataAggregator aggregator = new SchemaTableMetaDataAggregator(true);
        TableMetaData firstTableMetaData = createTableMetaData("foo_tbl", Collections.emptyList(), Collections.singletonList(new ConstraintMetaData("foo_fk", "foo_ref_tbl")));
        TableMetaData secondTableMetaData = createTableMetaData("foo_tbl", Collections.emptyList(), Collections.singletonList(new ConstraintMetaData("foo_fk", "bar_ref_tbl")));
        RuleAndStorageMetaDataMismatchedException actual = assertThrows(RuleAndStorageMetaDataMismatchedException.class,
                () -> aggregator.aggregate(Collections.singletonMap("foo_tbl", Arrays.asList(firstTableMetaData, secondTableMetaData))));
        assertTrue(actual.getMessage().contains("foo_tbl"));
    }
    
    @Test
    void assertAggregateWithDifferentCompositeIndexColumnOrderThrowsException() {
        SchemaTableMetaDataAggregator aggregator = new SchemaTableMetaDataAggregator(true);
        Collection<ColumnMetaData> columns = Arrays.asList(createColumnMetaData("foo_idx_col_a", false), createColumnMetaData("foo_idx_col_b", false));
        IndexMetaData firstIndexMetaData = new IndexMetaData("foo_idx", new LinkedHashSet<>(Arrays.asList("foo_idx_col_a", "foo_idx_col_b")));
        IndexMetaData secondIndexMetaData = new IndexMetaData("foo_idx", new LinkedHashSet<>(Arrays.asList("foo_idx_col_b", "foo_idx_col_a")));
        TableMetaData firstTableMetaData = new TableMetaData("foo_tbl", columns, Collections.singletonList(firstIndexMetaData), Collections.emptyList());
        TableMetaData secondTableMetaData = new TableMetaData("foo_tbl", columns, Collections.singletonList(secondIndexMetaData), Collections.emptyList());
        RuleAndStorageMetaDataMismatchedException actual = assertThrows(RuleAndStorageMetaDataMismatchedException.class,
                () -> aggregator.aggregate(Collections.singletonMap("foo_tbl", Arrays.asList(firstTableMetaData, secondTableMetaData))));
        assertTrue(actual.getMessage().contains("foo_tbl"));
    }
    
    private ColumnMetaData createColumnMetaData(final String columnName, final boolean nullable) {
        return new ColumnMetaData(columnName, Types.INTEGER, true, false, true, true, false, nullable);
    }
    
    @Test
    void assertAggregateWithCommaInIndexColumnName() {
        Collection<ColumnMetaData> columns = Arrays.asList(createColumnMetaData("foo_col", false), createColumnMetaData("bar_col", false), createColumnMetaData("foo_col, bar_col", false));
        IndexMetaData singleColumn = new IndexMetaData("foo_idx", Collections.singletonList("foo_col, bar_col"));
        IndexMetaData composite = new IndexMetaData("foo_idx", Arrays.asList("foo_col", "bar_col"));
        TableMetaData firstTable = new TableMetaData("foo_tbl", columns, Collections.singletonList(singleColumn), Collections.emptyList());
        TableMetaData secondTable = new TableMetaData("foo_tbl", columns, Collections.singletonList(composite), Collections.emptyList());
        SchemaTableMetaDataAggregator aggregator = new SchemaTableMetaDataAggregator(true);
        assertThrows(RuleAndStorageMetaDataMismatchedException.class, () -> aggregator.aggregate(Collections.singletonMap("foo_tbl", Arrays.asList(firstTable, secondTable))));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("getInconsistentTableDefinitions")
    void assertAggregateWithInconsistentDefinitions(final String name, final TableMetaData firstTable, final TableMetaData secondTable) {
        SchemaTableMetaDataAggregator aggregator = new SchemaTableMetaDataAggregator(true);
        assertThrows(RuleAndStorageMetaDataMismatchedException.class, () -> aggregator.aggregate(Collections.singletonMap("foo_tbl", Arrays.asList(firstTable, secondTable))));
    }
    
    private static Stream<Arguments> getInconsistentTableDefinitions() {
        TableMetaData withIndex = createTableMetaData("foo_tbl", Collections.singletonList(createIndexMetaData("foo_idx")), Collections.emptyList());
        TableMetaData withConstraint = createTableMetaData("foo_tbl", Collections.emptyList(), Collections.singletonList(new ConstraintMetaData("foo_fk", "foo_ref")));
        TableMetaData withoutIndexOrConstraint = createTableMetaData("foo_tbl", Collections.emptyList(), Collections.emptyList());
        return Stream.of(
                Arguments.of("renamed index", withIndex, createTableMetaData("foo_tbl", Collections.singletonList(createIndexMetaData("bar_idx")), Collections.emptyList())),
                Arguments.of("missing index", withIndex, withoutIndexOrConstraint),
                Arguments.of("renamed constraint", withConstraint, createTableMetaData("foo_tbl", Collections.emptyList(), Collections.singletonList(new ConstraintMetaData("bar_fk", "foo_ref")))),
                Arguments.of("missing constraint", withConstraint, withoutIndexOrConstraint));
    }
    
    @Test
    void assertAggregateWithDifferentColumnDefinitionThrowsException() {
        SchemaTableMetaDataAggregator aggregator = new SchemaTableMetaDataAggregator(true);
        TableMetaData firstTableMetaData = new TableMetaData("foo_tbl", Collections.singletonList(createColumnMetaData("foo_col", false)), Collections.emptyList(), Collections.emptyList());
        TableMetaData secondTableMetaData = new TableMetaData("foo_tbl", Collections.singletonList(createColumnMetaData("foo_col", true)), Collections.emptyList(), Collections.emptyList());
        RuleAndStorageMetaDataMismatchedException actual = assertThrows(RuleAndStorageMetaDataMismatchedException.class,
                () -> aggregator.aggregate(Collections.singletonMap("foo_tbl", Arrays.asList(firstTableMetaData, secondTableMetaData))));
        assertTrue(actual.getMessage().contains("foo_tbl"));
    }
    
    @Test
    void assertAggregateWithDifferentColumnOrderThrowsException() {
        SchemaTableMetaDataAggregator aggregator = new SchemaTableMetaDataAggregator(true);
        Collection<ColumnMetaData> firstColumns = Arrays.asList(createColumnMetaData("foo_col_a", false), createColumnMetaData("foo_col_b", false));
        Collection<ColumnMetaData> secondColumns = Arrays.asList(createColumnMetaData("foo_col_b", false), createColumnMetaData("foo_col_a", false));
        TableMetaData firstTableMetaData = new TableMetaData("foo_tbl", firstColumns, Collections.emptyList(), Collections.emptyList());
        TableMetaData secondTableMetaData = new TableMetaData("foo_tbl", secondColumns, Collections.emptyList(), Collections.emptyList());
        RuleAndStorageMetaDataMismatchedException actual = assertThrows(RuleAndStorageMetaDataMismatchedException.class,
                () -> aggregator.aggregate(Collections.singletonMap("foo_tbl", Arrays.asList(firstTableMetaData, secondTableMetaData))));
        assertTrue(actual.getMessage().contains("foo_tbl"));
    }
    
    @Test
    void assertAggregateWithDifferentTableTypeThrowsException() {
        SchemaTableMetaDataAggregator aggregator = new SchemaTableMetaDataAggregator(true);
        TableMetaData firstTableMetaData = createTableMetaDataWithType("foo_tbl", TableType.TABLE);
        TableMetaData secondTableMetaData = createTableMetaDataWithType("foo_tbl", TableType.VIEW);
        RuleAndStorageMetaDataMismatchedException actual = assertThrows(RuleAndStorageMetaDataMismatchedException.class,
                () -> aggregator.aggregate(Collections.singletonMap("foo_tbl", Arrays.asList(firstTableMetaData, secondTableMetaData))));
        assertTrue(actual.getMessage().contains("foo_tbl"));
    }
    
    private TableMetaData createTableMetaDataWithType(final String tableName, final TableType type) {
        return new TableMetaData(tableName, Collections.singletonList(createColumnMetaData("foo_col", false)), Collections.emptyList(), Collections.emptyList(), type);
    }
    
    @Test
    void assertAggregateWithAdditionalIndexThrowsException() {
        SchemaTableMetaDataAggregator aggregator = new SchemaTableMetaDataAggregator(true);
        IndexMetaData indexMetaData = createIndexMetaData("foo_idx_a");
        TableMetaData firstTableMetaData = createTableMetaData("foo_tbl", Collections.singletonList(indexMetaData), Collections.emptyList());
        TableMetaData secondTableMetaData = createTableMetaData("foo_tbl", Arrays.asList(indexMetaData, createIndexMetaData("foo_idx_b")), Collections.emptyList());
        RuleAndStorageMetaDataMismatchedException actual = assertThrows(RuleAndStorageMetaDataMismatchedException.class,
                () -> aggregator.aggregate(Collections.singletonMap("foo_tbl", Arrays.asList(firstTableMetaData, secondTableMetaData))));
        assertTrue(actual.getMessage().contains("foo_tbl"));
    }
}
