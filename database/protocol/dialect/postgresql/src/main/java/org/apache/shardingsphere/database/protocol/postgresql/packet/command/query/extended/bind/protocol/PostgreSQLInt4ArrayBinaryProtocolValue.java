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

package org.apache.shardingsphere.database.protocol.postgresql.packet.command.query.extended.bind.protocol;

import org.apache.shardingsphere.database.protocol.postgresql.packet.command.query.extended.PostgreSQLBinaryColumnType;
import org.apache.shardingsphere.database.protocol.postgresql.payload.PostgreSQLPacketPayload;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.apache.shardingsphere.infra.exception.external.sql.type.wrapper.SQLWrapperException;
import org.apache.shardingsphere.infra.exception.generic.UnsupportedSQLOperationException;
import org.postgresql.jdbc.PgArray;

import java.lang.reflect.Array;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Binary protocol value for int4 array for PostgreSQL.
 */
public final class PostgreSQLInt4ArrayBinaryProtocolValue implements PostgreSQLBinaryProtocolValue {
    
    private static final PostgreSQLArrayParameterDecoder ARRAY_PARAMETER_DECODER = new PostgreSQLArrayParameterDecoder();
    
    private static final int EMPTY_ARRAY_HEADER_LENGTH = 12;
    
    private static final int ARRAY_HEADER_BASE_LENGTH = 12;
    
    private static final int DIMENSION_METADATA_LENGTH = 8;
    
    private static final int DEFAULT_LOWER_BOUND = 1;
    
    private static final int NULL_ELEMENT_LENGTH = -1;
    
    @Override
    public int getColumnLength(final PostgreSQLPacketPayload payload, final Object value) {
        Object arrayValue = unwrapArray(value);
        if (arrayValue instanceof int[]) {
            int[] elements = (int[]) arrayValue;
            if (0 == elements.length) {
                return EMPTY_ARRAY_HEADER_LENGTH;
            }
            extractLowerBounds(value, 1, "PostgreSQLInt4ArrayBinaryProtocolValue.getColumnLength()");
            return ARRAY_HEADER_BASE_LENGTH + DIMENSION_METADATA_LENGTH + elements.length * (Integer.BYTES + Integer.BYTES);
        }
        int[] dimensionLengths = resolveDimensionLengths(arrayValue, "PostgreSQLInt4ArrayBinaryProtocolValue.getColumnLength()");
        if (0 == dimensionLengths.length) {
            return EMPTY_ARRAY_HEADER_LENGTH;
        }
        extractLowerBounds(value, dimensionLengths.length, "PostgreSQLInt4ArrayBinaryProtocolValue.getColumnLength()");
        return ARRAY_HEADER_BASE_LENGTH + dimensionLengths.length * DIMENSION_METADATA_LENGTH + calculateElementsLength(arrayValue, dimensionLengths.length, 0);
    }
    
    private Object unwrapArray(final Object value) {
        if (value instanceof java.sql.Array) {
            try {
                return ((java.sql.Array) value).getArray();
            } catch (final SQLException ex) {
                throw new SQLWrapperException(ex);
            }
        }
        return value;
    }
    
    private int[] extractLowerBounds(final Object value, final int dimensions, final String unsupportedMessage) {
        if (!(value instanceof PgArray)) {
            int[] result = new int[dimensions];
            Arrays.fill(result, DEFAULT_LOWER_BOUND);
            return result;
        }
        PgArray pgArray = (PgArray) value;
        return pgArray.isBinary() ? extractBinaryLowerBounds(pgArray.toBytes(), dimensions, unsupportedMessage) : extractTextLowerBounds(pgArray.toString(), dimensions);
    }
    
    private int[] extractBinaryLowerBounds(final byte[] bytes, final int dimensions, final String unsupportedMessage) {
        int binaryDimensions = ByteBuffer.wrap(bytes, 0, 4).getInt();
        ShardingSpherePreconditions.checkState(dimensions == binaryDimensions, () -> new UnsupportedSQLOperationException(unsupportedMessage));
        int[] result = new int[dimensions];
        for (int i = 0; i < dimensions; i++) {
            result[i] = ByteBuffer.wrap(bytes, 16 + i * 8, 4).getInt();
        }
        return result;
    }
    
    private int[] extractTextLowerBounds(final String arrayText, final int dimensions) {
        int[] result = new int[dimensions];
        Arrays.fill(result, DEFAULT_LOWER_BOUND);
        if (arrayText.isEmpty() || '[' != arrayText.charAt(0)) {
            return result;
        }
        int searchFrom = 0;
        for (int i = 0; i < dimensions; i++) {
            int openBracketIndex = arrayText.indexOf('[', searchFrom);
            int colonIndex = arrayText.indexOf(':', openBracketIndex + 1);
            int closeBracketIndex = arrayText.indexOf(']', colonIndex + 1);
            result[i] = Integer.parseInt(arrayText.substring(openBracketIndex + 1, colonIndex));
            searchFrom = closeBracketIndex + 1;
        }
        return result;
    }
    
    private int[] resolveDimensionLengths(final Object arrayValue, final String unsupportedMessage) {
        ShardingSpherePreconditions.checkState(null != arrayValue && arrayValue.getClass().isArray(), () -> new UnsupportedSQLOperationException(unsupportedMessage));
        Class<?> rootComponentType = getRootComponentType(arrayValue.getClass());
        ShardingSpherePreconditions.checkState(int.class == rootComponentType || !rootComponentType.isPrimitive(), () -> new UnsupportedSQLOperationException(unsupportedMessage));
        int outerLength = Array.getLength(arrayValue);
        if (0 == outerLength) {
            ShardingSpherePreconditions.checkState(!arrayValue.getClass().getComponentType().isArray(), () -> new UnsupportedSQLOperationException(unsupportedMessage));
            return new int[0];
        }
        int dimensions = resolveDimensions(arrayValue, unsupportedMessage);
        int[] result = new int[dimensions];
        validateAndCollectDimensions(arrayValue, dimensions, 0, result, unsupportedMessage);
        return result;
    }
    
    private Class<?> getRootComponentType(final Class<?> arrayType) {
        Class<?> result = arrayType;
        while (result.isArray()) {
            result = result.getComponentType();
        }
        return result;
    }
    
    private int resolveDimensions(final Object arrayValue, final String unsupportedMessage) {
        int result = 0;
        Object current = arrayValue;
        while (null != current && current.getClass().isArray()) {
            result++;
            int length = Array.getLength(current);
            ShardingSpherePreconditions.checkState(length > 0, () -> new UnsupportedSQLOperationException(unsupportedMessage));
            current = Array.get(current, 0);
        }
        if (null == current) {
            Class<?> type = arrayValue.getClass();
            int declaredDimensions = 0;
            while (type.isArray()) {
                declaredDimensions++;
                type = type.getComponentType();
            }
            return Math.max(result, declaredDimensions);
        }
        return result;
    }
    
    private void validateAndCollectDimensions(final Object current, final int dimensions, final int depth, final int[] dimensionLengths, final String unsupportedMessage) {
        ShardingSpherePreconditions.checkState(null != current && current.getClass().isArray(), () -> new UnsupportedSQLOperationException(unsupportedMessage));
        int length = Array.getLength(current);
        ShardingSpherePreconditions.checkState(length > 0, () -> new UnsupportedSQLOperationException(unsupportedMessage));
        if (0 == dimensionLengths[depth]) {
            dimensionLengths[depth] = length;
        } else {
            ShardingSpherePreconditions.checkState(dimensionLengths[depth] == length, () -> new UnsupportedSQLOperationException(unsupportedMessage));
        }
        if (depth == dimensions - 1) {
            validateLeafElements(current, unsupportedMessage);
            return;
        }
        for (int i = 0; i < length; i++) {
            validateAndCollectDimensions(Array.get(current, i), dimensions, depth + 1, dimensionLengths, unsupportedMessage);
        }
    }
    
    private void validateLeafElements(final Object leafArray, final String unsupportedMessage) {
        if (leafArray instanceof int[]) {
            return;
        }
        Object[] elements = (Object[]) leafArray;
        for (Object each : elements) {
            if (null != each) {
                convertToExactInt(each, unsupportedMessage);
            }
        }
    }
    
    private int convertToExactInt(final Object element, final String unsupportedMessage) {
        if (isExactIntUpToInteger(element)) {
            return ((Number) element).intValue();
        }
        if (element instanceof Long || element instanceof AtomicLong) {
            long value = ((Number) element).longValue();
            ShardingSpherePreconditions.checkState(value >= Integer.MIN_VALUE && value <= Integer.MAX_VALUE, () -> new UnsupportedSQLOperationException(unsupportedMessage));
            return (int) value;
        }
        if (element instanceof BigInteger) {
            return convertBigIntegerToExactInt((BigInteger) element, unsupportedMessage);
        }
        if (element instanceof BigDecimal) {
            return convertBigDecimalToExactInt((BigDecimal) element, unsupportedMessage);
        }
        if (element instanceof Float || element instanceof Double) {
            return convertFloatingPointToExactInt(((Number) element).doubleValue(), unsupportedMessage);
        }
        throw new UnsupportedSQLOperationException(unsupportedMessage);
    }
    
    private boolean isExactIntUpToInteger(final Object element) {
        return element instanceof Byte || element instanceof Short || element instanceof Integer || element instanceof AtomicInteger;
    }
    
    private int convertBigIntegerToExactInt(final BigInteger value, final String unsupportedMessage) {
        try {
            return value.intValueExact();
        } catch (final ArithmeticException ex) {
            throw new UnsupportedSQLOperationException(unsupportedMessage);
        }
    }
    
    private int convertBigDecimalToExactInt(final BigDecimal value, final String unsupportedMessage) {
        try {
            return value.intValueExact();
        } catch (final ArithmeticException ex) {
            throw new UnsupportedSQLOperationException(unsupportedMessage);
        }
    }
    
    private int convertFloatingPointToExactInt(final double value, final String unsupportedMessage) {
        ShardingSpherePreconditions.checkState(isExactIntDouble(value), () -> new UnsupportedSQLOperationException(unsupportedMessage));
        return (int) value;
    }
    
    private boolean isExactIntDouble(final double value) {
        return Double.isFinite(value) && value >= Integer.MIN_VALUE && value <= Integer.MAX_VALUE && Math.rint(value) == value;
    }
    
    private int calculateElementsLength(final Object current, final int dimensions, final int depth) {
        if (depth == dimensions - 1) {
            if (current instanceof int[]) {
                return ((int[]) current).length * (Integer.BYTES + Integer.BYTES);
            }
            Object[] elements = (Object[]) current;
            int result = 0;
            for (Object each : elements) {
                result += null == each ? Integer.BYTES : Integer.BYTES + Integer.BYTES;
            }
            return result;
        }
        int length = Array.getLength(current);
        int result = 0;
        for (int i = 0; i < length; i++) {
            result += calculateElementsLength(Array.get(current, i), dimensions, depth + 1);
        }
        return result;
    }
    
    @Override
    public Object read(final PostgreSQLPacketPayload payload, final int parameterValueLength) {
        byte[] bytes = new byte[parameterValueLength];
        payload.getByteBuf().readBytes(bytes);
        return ARRAY_PARAMETER_DECODER.decodeInt4Array(bytes, '{' != bytes[0]);
    }
    
    @Override
    public void write(final PostgreSQLPacketPayload payload, final Object value) {
        Object arrayValue = unwrapArray(value);
        if (arrayValue instanceof int[]) {
            int[] elements = (int[]) arrayValue;
            if (0 == elements.length) {
                writeEmptyHeader(payload);
                return;
            }
            int[] lowerBounds = extractLowerBounds(value, 1, "PostgreSQLInt4ArrayBinaryProtocolValue.write()");
            writeHeader(payload, false, new int[]{elements.length}, lowerBounds);
            for (int each : elements) {
                payload.writeInt4(Integer.BYTES);
                payload.writeInt4(each);
            }
            return;
        }
        int[] dimensionLengths = resolveDimensionLengths(arrayValue, "PostgreSQLInt4ArrayBinaryProtocolValue.write()");
        if (0 == dimensionLengths.length) {
            writeEmptyHeader(payload);
            return;
        }
        int[] lowerBounds = extractLowerBounds(value, dimensionLengths.length, "PostgreSQLInt4ArrayBinaryProtocolValue.write()");
        writeHeader(payload, hasNullElement(arrayValue, dimensionLengths.length, 0), dimensionLengths, lowerBounds);
        writeElements(payload, arrayValue, dimensionLengths.length, 0);
    }
    
    private void writeEmptyHeader(final PostgreSQLPacketPayload payload) {
        payload.writeInt4(0);
        payload.writeInt4(0);
        payload.writeInt4(PostgreSQLBinaryColumnType.INT4.getValue());
    }
    
    private void writeHeader(final PostgreSQLPacketPayload payload, final boolean hasNull, final int[] dimensionLengths, final int[] lowerBounds) {
        payload.writeInt4(dimensionLengths.length);
        payload.writeInt4(hasNull ? 1 : 0);
        payload.writeInt4(PostgreSQLBinaryColumnType.INT4.getValue());
        for (int i = 0; i < dimensionLengths.length; i++) {
            payload.writeInt4(dimensionLengths[i]);
            payload.writeInt4(lowerBounds[i]);
        }
    }
    
    private boolean hasNullElement(final Object current, final int dimensions, final int depth) {
        if (depth == dimensions - 1) {
            if (current instanceof int[]) {
                return false;
            }
            for (Object each : (Object[]) current) {
                if (null == each) {
                    return true;
                }
            }
            return false;
        }
        int length = Array.getLength(current);
        for (int i = 0; i < length; i++) {
            if (hasNullElement(Array.get(current, i), dimensions, depth + 1)) {
                return true;
            }
        }
        return false;
    }
    
    private void writeElements(final PostgreSQLPacketPayload payload, final Object current, final int dimensions, final int depth) {
        if (depth == dimensions - 1) {
            if (current instanceof int[]) {
                for (int each : (int[]) current) {
                    payload.writeInt4(Integer.BYTES);
                    payload.writeInt4(each);
                }
                return;
            }
            for (Object each : (Object[]) current) {
                if (null == each) {
                    payload.writeInt4(NULL_ELEMENT_LENGTH);
                } else {
                    payload.writeInt4(Integer.BYTES);
                    payload.writeInt4(convertToExactInt(each, "PostgreSQLInt4ArrayBinaryProtocolValue.write()"));
                }
            }
            return;
        }
        int length = Array.getLength(current);
        for (int i = 0; i < length; i++) {
            writeElements(payload, Array.get(current, i), dimensions, depth + 1);
        }
    }
}
