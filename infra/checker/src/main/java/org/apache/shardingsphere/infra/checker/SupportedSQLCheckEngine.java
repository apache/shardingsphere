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

package org.apache.shardingsphere.infra.checker;

import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.rule.ShardingSphereRule;
import org.apache.shardingsphere.infra.spi.type.ordered.OrderedSPILoader;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.Map.Entry;

/**
 * Supported SQL check engine.
 */
@HighFrequencyInvocation
public final class SupportedSQLCheckEngine {
    
    /**
     * Check SQL.
     *
     * @param rules rules
     * @param sqlStatementContext to be checked SQL statement context
     * @param database database
     */
    @SuppressWarnings("rawtypes")
    public void checkSQL(final Collection<ShardingSphereRule> rules, final SQLStatementContext sqlStatementContext, final ShardingSphereDatabase database) {
        ShardingSphereSchema currentSchema = getCurrentSchema(sqlStatementContext, database);
        for (Entry<ShardingSphereRule, SupportedSQLCheckersBuilder> entry : OrderedSPILoader.getServices(SupportedSQLCheckersBuilder.class, rules).entrySet()) {
            checkRule(entry.getKey(), entry.getValue(), sqlStatementContext, database, currentSchema);
        }
    }
    
    private ShardingSphereSchema getCurrentSchema(final SQLStatementContext sqlStatementContext, final ShardingSphereDatabase database) {
        ShardingSphereSchema defaultSchema = database.findDefaultSchema().orElse(null);
        return sqlStatementContext.getTablesContext().getIdentifierSchemaName().map(database::getSchema).orElse(defaultSchema);
    }
    
    @SuppressWarnings({"rawtypes", "unchecked"})
    private void checkRule(final ShardingSphereRule rule, final SupportedSQLCheckersBuilder checkersBuilder, final SQLStatementContext sqlStatementContext, final ShardingSphereDatabase database,
                           @Nullable final ShardingSphereSchema currentSchema) {
        Collection<SupportedSQLChecker> checkers = checkersBuilder.getSupportedSQLCheckers();
        for (SupportedSQLChecker each : checkers) {
            if (each.isCheck(sqlStatementContext)) {
                each.check(rule, database, currentSchema, sqlStatementContext);
            }
        }
    }
}
