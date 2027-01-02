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

package org.apache.shardingsphere.data.pipeline.core.importer;

import com.cedarsoftware.util.CaseInsensitiveMap;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.ToString;
import org.apache.shardingsphere.data.pipeline.api.PipelineDataSourceConfiguration;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.mapper.TableAndSchemaNameMapper;
import org.apache.shardingsphere.data.pipeline.core.ratelimit.JobRateLimitAlgorithm;
import org.apache.shardingsphere.database.connector.core.metadata.database.metadata.DialectDatabaseMetaData;
import org.apache.shardingsphere.database.connector.core.type.DatabaseTypeRegistry;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;

/**
 * Importer configuration.
 */
@Getter
@ToString(exclude = {"dataSourceConfig", "tableAndSchemaNameMapper"})
public final class ImporterConfiguration {
    
    private final PipelineDataSourceConfiguration dataSourceConfig;
    
    @Getter(AccessLevel.NONE)
    private final Map<String, Collection<String>> tableAndRequiredColumnsMap;
    
    private final TableAndSchemaNameMapper tableAndSchemaNameMapper;
    
    private final int batchSize;
    
    private final JobRateLimitAlgorithm rateLimitAlgorithm;
    
    private final int retryTimes;
    
    private final int concurrency;
    
    public ImporterConfiguration(final PipelineDataSourceConfiguration dataSourceConfig, final Map<String, Collection<String>> tableAndRequiredColumnsMap,
                                 final TableAndSchemaNameMapper tableAndSchemaNameMapper, final int batchSize, final JobRateLimitAlgorithm rateLimitAlgorithm, final int retryTimes,
                                 final int concurrency) {
        this.dataSourceConfig = dataSourceConfig;
        this.tableAndRequiredColumnsMap = tableAndRequiredColumnsMap instanceof CaseInsensitiveMap ? tableAndRequiredColumnsMap : new CaseInsensitiveMap<>(tableAndRequiredColumnsMap);
        this.tableAndSchemaNameMapper = tableAndSchemaNameMapper;
        this.batchSize = batchSize;
        this.rateLimitAlgorithm = rateLimitAlgorithm;
        this.retryTimes = retryTimes;
        this.concurrency = concurrency;
    }
    
    /**
     * Get sharding columns.
     *
     * @param logicTableName logic table name
     * @return sharding columns
     */
    @HighFrequencyInvocation
    public Collection<String> getShardingColumns(final String logicTableName) {
        return tableAndRequiredColumnsMap.getOrDefault(logicTableName, Collections.emptyList());
    }
    
    /**
     * Find schema name.
     *
     * @param logicTableName logic table name
     * @return schema name
     */
    public Optional<String> findSchemaName(final String logicTableName) {
        DialectDatabaseMetaData dialectDatabaseMetaData = new DatabaseTypeRegistry(dataSourceConfig.getDatabaseType()).getDialectDatabaseMetaData();
        return dialectDatabaseMetaData.getSchemaOption().isSchemaAvailable() ? Optional.ofNullable(tableAndSchemaNameMapper.getSchemaName(logicTableName)) : Optional.empty();
    }
}
