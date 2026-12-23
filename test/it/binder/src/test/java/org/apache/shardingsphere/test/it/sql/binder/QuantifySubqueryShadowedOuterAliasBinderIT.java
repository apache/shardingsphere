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
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.QuantifySubqueryExpression;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ColumnProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ShorthandProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.junit.jupiter.api.Test;

import java.sql.Types;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedList;
import java.util.Properties;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.mock;

class QuantifySubqueryShadowedOuterAliasBinderIT {
    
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
}
