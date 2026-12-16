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

package org.apache.shardingsphere.proxy.backend.connector.jdbc.executor.callback;

import org.apache.shardingsphere.database.connector.core.spi.DatabaseTypedSPILoader;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.config.props.ConfigurationPropertyKey;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.ConnectionMode;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.driver.jdbc.JDBCExecutorCallback;
import org.apache.shardingsphere.infra.executor.sql.execute.result.ExecuteResult;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.QueryResult;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.impl.driver.jdbc.type.memory.JDBCMemoryQueryResult;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.impl.driver.jdbc.type.stream.JDBCStreamQueryResult;
import org.apache.shardingsphere.infra.executor.sql.execute.result.update.UpdateResult;
import org.apache.shardingsphere.infra.metadata.database.resource.ResourceMetaData;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.proxy.backend.connector.DatabaseProxyConnector;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.executor.DialectJdbcQueryResultFactory;
import org.apache.shardingsphere.proxy.backend.connector.records.DialectExecutionRecordCounts;
import org.apache.shardingsphere.proxy.backend.connector.records.ExecutionRecordCounts;
import org.apache.shardingsphere.proxy.backend.connector.sane.DialectSaneQueryResultEngine;
import org.apache.shardingsphere.proxy.backend.context.ProxyContext;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.InsertStatement;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.Statement;
import java.sql.Types;
import java.util.Optional;
import java.util.function.Function;

/**
 * JDBC executor callback for proxy.
 */
public abstract class ProxyJDBCExecutorCallback extends JDBCExecutorCallback<ExecuteResult> {
    
    private static final BigDecimal MAX_LONG_GENERATED_KEY = BigDecimal.valueOf(Long.MAX_VALUE);
    
    private final DatabaseProxyConnector databaseProxyConnector;
    
    private final boolean isReturnGeneratedKeys;
    
    private final boolean fetchMetaData;
    
    private final boolean updateOrInsert;
    
    private final Optional<DialectJdbcQueryResultFactory> queryResultFactory;
    
    private boolean hasMetaData;
    
    @HighFrequencyInvocation
    protected ProxyJDBCExecutorCallback(final DatabaseType protocolType, final ResourceMetaData resourceMetaData, final SQLStatement sqlStatement, final DatabaseProxyConnector databaseProxyConnector,
                                        final boolean isReturnGeneratedKeys, final boolean isExceptionThrown, final boolean fetchMetaData,
                                        final Function<DatabaseType, Optional<DialectJdbcQueryResultFactory>> queryResultFactorySelector) {
        super(protocolType, resourceMetaData, sqlStatement, isExceptionThrown);
        this.databaseProxyConnector = databaseProxyConnector;
        this.isReturnGeneratedKeys = isReturnGeneratedKeys;
        this.fetchMetaData = fetchMetaData;
        updateOrInsert = sqlStatement instanceof InsertStatement && ((InsertStatement) sqlStatement).isUpdateOrInsert();
        queryResultFactory = queryResultFactorySelector.apply(protocolType);
    }
    
    @Override
    @HighFrequencyInvocation
    public ExecuteResult executeSQL(final String sql, final Statement statement, final ConnectionMode connectionMode, final DatabaseType storageType) throws SQLException {
        hasMetaData = fetchMetaData && !hasMetaData;
        databaseProxyConnector.add(statement);
        if (execute(sql, statement, isReturnGeneratedKeys)) {
            ResultSet resultSet = statement.getResultSet();
            databaseProxyConnector.add(resultSet);
            return createQueryResult(resultSet, connectionMode, storageType);
        }
        int updateCount = Math.max(statement.getUpdateCount(), 0);
        Optional<ExecutionRecordCounts> recordCounts = updateOrInsert ? findExecutionRecordCounts(statement, storageType) : Optional.empty();
        Number generatedKey = isReturnGeneratedKeys ? getGeneratedKey(statement) : 0L;
        UpdateResult result = generatedKey instanceof BigInteger ? new UpdateResult(updateCount, (BigInteger) generatedKey) : new UpdateResult(updateCount, generatedKey.longValue());
        if (recordCounts.isPresent()) {
            databaseProxyConnector.add(result, recordCounts.get());
        }
        return result;
    }
    
    protected abstract boolean execute(String sql, Statement statement, boolean isReturnGeneratedKeys) throws SQLException;
    
    @HighFrequencyInvocation
    private QueryResult createQueryResult(final ResultSet resultSet, final ConnectionMode connectionMode, final DatabaseType storageType) throws SQLException {
        if (queryResultFactory.isPresent()) {
            Optional<QueryResult> result = queryResultFactory.get().create(resultSet, connectionMode, storageType);
            if (result.isPresent()) {
                return result.get();
            }
        }
        return ConnectionMode.MEMORY_STRICTLY == connectionMode ? new JDBCStreamQueryResult(resultSet, storageType, true) : new JDBCMemoryQueryResult(resultSet, storageType, true);
    }
    
    private Optional<ExecutionRecordCounts> findExecutionRecordCounts(final Statement statement, final DatabaseType storageType) throws SQLException {
        Optional<DialectExecutionRecordCounts> dialectRecordCounts = DatabaseTypedSPILoader.findService(DialectExecutionRecordCounts.class, storageType);
        return dialectRecordCounts.isPresent() ? Optional.of(dialectRecordCounts.get().getRecordCounts(statement)) : Optional.empty();
    }
    
    private Number getGeneratedKey(final Statement statement) throws SQLException {
        try {
            ResultSet resultSet = statement.getGeneratedKeys();
            return resultSet.next() ? getGeneratedKeyIfInteger(resultSet) : 0L;
        } catch (final SQLFeatureNotSupportedException ignored) {
            return 0L;
        }
    }
    
    private Number getGeneratedKeyIfInteger(final ResultSet resultSet) throws SQLException {
        ResultSetMetaData resultSetMetaData = resultSet.getMetaData();
        switch (resultSetMetaData.getColumnType(1)) {
            case Types.SMALLINT:
            case Types.INTEGER:
                return resultSet.getLong(1);
            case Types.BIGINT:
                return resultSetMetaData.isSigned(1) ? resultSet.getLong(1) : getUnsignedGeneratedKey(resultSet);
            default:
                return 0L;
        }
    }
    
    private Number getUnsignedGeneratedKey(final ResultSet resultSet) throws SQLException {
        BigDecimal generatedKey = resultSet.getBigDecimal(1);
        if (null == generatedKey) {
            return 0L;
        }
        return generatedKey.compareTo(MAX_LONG_GENERATED_KEY) > 0 ? generatedKey.toBigIntegerExact() : generatedKey.longValueExact();
    }
    
    @Override
    protected final Optional<ExecuteResult> getSaneResult(final SQLStatement sqlStatement, final SQLException ex) {
        return DatabaseTypedSPILoader.findService(DialectSaneQueryResultEngine.class, getProtocolTypeType()).flatMap(optional -> optional.getSaneQueryResult(sqlStatement, ex));
    }
    
    private DatabaseType getProtocolTypeType() {
        DatabaseType configuredDatabaseType = ProxyContext.getInstance()
                .getContextManager().getMetaDataContexts().getMetaData().getProps().getValue(ConfigurationPropertyKey.PROXY_FRONTEND_DATABASE_PROTOCOL_TYPE);
        if (null != configuredDatabaseType) {
            return configuredDatabaseType;
        }
        if (ProxyContext.getInstance().getContextManager().getMetaDataContexts().getMetaData().getAllDatabases().isEmpty()) {
            return TypedSPILoader.getService(DatabaseType.class, "MySQL");
        }
        return ProxyContext.getInstance().getContextManager().getMetaDataContexts().getMetaData().getAllDatabases().iterator().next().getProtocolType();
    }
}
