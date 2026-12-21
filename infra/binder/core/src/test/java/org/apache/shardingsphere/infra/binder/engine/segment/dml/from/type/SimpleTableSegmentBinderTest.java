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

package org.apache.shardingsphere.infra.binder.engine.segment.dml.from.type;

import com.cedarsoftware.util.CaseInsensitiveMap.CaseInsensitiveString;
import com.google.common.collect.LinkedHashMultimap;
import com.google.common.collect.Multimap;
import com.google.common.collect.Range;
import org.apache.shardingsphere.database.connector.core.metadata.database.metadata.DialectDatabaseMetaData;
import org.apache.shardingsphere.database.connector.core.metadata.database.metadata.option.sql.DialectSQLOption;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.connector.core.type.DatabaseTypeRegistry;
import org.apache.shardingsphere.database.exception.core.exception.syntax.database.UnknownDatabaseException;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context.TableSegmentBinderContext;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context.type.SimpleTableSegmentBinderContext;
import org.apache.shardingsphere.infra.binder.engine.segment.util.SubqueryTableBindUtils;
import org.apache.shardingsphere.infra.binder.engine.statement.SQLStatementBinderContext;
import org.apache.shardingsphere.infra.exception.kernel.metadata.AmbiguousIdentifierException;
import org.apache.shardingsphere.infra.exception.kernel.metadata.TableNotFoundException;
import org.apache.shardingsphere.infra.hint.HintValueContext;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereColumn;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.sql.parser.statement.core.enums.TableSourceType;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ColumnProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.AliasSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.OwnerSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.JoinTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.TableNameSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.DeleteStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import java.sql.Types;
import java.util.Arrays;
import java.util.Collections;
import java.util.Optional;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

class SimpleTableSegmentBinderTest {
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "FIXTURE");
    
    private final DatabaseType hiveDatabaseType = TypedSPILoader.getService(DatabaseType.class, "Hive");
    
    @ParameterizedTest(name = "alias={0}")
    @ValueSource(strings = {"", "gp_alias", "\"GP Alias\""})
    void assertBindExternalTableProjectionOwner(final String alias) {
        IdentifierValue tableName = new IdentifierValue("cte_orders");
        IdentifierValue expectedOwner = alias.isEmpty() ? tableName : new IdentifierValue(alias);
        SimpleTableSegment segment = new SimpleTableSegment(new TableNameSegment(0, 9, tableName));
        if (!alias.isEmpty()) {
            segment.setAlias(new AliasSegment(11, 11 + alias.length() - 1, expectedOwner));
        }
        SQLStatementBinderContext context = new SQLStatementBinderContext(createMetaData(), "foo_db", new HintValueContext(),
                SelectStatement.builder().databaseType(databaseType).build(), Collections.emptyList());
        SimpleTableSegmentBinderContext externalContext = new SimpleTableSegmentBinderContext(Collections.emptyList(), TableSourceType.TEMPORARY_TABLE);
        externalContext.setFromWithSegment(true);
        context.getExternalTableBinderContexts().put(CaseInsensitiveString.of(tableName.getValue()), externalContext);
        ProjectionSegment projection = new ColumnProjectionSegment(new ColumnSegment(0, 6, new IdentifierValue("user_id")));
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts = LinkedHashMultimap.create();
        try (MockedStatic<SubqueryTableBindUtils> ignored = mockStatic(SubqueryTableBindUtils.class)) {
            ignored.when(() -> SubqueryTableBindUtils.createSubqueryProjections(anyCollection(), eq(expectedOwner), eq(databaseType), eq(TableSourceType.TEMPORARY_TABLE)))
                    .thenReturn(Collections.singletonList(projection));
            SimpleTableSegmentBinder.bind(segment, context, tableBinderContexts);
            SimpleTableSegmentBinderContext actual = (SimpleTableSegmentBinderContext) tableBinderContexts.get(CaseInsensitiveString.of(expectedOwner.getValue())).iterator().next();
            assertThat(actual.getProjectionSegments().iterator().next(), is(projection));
            assertTrue(actual.isFromWithSegment());
        }
    }
    
    @SuppressWarnings("resource")
    @Test
    void assertBindTableNotExists() {
        SimpleTableSegment simpleTableSegment = new SimpleTableSegment(new TableNameSegment(0, 10, new IdentifierValue("t_not_exists")));
        ShardingSphereMetaData metaData = createMetaData();
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts = LinkedHashMultimap.create();
        assertThrows(TableNotFoundException.class, () -> SimpleTableSegmentBinder.bind(
                simpleTableSegment, new SQLStatementBinderContext(metaData, "foo_db", new HintValueContext(), SelectStatement.builder().databaseType(databaseType).build()), tableBinderContexts));
    }
    
    @Test
    void assertBindUnknownOwnerWithSkipMetadataValidate() {
        SimpleTableSegment simpleTableSegment = new SimpleTableSegment(new TableNameSegment(6, 24, new IdentifierValue("zzz_yanyi_100045")));
        simpleTableSegment.setOwner(new OwnerSegment(0, 4, new IdentifierValue("yanyi")));
        HintValueContext hintValueContext = new HintValueContext();
        hintValueContext.setSkipMetadataValidate(true);
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts = LinkedHashMultimap.create();
        SimpleTableSegment actual = SimpleTableSegmentBinder.bind(simpleTableSegment, new SQLStatementBinderContext(
                createMetaData(), "foo_db", hintValueContext, SelectStatement.builder().databaseType(databaseType).build()), tableBinderContexts);
        assertThat(actual.getTableName().getTableBoundInfo().get().getOriginalDatabase().getValue(), is("foo_db"));
        assertThat(actual.getTableName().getTableBoundInfo().get().getOriginalSchema().getValue(), is("yanyi"));
        assertTrue(((SimpleTableSegmentBinderContext) tableBinderContexts.values().iterator().next()).isSkipColumnBind());
        assertFalse(tableBinderContexts.values().iterator().next().getOriginalTableName().isPresent());
    }
    
    @Test
    void assertBindUnknownOwnerWithoutCurrentDatabase() {
        SimpleTableSegment simpleTableSegment = new SimpleTableSegment(new TableNameSegment(11, 19, new IdentifierValue("foo_table")));
        simpleTableSegment.setOwner(new OwnerSegment(0, 9, new IdentifierValue("unknown_db")));
        HintValueContext hintValueContext = new HintValueContext();
        hintValueContext.setSkipMetadataValidate(true);
        SQLStatementBinderContext binderContext = new SQLStatementBinderContext(createMetaData(), null, hintValueContext, SelectStatement.builder().databaseType(databaseType).build());
        assertThrows(UnknownDatabaseException.class, () -> SimpleTableSegmentBinder.bind(simpleTableSegment, binderContext, LinkedHashMultimap.create()));
    }
    
    @ParameterizedTest(name = "table={0}, owner={1}")
    @MethodSource("getDBLinkTableArguments")
    void assertBindWithDBLinkContainsDBLink(final String tableName, final String ownerName) {
        SimpleTableSegment simpleTableSegment = new SimpleTableSegment(new TableNameSegment(0, 10, new IdentifierValue(tableName)));
        if (!ownerName.isEmpty()) {
            simpleTableSegment.setOwner(new OwnerSegment(0, 5, new IdentifierValue(ownerName)));
        }
        simpleTableSegment.setAt(new IdentifierValue("@"));
        simpleTableSegment.setDbLink(new IdentifierValue("foo_db_link"));
        ShardingSphereMetaData metaData = createMetaData();
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts = LinkedHashMultimap.create();
        SimpleTableSegment actual = SimpleTableSegmentBinder.bind(simpleTableSegment,
                new SQLStatementBinderContext(metaData, "foo_db", new HintValueContext(), SelectStatement.builder().databaseType(databaseType).build()), tableBinderContexts);
        assertThat(actual.getAt().get().getValue(), is("@"));
        assertThat(actual.getDbLink().get().getValue(), is("foo_db_link"));
        assertThat(actual.getTableName().getTableBoundInfo().get().getOriginalDatabase().getValue(), is("foo_db"));
        assertThat(actual.getTableName().getTableBoundInfo().get().getOriginalSchema().getValue(), is("foo_db"));
        assertThat(actual.getOwner().map(optional -> optional.getIdentifier().getValue()).orElse(""), is(ownerName));
        SimpleTableSegmentBinderContext tableSegmentBinderContext = (SimpleTableSegmentBinderContext) tableBinderContexts.values().iterator().next();
        assertTrue(tableSegmentBinderContext.isContainsDBLink());
        assertThat(tableSegmentBinderContext.getTableSourceType(), is(TableSourceType.TEMPORARY_TABLE));
        assertTrue(tableSegmentBinderContext.getProjectionSegments().isEmpty());
    }
    
    private static Stream<Arguments> getDBLinkTableArguments() {
        return Stream.of(Arguments.of("t_not_exists", ""), Arguments.of("t_order", ""), Arguments.of("t_order", "foo_db"), Arguments.of("t_order", "sharding_db"));
    }
    
    @Test
    void assertBindTableSampleExpression() {
        SimpleTableSegment simpleTableSegment = new SimpleTableSegment(new TableNameSegment(0, 6, new IdentifierValue("t_order")));
        simpleTableSegment.setTableSampled(true);
        simpleTableSegment.setTableSampleRange(Range.closed(8, 39));
        simpleTableSegment.setTableSampleExpression(new ColumnSegment(31, 38, new IdentifierValue("order_id")));
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts = LinkedHashMultimap.create();
        SimpleTableSegment actual = SimpleTableSegmentBinder.bind(simpleTableSegment, new SQLStatementBinderContext(
                createMetaData(), "foo_db", new HintValueContext(), SelectStatement.builder().databaseType(databaseType).build()), tableBinderContexts);
        assertTrue(actual.isTableSampled());
        assertThat(actual.getTableSampleRange(), is(Range.closed(8, 39)));
        assertTrue(actual.getTableSampleExpression().isPresent());
        assertThat(actual.getTableSampleExpression().get(), isA(ColumnSegment.class));
        ColumnSegment actualExpression = (ColumnSegment) actual.getTableSampleExpression().get();
        assertThat(actualExpression.getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
        assertThat(actualExpression.getColumnBoundInfo().getOriginalColumn().getValue(), is("order_id"));
    }
    
    @Test
    void assertBindOwnerAsDatabaseForDefaultSchemaDialect() {
        SimpleTableSegment simpleTableSegment = new SimpleTableSegment(new TableNameSegment(20, 27, new IdentifierValue("t_order")));
        simpleTableSegment.setOwner(new OwnerSegment(0, 18, new IdentifierValue("sharding_db")));
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts = LinkedHashMultimap.create();
        SimpleTableSegment actual = SimpleTableSegmentBinder.bind(simpleTableSegment, new SQLStatementBinderContext(
                createMetaData(), "foo_db", new HintValueContext(), SelectStatement.builder().databaseType(hiveDatabaseType).build()), tableBinderContexts);
        assertThat(actual.getTableName().getTableBoundInfo().get().getOriginalDatabase().getValue(), is("sharding_db"));
        assertThat(actual.getTableName().getTableBoundInfo().get().getOriginalSchema().getValue(), is("sharding_db"));
    }
    
    @Test
    void assertBindOwnerAsDatabaseWithLoadedSchema() {
        SimpleTableSegment simpleTableSegment = new SimpleTableSegment(new TableNameSegment(20, 27, new IdentifierValue("t_order")));
        simpleTableSegment.setOwner(new OwnerSegment(0, 18, new IdentifierValue("sharding_db")));
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts = LinkedHashMultimap.create();
        SimpleTableSegment actual = SimpleTableSegmentBinder.bind(simpleTableSegment, new SQLStatementBinderContext(
                createHiveMetaDataWithLoadedSchema(), "foo_db", new HintValueContext(), SelectStatement.builder().databaseType(hiveDatabaseType).build()), tableBinderContexts);
        assertThat(actual.getTableName().getTableBoundInfo().get().getOriginalDatabase().getValue(), is("sharding_db"));
        assertThat(actual.getTableName().getTableBoundInfo().get().getOriginalSchema().getValue(), is("ds_sharding_db"));
    }
    
    @Test
    void assertBindDefaultSchemaWhenTableNameIsNotUnique() {
        SimpleTableSegment simpleTableSegment = new SimpleTableSegment(new TableNameSegment(0, 6, new IdentifierValue("t_order")));
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts = LinkedHashMultimap.create();
        SimpleTableSegment actual = SimpleTableSegmentBinder.bind(simpleTableSegment, new SQLStatementBinderContext(
                createHiveMetaDataWithDuplicateTables(), "foo_db", new HintValueContext(), SelectStatement.builder().databaseType(hiveDatabaseType).build()), tableBinderContexts);
        assertThat(actual.getTableName().getTableBoundInfo().get().getOriginalSchema().getValue(), is("default"));
    }
    
    @Test
    void assertBindDummyTable() {
        SimpleTableSegment segment = new SimpleTableSegment(new TableNameSegment(0, 3, new IdentifierValue("dUaL")));
        segment.setAlias(new AliasSegment(5, 13, new IdentifierValue("foo_dummy")));
        SQLStatementBinderContext context = new SQLStatementBinderContext(createMetaData(), "foo_db", new HintValueContext(),
                SelectStatement.builder().databaseType(databaseType).from(segment).build());
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts = LinkedHashMultimap.create();
        try (MockedConstruction<DatabaseTypeRegistry> ignored = mockDummyTableName("DUAL")) {
            SimpleTableSegmentBinder.bind(segment, context, tableBinderContexts);
            SimpleTableSegmentBinderContext actual = (SimpleTableSegmentBinderContext) tableBinderContexts.get(CaseInsensitiveString.of("foo_dummy")).iterator().next();
            assertTrue(actual.isSkipColumnBind());
            assertThat(actual.getOriginalTableName().get().getValue(), is("dUaL"));
        }
    }
    
    private MockedConstruction<DatabaseTypeRegistry> mockDummyTableName(final String dummyTableName) {
        DialectDatabaseMetaData dialectDatabaseMetaData = spy(new DatabaseTypeRegistry(databaseType).getDialectDatabaseMetaData());
        DialectSQLOption sqlOption = mock(DialectSQLOption.class);
        when(sqlOption.getDummyTableName()).thenReturn(Optional.of(dummyTableName));
        when(dialectDatabaseMetaData.getSQLOption()).thenReturn(sqlOption);
        return mockConstruction(DatabaseTypeRegistry.class, (mock, context) -> when(mock.getDialectDatabaseMetaData()).thenReturn(dialectDatabaseMetaData));
    }
    
    @Test
    void assertBindDummyTableWithoutSchema() {
        SimpleTableSegment segment = new SimpleTableSegment(new TableNameSegment(0, 3, new IdentifierValue("DUAL")));
        ShardingSphereMetaData metaData = createMetaData();
        when(metaData.getDatabase("foo_db").getDefaultSchemaName()).thenReturn(null);
        SQLStatementBinderContext context = new SQLStatementBinderContext(metaData, "foo_db", new HintValueContext(), SelectStatement.builder().databaseType(databaseType).from(segment).build());
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts = LinkedHashMultimap.create();
        try (MockedConstruction<DatabaseTypeRegistry> ignored = mockDummyTableName("DUAL")) {
            SimpleTableSegmentBinder.bind(segment, context, tableBinderContexts);
            SimpleTableSegmentBinderContext actual = (SimpleTableSegmentBinderContext) tableBinderContexts.values().iterator().next();
            assertTrue(actual.isSkipColumnBind());
        }
    }
    
    @Test
    void assertBindDummyTableWithoutDeclaration() {
        SimpleTableSegment segment = new SimpleTableSegment(new TableNameSegment(0, 3, new IdentifierValue("DUAL")));
        ShardingSphereMetaData metaData = createMetaData();
        when(metaData.getDatabase("foo_db").getSchema("foo_db").containsView("DUAL")).thenThrow(new AmbiguousIdentifierException("DUAL", Arrays.asList("dual", "Dual")));
        SQLStatementBinderContext context = new SQLStatementBinderContext(metaData, "foo_db", new HintValueContext(), SelectStatement.builder().databaseType(databaseType).from(segment).build());
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts = LinkedHashMultimap.create();
        SimpleTableSegmentBinder.bind(segment, context, tableBinderContexts);
        SimpleTableSegmentBinderContext actual = (SimpleTableSegmentBinderContext) tableBinderContexts.values().iterator().next();
        assertFalse(actual.isSkipColumnBind());
    }
    
    @Test
    void assertBindDummyTableWithMismatchedDeclaration() {
        SimpleTableSegment segment = new SimpleTableSegment(new TableNameSegment(0, 3, new IdentifierValue("DUAL")));
        ShardingSphereMetaData metaData = createMetaData();
        when(metaData.getDatabase("foo_db").getSchema("foo_db").containsView("DUAL")).thenThrow(new AmbiguousIdentifierException("DUAL", Arrays.asList("dual", "Dual")));
        SQLStatementBinderContext context = new SQLStatementBinderContext(metaData, "foo_db", new HintValueContext(), SelectStatement.builder().databaseType(databaseType).from(segment).build());
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts = LinkedHashMultimap.create();
        try (MockedConstruction<DatabaseTypeRegistry> ignored = mockDummyTableName("foo_dummy")) {
            SimpleTableSegmentBinder.bind(segment, context, tableBinderContexts);
            SimpleTableSegmentBinderContext actual = (SimpleTableSegmentBinderContext) tableBinderContexts.values().iterator().next();
            assertFalse(actual.isSkipColumnBind());
        }
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("getNonDummyTableStatements")
    void assertBindDummyTableOutsideEligibleQuery(final String name, final SQLStatement statement, final SimpleTableSegment segment) {
        SQLStatementBinderContext context = new SQLStatementBinderContext(createMetaData(), "foo_db", new HintValueContext(), statement);
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts = LinkedHashMultimap.create();
        try (MockedConstruction<DatabaseTypeRegistry> ignored = mockDummyTableName("DUAL")) {
            SimpleTableSegmentBinder.bind(segment, context, tableBinderContexts);
            SimpleTableSegmentBinderContext actual = (SimpleTableSegmentBinderContext) tableBinderContexts.values().iterator().next();
            assertFalse(actual.isSkipColumnBind());
        }
    }
    
    private static Stream<Arguments> getNonDummyTableStatements() {
        DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "FIXTURE");
        SimpleTableSegment dummyTable = new SimpleTableSegment(new TableNameSegment(0, 3, new IdentifierValue("DUAL")));
        SimpleTableSegment quotedTable = new SimpleTableSegment(new TableNameSegment(0, 5, new IdentifierValue("\"DUAL\"")));
        SimpleTableSegment qualifiedTable = new SimpleTableSegment(new TableNameSegment(7, 10, new IdentifierValue("DUAL")));
        qualifiedTable.setOwner(new OwnerSegment(0, 5, new IdentifierValue("foo_db")));
        SimpleTableSegment linkedTable = new SimpleTableSegment(new TableNameSegment(0, 3, new IdentifierValue("DUAL")));
        linkedTable.setDbLink(new IdentifierValue("foo_link"));
        JoinTableSegment join = new JoinTableSegment();
        join.setLeft(dummyTable);
        join.setRight(new SimpleTableSegment(new TableNameSegment(0, 6, new IdentifierValue("t_order"))));
        return Stream.of(
                Arguments.of("Delete", DeleteStatement.builder().databaseType(databaseType).table(dummyTable).build(), dummyTable),
                Arguments.of("MissingFrom", SelectStatement.builder().databaseType(databaseType).build(), dummyTable),
                Arguments.of("Join", SelectStatement.builder().databaseType(databaseType).from(join).build(), dummyTable),
                Arguments.of("QuotedTable", SelectStatement.builder().databaseType(databaseType).from(quotedTable).build(), quotedTable),
                Arguments.of("QualifiedTable", SelectStatement.builder().databaseType(databaseType).from(qualifiedTable).build(), qualifiedTable),
                Arguments.of("DatabaseLink", SelectStatement.builder().databaseType(databaseType).from(linkedTable).build(), linkedTable));
    }
    
    @Test
    void assertBindDummyTableWithTableMetadata() {
        SimpleTableSegment segment = new SimpleTableSegment(new TableNameSegment(0, 3, new IdentifierValue("DUAL")));
        ShardingSphereMetaData metaData = createMetaData();
        ShardingSphereSchema schema = metaData.getDatabase("foo_db").getSchema("foo_db");
        when(schema.containsTable(segment.getTableName().getIdentifier())).thenReturn(true);
        when(schema.getTable(segment.getTableName().getIdentifier()).getAllColumns())
                .thenReturn(Collections.singletonList(new ShardingSphereColumn("ss_noarg_fn", Types.INTEGER, false, false, false, true, false, false)));
        SQLStatementBinderContext context = new SQLStatementBinderContext(metaData, "foo_db", new HintValueContext(), SelectStatement.builder().databaseType(databaseType).from(segment).build());
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts = LinkedHashMultimap.create();
        try (MockedConstruction<DatabaseTypeRegistry> ignored = mockDummyTableName("DUAL")) {
            SimpleTableSegmentBinder.bind(segment, context, tableBinderContexts);
            SimpleTableSegmentBinderContext actual = (SimpleTableSegmentBinderContext) tableBinderContexts.values().iterator().next();
            assertFalse(actual.isSkipColumnBind());
            assertTrue(actual.findProjectionSegmentByColumnLabel("ss_noarg_fn").isPresent());
        }
    }
    
    @Test
    void assertBindDummyTableWithViewMetadata() {
        SimpleTableSegment segment = new SimpleTableSegment(new TableNameSegment(0, 3, new IdentifierValue("DUAL")));
        ShardingSphereMetaData metaData = createMetaData();
        when(metaData.getDatabase("foo_db").getSchema("foo_db").containsView("DUAL")).thenReturn(true);
        SQLStatementBinderContext context = new SQLStatementBinderContext(metaData, "foo_db", new HintValueContext(), SelectStatement.builder().databaseType(databaseType).from(segment).build());
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts = LinkedHashMultimap.create();
        try (MockedConstruction<DatabaseTypeRegistry> ignored = mockDummyTableName("DUAL")) {
            SimpleTableSegmentBinder.bind(segment, context, tableBinderContexts);
            SimpleTableSegmentBinderContext actual = (SimpleTableSegmentBinderContext) tableBinderContexts.values().iterator().next();
            assertFalse(actual.isSkipColumnBind());
        }
    }
    
    @Test
    void assertBindDummyTableWithCTEMetadata() {
        SimpleTableSegment segment = new SimpleTableSegment(new TableNameSegment(0, 3, new IdentifierValue("DUAL")));
        SQLStatementBinderContext context = new SQLStatementBinderContext(createMetaData(), "foo_db", new HintValueContext(),
                SelectStatement.builder().databaseType(databaseType).from(segment).build());
        SimpleTableSegmentBinderContext externalContext = new SimpleTableSegmentBinderContext(
                Collections.singletonList(new ColumnProjectionSegment(new ColumnSegment(0, 10, new IdentifierValue("ss_noarg_fn")))), TableSourceType.TEMPORARY_TABLE);
        externalContext.setFromWithSegment(true);
        context.getExternalTableBinderContexts().put(CaseInsensitiveString.of("DUAL"), externalContext);
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts = LinkedHashMultimap.create();
        try (MockedConstruction<DatabaseTypeRegistry> ignored = mockDummyTableName("DUAL")) {
            SimpleTableSegmentBinder.bind(segment, context, tableBinderContexts);
            SimpleTableSegmentBinderContext actual = (SimpleTableSegmentBinderContext) tableBinderContexts.values().iterator().next();
            assertFalse(actual.isSkipColumnBind());
            assertTrue(actual.isFromWithSegment());
            assertTrue(actual.findProjectionSegmentByColumnLabel("ss_noarg_fn").isPresent());
        }
    }
    
    @Test
    void assertBindDummyTableWithHint() {
        SimpleTableSegment segment = new SimpleTableSegment(new TableNameSegment(0, 3, new IdentifierValue("DUAL")));
        HintValueContext hintValueContext = new HintValueContext();
        hintValueContext.setSkipMetadataValidate(true);
        SQLStatementBinderContext context = new SQLStatementBinderContext(createMetaData(), "foo_db", hintValueContext, SelectStatement.builder().databaseType(databaseType).from(segment).build());
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts = LinkedHashMultimap.create();
        try (MockedConstruction<DatabaseTypeRegistry> ignored = mockDummyTableName("DUAL")) {
            SimpleTableSegmentBinder.bind(segment, context, tableBinderContexts);
            SimpleTableSegmentBinderContext actual = (SimpleTableSegmentBinderContext) tableBinderContexts.values().iterator().next();
            assertTrue(actual.isSkipColumnBind());
            assertThat(actual.getOriginalTableName().get().getValue(), is("DUAL"));
        }
    }
    
    private ShardingSphereMetaData createMetaData() {
        ShardingSphereSchema schema = mock(ShardingSphereSchema.class, RETURNS_DEEP_STUBS);
        IdentifierValue fooDatabase = new IdentifierValue("foo_db");
        IdentifierValue shardingDatabase = new IdentifierValue("sharding_db");
        IdentifierValue publicSchema = new IdentifierValue("public");
        IdentifierValue testSchema = new IdentifierValue("test");
        IdentifierValue tOrder = new IdentifierValue("t_order");
        IdentifierValue pgDatabase = new IdentifierValue("pg_database");
        when(schema.getName()).thenReturn("sharding_db");
        when(schema.containsTable(tOrder)).thenReturn(true);
        when(schema.getTable(tOrder).getAllColumns()).thenReturn(Arrays.asList(
                new ShardingSphereColumn("order_id", Types.INTEGER, true, false, false, true, false, false),
                new ShardingSphereColumn("user_id", Types.INTEGER, false, false, false, true, false, false),
                new ShardingSphereColumn("status", Types.INTEGER, false, false, false, true, false, false)));
        when(schema.getTable(pgDatabase).getAllColumns()).thenReturn(Arrays.asList(
                new ShardingSphereColumn("datname", Types.VARCHAR, false, false, false, true, false, false),
                new ShardingSphereColumn("datdba", Types.VARCHAR, false, false, false, true, false, false)));
        ShardingSphereMetaData result = mock(ShardingSphereMetaData.class, RETURNS_DEEP_STUBS);
        when(result.getDatabase("foo_db").getSchema("foo_db")).thenReturn(schema);
        when(result.getDatabase("sharding_db").getSchema("sharding_db")).thenReturn(schema);
        when(result.getDatabase("foo_db").getSchema("public")).thenReturn(schema);
        when(result.getDatabase("sharding_db").getSchema("test")).thenReturn(schema);
        when(result.getDatabase(fooDatabase).getSchema(fooDatabase)).thenReturn(schema);
        when(result.getDatabase(shardingDatabase).getSchema(shardingDatabase)).thenReturn(schema);
        when(result.getDatabase(fooDatabase).getSchema(publicSchema)).thenReturn(schema);
        when(result.getDatabase(shardingDatabase).getSchema(testSchema)).thenReturn(schema);
        when(result.containsDatabase(fooDatabase)).thenReturn(true);
        when(result.getDatabase("foo_db").getDefaultSchemaName()).thenReturn("foo_db");
        when(result.getDatabase(fooDatabase).getDefaultSchemaName()).thenReturn("foo_db");
        when(result.getDatabase("foo_db").containsSchema("foo_db")).thenReturn(true);
        when(result.getDatabase(fooDatabase).containsSchema(fooDatabase)).thenReturn(true);
        when(result.getDatabase(fooDatabase).getSchema(fooDatabase).containsTable(tOrder)).thenReturn(true);
        when(result.containsDatabase(shardingDatabase)).thenReturn(true);
        when(result.getDatabase("sharding_db").getDefaultSchemaName()).thenReturn("sharding_db");
        when(result.getDatabase(shardingDatabase).getDefaultSchemaName()).thenReturn("sharding_db");
        when(result.getDatabase("sharding_db").containsSchema("sharding_db")).thenReturn(true);
        when(result.getDatabase(shardingDatabase).containsSchema(shardingDatabase)).thenReturn(true);
        when(result.getDatabase("sharding_db").getAllSchemas()).thenReturn(Collections.singleton(schema));
        when(result.getDatabase(shardingDatabase).getAllSchemas()).thenReturn(Collections.singleton(schema));
        when(result.getDatabase(shardingDatabase).getSchema(shardingDatabase).containsTable(tOrder)).thenReturn(true);
        return result;
    }
    
    private ShardingSphereMetaData createHiveMetaDataWithLoadedSchema() {
        ShardingSphereSchema schema = mock(ShardingSphereSchema.class, RETURNS_DEEP_STUBS);
        ShardingSphereSchema systemSchema = mock(ShardingSphereSchema.class);
        IdentifierValue fooDatabase = new IdentifierValue("foo_db");
        IdentifierValue shardingDatabase = new IdentifierValue("sharding_db");
        IdentifierValue loadedSchema = new IdentifierValue("ds_sharding_db");
        IdentifierValue tOrder = new IdentifierValue("t_order");
        when(schema.getName()).thenReturn("ds_sharding_db");
        when(systemSchema.getName()).thenReturn("shardingsphere");
        when(schema.containsTable(tOrder)).thenReturn(true);
        when(schema.getTable(tOrder).getAllColumns()).thenReturn(Arrays.asList(
                new ShardingSphereColumn("order_id", Types.INTEGER, true, false, false, true, false, false),
                new ShardingSphereColumn("user_id", Types.INTEGER, false, false, false, true, false, false),
                new ShardingSphereColumn("status", Types.INTEGER, false, false, false, true, false, false)));
        ShardingSphereMetaData result = mock(ShardingSphereMetaData.class, RETURNS_DEEP_STUBS);
        when(result.containsDatabase(fooDatabase)).thenReturn(true);
        when(result.containsDatabase(shardingDatabase)).thenReturn(true);
        when(result.getDatabase("foo_db").containsSchema(shardingDatabase)).thenReturn(false);
        when(result.getDatabase(fooDatabase).containsSchema(shardingDatabase)).thenReturn(false);
        when(result.getDatabase("sharding_db").getProtocolType()).thenReturn(hiveDatabaseType);
        when(result.getDatabase(shardingDatabase).getProtocolType()).thenReturn(hiveDatabaseType);
        when(result.getDatabase("sharding_db").getAllSchemas()).thenReturn(Arrays.asList(schema, systemSchema));
        when(result.getDatabase(shardingDatabase).getAllSchemas()).thenReturn(Arrays.asList(schema, systemSchema));
        when(result.getDatabase("sharding_db").containsSchema(loadedSchema)).thenReturn(true);
        when(result.getDatabase(shardingDatabase).containsSchema(loadedSchema)).thenReturn(true);
        when(result.getDatabase("sharding_db").getSchema(loadedSchema)).thenReturn(schema);
        when(result.getDatabase(shardingDatabase).getSchema(loadedSchema)).thenReturn(schema);
        return result;
    }
    
    private ShardingSphereMetaData createHiveMetaDataWithDuplicateTables() {
        IdentifierValue databaseName = new IdentifierValue("foo_db");
        IdentifierValue defaultSchemaName = new IdentifierValue("default");
        IdentifierValue analyticsSchemaName = new IdentifierValue("analytics");
        IdentifierValue tOrder = new IdentifierValue("t_order");
        ShardingSphereSchema defaultSchema = mock(ShardingSphereSchema.class, RETURNS_DEEP_STUBS);
        ShardingSphereSchema analyticsSchema = mock(ShardingSphereSchema.class);
        when(defaultSchema.getName()).thenReturn(defaultSchemaName.getValue());
        when(defaultSchema.containsTable(tOrder)).thenReturn(true);
        when(defaultSchema.getTable(tOrder).getAllColumns()).thenReturn(Arrays.asList(
                new ShardingSphereColumn("order_id", Types.INTEGER, true, false, false, true, false, false),
                new ShardingSphereColumn("user_id", Types.INTEGER, false, false, false, true, false, false)));
        when(analyticsSchema.getName()).thenReturn(analyticsSchemaName.getValue());
        when(analyticsSchema.containsTable(tOrder)).thenReturn(true);
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class);
        when(database.getDefaultSchemaName()).thenReturn(defaultSchemaName.getValue());
        when(database.containsSchema(defaultSchemaName)).thenReturn(true);
        when(database.getSchema(defaultSchemaName)).thenReturn(defaultSchema);
        when(database.getAllSchemas()).thenReturn(Arrays.asList(defaultSchema, analyticsSchema));
        ShardingSphereMetaData result = mock(ShardingSphereMetaData.class);
        when(result.containsDatabase(databaseName)).thenReturn(true);
        when(result.getDatabase(databaseName)).thenReturn(database);
        when(result.getDatabase(databaseName.getValue())).thenReturn(database);
        return result;
    }
}
