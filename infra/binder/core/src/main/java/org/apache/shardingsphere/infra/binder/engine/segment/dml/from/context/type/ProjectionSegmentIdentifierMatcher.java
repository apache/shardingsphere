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

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierCasePolicy;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ColumnProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;

/**
 * Projection segment identifier matcher.
 */
@HighFrequencyInvocation
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ProjectionSegmentIdentifierMatcher {
    
    /**
     * Judge whether projection segment is exposed by column identifier.
     *
     * @param projectionSegment projection segment
     * @param column column identifier
     * @param columnPolicy column identifier case policy
     * @return whether matched
     */
    public static boolean matches(final ProjectionSegment projectionSegment, final IdentifierValue column, final IdentifierCasePolicy columnPolicy) {
        if (!(projectionSegment instanceof ColumnProjectionSegment)) {
            return false;
        }
        ColumnProjectionSegment columnProjection = (ColumnProjectionSegment) projectionSegment;
        IdentifierValue declaredName = columnProjection.getAlias().orElse(columnProjection.getColumn().getIdentifier());
        return columnPolicy.matches(columnPolicy.normalizeForDefinition(declaredName.getValue(), declaredName.getQuoteCharacter()), column.getValue(), column.getQuoteCharacter());
    }
}
