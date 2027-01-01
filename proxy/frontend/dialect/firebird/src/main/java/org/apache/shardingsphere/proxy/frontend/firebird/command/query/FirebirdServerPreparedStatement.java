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

package org.apache.shardingsphere.proxy.frontend.firebird.command.query;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.hint.HintValueContext;
import org.apache.shardingsphere.proxy.backend.session.ServerPreparedStatement;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

/**
 * Prepared statement for Firebird.
 */
@RequiredArgsConstructor
@Getter
public final class FirebirdServerPreparedStatement implements ServerPreparedStatement {
    
    private static final BigDecimal MIN_LONG_VALUE = BigDecimal.valueOf(Long.MIN_VALUE);
    
    private static final BigDecimal MAX_LONG_VALUE = BigDecimal.valueOf(Long.MAX_VALUE);
    
    private final String sql;
    
    private final SQLStatementContext sqlStatementContext;
    
    private final HintValueContext hintValueContext;
    
    private final Collection<Integer> exactNumericParameterIndexes = new HashSet<>();
    
    private final Map<Integer, Integer> exactNumericParameterScales = new HashMap<>();
    
    private final Map<Integer, Integer> fixedLengthParameterLengths = new HashMap<>();
    
    @Setter
    private long affectedRows;
    
    /**
     * Convert exact numeric parameters described as text back to numbers, rounded to the scale of their column when it is known,
     * integral values to {@code Long} as bound by {@code INSERT ... VALUES} and others to {@code BigDecimal}.
     * Remove blanks from fixed-length parameters which only fill the byte length of a multibyte character set.
     *
     * @param params parameters
     */
    @HighFrequencyInvocation
    public void convertParameters(final List<Object> params) {
        for (int each : exactNumericParameterIndexes) {
            if (each < params.size() && params.get(each) instanceof String) {
                params.set(each, toExactNumeric((String) params.get(each), each));
            }
        }
        for (Entry<Integer, Integer> entry : fixedLengthParameterLengths.entrySet()) {
            if (entry.getKey() < params.size() && params.get(entry.getKey()) instanceof String) {
                params.set(entry.getKey(), removeTrailingBlanks((String) params.get(entry.getKey()), entry.getValue()));
            }
        }
    }
    
    private Object toExactNumeric(final String value, final int parameterIndex) {
        BigDecimal result;
        try {
            result = new BigDecimal(value.trim());
        } catch (final NumberFormatException ignored) {
            return value;
        }
        Integer scale = exactNumericParameterScales.get(parameterIndex);
        if (null != scale) {
            result = result.setScale(scale, RoundingMode.HALF_UP);
        }
        return isLongValue(result) ? result.longValue() : result;
    }
    
    private boolean isLongValue(final BigDecimal value) {
        return value.stripTrailingZeros().scale() <= 0 && value.compareTo(MIN_LONG_VALUE) >= 0 && value.compareTo(MAX_LONG_VALUE) <= 0;
    }
    
    private String removeTrailingBlanks(final String value, final int length) {
        int endIndex = value.length();
        while (endIndex > length && ' ' == value.charAt(endIndex - 1)) {
            endIndex--;
        }
        return value.substring(0, endIndex);
    }
}
