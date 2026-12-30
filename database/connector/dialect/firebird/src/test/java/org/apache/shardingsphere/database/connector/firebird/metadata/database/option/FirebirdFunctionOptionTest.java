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

package org.apache.shardingsphere.database.connector.firebird.metadata.database.option;

import org.junit.jupiter.api.Test;

import java.util.Collection;

import static org.junit.jupiter.api.Assertions.assertTrue;

class FirebirdFunctionOptionTest {
    
    private final FirebirdFunctionOption functionOption = new FirebirdFunctionOption();
    
    @Test
    void assertGetUnparenthesizedFunctionNames() {
        Collection<String> actual = functionOption.getUnparenthesizedFunctionNames();
        assertTrue(actual.contains("CURRENT_DATE"));
        assertTrue(actual.contains("CURRENT_TIME"));
        assertTrue(actual.contains("CURRENT_TIMESTAMP"));
        assertTrue(actual.contains("CURRENT_USER"));
        assertTrue(actual.contains("CURRENT_CONNECTION"));
        assertTrue(actual.contains("CURRENT_TRANSACTION"));
    }
}
