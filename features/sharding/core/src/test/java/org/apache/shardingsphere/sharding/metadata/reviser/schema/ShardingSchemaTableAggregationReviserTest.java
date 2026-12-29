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

package org.apache.shardingsphere.sharding.metadata.reviser.schema;

import org.apache.shardingsphere.database.connector.core.exception.RuleAndStorageMetaDataMismatchedException;
import org.apache.shardingsphere.database.connector.core.metadata.data.model.ColumnMetaData;
import org.apache.shardingsphere.database.connector.core.metadata.data.model.ConstraintMetaData;
import org.apache.shardingsphere.database.connector.core.metadata.data.model.IndexMetaData;
import org.apache.shardingsphere.database.connector.core.metadata.data.model.TableMetaData;
import org.apache.shardingsphere.sharding.rule.ShardingRule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.stream.Collectors;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class ShardingSchemaTableAggregationReviserTest {
    
    @Test
    void assertAggregateSuccessWithCheckTableMetaDataDisabled() {
        TableMetaData tableMetaData = new TableMetaData("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        ShardingSchemaTableAggregationReviser reviser = new ShardingSchemaTableAggregationReviser(false);
        reviser.add(tableMetaData);
        Collection<TableMetaData> actual = reviser.aggregate(mock(ShardingRule.class));
        assertThat(actual, is(Collections.singletonList(tableMetaData)));
    }
    
    @Test
    void assertAggregateSuccessWithCheckTableMetaDataEnabled() {
        TableMetaData tableMetaData1 = createTableMetadata();
        TableMetaData tableMetaData2 = createTableMetadata();
        ShardingSchemaTableAggregationReviser reviser = new ShardingSchemaTableAggregationReviser(true);
        reviser.add(tableMetaData1);
        reviser.add(tableMetaData2);
        Collection<TableMetaData> actual = reviser.aggregate(mock(ShardingRule.class));
        assertThat(actual, is(Collections.singletonList(tableMetaData1)));
    }
    
    private TableMetaData createTableMetadata() {
        return new TableMetaData("foo_tbl", Arrays.asList(createColumnMetaData("id"), createColumnMetaData("name")), Arrays.asList(createIndexMetaData("id"), createIndexMetaData("name")),
                Arrays.asList(createConstraintMetaData("id"), createConstraintMetaData("name")));
    }
    
    private ColumnMetaData createColumnMetaData(final String columnName) {
        return new ColumnMetaData(columnName, 1, true, false, true, true, true, true);
    }
    
    private static IndexMetaData createIndexMetaData(final String columnName) {
        return new IndexMetaData("idx_" + columnName, Collections.singletonList(columnName));
    }
    
    private static ConstraintMetaData createConstraintMetaData(final String name) {
        return new ConstraintMetaData("constraint_" + name, "foo_tbl");
    }
    
    @Test
    void assertAggregateWithDefaultPrimaryKeyAndConflictingLogicalIndex() {
        ShardingSchemaTableAggregationReviser reviser = new ShardingSchemaTableAggregationReviser(true);
        reviser.add(createTableWithPrimaryKey("foo_tbl_1_pkey", "id", "name"));
        reviser.add(createTableWithPrimaryKey("foo_tbl_0_pkey", "id", "name"));
        Collection<TableMetaData> actual = reviser.aggregate(mock(ShardingRule.class));
        assertThat(actual.iterator().next().getIndexes().stream().map(IndexMetaData::getName).collect(Collectors.toList()), is(Arrays.asList("foo_tbl_pkey1", "foo_tbl_pkey")));
    }
    
    private TableMetaData createTableWithPrimaryKey(final String name, final String... columns) {
        IndexMetaData primaryKey = new IndexMetaData(name, Arrays.asList(columns));
        primaryKey.setDefaultPrimaryKey(true);
        primaryKey.setUnique(true);
        IndexMetaData other = new IndexMetaData("foo_tbl_pkey", Collections.singletonList("name"));
        return new TableMetaData("foo_tbl", Arrays.asList(createColumnMetaData("id"), createColumnMetaData("name")), Arrays.asList(primaryKey, other), Collections.emptyList());
    }
    
    @ParameterizedTest(name = "{0}, default primary key = {1}, check enabled = {2}")
    @CsvSource({"foo_tbl_0_pkey, true, false, foo_tbl_pkey", "foo_tbl_1_pkey, true, true, foo_tbl_pkey", "foo_tbl_1_pkey, false, true, foo_tbl_1_pkey"})
    void assertAggregateWithTableDerivedIndexName(final String physicalName, final boolean defaultPrimaryKey, final boolean checkEnabled, final String expectedName) {
        IndexMetaData index = new IndexMetaData(physicalName, Arrays.asList("id", "name"));
        index.setDefaultPrimaryKey(defaultPrimaryKey);
        index.setUnique(true);
        ShardingSchemaTableAggregationReviser reviser = new ShardingSchemaTableAggregationReviser(checkEnabled);
        reviser.add(new TableMetaData("foo_tbl", Collections.emptyList(), Collections.singletonList(index), Collections.emptyList()));
        IndexMetaData actual = reviser.aggregate(mock(ShardingRule.class)).iterator().next().getIndexes().iterator().next();
        assertThat(actual.getName(), is(expectedName));
        assertThat(actual.getColumns(), is(Arrays.asList("id", "name")));
        assertTrue(actual.isUnique());
        assertThat(index.getName(), is(physicalName));
    }
    
    @Test
    void assertAggregateWithDifferentPrimaryKeyOrder() {
        ShardingSchemaTableAggregationReviser reviser = new ShardingSchemaTableAggregationReviser(true);
        reviser.add(createTableWithPrimaryKey("foo_tbl_0_pkey", "id", "name"));
        reviser.add(createTableWithPrimaryKey("foo_tbl_1_pkey", "name", "id"));
        assertThrows(RuleAndStorageMetaDataMismatchedException.class, () -> reviser.aggregate(mock(ShardingRule.class)));
    }
    
    @Test
    void assertAggregateFailedWithCheckTableMetaDataEnabled() {
        TableMetaData tableMetaData1 = new TableMetaData("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        TableMetaData tableMetaData2 = new TableMetaData("foo_tbl", Collections.singletonList(mock(ColumnMetaData.class)), Collections.emptyList(), Collections.emptyList());
        ShardingSchemaTableAggregationReviser reviser = new ShardingSchemaTableAggregationReviser(true);
        reviser.add(tableMetaData1);
        reviser.add(tableMetaData2);
        assertThrows(RuleAndStorageMetaDataMismatchedException.class, () -> reviser.aggregate(mock(ShardingRule.class)));
    }
}
