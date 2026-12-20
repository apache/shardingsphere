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

import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.sql.Array;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Binary protocol value for int8 array for PostgreSQL.
 */
public final class PostgreSQLInt8ArrayBinaryProtocolValue implements PostgreSQLBinaryProtocolValue {
    
    private static final int EMPTY_ARRAY_HEADER_LENGTH = 12;
    
    private static final int ARRAY_HEADER_LENGTH = 20;
    
    private static final int ELEMENT_LENGTH_HEADER_SIZE = 4;
    
    private static final int ELEMENT_LENGTH = 8;
    
    private static final int NULL_ELEMENT_LENGTH = -1;
    
    private static final int DEFAULT_LOWER_BOUND = 1;
    
    private static final PostgreSQLArrayParameterDecoder ARRAY_PARAMETER_DECODER = new PostgreSQLArrayParameterDecoder();
    
    @Override
    public int getColumnLength(final PostgreSQLPacketPayload payload, final Object value) {
        Object target = unwrapArray(value);
        if (target instanceof long[]) {
            long[] elements = (long[]) target;
            if (0 == elements.length) {
                return EMPTY_ARRAY_HEADER_LENGTH;
            }
            extractLowerBound(value, elements.length, "PostgreSQLInt8ArrayBinaryProtocolValue.getColumnLength()");
            return ARRAY_HEADER_LENGTH + elements.length * (ELEMENT_LENGTH_HEADER_SIZE + ELEMENT_LENGTH);
        }
        if (target instanceof Object[]) {
            Object[] elements = (Object[]) target;
            checkElements(elements, "PostgreSQLInt8ArrayBinaryProtocolValue.getColumnLength()");
            if (0 == elements.length) {
                return EMPTY_ARRAY_HEADER_LENGTH;
            }
            extractLowerBound(value, elements.length, "PostgreSQLInt8ArrayBinaryProtocolValue.getColumnLength()");
            int result = ARRAY_HEADER_LENGTH;
            for (Object each : elements) {
                result += ELEMENT_LENGTH_HEADER_SIZE + (null == each ? 0 : ELEMENT_LENGTH);
            }
            return result;
        }
        throw new UnsupportedSQLOperationException("PostgreSQLInt8ArrayBinaryProtocolValue.getColumnLength()");
    }
    
    private Object unwrapArray(final Object value) {
        if (value instanceof Array) {
            try {
                return ((Array) value).getArray();
            } catch (final SQLException ex) {
                throw new SQLWrapperException(ex);
            }
        }
        return value;
    }
    
    private int extractLowerBound(final Object value, final int elementsLength, final String unsupportedMessage) {
        if (!(value instanceof PgArray)) {
            return DEFAULT_LOWER_BOUND;
        }
        PgArray pgArray = (PgArray) value;
        return pgArray.isBinary() ? extractBinaryLowerBound(pgArray.toBytes(), unsupportedMessage) : extractTextLowerBound(pgArray.toString(), elementsLength, unsupportedMessage);
    }
    
    private int extractBinaryLowerBound(final byte[] bytes, final String unsupportedMessage) {
        int dimensions = ByteBuffer.wrap(bytes, 0, 4).getInt();
        if (0 == dimensions) {
            return DEFAULT_LOWER_BOUND;
        }
        ShardingSpherePreconditions.checkState(1 == dimensions, () -> new UnsupportedSQLOperationException(unsupportedMessage));
        return ByteBuffer.wrap(bytes, 16, 4).getInt();
    }
    
    private int extractTextLowerBound(final String arrayText, final int elementsLength, final String unsupportedMessage) {
        if (arrayText.isEmpty() || '[' != arrayText.charAt(0)) {
            return DEFAULT_LOWER_BOUND;
        }
        int equalsIndex = arrayText.indexOf('=');
        ShardingSpherePreconditions.checkState(equalsIndex > 0, () -> new UnsupportedSQLOperationException(unsupportedMessage));
        int closeBracketIndex = arrayText.indexOf(']');
        ShardingSpherePreconditions.checkState(closeBracketIndex == equalsIndex - 1, () -> new UnsupportedSQLOperationException(unsupportedMessage));
        String bounds = arrayText.substring(1, closeBracketIndex);
        int colonIndex = bounds.indexOf(':');
        ShardingSpherePreconditions.checkState(colonIndex > 0 && colonIndex < bounds.length() - 1, () -> new UnsupportedSQLOperationException(unsupportedMessage));
        int result;
        int upperBound;
        try {
            result = Integer.parseInt(bounds.substring(0, colonIndex));
            upperBound = Integer.parseInt(bounds.substring(colonIndex + 1));
        } catch (final NumberFormatException ex) {
            throw new UnsupportedSQLOperationException(unsupportedMessage);
        }
        ShardingSpherePreconditions.checkState((long) upperBound - result + 1 == elementsLength, () -> new UnsupportedSQLOperationException(unsupportedMessage));
        return result;
    }
    
    private void checkElements(final Object[] elements, final String unsupportedMessage) {
        ShardingSpherePreconditions.checkState(!elements.getClass().getComponentType().isArray(), () -> new UnsupportedSQLOperationException(unsupportedMessage));
        for (Object each : elements) {
            if (null != each) {
                convertToExactLong(each, unsupportedMessage);
            }
        }
    }
    
    private long convertToExactLong(final Object element, final String unsupportedMessage) {
        if (isExactIntegerType(element)) {
            return ((Number) element).longValue();
        }
        if (element instanceof BigInteger) {
            BigInteger bigInt = (BigInteger) element;
            ShardingSpherePreconditions.checkState(bigInt.bitLength() <= 63, () -> new UnsupportedSQLOperationException(unsupportedMessage));
            return bigInt.longValue();
        }
        if (element instanceof BigDecimal) {
            return convertBigDecimalToExactLong((BigDecimal) element, unsupportedMessage);
        }
        if (element instanceof Float || element instanceof Double) {
            return convertFloatingPointToExactLong(((Number) element).doubleValue(), unsupportedMessage);
        }
        throw new UnsupportedSQLOperationException(unsupportedMessage);
    }
    
    private boolean isExactIntegerType(final Object element) {
        return element instanceof Byte || element instanceof Short || element instanceof Integer || element instanceof Long || element instanceof AtomicInteger || element instanceof AtomicLong;
    }
    
    private long convertBigDecimalToExactLong(final BigDecimal value, final String unsupportedMessage) {
        try {
            return value.longValueExact();
        } catch (final ArithmeticException ex) {
            throw new UnsupportedSQLOperationException(unsupportedMessage);
        }
    }
    
    private long convertFloatingPointToExactLong(final double value, final String unsupportedMessage) {
        ShardingSpherePreconditions.checkState(isExactLongDouble(value), () -> new UnsupportedSQLOperationException(unsupportedMessage));
        return (long) value;
    }
    
    private boolean isExactLongDouble(final double value) {
        return Double.isFinite(value) && value >= -0x1.0p63 && value < 0x1.0p63 && Math.rint(value) == value;
    }
    
    @Override
    public Object read(final PostgreSQLPacketPayload payload, final int parameterValueLength) {
        byte[] bytes = new byte[parameterValueLength];
        payload.getByteBuf().readBytes(bytes);
        return ARRAY_PARAMETER_DECODER.decodeInt8Array(bytes, '{' != bytes[0]);
    }
    
    @Override
    public void write(final PostgreSQLPacketPayload payload, final Object value) {
        Object target = unwrapArray(value);
        if (target instanceof long[]) {
            long[] elements = (long[]) target;
            if (0 == elements.length) {
                writeEmptyHeader(payload);
                return;
            }
            int lowerBound = extractLowerBound(value, elements.length, "PostgreSQLInt8ArrayBinaryProtocolValue.write()");
            writeHeader(payload, false, elements.length, lowerBound);
            for (long each : elements) {
                payload.writeInt4(ELEMENT_LENGTH);
                payload.writeInt8(each);
            }
            return;
        }
        if (target instanceof Object[]) {
            Object[] elements = (Object[]) target;
            checkElements(elements, "PostgreSQLInt8ArrayBinaryProtocolValue.write()");
            if (0 == elements.length) {
                writeEmptyHeader(payload);
                return;
            }
            int lowerBound = extractLowerBound(value, elements.length, "PostgreSQLInt8ArrayBinaryProtocolValue.write()");
            writeHeader(payload, hasNullElement(elements), elements.length, lowerBound);
            for (Object each : elements) {
                if (null == each) {
                    payload.writeInt4(NULL_ELEMENT_LENGTH);
                    continue;
                }
                payload.writeInt4(ELEMENT_LENGTH);
                payload.writeInt8(convertToExactLong(each, "PostgreSQLInt8ArrayBinaryProtocolValue.write()"));
            }
            return;
        }
        throw new UnsupportedSQLOperationException("PostgreSQLInt8ArrayBinaryProtocolValue.write()");
    }
    
    private void writeEmptyHeader(final PostgreSQLPacketPayload payload) {
        payload.writeInt4(0);
        payload.writeInt4(0);
        payload.writeInt4(PostgreSQLBinaryColumnType.INT8.getValue());
    }
    
    private void writeHeader(final PostgreSQLPacketPayload payload, final boolean hasNull, final int length, final int lowerBound) {
        payload.writeInt4(1);
        payload.writeInt4(hasNull ? 1 : 0);
        payload.writeInt4(PostgreSQLBinaryColumnType.INT8.getValue());
        payload.writeInt4(length);
        payload.writeInt4(lowerBound);
    }
    
    private boolean hasNullElement(final Object[] elements) {
        for (Object each : elements) {
            if (null == each) {
                return true;
            }
        }
        return false;
    }
}
