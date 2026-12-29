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

package org.apache.shardingsphere.sqlfederation.distsql.handler.query;

import org.apache.shardingsphere.distsql.handler.executor.spi.query.DistSQLQueryExecutor;
import org.apache.shardingsphere.distsql.statement.DistSQLStatement;
import org.apache.shardingsphere.infra.config.rule.scope.GlobalRuleConfiguration;
import org.apache.shardingsphere.infra.merge.result.impl.local.LocalDataQueryResultRow;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.sqlfederation.config.SQLFederationCacheOption;
import org.apache.shardingsphere.sqlfederation.config.SQLFederationRuleConfiguration;
import org.apache.shardingsphere.sqlfederation.distsql.statement.queryable.ShowSQLFederationRuleStatement;
import org.apache.shardingsphere.sqlfederation.rule.SQLFederationRule;
import org.apache.shardingsphere.sqlfederation.spi.SQLFederationProvider;
import org.apache.shardingsphere.test.it.distsql.handler.engine.query.DistSQLGlobalRuleQueryExecutorAssert;
import org.apache.shardingsphere.test.it.distsql.handler.engine.query.DistSQLRuleQueryExecutorSettings;
import org.apache.shardingsphere.test.it.distsql.handler.engine.query.DistSQLRuleQueryExecutorTestCaseArgumentsProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ArgumentsSource;

import java.sql.SQLException;
import java.util.Collection;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DistSQLRuleQueryExecutorSettings("cases/show-sql-federation-rule.xml")
class ShowSQLFederationRuleExecutorTest {
    
    @ParameterizedTest(name = "DistSQL -> {0}")
    @ArgumentsSource(DistSQLRuleQueryExecutorTestCaseArgumentsProvider.class)
    void assertExecuteQuery(@SuppressWarnings("unused") final String distSQL, final DistSQLStatement sqlStatement,
                            final GlobalRuleConfiguration currentRuleConfig, final Collection<LocalDataQueryResultRow> expected) throws SQLException {
        SQLFederationRule rule = mock(SQLFederationRule.class);
        SQLFederationProvider provider = mock(SQLFederationProvider.class);
        when(provider.getType()).thenReturn("NONE");
        when(rule.getProvider()).thenReturn(provider);
        new DistSQLGlobalRuleQueryExecutorAssert(rule).assertQueryResultRows(sqlStatement, currentRuleConfig, expected);
    }
    
    @Test
    void assertShowEnabledProvider() {
        SQLFederationRule rule = mock(SQLFederationRule.class);
        SQLFederationProvider provider = mock(SQLFederationProvider.class);
        when(rule.getConfiguration()).thenReturn(new SQLFederationRuleConfiguration(false, new SQLFederationCacheOption(4, 64L), "CALCITE"));
        when(rule.getProvider()).thenReturn(provider);
        when(rule.isSqlFederationEnabled()).thenReturn(true);
        when(provider.getType()).thenReturn("CALCITE");
        ShowSQLFederationRuleExecutor executor = (ShowSQLFederationRuleExecutor) TypedSPILoader.getService(DistSQLQueryExecutor.class, ShowSQLFederationRuleStatement.class);
        executor.setRule(rule);
        LocalDataQueryResultRow actual = executor.getRows(null, null).iterator().next();
        assertThat(actual.getCell(1), is("true"));
        assertThat(actual.getCell(4), is("CALCITE"));
    }
}
