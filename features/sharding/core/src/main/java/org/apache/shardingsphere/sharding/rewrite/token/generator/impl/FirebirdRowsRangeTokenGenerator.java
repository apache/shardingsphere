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

package org.apache.shardingsphere.sharding.rewrite.token.generator.impl;

import com.google.common.base.Preconditions;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.binder.context.segment.select.pagination.PaginationContext;
import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.SelectStatementContext;
import org.apache.shardingsphere.infra.rewrite.sql.token.common.generator.OptionalSQLTokenGenerator;
import org.apache.shardingsphere.sharding.rewrite.token.generator.IgnoreForSingleRoute;
import org.apache.shardingsphere.sharding.rewrite.token.pojo.RowCountToken;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.pagination.PaginationValueSegment;

/**
 * Firebird {@code ROWS m TO n} range token generator.
 *
 * <p>Rewrites the inclusive range into a valid per-shard prefix ({@code ROWS m + n - 1}), while the pagination context
 * retains the logical offset and row count for result merging. Firebird rejects a zero lower bound in {@code ROWS 0 TO n}
 * because it subtracts one from the lower endpoint.</p>
 */
@HighFrequencyInvocation
public final class FirebirdRowsRangeTokenGenerator implements OptionalSQLTokenGenerator<SelectStatementContext>, IgnoreForSingleRoute {
    
    @Override
    public boolean isGenerateSQLToken(final SQLStatementContext sqlStatementContext) {
        if (!(sqlStatementContext instanceof SelectStatementContext)) {
            return false;
        }
        PaginationContext pagination = ((SelectStatementContext) sqlStatementContext).getPaginationContext();
        if (!pagination.getOffsetSegment().isPresent() || !pagination.getRowCountSegment().isPresent()) {
            return false;
        }
        PaginationValueSegment offset = pagination.getOffsetSegment().get();
        PaginationValueSegment rowCount = pagination.getRowCountSegment().get();
        return offset.getStartIndex() == rowCount.getStartIndex() && offset.getStopIndex() < rowCount.getStopIndex();
    }
    
    @Override
    public RowCountToken generateSQLToken(final SelectStatementContext selectStatementContext) {
        PaginationContext pagination = selectStatementContext.getPaginationContext();
        Preconditions.checkState(pagination.getOffsetSegment().isPresent() && pagination.getRowCountSegment().isPresent());
        return new RowCountToken(pagination.getOffsetSegment().get().getStartIndex(), pagination.getRowCountSegment().get().getStopIndex(),
                pagination.getRevisedRowCount(selectStatementContext));
    }
}
