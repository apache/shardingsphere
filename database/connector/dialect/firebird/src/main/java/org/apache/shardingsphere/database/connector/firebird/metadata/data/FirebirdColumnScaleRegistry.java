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

package org.apache.shardingsphere.database.connector.firebird.metadata.data;

import com.google.common.base.Throwables;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.common.collect.ImmutableMap;
import com.google.common.util.concurrent.UncheckedExecutionException;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;

import java.sql.SQLException;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;

/**
 * Registry for Firebird fixed-point columns by table metadata identity.
 *
 * @param <T> table metadata type
 */
public final class FirebirdColumnScaleRegistry<T> {
    
    private final Cache<T, Map<String, FixedPoint>> columns = CacheBuilder.newBuilder().weakKeys().maximumSize(1024L).build();
    
    /**
     * Find cached columns without acquiring a connection.
     *
     * @param table table metadata snapshot
     * @return cached fixed-point columns
     */
    @HighFrequencyInvocation
    public Optional<Map<String, FixedPoint>> findColumns(final T table) {
        return Optional.ofNullable(columns.getIfPresent(table));
    }
    
    /**
     * Load columns once the caller has a connection so a pool wait cannot block its owner.
     *
     * @param table table metadata snapshot
     * @param loader column metadata loader
     * @return fixed-point columns
     * @throws SQLException if column metadata cannot be loaded
     */
    @HighFrequencyInvocation
    public Map<String, FixedPoint> loadColumns(final T table, final Callable<Map<String, FixedPoint>> loader) throws SQLException {
        try {
            return columns.get(table, () -> ImmutableMap.copyOf(loader.call()));
        } catch (final ExecutionException | UncheckedExecutionException ex) {
            Throwable cause = ex.getCause();
            Throwables.throwIfUnchecked(cause);
            Throwables.throwIfInstanceOf(cause, SQLException.class);
            throw new SQLException(cause);
        }
    }
    
    /**
     * JDBC precision and scale of a Firebird fixed-point column.
     */
    @RequiredArgsConstructor(staticName = "of")
    @Getter
    public static final class FixedPoint {
        
        public static final FixedPoint UNSCALED = of(0, 0);
        
        private final int precision;
        
        private final int scale;
    }
}
