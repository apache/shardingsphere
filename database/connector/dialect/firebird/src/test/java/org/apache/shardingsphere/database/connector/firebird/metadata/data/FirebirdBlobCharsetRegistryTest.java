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

package org.apache.shardingsphere.database.connector.firebird.metadata.data;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.OptionalInt;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;

class FirebirdBlobCharsetRegistryTest {
    
    @AfterEach
    void tearDown() {
        FirebirdBlobCharsetRegistry.refreshTable("schema_a", "table_a", Collections.emptyMap());
    }
    
    @Test
    void assertRefreshAndFindBlobCharset() {
        Map<String, Integer> charsets = new HashMap<>(2, 1F);
        charsets.put("text_blob", 4);
        charsets.put(null, 52);
        FirebirdBlobCharsetRegistry.refreshTable("SCHEMA_A", "TABLE_A", charsets);
        assertThat(FirebirdBlobCharsetRegistry.findBlobCharset("schema_a", "table_a", "TEXT_BLOB"), is(OptionalInt.of(4)));
        assertFalse(FirebirdBlobCharsetRegistry.findBlobCharset("schema_a", "table_a", "OTHER_COL").isPresent());
        assertFalse(FirebirdBlobCharsetRegistry.findBlobCharset("schema_a", null, "TEXT_BLOB").isPresent());
    }
    
    @Test
    void assertRefreshWithNullCharset() {
        FirebirdBlobCharsetRegistry.refreshTable("schema_a", "table_a", Collections.singletonMap("TEXT_BLOB", null));
        assertFalse(FirebirdBlobCharsetRegistry.findBlobCharset("schema_a", "table_a", "TEXT_BLOB").isPresent());
    }
    
    @Test
    void assertRefreshWithEmptyCharsets() {
        FirebirdBlobCharsetRegistry.refreshTable("schema_a", "table_a", Collections.singletonMap("TEXT_BLOB", 4));
        FirebirdBlobCharsetRegistry.refreshTable("schema_a", "table_a", Collections.emptyMap());
        assertFalse(FirebirdBlobCharsetRegistry.findBlobCharset("schema_a", "table_a", "TEXT_BLOB").isPresent());
    }
}
