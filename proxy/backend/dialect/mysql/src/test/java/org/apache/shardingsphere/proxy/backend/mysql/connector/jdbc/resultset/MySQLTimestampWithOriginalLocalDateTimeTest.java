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

package org.apache.shardingsphere.proxy.backend.mysql.connector.jdbc.resultset;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

class MySQLTimestampWithOriginalLocalDateTimeTest {
    
    @ParameterizedTest(name = "with {0} nanos and local hour {1}")
    @CsvSource({"0, 12", "123456000, 20", "1000, 12"})
    void assertConstructor(final int nanos, final int hour) {
        Timestamp timestamp = Timestamp.from(Instant.parse("2024-01-15T12:34:56Z"));
        timestamp.setNanos(nanos);
        LocalDateTime expected = LocalDateTime.of(2024, 1, 15, hour, 34, 56, nanos);
        MySQLTimestampWithOriginalLocalDateTime actual = new MySQLTimestampWithOriginalLocalDateTime(timestamp, expected);
        assertThat(actual.toInstant(), is(timestamp.toInstant()));
        assertThat(actual.getOriginalLocalDateTime(), is(expected));
    }
}
