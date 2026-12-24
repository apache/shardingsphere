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

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Data source JDBC URL validator.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class DataSourceJdbcUrlValidator {
    
    private static final Set<String> DISALLOWED_PARAMETERS = new HashSet<>(Arrays.asList(
            "INIT", "RUNSCRIPT", "AUTO_SERVER", "AUTO_SERVER_PORT", "TRACE_LEVEL_FILE", "TRACE_LEVEL_SYSTEM_OUT",
            "AUTODESERIALIZE", "DETECTCUSTOMCOLLATIONS", "STATEMENTINTERCEPTORS", "QUERYINTERCEPTORS", "CONNECTIONLIFECYCLEINTERCEPTORS",
            "PROPERTIESTRANSFORM", "ALLOWLOADLOCALINFILE", "ALLOWURLLOCALINFILE", "ALLOWLOADLOCALINFILEINPATH",
            "SOCKETFACTORY", "SOCKETFACTORYARG", "SSLFACTORY", "SSLFACTORYARG", "LOGGERFILE", "SSLHOSTNAMEVERIFIER"));
    
    /**
     * Validate JDBC URL.
     *
     * @param jdbcUrl JDBC URL
     */
    public static void validate(final String jdbcUrl) {
        if (null == jdbcUrl || !jdbcUrl.trim().toLowerCase(Locale.ROOT).startsWith("jdbc:")) {
            throw new IllegalArgumentException("JDBC URL must start with `jdbc:`.");
        }
        if (jdbcUrl.indexOf('\r') >= 0 || jdbcUrl.indexOf('\n') >= 0 || jdbcUrl.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("JDBC URL contains illegal control characters.");
        }
        for (String each : jdbcUrl.split("[;?&]", -1)) {
            String parameter = each.contains("=") ? each.substring(0, each.indexOf('=')) : each;
            String normalized = parameter.trim().toUpperCase(Locale.ROOT);
            if (DISALLOWED_PARAMETERS.contains(normalized)) {
                throw new IllegalArgumentException(String.format("JDBC URL contains disallowed parameter `%s`.", normalized));
            }
        }
    }
}
