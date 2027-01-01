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

package org.apache.shardingsphere.data.pipeline.core.ingest.dumper.mapper;

import lombok.ToString;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierScope;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.LookupMode;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.metadata.identifier.DatabaseIdentifierContextFactory;
import org.apache.shardingsphere.infra.metadata.identifier.ShardingSphereMetaDataContainer;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.Map;

/**
 * Actual table name and logic table name mapper.
 */
@ToString
public final class ActualAndLogicTableNameMapper {
    
    private final ShardingSphereMetaDataContainer<String> logicTableNames = new ShardingSphereMetaDataContainer<>(DatabaseIdentifierContextFactory.createDefault(), IdentifierScope.TABLE);
    
    public ActualAndLogicTableNameMapper(final Map<String, String> tableNameMap) {
        logicTableNames.rebuild(tableNameMap);
    }
    
    /**
     * Get actual table names.
     *
     * @return actual table names
     */
    public Collection<String> getActualTableNames() {
        return logicTableNames.getAllNames();
    }
    
    /**
     * Get the logic table name by exact name or a unique case-insensitive match.
     *
     * @param actualTableName actual table name
     * @return logic table name, or {@code null} if not found
     */
    @HighFrequencyInvocation
    @Nullable
    public String getLogicTableName(final String actualTableName) {
        return logicTableNames.get(actualTableName);
    }
    
    /**
     * Get the logic table name using the source lookup mode.
     *
     * @param actualTableName actual table name
     * @param lookupMode source table lookup mode
     * @return logic table name, or {@code null} if not found
     */
    @HighFrequencyInvocation
    @Nullable
    public String getLogicTableName(final String actualTableName, final LookupMode lookupMode) {
        return LookupMode.EXACT == lookupMode && !logicTableNames.getAllNames().contains(actualTableName) ? null : getLogicTableName(actualTableName);
    }
}
