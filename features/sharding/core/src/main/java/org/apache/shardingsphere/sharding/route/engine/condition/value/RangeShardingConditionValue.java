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

package org.apache.shardingsphere.sharding.route.engine.condition.value;

import com.google.common.collect.Range;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.ToString;

import java.util.Collections;
import java.util.List;

/**
 * Sharding condition value for range.
 * 
 * @param <T> type of sharding condition value
 */
@RequiredArgsConstructor
@Getter
@ToString
public final class RangeShardingConditionValue<T extends Comparable<?>> implements ShardingConditionValue {
    
    private final String columnName;
    
    private final String tableName;
    
    private final Range<T> valueRange;
    
    private final List<Integer> parameterMarkerIndexes;
    
    @Setter
    private boolean integerColumnPredicate;
    
    public RangeShardingConditionValue(final String columnName, final String tableName, final Range<T> valueRange) {
        this(columnName, tableName, valueRange, Collections.emptyList());
    }
}
