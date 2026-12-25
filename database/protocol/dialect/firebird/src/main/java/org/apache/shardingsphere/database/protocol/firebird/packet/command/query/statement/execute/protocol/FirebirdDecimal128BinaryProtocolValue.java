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

package org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.execute.protocol;

import org.apache.shardingsphere.database.protocol.firebird.payload.FirebirdPacketPayload;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.firebirdsql.extern.decimal.Decimal128;
import org.firebirdsql.extern.decimal.OverflowHandling;

import java.math.BigDecimal;

/**
 * Binary protocol value for IEEE 754 decimal128 (DEC34) for Firebird.
 */
@HighFrequencyInvocation
public final class FirebirdDecimal128BinaryProtocolValue implements FirebirdBinaryProtocolValue {
    
    private static final int LENGTH = 16;
    
    @Override
    public Object read(final FirebirdPacketPayload payload) {
        byte[] bytes = new byte[LENGTH];
        payload.getByteBuf().readBytes(bytes);
        return Decimal128.parseBytes(bytes).toBigDecimal();
    }
    
    @Override
    public void write(final FirebirdPacketPayload payload, final Object value) {
        BigDecimal decimal = value instanceof BigDecimal ? (BigDecimal) value : new BigDecimal(value.toString());
        payload.getByteBuf().writeBytes(Decimal128.valueOf(decimal, OverflowHandling.THROW_EXCEPTION).toBytes());
    }
    
    @Override
    public int getLength(final FirebirdPacketPayload payload) {
        return LENGTH;
    }
}
