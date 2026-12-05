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

package org.apache.shardingsphere.sharding.route.engine.checker.util;

import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.executor.sql.context.NationalCharacterString;
import org.apache.shardingsphere.sharding.route.engine.condition.ShardingConditions;
import org.apache.shardingsphere.sharding.route.engine.condition.value.ListShardingConditionValue;
import org.apache.shardingsphere.sharding.rule.ShardingRule;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.assignment.ColumnAssignmentSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.ParameterMarkerExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.Optional;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ShardingRouteContextCheckUtilsTest {
    
    @Test
    void assertCreateShardingConditions() {
        SQLStatementContext sqlStatementContext = mock(SQLStatementContext.class, RETURNS_DEEP_STUBS);
        when(sqlStatementContext.getTablesContext().getTableNames()).thenReturn(Collections.singleton("foo_tbl"));
        ShardingRule rule = mock(ShardingRule.class);
        when(rule.findShardingColumn("foo_col", "foo_tbl")).thenReturn(Optional.of("foo_col"));
        ColumnAssignmentSegment assignment = new ColumnAssignmentSegment(0, 0,
                Collections.singletonList(new ColumnSegment(0, 0, new IdentifierValue("foo_col"))), new ParameterMarkerExpressionSegment(0, 0, 0));
        Optional<ShardingConditions> actual = ShardingRouteContextCheckUtils.createShardingConditions(
                sqlStatementContext, rule, Collections.singletonList(assignment), Collections.singletonList(new NationalCharacterString("foo_value")));
        assertTrue(actual.isPresent());
        ListShardingConditionValue<?> actualValue = (ListShardingConditionValue<?>) actual.get().getConditions().get(0).getValues().iterator().next();
        assertThat(actualValue.getColumnName(), is("foo_col"));
        assertThat(actualValue.getTableName(), is("foo_tbl"));
        assertThat(actualValue.getValues().iterator().next(), is("foo_value"));
    }
}
