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

package org.apache.shardingsphere.proxy.frontend.firebird.command.query.statement.prepare;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.database.connector.core.metadata.database.enums.QuoteCharacter;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.jspecify.annotations.Nullable;

import java.sql.Types;

/**
 * Column descriptor for Firebird.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
@Getter(AccessLevel.PACKAGE)
final class FirebirdColumnDescriptor {
    
    static final int BINARY_BLOB_SUBTYPE = 0;
    
    static final int TEXT_BLOB_SUBTYPE = 1;
    
    private static final int MAX_COLUMN_TEXT_LENGTH = 32765;
    
    private static final int MAX_CONCATENATION_TEXT_LENGTH = 65533;
    
    @Nullable
    private final ShardingSphereTable table;
    
    @Nullable
    private final IdentifierValue tableAlias;
    
    private final String columnName;
    
    @Nullable
    private final IdentifierValue label;
    
    private final int dataType;
    
    private final int textLength;
    
    private final int blobSubtype;
    
    FirebirdColumnDescriptor(final String columnName, final int dataType) {
        this(columnName, dataType, getTextLength(dataType));
    }
    
    FirebirdColumnDescriptor(final String columnName, final int dataType, final int textLength) {
        this(null, null, columnName, null, dataType, textLength, TEXT_BLOB_SUBTYPE);
    }
    
    static int getTextLength(final int dataType) {
        switch (dataType) {
            case Types.NULL:
                return 0;
            case Types.BOOLEAN:
                return 5;
            case Types.TINYINT:
            case Types.SMALLINT:
                return 6;
            case Types.DATE:
                return 10;
            case Types.INTEGER:
                return 11;
            case Types.TIME:
                return 13;
            case Types.FLOAT:
            case Types.REAL:
                return 15;
            case Types.BIGINT:
                return 20;
            case Types.DOUBLE:
                return 24;
            case Types.TIMESTAMP:
                return 25;
            case Types.TIME_WITH_TIMEZONE:
                return 46;
            case Types.NUMERIC:
            case Types.DECIMAL:
                return 47;
            case Types.TIMESTAMP_WITH_TIMEZONE:
                return 58;
            default:
                return MAX_COLUMN_TEXT_LENGTH;
        }
    }
    
    String getColumnLabel() {
        return null == label ? columnName : label.getValue();
    }
    
    boolean isBlob() {
        return isBlobType(dataType);
    }
    
    private static boolean isBlobType(final int dataType) {
        return Types.BLOB == dataType || Types.LONGVARCHAR == dataType || Types.LONGVARBINARY == dataType;
    }
    
    FirebirdColumnDescriptor withName(final String name) {
        return new FirebirdColumnDescriptor(null, null, name, null, dataType, textLength, blobSubtype);
    }
    
    FirebirdColumnDescriptor withTableAlias(final IdentifierValue newTableAlias) {
        return new FirebirdColumnDescriptor(table, newTableAlias, columnName, label, dataType, textLength, blobSubtype);
    }
    
    FirebirdColumnDescriptor withLabel(@Nullable final IdentifierValue newLabel) {
        return new FirebirdColumnDescriptor(table, tableAlias, columnName, newLabel, dataType, textLength, blobSubtype);
    }
    
    FirebirdColumnDescriptor withMetaDataLabel() {
        return null != table && null != label && QuoteCharacter.NONE == label.getQuoteCharacter() && label.getValue().equalsIgnoreCase(columnName)
                ? withLabel(new IdentifierValue(columnName, QuoteCharacter.QUOTE))
                : this;
    }
    
    FirebirdColumnDescriptor merge(final FirebirdColumnDescriptor other) {
        if (Types.NULL == other.dataType) {
            return this;
        }
        if (Types.NULL == dataType) {
            return other.withLabel(label);
        }
        int mergedDataType = getCommonDataType(other.dataType);
        FirebirdColumnDescriptor origin = mergedDataType != dataType && mergedDataType == other.dataType ? other : this;
        return new FirebirdColumnDescriptor(origin.table, origin.tableAlias, origin.columnName, label, mergedDataType, Math.max(textLength, other.textLength), getCommonBlobSubtype(other));
    }
    
    private int getCommonDataType(final int otherDataType) {
        if (dataType == otherDataType) {
            return dataType;
        }
        if (isBlobType(dataType) || isBlobType(otherDataType)) {
            return Types.BLOB;
        }
        int precedence = getNumericTypePrecedence(dataType);
        int otherPrecedence = getNumericTypePrecedence(otherDataType);
        if (precedence > 0 && otherPrecedence > 0) {
            return precedence >= otherPrecedence ? dataType : otherDataType;
        }
        if (isTimeType(dataType) && isTimeType(otherDataType)) {
            return Types.TIME_WITH_TIMEZONE;
        }
        return isTimestampType(dataType) && isTimestampType(otherDataType) ? Types.TIMESTAMP_WITH_TIMEZONE : getVaryingDataType(otherDataType);
    }
    
    private static int getNumericTypePrecedence(final int dataType) {
        switch (dataType) {
            case Types.TINYINT:
            case Types.SMALLINT:
                return 1;
            case Types.INTEGER:
                return 2;
            case Types.BIGINT:
                return 3;
            case Types.NUMERIC:
            case Types.DECIMAL:
                return 4;
            case Types.FLOAT:
            case Types.REAL:
                return 5;
            case Types.DOUBLE:
                return 6;
            default:
                return 0;
        }
    }
    
    private static boolean isTimeType(final int dataType) {
        return Types.TIME == dataType || Types.TIME_WITH_TIMEZONE == dataType;
    }
    
    private static boolean isTimestampType(final int dataType) {
        return Types.TIMESTAMP == dataType || Types.TIMESTAMP_WITH_TIMEZONE == dataType;
    }
    
    private int getVaryingDataType(final int otherDataType) {
        return isBinaryType(dataType) || isBinaryType(otherDataType) ? Types.VARBINARY : Types.VARCHAR;
    }
    
    private static boolean isBinaryType(final int dataType) {
        return Types.BINARY == dataType || Types.VARBINARY == dataType;
    }
    
    private int getCommonBlobSubtype(final FirebirdColumnDescriptor other) {
        return BINARY_BLOB_SUBTYPE == other.blobSubtype ? BINARY_BLOB_SUBTYPE : blobSubtype;
    }
    
    FirebirdColumnDescriptor toText(final String name) {
        return new FirebirdColumnDescriptor(null, null, name, null, isBlob() ? dataType : getVaryingDataType(dataType), textLength, blobSubtype);
    }
    
    FirebirdColumnDescriptor concatenate(final FirebirdColumnDescriptor other, final String name) {
        int concatenatedDataType = isBlobType(dataType) || isBlobType(other.dataType) ? Types.BLOB : getVaryingDataType(other.dataType);
        return new FirebirdColumnDescriptor(null, null, name, null, concatenatedDataType, Math.min(MAX_CONCATENATION_TEXT_LENGTH, textLength + other.textLength), getCommonBlobSubtype(other));
    }
}
