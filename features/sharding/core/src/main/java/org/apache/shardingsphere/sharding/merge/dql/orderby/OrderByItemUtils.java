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

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.ProjectionsContext;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.impl.ColumnProjection;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.ColumnOrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.IndexOrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.OrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.bound.ColumnSegmentBoundInfo;

import java.util.Optional;

/**
 * Order by item utility class.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class OrderByItemUtils {
    
    /**
     * Find case sensitivity of bound column.
     *
     * @param segment order by item segment
     * @param projectionsContext projections context
     * @param schema schema
     * @return case sensitivity of bound column
     */
    @HighFrequencyInvocation
    public static Optional<Boolean> findCaseSensitive(final OrderByItemSegment segment, final ProjectionsContext projectionsContext, final ShardingSphereSchema schema) {
        Optional<ColumnSegmentBoundInfo> boundInfo = findColumnBoundInfo(segment, projectionsContext);
        if (!boundInfo.isPresent() || !schema.containsTable(boundInfo.get().getOriginalTable())) {
            return Optional.empty();
        }
        ShardingSphereTable table = schema.getTable(boundInfo.get().getOriginalTable());
        return table.containsColumn(boundInfo.get().getOriginalColumn()) ? Optional.of(table.getColumn(boundInfo.get().getOriginalColumn()).isCaseSensitive()) : Optional.empty();
    }
    
    private static Optional<ColumnSegmentBoundInfo> findColumnBoundInfo(final OrderByItemSegment segment, final ProjectionsContext projectionsContext) {
        if (segment instanceof ColumnOrderByItemSegment) {
            return Optional.ofNullable(((ColumnOrderByItemSegment) segment).getColumn().getColumnBoundInfo());
        }
        return segment instanceof IndexOrderByItemSegment
                ? projectionsContext.findColumnProjection(((IndexOrderByItemSegment) segment).getColumnIndex()).map(ColumnProjection::getColumnBoundInfo)
                : Optional.empty();
    }
}
