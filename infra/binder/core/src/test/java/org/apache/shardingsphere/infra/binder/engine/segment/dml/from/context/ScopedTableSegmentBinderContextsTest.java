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

package org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context;

import com.cedarsoftware.util.CaseInsensitiveMap.CaseInsensitiveString;
import com.google.common.collect.LinkedHashMultimap;
import com.google.common.collect.Multimap;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context.type.SimpleTableSegmentBinderContext;
import org.apache.shardingsphere.infra.binder.engine.statement.SQLStatementBinderContext;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.sql.parser.statement.core.enums.TableSourceType;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ColumnProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.OwnerSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.bound.ColumnSegmentBoundInfo;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.bound.TableSegmentBoundInfo;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.Optional;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.isA;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ScopedTableSegmentBinderContextsTest {
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "FIXTURE");
    
    private final DatabaseType postgresqlDatabaseType = TypedSPILoader.getService(DatabaseType.class, "PostgreSQL");
    
    private final SQLStatementBinderContext binderContext = mock(SQLStatementBinderContext.class);
    
    @Test
    void assertCreateWithCurrentTables() {
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> currentTableBinderContexts = LinkedHashMultimap.create();
        currentTableBinderContexts.put(CaseInsensitiveString.of("foo_alias"), mock(TableSegmentBinderContext.class));
        assertThat(ScopedTableSegmentBinderContexts.create(LinkedHashMultimap.create(), currentTableBinderContexts, binderContext), isA(ScopedTableSegmentBinderContexts.class));
    }
    
    @Test
    void assertCreateWithoutCurrentTables() {
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> outerTableBinderContexts = LinkedHashMultimap.create();
        assertThat(ScopedTableSegmentBinderContexts.create(outerTableBinderContexts, LinkedHashMultimap.create(), binderContext), sameInstance(outerTableBinderContexts));
    }
    
    @Test
    void assertGetNearestScopeTableBinderContextsWithShadowingCurrentScope() {
        TableSegmentBinderContext outerTableBinderContext = mock(TableSegmentBinderContext.class);
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> outerTableBinderContexts = LinkedHashMultimap.create();
        outerTableBinderContexts.put(CaseInsensitiveString.of("foo_alias"), outerTableBinderContext);
        TableSegmentBinderContext fooTableBinderContext = mock(TableSegmentBinderContext.class);
        TableSegmentBinderContext barTableBinderContext = mock(TableSegmentBinderContext.class);
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> currentTableBinderContexts = LinkedHashMultimap.create();
        currentTableBinderContexts.put(CaseInsensitiveString.of("foo_alias"), fooTableBinderContext);
        currentTableBinderContexts.put(CaseInsensitiveString.of("foo_alias"), barTableBinderContext);
        ScopedTableSegmentBinderContexts actual = new ScopedTableSegmentBinderContexts(outerTableBinderContexts, currentTableBinderContexts, binderContext);
        assertThat(actual.getNearestScopeTableBinderContexts(new OwnerSegment(0, 0, new IdentifierValue("foo_alias")), databaseType), contains(fooTableBinderContext, barTableBinderContext));
        assertThat(actual.get(CaseInsensitiveString.of("foo_alias")), contains(outerTableBinderContext, fooTableBinderContext, barTableBinderContext));
    }
    
    @Test
    void assertGetNearestScopeTableBinderContextsWithOuterScopeOnly() {
        TableSegmentBinderContext outerTableBinderContext = mock(TableSegmentBinderContext.class);
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> outerTableBinderContexts = LinkedHashMultimap.create();
        outerTableBinderContexts.put(CaseInsensitiveString.of("foo_alias"), outerTableBinderContext);
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> currentTableBinderContexts = LinkedHashMultimap.create();
        currentTableBinderContexts.put(CaseInsensitiveString.of("bar_alias"), mock(TableSegmentBinderContext.class));
        ScopedTableSegmentBinderContexts actual = new ScopedTableSegmentBinderContexts(outerTableBinderContexts, currentTableBinderContexts, binderContext);
        assertThat(actual.getNearestScopeTableBinderContexts(new OwnerSegment(0, 0, new IdentifierValue("foo_alias")), databaseType), contains(outerTableBinderContext));
    }
    
    @Test
    void assertGetNearestScopeTableBinderContextsWithScopedOuterScope() {
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> fartherTableBinderContexts = LinkedHashMultimap.create();
        fartherTableBinderContexts.put(CaseInsensitiveString.of("foo_alias"), mock(TableSegmentBinderContext.class));
        TableSegmentBinderContext nearerTableBinderContext = mock(TableSegmentBinderContext.class);
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> nearerTableBinderContexts = LinkedHashMultimap.create();
        nearerTableBinderContexts.put(CaseInsensitiveString.of("foo_alias"), nearerTableBinderContext);
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> currentTableBinderContexts = LinkedHashMultimap.create();
        currentTableBinderContexts.put(CaseInsensitiveString.of("bar_alias"), mock(TableSegmentBinderContext.class));
        ScopedTableSegmentBinderContexts actual = new ScopedTableSegmentBinderContexts(new ScopedTableSegmentBinderContexts(fartherTableBinderContexts, nearerTableBinderContexts, binderContext),
                currentTableBinderContexts, binderContext);
        assertThat(actual.getNearestScopeTableBinderContexts(new OwnerSegment(0, 0, new IdentifierValue("foo_alias")), databaseType), contains(nearerTableBinderContext));
    }
    
    @Test
    void assertGetNearestScopeTableBinderContextsWithDatabaseQualifiedOwner() {
        TableSegmentBinderContext fooTableBinderContext = createTableBinderContext("foo_db", "foo_db");
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> fartherTableBinderContexts = LinkedHashMultimap.create();
        fartherTableBinderContexts.put(CaseInsensitiveString.of("t_order"), fooTableBinderContext);
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> nearerTableBinderContexts = LinkedHashMultimap.create();
        nearerTableBinderContexts.put(CaseInsensitiveString.of("t_order"), createTableBinderContext("bar_db", "bar_db"));
        ScopedTableSegmentBinderContexts actual = new ScopedTableSegmentBinderContexts(fartherTableBinderContexts, nearerTableBinderContexts, binderContext);
        assertThat(actual.getNearestScopeTableBinderContexts(createQualifiedOwnerSegment("foo_db", "t_order"), databaseType), contains(fooTableBinderContext));
    }
    
    private TableSegmentBinderContext createTableBinderContext(final String databaseName, final String schemaName) {
        return createTableBinderContext(databaseName, schemaName, "t_order", TableSourceType.PHYSICAL_TABLE);
    }
    
    private TableSegmentBinderContext createTableBinderContext(final String databaseName, final String schemaName, final String originalTableName, final TableSourceType tableSourceType) {
        ColumnSegment column = new ColumnSegment(0, 0, new IdentifierValue("status"));
        column.setColumnBoundInfo(new ColumnSegmentBoundInfo(new TableSegmentBoundInfo(new IdentifierValue(databaseName), new IdentifierValue(schemaName)),
                new IdentifierValue(originalTableName), new IdentifierValue("status"), tableSourceType));
        return new SimpleTableSegmentBinderContext(Collections.singleton(new ColumnProjectionSegment(column)), tableSourceType, new IdentifierValue(originalTableName));
    }
    
    private OwnerSegment createQualifiedOwnerSegment(final String qualifier, final String tableName) {
        OwnerSegment result = new OwnerSegment(0, 0, new IdentifierValue(tableName));
        result.setOwner(new OwnerSegment(0, 0, new IdentifierValue(qualifier)));
        return result;
    }
    
    @Test
    void assertGetNearestScopeTableBinderContextsWithDatabaseQualifiedOwnerInBothScopes() {
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> fartherTableBinderContexts = LinkedHashMultimap.create();
        fartherTableBinderContexts.put(CaseInsensitiveString.of("t_order"), createTableBinderContext("foo_db", "foo_db"));
        TableSegmentBinderContext nearerTableBinderContext = createTableBinderContext("foo_db", "foo_db");
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> nearerTableBinderContexts = LinkedHashMultimap.create();
        nearerTableBinderContexts.put(CaseInsensitiveString.of("t_order"), nearerTableBinderContext);
        ScopedTableSegmentBinderContexts actual = new ScopedTableSegmentBinderContexts(fartherTableBinderContexts, nearerTableBinderContexts, binderContext);
        assertThat(actual.getNearestScopeTableBinderContexts(createQualifiedOwnerSegment("foo_db", "t_order"), databaseType), contains(nearerTableBinderContext));
    }
    
    @Test
    void assertGetNearestScopeTableBinderContextsWithSchemaQualifiedOwner() {
        TableSegmentBinderContext publicTableBinderContext = createTableBinderContext("foo_db", "public");
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> fartherTableBinderContexts = LinkedHashMultimap.create();
        fartherTableBinderContexts.put(CaseInsensitiveString.of("t_order"), publicTableBinderContext);
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> nearerTableBinderContexts = LinkedHashMultimap.create();
        nearerTableBinderContexts.put(CaseInsensitiveString.of("t_order"), createTableBinderContext("foo_db", "foo_schema"));
        ScopedTableSegmentBinderContexts actual = new ScopedTableSegmentBinderContexts(fartherTableBinderContexts, nearerTableBinderContexts, binderContext);
        assertThat(actual.getNearestScopeTableBinderContexts(createQualifiedOwnerSegment("public", "t_order"), postgresqlDatabaseType), contains(publicTableBinderContext));
    }
    
    @Test
    void assertGetNearestScopeTableBinderContextsWithSchemaQualifiedOwnerNamedAsDatabase() {
        TableSegmentBinderContext fooSchemaTableBinderContext = createTableBinderContext("foo_db", "foo_db");
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> fartherTableBinderContexts = LinkedHashMultimap.create();
        fartherTableBinderContexts.put(CaseInsensitiveString.of("t_order"), fooSchemaTableBinderContext);
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> nearerTableBinderContexts = LinkedHashMultimap.create();
        nearerTableBinderContexts.put(CaseInsensitiveString.of("t_order"), createTableBinderContext("foo_db", "public"));
        ScopedTableSegmentBinderContexts actual = new ScopedTableSegmentBinderContexts(fartherTableBinderContexts, nearerTableBinderContexts, binderContext);
        assertThat(actual.getNearestScopeTableBinderContexts(createQualifiedOwnerSegment("foo_db", "t_order"), postgresqlDatabaseType), contains(fooSchemaTableBinderContext));
    }
    
    @Test
    void assertGetNearestScopeTableBinderContextsWithQuotedSchemaQualifiedOwner() {
        TableSegmentBinderContext quotedSchemaTableBinderContext = createTableBinderContext("foo_db", "\"Foo\"");
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> fartherTableBinderContexts = LinkedHashMultimap.create();
        fartherTableBinderContexts.put(CaseInsensitiveString.of("t_order"), quotedSchemaTableBinderContext);
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> nearerTableBinderContexts = LinkedHashMultimap.create();
        nearerTableBinderContexts.put(CaseInsensitiveString.of("t_order"), createTableBinderContext("foo_db", "foo"));
        ScopedTableSegmentBinderContexts actual = new ScopedTableSegmentBinderContexts(fartherTableBinderContexts, nearerTableBinderContexts, binderContext);
        assertThat(actual.getNearestScopeTableBinderContexts(createQualifiedOwnerSegment("\"Foo\"", "t_order"), postgresqlDatabaseType), contains(quotedSchemaTableBinderContext));
    }
    
    @Test
    void assertGetNearestScopeTableBinderContextsWithUnquotedSchemaQualifiedOwner() {
        TableSegmentBinderContext unquotedSchemaTableBinderContext = createTableBinderContext("foo_db", "foo");
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> fartherTableBinderContexts = LinkedHashMultimap.create();
        fartherTableBinderContexts.put(CaseInsensitiveString.of("t_order"), unquotedSchemaTableBinderContext);
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> nearerTableBinderContexts = LinkedHashMultimap.create();
        nearerTableBinderContexts.put(CaseInsensitiveString.of("t_order"), createTableBinderContext("foo_db", "\"Foo\""));
        ScopedTableSegmentBinderContexts actual = new ScopedTableSegmentBinderContexts(fartherTableBinderContexts, nearerTableBinderContexts, binderContext);
        assertThat(actual.getNearestScopeTableBinderContexts(createQualifiedOwnerSegment("FOO", "t_order"), postgresqlDatabaseType), contains(unquotedSchemaTableBinderContext));
    }
    
    @Test
    void assertGetNearestScopeTableBinderContextsWithQuotedOwnerDistinctFromNearerUnquotedAlias() {
        TableSegmentBinderContext quotedAliasTableBinderContext = mockAliasedTableBinderContext(new IdentifierValue("\"Foo\""));
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> fartherTableBinderContexts = LinkedHashMultimap.create();
        fartherTableBinderContexts.put(CaseInsensitiveString.of("Foo"), quotedAliasTableBinderContext);
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> nearerTableBinderContexts = LinkedHashMultimap.create();
        nearerTableBinderContexts.put(CaseInsensitiveString.of("foo"), mockAliasedTableBinderContext(new IdentifierValue("foo")));
        ScopedTableSegmentBinderContexts actual = new ScopedTableSegmentBinderContexts(fartherTableBinderContexts, nearerTableBinderContexts, binderContext);
        assertThat(actual.getNearestScopeTableBinderContexts(new OwnerSegment(0, 0, new IdentifierValue("\"Foo\"")), postgresqlDatabaseType), contains(quotedAliasTableBinderContext));
    }
    
    private TableSegmentBinderContext mockAliasedTableBinderContext(final IdentifierValue alias) {
        TableSegmentBinderContext result = mock(TableSegmentBinderContext.class);
        when(result.getAliasOrTableName()).thenReturn(Optional.of(alias));
        return result;
    }
    
    @Test
    void assertGetNearestScopeTableBinderContextsWithUnquotedOwnerMatchingNearerUnquotedAlias() {
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> fartherTableBinderContexts = LinkedHashMultimap.create();
        fartherTableBinderContexts.put(CaseInsensitiveString.of("Foo"), mockAliasedTableBinderContext(new IdentifierValue("\"Foo\"")));
        TableSegmentBinderContext unquotedAliasTableBinderContext = mockAliasedTableBinderContext(new IdentifierValue("foo"));
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> nearerTableBinderContexts = LinkedHashMultimap.create();
        nearerTableBinderContexts.put(CaseInsensitiveString.of("foo"), unquotedAliasTableBinderContext);
        ScopedTableSegmentBinderContexts actual = new ScopedTableSegmentBinderContexts(fartherTableBinderContexts, nearerTableBinderContexts, binderContext);
        assertThat(actual.getNearestScopeTableBinderContexts(new OwnerSegment(0, 0, new IdentifierValue("FOO")), postgresqlDatabaseType), contains(unquotedAliasTableBinderContext));
    }
    
    @Test
    void assertGetNearestScopeTableBinderContextsWithDatabaseQualifiedOwnerNamedAsNearerDerivedTable() {
        TableSegmentBinderContext physicalTableBinderContext = createTableBinderContext("foo_db", "foo_db");
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> fartherTableBinderContexts = LinkedHashMultimap.create();
        fartherTableBinderContexts.put(CaseInsensitiveString.of("t_order"), physicalTableBinderContext);
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> nearerTableBinderContexts = LinkedHashMultimap.create();
        nearerTableBinderContexts.put(CaseInsensitiveString.of("t_order"), createTableBinderContext("foo_db", "foo_db", "t_user", TableSourceType.TEMPORARY_TABLE));
        ScopedTableSegmentBinderContexts actual = new ScopedTableSegmentBinderContexts(fartherTableBinderContexts, nearerTableBinderContexts, binderContext);
        assertThat(actual.getNearestScopeTableBinderContexts(createQualifiedOwnerSegment("foo_db", "t_order"), databaseType), contains(physicalTableBinderContext));
    }
    
    @Test
    void assertGetNearestScopeTableBinderContextsWithSchemaQualifiedOwnerNamedAsNearerTableAlias() {
        TableSegmentBinderContext unaliasedTableBinderContext = createTableBinderContext("foo_db", "public");
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> fartherTableBinderContexts = LinkedHashMultimap.create();
        fartherTableBinderContexts.put(CaseInsensitiveString.of("t_order"), unaliasedTableBinderContext);
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> nearerTableBinderContexts = LinkedHashMultimap.create();
        nearerTableBinderContexts.put(CaseInsensitiveString.of("t_order"), createTableBinderContext("foo_db", "public", "t_user", TableSourceType.PHYSICAL_TABLE));
        ScopedTableSegmentBinderContexts actual = new ScopedTableSegmentBinderContexts(fartherTableBinderContexts, nearerTableBinderContexts, binderContext);
        assertThat(actual.getNearestScopeTableBinderContexts(createQualifiedOwnerSegment("public", "t_order"), postgresqlDatabaseType), contains(unaliasedTableBinderContext));
    }
    
    @Test
    void assertGetNearestScopeTableBinderContextsWithQuotedOwnerDistinctFromUnquotedAliasInSameScope() {
        TableSegmentBinderContext quotedAliasTableBinderContext = mockAliasedTableBinderContext(new IdentifierValue("\"Foo\""));
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> currentTableBinderContexts = LinkedHashMultimap.create();
        currentTableBinderContexts.put(CaseInsensitiveString.of("foo"), mockAliasedTableBinderContext(new IdentifierValue("foo")));
        currentTableBinderContexts.put(CaseInsensitiveString.of("Foo"), quotedAliasTableBinderContext);
        ScopedTableSegmentBinderContexts actual = new ScopedTableSegmentBinderContexts(LinkedHashMultimap.create(), currentTableBinderContexts, binderContext);
        assertThat(actual.getNearestScopeTableBinderContexts(new OwnerSegment(0, 0, new IdentifierValue("\"Foo\"")), postgresqlDatabaseType), contains(quotedAliasTableBinderContext));
    }
    
    @Test
    void assertGetValuesWithScopedOuterScope() {
        TableSegmentBinderContext fartherTableBinderContext = mock(TableSegmentBinderContext.class);
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> fartherTableBinderContexts = LinkedHashMultimap.create();
        fartherTableBinderContexts.put(CaseInsensitiveString.of("foo_alias"), fartherTableBinderContext);
        TableSegmentBinderContext nearerTableBinderContext = mock(TableSegmentBinderContext.class);
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> nearerTableBinderContexts = LinkedHashMultimap.create();
        nearerTableBinderContexts.put(CaseInsensitiveString.of("bar_alias"), nearerTableBinderContext);
        TableSegmentBinderContext currentTableBinderContext = mock(TableSegmentBinderContext.class);
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> currentTableBinderContexts = LinkedHashMultimap.create();
        currentTableBinderContexts.put(CaseInsensitiveString.of("foo_alias"), currentTableBinderContext);
        ScopedTableSegmentBinderContexts actual = new ScopedTableSegmentBinderContexts(new ScopedTableSegmentBinderContexts(fartherTableBinderContexts, nearerTableBinderContexts, binderContext),
                currentTableBinderContexts, binderContext);
        assertThat(actual.values(), contains(fartherTableBinderContext, nearerTableBinderContext, currentTableBinderContext));
    }
    
    @Test
    void assertContainsKeyWithScopedOuterScope() {
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> fartherTableBinderContexts = LinkedHashMultimap.create();
        fartherTableBinderContexts.put(CaseInsensitiveString.of("foo_alias"), mock(TableSegmentBinderContext.class));
        ScopedTableSegmentBinderContexts actual = new ScopedTableSegmentBinderContexts(new ScopedTableSegmentBinderContexts(fartherTableBinderContexts, LinkedHashMultimap.create(), binderContext),
                LinkedHashMultimap.create(), binderContext);
        assertTrue(actual.containsKey(CaseInsensitiveString.of("FOO_ALIAS")));
    }
    
    @Test
    void assertGetUnqualifiedColumnTableBinderContexts() {
        TableSegmentBinderContext currentTableBinderContext = mock(TableSegmentBinderContext.class);
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> currentTableBinderContexts = LinkedHashMultimap.create();
        currentTableBinderContexts.put(CaseInsensitiveString.of("foo_alias"), currentTableBinderContext);
        ScopedTableSegmentBinderContexts actual = new ScopedTableSegmentBinderContexts(LinkedHashMultimap.create(), currentTableBinderContexts, binderContext);
        assertThat(actual.getUnqualifiedColumnTableBinderContexts("user_id"), contains(currentTableBinderContext));
    }
    
    @Test
    void assertGetUnqualifiedColumnTableBinderContextsWithUsingColumn() {
        ColumnProjectionSegment usingProjection = new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("user_id")));
        when(binderContext.getUsingColumnNames()).thenReturn(Collections.singleton("user_id"));
        when(binderContext.getJoinTableProjectionSegments()).thenReturn(Collections.singleton(usingProjection));
        ScopedTableSegmentBinderContexts actual = new ScopedTableSegmentBinderContexts(LinkedHashMultimap.create(), LinkedHashMultimap.create(), binderContext);
        assertThat(actual.getUnqualifiedColumnTableBinderContexts("user_id").iterator().next().getProjectionSegments(), contains(usingProjection));
    }
}
