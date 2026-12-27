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

package org.apache.shardingsphere.sharding.merge.dql.combine;

import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.QueryResult;
import org.apache.shardingsphere.infra.merge.result.MergedResult;
import org.apache.shardingsphere.infra.merge.result.impl.decorator.DecoratorMergedResult;
import org.apache.shardingsphere.sharding.merge.dql.ComparableByteArray;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;

/**
 * Decorator merged result for union, which removes duplicate rows from different shards.
 */
@HighFrequencyInvocation
public final class UnionDecoratorMergedResult extends DecoratorMergedResult {
    
    private final int columnCount;
    
    private final Collection<Collection<Object>> returnedRows = new HashSet<>();
    
    public UnionDecoratorMergedResult(final MergedResult mergedResult, final QueryResult queryResult) throws SQLException {
        super(mergedResult);
        columnCount = queryResult.getMetaData().getColumnCount();
    }
    
    @Override
    public boolean next() throws SQLException {
        while (getMergedResult().next()) {
            if (returnedRows.add(getCurrentRow())) {
                return true;
            }
        }
        return false;
    }
    
    private Collection<Object> getCurrentRow() throws SQLException {
        Collection<Object> result = new ArrayList<>(columnCount);
        for (int columnIndex = 1; columnIndex <= columnCount; columnIndex++) {
            Object value = getMergedResult().getValue(columnIndex, Object.class);
            result.add(value instanceof byte[] ? new ComparableByteArray((byte[]) value) : value);
        }
        return result;
    }
}
