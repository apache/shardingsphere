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

package org.apache.shardingsphere.infra.datasource.pool.props.validator;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DataSourceJdbcUrlValidatorTest {
    
    @ParameterizedTest
    @ValueSource(strings = {
            "jdbc:mysql://127.0.0.1:3306/demo?useSSL=false&serverTimezone=UTC",
            "jdbc:postgresql://127.0.0.1:5432/demo",
            "jdbc:h2:mem:demo",
            "jdbc:h2:mem:demo;DB_CLOSE_DELAY=-1;MODE=MySQL"})
    void assertValidateValidUrl(final String jdbcUrl) {
        assertDoesNotThrow(() -> DataSourceJdbcUrlValidator.validate(jdbcUrl));
    }
    
    @ParameterizedTest
    @ValueSource(strings = {
            "jdbc:h2:mem:low;INIT=RUNSCRIPT FROM 'http://127.0.0.1:8891/low-rce.sql'",
            "jdbc:h2:mem:low;MODE=MySQL;init=RUNSCRIPT FROM 'http://127.0.0.1/x.sql'",
            "jdbc:h2:mem:low;INIT=CREATE ALIAS EXEC AS $$ void exec() {} $$",
            "jdbc:mysql://127.0.0.1/demo?autoDeserialize=true",
            "jdbc:mysql://127.0.0.1/demo?statementInterceptors=com.evil.Interceptor",
            "jdbc:mysql://127.0.0.1/demo?allowLoadLocalInfile=true",
            "jdbc:postgresql://127.0.0.1/demo?socketFactory=com.evil.Factory",
            "ldap://127.0.0.1:1389/Exploit",
            "",
            "jdbc:h2:mem:demo;TRACE_LEVEL_FILE=3"})
    void assertRejectDangerousUrl(final String jdbcUrl) {
        assertThrows(IllegalArgumentException.class, () -> DataSourceJdbcUrlValidator.validate(jdbcUrl));
    }
    
    @Test
    void assertRejectNullUrl() {
        assertThrows(IllegalArgumentException.class, () -> DataSourceJdbcUrlValidator.validate(null));
    }
}
