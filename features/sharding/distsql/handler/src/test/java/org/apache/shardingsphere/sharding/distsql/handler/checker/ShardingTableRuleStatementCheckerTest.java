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

package org.apache.shardingsphere.sharding.distsql.handler.checker;

import org.apache.shardingsphere.distsql.segment.AlgorithmSegment;
import org.apache.shardingsphere.infra.algorithm.core.config.AlgorithmConfiguration;
import org.apache.shardingsphere.infra.algorithm.core.exception.AlgorithmInitializationException;
import org.apache.shardingsphere.infra.algorithm.core.exception.InvalidAlgorithmDefinitionException;
import org.apache.shardingsphere.infra.config.keygen.impl.ColumnKeyGenerateStrategiesRuleConfiguration;
import org.apache.shardingsphere.infra.exception.generic.UnsupportedSQLOperationException;
import org.apache.shardingsphere.infra.exception.kernel.metadata.datanode.InvalidDataNodeFormatException;
import org.apache.shardingsphere.infra.exception.kernel.metadata.resource.storageunit.MissingRequiredStorageUnitsException;
import org.apache.shardingsphere.infra.exception.kernel.metadata.rule.DuplicateRuleException;
import org.apache.shardingsphere.infra.exception.kernel.metadata.rule.InvalidRuleConfigurationException;
import org.apache.shardingsphere.infra.exception.kernel.metadata.rule.MissingRequiredRuleException;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.resource.ResourceMetaData;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.spi.exception.ServiceProviderNotFoundException;
import org.apache.shardingsphere.infra.util.props.PropertiesBuilder;
import org.apache.shardingsphere.infra.util.props.PropertiesBuilder.Property;
import org.apache.shardingsphere.sharding.api.config.ShardingRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.rule.ShardingAutoTableRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.rule.ShardingTableReferenceRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.rule.ShardingTableRuleConfiguration;
import org.apache.shardingsphere.sharding.api.config.strategy.sharding.StandardShardingStrategyConfiguration;
import org.apache.shardingsphere.sharding.distsql.segment.strategy.AuditStrategySegment;
import org.apache.shardingsphere.sharding.distsql.segment.strategy.KeyGenerateStrategySegment;
import org.apache.shardingsphere.sharding.distsql.segment.strategy.ShardingAuditorSegment;
import org.apache.shardingsphere.sharding.distsql.segment.strategy.ShardingStrategySegment;
import org.apache.shardingsphere.sharding.distsql.segment.table.AbstractTableRuleSegment;
import org.apache.shardingsphere.sharding.distsql.segment.table.AutoTableRuleSegment;
import org.apache.shardingsphere.sharding.distsql.segment.table.TableRuleSegment;
import org.apache.shardingsphere.sharding.exception.strategy.InvalidShardingStrategyConfigurationException;
import org.apache.shardingsphere.test.infra.fixture.jdbc.MockedDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.sql.DataSource;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ShardingTableRuleStatementCheckerTest {
    
    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ShardingSphereDatabase database;
    
    private final ShardingRuleConfiguration shardingRuleConfig = createShardingRuleConfiguration();
    
    private final ResourceMetaData resourceMetaData = new ResourceMetaData(createDataSource());
    
    @Test
    void assertCheckCreateSuccess() {
        setUpDatabase();
        Collection<AbstractTableRuleSegment> rules = new LinkedList<>();
        rules.add(createCompleteAutoTableRule());
        rules.add(createCompleteTableRule());
        assertDoesNotThrow(() -> ShardingTableRuleStatementChecker.checkCreation(database, rules, false, shardingRuleConfig));
    }
    
    private void setUpDatabase() {
        when(database.getName()).thenReturn("schema");
        when(database.getResourceMetaData()).thenReturn(resourceMetaData);
        when(database.getRuleMetaData()).thenReturn(new RuleMetaData(Collections.emptyList()));
    }
    
    @Test
    void assertCheckAlterSuccess() {
        setUpDatabase();
        Collection<AbstractTableRuleSegment> rules = new LinkedList<>();
        AutoTableRuleSegment autoTableRuleSegment = new AutoTableRuleSegment("t_order", Arrays.asList("ds_0", "ds_1"), null, null);
        autoTableRuleSegment.setShardingColumn("order_id");
        autoTableRuleSegment.setShardingAlgorithmSegment(new AlgorithmSegment("CORE.AUTO.FIXTURE", PropertiesBuilder.build(new Property("sharding-count", "2"))));
        rules.add(autoTableRuleSegment);
        assertDoesNotThrow(() -> ShardingTableRuleStatementChecker.checkAlteration(database, rules, shardingRuleConfig));
    }
    
    @Test
    void assertCheckerBindingTableSuccess() {
        setUpDatabase();
        ShardingRuleConfiguration shardingRuleConfig = createShardingRuleConfiguration();
        shardingRuleConfig.getBindingTableGroups().add(new ShardingTableReferenceRuleConfiguration("reference_0", "t_order,t_order_item"));
        Collection<AbstractTableRuleSegment> rules = new LinkedList<>();
        AutoTableRuleSegment autoTable1 = new AutoTableRuleSegment("t_order", Arrays.asList("ds_0", "ds_1"), null, null);
        autoTable1.setShardingColumn("order_id");
        autoTable1.setShardingAlgorithmSegment(new AlgorithmSegment("CORE.AUTO.FIXTURE", PropertiesBuilder.build(new Property("sharding-count", "2"))));
        rules.add(autoTable1);
        AutoTableRuleSegment autoTable2 = new AutoTableRuleSegment("t_order_item", Arrays.asList("ds_0", "ds_1"), null, null);
        autoTable2.setShardingColumn("order_id");
        autoTable2.setShardingAlgorithmSegment(new AlgorithmSegment("CORE.AUTO.FIXTURE", PropertiesBuilder.build(new Property("sharding-count", "2"))));
        rules.add(autoTable2);
        assertDoesNotThrow(() -> ShardingTableRuleStatementChecker.checkAlteration(database, rules, shardingRuleConfig));
    }
    
    @Test
    void assertCheckCreationWithDuplicated() {
        when(database.getName()).thenReturn("schema");
        List<AbstractTableRuleSegment> rules = Arrays.asList(
                new AutoTableRuleSegment("t_order_duplicated", Arrays.asList("ds_0", "ds_1"), null, null),
                new AutoTableRuleSegment("t_order_duplicated", Arrays.asList("ds_0", "ds_1"), null, null));
        assertThrows(DuplicateRuleException.class, () -> ShardingTableRuleStatementChecker.checkCreation(database, rules, false, shardingRuleConfig));
    }
    
    @Test
    void assertCheckCreationWithIdentical() {
        when(database.getName()).thenReturn("schema");
        Collection<AbstractTableRuleSegment> rules = Collections.singleton(new AutoTableRuleSegment("t_order", Arrays.asList("ds_0", "ds_1"), null, null));
        assertThrows(DuplicateRuleException.class, () -> ShardingTableRuleStatementChecker.checkCreation(database, rules, false, shardingRuleConfig));
    }
    
    @Test
    void assertCheckAlterationWithRuleRequiredMissed() {
        when(database.getName()).thenReturn("schema");
        Collection<AbstractTableRuleSegment> rules = Collections.singleton(new AutoTableRuleSegment("t_order_required_missed", Arrays.asList("ds_0", "ds_1"), null, null));
        assertThrows(MissingRequiredRuleException.class, () -> ShardingTableRuleStatementChecker.checkAlteration(database, rules, shardingRuleConfig));
    }
    
    @Test
    void assertCheckCreationWithResourceRequiredMissed() {
        setUpDatabase();
        Collection<AbstractTableRuleSegment> rules = Collections.singleton(new AutoTableRuleSegment("t_product", Arrays.asList("ds_required_missed", "ds_1"), null, null));
        assertThrows(MissingRequiredStorageUnitsException.class, () -> ShardingTableRuleStatementChecker.checkCreation(database, rules, false, shardingRuleConfig));
    }
    
    @Test
    void assertCheckCreationWithInvalidKeyGenerateAlgorithm() {
        setUpDatabase();
        AutoTableRuleSegment autoTableRuleSegment = new AutoTableRuleSegment("t_product", Arrays.asList("ds_0", "ds_1"),
                new KeyGenerateStrategySegment("product_id", new AlgorithmSegment("invalid", PropertiesBuilder.build(new Property("invalid", "invalid")))), null);
        assertThrows(ServiceProviderNotFoundException.class,
                () -> ShardingTableRuleStatementChecker.checkCreation(database, Collections.singleton(autoTableRuleSegment), false, shardingRuleConfig));
    }
    
    @Test
    void assertCheckCreationWithReferencedKeyGenerator() {
        setUpDatabase();
        AutoTableRuleSegment autoTableRuleSegment = new AutoTableRuleSegment("t_product", Arrays.asList("ds_0", "ds_1"), new KeyGenerateStrategySegment("product_id", "existing_snowflake"), null);
        autoTableRuleSegment.setShardingColumn("product_id");
        autoTableRuleSegment.setShardingAlgorithmSegment(new AlgorithmSegment("FOO.DISTSQL.FIXTURE", PropertiesBuilder.build(new Property("", ""))));
        assertDoesNotThrow(() -> ShardingTableRuleStatementChecker.checkCreation(database, Collections.singleton(autoTableRuleSegment), false, shardingRuleConfig));
    }
    
    @Test
    void assertCheckCreationWithMissingReferencedKeyGenerator() {
        setUpDatabase();
        AutoTableRuleSegment autoTableRuleSegment = new AutoTableRuleSegment("t_product", Arrays.asList("ds_0", "ds_1"), new KeyGenerateStrategySegment("product_id", "missing_snowflake"), null);
        autoTableRuleSegment.setShardingColumn("product_id");
        autoTableRuleSegment.setShardingAlgorithmSegment(new AlgorithmSegment("FOO.DISTSQL.FIXTURE", PropertiesBuilder.build(new Property("", ""))));
        assertThrows(MissingRequiredRuleException.class,
                () -> ShardingTableRuleStatementChecker.checkCreation(database, Collections.singleton(autoTableRuleSegment), false, shardingRuleConfig));
    }
    
    @Test
    void assertCheckCreationWithInvalidAuditAlgorithm() {
        setUpDatabase();
        AutoTableRuleSegment autoTableRuleSegment = new AutoTableRuleSegment("t_product", Arrays.asList("ds_0", "ds_1"), null,
                new AuditStrategySegment(Collections.singleton(new ShardingAuditorSegment("sharding_key_required_auditor", new AlgorithmSegment("invalid", new Properties()))), true));
        assertThrows(ServiceProviderNotFoundException.class,
                () -> ShardingTableRuleStatementChecker.checkCreation(database, Collections.singleton(autoTableRuleSegment), false, shardingRuleConfig));
    }
    
    @Test
    void assertCheckAutoTableWithNotExistShardingAlgorithms() {
        setUpDatabase();
        AutoTableRuleSegment autoTableRuleSegment = new AutoTableRuleSegment("t_product", Arrays.asList("ds_0", "ds_1"), null, null);
        autoTableRuleSegment.setShardingColumn("product_id");
        autoTableRuleSegment.setShardingAlgorithmSegment(new AlgorithmSegment("not_exist", PropertiesBuilder.build(new Property("", ""))));
        Collection<AbstractTableRuleSegment> rules = Collections.singleton(autoTableRuleSegment);
        assertThrows(ServiceProviderNotFoundException.class, () -> ShardingTableRuleStatementChecker.checkCreation(database, rules, false, shardingRuleConfig));
    }
    
    @Test
    void assertCheckAutoTableWithComplexShardingAlgorithms() {
        setUpDatabase();
        AutoTableRuleSegment autoTableRuleSegment = new AutoTableRuleSegment("t_product", Arrays.asList("ds_0", "ds_1"), null, null);
        autoTableRuleSegment.setShardingColumn("product_id");
        autoTableRuleSegment.setShardingAlgorithmSegment(new AlgorithmSegment("complex", PropertiesBuilder.build(new Property("", ""))));
        Collection<AbstractTableRuleSegment> rules = Collections.singleton(autoTableRuleSegment);
        assertThrows(ServiceProviderNotFoundException.class, () -> ShardingTableRuleStatementChecker.checkCreation(database, rules, false, shardingRuleConfig));
    }
    
    @Test
    void assertCheckTableWithInvalidShardingStrategyType() {
        setUpDatabase();
        KeyGenerateStrategySegment keyGenerateStrategy = new KeyGenerateStrategySegment("product_id", new AlgorithmSegment("DISTSQL.FIXTURE", new Properties()));
        TableRuleSegment tableRuleSegment = new TableRuleSegment("t_product", Arrays.asList("ds_0", "ds_1"), keyGenerateStrategy, null);
        tableRuleSegment.setTableStrategySegment(new ShardingStrategySegment("invalid", "product_id", null));
        Collection<AbstractTableRuleSegment> rules = Collections.singleton(tableRuleSegment);
        assertThrows(UnsupportedSQLOperationException.class, () -> ShardingTableRuleStatementChecker.checkCreation(database, rules, false, shardingRuleConfig));
    }
    
    @Test
    void assertCheckTableWithUnmatchedShardingStrategyType1() {
        setUpDatabase();
        KeyGenerateStrategySegment keyGenerateStrategy = new KeyGenerateStrategySegment("product_id", new AlgorithmSegment("DISTSQL.FIXTURE", new Properties()));
        TableRuleSegment tableRuleSegment = new TableRuleSegment("t_product", Arrays.asList("ds_0", "ds_1"), keyGenerateStrategy, null);
        tableRuleSegment.setTableStrategySegment(new ShardingStrategySegment("complex", "product_id", null));
        Collection<AbstractTableRuleSegment> rules = Collections.singleton(tableRuleSegment);
        assertThrows(InvalidAlgorithmDefinitionException.class, () -> ShardingTableRuleStatementChecker.checkCreation(database, rules, false, shardingRuleConfig));
    }
    
    @Test
    void assertCheckTableWithUnmatchedShardingStrategyType2() {
        setUpDatabase();
        KeyGenerateStrategySegment keyGenerateStrategy = new KeyGenerateStrategySegment("product_id", new AlgorithmSegment("DISTSQL.FIXTURE", new Properties()));
        TableRuleSegment tableRuleSegment = new TableRuleSegment("t_product", Arrays.asList("ds_0", "ds_1"), keyGenerateStrategy, null);
        tableRuleSegment.setTableStrategySegment(new ShardingStrategySegment("standard", "product_id,user_id", null));
        Collection<AbstractTableRuleSegment> rules = Collections.singleton(tableRuleSegment);
        assertThrows(InvalidAlgorithmDefinitionException.class, () -> ShardingTableRuleStatementChecker.checkCreation(database, rules, false, shardingRuleConfig));
    }
    
    @Test
    void assertCheckTableWithUnmatchedShardingStrategyType3() {
        setUpDatabase();
        AlgorithmSegment databaseAlgorithmSegment = new AlgorithmSegment("CORE.AUTO.FIXTURE", PropertiesBuilder.build(new Property("sharding-count", "4")));
        KeyGenerateStrategySegment keyGenerateStrategy = new KeyGenerateStrategySegment("product_id", new AlgorithmSegment("DISTSQL.FIXTURE", new Properties()));
        TableRuleSegment tableRuleSegment = new TableRuleSegment("t_product", Arrays.asList("ds_0", "ds_1"), keyGenerateStrategy, null);
        tableRuleSegment.setTableStrategySegment(new ShardingStrategySegment("standard", "user_id", databaseAlgorithmSegment));
        Collection<AbstractTableRuleSegment> rules = Collections.singleton(tableRuleSegment);
        assertThrows(AlgorithmInitializationException.class, () -> ShardingTableRuleStatementChecker.checkCreation(database, rules, false, shardingRuleConfig));
    }
    
    @Test
    void assertCheckTableWithInvalidAlgorithmName() {
        setUpDatabase();
        KeyGenerateStrategySegment keyGenerateStrategy = new KeyGenerateStrategySegment("product_id", new AlgorithmSegment("DISTSQL.FIXTURE", new Properties()));
        TableRuleSegment tableRuleSegment = new TableRuleSegment("t_product", Arrays.asList("ds_0", "ds_1"), keyGenerateStrategy, null);
        tableRuleSegment.setTableStrategySegment(new ShardingStrategySegment("hint", "product_id", null));
        Collection<AbstractTableRuleSegment> rules = Collections.singleton(tableRuleSegment);
        assertThrows(InvalidAlgorithmDefinitionException.class, () -> ShardingTableRuleStatementChecker.checkCreation(database, rules, false, shardingRuleConfig));
    }
    
    @Test
    void assertCheckTableWithInvalidAlgorithmNameWhenCurrentRuleConfigIsNull() {
        setUpDatabase();
        KeyGenerateStrategySegment keyGenerateStrategy = new KeyGenerateStrategySegment("product_id", new AlgorithmSegment("DISTSQL.FIXTURE", new Properties()));
        TableRuleSegment tableRuleSegment = new TableRuleSegment("t_product", Arrays.asList("ds_0", "ds_1"), keyGenerateStrategy, null);
        tableRuleSegment.setTableStrategySegment(new ShardingStrategySegment("hint", "product_id", null));
        Collection<AbstractTableRuleSegment> rules = Collections.singleton(tableRuleSegment);
        assertThrows(InvalidAlgorithmDefinitionException.class, () -> ShardingTableRuleStatementChecker.checkCreation(database, rules, false, null));
    }
    
    @Test
    void assertCheckTableWithInvalidDataNodeFormat() {
        setUpDatabase();
        AlgorithmSegment databaseAlgorithmSegment = new AlgorithmSegment("inline", PropertiesBuilder.build(new Property("algorithm-expression", "ds_${product_id % 2}")));
        KeyGenerateStrategySegment keyGenerateStrategy = new KeyGenerateStrategySegment("product_id", new AlgorithmSegment("DISTSQL.FIXTURE", new Properties()));
        TableRuleSegment tableRuleSegment = new TableRuleSegment("t_product", Arrays.asList("ds_0", "ds_1"), keyGenerateStrategy, null);
        tableRuleSegment.setTableStrategySegment(new ShardingStrategySegment("standard", "product_id", databaseAlgorithmSegment));
        Collection<AbstractTableRuleSegment> rules = Collections.singleton(tableRuleSegment);
        assertThrows(InvalidDataNodeFormatException.class, () -> ShardingTableRuleStatementChecker.checkCreation(database, rules, false, null));
    }
    
    @Test
    void assertCheckNullAlgorithmNameAndNullAlgorithmSegment() {
        setUpDatabase();
        KeyGenerateStrategySegment keyGenerateStrategy = new KeyGenerateStrategySegment("product_id", new AlgorithmSegment("DISTSQL.FIXTURE", new Properties()));
        TableRuleSegment tableRuleSegment = new TableRuleSegment("t_product", Arrays.asList("ds_0", "ds_1"), keyGenerateStrategy, null);
        tableRuleSegment.setTableStrategySegment(new ShardingStrategySegment("standard", "product_id", null));
        Collection<AbstractTableRuleSegment> rules = Collections.singleton(tableRuleSegment);
        assertThrows(InvalidAlgorithmDefinitionException.class, () -> ShardingTableRuleStatementChecker.checkCreation(database, rules, false, shardingRuleConfig));
    }
    
    @Test
    void assertCheckAutoTableRuleWithStandardShardingAlgorithm() {
        setUpDatabase();
        AutoTableRuleSegment autoTableRuleSegment = new AutoTableRuleSegment("t_product", Arrays.asList("ds_0", "ds_1"), null, null);
        autoTableRuleSegment.setShardingAlgorithmSegment(new AlgorithmSegment("INLINE", PropertiesBuilder.build(new Property("algorithm-expression", "ds_${product_id % 2}"))));
        Collection<AbstractTableRuleSegment> rules = Collections.singleton(autoTableRuleSegment);
        assertThrows(AlgorithmInitializationException.class, () -> ShardingTableRuleStatementChecker.checkCreation(database, rules, false, shardingRuleConfig));
    }
    
    @Test
    void assertCheckAutoTableRuleWithAutoShardingAlgorithm() {
        setUpDatabase();
        AutoTableRuleSegment autoTableRuleSegment = new AutoTableRuleSegment("t_product", Arrays.asList("ds_0", "ds_1"), null, null);
        autoTableRuleSegment.setShardingAlgorithmSegment(new AlgorithmSegment("CORE.AUTO.FIXTURE", PropertiesBuilder.build(new Property("sharding-count", "4"))));
        Collection<AbstractTableRuleSegment> rules = Collections.singleton(autoTableRuleSegment);
        assertDoesNotThrow(() -> ShardingTableRuleStatementChecker.checkCreation(database, rules, false, shardingRuleConfig));
    }
    
    @Test
    void assertCheckStatementWithIfNotExists() {
        setUpDatabase();
        Collection<AbstractTableRuleSegment> rules = new LinkedList<>();
        rules.add(createCompleteAutoTableRule());
        rules.add(createCompleteTableRule());
        assertDoesNotThrow(() -> ShardingTableRuleStatementChecker.checkCreation(database, rules, true, shardingRuleConfig));
    }
    
    @Test
    void assertIsValidBindingTableGroupsWithAlphabeticalSuffix() {
        ShardingRuleConfiguration ruleConfig = new ShardingRuleConfiguration();
        ShardingTableRuleConfiguration orderConfig = new ShardingTableRuleConfiguration("t_order", "ds_0.t_order_${['a','b']}");
        orderConfig.setTableShardingStrategy(new StandardShardingStrategyConfiguration("order_id", "inline_table"));
        ruleConfig.getTables().add(orderConfig);
        ShardingTableRuleConfiguration itemConfig = new ShardingTableRuleConfiguration("t_order_item", "ds_0.t_order_item_${['a','b']}");
        itemConfig.setTableShardingStrategy(new StandardShardingStrategyConfiguration("order_id", "inline_table"));
        ruleConfig.getTables().add(itemConfig);
        ruleConfig.getShardingAlgorithms().put("inline_table", new AlgorithmConfiguration("INLINE", PropertiesBuilder.build(new Property("algorithm-expression", "${order_id % 2}"))));
        Collection<ShardingTableReferenceRuleConfiguration> groups = Collections.singleton(new ShardingTableReferenceRuleConfiguration("foo", "t_order,t_order_item"));
        assertFalse(ShardingTableRuleStatementChecker.isValidBindingTableGroups(groups, ruleConfig));
    }
    
    @Test
    void assertCheckAlterationWithAlphabeticalSuffixOnBindingTables() {
        setUpDatabase();
        ShardingRuleConfiguration ruleConfig = createBindingTableRuleConfiguration();
        Collection<AbstractTableRuleSegment> rules = Arrays.asList(createAlteredBindingTableRule("t_order", "ds_0.t_order_${['a','b']}"),
                createAlteredBindingTableRule("t_order_item", "ds_0.t_order_item_${['a','b']}"));
        assertThrows(InvalidRuleConfigurationException.class, () -> ShardingTableRuleStatementChecker.checkAlteration(database, rules, ruleConfig));
    }
    
    private static ShardingRuleConfiguration createBindingTableRuleConfiguration() {
        ShardingRuleConfiguration result = new ShardingRuleConfiguration();
        result.getTables().add(new ShardingTableRuleConfiguration("t_order", "ds_0.t_order_${0..1}"));
        result.getTables().add(new ShardingTableRuleConfiguration("t_order_item", "ds_0.t_order_item_${0..1}"));
        result.getBindingTableGroups().add(new ShardingTableReferenceRuleConfiguration("foo", "t_order,t_order_item"));
        result.getShardingAlgorithms().put("inline_table", new AlgorithmConfiguration("INLINE", PropertiesBuilder.build(new Property("algorithm-expression", "t_order_${order_id % 2}"))));
        return result;
    }
    
    private AbstractTableRuleSegment createAlteredBindingTableRule(final String logicTable, final String dataNodes) {
        TableRuleSegment result = new TableRuleSegment(logicTable, Collections.singleton(dataNodes), null, null);
        result.setTableStrategySegment(new ShardingStrategySegment("standard", "order_id", new AlgorithmSegment("INLINE",
                PropertiesBuilder.build(new Property("algorithm-expression", logicTable + "_${order_id % 2}")))));
        return result;
    }
    
    @Test
    void assertCheckAlterationWithNumericSuffixOnBindingTables() {
        setUpDatabase();
        ShardingRuleConfiguration ruleConfig = createBindingTableRuleConfiguration();
        Collection<AbstractTableRuleSegment> rules = Arrays.asList(createAlteredBindingTableRule("t_order", "ds_0.t_order_${0..1}"),
                createAlteredBindingTableRule("t_order_item", "ds_0.t_order_item_${0..1}"));
        assertDoesNotThrow(() -> ShardingTableRuleStatementChecker.checkAlteration(database, rules, ruleConfig));
    }
    
    @Test
    void assertCheckTableRuleWithNoneStrategyTypeThrows() {
        setUpDatabase();
        Collection<AbstractTableRuleSegment> rules = new LinkedList<>();
        rules.add(createWrongTableRuleWithNoneTypeStrategy());
        assertThrows(InvalidShardingStrategyConfigurationException.class, () -> ShardingTableRuleStatementChecker.checkCreation(database, rules, false, shardingRuleConfig));
    }
    
    @Test
    void assertCheckTableRuleWithAlphanumericSuffixAndInlineAlgorithm() {
        setUpDatabase();
        Properties props = PropertiesBuilder.build(new Property("algorithm-expression", "t_tenant_order_${tenant_id}"));
        TableRuleSegment tableRuleSegment = new TableRuleSegment("t_tenant_order", Collections.singleton("ds_0.t_tenant_order_${['mgm','wz3k9d']}"),
                new KeyGenerateStrategySegment("order_id", new AlgorithmSegment("DISTSQL.FIXTURE", new Properties())), null);
        tableRuleSegment.setDatabaseStrategySegment(new ShardingStrategySegment("none", null, null));
        tableRuleSegment.setTableStrategySegment(new ShardingStrategySegment("standard", "tenant_id", new AlgorithmSegment("INLINE", props)));
        Collection<AbstractTableRuleSegment> rules = Collections.singleton(tableRuleSegment);
        assertDoesNotThrow(() -> ShardingTableRuleStatementChecker.checkCreation(database, rules, false, shardingRuleConfig));
    }
    
    @Test
    void assertCheckTableRuleWithNoneStrategyTypeSuccess() {
        setUpDatabase();
        Collection<AbstractTableRuleSegment> rules = new LinkedList<>();
        rules.add(createCompleteTableRuleWithNoneTypeStrategy());
        assertDoesNotThrow(() -> ShardingTableRuleStatementChecker.checkCreation(database, rules, false, shardingRuleConfig));
    }
    
    @Test
    void assertCheckCreationWithSchemaQualifiedDataNodes() {
        setUpDatabase();
        TableRuleSegment tableRuleSegment = new TableRuleSegment("t_product_1", Collections.singleton("ds_${0..1}.foo_schema.t_order_0"), null, null);
        tableRuleSegment.setTableStrategySegment(new ShardingStrategySegment("none", null, null));
        assertDoesNotThrow(() -> ShardingTableRuleStatementChecker.checkCreation(database, Collections.singleton(tableRuleSegment), false, shardingRuleConfig));
    }
    
    @Test
    void assertCheckCreationWithSameSchemaDifferentCaseForSameDataSource() {
        setUpDatabase();
        TableRuleSegment tableRuleSegment = new TableRuleSegment("t_product_1", Arrays.asList("ds_0.foo_schema.t_order_0", "ds_0.FOO_SCHEMA.t_order_1"), null, null);
        tableRuleSegment.setTableStrategySegment(new ShardingStrategySegment("hint", null, new AlgorithmSegment("CORE.HINT.FIXTURE", new Properties())));
        assertDoesNotThrow(() -> ShardingTableRuleStatementChecker.checkCreation(database, Collections.singleton(tableRuleSegment), false, shardingRuleConfig));
    }
    
    @Test
    void assertCheckCreationWithMultipleSchemasForSameDataSource() {
        setUpDatabase();
        assertThrows(InvalidRuleConfigurationException.class,
                () -> ShardingTableRuleStatementChecker.checkCreation(database, Collections.singleton(createTableRuleWithMultipleSchemas()), true, shardingRuleConfig));
    }
    
    @Test
    void assertCheckAlterationWithMultipleSchemasForSameDataSource() {
        setUpDatabase();
        assertThrows(InvalidRuleConfigurationException.class,
                () -> ShardingTableRuleStatementChecker.checkAlteration(database, Collections.singleton(createTableRuleWithMultipleSchemas()), shardingRuleConfig));
    }
    
    private static ShardingRuleConfiguration createShardingRuleConfiguration() {
        ShardingRuleConfiguration result = new ShardingRuleConfiguration();
        ShardingTableRuleConfiguration tableRuleConfig = new ShardingTableRuleConfiguration("t_order", "ds_${0..1}.t_order${0..1}");
        tableRuleConfig.setTableShardingStrategy(new StandardShardingStrategyConfiguration("order_id", "t_order_algorithm"));
        result.getTables().add(tableRuleConfig);
        ShardingAutoTableRuleConfiguration autoTableRuleConfig = new ShardingAutoTableRuleConfiguration("t_order_item", "ds_0");
        autoTableRuleConfig.setShardingStrategy(new StandardShardingStrategyConfiguration("order_id", "t_order_algorithm"));
        result.getAutoTables().add(autoTableRuleConfig);
        result.getKeyGenerateStrategies().put("t_order_item_order_item_id", new ColumnKeyGenerateStrategiesRuleConfiguration("t_order_item_snowflake", "t_order_item", "order_item_id"));
        result.getShardingAlgorithms().put("t_order_algorithm", new AlgorithmConfiguration("hash_mod", PropertiesBuilder.build(new Property("sharding-count", "4"))));
        result.getKeyGenerators().put("t_order_item_snowflake", new AlgorithmConfiguration("snowflake", new Properties()));
        result.getKeyGenerators().put("existing_snowflake", new AlgorithmConfiguration("snowflake", new Properties()));
        result.getAuditors().put("sharding_key_required_auditor", new AlgorithmConfiguration("DML_SHARDING_CONDITIONS", new Properties()));
        return result;
    }
    
    private Map<String, DataSource> createDataSource() {
        Map<String, DataSource> result = new HashMap<>(2, 1F);
        result.put("ds_0", new MockedDataSource());
        result.put("ds_1", new MockedDataSource());
        return result;
    }
    
    private AutoTableRuleSegment createCompleteAutoTableRule() {
        AutoTableRuleSegment result = new AutoTableRuleSegment("t_product_0", Arrays.asList("ds_0", "ds_1"),
                new KeyGenerateStrategySegment("product_id", new AlgorithmSegment("DISTSQL.FIXTURE", new Properties())), null);
        result.setShardingColumn("product_id");
        result.setShardingAlgorithmSegment(new AlgorithmSegment("FOO.DISTSQL.FIXTURE", PropertiesBuilder.build(new Property("", ""))));
        return result;
    }
    
    private TableRuleSegment createCompleteTableRule() {
        Properties props = new Properties();
        KeyGenerateStrategySegment keyGenerator = new KeyGenerateStrategySegment("product_id", new AlgorithmSegment("DISTSQL.FIXTURE", props));
        TableRuleSegment result = new TableRuleSegment("t_product_1", Collections.singleton("ds_${0..1}.t_order${0..1}"), keyGenerator, null);
        result.setTableStrategySegment(new ShardingStrategySegment("hint", null, new AlgorithmSegment("CORE.HINT.FIXTURE", props)));
        result.setDatabaseStrategySegment(new ShardingStrategySegment("hint", null, new AlgorithmSegment("CORE.HINT.FIXTURE", props)));
        return result;
    }
    
    private TableRuleSegment createWrongTableRuleWithNoneTypeStrategy() {
        Properties props = new Properties();
        KeyGenerateStrategySegment keyGenerator = new KeyGenerateStrategySegment("product_id", new AlgorithmSegment("DISTSQL.FIXTURE", props));
        TableRuleSegment result = new TableRuleSegment("t_product_1", Collections.singleton("ds_${0..1}.t_order${0..1}"), keyGenerator, null);
        result.setDatabaseStrategySegment(new ShardingStrategySegment("none", null, null));
        result.setTableStrategySegment(new ShardingStrategySegment("none", null, null));
        return result;
    }
    
    private TableRuleSegment createCompleteTableRuleWithNoneTypeStrategy() {
        Properties props = PropertiesBuilder.build(new Property("algorithm-expression", "t_order_${order_id % 2}"));
        KeyGenerateStrategySegment keyGenerator = new KeyGenerateStrategySegment("product_id", new AlgorithmSegment("DISTSQL.FIXTURE", props));
        TableRuleSegment result = new TableRuleSegment("t_product_1", Collections.singleton("ds_0.t_order${0..1}"), keyGenerator, null);
        result.setDatabaseStrategySegment(new ShardingStrategySegment("none", null, null));
        result.setTableStrategySegment(new ShardingStrategySegment("standard", "order_id", new AlgorithmSegment("inline", props)));
        return result;
    }
    
    private TableRuleSegment createTableRuleWithMultipleSchemas() {
        Properties props = new Properties();
        TableRuleSegment result = new TableRuleSegment("t_order", Arrays.asList("ds_0.foo_schema.t_order_0", "ds_0.bar_schema.t_order_1"), null, null);
        result.setDatabaseStrategySegment(new ShardingStrategySegment("hint", null, new AlgorithmSegment("CORE.HINT.FIXTURE", props)));
        result.setTableStrategySegment(new ShardingStrategySegment("hint", null, new AlgorithmSegment("CORE.HINT.FIXTURE", props)));
        return result;
    }
}
