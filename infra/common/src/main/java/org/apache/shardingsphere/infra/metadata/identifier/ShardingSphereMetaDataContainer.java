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

package org.apache.shardingsphere.infra.metadata.identifier;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.shardingsphere.database.connector.core.metadata.database.enums.QuoteCharacter;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierCasePolicy;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierScope;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.LookupMode;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.exception.kernel.metadata.AmbiguousIdentifierException;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;

/**
 * Metadata container with case-aware name lookup.
 *
 * @param <T> metadata object type
 */
@RequiredArgsConstructor
@Slf4j
public final class ShardingSphereMetaDataContainer<T> {
    
    private final DatabaseIdentifierContext identifierContext;
    
    private final IdentifierScope identifierScope;
    
    private volatile Snapshot<T> snapshot = Snapshot.empty();
    
    /**
     * Rebuild metadata by actual name.
     *
     * @param values actual name and metadata object map
     */
    public synchronized void rebuild(final Map<String, T> values) {
        Map<String, T> objectsByActualName = new LinkedHashMap<>(values.size(), 1F);
        Map<String, Collection<String>> nameGroups = new LinkedHashMap<>(values.size(), 1F);
        IdentifierCasePolicy policy = identifierContext.getMetaDataPolicy(identifierScope);
        for (Entry<String, T> entry : values.entrySet()) {
            objectsByActualName.put(entry.getKey(), entry.getValue());
            addToNameGroup(nameGroups, policy, entry.getKey());
        }
        snapshot = createSnapshot(objectsByActualName, nameGroups, policy);
    }
    
    private void addToNameGroup(final Map<String, Collection<String>> nameGroups, final IdentifierCasePolicy policy, final String name) {
        String normalizedName = policy.normalizeForLookup(name);
        nameGroups.computeIfAbsent(normalizedName, key -> new LinkedList<>()).add(name);
    }
    
    private Snapshot<T> createSnapshot(final Map<String, T> objectsByActualName, final Map<String, Collection<String>> nameGroups, final IdentifierCasePolicy policy) {
        Map<String, NameCandidates<T>> candidatesByNormalizedName = new LinkedHashMap<>(nameGroups.size(), 1F);
        for (Entry<String, Collection<String>> entry : nameGroups.entrySet()) {
            Collection<String> identifiers = Collections.unmodifiableCollection(new LinkedList<>(entry.getValue()));
            candidatesByNormalizedName.put(entry.getKey(), createNameCandidates(objectsByActualName, identifiers, policy));
        }
        return new Snapshot<>(Collections.unmodifiableMap(new LinkedHashMap<>(objectsByActualName)), Collections.unmodifiableMap(candidatesByNormalizedName));
    }
    
    private NameCandidates<T> createNameCandidates(final Map<String, T> objectsByActualName, final Collection<String> identifiers, final IdentifierCasePolicy policy) {
        String singleIdentifier = null;
        T singleValue = null;
        if (1 == identifiers.size()) {
            singleIdentifier = identifiers.iterator().next();
            singleValue = objectsByActualName.get(singleIdentifier);
        }
        String singleUnquotedIdentifier = null;
        T singleUnquotedValue = null;
        Collection<String> unquotedIdentifiers = null;
        for (String each : identifiers) {
            if (!policy.matches(each, each, QuoteCharacter.NONE)) {
                continue;
            }
            if (null == singleUnquotedIdentifier) {
                singleUnquotedIdentifier = each;
                singleUnquotedValue = objectsByActualName.get(each);
                continue;
            }
            if (null == unquotedIdentifiers) {
                unquotedIdentifiers = new LinkedList<>();
                unquotedIdentifiers.add(singleUnquotedIdentifier);
            }
            unquotedIdentifiers.add(each);
        }
        return new NameCandidates<>(singleIdentifier, singleValue, identifiers, singleUnquotedIdentifier, singleUnquotedValue,
                null == unquotedIdentifiers ? null : Collections.unmodifiableCollection(unquotedIdentifiers));
    }
    
    /**
     * Get all metadata objects.
     *
     * @return all metadata objects
     */
    public Collection<T> getAll() {
        return snapshot.getObjectsByActualName().values();
    }
    
    /**
     * Get all actual names.
     *
     * @return all actual names
     */
    public Collection<String> getAllNames() {
        return snapshot.getObjectsByActualName().keySet();
    }
    
    /**
     * Put metadata object by actual name.
     *
     * @param name actual name
     * @param value metadata object
     */
    public synchronized void put(final String name, final T value) {
        Snapshot<T> currentSnapshot = snapshot;
        Map<String, T> objectsByActualName = new LinkedHashMap<>(currentSnapshot.getObjectsByActualName());
        Map<String, Collection<String>> nameGroups = copyNameGroups(currentSnapshot.getCandidatesByNormalizedName());
        IdentifierCasePolicy policy = identifierContext.getMetaDataPolicy(identifierScope);
        if (objectsByActualName.containsKey(name)) {
            removeFromNameGroup(nameGroups, policy, name);
        }
        objectsByActualName.put(name, value);
        addToNameGroup(nameGroups, policy, name);
        snapshot = createSnapshot(objectsByActualName, nameGroups, policy);
    }
    
    private Map<String, Collection<String>> copyNameGroups(final Map<String, NameCandidates<T>> candidatesByNormalizedName) {
        Map<String, Collection<String>> result = new LinkedHashMap<>(candidatesByNormalizedName.size(), 1F);
        for (Entry<String, NameCandidates<T>> entry : candidatesByNormalizedName.entrySet()) {
            result.put(entry.getKey(), new LinkedList<>(entry.getValue().getIdentifiers()));
        }
        return result;
    }
    
    private void removeFromNameGroup(final Map<String, Collection<String>> nameGroups, final IdentifierCasePolicy policy, final String name) {
        String normalizedName = policy.normalizeForLookup(name);
        Collection<String> candidateIdentifiers = nameGroups.get(normalizedName);
        if (null == candidateIdentifiers) {
            return;
        }
        candidateIdentifiers.remove(name);
        if (candidateIdentifiers.isEmpty()) {
            nameGroups.remove(normalizedName);
        }
    }
    
    /**
     * Remove metadata object by actual name.
     *
     * @param name actual name
     * @return removed metadata object
     */
    public synchronized T remove(final String name) {
        Snapshot<T> currentSnapshot = snapshot;
        if (!currentSnapshot.getObjectsByActualName().containsKey(name)) {
            return null;
        }
        Map<String, T> objectsByActualName = new LinkedHashMap<>(currentSnapshot.getObjectsByActualName());
        Map<String, Collection<String>> nameGroups = copyNameGroups(currentSnapshot.getCandidatesByNormalizedName());
        IdentifierCasePolicy policy = identifierContext.getMetaDataPolicy(identifierScope);
        T result = objectsByActualName.remove(name);
        removeFromNameGroup(nameGroups, policy, name);
        snapshot = createSnapshot(objectsByActualName, nameGroups, policy);
        return result;
    }
    
    /**
     * Check whether the container is empty.
     *
     * @return whether the container is empty
     */
    public boolean isEmpty() {
        return snapshot.getObjectsByActualName().isEmpty();
    }
    
    /**
     * Get the number of metadata objects.
     *
     * @return number of metadata objects
     */
    public int size() {
        return snapshot.getObjectsByActualName().size();
    }
    
    /**
     * Check whether a metadata object matches using the lookup rules of {@link #get(String)}.
     *
     * @param identifier name to look up
     * @return whether a matching metadata object exists
     */
    public boolean contains(final String identifier) {
        return null != get(identifier);
    }
    
    /**
     * Look up a metadata object by its exact name first, then by unquoted identifier.
     *
     * @param identifier name to look up
     * @return matching metadata object, or {@code null} if none matches
     */
    @HighFrequencyInvocation
    public T get(final String identifier) {
        Snapshot<T> currentSnapshot = snapshot;
        T result = currentSnapshot.getObjectsByActualName().get(identifier);
        if (null != result) {
            return result;
        }
        IdentifierCasePolicy policy = identifierContext.getMetaDataPolicy(identifierScope);
        return LookupMode.EXACT == policy.getLookupMode(QuoteCharacter.NONE) ? null : getByNormalizedIdentifier(currentSnapshot, policy, identifier);
    }
    
    /**
     * Find metadata object by identifier value.
     *
     * @param identifierValue identifier value
     * @return matched metadata object
     */
    public Optional<T> find(final IdentifierValue identifierValue) {
        Snapshot<T> currentSnapshot = snapshot;
        IdentifierCasePolicy policy = identifierContext.getMetaDataPolicy(identifierScope);
        if (LookupMode.EXACT == policy.getLookupMode(identifierValue.getQuoteCharacter())) {
            return Optional.ofNullable(currentSnapshot.getObjectsByActualName().get(identifierValue.getValue()));
        }
        return QuoteCharacter.NONE == identifierValue.getQuoteCharacter()
                ? Optional.ofNullable(getByNormalizedIdentifier(currentSnapshot, policy, identifierValue.getValue()))
                : findByQuotedNormalizedIdentifier(currentSnapshot, policy, identifierValue);
    }
    
    @Nullable
    private T getByNormalizedIdentifier(final Snapshot<T> currentSnapshot, final IdentifierCasePolicy policy, final String identifier) {
        NameCandidates<T> candidates = currentSnapshot.getCandidatesByNormalizedName().get(policy.normalizeForLookup(identifier));
        if (null == candidates) {
            return null;
        }
        return getByUnquotedNormalizedIdentifier(currentSnapshot, candidates, identifier);
    }
    
    @Nullable
    private T getByUnquotedNormalizedIdentifier(final Snapshot<T> currentSnapshot, final NameCandidates<T> candidates, final String identifier) {
        if (!candidates.hasUnquotedIdentifier()) {
            return null;
        }
        if (candidates.hasSingleUnquotedIdentifier()) {
            return candidates.getSingleUnquotedValue();
        }
        T result = findExactMatch(currentSnapshot.getObjectsByActualName(), candidates.getUnquotedIdentifiers(), identifier);
        if (null != result) {
            return result;
        }
        throw new AmbiguousIdentifierException(identifier, candidates.getUnquotedIdentifiers());
    }
    
    private Optional<T> findByQuotedNormalizedIdentifier(final Snapshot<T> currentSnapshot, final IdentifierCasePolicy policy, final IdentifierValue identifierValue) {
        NameCandidates<T> candidates = currentSnapshot.getCandidatesByNormalizedName().get(policy.normalizeForLookup(identifierValue.getValue()));
        if (null == candidates) {
            return Optional.empty();
        }
        if (candidates.hasSingleIdentifier()) {
            return policy.matches(candidates.getSingleIdentifier(), identifierValue.getValue(), identifierValue.getQuoteCharacter())
                    ? Optional.ofNullable(candidates.getSingleValue())
                    : Optional.empty();
        }
        String matchedIdentifier = null;
        Collection<String> ambiguousIdentifiers = null;
        for (String each : candidates.getIdentifiers()) {
            if (!policy.matches(each, identifierValue.getValue(), identifierValue.getQuoteCharacter())) {
                continue;
            }
            if (null == matchedIdentifier) {
                matchedIdentifier = each;
                continue;
            }
            if (null == ambiguousIdentifiers) {
                ambiguousIdentifiers = new LinkedList<>();
                ambiguousIdentifiers.add(matchedIdentifier);
            }
            ambiguousIdentifiers.add(each);
        }
        if (null == matchedIdentifier) {
            return Optional.empty();
        }
        if (null == ambiguousIdentifiers) {
            return Optional.ofNullable(currentSnapshot.getObjectsByActualName().get(matchedIdentifier));
        }
        T exactMatchedValue = findExactMatch(currentSnapshot.getObjectsByActualName(), ambiguousIdentifiers, identifierValue.getValue());
        if (null != exactMatchedValue) {
            return Optional.of(exactMatchedValue);
        }
        throw new AmbiguousIdentifierException(identifierValue.getValue(), ambiguousIdentifiers);
    }
    
    @Nullable
    private T findExactMatch(final Map<String, T> objectsByActualName, final Collection<String> matchedIdentifiers, final String identifierValue) {
        if (!matchedIdentifiers.contains(identifierValue)) {
            return null;
        }
        log.warn("Identifier '{}' matched multiple actual identifiers {}. Fallback to exact identifier '{}'.", identifierValue, matchedIdentifiers, identifierValue);
        return objectsByActualName.get(identifierValue);
    }
    
    @Override
    public String toString() {
        return snapshot.getObjectsByActualName().toString();
    }
    
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    @Getter(AccessLevel.PRIVATE)
    private static final class Snapshot<T> {
        
        private static final Snapshot<?> EMPTY = new Snapshot<>(Collections.emptyMap(), Collections.emptyMap());
        
        private final Map<String, T> objectsByActualName;
        
        private final Map<String, NameCandidates<T>> candidatesByNormalizedName;
        
        @SuppressWarnings("unchecked")
        private static <T> Snapshot<T> empty() {
            return (Snapshot<T>) EMPTY;
        }
    }
    
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    private static final class NameCandidates<T> {
        
        @Getter(AccessLevel.PRIVATE)
        private final String singleIdentifier;
        
        @Getter(AccessLevel.PRIVATE)
        private final T singleValue;
        
        @Getter(AccessLevel.PRIVATE)
        private final Collection<String> identifiers;
        
        private final String singleUnquotedIdentifier;
        
        @Getter(AccessLevel.PRIVATE)
        private final T singleUnquotedValue;
        
        @Getter(AccessLevel.PRIVATE)
        private final Collection<String> unquotedIdentifiers;
        
        private boolean hasSingleIdentifier() {
            return null != singleIdentifier;
        }
        
        private boolean hasUnquotedIdentifier() {
            return null != singleUnquotedIdentifier;
        }
        
        private boolean hasSingleUnquotedIdentifier() {
            return null == unquotedIdentifiers && null != singleUnquotedIdentifier;
        }
    }
}
