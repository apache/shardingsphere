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

package org.apache.shardingsphere.sql.parser.statement.core.segment.dml.predicate;

import lombok.Getter;
import org.apache.shardingsphere.sql.parser.statement.core.segment.SQLSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;

import java.util.LinkedList;
import java.util.List;

/**
 * Lock segment.
 */
@Getter
public final class LockSegment implements SQLSegment {
    
    private final int startIndex;
    
    private final int stopIndex;
    
    private final List<SimpleTableSegment> tables = new LinkedList<>();
    
    private final List<ColumnSegment> columns = new LinkedList<>();
    
    private final boolean forUpdate;
    
    public LockSegment(final int startIndex, final int stopIndex) {
        this(startIndex, stopIndex, false);
    }
    
    public LockSegment(final int startIndex, final int stopIndex, final boolean forUpdate) {
        this.startIndex = startIndex;
        this.stopIndex = stopIndex;
        this.forUpdate = forUpdate;
    }
}
