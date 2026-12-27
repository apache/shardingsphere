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

package org.apache.shardingsphere.sharding.route.engine;

import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.config.props.ConfigurationProperties;
import org.apache.shardingsphere.infra.hint.HintValueContext;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.route.context.RouteContext;
import org.apache.shardingsphere.infra.session.connection.ConnectionContext;
import org.apache.shardingsphere.infra.session.query.QueryContext;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.sharding.exception.metadata.ShardingTableRuleNotFoundException;
import org.apache.shardingsphere.sharding.exception.syntax.UnsupportedShardingOperationException;
import org.apache.shardingsphere.sharding.rule.ShardingRule;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.TableNameSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.InsertStatement;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ShardingSQLRouterTest {
    
    private final ShardingSQLRouter sqlRouter = new ShardingSQLRouter();
    
    @Test
    void assertCreateRouteContextWithUpdateOrInsertOnShardingTableAndSkippedMetadataValidate() {
        HintValueContext hintValueContext = new HintValueContext();
        hintValueContext.setSkipMetadataValidate(true);
        ShardingRule rule = mock(ShardingRule.class);
        Collection<String> tableNames = Collections.singleton("t_order");
        when(rule.getShardingLogicTableNames(tableNames)).thenReturn(tableNames);
        when(rule.isShardingTable("t_order")).thenReturn(true);
        QueryContext queryContext = createQueryContext("t_order", hintValueContext);
        assertThrows(UnsupportedShardingOperationException.class,
                () -> sqlRouter.createRouteContext(queryContext, mock(RuleMetaData.class), mock(ShardingSphereDatabase.class), rule, tableNames, new ConfigurationProperties(new Properties())));
    }
    
    @Test
    void assertCreateRouteContextWithUpdateOrInsertOnNonShardingTable() {
        ShardingRule rule = mock(ShardingRule.class);
        Collection<String> tableNames = Collections.singleton("t_config");
        when(rule.getShardingLogicTableNames(tableNames)).thenReturn(Collections.emptyList());
        QueryContext queryContext = createQueryContext("t_config", new HintValueContext());
        RouteContext actual = sqlRouter.createRouteContext(queryContext, mock(RuleMetaData.class), mock(ShardingSphereDatabase.class), rule, tableNames, new ConfigurationProperties(new Properties()));
        assertTrue(actual.getRouteUnits().isEmpty());
    }
    
    @Test
    void assertCreateRouteContextWithUpdateOrInsertOnNonShardingTableReadingShardingTable() {
        ShardingRule rule = mock(ShardingRule.class);
        Collection<String> tableNames = Arrays.asList("t_config", "t_order");
        when(rule.getShardingLogicTableNames(tableNames)).thenReturn(Collections.singleton("t_order"));
        QueryContext queryContext = createQueryContext("t_config", new HintValueContext());
        assertThrows(ShardingTableRuleNotFoundException.class,
                () -> sqlRouter.createRouteContext(queryContext, mock(RuleMetaData.class), mock(ShardingSphereDatabase.class), rule, tableNames, new ConfigurationProperties(new Properties())));
    }
    
    private QueryContext createQueryContext(final String tableName, final HintValueContext hintValueContext) {
        SimpleTableSegment table = new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue(tableName)));
        InsertStatement sqlStatement = InsertStatement.builder().databaseType(TypedSPILoader.getService(DatabaseType.class, "MySQL")).table(table).updateOrInsert(true).build();
        SQLStatementContext sqlStatementContext = mock(SQLStatementContext.class, RETURNS_DEEP_STUBS);
        when(sqlStatementContext.getTablesContext().getDatabaseNames()).thenReturn(Collections.emptyList());
        when(sqlStatementContext.getSqlStatement()).thenReturn(sqlStatement);
        return new QueryContext(sqlStatementContext, "", Collections.emptyList(), hintValueContext, mock(ConnectionContext.class), mock(ShardingSphereMetaData.class));
    }
}
