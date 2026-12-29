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

package org.apache.shardingsphere.sharding.rule.attribute;

import org.apache.shardingsphere.infra.algorithm.core.config.AlgorithmConfiguration;
import org.apache.shardingsphere.infra.instance.ComputeNodeInstanceContext;
import org.apache.shardingsphere.infra.rule.attribute.datanode.DataNodeRuleAttribute;
import org.apache.shardingsphere.infra.util.props.PropertiesBuilder;
import org.apache.shardingsphere.infra.util.props.PropertiesBuilder.Property;
import org.apache.shardingsphere.sharding.api.config.ShardingRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.rule.ShardingTableRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.strategy.sharding.StandardShardingStrategyConfiguration;
import org.apache.shardingsphere.sharding.rule.ShardingRule;
import org.apache.shardingsphere.test.infra.fixture.jdbc.MockedDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class ShardingDataNodeRuleAttributeTest {
    
    private DataNodeRuleAttribute ruleAttribute;
    
    @BeforeEach
    void setUp() {
        ShardingRuleConfiguration ruleConfig = new ShardingRuleConfiguration();
        ShardingTableRuleConfiguration tableRuleConfig = new ShardingTableRuleConfiguration("foo_tbl", "ds_${0..1}.foo_tbl");
        tableRuleConfig.setDatabaseShardingStrategy(new StandardShardingStrategyConfiguration("order_id", "database_inline"));
        ruleConfig.getTables().add(tableRuleConfig);
        ruleConfig.getShardingAlgorithms().put("database_inline", new AlgorithmConfiguration("INLINE", PropertiesBuilder.build(new Property("algorithm-expression", "ds_${order_id % 2}"))));
        Map<String, DataSource> dataSources = new LinkedHashMap<>(2, 1F);
        dataSources.put("ds_0", new MockedDataSource());
        dataSources.put("ds_1", new MockedDataSource());
        ruleAttribute = new ShardingRule(ruleConfig, dataSources, mock(ComputeNodeInstanceContext.class), Collections.emptyList()).getAttributes().getAttribute(DataNodeRuleAttribute.class);
    }
    
    @Test
    void assertGetDataNodesByTableName() {
        assertThat(ruleAttribute.getDataNodesByTableName("foo_tbl").size(), is(2));
        assertThat(ruleAttribute.getDataNodesByTableName("FOO_TBL").size(), is(2));
        assertTrue(ruleAttribute.getDataNodesByTableName("bar_tbl").isEmpty());
    }
    
    @Test
    void assertIsReplicaBasedDistribution() {
        assertFalse(ruleAttribute.isReplicaBasedDistribution());
    }
    
    @Test
    void assertIsNeedAccumulate() {
        assertTrue(ruleAttribute.isNeedAccumulate(Collections.singleton("foo_tbl")));
        assertTrue(ruleAttribute.isNeedAccumulate(Collections.singleton("FOO_TBL")));
        assertFalse(ruleAttribute.isNeedAccumulate(Collections.singleton("bar_tbl")));
    }
}
