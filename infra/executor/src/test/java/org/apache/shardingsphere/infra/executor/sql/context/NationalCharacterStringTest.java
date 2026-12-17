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

package org.apache.shardingsphere.infra.executor.sql.context;

import org.junit.jupiter.api.Test;

import java.sql.PreparedStatement;
import java.sql.SQLException;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class NationalCharacterStringTest {
    
    @Test
    void assertBindWithNationalCharacterString() throws SQLException {
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        NationalCharacterString.bind(preparedStatement, 1, new NationalCharacterString("foo_value"));
        verify(preparedStatement).setNString(1, "foo_value");
    }
    
    @Test
    void assertBindWithString() throws SQLException {
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        NationalCharacterString.bind(preparedStatement, 1, "foo_value");
        verify(preparedStatement).setObject(1, "foo_value");
    }
    
    @Test
    void assertBindWithNull() throws SQLException {
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        NationalCharacterString.bind(preparedStatement, 1, null);
        verify(preparedStatement).setObject(1, null);
    }
    
    @Test
    void assertBindWithNullNString() throws SQLException {
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        NationalCharacterString.bind(preparedStatement, 1, new NationalCharacterString(null));
        verify(preparedStatement).setNString(1, null);
    }
    
    @Test
    void assertUnwrapWithNationalCharacterString() {
        assertThat(NationalCharacterString.unwrap(new NationalCharacterString("foo_value")), is("foo_value"));
    }
    
    @Test
    void assertUnwrapWithNullNString() {
        assertNull(NationalCharacterString.unwrap(new NationalCharacterString(null)));
    }
    
    @Test
    void assertUnwrapWithPlainValue() {
        assertThat(NationalCharacterString.unwrap("foo_value"), is("foo_value"));
    }
    
    @Test
    void assertUnwrapWithNull() {
        assertNull(NationalCharacterString.unwrap(null));
    }
}
