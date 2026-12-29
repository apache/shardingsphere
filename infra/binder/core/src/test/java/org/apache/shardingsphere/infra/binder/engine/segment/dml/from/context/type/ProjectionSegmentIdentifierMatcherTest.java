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

import org.apache.shardingsphere.database.connector.core.metadata.database.enums.QuoteCharacter;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierCasePolicy;
import org.apache.shardingsphere.database.connector.core.metadata.identifier.IdentifierScope;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.metadata.identifier.IdentifierCasePolicyResolver;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ColumnProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ShorthandProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.AliasSegment;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

class ProjectionSegmentIdentifierMatcherTest {
    
    private final IdentifierCasePolicy columnPolicy = IdentifierCasePolicyResolver.resolveProtocol(TypedSPILoader.getService(DatabaseType.class, "PostgreSQL")).getPolicy(IdentifierScope.COLUMN);
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("matchesArguments")
    void assertMatches(final String name, final ProjectionSegment projectionSegment, final IdentifierValue column, final boolean expected) {
        assertThat(ProjectionSegmentIdentifierMatcher.matches(projectionSegment, column, columnPolicy), is(expected));
    }
    
    private static Stream<Arguments> matchesArguments() {
        IdentifierValue unquoted = new IdentifierValue("Foo", QuoteCharacter.NONE);
        IdentifierValue quoted = new IdentifierValue("Foo", QuoteCharacter.QUOTE);
        ColumnProjectionSegment aliasedProjection = new ColumnProjectionSegment(new ColumnSegment(0, 0, unquoted));
        aliasedProjection.setAlias(new AliasSegment(0, 0, quoted));
        return Stream.of(
                Arguments.of("unquoted names", new ColumnProjectionSegment(new ColumnSegment(0, 0, unquoted)), new IdentifierValue("FOO", QuoteCharacter.NONE), true),
                Arguments.of("quoted names", new ColumnProjectionSegment(new ColumnSegment(0, 0, quoted)), quoted, true),
                Arguments.of("unquoted declaration and quoted reference", new ColumnProjectionSegment(new ColumnSegment(0, 0, unquoted)), quoted, false),
                Arguments.of("alias before column name", aliasedProjection, quoted, true),
                Arguments.of("projection without column", new ShorthandProjectionSegment(0, 0), quoted, false));
    }
}
