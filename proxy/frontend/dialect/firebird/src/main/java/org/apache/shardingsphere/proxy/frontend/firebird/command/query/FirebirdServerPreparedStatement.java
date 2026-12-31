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

package org.apache.shardingsphere.proxy.frontend.firebird.command.query;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.hint.HintValueContext;
import org.apache.shardingsphere.proxy.backend.connector.records.ExecutionRecordCounts;
import org.apache.shardingsphere.proxy.backend.session.ServerPreparedStatement;

/**
 * Prepared statement for Firebird.
 */
@RequiredArgsConstructor
@Getter
public final class FirebirdServerPreparedStatement implements ServerPreparedStatement {
    
    private static final ExecutionRecordCounts ZERO_RECORD_COUNTS = new ExecutionRecordCounts(0L, 0L);
    
    private final String sql;
    
    private final SQLStatementContext sqlStatementContext;
    
    private final HintValueContext hintValueContext;
    
    @Setter
    private long affectedRows;
    
    @Setter
    private ExecutionRecordCounts executionRecordCounts = ZERO_RECORD_COUNTS;
}
