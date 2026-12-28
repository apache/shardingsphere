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

package org.apache.shardingsphere.sharding.route.engine;

import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.algorithm.core.config.AlgorithmConfiguration;
import org.apache.shardingsphere.infra.binder.context.statement.type.CommonSQLStatementContext;
import org.apache.shardingsphere.infra.config.props.ConfigurationProperties;
import org.apache.shardingsphere.infra.connection.kernel.KernelProcessor;
import org.apache.shardingsphere.infra.exception.generic.UnsupportedSQLOperationException;
import org.apache.shardingsphere.infra.hint.HintValueContext;
import org.apache.shardingsphere.infra.instance.ComputeNodeInstanceContext;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.resource.ResourceMetaData;
import org.apache.shardingsphere.infra.metadata.database.resource.unit.StorageUnit;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.session.connection.ConnectionContext;
import org.apache.shardingsphere.infra.session.query.QueryContext;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.infra.util.props.PropertiesBuilder;
import org.apache.shardingsphere.infra.util.props.PropertiesBuilder.Property;
import org.apache.shardingsphere.sharding.api.config.ShardingRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.rule.ShardingTableRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.strategy.sharding.StandardShardingStrategyConfiguration;
import org.apache.shardingsphere.sharding.rule.ShardingRule;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.TableNameSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.InsertStatement;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ShardingUpdateOrInsertRestrictionTest {
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "MySQL");
    
    @Test
    void assertGenerateExecutionContextWithDataSourceHint() {
        HintValueContext hintValueContext = new HintValueContext();
        hintValueContext.setDataSourceName("ds_1");
        QueryContext queryContext = createQueryContext("t_order", hintValueContext);
        assertThrows(UnsupportedSQLOperationException.class,
                () -> new KernelProcessor().generateExecutionContext(queryContext, new RuleMetaData(Collections.emptyList()), new ConfigurationProperties(new Properties())));
    }
    
    @Test
    void assertGenerateExecutionContextWithSkippedMetadataValidate() {
        HintValueContext hintValueContext = new HintValueContext();
        hintValueContext.setSkipMetadataValidate(true);
        QueryContext queryContext = createQueryContext("t_order", hintValueContext);
        assertThrows(UnsupportedSQLOperationException.class,
                () -> new KernelProcessor().generateExecutionContext(queryContext, new RuleMetaData(Collections.emptyList()), new ConfigurationProperties(new Properties())));
    }
    
    @Test
    void assertGenerateExecutionContextWithBothHints() {
        HintValueContext hintValueContext = new HintValueContext();
        hintValueContext.setDataSourceName("ds_1");
        hintValueContext.setSkipMetadataValidate(true);
        QueryContext queryContext = createQueryContext("t_order", hintValueContext);
        assertThrows(UnsupportedSQLOperationException.class,
                () -> new KernelProcessor().generateExecutionContext(queryContext, new RuleMetaData(Collections.emptyList()), new ConfigurationProperties(new Properties())));
    }
    
    @Test
    void assertGenerateExecutionContextWithUpperCaseTableName() {
        HintValueContext hintValueContext = new HintValueContext();
        hintValueContext.setDataSourceName("ds_1");
        QueryContext queryContext = createQueryContext("T_ORDER", hintValueContext);
        assertThrows(UnsupportedSQLOperationException.class,
                () -> new KernelProcessor().generateExecutionContext(queryContext, new RuleMetaData(Collections.emptyList()), new ConfigurationProperties(new Properties())));
    }
    
    private QueryContext createQueryContext(final String tableName, final HintValueContext hintValueContext) {
        ShardingRuleConfiguration ruleConfig = new ShardingRuleConfiguration();
        ShardingTableRuleConfiguration tableRuleConfig = new ShardingTableRuleConfiguration("t_order", "ds_${0..1}.t_order");
        tableRuleConfig.setDatabaseShardingStrategy(new StandardShardingStrategyConfiguration("order_id", "database_inline"));
        ruleConfig.getTables().add(tableRuleConfig);
        ruleConfig.getShardingAlgorithms().put("database_inline", new AlgorithmConfiguration("INLINE", PropertiesBuilder.build(new Property("algorithm-expression", "ds_${order_id % 2}"))));
        Map<String, DataSource> dataSources = new LinkedHashMap<>(2, 1F);
        dataSources.put("ds_0", mock(DataSource.class));
        dataSources.put("ds_1", mock(DataSource.class));
        ShardingRule shardingRule = new ShardingRule(ruleConfig, dataSources, mock(ComputeNodeInstanceContext.class, RETURNS_DEEP_STUBS), Collections.emptyList());
        ResourceMetaData resourceMetaData = mock(ResourceMetaData.class, RETURNS_DEEP_STUBS);
        Map<String, StorageUnit> storageUnits = new LinkedHashMap<>(2, 1F);
        storageUnits.put("ds_0", mock(StorageUnit.class, RETURNS_DEEP_STUBS));
        storageUnits.put("ds_1", mock(StorageUnit.class, RETURNS_DEEP_STUBS));
        when(resourceMetaData.getStorageUnits()).thenReturn(storageUnits);
        ShardingSphereDatabase database = new ShardingSphereDatabase(
                "foo_db", databaseType, resourceMetaData, new RuleMetaData(Collections.singleton(shardingRule)), Collections.emptyList(), new ConfigurationProperties(new Properties()));
        ShardingSphereMetaData metaData = mock(ShardingSphereMetaData.class);
        when(metaData.getDatabase("foo_db")).thenReturn(database);
        ConnectionContext connectionContext = mock(ConnectionContext.class);
        when(connectionContext.getCurrentDatabaseName()).thenReturn(Optional.of("foo_db"));
        SimpleTableSegment table = new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue(tableName)));
        InsertStatement sqlStatement = InsertStatement.builder().databaseType(databaseType).table(table).updateOrInsert(true).build();
        return new QueryContext(new CommonSQLStatementContext(sqlStatement), "", Collections.emptyList(), hintValueContext, connectionContext, metaData);
    }
}
