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

package org.apache.shardingsphere.test.it.sql.binder;

import org.apache.shardingsphere.database.connector.core.metadata.identifier.DefaultSchemaNameResolver;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.binder.engine.SQLBindEngine;
import org.apache.shardingsphere.infra.config.props.ConfigurationProperties;
import org.apache.shardingsphere.infra.exception.kernel.metadata.ColumnNotFoundException;
import org.apache.shardingsphere.infra.exception.kernel.syntax.AmbiguousColumnException;
import org.apache.shardingsphere.infra.hint.HintValueContext;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.resource.ResourceMetaData;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereColumn;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.sql.parser.engine.api.CacheOption;
import org.apache.shardingsphere.sql.parser.engine.api.SQLParserEngine;
import org.apache.shardingsphere.sql.parser.engine.api.SQLStatementVisitorEngine;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.BinaryOperationExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExistsSubqueryExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.QuantifySubqueryExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.subquery.SubqueryExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ColumnProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ShorthandProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.ColumnOrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.sql.Types;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedList;
import java.util.Properties;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

class CorrelatedSubqueryScopeBinderIT {
    
    @Test
    void assertBindShorthandProjectionReferencingShadowedOuterAlias() {
        String sql = "SELECT order_id FROM t_order x WHERE EXISTS (SELECT user_id FROM t_user x WHERE x.user_id = ALL (SELECT x.* FROM t_user p))";
        assertBoundUserIdOfTableUser(getQuantifyProjection(sql));
    }
    
    private ShorthandProjectionSegment getQuantifyProjection(final String sql) {
        SelectStatement actual = (SelectStatement) bindSQL(sql, "PostgreSQL");
        SelectStatement existsSelect = ((ExistsSubqueryExpression) actual.getWhere().get().getExpr()).getSubquery().getSelect();
        SelectStatement quantifySelect = ((QuantifySubqueryExpression) ((BinaryOperationExpression) existsSelect.getWhere().get().getExpr()).getRight()).getSubquery().getSelect();
        return (ShorthandProjectionSegment) quantifySelect.getProjections().getProjections().iterator().next();
    }
    
    private SQLStatement bindSQL(final String sql, final String databaseTypeName) {
        DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, databaseTypeName);
        SQLStatement sqlStatement = new SQLStatementVisitorEngine(databaseTypeName).visit(new SQLParserEngine(databaseTypeName, new CacheOption(128, 1024L)).parse(sql, false));
        return new SQLBindEngine(mockMetaData(databaseType), "foo_db", new HintValueContext()).bind(sqlStatement).getSqlStatement();
    }
    
    private ShardingSphereMetaData mockMetaData(final DatabaseType databaseType) {
        Collection<ShardingSphereDatabase> databases = new LinkedList<>();
        databases.add(
                new ShardingSphereDatabase("foo_db", databaseType, mock(ResourceMetaData.class), mock(RuleMetaData.class), mockSchemas(databaseType), new ConfigurationProperties(new Properties())));
        return new ShardingSphereMetaData(databases, mock(ResourceMetaData.class), mock(RuleMetaData.class), new ConfigurationProperties(new Properties()));
    }
    
    private Collection<ShardingSphereSchema> mockSchemas(final DatabaseType databaseType) {
        Collection<ShardingSphereSchema> result = new LinkedList<>();
        String defaultSchemaName = DefaultSchemaNameResolver.resolveProtocol(databaseType, "foo_db");
        result.add(new ShardingSphereSchema(defaultSchemaName, databaseType, mockTables(), Collections.emptyList()));
        return result;
    }
    
    private Collection<ShardingSphereTable> mockTables() {
        Collection<ShardingSphereTable> result = new LinkedList<>();
        result.add(new ShardingSphereTable("t_order", Arrays.asList(
                new ShardingSphereColumn("order_id", Types.BIGINT, true, false, false, true, false, false),
                new ShardingSphereColumn("user_id", Types.INTEGER, false, false, false, true, false, false),
                new ShardingSphereColumn("status", Types.VARCHAR, false, false, false, true, false, false)),
                Collections.emptyList(), Collections.emptyList()));
        result.add(new ShardingSphereTable("t_user", Collections.singletonList(new ShardingSphereColumn("user_id", Types.INTEGER, true, false, false, true, false, false)),
                Collections.emptyList(), Collections.emptyList()));
        return result;
    }
    
    private void assertBoundUserIdOfTableUser(final ShorthandProjectionSegment actual) {
        assertThat(actual.getActualProjectionSegments().size(), is(1));
        ProjectionSegment actualProjection = actual.getActualProjectionSegments().iterator().next();
        assertThat(((ColumnProjectionSegment) actualProjection).getColumn().getColumnBoundInfo().getOriginalTable().getValue(), is("t_user"));
    }
    
    @Test
    void assertBindRowExpansionProjectionReferencingShadowedOuterAlias() {
        String sql = "SELECT order_id FROM t_order x WHERE EXISTS (SELECT user_id FROM t_user x WHERE x.user_id = ALL (SELECT (x).* FROM t_user p))";
        assertBoundUserIdOfTableUser(getQuantifyProjection(sql));
    }
    
    @Test
    void assertBindColumnReferencingQuotedOuterAliasDistinctFromNearerUnquotedAlias() {
        String sql = "SELECT order_id FROM t_order \"Foo\" WHERE EXISTS (SELECT user_id FROM t_user foo WHERE EXISTS (SELECT \"Foo\".status FROM t_user q))";
        SelectStatement actual = (SelectStatement) bindSQL(sql, "PostgreSQL");
        SelectStatement existsSelect = ((ExistsSubqueryExpression) actual.getWhere().get().getExpr()).getSubquery().getSelect();
        SelectStatement innerExistsSelect = ((ExistsSubqueryExpression) existsSelect.getWhere().get().getExpr()).getSubquery().getSelect();
        ColumnProjectionSegment actualProjection = (ColumnProjectionSegment) innerExistsSelect.getProjections().getProjections().iterator().next();
        assertThat(actualProjection.getColumn().getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
    }
    
    @Test
    void assertBindShorthandProjectionReferencingQuotedOuterAliasDistinctFromFunctionTableAlias() {
        String sql = "SELECT order_id FROM t_order \"Foo\" WHERE EXISTS (SELECT a FROM generate_series(1, 2) AS foo(a) WHERE EXISTS (SELECT \"Foo\".* FROM t_user q))";
        SelectStatement actual = (SelectStatement) bindSQL(sql, "PostgreSQL");
        SelectStatement existsSelect = ((ExistsSubqueryExpression) actual.getWhere().get().getExpr()).getSubquery().getSelect();
        SelectStatement innerExistsSelect = ((ExistsSubqueryExpression) existsSelect.getWhere().get().getExpr()).getSubquery().getSelect();
        ShorthandProjectionSegment actualProjection = (ShorthandProjectionSegment) innerExistsSelect.getProjections().getProjections().iterator().next();
        assertThat(actualProjection.getActualProjectionSegments().size(), is(3));
    }
    
    @Test
    void assertBindShorthandProjectionReferencingQuotedOuterAliasDistinctFromUnquotedAliasInSameScope() {
        String sql = "SELECT order_id FROM t_order x WHERE EXISTS (SELECT 1 FROM t_order foo, t_user \"Foo\" WHERE 1 = ALL (SELECT \"Foo\".* FROM t_user q))";
        assertBoundUserIdOfTableUser(getQuantifyProjection(sql));
    }
    
    @Test
    void assertBindColumnReferencingDatabaseQualifiedOuterTableNamedAsNearerDerivedTable() {
        String sql = "SELECT order_id FROM foo_db.t_order WHERE EXISTS (SELECT user_id FROM (SELECT user_id FROM foo_db.t_user) AS t_order"
                + " WHERE user_id = ALL (SELECT user_id FROM t_user WHERE foo_db.t_order.status = 'OK'))";
        SelectStatement actual = (SelectStatement) bindSQL(sql, "MySQL");
        SelectStatement existsSelect = ((ExistsSubqueryExpression) actual.getWhere().get().getExpr()).getSubquery().getSelect();
        SelectStatement quantifySelect = ((QuantifySubqueryExpression) ((BinaryOperationExpression) existsSelect.getWhere().get().getExpr()).getRight()).getSubquery().getSelect();
        ColumnSegment actualColumn = (ColumnSegment) ((BinaryOperationExpression) quantifySelect.getWhere().get().getExpr()).getLeft();
        assertThat(actualColumn.getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
    }
    
    @Test
    void assertBindColumnReferencingQuotedOuterAliasDistinctFromDerivedTableWithScalarSubqueryProjection() {
        String sql = "SELECT order_id FROM t_order \"Foo\" WHERE EXISTS (SELECT 1 FROM (SELECT (SELECT 1) AS dummy) foo WHERE EXISTS (SELECT \"Foo\".status FROM t_user q))";
        ColumnProjectionSegment actual = (ColumnProjectionSegment) getInnermostSelect(sql, "PostgreSQL").getProjections().getProjections().iterator().next();
        assertThat(actual.getColumn().getColumnBoundInfo().getOriginalTable().getValue(), is("t_order"));
    }
    
    private SelectStatement getInnermostSelect(final String sql, final String databaseTypeName) {
        SelectStatement result = (SelectStatement) bindSQL(sql, databaseTypeName);
        while (result.getWhere().isPresent()) {
            ExpressionSegment expression = result.getWhere().get().getExpr();
            if (expression instanceof ExistsSubqueryExpression) {
                result = ((ExistsSubqueryExpression) expression).getSubquery().getSelect();
            } else if (expression instanceof SubqueryExpressionSegment) {
                result = ((SubqueryExpressionSegment) expression).getSubquery().getSelect();
            } else if (((BinaryOperationExpression) expression).getRight() instanceof QuantifySubqueryExpression) {
                result = ((QuantifySubqueryExpression) ((BinaryOperationExpression) expression).getRight()).getSubquery().getSelect();
            } else {
                break;
            }
        }
        return result;
    }
    
    @Test
    void assertBindShorthandProjectionReferencingQuotedOuterAliasDistinctFromDerivedTableWithScalarSubqueryProjection() {
        String sql = "SELECT order_id FROM t_order \"Foo\" WHERE EXISTS (SELECT 1 FROM (SELECT (SELECT 1) AS dummy) foo WHERE EXISTS (SELECT \"Foo\".* FROM t_user q))";
        ShorthandProjectionSegment actual = (ShorthandProjectionSegment) getInnermostSelect(sql, "PostgreSQL").getProjections().getProjections().iterator().next();
        assertThat(actual.getActualProjectionSegments().size(), is(3));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("localAliasShorthandArguments")
    void assertBindShorthandProjectionDistinctFromLocalAlias(final String name, final String sql, final int expectedColumnCount) {
        ShorthandProjectionSegment actual = (ShorthandProjectionSegment) getInnermostSelect(sql, "PostgreSQL").getProjections().getProjections().iterator().next();
        assertThat(actual.getActualProjectionSegments().size(), is(expectedColumnCount));
    }
    
    private static Stream<Arguments> localAliasShorthandArguments() {
        return Stream.of(
                Arguments.of("quoted owner wildcard", "SELECT 1 FROM t_order \"Foo\" WHERE EXISTS (SELECT \"Foo\".* FROM t_user foo)", 3),
                Arguments.of("quoted owner row expansion", "SELECT 1 FROM t_order \"Foo\" WHERE EXISTS (SELECT (\"Foo\").* FROM t_user foo)", 3),
                Arguments.of("unquoted owner wildcard", "SELECT 1 FROM t_order \"Foo\" WHERE EXISTS (SELECT FOO.* FROM t_user foo)", 1));
    }
    
    @ParameterizedTest(name = "{0}: {1}")
    @MethodSource("columnNotFoundArguments")
    void assertBindColumnNotFound(final String databaseTypeName, final String sql) {
        assertThrows(ColumnNotFoundException.class, () -> bindSQL(sql, databaseTypeName));
    }
    
    private static Stream<Arguments> columnNotFoundArguments() {
        String shadowedProjectionSQL = "SELECT o.order_id FROM t_order o WHERE EXISTS (SELECT user_id FROM t_user i WHERE i.user_id = ALL (SELECT o.order_id FROM t_user o))";
        return Stream.of(
                Arguments.of("MySQL", shadowedProjectionSQL),
                Arguments.of("PostgreSQL", shadowedProjectionSQL),
                Arguments.of("PostgreSQL", "SELECT o.order_id FROM t_order o WHERE EXISTS (SELECT DISTINCT ON (o.order_id) user_id FROM t_user o)"),
                Arguments.of("MySQL", "SELECT o.order_id FROM t_order o WHERE EXISTS (SELECT user_id FROM t_user o GROUP BY ABS(o.order_id))"),
                Arguments.of("MySQL", "SELECT o.order_id FROM t_order o WHERE EXISTS (SELECT user_id FROM t_user o ORDER BY (SELECT o.order_id))"),
                Arguments.of("PostgreSQL", "SELECT 1 FROM generate_series(1, 2) WHERE EXISTS (SELECT missing.generate_series)"),
                Arguments.of("PostgreSQL",
                        "SELECT 1 FROM generate_series(1, 2) f(i) WHERE EXISTS (SELECT 1 FROM t_user u WHERE u.user_id = ALL (SELECT q.user_id FROM t_user q WHERE missing.id = q.user_id))"));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("ambiguousColumnArguments")
    void assertBindAmbiguousColumn(final String sql) {
        assertThrows(AmbiguousColumnException.class, () -> bindSQL(sql, "MySQL"));
    }
    
    private static Stream<Arguments> ambiguousColumnArguments() {
        return Stream.of(
                Arguments.of("SELECT o.order_id FROM t_order o, t_user u WHERE EXISTS (SELECT 1 WHERE 1 = ALL (SELECT user_id))"),
                Arguments.of("SELECT o.order_id FROM t_user u, t_order o WHERE EXISTS (SELECT 1 WHERE 1 = ALL (SELECT user_id))"),
                Arguments.of("SELECT o.order_id FROM t_order o LEFT JOIN t_user u USING (user_id) CROSS JOIN t_user i WHERE EXISTS (SELECT 1 WHERE 1 = ALL (SELECT user_id))"),
                Arguments.of("SELECT o.order_id FROM t_order o NATURAL JOIN t_user u CROSS JOIN t_user i WHERE EXISTS (SELECT 1 WHERE 1 = ALL (SELECT user_id))"));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("nearestScopeColumnArguments")
    void assertBindColumnInNearestScope(final String name, final String databaseTypeName, final String sql, final String expectedTableName) {
        ColumnProjectionSegment actual = (ColumnProjectionSegment) getInnermostSelect(sql, databaseTypeName).getProjections().getProjections().iterator().next();
        assertThat(actual.getColumn().getColumnBoundInfo().getOriginalTable().getValue(), is(expectedTableName));
    }
    
    private static Stream<Arguments> nearestScopeColumnArguments() {
        return Stream.of(
                Arguments.of("left join using column", "MySQL", "SELECT o.order_id FROM t_order o LEFT JOIN t_user u USING (user_id) WHERE EXISTS (SELECT 1 WHERE 1 = ALL (SELECT user_id))",
                        "t_order"),
                Arguments.of("right join using column", "MySQL", "SELECT o.order_id FROM t_order o RIGHT JOIN t_user u USING (user_id) WHERE EXISTS (SELECT 1 WHERE 1 = ALL (SELECT user_id))",
                        "t_user"),
                Arguments.of("natural join column", "MySQL", "SELECT o.order_id FROM t_order o NATURAL JOIN t_user u WHERE EXISTS (SELECT 1 WHERE 1 = ALL (SELECT user_id))", "t_order"),
                Arguments.of("nearer single table", "MySQL", "SELECT 1 FROM t_order o, t_user u WHERE EXISTS (SELECT 1 FROM t_user i WHERE EXISTS (SELECT user_id))", "t_user"),
                Arguments.of("tableless scopes", "MySQL", "SELECT o.user_id FROM t_order o WHERE EXISTS (SELECT o.user_id WHERE EXISTS (SELECT o.user_id WHERE EXISTS (SELECT o.user_id)))",
                        "t_order"),
                Arguments.of("chained using column", "MySQL",
                        "SELECT 1 FROM t_order o JOIN t_user u USING (user_id) RIGHT JOIN t_user i USING (user_id) WHERE EXISTS (SELECT 1 WHERE 1 = ALL (SELECT user_id))", "t_user"),
                Arguments.of("quoted column distinct from unquoted column", "PostgreSQL",
                        "SELECT 1 FROM (SELECT user_id AS foo FROM t_user) a, (SELECT order_id AS \"Foo\" FROM t_order) b WHERE EXISTS (SELECT \"Foo\")", "t_order"),
                Arguments.of("unquoted column distinct from quoted column", "PostgreSQL",
                        "SELECT 1 FROM (SELECT user_id AS foo FROM t_user) a, (SELECT order_id AS \"Foo\" FROM t_order) b WHERE EXISTS (SELECT FOO)", "t_user"),
                Arguments.of("quoted column distinct from nearer unquoted column", "PostgreSQL",
                        "SELECT 1 FROM (SELECT order_id AS \"Foo\" FROM t_order) b WHERE EXISTS (SELECT 1 FROM (SELECT user_id AS foo FROM t_user) a WHERE EXISTS (SELECT \"Foo\"))", "t_order"),
                Arguments.of("quoted owner distinct from local unquoted alias", "PostgreSQL",
                        "SELECT 1 FROM t_order \"Foo\" WHERE EXISTS (SELECT 1 FROM t_user u WHERE 1 = ALL (SELECT \"Foo\".user_id FROM t_user foo WHERE status = 'OK'))", "t_order"),
                Arguments.of("unquoted owner matching local unquoted alias", "PostgreSQL",
                        "SELECT 1 FROM t_order \"Foo\" WHERE EXISTS (SELECT 1 FROM t_user u WHERE 1 = ALL (SELECT FOO.user_id FROM t_user foo WHERE status = 'OK'))", "t_user"));
    }
    
    @Test
    void assertBindGroupByColumnInLocalScope() {
        String sql = "SELECT o.order_id FROM t_order o WHERE EXISTS (SELECT 1 FROM t_user i WHERE i.user_id = ALL (SELECT COUNT(1) FROM t_user u GROUP BY user_id))";
        ColumnOrderByItemSegment actual = (ColumnOrderByItemSegment) getInnermostSelect(sql, "MySQL").getGroupBy().get().getGroupByItems().iterator().next();
        assertThat(actual.getColumn().getColumnBoundInfo().getOriginalTable().getValue(), is("t_user"));
    }
    
    @Test
    void assertBindHavingColumnOfGroupedTable() {
        String sql = "SELECT COUNT(1) FROM t_order o, t_user u GROUP BY u.user_id HAVING user_id > 1";
        ColumnSegment actual = (ColumnSegment) ((BinaryOperationExpression) ((SelectStatement) bindSQL(sql, "MySQL")).getHaving().get().getExpr()).getLeft();
        assertThat(actual.getColumnBoundInfo().getOriginalTable().getValue(), is("t_user"));
    }
    
    @ParameterizedTest(name = "{0}: {1}")
    @MethodSource("functionTableColumnArguments")
    void assertBindColumnReferencingOuterFunctionTable(final String databaseTypeName, final String sql, final String expectedOwnerName, final String expectedColumnName) {
        ColumnSegment actual = ((ColumnProjectionSegment) getInnermostSelect(sql, databaseTypeName).getProjections().getProjections().iterator().next()).getColumn();
        assertThat(actual.getOwner().get().getIdentifier().getValue(), is(expectedOwnerName));
        assertThat(actual.getColumnBoundInfo().getOriginalColumn().getValue(), is(expectedColumnName));
    }
    
    private static Stream<Arguments> functionTableColumnArguments() {
        return Stream.of(
                Arguments.of("Oracle", "SELECT 1 FROM \"t_order\" t WHERE EXISTS (SELECT 1 FROM TABLE(sys.odcinumberlist(1, 2)) x WHERE EXISTS (SELECT x.column_value FROM dual))",
                        "x", "column_value"),
                Arguments.of("PostgreSQL", "SELECT 1 FROM t_order t WHERE EXISTS (SELECT 1 FROM generate_series(1, 2) AS x(value) WHERE EXISTS (SELECT x.value FROM t_user u))", "x", "value"),
                Arguments.of("PostgreSQL", "SELECT 1 FROM generate_series(1, 2) WHERE EXISTS (SELECT generate_series.generate_series)", "generate_series", "generate_series"));
    }
}
