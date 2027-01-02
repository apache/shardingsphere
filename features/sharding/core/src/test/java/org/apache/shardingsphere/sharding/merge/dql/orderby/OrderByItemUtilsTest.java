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

package org.apache.shardingsphere.sharding.merge.dql.orderby;

import org.apache.shardingsphere.database.connector.core.metadata.database.enums.NullsOrderType;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.ProjectionsContext;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.impl.ColumnProjection;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereColumn;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.sql.parser.statement.core.enums.OrderDirection;
import org.apache.shardingsphere.sql.parser.statement.core.enums.TableSourceType;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.ColumnOrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.ExpressionOrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.IndexOrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.OrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.bound.ColumnSegmentBoundInfo;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.sql.Types;
import java.util.Arrays;
import java.util.Collections;
import java.util.Optional;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

class OrderByItemUtilsTest {
    
    private static final DatabaseType DATABASE_TYPE = TypedSPILoader.getService(DatabaseType.class, "FIXTURE");
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("findCaseSensitiveArguments")
    void assertFindCaseSensitive(final String name, final OrderByItemSegment segment, final Optional<Boolean> expected) {
        ColumnProjection projection = new ColumnProjection(null, new IdentifierValue("code"), null, DATABASE_TYPE, null, null, createColumnBoundInfo("bar_tbl", "code"));
        ProjectionsContext projectionsContext = new ProjectionsContext(0, 0, false, Collections.singleton(projection));
        ShardingSphereSchema schema = new ShardingSphereSchema("foo_db", DATABASE_TYPE, Arrays.asList(createTable("foo_tbl", false), createTable("bar_tbl", true)), Collections.emptyList());
        assertThat(OrderByItemUtils.findCaseSensitive(segment, projectionsContext, schema), is(expected));
    }
    
    private static ColumnSegmentBoundInfo createColumnBoundInfo(final String tableName, final String columnName) {
        return new ColumnSegmentBoundInfo(null, new IdentifierValue(tableName), new IdentifierValue(columnName), TableSourceType.PHYSICAL_TABLE);
    }
    
    private ShardingSphereTable createTable(final String tableName, final boolean caseSensitive) {
        ShardingSphereColumn column = new ShardingSphereColumn("code", Types.VARCHAR, false, false, caseSensitive, true, false, true);
        return new ShardingSphereTable(tableName, Collections.singleton(column), Collections.emptyList(), Collections.emptyList());
    }
    
    private static Stream<Arguments> findCaseSensitiveArguments() {
        return Stream.of(
                Arguments.of("Case insensitive column", createColumnOrderByItem("foo_tbl", "code"), Optional.of(false)),
                Arguments.of("Case sensitive column", createColumnOrderByItem("bar_tbl", "code"), Optional.of(true)),
                Arguments.of("Index of visible column projection", new IndexOrderByItemSegment(0, 0, 1, OrderDirection.ASC, NullsOrderType.FIRST), Optional.of(true)),
                Arguments.of("Index out of visible projections", new IndexOrderByItemSegment(0, 0, 2, OrderDirection.ASC, NullsOrderType.FIRST), Optional.empty()),
                Arguments.of("Missing table", createColumnOrderByItem("missing_tbl", "code"), Optional.empty()),
                Arguments.of("Missing column", createColumnOrderByItem("foo_tbl", "missing_col"), Optional.empty()),
                Arguments.of("Expression", new ExpressionOrderByItemSegment(0, 0, "LOWER(code)", OrderDirection.ASC, NullsOrderType.FIRST), Optional.empty()));
    }
    
    private static ColumnOrderByItemSegment createColumnOrderByItem(final String tableName, final String columnName) {
        ColumnSegment column = new ColumnSegment(0, 0, new IdentifierValue(columnName));
        column.setColumnBoundInfo(createColumnBoundInfo(tableName, columnName));
        return new ColumnOrderByItemSegment(column, OrderDirection.ASC, NullsOrderType.FIRST);
    }
}
