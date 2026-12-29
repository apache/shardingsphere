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
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExistsSubqueryExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.FunctionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ColumnProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ShorthandProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.bound.ColumnSegmentBoundInfo;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.FunctionTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.JoinTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.sql.Types;
import java.util.ArrayList;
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

class JoinUsingAliasBinderIT {
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("columnArguments")
    void assertBindColumn(final String name, final String sql, final String expectedTableName, final String expectedColumnName) {
        ColumnSegmentBoundInfo actual = ((ColumnProjectionSegment) getFirstProjection(sql)).getColumn().getColumnBoundInfo();
        assertThat(actual.getOriginalTable().getValue(), is(expectedTableName));
        assertThat(actual.getOriginalColumn().getValue(), is(expectedColumnName));
    }
    
    private ProjectionSegment getFirstProjection(final String sql) {
        SelectStatement boundSelect = bindSQL(sql);
        SelectStatement actual = boundSelect.getWhere().isPresent() ? ((ExistsSubqueryExpression) boundSelect.getWhere().get().getExpr()).getSubquery().getSelect() : boundSelect;
        return actual.getProjections().getProjections().iterator().next();
    }
    
    private SelectStatement bindSQL(final String sql) {
        DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "PostgreSQL");
        SQLStatement sqlStatement = new SQLStatementVisitorEngine("PostgreSQL").visit(new SQLParserEngine("PostgreSQL", new CacheOption(128, 1024L)).parse(sql, false));
        return (SelectStatement) new SQLBindEngine(mockMetaData(databaseType), "foo_db", new HintValueContext()).bind(sqlStatement).getSqlStatement();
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
    
    private static Stream<Arguments> columnArguments() {
        return Stream.of(
                Arguments.of("outer table behind case-different USING alias",
                        "SELECT 1 FROM t_user x WHERE EXISTS (SELECT x.user_id FROM t_order a JOIN t_order b USING (user_id) AS \"X\")", "t_user", "user_id"),
                Arguments.of("local USING alias", "SELECT 1 FROM t_user x WHERE EXISTS (SELECT \"X\".user_id FROM t_order a JOIN t_order b USING (user_id) AS \"X\")", "t_order", "user_id"),
                Arguments.of("quoted USING column after unquoted column",
                        "SELECT j.\"ID\" FROM (SELECT user_id AS id, order_id AS \"ID\" FROM t_order) a JOIN (SELECT user_id AS id, order_id AS \"ID\" FROM t_order) b USING (\"ID\") AS j", "t_order",
                        "order_id"),
                Arguments.of("quoted USING column before unquoted column",
                        "SELECT j.\"ID\" FROM (SELECT order_id AS \"ID\", user_id AS id FROM t_order) a JOIN (SELECT order_id AS \"ID\", user_id AS id FROM t_order) b USING (\"ID\") AS j", "t_order",
                        "order_id"),
                Arguments.of("unquoted column of two USING columns",
                        "SELECT j.id FROM (SELECT user_id AS id, order_id AS \"ID\" FROM t_order) a JOIN (SELECT user_id AS id, order_id AS \"ID\" FROM t_order) b USING (id, \"ID\") AS j", "t_order",
                        "user_id"),
                Arguments.of("quoted column of two USING columns",
                        "SELECT j.\"ID\" FROM (SELECT user_id AS id, order_id AS \"ID\" FROM t_order) a JOIN (SELECT user_id AS id, order_id AS \"ID\" FROM t_order) b USING (id, \"ID\") AS j",
                        "t_order", "order_id"));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("shorthandArguments")
    void assertBindShorthand(final String name, final String sql, final String expectedColumnNames) {
        Collection<String> actual = new LinkedList<>();
        for (ProjectionSegment each : ((ShorthandProjectionSegment) getFirstProjection(sql)).getActualProjectionSegments()) {
            actual.add(((ColumnProjectionSegment) each).getColumn().getColumnBoundInfo().getOriginalColumn().getValue());
        }
        assertThat(String.join(",", actual), is(expectedColumnNames));
    }
    
    private static Stream<Arguments> shorthandArguments() {
        return Stream.of(
                Arguments.of("outer table behind case-different USING alias", "SELECT 1 FROM t_user x WHERE EXISTS (SELECT x.* FROM t_order a JOIN t_order b USING (user_id) AS \"X\")", "user_id"),
                Arguments.of("row expansion of outer table behind case-different USING alias",
                        "SELECT 1 FROM t_user x WHERE EXISTS (SELECT (x).* FROM t_order a JOIN t_order b USING (user_id) AS \"X\")", "user_id"),
                Arguments.of("quoted USING column after unquoted column",
                        "SELECT j.* FROM (SELECT user_id AS id, order_id AS \"ID\" FROM t_order) a JOIN (SELECT user_id AS id, order_id AS \"ID\" FROM t_order) b USING (\"ID\") AS j", "order_id"),
                Arguments.of("quoted USING column before unquoted column",
                        "SELECT j.* FROM (SELECT order_id AS \"ID\", user_id AS id FROM t_order) a JOIN (SELECT order_id AS \"ID\", user_id AS id FROM t_order) b USING (\"ID\") AS j", "order_id"),
                Arguments.of("two USING columns differing in case",
                        "SELECT j.* FROM (SELECT user_id AS id, order_id AS \"ID\" FROM t_order) a JOIN (SELECT user_id AS id, order_id AS \"ID\" FROM t_order) b USING (\"ID\", id) AS j",
                        "order_id,user_id"),
                Arguments.of("unqualified wildcard keeps column differing in case",
                        "SELECT * FROM (SELECT user_id AS id, order_id AS \"ID\" FROM t_order) a JOIN (SELECT user_id AS id, order_id AS \"ID\" FROM t_order) b USING (\"ID\") AS j",
                        "order_id,user_id,user_id"),
                Arguments.of("lateral subquery in cross join", "SELECT q.* FROM t_user u JOIN t_order o USING (user_id) AS j CROSS JOIN LATERAL (SELECT j.user_id) q", "user_id"),
                Arguments.of("lateral subquery in comma join", "SELECT q.* FROM t_user u JOIN t_order o USING (user_id) AS j , LATERAL (SELECT j.user_id) q", "user_id"),
                Arguments.of("lateral subquery in nested join",
                        "SELECT q.* FROM t_user u JOIN t_order o USING (user_id) AS j CROSS JOIN (t_user i CROSS JOIN LATERAL (SELECT j.user_id) q)", "user_id"));
    }
    
    @Test
    void assertBindUsingColumnByIdentifier() {
        ColumnSegment actual =
                ((JoinTableSegment) bindSQL("SELECT 1 FROM (SELECT user_id AS id, order_id AS \"ID\" FROM t_order) a JOIN (SELECT user_id AS id, order_id AS \"ID\" FROM t_order) b USING (\"ID\")")
                        .getFrom().get()).getUsing().iterator().next();
        assertThat(actual.getColumnBoundInfo().getOriginalColumn().getValue(), is("order_id"));
        assertThat(actual.getOtherUsingColumnBoundInfo().getOriginalColumn().getValue(), is("order_id"));
    }
    
    @Test
    void assertBindFunctionTableReferencingUsingAlias() {
        SelectStatement select = bindSQL("SELECT 1 FROM t_user u JOIN t_order o USING (user_id) AS j CROSS JOIN generate_series(1, j.user_id) AS s(value)");
        FunctionSegment function = (FunctionSegment) ((FunctionTableSegment) ((JoinTableSegment) select.getFrom().get()).getRight()).getTableFunction();
        ColumnSegment actual = (ColumnSegment) new ArrayList<>(function.getParameters()).get(1);
        assertThat(actual.getColumnBoundInfo().getOriginalTable().getValue(), is("t_user"));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("columnNotFoundArguments")
    void assertBindColumnNotFound(final String name, final String sql) {
        assertThrows(ColumnNotFoundException.class, () -> bindSQL(sql));
    }
    
    private static Stream<Arguments> columnNotFoundArguments() {
        return Stream.of(
                Arguments.of("unlisted column differing in case",
                        "SELECT j.id FROM (SELECT user_id AS id, order_id AS \"ID\" FROM t_order) a JOIN (SELECT user_id AS id, order_id AS \"ID\" FROM t_order) b USING (\"ID\") AS j"),
                Arguments.of("USING alias of sibling join in ON condition",
                        "SELECT 1 FROM t_user u JOIN t_order o USING (user_id) AS j CROSS JOIN (t_user i JOIN t_order k ON j.user_id = k.user_id)"),
                Arguments.of("USING alias of following join in lateral subquery", "SELECT 1 FROM (SELECT j.user_id) q CROSS JOIN (t_user u JOIN t_order o USING (user_id) AS j)"));
    }
}
