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

package org.apache.shardingsphere.database.protocol.firebird.err;

import org.apache.shardingsphere.database.protocol.firebird.err.FirebirdStatusVector.Segment;
import org.firebirdsql.gds.GDSExceptionHelper;
import org.firebirdsql.gds.ISCConstants;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FirebirdErrorSegmentResolverTest {
    
    private static final String DUPLICATE_KEY_MESSAGE = "violation of PRIMARY or UNIQUE KEY constraint \"INTEG_2\" on table \"MY_TABLE\"; Problematic key value is (\"COL1\" = 1)";
    
    @Test
    void assertResolveRebuildsDuplicateKeyVectorAsSegments() {
        List<Segment> actual = FirebirdErrorSegmentResolver.resolve(ISCConstants.isc_unique_key_violation, DUPLICATE_KEY_MESSAGE, "23000", Collections.emptyList());
        assertThat(actual.size(), is(2));
        assertThat(actual.get(0).getGdsCode(), is(ISCConstants.isc_unique_key_violation));
        assertThat(actual.get(0).getArguments(), contains("INTEG_2", "MY_TABLE"));
        assertNull(actual.get(0).getSqlState());
        assertThat(actual.get(1).getGdsCode(), is(ISCConstants.isc_random));
        assertThat(actual.get(1).getArguments(), contains("Problematic key value is (\"COL1\" = 1)"));
    }
    
    @Test
    void assertResolveRendersDuplicateKeyTableNameWithoutNull() {
        Collection<Segment> segments = FirebirdErrorSegmentResolver.resolve(ISCConstants.isc_unique_key_violation, DUPLICATE_KEY_MESSAGE, "23000", Collections.emptyList());
        StringBuilder rendered = new StringBuilder();
        for (Segment each : segments) {
            GDSExceptionHelper.GDSMessage segmentMessage = GDSExceptionHelper.getMessage(each.getGdsCode());
            segmentMessage.setParameters(each.getArguments().stream().map(String::valueOf).collect(Collectors.toList()));
            if (rendered.length() > 0) {
                rendered.append("; ");
            }
            rendered.append(segmentMessage);
        }
        assertThat(rendered.toString(), is(DUPLICATE_KEY_MESSAGE));
    }
    
    @Test
    void assertResolveUsesRandomCodeWhenErrorCodeIsLowerThanArithExcept() {
        List<Segment> segments = FirebirdErrorSegmentResolver.resolve(ISCConstants.isc_arith_except - 1, "plain", "00000", Collections.emptyList());
        assertThat(segments.size(), is(1));
        assertThat(segments.get(0).getGdsCode(), is(ISCConstants.isc_random));
        assertThat(segments.get(0).getArguments(), is(Arrays.asList("plain")));
    }
    
    @Test
    void assertResolveFailSafeUsesRandomCodeAndKeepsSqlStateForUnmatchedParameterizedTemplate() {
        List<Segment> segments = FirebirdErrorSegmentResolver.resolve(ISCConstants.isc_unique_key_violation, "totally unrelated text", "23000", Collections.emptyList());
        assertThat(segments.size(), is(1));
        assertThat(segments.get(0).getGdsCode(), is(ISCConstants.isc_random));
        assertThat(segments.get(0).getArguments(), contains("totally unrelated text"));
        assertThat(segments.get(0).getSqlState(), is("23000"));
    }
    
    @Test
    void assertResolveKeepsBatchParameterVersionCodeWithBothArguments() {
        List<Segment> segments = FirebirdErrorSegmentResolver.resolve(ISCConstants.isc_batch_param_version, "Wrong version of batch parameters block 2, should be 1", "22000", Collections.emptyList());
        assertThat(segments.size(), is(1));
        assertThat(segments.get(0).getGdsCode(), is(ISCConstants.isc_batch_param_version));
        assertThat(segments.get(0).getArguments(), contains("2", "1"));
        assertNull(segments.get(0).getSqlState());
    }
    
    @Test
    void assertResolveKeepsTypedBatchParameterVersionArguments() {
        List<Segment> actual = FirebirdErrorSegmentResolver.resolve(ISCConstants.isc_batch_param_version, "Wrong version of batch parameters block 2, should be 1", "22000", Arrays.asList(2, 1));
        assertThat(actual.size(), is(1));
        assertThat(actual.get(0).getGdsCode(), is(ISCConstants.isc_batch_param_version));
        assertThat(actual.get(0).getArguments(), contains(2, 1));
        assertNull(actual.get(0).getSqlState());
    }
    
    @Test
    void assertResolveIgnoresTypedArgumentsNotMatchingMessage() {
        List<Segment> actual = FirebirdErrorSegmentResolver.resolve(ISCConstants.isc_batch_param_version, "Wrong version of batch parameters block 2, should be 1", "22000", Arrays.asList(3, 1));
        assertThat(actual.size(), is(1));
        assertThat(actual.get(0).getArguments(), contains("2", "1"));
    }
    
    @Test
    void assertResolveKeepsBatchParamCode() {
        List<Segment> segments = FirebirdErrorSegmentResolver.resolve(ISCConstants.isc_batch_param, "Statement used in batch must have parameters", "07001", Collections.emptyList());
        assertThat(segments.size(), is(1));
        assertThat(segments.get(0).getGdsCode(), is(ISCConstants.isc_batch_param));
        assertTrue(segments.get(0).getArguments().isEmpty());
        assertNull(segments.get(0).getSqlState());
    }
    
    @Test
    void assertResolveKeepsUnpreparedStatementCode() {
        List<Segment> actual = FirebirdErrorSegmentResolver.resolve(ISCConstants.isc_unprepared_stmt, "Attempt to execute an unprepared dynamic SQL statement.", "HY007", Collections.emptyList());
        assertThat(actual.size(), is(1));
        assertThat(actual.get(0).getGdsCode(), is(ISCConstants.isc_unprepared_stmt));
        assertTrue(actual.get(0).getArguments().isEmpty());
        assertNull(actual.get(0).getSqlState());
    }
}
