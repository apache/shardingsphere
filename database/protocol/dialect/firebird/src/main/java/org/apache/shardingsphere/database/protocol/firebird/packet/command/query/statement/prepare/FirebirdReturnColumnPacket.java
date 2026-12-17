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

package org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.prepare;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.database.exception.core.exception.protocol.DatabaseProtocolException;
import org.apache.shardingsphere.database.protocol.firebird.packet.FirebirdPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.FirebirdBinaryColumnType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.info.type.sql.FirebirdSQLInfoPacketType;
import org.apache.shardingsphere.database.protocol.firebird.payload.FirebirdPacketPayload;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereColumn;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.firebirdsql.gds.ISCConstants;

import java.sql.Types;
import java.util.Collection;
import java.util.Optional;

/**
 * Firebird return column packet.
 */
@RequiredArgsConstructor
@AllArgsConstructor
public final class FirebirdReturnColumnPacket extends FirebirdPacket {
    
    private final Collection<FirebirdSQLInfoPacketType> requestedItems;
    
    private final int index;
    
    private final ShardingSphereTable table;
    
    private final ShardingSphereColumn column;
    
    private final String tableAlias;
    
    private final String columnAlias;
    
    private final String owner;
    
    private final Integer columnLength;
    
    private final boolean blobColumn;
    
    private final Integer blobSubType;
    
    @Getter
    private int scale;
    
    /**
     * Find column length.
     *
     * @return column length, or empty if the column has no known length
     */
    @HighFrequencyInvocation
    public Optional<Integer> findColumnLength() {
        return Optional.ofNullable(columnLength);
    }
    
    /**
     * Find BLOB sub type.
     *
     * @return BLOB sub type, or empty if the column is not a BLOB column with a known sub type
     */
    @HighFrequencyInvocation
    public Optional<Integer> findBlobSubType() {
        return Optional.ofNullable(blobSubType);
    }
    
    /**
     * Get column type.
     *
     * @return column type
     */
    @HighFrequencyInvocation
    public FirebirdBinaryColumnType getColumnType() {
        return blobColumn ? FirebirdBinaryColumnType.BLOB : FirebirdBinaryColumnType.valueOfJDBCType(column.getDataType());
    }
    
    /**
     * Get the Firebird storage type for the column.
     *
     * @return storage type
     */
    @HighFrequencyInvocation
    public FirebirdBinaryColumnType getStorageType() {
        FirebirdBinaryColumnType type = getColumnType();
        if (null == columnLength || FirebirdBinaryColumnType.NUMERIC != type && FirebirdBinaryColumnType.DECIMAL != type) {
            return type;
        }
        if (columnLength < 5 && FirebirdBinaryColumnType.NUMERIC == type) {
            return FirebirdBinaryColumnType.SHORT;
        }
        if (columnLength <= 9) {
            return FirebirdBinaryColumnType.LONG;
        }
        return columnLength <= 18 ? FirebirdBinaryColumnType.INT64 : FirebirdBinaryColumnType.INT128;
    }
    
    @Override
    @HighFrequencyInvocation
    protected void write(final FirebirdPacketPayload payload) {
        FirebirdBinaryColumnType columnType = getColumnType();
        for (FirebirdSQLInfoPacketType requestedItem : requestedItems) {
            switch (requestedItem) {
                case SQLDA_SEQ:
                    FirebirdPrepareStatementReturnPacket.writeInt(FirebirdSQLInfoPacketType.SQLDA_SEQ, index, payload);
                    break;
                case TYPE:
                    FirebirdPrepareStatementReturnPacket.writeInt(FirebirdSQLInfoPacketType.TYPE, getStorageType().getValue() + 1, payload);
                    break;
                case SUB_TYPE:
                    FirebirdPrepareStatementReturnPacket.writeInt(FirebirdSQLInfoPacketType.SUB_TYPE, getSubType(columnType), payload);
                    break;
                case SCALE:
                    FirebirdPrepareStatementReturnPacket.writeInt(FirebirdSQLInfoPacketType.SCALE, -scale, payload);
                    break;
                case LENGTH:
                    FirebirdPrepareStatementReturnPacket.writeInt(FirebirdSQLInfoPacketType.LENGTH, getLength(getStorageType()), payload);
                    break;
                case FIELD:
                    FirebirdPrepareStatementReturnPacket.writeString(FirebirdSQLInfoPacketType.FIELD, column.getName(), payload);
                    break;
                case ALIAS:
                    FirebirdPrepareStatementReturnPacket.writeString(FirebirdSQLInfoPacketType.ALIAS, columnAlias, payload);
                    break;
                case RELATION:
                    FirebirdPrepareStatementReturnPacket.writeString(FirebirdSQLInfoPacketType.RELATION, table.getName(), payload);
                    break;
                case RELATION_ALIAS:
                    FirebirdPrepareStatementReturnPacket.writeString(FirebirdSQLInfoPacketType.RELATION_ALIAS, tableAlias, payload);
                    break;
                case OWNER:
                    FirebirdPrepareStatementReturnPacket.writeString(FirebirdSQLInfoPacketType.OWNER, owner, payload);
                    break;
                case DESCRIBE_END:
                    FirebirdPrepareStatementReturnPacket.writeCode(FirebirdSQLInfoPacketType.DESCRIBE_END, payload);
                    break;
                default:
                    throw new DatabaseProtocolException("Unknown statement info request type %d", requestedItem);
            }
        }
    }
    
    private int getSubType(final FirebirdBinaryColumnType columnType) {
        if (FirebirdBinaryColumnType.BLOB == columnType) {
            return null == blobSubType ? columnType.getSubtype() : blobSubType;
        }
        return isOctetsColumn() ? ISCConstants.CS_BINARY : columnType.getSubtype();
    }
    
    private int getLength(final FirebirdBinaryColumnType type) {
        if (null == columnLength) {
            return type.getLength();
        }
        return FirebirdBinaryColumnType.VARYING == type || FirebirdBinaryColumnType.LEGACY_VARYING == type || FirebirdBinaryColumnType.TEXT == type || FirebirdBinaryColumnType.LEGACY_TEXT == type
                ? columnLength
                : type.getLength();
    }
    
    /**
     * Check whether the JDBC column type uses the OCTETS character set.
     *
     * @return whether the column type is BINARY or VARBINARY
     */
    @HighFrequencyInvocation
    public boolean isOctetsColumn() {
        return Types.BINARY == column.getDataType() || Types.VARBINARY == column.getDataType();
    }
}
