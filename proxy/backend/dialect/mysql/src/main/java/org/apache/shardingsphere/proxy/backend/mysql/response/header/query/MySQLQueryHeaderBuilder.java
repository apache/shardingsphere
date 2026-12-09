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

package org.apache.shardingsphere.proxy.backend.mysql.response.header.query;

import com.mysql.cj.conf.PropertyKey;
import com.mysql.cj.jdbc.JdbcConnection;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.connector.core.type.DatabaseTypeFactory;
import org.apache.shardingsphere.database.protocol.mysql.constant.MySQLBinaryColumnType;
import org.apache.shardingsphere.driver.jdbc.core.resultset.ShardingSphereResultSetMetaData;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.QueryResult;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereColumn;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.proxy.backend.context.ProxyContext;
import org.apache.shardingsphere.proxy.backend.mysql.connector.jdbc.MySQLYearQueryResult;
import org.apache.shardingsphere.proxy.backend.response.header.query.QueryHeader;
import org.apache.shardingsphere.proxy.backend.response.header.query.QueryHeaderBuilder;
import org.apache.shardingsphere.sqlfederation.rule.SQLFederationRule;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Collection;
import java.util.Optional;

/**
 * Query header builder for MySQL.
 */
public final class MySQLQueryHeaderBuilder implements QueryHeaderBuilder {
    
    public static final String COLUMN_TYPE = "columnType";
    
    public static final String DECIMALS = "decimals";
    
    public static final String TIMESTAMP_INSTANT = "timestampInstant";
    
    @Override
    @HighFrequencyInvocation
    public QueryHeader build(final ShardingSphereResultSetMetaData resultSetMetaData, final ShardingSphereDatabase database, final String columnName, final String columnLabel,
                             final int columnIndex) throws SQLException {
        String schemaName = null == database ? "" : database.getName();
        String tableName = resultSetMetaData.getTableName(columnIndex);
        boolean primaryKey = isPrimaryKey(database, schemaName, tableName, columnName, resultSetMetaData, columnIndex);
        int columnType = resultSetMetaData.getColumnType(columnIndex);
        String columnTypeName = resultSetMetaData.getColumnTypeName(columnIndex);
        int columnLength = resultSetMetaData.getColumnDisplaySize(columnIndex);
        int decimals = getDecimals(resultSetMetaData.getScale(columnIndex), columnType, columnLength);
        boolean signed = resultSetMetaData.isSigned(columnIndex);
        boolean notNull = ResultSetMetaData.columnNoNulls == resultSetMetaData.isNullable(columnIndex);
        boolean autoIncrement = resultSetMetaData.isAutoIncrement(columnIndex);
        return new QueryHeader(schemaName, tableName, columnLabel, columnName, columnType, columnTypeName, columnLength, decimals, signed, primaryKey, notNull, autoIncrement);
    }
    
    private boolean isPrimaryKey(final ShardingSphereDatabase database, final String schemaName, final String tableName, final String columnName,
                                 final ShardingSphereResultSetMetaData resultSetMetaData, final int columnIndex) throws SQLException {
        if (null == database || null == tableName) {
            return false;
        }
        ShardingSphereSchema schema = database.getSchema(schemaName);
        return isPrimaryKey(schema, tableName, columnName) || isPrimaryKey(schema, tableName, resultSetMetaData.getColumnName(columnIndex));
    }
    
    private boolean isPrimaryKey(final ShardingSphereSchema schema, final String tableName, final String columnName) {
        return null != schema && null != columnName
                && Optional.ofNullable(schema.getTable(tableName)).map(optional -> optional.getColumn(columnName)).map(ShardingSphereColumn::isPrimaryKey).orElse(false);
    }
    
    private int getDecimals(final int decimals, final int columnType, final int columnLength) {
        if (Types.TIME != columnType || 0 != decimals) {
            return decimals;
        }
        int result = columnLength - 11;
        return result >= 1 && result <= 6 ? result : decimals;
    }
    
    @Override
    @HighFrequencyInvocation
    public void appendProtocolAttributes(final Collection<QueryHeader> queryHeaders, final ResultSet resultSet) throws SQLException {
        boolean federationEnabled =
                ProxyContext.getInstance().getContextManager().getMetaDataContexts().getMetaData().getGlobalRuleMetaData().getSingleRule(SQLFederationRule.class).isSqlFederationEnabled();
        for (QueryHeader each : queryHeaders) {
            if (isTimestamp(each)) {
                appendTimestampInstant(queryHeaders, resultSet);
                break;
            }
        }
        if (federationEnabled) {
            return;
        }
        DatabaseType storageType = null;
        for (QueryHeader each : queryHeaders) {
            if (Types.TIMESTAMP != each.getColumnType()) {
                continue;
            }
            boolean datetime = "DATETIME".equalsIgnoreCase(each.getColumnTypeName());
            if (!datetime && (0 != each.getDecimals() || !"TIMESTAMP".equalsIgnoreCase(each.getColumnTypeName()))) {
                continue;
            }
            if (null == storageType) {
                storageType = DatabaseTypeFactory.get(resultSet.getStatement().getConnection().getMetaData());
            }
            if ("MySQL".equals(storageType.getType())) {
                if (datetime) {
                    each.getProtocolAttributes().put(COLUMN_TYPE, MySQLBinaryColumnType.DATETIME);
                }
                appendTemporalPrecision(each);
            }
        }
    }
    
    private boolean isTimestamp(final QueryHeader queryHeader) {
        return Types.TIMESTAMP == queryHeader.getColumnType() && "TIMESTAMP".equalsIgnoreCase(queryHeader.getColumnTypeName());
    }
    
    private void appendTimestampInstant(final Collection<QueryHeader> queryHeaders, final ResultSet resultSet) throws SQLException {
        Connection connection = resultSet.getStatement().getConnection();
        if (!isTimestampInstantPreserved(connection)) {
            return;
        }
        for (QueryHeader each : queryHeaders) {
            if (isTimestamp(each)) {
                each.getProtocolAttributes().put(TIMESTAMP_INSTANT, true);
            }
        }
    }
    
    /**
     * Check whether the driver preserves TIMESTAMP instants using UTC or the server time zone.
     *
     * @param connection backend connection
     * @return whether TIMESTAMP instants are preserved without using the JVM default time zone
     * @throws SQLException if the connection wrapper cannot be inspected or unwrapped
     */
    @HighFrequencyInvocation
    public static boolean isTimestampInstantPreserved(final Connection connection) throws SQLException {
        if (!PreserveInstantsSupport.SUPPORTED || !connection.isWrapperFor(JdbcConnection.class)) {
            return false;
        }
        JdbcConnection jdbcConnection = connection.unwrap(JdbcConnection.class);
        if (!jdbcConnection.getPropertySet().getBooleanProperty(PropertyKey.preserveInstants).getValue()) {
            return false;
        }
        String connectionTimeZone = jdbcConnection.getPropertySet().getStringProperty(PropertyKey.connectionTimeZone).getValue();
        return "UTC".equals(connectionTimeZone) || "SERVER".equals(connectionTimeZone);
    }
    
    /**
     * Append fractional precision for native MySQL DATETIME and TIMESTAMP headers.
     *
     * @param queryHeader native MySQL temporal query header
     */
    @HighFrequencyInvocation
    public static void appendTemporalPrecision(final QueryHeader queryHeader) {
        if (0 != queryHeader.getDecimals() || 19 == queryHeader.getColumnLength()) {
            return;
        }
        queryHeader.getProtocolAttributes().put(DECIMALS, queryHeader.getColumnLength() - 20);
    }
    
    @Override
    @HighFrequencyInvocation
    public void appendQueryResultProtocolAttributes(final Collection<QueryHeader> queryHeaders, final QueryResult queryResult) throws SQLException {
        if (!(queryResult instanceof MySQLYearQueryResult)) {
            return;
        }
        MySQLYearQueryResult mysqlQueryResult = (MySQLYearQueryResult) queryResult;
        int columnIndex = 0;
        for (QueryHeader each : queryHeaders) {
            if (mysqlQueryResult.isYearColumn(++columnIndex)) {
                each.getProtocolAttributes().put(COLUMN_TYPE, MySQLBinaryColumnType.YEAR);
            }
        }
    }
    
    @Override
    public String getDatabaseType() {
        return "MySQL";
    }
    
    // TODO to be confirmed, QueryHeaderBuilder should not has default value, just throw unsupported exception if database type missing
    @Override
    public boolean isDefault() {
        return true;
    }
    
    private static final class PreserveInstantsSupport {
        
        private static final boolean SUPPORTED = isSupported();
        
        private static boolean isSupported() {
            try {
                Class<?> jdbcConnection = Class.forName("com.mysql.cj.jdbc.JdbcConnection", false, MySQLQueryHeaderBuilder.class.getClassLoader());
                Class<?> propertyKey = Class.forName("com.mysql.cj.conf.PropertyKey", false, jdbcConnection.getClassLoader());
                propertyKey.getField("preserveInstants");
                jdbcConnection.getMethod("getPropertySet").getReturnType().getMethod("getBooleanProperty", propertyKey);
                return true;
            } catch (final ClassNotFoundException | NoSuchFieldException | NoSuchMethodException ignored) {
                return false;
            }
        }
    }
}
