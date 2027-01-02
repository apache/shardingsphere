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

package org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context.type;

import com.cedarsoftware.util.CaseInsensitiveMap.CaseInsensitiveString;
import com.google.common.collect.LinkedHashMultimap;
import com.google.common.collect.Multimap;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierCasePolicy;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierScope;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context.TableSegmentBinderContext;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ColumnProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.OwnerSegment;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;

/**
 * Using alias table segment binder context filter.
 */
@HighFrequencyInvocation
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class UsingAliasTableSegmentBinderContextFilter {
    
    /**
     * Filter table segment binder contexts referenced by owner in current scope.
     *
     * @param tableBinderContexts table segment binder contexts with the same case-insensitive name as owner
     * @param owner owner identifier
     * @return contexts referenced by owner, empty if only using aliases of other names exist
     */
    public static Collection<TableSegmentBinderContext> filter(final Collection<TableSegmentBinderContext> tableBinderContexts, final IdentifierValue owner) {
        Optional<UsingAliasTableSegmentBinderContext> usingAliasContext = findUsingAliasContext(tableBinderContexts);
        return usingAliasContext.isPresent() ? filterByPolicy(tableBinderContexts, owner, usingAliasContext.get().getIdentifierCasePolicySet().getPolicy(IdentifierScope.TABLE)) : tableBinderContexts;
    }
    
    /**
     * Filter table segment binder contexts referenced by owner in enclosing scopes.
     *
     * @param outerTableBinderContexts table segment binder contexts with the same case-insensitive name as owner, ordered from the farthest scope to the nearest scope
     * @param owner owner identifier
     * @return contexts referenced by owner, only the nearest one is kept if using aliases exist
     */
    public static Collection<TableSegmentBinderContext> filterOuter(final Collection<TableSegmentBinderContext> outerTableBinderContexts, final IdentifierValue owner) {
        Optional<UsingAliasTableSegmentBinderContext> usingAliasContext = findUsingAliasContext(outerTableBinderContexts);
        if (!usingAliasContext.isPresent()) {
            return outerTableBinderContexts;
        }
        List<TableSegmentBinderContext> result = filterByPolicy(outerTableBinderContexts, owner, usingAliasContext.get().getIdentifierCasePolicySet().getPolicy(IdentifierScope.TABLE));
        return result.size() > 1 ? Collections.singletonList(result.get(result.size() - 1)) : result;
    }
    
    private static Optional<UsingAliasTableSegmentBinderContext> findUsingAliasContext(final Collection<TableSegmentBinderContext> tableBinderContexts) {
        for (TableSegmentBinderContext each : tableBinderContexts) {
            if (each instanceof UsingAliasTableSegmentBinderContext) {
                return Optional.of((UsingAliasTableSegmentBinderContext) each);
            }
        }
        return Optional.empty();
    }
    
    private static List<TableSegmentBinderContext> filterByPolicy(final Collection<TableSegmentBinderContext> tableBinderContexts, final IdentifierValue owner,
                                                                  final IdentifierCasePolicy tablePolicy) {
        List<TableSegmentBinderContext> result = new ArrayList<>(tableBinderContexts.size());
        List<TableSegmentBinderContext> tableContexts = new ArrayList<>(tableBinderContexts.size());
        for (TableSegmentBinderContext each : tableBinderContexts) {
            if (isReferencedBy(each, owner, tablePolicy)) {
                result.add(each);
            }
            if (!(each instanceof UsingAliasTableSegmentBinderContext)) {
                tableContexts.add(each);
            }
        }
        return result.isEmpty() ? tableContexts : result;
    }
    
    private static boolean isReferencedBy(final TableSegmentBinderContext tableBinderContext, final IdentifierValue owner, final IdentifierCasePolicy tablePolicy) {
        Optional<IdentifierValue> declaredName = tableBinderContext instanceof UsingAliasTableSegmentBinderContext
                ? Optional.of(((UsingAliasTableSegmentBinderContext) tableBinderContext).getUsingAlias().getIdentifier())
                : findDeclaredTableName(tableBinderContext);
        return !declaredName.isPresent() || tablePolicy.matches(
                tablePolicy.normalizeForDefinition(declaredName.get().getValue(), declaredName.get().getQuoteCharacter()), owner.getValue(), owner.getQuoteCharacter());
    }
    
    private static Optional<IdentifierValue> findDeclaredTableName(final TableSegmentBinderContext tableBinderContext) {
        Iterator<ProjectionSegment> projections = tableBinderContext.getProjectionSegments().iterator();
        ProjectionSegment projection = projections.hasNext() ? projections.next() : null;
        return projection instanceof ColumnProjectionSegment ? ((ColumnProjectionSegment) projection).getColumn().getOwner().map(OwnerSegment::getIdentifier) : Optional.empty();
    }
    
    /**
     * Select table segment binder contexts referenced by owner, the nearest scope declaring owner is used.
     *
     * @param tableBinderContexts table segment binder contexts of current scope
     * @param outerTableBinderContexts table segment binder contexts of enclosing scopes
     * @param owner owner identifier
     * @return table segment binder contexts which contain at least all contexts referenced by owner under owner name
     */
    public static Multimap<CaseInsensitiveString, TableSegmentBinderContext> select(final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts,
                                                                                    final Multimap<CaseInsensitiveString, TableSegmentBinderContext> outerTableBinderContexts,
                                                                                    final IdentifierValue owner) {
        CaseInsensitiveString ownerName = CaseInsensitiveString.of(owner.getValue());
        Collection<TableSegmentBinderContext> ownerContexts = tableBinderContexts.get(ownerName);
        Collection<TableSegmentBinderContext> filteredContexts = filter(ownerContexts, owner);
        if (!filteredContexts.isEmpty()) {
            return createOwnerContexts(tableBinderContexts, ownerName, ownerContexts, filteredContexts);
        }
        Collection<TableSegmentBinderContext> outerOwnerContexts = outerTableBinderContexts.get(ownerName);
        return createOwnerContexts(outerTableBinderContexts, ownerName, outerOwnerContexts, filterOuter(outerOwnerContexts, owner));
    }
    
    private static Multimap<CaseInsensitiveString, TableSegmentBinderContext> createOwnerContexts(final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts,
                                                                                                  final CaseInsensitiveString ownerName,
                                                                                                  final Collection<TableSegmentBinderContext> ownerContexts,
                                                                                                  final Collection<TableSegmentBinderContext> filteredContexts) {
        if (ownerContexts == filteredContexts) {
            return tableBinderContexts;
        }
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> result = LinkedHashMultimap.create(1, filteredContexts.size());
        result.putAll(ownerName, filteredContexts);
        return result;
    }
}
