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

import java.sql.Array;
import java.sql.SQLException;

/**
 * Binary protocol value for int8 array for PostgreSQL.
 */
public final class PostgreSQLInt8ArrayBinaryProtocolValue implements PostgreSQLBinaryProtocolValue {
    
    private static final int ARRAY_HEADER_LENGTH = 20;
    
    private static final int ELEMENT_LENGTH_HEADER_SIZE = 4;
    
    private static final int ELEMENT_LENGTH = 8;
    
    private static final int NULL_ELEMENT_LENGTH = -1;
    
    private static final PostgreSQLArrayParameterDecoder ARRAY_PARAMETER_DECODER = new PostgreSQLArrayParameterDecoder();
    
    @Override
    public int getColumnLength(final PostgreSQLPacketPayload payload, final Object value) {
        Object target = unwrapArray(value);
        if (target instanceof long[]) {
            return ARRAY_HEADER_LENGTH + ((long[]) target).length * (ELEMENT_LENGTH_HEADER_SIZE + ELEMENT_LENGTH);
        }
        if (target instanceof Object[]) {
            Object[] elements = (Object[]) target;
            checkElements(elements, "PostgreSQLInt8ArrayBinaryProtocolValue.getColumnLength()");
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
    
    private void checkElements(final Object[] elements, final String unsupportedMessage) {
        for (Object each : elements) {
            ShardingSpherePreconditions.checkState(null == each || each instanceof Number, () -> new UnsupportedSQLOperationException(unsupportedMessage));
        }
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
            writeHeader(payload, false, elements.length);
            for (long each : elements) {
                payload.writeInt4(ELEMENT_LENGTH);
                payload.writeInt8(each);
            }
            return;
        }
        if (target instanceof Object[]) {
            Object[] elements = (Object[]) target;
            checkElements(elements, "PostgreSQLInt8ArrayBinaryProtocolValue.write()");
            writeHeader(payload, hasNullElement(elements), elements.length);
            for (Object each : elements) {
                if (null == each) {
                    payload.writeInt4(NULL_ELEMENT_LENGTH);
                    continue;
                }
                payload.writeInt4(ELEMENT_LENGTH);
                payload.writeInt8(((Number) each).longValue());
            }
            return;
        }
        throw new UnsupportedSQLOperationException("PostgreSQLInt8ArrayBinaryProtocolValue.write()");
    }
    
    private void writeHeader(final PostgreSQLPacketPayload payload, final boolean hasNull, final int length) {
        payload.writeInt4(1);
        payload.writeInt4(hasNull ? 1 : 0);
        payload.writeInt4(PostgreSQLBinaryColumnType.INT8.getValue());
        payload.writeInt4(length);
        payload.writeInt4(1);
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
