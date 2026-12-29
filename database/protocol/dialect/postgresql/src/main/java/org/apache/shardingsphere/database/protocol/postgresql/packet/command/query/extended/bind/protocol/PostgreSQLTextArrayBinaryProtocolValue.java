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

import lombok.extern.slf4j.Slf4j;
import org.apache.shardingsphere.database.protocol.postgresql.packet.command.query.extended.PostgreSQLBinaryColumnType;
import org.apache.shardingsphere.database.protocol.postgresql.payload.PostgreSQLPacketPayload;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.apache.shardingsphere.infra.exception.external.sql.type.wrapper.SQLWrapperException;
import org.apache.shardingsphere.infra.exception.generic.UnsupportedSQLOperationException;
import org.postgresql.jdbc.PgArray;
import org.postgresql.util.PGobject;

import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.sql.Array;
import java.sql.SQLException;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedList;

/**
 * Binary protocol value for text array for PostgreSQL.
 */
@Slf4j
public final class PostgreSQLTextArrayBinaryProtocolValue implements PostgreSQLBinaryProtocolValue {
    
    private static final int ARRAY_HEADER_LENGTH = 20;
    
    private static final int NULL_ELEMENT_LENGTH = -1;
    
    @Override
    @HighFrequencyInvocation
    public int getColumnLength(final PostgreSQLPacketPayload payload, final Object value) {
        return getEncodedLength(encodeElements(getElements(value), payload.getCharset()));
    }
    
    private int getEncodedLength(final byte[][] elements) {
        int result = 0 == elements.length ? 12 : ARRAY_HEADER_LENGTH;
        for (byte[] each : elements) {
            result = Math.addExact(result, Integer.BYTES);
            if (null != each) {
                result = Math.addExact(result, each.length);
            }
        }
        return result;
    }
    
    private byte[][] encodeElements(final Object[] elements, final Charset charset) {
        byte[][] result = new byte[elements.length][];
        for (int i = 0; i < elements.length; i++) {
            Object element = elements[i];
            ShardingSpherePreconditions.checkState(null == element || element instanceof String, () -> new UnsupportedSQLOperationException("Only text array elements are supported"));
            if (null != element) {
                result[i] = ((String) element).getBytes(charset);
            }
        }
        return result;
    }
    
    private Object[] getElements(final Object value) {
        try {
            Object result = value;
            if (value instanceof Array) {
                Array array = (Array) value;
                ShardingSpherePreconditions.checkState("text".equals(array.getBaseTypeName()), () -> new UnsupportedSQLOperationException("Only PostgreSQL text arrays are supported"));
                result = array.getArray();
            }
            ShardingSpherePreconditions.checkState(result instanceof Object[] && !result.getClass().getComponentType().isArray(),
                    () -> new UnsupportedSQLOperationException("Only one-dimensional text arrays are supported"));
            return (Object[]) result;
        } catch (final SQLException ex) {
            throw new SQLWrapperException(ex);
        }
    }
    
    @Override
    public Object read(final PostgreSQLPacketPayload payload, final int parameterValueLength) {
        if (ARRAY_HEADER_LENGTH == parameterValueLength) {
            return getTextArray(Collections.emptyList());
        }
        byte[] header = new byte[ARRAY_HEADER_LENGTH];
        payload.getByteBuf().readBytes(header);
        byte[] dataBytes = new byte[parameterValueLength - ARRAY_HEADER_LENGTH];
        payload.getByteBuf().readBytes(dataBytes);
        return getTextArray(extractArrayElements(dataBytes));
    }
    
    private Object getTextArray(final Collection<String> elements) {
        try {
            PGobject result = new PGobject();
            result.setType("text[]");
            result.setValue(getArrayString(elements));
            return result;
        } catch (final SQLException ex) {
            throw new SQLWrapperException(ex);
        }
    }
    
    private String getArrayString(final Collection<String> elements) {
        StringBuilder sb = new StringBuilder();
        sb.append("{");
        Iterator<String> iterator = elements.iterator();
        while (iterator.hasNext()) {
            String element = iterator.next();
            if (null == element) {
                sb.append("NULL");
            } else {
                sb.append("\"").append(getEscapedValue(element)).append("\"");
            }
            if (iterator.hasNext()) {
                sb.append(",");
            }
        }
        sb.append("}");
        return sb.toString();
    }
    
    private String getEscapedValue(final String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
    
    private Collection<String> extractArrayElements(final byte[] data) {
        ByteBuffer buffer = ByteBuffer.wrap(data);
        Collection<String> result = new LinkedList<>();
        while (buffer.remaining() > 0) {
            int length = buffer.getInt();
            if (NULL_ELEMENT_LENGTH == length) {
                result.add(null);
                continue;
            }
            if (buffer.remaining() < length) {
                log.warn("cannot read the complete data packet, remaining: {}, expected: {}", buffer.remaining(), length);
                break;
            }
            byte[] packetData = new byte[length];
            buffer.get(packetData);
            result.add(new String(packetData, StandardCharsets.UTF_8));
        }
        return result;
    }
    
    @Override
    @HighFrequencyInvocation
    public void writeWithLength(final PostgreSQLPacketPayload payload, final Object value) {
        writeArray(payload, value, true);
    }
    
    @Override
    @HighFrequencyInvocation
    public void write(final PostgreSQLPacketPayload payload, final Object value) {
        writeArray(payload, value, false);
    }
    
    private void writeArray(final PostgreSQLPacketPayload payload, final Object value, final boolean includeLength) {
        byte[][] elements = encodeElements(getElements(value), payload.getCharset());
        int lowerBound = getLowerBound(value, elements.length);
        if (includeLength) {
            payload.writeInt4(getEncodedLength(elements));
        }
        payload.writeInt4(0 == elements.length ? 0 : 1);
        payload.writeInt4(hasNullElement(elements) ? 1 : 0);
        payload.writeInt4(PostgreSQLBinaryColumnType.TEXT.getValue());
        if (0 == elements.length) {
            return;
        }
        payload.writeInt4(elements.length);
        payload.writeInt4(lowerBound);
        for (byte[] each : elements) {
            payload.writeInt4(null == each ? NULL_ELEMENT_LENGTH : each.length);
            if (null != each) {
                payload.writeBytes(each);
            }
        }
    }
    
    private int getLowerBound(final Object value, final int elementCount) {
        if (!(value instanceof PgArray) || 0 == elementCount) {
            return 1;
        }
        PgArray array = (PgArray) value;
        if (array.isBinary()) {
            return ByteBuffer.wrap(array.toBytes()).getInt(16);
        }
        String arrayText = array.toString();
        return '[' == arrayText.charAt(0) ? Integer.parseInt(arrayText.substring(1, arrayText.indexOf(':'))) : 1;
    }
    
    private boolean hasNullElement(final byte[][] elements) {
        for (byte[] each : elements) {
            if (null == each) {
                return true;
            }
        }
        return false;
    }
}
