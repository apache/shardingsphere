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

package org.apache.shardingsphere.proxy.frontend.postgresql.command.query;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.shardingsphere.database.protocol.postgresql.constant.PostgreSQLValueFormat;
import org.apache.shardingsphere.database.protocol.postgresql.packet.command.query.PostgreSQLColumnDescription;
import org.apache.shardingsphere.database.protocol.postgresql.packet.command.query.extended.PostgreSQLBinaryColumnType;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.proxy.backend.postgresql.response.header.query.PostgreSQLQueryHeaderBuilder;
import org.apache.shardingsphere.proxy.backend.response.header.query.QueryHeader;

/**
 * PostgreSQL column description builder.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class PostgreSQLColumnDescriptionBuilder {
    
    /**
     * Build a column description.
     *
     * @param queryHeader query header
     * @param columnIndex column index
     * @param valueFormat value format
     * @return column description
     */
    @HighFrequencyInvocation
    public static PostgreSQLColumnDescription build(final QueryHeader queryHeader, final int columnIndex, final PostgreSQLValueFormat valueFormat) {
        Integer typeOID = (Integer) queryHeader.getProtocolAttributes().get(PostgreSQLQueryHeaderBuilder.TYPE_OID);
        return PostgreSQLValueFormat.TEXT == valueFormat && null != typeOID
                ? new PostgreSQLColumnDescription(queryHeader.getColumnLabel(), columnIndex, typeOID, -1, valueFormat.getCode())
                : new PostgreSQLColumnDescription(queryHeader.getColumnLabel(), columnIndex, queryHeader.getColumnType(), getTypeLength(queryHeader.getColumnType(), queryHeader.getColumnTypeName()),
                        queryHeader.getColumnTypeName(), valueFormat.getCode());
    }
    
    /**
     * Get the protocol storage length for a mapped JDBC type.
     *
     * @param jdbcType JDBC column type
     * @param typeName database column type name, or an empty string when unavailable
     * @return type length in bytes, or -1 for a variable-length type
     */
    @HighFrequencyInvocation
    public static int getTypeLength(final int jdbcType, final String typeName) {
        switch (PostgreSQLBinaryColumnType.valueOfJDBCType(jdbcType, typeName)) {
            case BOOL:
            case CHAR:
                return 1;
            case INT2:
                return 2;
            case INT4:
            case FLOAT4:
            case DATE:
                return 4;
            case INT8:
            case FLOAT8:
            case TIME:
            case TIMESTAMP:
                return 8;
            case UUID:
                return 16;
            default:
                return -1;
        }
    }
}
