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

package org.apache.shardingsphere.infra.executor.sql.execute.result.update;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigInteger;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UpdateResultTest {
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("unsignedGeneratedKeyArguments")
    void assertNewInstanceWithUnsignedGeneratedKey(final BigInteger generatedKey, final Number expectedLastInsertIdValue, final long expectedLastInsertId) {
        UpdateResult actual = new UpdateResult(7, generatedKey);
        assertThat(actual.getLastInsertIdValue(), is(expectedLastInsertIdValue));
        assertThat(actual.getLastInsertId(), is(expectedLastInsertId));
        assertThat(actual.getUpdateCount(), is(7));
    }
    
    @Test
    void assertNewInstanceWithNegativeGeneratedKey() {
        assertThrows(ArithmeticException.class, () -> new UpdateResult(7, BigInteger.valueOf(-1L)));
    }
    
    @Test
    void assertNewInstanceWithGeneratedKeyAboveUnsignedRange() {
        assertThrows(ArithmeticException.class, () -> new UpdateResult(7, new BigInteger("18446744073709551616")));
    }
    
    private static Stream<Arguments> unsignedGeneratedKeyArguments() {
        return Stream.of(
                Arguments.of(BigInteger.ZERO, 0L, 0L),
                Arguments.of(BigInteger.valueOf(Long.MAX_VALUE), Long.MAX_VALUE, Long.MAX_VALUE),
                Arguments.of(new BigInteger("9223372036854775808"), new BigInteger("9223372036854775808"), Long.MIN_VALUE),
                Arguments.of(new BigInteger("18446744073709551615"), new BigInteger("18446744073709551615"), -1L));
    }
}
