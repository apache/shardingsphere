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

import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Objects;

/**
 * String parameter that must be bound through JDBC national character setter.
 */
@RequiredArgsConstructor
public final class NationalCharacterString implements Comparable<Object> {
    
    /**
     * String value, or {@code null} for SQL NULL.
     */
    private final String value;
    
    /**
     * Bind parameter value to prepared statement.
     *
     * @param preparedStatement prepared statement
     * @param parameterIndex parameter index
     * @param value parameter value, or {@code null} for SQL NULL
     * @throws SQLException if the parameter cannot be bound
     */
    @HighFrequencyInvocation
    public static void bind(final PreparedStatement preparedStatement, final int parameterIndex, final Object value) throws SQLException {
        if (value instanceof NationalCharacterString) {
            preparedStatement.setNString(parameterIndex, ((NationalCharacterString) value).value);
        } else {
            preparedStatement.setObject(parameterIndex, value);
        }
    }
    
    /**
     * Unwrap parameter value for logical processing.
     *
     * @param value parameter value, or {@code null} for SQL NULL
     * @return logical parameter value
     */
    @HighFrequencyInvocation
    public static Object unwrap(final Object value) {
        return value instanceof NationalCharacterString ? ((NationalCharacterString) value).value : value;
    }
    
    @Override
    public int compareTo(final Object other) {
        return value.compareTo(String.valueOf(other));
    }
    
    @Override
    public boolean equals(final Object obj) {
        return obj instanceof NationalCharacterString && Objects.equals(value, ((NationalCharacterString) obj).value);
    }
    
    @Override
    public int hashCode() {
        return Objects.hashCode(value);
    }
    
    @Override
    public String toString() {
        return value;
    }
}
