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

package org.apache.shardingsphere.proxy.frontend.firebird.command.query.statement.prepare;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.sql.Types;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

class FirebirdColumnDescriptorTest {
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("mergeArguments")
    void assertMerge(final String name, final FirebirdColumnDescriptor descriptor, final FirebirdColumnDescriptor other, final int expectedDataType, final int expectedTextLength) {
        assertDescriptor(descriptor.merge(other), expectedDataType, expectedTextLength);
        assertDescriptor(other.merge(descriptor), expectedDataType, expectedTextLength);
    }
    
    private void assertDescriptor(final FirebirdColumnDescriptor actual, final int expectedDataType, final int expectedTextLength) {
        assertThat(actual.getDataType(), is(expectedDataType));
        assertThat(actual.getTextLength(), is(expectedTextLength));
    }
    
    private static Stream<Arguments> mergeArguments() {
        return Stream.of(
                Arguments.of("null_with_text", createDescriptor(Types.NULL), createTextDescriptor(Types.VARCHAR, 3), Types.VARCHAR, 3),
                Arguments.of("smallint_with_integer", createDescriptor(Types.SMALLINT), createDescriptor(Types.INTEGER), Types.INTEGER, 11),
                Arguments.of("bigint_with_double", createDescriptor(Types.BIGINT), createDescriptor(Types.DOUBLE), Types.DOUBLE, 24),
                Arguments.of("numeric_with_float", createDescriptor(Types.NUMERIC), createDescriptor(Types.FLOAT), Types.FLOAT, 47),
                Arguments.of("time_zones", createDescriptor(Types.TIMESTAMP), createDescriptor(Types.TIMESTAMP_WITH_TIMEZONE), Types.TIMESTAMP_WITH_TIMEZONE, 58),
                Arguments.of("time_with_time_zone", createDescriptor(Types.TIME), createDescriptor(Types.TIME_WITH_TIMEZONE), Types.TIME_WITH_TIMEZONE, 46),
                Arguments.of("char_with_varchar", createTextDescriptor(Types.CHAR, 5), createTextDescriptor(Types.VARCHAR, 3), Types.VARCHAR, 5),
                Arguments.of("text_with_octets", createTextDescriptor(Types.VARCHAR, 5), createTextDescriptor(Types.BINARY, 8), Types.VARBINARY, 8),
                Arguments.of("text_with_date", createTextDescriptor(Types.VARCHAR, 5), createDescriptor(Types.DATE), Types.VARCHAR, 10),
                Arguments.of("text_with_blob", createTextDescriptor(Types.VARCHAR, 5), createDescriptor(Types.BLOB), Types.BLOB, 32765));
    }
    
    private static FirebirdColumnDescriptor createDescriptor(final int dataType) {
        return new FirebirdColumnDescriptor("foo_column", dataType);
    }
    
    private static FirebirdColumnDescriptor createTextDescriptor(final int dataType, final int textLength) {
        return new FirebirdColumnDescriptor("foo_column", dataType, textLength);
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("concatenateArguments")
    void assertConcatenate(final String name, final FirebirdColumnDescriptor left, final FirebirdColumnDescriptor right, final int expectedDataType, final int expectedTextLength) {
        assertDescriptor(left.concatenate(right, "CONCATENATION"), expectedDataType, expectedTextLength);
    }
    
    private static Stream<Arguments> concatenateArguments() {
        return Stream.of(
                Arguments.of("text_with_number", createTextDescriptor(Types.VARCHAR, 3), createDescriptor(Types.BIGINT), Types.VARCHAR, 23),
                Arguments.of("text_with_null", createTextDescriptor(Types.VARCHAR, 3), createDescriptor(Types.NULL), Types.VARCHAR, 3),
                Arguments.of("text_with_octets", createTextDescriptor(Types.VARCHAR, 3), createTextDescriptor(Types.VARBINARY, 4), Types.VARBINARY, 7),
                Arguments.of("text_with_blob", createTextDescriptor(Types.VARCHAR, 3), createDescriptor(Types.BLOB), Types.BLOB, 32768),
                Arguments.of("maximum_length", createTextDescriptor(Types.VARCHAR, 32765), createTextDescriptor(Types.VARCHAR, 32769), Types.VARCHAR, 65533));
    }
}
