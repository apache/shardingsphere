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

package org.apache.shardingsphere.infra.metadata.database.schema.manager;

import org.apache.shardingsphere.database.connector.core.metadata.database.enums.TableType;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierCasePolicyFactory;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.config.props.ConfigurationProperties;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.resource.ResourceMetaData;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereColumn;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereConstraint;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereIndex;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.apache.shardingsphere.infra.metadata.identifier.DatabaseIdentifierContext;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.sql.Types;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Properties;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GenericSchemaManagerTest {
    
    @Test
    void assertGetToBeAlteredSchemasWithTablesAdded() {
        ShardingSphereDatabase reloadDatabase = mock(ShardingSphereDatabase.class);
        ShardingSphereSchema reloadSchema = createSchema("foo_schema", createTable("foo_tbl", TableType.TABLE));
        when(reloadDatabase.getAllSchemas()).thenReturn(Collections.singleton(reloadSchema));
        ShardingSphereSchema currentSchema = createSchema("foo_schema");
        ShardingSphereDatabase currentDatabase = mock(ShardingSphereDatabase.class);
        when(currentDatabase.getAllSchemas()).thenReturn(Collections.singleton(currentSchema));
        when(currentDatabase.containsSchema("foo_schema")).thenReturn(true);
        when(currentDatabase.getSchema("foo_schema")).thenReturn(currentSchema);
        Collection<ShardingSphereSchema> actualSchemas = GenericSchemaManager.getToBeAlteredSchemasWithTablesAdded(reloadDatabase, currentDatabase);
        assertThat(actualSchemas.size(), is(1));
        ShardingSphereSchema actualSchema = actualSchemas.iterator().next();
        assertThat(actualSchema.getName(), is("foo_schema"));
        assertThat(actualSchema.getAllTables().size(), is(1));
        assertTrue(actualSchema.containsTable("foo_tbl"));
    }
    
    @Test
    void assertGetToBeAlteredSchemasWithTablesAddedWithNewSchema() {
        ShardingSphereSchema reloadSchema = createSchema("foo_schema", createTable("foo_tbl", TableType.TABLE));
        ShardingSphereDatabase reloadDatabase = mock(ShardingSphereDatabase.class);
        when(reloadDatabase.getAllSchemas()).thenReturn(Collections.singleton(reloadSchema));
        ShardingSphereDatabase currentDatabase = mock(ShardingSphereDatabase.class);
        when(currentDatabase.getAllSchemas()).thenReturn(Collections.emptyList());
        when(currentDatabase.containsSchema("foo_schema")).thenReturn(false);
        Collection<ShardingSphereSchema> actualSchemas = GenericSchemaManager.getToBeAlteredSchemasWithTablesAdded(reloadDatabase, currentDatabase);
        assertThat(actualSchemas.size(), is(1));
        ShardingSphereSchema actualSchema = actualSchemas.iterator().next();
        assertThat(actualSchema.getName(), is("foo_schema"));
        assertThat(actualSchema.getAllTables().size(), is(1));
        assertTrue(actualSchema.containsTable("foo_tbl"));
    }
    
    @Test
    void assertGetToBeAlteredSchemasWithTablesDropped() {
        ShardingSphereDatabase reloadDatabase = mock(ShardingSphereDatabase.class);
        when(reloadDatabase.containsSchema("foo_schema")).thenReturn(true);
        when(reloadDatabase.containsSchema("bar_schema")).thenReturn(false);
        when(reloadDatabase.getSchema("foo_schema")).thenReturn(createSchema("foo_schema"));
        ShardingSphereDatabase currentDatabase = mock(ShardingSphereDatabase.class);
        when(currentDatabase.getAllSchemas()).thenReturn(
                Arrays.asList(createSchema("foo_schema", createTable("foo_tbl", TableType.TABLE)), createSchema("bar_schema", createTable("bar_tbl", TableType.TABLE))));
        Collection<ShardingSphereSchema> actualSchemas = GenericSchemaManager.getToBeAlteredSchemasWithTablesDropped(reloadDatabase, currentDatabase);
        assertThat(actualSchemas.size(), is(1));
        ShardingSphereSchema actualSchema = actualSchemas.iterator().next();
        assertThat(actualSchema.getName(), is("foo_schema"));
        assertThat(actualSchema.getAllTables().size(), is(1));
        assertTrue(actualSchema.containsTable("foo_tbl"));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("getToBeAddedTablesArguments")
    void assertGetToBeAddedTables(final String name, final ShardingSphereSchema reloadSchema, final ShardingSphereSchema currentSchema, final Collection<String> expectedTableNames) {
        assertThat(GenericSchemaManager.getToBeAddedTables(reloadSchema, currentSchema).stream().map(ShardingSphereTable::getName).collect(Collectors.toSet()), is(expectedTableNames));
    }
    
    @Test
    void assertGetToBeAddedTablesWithChangedIndexColumns() {
        Collection<ShardingSphereColumn> columns = Stream.of("foo_col", "bar_col", "foo_col, bar_col")
                .map(each -> new ShardingSphereColumn(each, Types.INTEGER, false, false, false, true, false, true)).collect(Collectors.toList());
        ShardingSphereIndex singleColumn = new ShardingSphereIndex("foo_idx", Collections.singletonList("foo_col, bar_col"), false);
        ShardingSphereIndex composite = new ShardingSphereIndex("foo_idx", Arrays.asList("foo_col", "bar_col"), false);
        ShardingSphereTable currentTable = new ShardingSphereTable("foo_tbl", columns, Collections.singleton(singleColumn), Collections.emptyList());
        ShardingSphereTable reloadTable = new ShardingSphereTable("foo_tbl", columns, Collections.singleton(composite), Collections.emptyList());
        Collection<ShardingSphereTable> actual = GenericSchemaManager.getToBeAddedTables(createSchema("foo_schema", reloadTable), createSchema("foo_schema", currentTable));
        assertThat(actual, is(Collections.singletonList(reloadTable)));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("changedTableStructures")
    void assertGetToBeAddedTablesWithChangedStructure(final String name, final ShardingSphereTable table) {
        Collection<ShardingSphereTable> actual = GenericSchemaManager.getToBeAddedTables(createSchema("foo_schema", table), createSchema("foo_schema", createOriginalTable()));
        assertThat(actual, is(Collections.singletonList(table)));
    }
    
    private static ShardingSphereTable createOriginalTable() {
        return new ShardingSphereTable("foo_tbl", Arrays.asList(
                new ShardingSphereColumn("foo_col", Types.INTEGER, false, false, false, true, false, true),
                new ShardingSphereColumn("bar_col", Types.VARCHAR, false, false, false, true, false, true)),
                Collections.singleton(new ShardingSphereIndex("foo_idx", Arrays.asList("foo_col", "bar_col"), false)),
                Collections.singleton(new ShardingSphereConstraint("foo_fk", "foo_parent")));
    }
    
    private static Stream<Arguments> changedTableStructures() {
        ShardingSphereColumn fooColumn = new ShardingSphereColumn("foo_col", Types.INTEGER, false, false, false, true, false, true);
        ShardingSphereColumn barColumn = new ShardingSphereColumn("bar_col", Types.VARCHAR, false, false, false, true, false, true);
        Collection<ShardingSphereColumn> columns = Arrays.asList(fooColumn, barColumn);
        Collection<ShardingSphereIndex> indexes = Collections.singleton(new ShardingSphereIndex("foo_idx", Arrays.asList("foo_col", "bar_col"), false));
        Collection<ShardingSphereConstraint> constraints = Collections.singleton(new ShardingSphereConstraint("foo_fk", "foo_parent"));
        return Stream.of(
                Arguments.of("column order", new ShardingSphereTable("foo_tbl", Arrays.asList(barColumn, fooColumn), indexes, constraints)),
                Arguments.of("column added", new ShardingSphereTable("foo_tbl", Arrays.asList(fooColumn, barColumn,
                        new ShardingSphereColumn("baz_col", Types.BIGINT, false, false, false, true, false, true)), indexes, constraints)),
                Arguments.of("column removed", new ShardingSphereTable("foo_tbl", Collections.singleton(fooColumn), indexes, constraints)),
                Arguments.of("column renamed", new ShardingSphereTable("foo_tbl", Arrays.asList(
                        new ShardingSphereColumn("baz_col", Types.INTEGER, false, false, false, true, false, true), barColumn), indexes, constraints)),
                Arguments.of("column type", new ShardingSphereTable("foo_tbl", Arrays.asList(
                        new ShardingSphereColumn("foo_col", Types.BIGINT, false, false, false, true, false, true), barColumn), indexes, constraints)),
                Arguments.of("primary key", new ShardingSphereTable("foo_tbl", Arrays.asList(
                        new ShardingSphereColumn("foo_col", Types.INTEGER, true, false, false, true, false, true), barColumn), indexes, constraints)),
                Arguments.of("generated column", new ShardingSphereTable("foo_tbl", Arrays.asList(
                        new ShardingSphereColumn("foo_col", Types.INTEGER, false, true, false, true, false, true), barColumn), indexes, constraints)),
                Arguments.of("case sensitivity", new ShardingSphereTable("foo_tbl", Arrays.asList(fooColumn,
                        new ShardingSphereColumn("bar_col", Types.VARCHAR, false, false, true, true, false, true)), indexes, constraints)),
                Arguments.of("column visibility", new ShardingSphereTable("foo_tbl", Arrays.asList(
                        new ShardingSphereColumn("foo_col", Types.INTEGER, false, false, false, false, false, true), barColumn), indexes, constraints)),
                Arguments.of("unsigned column", new ShardingSphereTable("foo_tbl", Arrays.asList(
                        new ShardingSphereColumn("foo_col", Types.INTEGER, false, false, false, true, true, true), barColumn), indexes, constraints)),
                Arguments.of("column nullability", new ShardingSphereTable("foo_tbl", Arrays.asList(
                        new ShardingSphereColumn("foo_col", Types.INTEGER, false, false, false, true, false, false), barColumn), indexes, constraints)),
                Arguments.of("index removed", new ShardingSphereTable("foo_tbl", columns, Collections.emptyList(), constraints)),
                Arguments.of("index renamed", new ShardingSphereTable("foo_tbl", columns,
                        Collections.singleton(new ShardingSphereIndex("bar_idx", Arrays.asList("foo_col", "bar_col"), false)), constraints)),
                Arguments.of("index order", new ShardingSphereTable("foo_tbl", columns,
                        Collections.singleton(new ShardingSphereIndex("foo_idx", Arrays.asList("bar_col", "foo_col"), false)), constraints)),
                Arguments.of("unique index", new ShardingSphereTable("foo_tbl", columns,
                        Collections.singleton(new ShardingSphereIndex("foo_idx", Arrays.asList("foo_col", "bar_col"), true)), constraints)),
                Arguments.of("constraint removed", new ShardingSphereTable("foo_tbl", columns, indexes, Collections.emptyList())),
                Arguments.of("constraint renamed", new ShardingSphereTable("foo_tbl", columns, indexes, Collections.singleton(new ShardingSphereConstraint("bar_fk", "foo_parent")))),
                Arguments.of("referenced table", new ShardingSphereTable("foo_tbl", columns, indexes, Collections.singleton(new ShardingSphereConstraint("foo_fk", "bar_parent")))),
                Arguments.of("table type", new ShardingSphereTable("foo_tbl", columns, indexes, constraints, TableType.VIEW)));
    }
    
    @Test
    void assertGetToBeDroppedTables() {
        assertThat(GenericSchemaManager.getToBeDroppedTables(createSchema("foo_schema"), createSchema("foo_schema", createTable("foo_tbl", TableType.TABLE)))
                .stream().map(ShardingSphereTable::getName).collect(Collectors.toSet()), is(Collections.singleton("foo_tbl")));
    }
    
    @Test
    void assertGetToBeDroppedTablesWithExistingTable() {
        assertTrue(GenericSchemaManager.getToBeDroppedTables(
                createSchema("foo_schema", createTable("foo_tbl", TableType.TABLE)), createSchema("foo_schema", createTable("foo_tbl", TableType.TABLE))).isEmpty());
    }
    
    @Test
    void assertGetToBeDroppedTablesWithActualName() {
        assertTrue(GenericSchemaManager.getToBeDroppedTables(
                createLowerCaseSchema("foo_schema", createTable("Foo_Tbl", TableType.TABLE)), createLowerCaseSchema("foo_schema", createTable("Foo_Tbl", TableType.TABLE))).isEmpty());
    }
    
    @Test
    void assertGetToBeDroppedSchemaNames() {
        DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "PostgreSQL");
        ShardingSphereSchema retainedSchema = new ShardingSphereSchema("Foo_Schema", databaseType);
        ShardingSphereDatabase currentDatabase = new ShardingSphereDatabase("foo_db", databaseType, new ResourceMetaData(Collections.emptyMap()), new RuleMetaData(Collections.emptyList()),
                Arrays.asList(retainedSchema, new ShardingSphereSchema("foo_schema", databaseType)), new ConfigurationProperties(new Properties()));
        ShardingSphereDatabase reloadDatabase = new ShardingSphereDatabase("foo_db", databaseType, new ResourceMetaData(Collections.emptyMap()), new RuleMetaData(Collections.emptyList()),
                Collections.singleton(retainedSchema), new ConfigurationProperties(new Properties()));
        assertThat(GenericSchemaManager.getToBeDroppedSchemaNames(reloadDatabase, currentDatabase), is(Collections.singleton("foo_schema")));
    }
    
    private static Stream<Arguments> getToBeAddedTablesArguments() {
        return Stream.of(
                Arguments.of("table absent in current schema",
                        createSchema("foo_schema", createTable("foo_tbl", TableType.TABLE)), createSchema("foo_schema"), Collections.singleton("foo_tbl")),
                Arguments.of("same table definition already exists",
                        createSchema("foo_schema", createTable("foo_tbl", TableType.TABLE)), createSchema("foo_schema", createTable("foo_tbl", TableType.TABLE)), Collections.emptySet()),
                Arguments.of("same table name but different definition",
                        createSchema("foo_schema", createTable("foo_tbl", TableType.TABLE)), createSchema("foo_schema", createTable("foo_tbl", TableType.VIEW)), Collections.singleton("foo_tbl")),
                Arguments.of("same actual table name already exists",
                        createLowerCaseSchema("foo_schema", createTable("Foo_Tbl", TableType.TABLE)),
                        createLowerCaseSchema("foo_schema", createTable("Foo_Tbl", TableType.TABLE)), Collections.emptySet()));
    }
    
    private static ShardingSphereSchema createSchema(final String name, final ShardingSphereTable... tables) {
        return new ShardingSphereSchema(name, mock(DatabaseType.class), Stream.of(tables).collect(Collectors.toList()), Collections.emptyList());
    }
    
    private static ShardingSphereSchema createLowerCaseSchema(final String name, final ShardingSphereTable... tables) {
        ShardingSphereSchema result = createSchema(name, tables);
        result.refreshIdentifierContext(new DatabaseIdentifierContext(IdentifierCasePolicyFactory.newLowerCasePolicySet()));
        return result;
    }
    
    private static ShardingSphereTable createTable(final String name, final TableType type) {
        return new ShardingSphereTable(name, Collections.emptyList(), Collections.emptyList(), Collections.emptyList(), type);
    }
}
