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

package org.apache.shardingsphere.infra.binder.engine.statement.dml;

import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.binder.engine.statement.SQLStatementBinderContext;
import org.apache.shardingsphere.infra.hint.HintValueContext;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereColumn;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.sql.parser.statement.core.enums.OrderDirection;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.ErrorLoggingSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.ReturningSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.assignment.ColumnAssignmentSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.assignment.SetAssignmentSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.BinaryOperationExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.complex.CommonTableExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.LiteralExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.subquery.SubquerySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ColumnProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionsSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ShorthandProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.OrderBySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.ColumnOrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.predicate.WhereSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.AliasSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.OwnerSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.WithSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.TableNameSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.UpdateStatement;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class UpdateStatementBinderTest {
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "FIXTURE");
    
    @Test
    void assertBind() {
        SimpleTableSegment simpleTableSegment = new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_order")));
        ErrorLoggingSegment errorLogging = new ErrorLoggingSegment(0, 0, null, null, "UNLIMITED");
        ProjectionsSegment projections = new ProjectionsSegment(10, 15);
        projections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(10, 15, new IdentifierValue("status"))));
        ReturningSegment returning = new ReturningSegment(0, 15, projections);
        UpdateStatement updateStatement = UpdateStatement.builder()
                .databaseType(databaseType)
                .table(simpleTableSegment)
                .ignore(true)
                .where(new WhereSegment(0, 0, new BinaryOperationExpression(0, 0, new ColumnSegment(0, 0, new IdentifierValue("status")),
                        new LiteralExpressionSegment(0, 0, 0), "=", "status = 1")))
                .errorLogging(errorLogging)
                .returning(returning)
                .build();
        UpdateStatement actual = new UpdateStatementBinder().bind(updateStatement, new SQLStatementBinderContext(createMetaData(), "foo_db", new HintValueContext(), updateStatement));
        assertThat(actual, not(updateStatement));
        assertTrue(actual.isIgnore());
        assertThat(actual.getErrorLogging().get(), is(errorLogging));
        assertThat(actual.getReturning().get().getStartIndex(), is(returning.getStartIndex()));
        assertThat(actual.getReturning().get().getStopIndex(), is(returning.getStopIndex()));
        ColumnProjectionSegment returningProjection = (ColumnProjectionSegment) actual.getReturning().get().getProjections().getProjections().iterator().next();
        assertThat(returningProjection.getColumn().getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
        assertThat(returningProjection.getColumn().getColumnBoundInfo().getOriginalColumn().getValue(), is("status"));
        assertThat(actual.getTable(), not(updateStatement.getTable()));
        assertThat(actual.getTable(), isA(SimpleTableSegment.class));
        assertTrue(actual.getWhere().isPresent());
        assertThat(actual.getWhere().get(), not(updateStatement.getWhere()));
        assertThat(actual.getWhere().get(), isA(WhereSegment.class));
        assertTrue(updateStatement.getWhere().isPresent());
        assertThat(actual.getWhere().get().getExpr(), not(updateStatement.getWhere().get().getExpr()));
        assertThat(actual.getWhere().get().getExpr(), isA(BinaryOperationExpression.class));
        assertThat(((BinaryOperationExpression) actual.getWhere().get().getExpr()).getLeft(), isA(ColumnSegment.class));
        assertThat(((ColumnSegment) ((BinaryOperationExpression) actual.getWhere().get().getExpr()).getLeft()).getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
    }
    
    @Test
    void assertBindOrderByColumnWithCte() {
        UpdateStatement updateStatement = UpdateStatement.builder()
                .databaseType(databaseType)
                .with(createWithSegment())
                .table(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_order"))))
                .setAssignment(new SetAssignmentSegment(0, 0, Collections.singletonList(
                        new ColumnAssignmentSegment(0, 0, Collections.singletonList(new ColumnSegment(0, 0, new IdentifierValue("status"))), new LiteralExpressionSegment(0, 0, 1)))))
                .orderBy(new OrderBySegment(0, 0, Collections.singletonList(new ColumnOrderByItemSegment(
                        new ColumnSegment(0, 0, new IdentifierValue("user_id")), OrderDirection.ASC, null))))
                .build();
        UpdateStatement actual = new UpdateStatementBinder().bind(updateStatement, new SQLStatementBinderContext(createMetaData(), "foo_db", new HintValueContext(), updateStatement));
        ColumnOrderByItemSegment actualOrderByItem = (ColumnOrderByItemSegment) actual.getOrderBy().get().getOrderByItems().iterator().next();
        assertThat(actualOrderByItem.getColumn().getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
    }
    
    private WithSegment createWithSegment() {
        return new WithSegment(0, 0, new LinkedList<>(Collections.singletonList(
                new CommonTableExpressionSegment(0, 0, new AliasSegment(0, 0, new IdentifierValue("combined_users")), new SubquerySegment(0, 0, createWithSelectStatement(), ""), null))),
                false);
    }
    
    private SelectStatement createWithSelectStatement() {
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("user_id"))));
        return SelectStatement.builder().databaseType(databaseType).projections(projections).from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_user")))).build();
    }
    
    @Test
    void assertBindUpdateTargetTableAlias() {
        SimpleTableSegment targetTable = new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("o")));
        SimpleTableSegment fromTable = new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_order")));
        fromTable.setAlias(new AliasSegment(0, 0, new IdentifierValue("o")));
        ColumnSegment columnSegment = new ColumnSegment(0, 0, new IdentifierValue("status"));
        UpdateStatement updateStatement = UpdateStatement.builder()
                .databaseType(databaseType)
                .table(targetTable)
                .from(fromTable)
                .setAssignment(new SetAssignmentSegment(0, 0, Collections.singletonList(
                        new ColumnAssignmentSegment(0, 0, Collections.singletonList(columnSegment), new LiteralExpressionSegment(0, 0, 1)))))
                .targetTableIsFromAlias(true)
                .build();
        UpdateStatement actual = new UpdateStatementBinder().bind(updateStatement, new SQLStatementBinderContext(createMetaData(), "foo_db", new HintValueContext(), updateStatement));
        ColumnSegment actualColumn = actual.getAssignment().get().getAssignments().iterator().next().getColumns().iterator().next();
        assertThat(((SimpleTableSegment) actual.getTable()).getTableName().getIdentifier().getValue(), is("t_order"));
        assertThat(actual.getTable().getAliasName().get(), is("o"));
        assertThat(actualColumn.getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
        assertTrue(actual.isTargetTableIsFromAlias());
    }
    
    @Test
    void assertBindUpdateTargetTableNameWithFromAlias() {
        SimpleTableSegment targetTable = new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_order")));
        SimpleTableSegment fromTable = new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_order")));
        fromTable.setAlias(new AliasSegment(0, 0, new IdentifierValue("o")));
        ColumnSegment columnSegment = new ColumnSegment(0, 0, new IdentifierValue("status"));
        UpdateStatement updateStatement = UpdateStatement.builder()
                .databaseType(databaseType)
                .table(targetTable)
                .from(fromTable)
                .setAssignment(new SetAssignmentSegment(0, 0, Collections.singletonList(
                        new ColumnAssignmentSegment(0, 0, Collections.singletonList(columnSegment), new LiteralExpressionSegment(0, 0, 1)))))
                .targetTableIsFromAlias(true)
                .build();
        UpdateStatement actual = new UpdateStatementBinder().bind(updateStatement, new SQLStatementBinderContext(createMetaData(), "foo_db", new HintValueContext(), updateStatement));
        ColumnSegment actualColumn = actual.getAssignment().get().getAssignments().iterator().next().getColumns().iterator().next();
        assertThat(((SimpleTableSegment) actual.getTable()).getTableName().getIdentifier().getValue(), is("t_order"));
        assertThat(actualColumn.getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
        assertTrue(actual.isTargetTableIsFromAlias());
    }
    
    @Test
    void assertBindSchemaQualifiedUpdateTargetTableAlias() {
        SimpleTableSegment targetTable = new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("o")));
        SimpleTableSegment fromTable = new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_order")));
        fromTable.setOwner(new OwnerSegment(0, 0, new IdentifierValue("foo_db")));
        fromTable.setAlias(new AliasSegment(0, 0, new IdentifierValue("o")));
        UpdateStatement updateStatement = UpdateStatement.builder()
                .databaseType(databaseType)
                .table(targetTable)
                .from(fromTable)
                .setAssignment(new SetAssignmentSegment(0, 0, Collections.singletonList(
                        new ColumnAssignmentSegment(0, 0, Collections.singletonList(new ColumnSegment(0, 0, new IdentifierValue("status"))), new LiteralExpressionSegment(0, 0, 1)))))
                .targetTableIsFromAlias(true)
                .build();
        UpdateStatement actual = new UpdateStatementBinder().bind(updateStatement, new SQLStatementBinderContext(createMetaData(), "foo_db", new HintValueContext(), updateStatement));
        assertThat(((SimpleTableSegment) actual.getTable()).getTableName().getIdentifier().getValue(), is("t_order"));
        assertThat(actual.getTable().getAliasName().get(), is("o"));
        assertTrue(((SimpleTableSegment) actual.getTable()).getOwner().isPresent());
        assertThat(((SimpleTableSegment) actual.getTable()).getOwner().get().getIdentifier().getValue(), is("foo_db"));
        assertTrue(actual.isTargetTableIsFromAlias());
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("returningScopes")
    void assertBindReturningWithSourceTables(final ShorthandProjectionSegment projection, final List<String> expectedTables) {
        SimpleTableSegment target = new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_order")));
        target.setAlias(new AliasSegment(0, 0, new IdentifierValue("o")));
        SimpleTableSegment source = new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_user")));
        source.setAlias(new AliasSegment(0, 0, new IdentifierValue("u")));
        ProjectionsSegment projections = new ProjectionsSegment(10, 20);
        projections.getProjections().add(projection);
        UpdateStatement statement = UpdateStatement.builder().databaseType(databaseType).table(target).from(source).returning(new ReturningSegment(0, 20, projections)).build();
        UpdateStatement actual = new UpdateStatementBinder().bind(statement, new SQLStatementBinderContext(createMetaData(), "foo_db", new HintValueContext(), statement, Collections.emptyList()));
        ShorthandProjectionSegment actualProjection = (ShorthandProjectionSegment) actual.getReturning().get().getProjections().getProjections().iterator().next();
        List<String> actualTables = new ArrayList<>(actualProjection.getActualProjectionSegments().size());
        for (ProjectionSegment each : actualProjection.getActualProjectionSegments()) {
            actualTables.add(((ColumnProjectionSegment) each).getColumn().getColumnBoundInfo().getOriginalTable().getValue());
        }
        assertThat(actualTables, is(expectedTables));
    }
    
    @Test
    void assertBindReturningTargetColumnWithRowAliases() {
        ProjectionsSegment projections = new ProjectionsSegment(0, 0);
        projections.getProjections().add(new ColumnProjectionSegment(new ColumnSegment(0, 0, new IdentifierValue("status"))));
        for (String each : Arrays.asList("OLD", "NEW")) {
            ColumnSegment column = new ColumnSegment(0, 0, new IdentifierValue("status"));
            column.setOwner(new OwnerSegment(0, 0, new IdentifierValue(each)));
            projections.getProjections().add(new ColumnProjectionSegment(column));
        }
        UpdateStatement updateStatement = UpdateStatement.builder().databaseType(databaseType).table(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_order"))))
                .returning(new ReturningSegment(0, 0, projections)).build();
        UpdateStatement actual = new UpdateStatementBinder().bind(updateStatement, new SQLStatementBinderContext(createMetaData(), "foo_db", new HintValueContext(), updateStatement));
        for (ProjectionSegment each : actual.getReturning().get().getProjections().getProjections()) {
            assertThat(((ColumnProjectionSegment) each).getColumn().getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
        }
    }
    
    @Test
    void assertBindReturningSourceColumn() {
        SimpleTableSegment target = new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_order")));
        target.setAlias(new AliasSegment(0, 0, new IdentifierValue("o")));
        SimpleTableSegment source = new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_user")));
        source.setAlias(new AliasSegment(0, 0, new IdentifierValue("u")));
        ColumnSegment column = new ColumnSegment(10, 20, new IdentifierValue("user_id"));
        column.setOwner(new OwnerSegment(10, 10, new IdentifierValue("u")));
        ProjectionsSegment projections = new ProjectionsSegment(10, 20);
        projections.getProjections().add(new ColumnProjectionSegment(column));
        UpdateStatement statement = UpdateStatement.builder().databaseType(databaseType).table(target).from(source).returning(new ReturningSegment(0, 20, projections)).build();
        UpdateStatement actual = new UpdateStatementBinder().bind(statement, new SQLStatementBinderContext(createMetaData(), "foo_db", new HintValueContext(), statement, Collections.emptyList()));
        ColumnProjectionSegment actualProjection = (ColumnProjectionSegment) actual.getReturning().get().getProjections().getProjections().iterator().next();
        assertThat(actualProjection.getColumn().getColumnBoundInfo().getOriginalTable().getValue(), is("t_user"));
    }
    
    private static Stream<Arguments> returningScopes() {
        ShorthandProjectionSegment all = new ShorthandProjectionSegment(10, 20);
        ShorthandProjectionSegment target = new ShorthandProjectionSegment(10, 20);
        target.setOwner(new OwnerSegment(10, 10, new IdentifierValue("o")));
        ShorthandProjectionSegment source = new ShorthandProjectionSegment(10, 20);
        source.setOwner(new OwnerSegment(10, 10, new IdentifierValue("u")));
        return Stream.of(
                Arguments.of(all, Arrays.asList("t_order", "t_order", "t_order", "t_user")),
                Arguments.of(target, Arrays.asList("t_order", "t_order", "t_order")),
                Arguments.of(source, Collections.singletonList("t_user")));
    }
    
    private ShardingSphereMetaData createMetaData() {
        ShardingSphereSchema schema = mock(ShardingSphereSchema.class, RETURNS_DEEP_STUBS);
        IdentifierValue fooDatabase = new IdentifierValue("foo_db");
        IdentifierValue tOrder = new IdentifierValue("t_order");
        IdentifierValue tUser = new IdentifierValue("t_user");
        when(schema.getTable("t_order").getAllColumns()).thenReturn(Arrays.asList(
                new ShardingSphereColumn("order_id", Types.INTEGER, true, false, false, true, false, false),
                new ShardingSphereColumn("user_id", Types.INTEGER, false, false, false, true, false, false),
                new ShardingSphereColumn("status", Types.INTEGER, false, false, false, true, false, false)));
        when(schema.getTable("t_user").getAllColumns()).thenReturn(Collections.singletonList(new ShardingSphereColumn("user_id", Types.INTEGER, false, false, false, true, false, false)));
        when(schema.getTable(tOrder).getAllColumns()).thenReturn(Arrays.asList(
                new ShardingSphereColumn("order_id", Types.INTEGER, true, false, false, true, false, false),
                new ShardingSphereColumn("user_id", Types.INTEGER, false, false, false, true, false, false),
                new ShardingSphereColumn("status", Types.INTEGER, false, false, false, true, false, false)));
        when(schema.getTable(tUser).getAllColumns()).thenReturn(Collections.singletonList(new ShardingSphereColumn("user_id", Types.INTEGER, false, false, false, true, false, false)));
        ShardingSphereMetaData result = mock(ShardingSphereMetaData.class, RETURNS_DEEP_STUBS);
        when(result.getDatabase("foo_db").getSchema("foo_db")).thenReturn(schema);
        when(result.getDatabase(fooDatabase).getSchema(fooDatabase)).thenReturn(schema);
        when(result.containsDatabase("foo_db")).thenReturn(true);
        when(result.containsDatabase(fooDatabase)).thenReturn(true);
        when(result.getDatabase("foo_db").getDefaultSchemaName()).thenReturn("foo_db");
        when(result.getDatabase(fooDatabase).getDefaultSchemaName()).thenReturn("foo_db");
        when(result.getDatabase("foo_db").containsSchema("foo_db")).thenReturn(true);
        when(result.getDatabase(fooDatabase).containsSchema(fooDatabase)).thenReturn(true);
        when(result.getDatabase("foo_db").getSchema("foo_db").containsTable("t_order")).thenReturn(true);
        when(result.getDatabase("foo_db").getSchema("foo_db").containsTable("t_user")).thenReturn(true);
        when(result.getDatabase(fooDatabase).getSchema(fooDatabase).containsTable(tOrder)).thenReturn(true);
        when(result.getDatabase(fooDatabase).getSchema(fooDatabase).containsTable(tUser)).thenReturn(true);
        return result;
    }
}
