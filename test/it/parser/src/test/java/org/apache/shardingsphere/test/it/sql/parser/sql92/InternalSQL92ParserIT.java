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

package org.apache.shardingsphere.test.it.sql.parser.sql92;

import org.apache.shardingsphere.sql.parser.engine.api.CacheOption;
import org.apache.shardingsphere.sql.parser.engine.api.SQLParserEngine;
import org.apache.shardingsphere.sql.parser.engine.api.SQLStatementVisitorEngine;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.ParameterMarkerSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;
import org.apache.shardingsphere.test.it.sql.parser.internal.InternalSQLParserIT;
import org.apache.shardingsphere.test.it.sql.parser.internal.InternalSQLParserITSettings;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

@InternalSQLParserITSettings("SQL92")
class InternalSQL92ParserIT extends InternalSQLParserIT {
    
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "SELECT id FROM t_order ORDER BY id LIMIT ? | 41",
            "SELECT id FROM t_order WHERE id > ? LIMIT ?, ? | 34,42,45",
            "SELECT id FROM t_order WHERE id > ? LIMIT ? OFFSET ? | 34,42,51",
            "SELECT id FROM t_order LIMIT ?, 5 | 29",
            "SELECT id FROM t_order LIMIT 5 OFFSET ? | 38",
            "SELECT id FROM t_order LIMIT 5, ? | 32",
            "SELECT id FROM t_order LIMIT ? OFFSET 5 | 29"
    })
    void assertLimitParameterMarkers(final String sql, final String markerPositions) {
        SQLStatement actual = new SQLStatementVisitorEngine("SQL92").visit(new SQLParserEngine("SQL92", new CacheOption(128, 1024L)).parse(sql, false));
        List<Integer> expectedPositions = Arrays.stream(markerPositions.split(",")).map(Integer::valueOf).collect(Collectors.toList());
        assertThat(actual.getParameterCount(), is(expectedPositions.size()));
        assertThat(actual.getParameterMarkers().stream().map(ParameterMarkerSegment::getParameterIndex).collect(Collectors.toList()),
                is(IntStream.range(0, expectedPositions.size()).boxed().collect(Collectors.toList())));
        assertThat(actual.getParameterMarkers().stream().map(ParameterMarkerSegment::getStartIndex).collect(Collectors.toList()), is(expectedPositions));
    }
}
