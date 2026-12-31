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
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.apache.shardingsphere.infra.metadata.identifier.DatabaseIdentifierContext;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GenericSchemaManagerTest {
    
    private static final DatabaseType POSTGRESQL = TypedSPILoader.getService(DatabaseType.class, "PostgreSQL");
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("getSchemasWithTablesAddedArguments")
    void assertGetToBeAlteredSchemasWithTablesAdded(final String name, final ShardingSphereDatabase reloadDatabase, final ShardingSphereDatabase currentDatabase, final String expectedSchemaName,
                                                    final Collection<String> expectedTableNames) {
        Collection<ShardingSphereSchema> actualSchemas = GenericSchemaManager.getToBeAlteredSchemasWithTablesAdded(reloadDatabase, currentDatabase);
        assertThat(actualSchemas.size(), is(1));
        ShardingSphereSchema actualSchema = actualSchemas.iterator().next();
        assertThat(actualSchema.getName(), is(expectedSchemaName));
        assertThat(getTableNames(actualSchema), is(expectedTableNames));
    }
    
    private static Collection<String> getTableNames(final ShardingSphereSchema schema) {
        return schema.getAllTables().stream().map(ShardingSphereTable::getName).collect(Collectors.toSet());
    }
    
    @Test
    void assertGetToBeAlteredSchemasWithTablesAddedForCaseDistinctSchemas() {
        ShardingSphereDatabase currentDatabase = createDatabase(POSTGRESQL, createSchemaWithTables("foo_schema", "t_order"), createSchemaWithTables("FOO_SCHEMA", "t_user"));
        ShardingSphereDatabase reloadDatabase = createDatabase(POSTGRESQL, createSchemaWithTables("foo_schema", "t_order"), createSchemaWithTables("FOO_SCHEMA", "t_user", "t_account"));
        Map<String, Collection<String>> actual = GenericSchemaManager.getToBeAlteredSchemasWithTablesAdded(reloadDatabase, currentDatabase).stream()
                .collect(Collectors.toMap(ShardingSphereSchema::getName, GenericSchemaManagerTest::getTableNames));
        assertThat(actual.size(), is(2));
        assertTrue(actual.get("foo_schema").isEmpty());
        assertThat(actual.get("FOO_SCHEMA"), is(Collections.singleton("t_account")));
    }
    
    private static ShardingSphereDatabase createDatabase(final DatabaseType databaseType, final ShardingSphereSchema... schemas) {
        return new ShardingSphereDatabase("foo_db", databaseType, new ResourceMetaData(Collections.emptyMap(), Collections.emptyMap()), new RuleMetaData(Collections.emptyList()),
                Arrays.asList(schemas), new ConfigurationProperties(new Properties()));
    }
    
    private static ShardingSphereSchema createSchemaWithTables(final String name, final String... tableNames) {
        return new ShardingSphereSchema(name, POSTGRESQL, Stream.of(tableNames).map(each -> createTable(each, TableType.TABLE)).collect(Collectors.toList()), Collections.emptyList());
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("getSchemasWithTablesDroppedArguments")
    void assertGetToBeAlteredSchemasWithTablesDropped(final String name, final ShardingSphereDatabase reloadDatabase, final ShardingSphereDatabase currentDatabase, final String expectedSchemaName,
                                                      final Collection<String> expectedTableNames) {
        Collection<ShardingSphereSchema> actualSchemas = GenericSchemaManager.getToBeAlteredSchemasWithTablesDropped(reloadDatabase, currentDatabase);
        assertThat(actualSchemas.size(), is(1));
        ShardingSphereSchema actualSchema = actualSchemas.iterator().next();
        assertThat(actualSchema.getName(), is(expectedSchemaName));
        assertThat(getTableNames(actualSchema), is(expectedTableNames));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("getToBeAddedTablesArguments")
    void assertGetToBeAddedTables(final String name, final ShardingSphereSchema reloadSchema, final ShardingSphereSchema currentSchema, final Collection<String> expectedTableNames) {
        assertThat(GenericSchemaManager.getToBeAddedTables(reloadSchema, currentSchema).stream().map(ShardingSphereTable::getName).collect(Collectors.toSet()), is(expectedTableNames));
    }
    
    @Test
    void assertGetToBeDroppedTables() {
        assertThat(GenericSchemaManager.getToBeDroppedTables(createSchema("foo_schema"), createSchema("foo_schema", createTable("foo_tbl", TableType.TABLE)))
                .stream().map(ShardingSphereTable::getName).collect(Collectors.toSet()), is(Collections.singleton("foo_tbl")));
    }
    
    @Test
    void assertGetToBeDroppedTablesWithExistingTable() {
        assertTrue(GenericSchemaManager.getToBeDroppedTables(createSchema("foo_schema", createTable("foo_tbl", TableType.TABLE)),
                createSchema("foo_schema", createTable("foo_tbl", TableType.TABLE))).isEmpty());
    }
    
    @Test
    void assertGetToBeDroppedTablesWithActualName() {
        assertTrue(GenericSchemaManager.getToBeDroppedTables(createLowerCaseSchema("foo_schema", createTable("Foo_Tbl", TableType.TABLE)),
                createLowerCaseSchema("foo_schema", createTable("Foo_Tbl", TableType.TABLE))).isEmpty());
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("getToBeDroppedSchemaNamesArguments")
    void assertGetToBeDroppedSchemaNames(final String name, final ShardingSphereDatabase reloadDatabase, final ShardingSphereDatabase currentDatabase, final Collection<String> expected) {
        assertThat(GenericSchemaManager.getToBeDroppedSchemaNames(reloadDatabase, currentDatabase), is(expected));
    }
    
    private static Stream<Arguments> getSchemasWithTablesAddedArguments() {
        return Stream.of(
                Arguments.of("new schema", createDatabase(POSTGRESQL, createSchemaWithTables("foo_schema", "foo_tbl")), createDatabase(POSTGRESQL), "foo_schema", Collections.singleton("foo_tbl")),
                Arguments.of("existing schema", createDatabase(POSTGRESQL, createSchemaWithTables("foo_schema", "foo_tbl")), createDatabase(POSTGRESQL, createSchema("foo_schema")), "foo_schema",
                        Collections.singleton("foo_tbl")),
                Arguments.of("unchanged uppercase schema", createDatabase(POSTGRESQL, createSchemaWithTables("FOO_SCHEMA", "t_order")),
                        createDatabase(POSTGRESQL, createSchemaWithTables("FOO_SCHEMA", "t_order")), "FOO_SCHEMA", Collections.emptySet()),
                Arguments.of("new table in uppercase schema", createDatabase(POSTGRESQL, createSchemaWithTables("FOO_SCHEMA", "t_order", "t_user")),
                        createDatabase(POSTGRESQL, createSchemaWithTables("FOO_SCHEMA", "t_order")), "FOO_SCHEMA", Collections.singleton("t_user")));
    }
    
    private static Stream<Arguments> getSchemasWithTablesDroppedArguments() {
        return Stream.of(
                Arguments.of("exclude dropped schema", createDatabase(POSTGRESQL, createSchema("foo_schema")),
                        createDatabase(POSTGRESQL, createSchemaWithTables("foo_schema", "foo_tbl"), createSchemaWithTables("bar_schema", "bar_tbl")), "foo_schema", Collections.singleton("foo_tbl")),
                Arguments.of("unchanged uppercase schema", createDatabase(POSTGRESQL, createSchemaWithTables("FOO_SCHEMA", "t_order")),
                        createDatabase(POSTGRESQL, createSchemaWithTables("FOO_SCHEMA", "t_order")), "FOO_SCHEMA", Collections.emptySet()),
                Arguments.of("dropped table in uppercase schema", createDatabase(POSTGRESQL, createSchemaWithTables("FOO_SCHEMA", "t_order")),
                        createDatabase(POSTGRESQL, createSchemaWithTables("FOO_SCHEMA", "t_order", "t_user")), "FOO_SCHEMA", Collections.singleton("t_user")));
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
    
    private static Stream<Arguments> getToBeDroppedSchemaNamesArguments() {
        DatabaseType oracle = TypedSPILoader.getService(DatabaseType.class, "Oracle");
        DatabaseType mysql = TypedSPILoader.getService(DatabaseType.class, "MySQL");
        return Stream.of(
                Arguments.of("dropped lowercase schema", createDatabase(POSTGRESQL, createSchema("foo_schema")), createDatabase(POSTGRESQL, createSchema("foo_schema"), createSchema("bar_schema")),
                        Collections.singleton("bar_schema")),
                Arguments.of("unchanged uppercase schema", createDatabase(POSTGRESQL, createSchemaWithTables("FOO_SCHEMA", "t_order")),
                        createDatabase(POSTGRESQL, createSchemaWithTables("FOO_SCHEMA", "t_order")), Collections.emptySet()),
                Arguments.of("unchanged mixed case schema", createDatabase(POSTGRESQL, createSchema("Foo_Schema")), createDatabase(POSTGRESQL, createSchema("Foo_Schema")), Collections.emptySet()),
                Arguments.of("dropped uppercase schema", createDatabase(POSTGRESQL, createSchema("public")), createDatabase(POSTGRESQL, createSchema("public"), createSchema("FOO_SCHEMA")),
                        Collections.singleton("FOO_SCHEMA")),
                Arguments.of("unchanged lowercase Oracle schema", createDatabase(oracle, new ShardingSphereSchema("foo_schema", oracle)),
                        createDatabase(oracle, new ShardingSphereSchema("foo_schema", oracle)), Collections.emptySet()),
                Arguments.of("case change with insensitive lookup", createDatabase(mysql, new ShardingSphereSchema("FOO_SCHEMA", mysql)),
                        createDatabase(mysql, new ShardingSphereSchema("foo_schema", mysql)), Collections.singleton("foo_schema")));
    }
    
    private static ShardingSphereSchema createSchema(final String name, final ShardingSphereTable... tables) {
        return new ShardingSphereSchema(name, POSTGRESQL, Arrays.asList(tables), Collections.emptyList());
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
