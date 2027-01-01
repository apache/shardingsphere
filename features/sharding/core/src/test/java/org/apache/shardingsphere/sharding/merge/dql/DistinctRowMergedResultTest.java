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

package org.apache.shardingsphere.sharding.merge.dql;

import org.apache.shardingsphere.infra.merge.result.MergedResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.sql.SQLException;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DistinctRowMergedResultTest {
    
    @Mock
    private MergedResult mergedResult;
    
    @Test
    void assertNextWithUnorderedRows() throws SQLException {
        when(mergedResult.next()).thenReturn(true, true, true, false);
        when(mergedResult.getValue(1, Object.class)).thenReturn(7, 9, 9, 7);
        when(mergedResult.getValue(2, Object.class)).thenReturn(null, 1, null);
        DistinctRowMergedResult actual = new DistinctRowMergedResult(mergedResult, 2);
        assertTrue(actual.next());
        assertThat(actual.getValue(1, Object.class), is(9));
        assertTrue(actual.next());
        assertFalse(actual.next());
    }
    
    @Test
    void assertNextWithDuplicatedRows() throws SQLException {
        when(mergedResult.next()).thenReturn(true, true, true, false);
        when(mergedResult.getValue(1, Object.class)).thenReturn(null, 7, null);
        DistinctRowMergedResult actual = new DistinctRowMergedResult(mergedResult, 1);
        assertTrue(actual.next());
        assertTrue(actual.next());
        assertFalse(actual.next());
    }
    
    @Test
    void assertNextWithDuplicatedBinaryRows() throws SQLException {
        when(mergedResult.next()).thenReturn(true, true, false);
        when(mergedResult.getValue(1, Object.class)).thenReturn(new byte[]{1}, new Object[]{new byte[]{1}});
        DistinctRowMergedResult actual = new DistinctRowMergedResult(mergedResult, 1);
        assertTrue(actual.next());
        assertFalse(actual.next());
    }
}
