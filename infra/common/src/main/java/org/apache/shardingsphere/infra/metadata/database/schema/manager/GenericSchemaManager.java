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

package org.apache.shardingsphere.infra.metadata.database.schema.manager;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;

import java.util.Collection;
import java.util.LinkedList;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Generic schema manager.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class GenericSchemaManager {
    
    /**
     * Get to be altered schemas with tables added.
     *
     * @param reloadDatabase reload database
     * @param currentDatabase current database
     * @return to be altered schemas with tables added
     */
    public static Collection<ShardingSphereSchema> getToBeAlteredSchemasWithTablesAdded(final ShardingSphereDatabase reloadDatabase, final ShardingSphereDatabase currentDatabase) {
        Map<String, ShardingSphereSchema> currentSchemas = createNameMap(currentDatabase.getAllSchemas(), ShardingSphereSchema::getName);
        Collection<ShardingSphereSchema> reloadSchemas = reloadDatabase.getAllSchemas();
        Collection<ShardingSphereSchema> result = new LinkedList<>();
        reloadSchemas.stream().filter(each -> !currentSchemas.containsKey(each.getName())).forEach(result::add);
        reloadSchemas.stream().filter(each -> currentSchemas.containsKey(each.getName())).forEach(each -> result.add(getToBeAlteredSchemaWithTablesAdded(each, currentSchemas.get(each.getName()))));
        return result;
    }
    
    private static <T> Map<String, T> createNameMap(final Collection<T> values, final Function<T, String> nameGetter) {
        return values.stream().collect(Collectors.toMap(nameGetter, Function.identity()));
    }
    
    private static ShardingSphereSchema getToBeAlteredSchemaWithTablesAdded(final ShardingSphereSchema reloadSchema, final ShardingSphereSchema currentSchema) {
        return new ShardingSphereSchema(currentSchema.getName(), reloadSchema.getProtocolType(), getToBeAddedTables(reloadSchema, currentSchema), new LinkedList<>());
    }
    
    /**
     * Get to be added tables.
     *
     * @param reloadSchema reload schema
     * @param currentSchema current schema
     * @return to be added tables
     */
    public static Collection<ShardingSphereTable> getToBeAddedTables(final ShardingSphereSchema reloadSchema, final ShardingSphereSchema currentSchema) {
        Map<String, ShardingSphereTable> currentTables = createNameMap(currentSchema.getAllTables(), ShardingSphereTable::getName);
        return reloadSchema.getAllTables().stream().filter(each -> isNotExistingOrChanged(each, currentTables)).collect(Collectors.toList());
    }
    
    private static boolean isNotExistingOrChanged(final ShardingSphereTable reloadTable, final Map<String, ShardingSphereTable> currentTables) {
        ShardingSphereTable currentTable = currentTables.get(reloadTable.getName());
        return null == currentTable || !reloadTable.toString().equals(currentTable.toString());
    }
    
    /**
     * Get to be altered schemas with tables dropped.
     *
     * @param reloadDatabase reload database
     * @param currentDatabase current database
     * @return to be altered schemas with tables dropped
     */
    public static Collection<ShardingSphereSchema> getToBeAlteredSchemasWithTablesDropped(final ShardingSphereDatabase reloadDatabase, final ShardingSphereDatabase currentDatabase) {
        Map<String, ShardingSphereSchema> reloadSchemas = createNameMap(reloadDatabase.getAllSchemas(), ShardingSphereSchema::getName);
        return currentDatabase.getAllSchemas().stream().filter(each -> reloadSchemas.containsKey(each.getName()))
                .map(each -> getToBeAlteredSchemaWithTablesDropped(reloadSchemas.get(each.getName()), each)).collect(Collectors.toList());
    }
    
    private static ShardingSphereSchema getToBeAlteredSchemaWithTablesDropped(final ShardingSphereSchema reloadSchema, final ShardingSphereSchema currentSchema) {
        return new ShardingSphereSchema(currentSchema.getName(), reloadSchema.getProtocolType(), getToBeDroppedTables(reloadSchema, currentSchema), new LinkedList<>());
    }
    
    /**
     * Get to be drop tables.
     *
     * @param reloadSchema reload schema
     * @param currentSchema current schema
     * @return to be dropped table
     */
    public static Collection<ShardingSphereTable> getToBeDroppedTables(final ShardingSphereSchema reloadSchema, final ShardingSphereSchema currentSchema) {
        Map<String, ShardingSphereTable> reloadTables = createNameMap(reloadSchema.getAllTables(), ShardingSphereTable::getName);
        return currentSchema.getAllTables().stream().filter(each -> !reloadTables.containsKey(each.getName())).collect(Collectors.toList());
    }
    
    /**
     * Get to be dropped schema names.
     *
     * @param reloadDatabase reload database
     * @param currentDatabase current database
     * @return to be dropped schema names
     */
    public static Collection<String> getToBeDroppedSchemaNames(final ShardingSphereDatabase reloadDatabase, final ShardingSphereDatabase currentDatabase) {
        Map<String, ShardingSphereSchema> reloadSchemas = createNameMap(reloadDatabase.getAllSchemas(), ShardingSphereSchema::getName);
        return currentDatabase.getAllSchemas().stream().map(ShardingSphereSchema::getName).filter(each -> !reloadSchemas.containsKey(each)).collect(Collectors.toSet());
    }
}
