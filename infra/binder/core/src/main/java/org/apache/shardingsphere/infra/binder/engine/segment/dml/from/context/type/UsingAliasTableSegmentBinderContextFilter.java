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
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context.TableSegmentBinderContext;
import org.apache.shardingsphere.infra.metadata.identifier.IdentifierCasePolicyResolver;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;

import java.util.Collection;
import java.util.LinkedList;

/**
 * Using alias table segment binder context filter.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class UsingAliasTableSegmentBinderContextFilter {
    
    /**
     * Filter table segment binder contexts referenced by owner.
     *
     * @param tableBinderContexts table segment binder contexts with the same case-insensitive name as owner
     * @param owner owner identifier
     * @param databaseType database type
     * @return using alias contexts referenced by owner, or the other contexts if owner references no using alias
     */
    public static Collection<TableSegmentBinderContext> filter(final Collection<TableSegmentBinderContext> tableBinderContexts, final IdentifierValue owner, final DatabaseType databaseType) {
        if (!containsUsingAlias(tableBinderContexts)) {
            return tableBinderContexts;
        }
        IdentifierCasePolicy identifierCasePolicy = IdentifierCasePolicyResolver.resolveProtocol(databaseType).getPolicy(IdentifierScope.TABLE);
        Collection<TableSegmentBinderContext> usingAliasContexts = new LinkedList<>();
        Collection<TableSegmentBinderContext> otherContexts = new LinkedList<>();
        for (TableSegmentBinderContext each : tableBinderContexts) {
            if (!(each instanceof UsingAliasTableSegmentBinderContext)) {
                otherContexts.add(each);
            } else if (((UsingAliasTableSegmentBinderContext) each).isReferencedBy(owner, identifierCasePolicy)) {
                usingAliasContexts.add(each);
            }
        }
        return usingAliasContexts.isEmpty() ? otherContexts : usingAliasContexts;
    }
    
    /**
     * Filter table segment binder contexts of owner.
     *
     * @param tableBinderContexts table segment binder contexts
     * @param owner owner identifier
     * @param databaseType database type
     * @return table segment binder contexts whose owner group keeps only the contexts referenced by owner
     */
    public static Multimap<CaseInsensitiveString, TableSegmentBinderContext> filter(final Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts,
                                                                                    final IdentifierValue owner, final DatabaseType databaseType) {
        CaseInsensitiveString ownerName = CaseInsensitiveString.of(owner.getValue());
        Collection<TableSegmentBinderContext> ownerContexts = tableBinderContexts.get(ownerName);
        if (!containsUsingAlias(ownerContexts)) {
            return tableBinderContexts;
        }
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> result = LinkedHashMultimap.create(tableBinderContexts);
        result.replaceValues(ownerName, filter(ownerContexts, owner, databaseType));
        return result;
    }
    
    private static boolean containsUsingAlias(final Collection<TableSegmentBinderContext> tableBinderContexts) {
        for (TableSegmentBinderContext each : tableBinderContexts) {
            if (each instanceof UsingAliasTableSegmentBinderContext) {
                return true;
            }
        }
        return false;
    }
}
