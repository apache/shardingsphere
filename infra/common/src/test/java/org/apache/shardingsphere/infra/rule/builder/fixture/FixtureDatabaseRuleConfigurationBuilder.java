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

package org.apache.shardingsphere.infra.rule.builder.fixture;

import org.apache.shardingsphere.infra.rule.builder.database.DefaultDatabaseRuleConfigurationBuilder;

/**
 * Database rule configuration builder fixture.
 */
public final class FixtureDatabaseRuleConfigurationBuilder implements DefaultDatabaseRuleConfigurationBuilder<FixtureDatabaseRuleConfiguration, FixtureDatabaseRuleBuilder> {
    
    @Override
    public FixtureDatabaseRuleConfiguration build() {
        return new FixtureDatabaseRuleConfiguration();
    }
    
    @Override
    public int getOrder() {
        return 0;
    }
    
    @Override
    public Class<FixtureDatabaseRuleBuilder> getTypeClass() {
        return FixtureDatabaseRuleBuilder.class;
    }
}
