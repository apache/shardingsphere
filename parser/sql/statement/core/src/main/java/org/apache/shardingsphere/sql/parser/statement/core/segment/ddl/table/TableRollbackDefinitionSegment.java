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

package org.apache.shardingsphere.sql.parser.statement.core.segment.ddl.table;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.sql.parser.statement.core.segment.ddl.AlterDefinitionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.simple.LiteralExpressionSegment;

import java.util.Optional;

/**
 * Table rollback definition segment.
 */
@RequiredArgsConstructor
@Getter
public final class TableRollbackDefinitionSegment implements AlterDefinitionSegment {
    
    private final int startIndex;
    
    private final int stopIndex;
    
    private final LiteralExpressionSegment timestamp;
    
    private final LiteralExpressionSegment snapshotId;
    
    /**
     * Get the rollback timestamp.
     *
     * @return rollback timestamp
     */
    public Optional<LiteralExpressionSegment> getTimestamp() {
        return Optional.ofNullable(timestamp);
    }
    
    /**
     * Get the rollback snapshot ID.
     *
     * @return rollback snapshot ID
     */
    public Optional<LiteralExpressionSegment> getSnapshotId() {
        return Optional.ofNullable(snapshotId);
    }
}
