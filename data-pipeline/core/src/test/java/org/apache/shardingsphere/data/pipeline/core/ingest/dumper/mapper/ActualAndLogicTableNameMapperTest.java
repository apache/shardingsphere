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

package org.apache.shardingsphere.data.pipeline.core.ingest.dumper.mapper;

import org.apache.shardingsphere.database.connector.core.metadata.identifier.LookupMode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Collections;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertNull;

class ActualAndLogicTableNameMapperTest {
    
    private final ActualAndLogicTableNameMapper mapper = new ActualAndLogicTableNameMapper(Collections.singletonMap("Orders", "sales"));
    
    @ParameterizedTest(name = "{0} lookup of {1}")
    @CsvSource({"EXACT, Orders", "NORMALIZED, Orders", "NORMALIZED, orders"})
    void assertGetLogicTableNameWithMatch(final LookupMode lookupMode, final String tableName) {
        assertThat(mapper.getLogicTableName(tableName, lookupMode), is("sales"));
    }
    
    @Test
    void assertGetLogicTableNameWithExactMismatch() {
        assertNull(mapper.getLogicTableName("orders", LookupMode.EXACT));
    }
    
    @Test
    void assertGetLogicTableNameWithUnknownTable() {
        assertNull(mapper.getLogicTableName("unknown", LookupMode.NORMALIZED));
    }
}
