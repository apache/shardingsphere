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

package org.apache.shardingsphere.proxy.frontend.postgresql.command.query.extended;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.shardingsphere.database.connector.core.spi.DatabaseTypedSPILoader;
import org.apache.shardingsphere.infra.binder.context.aware.ParameterAware;
import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.binder.engine.SQLBindEngine;
import org.apache.shardingsphere.infra.connection.kernel.KernelProcessor;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.apache.shardingsphere.infra.exception.external.sql.ShardingSphereSQLException;
import org.apache.shardingsphere.infra.exception.kernel.metadata.PreparedStatementMetadataResolutionException;
import org.apache.shardingsphere.infra.executor.sql.context.ExecutionContextBuilder;
import org.apache.shardingsphere.infra.executor.sql.context.ExecutionUnit;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.ConnectionMode;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.rewrite.SQLRewriteEntry;
import org.apache.shardingsphere.infra.rewrite.engine.result.SQLRewriteResult;
import org.apache.shardingsphere.infra.route.context.RouteContext;
import org.apache.shardingsphere.infra.route.engine.SQLRouteEngine;
import org.apache.shardingsphere.infra.session.query.QueryContext;
import org.apache.shardingsphere.infra.util.close.QuietlyCloser;
import org.apache.shardingsphere.proxy.backend.connector.ProxyDatabaseConnectionManager;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.executor.DialectJDBCResultMetadataChecker;
import org.apache.shardingsphere.proxy.backend.context.ProxyContext;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.InsertStatement;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Metadata factory for PostgreSQL prepared statements.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class PostgreSQLPreparedStatementMetadataFactory {
    
    /**
     * Load actual prepared statement for metadata access.
     *
     * @param connectionSession connection session
     * @param preparedStatement prepared statement
     * @param parameters parameters
     * @return actual prepared statement
     * @throws SQLException SQL exception
     */
    public static PreparedStatement load(final ConnectionSession connectionSession, final PostgreSQLServerPreparedStatement preparedStatement, final List<Object> parameters) throws SQLException {
        ShardingSphereMetaData metaData = ProxyContext.getInstance().getContextManager().getMetaDataContexts().getMetaData();
        SQLStatementContext sqlStatementContext = new SQLBindEngine(metaData, connectionSession.getCurrentDatabaseName(), preparedStatement.getHintValueContext())
                .bind(preparedStatement.getSqlStatementContext().getSqlStatement());
        if (sqlStatementContext instanceof ParameterAware) {
            ((ParameterAware) sqlStatementContext).bindParameters(parameters);
        }
        QueryContext queryContext = new QueryContext(sqlStatementContext, preparedStatement.getSql(), parameters, preparedStatement.getHintValueContext(), connectionSession.getConnectionContext(),
                metaData);
        Collection<ExecutionUnit> executionUnits = !parameters.isEmpty() && isMultipleRowsInsert(sqlStatementContext.getSqlStatement())
                ? createExecutionUnitWithAllRows(queryContext, metaData)
                : new KernelProcessor().generateExecutionContext(queryContext, metaData.getGlobalRuleMetaData(), metaData.getProps()).getExecutionUnits();
        ShardingSpherePreconditions.checkNotEmpty(executionUnits, () -> new PreparedStatementMetadataResolutionException("no execution unit was generated"));
        ExecutionUnit executionUnit = executionUnits.iterator().next();
        ProxyDatabaseConnectionManager databaseConnectionManager = connectionSession.getDatabaseConnectionManager();
        List<Connection> connections = databaseConnectionManager.getConnections(connectionSession.getUsedDatabaseName(), executionUnit.getDataSourceName(), 0, 1, ConnectionMode.CONNECTION_STRICTLY);
        ShardingSpherePreconditions.checkNotEmpty(connections, () -> new PreparedStatementMetadataResolutionException("no backend connection was acquired"));
        String sql = executionUnit.getSqlUnit().getSql();
        PreparedStatement result = connections.iterator().next().prepareStatement(sql);
        try {
            if (executionUnits.size() > 1) {
                Optional<DialectJDBCResultMetadataChecker> checker = DatabaseTypedSPILoader.findService(DialectJDBCResultMetadataChecker.class, connectionSession.getProtocolType());
                if (checker.isPresent()) {
                    checker.get().check(executionUnits, result, sql);
                }
            }
        } catch (final SQLException | ShardingSphereSQLException ex) {
            QuietlyCloser.close(result);
            throw ex;
        }
        return result;
    }
    
    private static boolean isMultipleRowsInsert(final SQLStatement sqlStatement) {
        return sqlStatement instanceof InsertStatement && ((InsertStatement) sqlStatement).getValues().size() > 1;
    }
    
    private static Collection<ExecutionUnit> createExecutionUnitWithAllRows(final QueryContext queryContext, final ShardingSphereMetaData metaData) {
        ShardingSphereDatabase database = queryContext.getUsedDatabase();
        RouteContext routeContext = new SQLRouteEngine(database.getRuleMetaData().getRules(), metaData.getProps()).route(queryContext, metaData.getGlobalRuleMetaData(), database);
        RouteContext metadataRouteContext = new RouteContext();
        routeContext.getRouteUnits().stream().limit(1L).forEach(metadataRouteContext.getRouteUnits()::add);
        SQLRewriteResult rewriteResult = new SQLRewriteEntry(database, metaData.getGlobalRuleMetaData(), metaData.getProps()).rewrite(queryContext, metadataRouteContext);
        return ExecutionContextBuilder.build(database, rewriteResult, queryContext.getSqlStatementContext());
    }
}
