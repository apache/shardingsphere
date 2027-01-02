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

package org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context;

import com.cedarsoftware.util.CaseInsensitiveMap.CaseInsensitiveString;
import com.google.common.collect.ForwardingMultimap;
import com.google.common.collect.LinkedHashMultimap;
import com.google.common.collect.Multimap;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierCasePolicy;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierScope;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.connector.core.type.DatabaseTypeRegistry;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.binder.engine.statement.SQLStatementBinderContext;
import org.apache.shardingsphere.infra.metadata.identifier.IdentifierCasePolicyResolver;
import org.apache.shardingsphere.sql.parser.statement.core.enums.TableSourceType;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ColumnProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.OwnerSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.bound.ColumnSegmentBoundInfo;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedList;

/**
 * Scoped table segment binder contexts.
 */
@HighFrequencyInvocation
@RequiredArgsConstructor
public final class ScopedTableSegmentBinderContexts extends ForwardingMultimap<CaseInsensitiveString, TableSegmentBinderContext> {
    
    @Getter
    private final Multimap<CaseInsensitiveString, TableSegmentBinderContext> outerTableBinderContexts;
    
    private final Multimap<CaseInsensitiveString, TableSegmentBinderContext> currentTableBinderContexts;
    
    private final SQLStatementBinderContext binderContext;
    
    private Multimap<CaseInsensitiveString, TableSegmentBinderContext> flattenedTableBinderContexts;
    
    /**
     * Create table segment binder contexts of a nested query scope.
     *
     * @param outerTableBinderContexts outer table binder contexts
     * @param currentTableBinderContexts current table binder contexts
     * @param binderContext SQL statement binder context which declares current table binder contexts
     * @return outer table binder contexts when current scope declares no table, otherwise scoped table binder contexts
     */
    public static Multimap<CaseInsensitiveString, TableSegmentBinderContext> create(final Multimap<CaseInsensitiveString, TableSegmentBinderContext> outerTableBinderContexts,
                                                                                    final Multimap<CaseInsensitiveString, TableSegmentBinderContext> currentTableBinderContexts,
                                                                                    final SQLStatementBinderContext binderContext) {
        return currentTableBinderContexts.isEmpty() ? outerTableBinderContexts : new ScopedTableSegmentBinderContexts(outerTableBinderContexts, currentTableBinderContexts, binderContext);
    }
    
    @Override
    protected Multimap<CaseInsensitiveString, TableSegmentBinderContext> delegate() {
        if (null == flattenedTableBinderContexts) {
            flattenedTableBinderContexts = LinkedHashMultimap.create();
            flattenTo(flattenedTableBinderContexts);
        }
        return flattenedTableBinderContexts;
    }
    
    private void flattenTo(final Multimap<CaseInsensitiveString, TableSegmentBinderContext> target) {
        if (outerTableBinderContexts instanceof ScopedTableSegmentBinderContexts) {
            ((ScopedTableSegmentBinderContexts) outerTableBinderContexts).flattenTo(target);
        } else {
            target.putAll(outerTableBinderContexts);
        }
        target.putAll(currentTableBinderContexts);
    }
    
    @Override
    public boolean containsKey(final Object key) {
        return currentTableBinderContexts.containsKey(key) || outerTableBinderContexts.containsKey(key);
    }
    
    /**
     * Get nearest scope table segment binder contexts.
     *
     * @param owner owner
     * @param databaseType database type
     * @return table segment binder contexts
     */
    public Collection<TableSegmentBinderContext> getNearestScopeTableBinderContexts(final OwnerSegment owner, final DatabaseType databaseType) {
        CaseInsensitiveString tableName = CaseInsensitiveString.of(owner.getIdentifier().getValue());
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> scopeTableBinderContexts = currentTableBinderContexts;
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> outerScopeTableBinderContexts = outerTableBinderContexts;
        while (null != scopeTableBinderContexts) {
            Collection<TableSegmentBinderContext> result = getDeclaredTableBinderContexts(scopeTableBinderContexts.get(tableName), owner, databaseType);
            if (!result.isEmpty()) {
                return result;
            }
            if (outerScopeTableBinderContexts instanceof ScopedTableSegmentBinderContexts) {
                scopeTableBinderContexts = ((ScopedTableSegmentBinderContexts) outerScopeTableBinderContexts).currentTableBinderContexts;
                outerScopeTableBinderContexts = ((ScopedTableSegmentBinderContexts) outerScopeTableBinderContexts).outerTableBinderContexts;
            } else {
                scopeTableBinderContexts = outerScopeTableBinderContexts;
                outerScopeTableBinderContexts = null;
            }
        }
        return Collections.emptyList();
    }
    
    /**
     * Get table segment binder contexts whose declaration is referenced by owner.
     *
     * @param ownerTableBinderContexts table segment binder contexts with the same case-insensitive name as owner
     * @param owner owner
     * @param databaseType database type
     * @return table segment binder contexts
     */
    public static Collection<TableSegmentBinderContext> getDeclaredTableBinderContexts(final Collection<TableSegmentBinderContext> ownerTableBinderContexts, final OwnerSegment owner,
                                                                                       final DatabaseType databaseType) {
        for (TableSegmentBinderContext each : ownerTableBinderContexts) {
            if (!isDeclaredBy(each, owner, databaseType)) {
                return filterTableBinderContexts(ownerTableBinderContexts, owner, databaseType);
            }
        }
        return ownerTableBinderContexts;
    }
    
    private static Collection<TableSegmentBinderContext> filterTableBinderContexts(final Collection<TableSegmentBinderContext> ownerTableBinderContexts, final OwnerSegment owner,
                                                                                   final DatabaseType databaseType) {
        Collection<TableSegmentBinderContext> result = new LinkedList<>();
        for (TableSegmentBinderContext each : ownerTableBinderContexts) {
            if (isDeclaredBy(each, owner, databaseType)) {
                result.add(each);
            }
        }
        return result;
    }
    
    private static boolean isDeclaredBy(final TableSegmentBinderContext tableBinderContext, final OwnerSegment owner, final DatabaseType databaseType) {
        return isAliasedBy(tableBinderContext, owner.getIdentifier(), databaseType) && (!owner.getOwner().isPresent() || isQualifiedBy(tableBinderContext, owner, databaseType));
    }
    
    private static boolean isAliasedBy(final TableSegmentBinderContext tableBinderContext, final IdentifierValue alias, final DatabaseType databaseType) {
        return tableBinderContext.getAliasOrTableName().map(optional -> isSameIdentifier(optional, alias, databaseType)).orElse(true);
    }
    
    /**
     * Judge whether declared table name is referenced by alias.
     *
     * @param declared declared table name
     * @param alias referenced table name
     * @param databaseType database type
     * @return whether same identifier
     */
    public static boolean isSameIdentifier(final IdentifierValue declared, final IdentifierValue alias, final DatabaseType databaseType) {
        if (declared.getValue().equals(alias.getValue()) && declared.getQuoteCharacter() == alias.getQuoteCharacter()) {
            return true;
        }
        IdentifierCasePolicy identifierCasePolicy = IdentifierCasePolicyResolver.resolveProtocol(databaseType).getPolicy(IdentifierScope.TABLE);
        return identifierCasePolicy.matches(identifierCasePolicy.normalizeForDefinition(declared.getValue(), declared.getQuoteCharacter()), alias.getValue(), alias.getQuoteCharacter());
    }
    
    private static boolean isQualifiedBy(final TableSegmentBinderContext tableBinderContext, final OwnerSegment owner, final DatabaseType databaseType) {
        if (TableSourceType.PHYSICAL_TABLE != tableBinderContext.getTableSourceType()) {
            return false;
        }
        boolean schemaQualified = new DatabaseTypeRegistry(databaseType).getDialectDatabaseMetaData().getSchemaOption().getDefaultSchema().isPresent();
        if (schemaQualified && !tableBinderContext.getOriginalTableName().map(optional -> isSameIdentifier(optional, owner.getIdentifier(), databaseType)).orElse(false)) {
            return false;
        }
        IdentifierValue qualifier = owner.getOwner().get().getIdentifier();
        IdentifierCasePolicy identifierCasePolicy = IdentifierCasePolicyResolver.resolveProtocol(databaseType).getPolicy(schemaQualified ? IdentifierScope.SCHEMA : IdentifierScope.DATABASE);
        for (ProjectionSegment each : tableBinderContext.getProjectionSegments()) {
            if (each instanceof ColumnProjectionSegment) {
                ColumnSegmentBoundInfo columnBoundInfo = ((ColumnProjectionSegment) each).getColumn().getColumnBoundInfo();
                IdentifierValue declared = schemaQualified ? columnBoundInfo.getOriginalSchema() : columnBoundInfo.getOriginalDatabase();
                String declaredName = identifierCasePolicy.normalizeForDefinition(declared.getValue(), declared.getQuoteCharacter());
                return identifierCasePolicy.matches(declaredName, qualifier.getValue(), qualifier.getQuoteCharacter());
            }
        }
        return false;
    }
    
    /**
     * Judge whether column is merged by a join of current scope.
     *
     * @param columnName column name
     * @return whether column is merged
     */
    public boolean isJoinUsingColumn(final String columnName) {
        return binderContext.getUsingColumnNames().contains(columnName);
    }
    
    /**
     * Find projection segments exposed by the joins of current scope.
     *
     * @param columnName column name
     * @return projection segments
     */
    public Collection<ProjectionSegment> findJoinProjectionSegments(final String columnName) {
        return binderContext.findVisibleJoinProjectionSegments(columnName);
    }
    
    /**
     * Get current scope table segment binder contexts.
     *
     * @return table segment binder contexts
     */
    public Collection<TableSegmentBinderContext> getCurrentScopeTableBinderContexts() {
        return currentTableBinderContexts.values();
    }
}
