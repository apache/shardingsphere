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

package org.apache.shardingsphere.proxy.backend.connector;

import com.google.common.base.Preconditions;
import com.google.common.collect.LinkedHashMultimap;
import com.google.common.collect.Multimap;
import com.zaxxer.hikari.HikariDataSource;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.datasource.pool.CatalogSwitchableDataSource;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.apache.shardingsphere.infra.executor.sql.execute.engine.ConnectionMode;
import org.apache.shardingsphere.infra.executor.sql.prepare.driver.DatabaseConnectionManager;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.resource.unit.StorageUnit;
import org.apache.shardingsphere.infra.rule.ShardingSphereRule;
import org.apache.shardingsphere.infra.spi.type.ordered.OrderedSPILoader;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.connection.ConnectionPostProcessor;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.connection.ConnectionResourceLock;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.transaction.ProxyBackendTransactionManager;
import org.apache.shardingsphere.proxy.backend.context.ProxyContext;
import org.apache.shardingsphere.proxy.backend.exception.BackendConnectionException;
import org.apache.shardingsphere.proxy.backend.handler.ProxyBackendHandler;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.backend.session.transaction.TransactionStatus;
import org.apache.shardingsphere.proxy.backend.util.TransactionUtils;
import org.apache.shardingsphere.transaction.spi.TransactionHook;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Database connection manager of ShardingSphere-Proxy.
 */
@RequiredArgsConstructor
@Getter
@Slf4j
public final class ProxyDatabaseConnectionManager implements DatabaseConnectionManager<Connection> {
    
    private final ConnectionSession connectionSession;
    
    private final Multimap<String, Connection> cachedConnections = LinkedHashMultimap.create();
    
    private final Collection<ProxyBackendHandler> proxyBackendHandlers = Collections.newSetFromMap(new ConcurrentHashMap<>(64));
    
    private final Collection<ProxyBackendHandler> inUseProxyBackendHandlers = Collections.newSetFromMap(new ConcurrentHashMap<>(64));
    
    private final Collection<ConnectionPostProcessor> connectionPostProcessors = new LinkedList<>();
    
    @Getter(AccessLevel.NONE)
    private final Set<Connection> pendingReplayConnections = Collections.newSetFromMap(new ConcurrentHashMap<>(64));
    
    private final ConnectionResourceLock connectionResourceLock = new ConnectionResourceLock();
    
    private final AtomicBoolean closed = new AtomicBoolean(false);
    
    private final Object closeLock = new Object();
    
    private volatile boolean unlockedDataSourceAllowed;
    
    @SuppressWarnings("rawtypes")
    private final Map<ShardingSphereRule, TransactionHook> transactionHooks = OrderedSPILoader.getServices(
            TransactionHook.class, ProxyContext.getInstance().getContextManager().getMetaDataContexts().getMetaData().getGlobalRuleMetaData().getRules());
    
    @Override
    public List<Connection> getConnections(final String databaseName, final String dataSourceName, final int connectionOffset, final int connectionSize,
                                           final ConnectionMode connectionMode) throws SQLException {
        Preconditions.checkNotNull(databaseName, "Current database name is null.");
        Collection<Connection> connections;
        String cacheKey = getKey(databaseName, dataSourceName);
        synchronized (cachedConnections) {
            connections = cachedConnections.get(cacheKey);
        }
        List<Connection> result;
        int maxConnectionSize = connectionOffset + connectionSize;
        checkTableLockedConnectionReuse(dataSourceName, connections, maxConnectionSize);
        if (connections.size() >= maxConnectionSize) {
            result = new ArrayList<>(connections).subList(connectionOffset, maxConnectionSize);
        } else if (connections.isEmpty()) {
            Collection<Connection> newConnections = createNewConnections(databaseName, dataSourceName, maxConnectionSize, connectionMode);
            result = new ArrayList<>(newConnections).subList(connectionOffset, maxConnectionSize);
            synchronized (cachedConnections) {
                cachedConnections.putAll(cacheKey, newConnections);
            }
            executeTransactionHooksAfterCreateConnections(result);
        } else {
            List<Connection> allConnections = new ArrayList<>(maxConnectionSize);
            allConnections.addAll(connections);
            List<Connection> newConnections = createNewConnections(databaseName, dataSourceName, maxConnectionSize - connections.size(), connectionMode);
            allConnections.addAll(newConnections);
            result = allConnections.subList(connectionOffset, maxConnectionSize);
            synchronized (cachedConnections) {
                cachedConnections.putAll(cacheKey, newConnections);
            }
        }
        replaySessionVariablesIfNecessary(result);
        return result;
    }
    
    @HighFrequencyInvocation
    private void checkTableLockedConnectionReuse(final String dataSourceName, final Collection<Connection> cachedConnections, final int maxConnectionSize) throws SQLException {
        if (!connectionSession.getTransactionStatus().isTableLocked()) {
            return;
        }
        boolean lockedDataSource = connectionSession.getTransactionStatus().getTableLockedDataSourceNames().contains(dataSourceName);
        ShardingSpherePreconditions.checkState(!lockedDataSource || cachedConnections.size() >= maxConnectionSize,
                () -> new SQLException(String.format("Additional connections of data source `%s` are not available because tables are locked by the current session", dataSourceName)));
        ShardingSpherePreconditions.checkState(lockedDataSource || unlockedDataSourceAllowed,
                () -> new SQLException(String.format("Statements accessing tables are not supported on data source `%s` because tables are locked by the current session", dataSourceName)));
    }
    
    /**
     * Set whether the current execution may use the data sources that are not locked by the session.
     *
     * @param allowed allowed or not
     */
    @HighFrequencyInvocation
    public void setUnlockedDataSourceAllowed(final boolean allowed) {
        unlockedDataSourceAllowed = allowed;
    }
    
    private String getKey(final String databaseName, final String dataSourceName) {
        return databaseName.toLowerCase() + "." + dataSourceName;
    }
    
    private List<Connection> createNewConnections(final String databaseName, final String dataSourceName, final int connectionSize, final ConnectionMode connectionMode) throws SQLException {
        List<Connection> result = ProxyContext.getInstance().getBackendDataSource()
                .getConnections(databaseName.toLowerCase(), dataSourceName, connectionSize, connectionMode, this::replayTransactionOptions);
        try {
            setSessionVariablesIfNecessary(result);
        } catch (final SQLException ex) {
            releaseConnection(result, ex);
            throw ex;
        }
        if (connectionSession.getConnectionContext().getTransactionContext().isTransactionStarted()) {
            for (Connection each : result) {
                processConnectionPostProcessors(each);
            }
        }
        return result;
    }
    
    @SuppressWarnings("MagicConstant")
    private void replayTransactionOptions(final Connection connection) throws SQLException {
        if (connectionSession.isReadOnly()) {
            connection.setReadOnly(true);
        }
        if (connectionSession.getIsolationLevel().isPresent()) {
            connection.setTransactionIsolation(TransactionUtils.getTransactionIsolationLevel(connectionSession.getIsolationLevel().get()));
        }
    }
    
    @SuppressWarnings({"unchecked", "rawtypes"})
    private void executeTransactionHooksAfterCreateConnections(final List<Connection> connections) throws SQLException {
        if (connectionSession.getTransactionStatus().isInTransaction()) {
            DatabaseType databaseType = ProxyContext.getInstance().getContextManager().getDatabaseType();
            for (Entry<ShardingSphereRule, TransactionHook> entry : transactionHooks.entrySet()) {
                entry.getValue().afterCreateConnections(entry.getKey(), databaseType, connections, connectionSession.getConnectionContext().getTransactionContext());
            }
        }
    }
    
    private void replaySessionVariablesIfNecessary(final List<Connection> connections) throws SQLException {
        if (pendingReplayConnections.isEmpty()) {
            return;
        }
        List<Connection> replayConnections = new LinkedList<>();
        for (Connection each : connections) {
            if (null != each && pendingReplayConnections.contains(each)) {
                replayConnections.add(each);
            }
        }
        if (replayConnections.isEmpty()) {
            return;
        }
        try {
            setSessionVariablesIfNecessary(replayConnections);
        } catch (final SQLException ex) {
            if (connectionSession.getTransactionStatus().isInTransaction() && connectionSession.getTransactionStatus().isTableLocked()) {
                discardConnectionsAndTableLocks();
            } else {
                releaseDroppedConnections(removeCachedConnections(replayConnections));
            }
            throw ex;
        } finally {
            pendingReplayConnections.removeAll(replayConnections);
        }
    }
    
    private Collection<ConnectionCacheEntry> removeCachedConnections(final Collection<Connection> connections) {
        Collection<ConnectionCacheEntry> result = new LinkedList<>();
        synchronized (cachedConnections) {
            for (Entry<String, Connection> entry : cachedConnections.entries()) {
                if (connections.contains(entry.getValue())) {
                    result.add(new ConnectionCacheEntry(entry.getKey(), entry.getValue()));
                }
            }
            for (ConnectionCacheEntry each : result) {
                cachedConnections.remove(each.getCacheKey(), each.getConnection());
            }
        }
        return result;
    }
    
    private void releaseDroppedConnections(final Collection<ConnectionCacheEntry> connections) {
        if (!connectionSession.getTransactionStatus().isTableLocked()) {
            for (ConnectionCacheEntry each : connections) {
                closeConnection(each.getConnection());
            }
            return;
        }
        for (ConnectionCacheEntry each : connections) {
            releaseLockedConnection(each.getCacheKey(), each.getConnection());
        }
    }
    
    private void releaseLockedConnection(final String cacheKey, final Connection connection) {
        if (connectionSession.getTransactionStatus().isInTransaction() && !rollbackConnection(connection)) {
            terminateConnection(cacheKey, connection);
            return;
        }
        if (executeUnlockTables(connection, new LinkedList<>(), new LinkedList<>())) {
            closeConnection(connection);
        } else {
            terminateConnection(cacheKey, connection);
        }
    }
    
    private boolean rollbackConnection(final Connection connection) {
        try {
            connection.rollback();
            return true;
        } catch (final SQLException ex) {
            log.warn("Rollback connection {} failed.", connection, ex);
            return false;
        }
    }
    
    private void setSessionVariablesIfNecessary(final List<Connection> connections) throws SQLException {
        if (connectionSession.getRequiredSessionVariableRecorder().isEmpty() || connections.isEmpty()) {
            return;
        }
        Optional<String> databaseType = getReplayDatabaseType(connections.iterator().next().getMetaData().getDatabaseProductName());
        if (!databaseType.isPresent()) {
            return;
        }
        List<String> setSQLs = connectionSession.getRequiredSessionVariableRecorder().toSetSQLs(databaseType.get());
        if (setSQLs.isEmpty()) {
            return;
        }
        executeSetSessionVariables(connections, setSQLs);
    }
    
    private Optional<String> getReplayDatabaseType(final String databaseType) {
        DatabaseType protocolType = connectionSession.getProtocolType();
        DatabaseType trunkProtocolType = protocolType.getTrunkDatabaseType().orElse(protocolType);
        return TypedSPILoader.findService(DatabaseType.class, databaseType).map(optional -> optional.getTrunkDatabaseType().orElse(optional))
                .filter(each -> trunkProtocolType.getType().equalsIgnoreCase(each.getType())).map(DatabaseType::getType);
    }
    
    private void executeSetSessionVariables(final List<Connection> connections, final List<String> setSQLs) throws SQLException {
        for (Connection each : connections) {
            executeSessionVariableStatements(each, setSQLs);
        }
    }
    
    private void executeSessionVariableStatements(final Connection connection, final Collection<String> statements) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            for (String each : statements) {
                statement.execute(each);
            }
        }
    }
    
    private void releaseConnection(final List<Connection> connections, final SQLException sqlException) {
        for (Connection each : connections) {
            try {
                each.close();
            } catch (final SQLException ex) {
                sqlException.setNextException(ex);
            }
        }
    }
    
    /**
     * Apply registered connection post processors to cached connections.
     *
     * @throws SQLException exception when connection post processors fail
     */
    public void processConnectionPostProcessors() throws SQLException {
        Collection<SQLException> exceptions = new LinkedList<>();
        synchronized (cachedConnections) {
            Collection<ConnectionCacheEntry> failedConnections = new LinkedList<>();
            for (Entry<String, Connection> entry : cachedConnections.entries()) {
                try {
                    processConnectionPostProcessors(entry.getValue());
                } catch (final SQLException ex) {
                    log.warn("Process connection post processors for connection {} failed.", entry.getValue(), ex);
                    exceptions.add(ex);
                    failedConnections.add(new ConnectionCacheEntry(entry.getKey(), entry.getValue()));
                }
            }
            discardConnections(failedConnections);
        }
        ShardingSpherePreconditions.checkMustEmpty(exceptions, () -> exceptions.iterator().next());
    }
    
    private void processConnectionPostProcessors(final Connection target) throws SQLException {
        for (ConnectionPostProcessor each : connectionPostProcessors) {
            each.process(target);
        }
    }
    
    /**
     * Clear connection post processors registered for the finished transaction.
     */
    public void clearConnectionPostProcessors() {
        connectionPostProcessors.clear();
    }
    
    /**
     * Restore the session auto commit state for cached connections kept after a transaction.
     *
     * @throws SQLException exception when auto commit state can not be restored
     */
    public void restoreAutoCommitState() throws SQLException {
        Collection<SQLException> exceptions = new LinkedList<>();
        synchronized (cachedConnections) {
            Collection<ConnectionCacheEntry> failedConnections = new LinkedList<>();
            for (Entry<String, Connection> entry : cachedConnections.entries()) {
                try {
                    entry.getValue().setAutoCommit(connectionSession.isAutoCommit());
                } catch (final SQLException ex) {
                    log.warn("Restore auto commit state for connection {} failed.", entry.getValue(), ex);
                    exceptions.add(ex);
                    failedConnections.add(new ConnectionCacheEntry(entry.getKey(), entry.getValue()));
                }
            }
            discardConnections(failedConnections);
        }
        ShardingSpherePreconditions.checkMustEmpty(exceptions, () -> exceptions.iterator().next());
    }
    
    /**
     * Discard all cached connections without releasing table locks and clear the table lock state of the session.
     */
    public void discardConnectionsAndTableLocks() {
        Collection<ConnectionCacheEntry> discardedConnections = new LinkedList<>();
        synchronized (cachedConnections) {
            for (Entry<String, Connection> entry : cachedConnections.entries()) {
                discardedConnections.add(new ConnectionCacheEntry(entry.getKey(), entry.getValue()));
            }
            discardConnections(discardedConnections);
            pendingReplayConnections.clear();
        }
        connectionSession.getTransactionStatus().setTableLockedDataSourceNames(Collections.emptySet());
        connectionSession.getTransactionStatus().setTableLocked(false);
    }
    
    private void discardConnections(final Collection<ConnectionCacheEntry> connections) {
        for (ConnectionCacheEntry each : connections) {
            discardConnection(each.getCacheKey(), each.getConnection());
        }
    }
    
    private void discardConnection(final String cacheKey, final Connection connection) {
        cachedConnections.remove(cacheKey, connection);
        removeTableLockedDataSourceNameIfNecessary(cacheKey);
        terminateConnection(cacheKey, connection);
    }
    
    private void removeTableLockedDataSourceNameIfNecessary(final String cacheKey) {
        TransactionStatus status = connectionSession.getTransactionStatus();
        if (!status.isTableLocked()) {
            return;
        }
        String dataSourceName = getDataSourceNameOfCacheKey(cacheKey);
        for (String each : cachedConnections.keySet()) {
            if (dataSourceName.equals(getDataSourceNameOfCacheKey(each)) && !cachedConnections.get(each).isEmpty()) {
                return;
            }
        }
        Collection<String> lockedDataSourceNames = new LinkedHashSet<>(status.getTableLockedDataSourceNames());
        if (lockedDataSourceNames.remove(dataSourceName)) {
            status.setTableLockedDataSourceNames(lockedDataSourceNames);
            status.setTableLocked(!lockedDataSourceNames.isEmpty());
        }
    }
    
    private void terminateConnection(final String cacheKey, final Connection connection) {
        if (!connection.getClass().getName().startsWith("com.zaxxer.hikari.")) {
            abortConnection(connection);
            return;
        }
        Optional<DataSource> dataSource = findDataSource(cacheKey);
        if (dataSource.isPresent() && dataSource.get() instanceof HikariDataSource) {
            ((HikariDataSource) dataSource.get()).evictConnection(connection);
            return;
        }
        abortConnection(connection);
    }
    
    private Optional<DataSource> findDataSource(final String cacheKey) {
        String[] split = cacheKey.split("\\.", 2);
        if (2 != split.length) {
            return Optional.empty();
        }
        ShardingSphereMetaData metaData = ProxyContext.getInstance().getContextManager().getMetaDataContexts().getMetaData();
        Optional<ShardingSphereDatabase> database = Optional.ofNullable(metaData.getDatabase(split[0]));
        if (!database.isPresent()) {
            for (ShardingSphereDatabase each : metaData.getAllDatabases()) {
                if (split[0].equalsIgnoreCase(each.getName())) {
                    database = Optional.of(each);
                    break;
                }
            }
        }
        if (!database.isPresent()) {
            return Optional.empty();
        }
        StorageUnit storageUnit = database.get().getResourceMetaData().getStorageUnits().get(split[1]);
        if (null == storageUnit) {
            return Optional.empty();
        }
        DataSource dataSource = storageUnit.getDataSource();
        if (dataSource instanceof CatalogSwitchableDataSource) {
            dataSource = ((CatalogSwitchableDataSource) dataSource).getDataSource();
        }
        return Optional.ofNullable(dataSource);
    }
    
    private void abortConnection(final Connection connection) {
        try {
            connection.abort(Runnable::run);
        } catch (final SQLException ex) {
            log.warn("Abort connection {} failed.", connection, ex);
            closeConnection(connection);
        }
    }
    
    private void closeConnection(final Connection connection) {
        try {
            connection.close();
        } catch (final SQLException ex) {
            log.warn("Close connection {} failed.", connection, ex);
        }
    }
    
    private void closeConnectionAndCollectException(final Connection connection, final Collection<SQLException> exceptions) {
        try {
            connection.close();
        } catch (final SQLException ex) {
            if (!isConnectionClosed(connection)) {
                log.warn("Close connection {} failed.", connection, ex);
                exceptions.add(ex);
            }
        }
    }
    
    /**
     * Get used data source names.
     *
     * @return used data source names
     */
    public Collection<String> getUsedDataSourceNames() {
        Collection<String> result = new ArrayList<>(cachedConnections.size());
        String databaseName = connectionSession.getUsedDatabaseName().toLowerCase();
        for (String each : cachedConnections.keySet()) {
            String[] split = each.split("\\.", 2);
            String cachedDatabaseName = split[0];
            String cachedDataSourceName = split[1];
            if (databaseName.equals(cachedDatabaseName)) {
                result.add(cachedDataSourceName);
            }
        }
        return result;
    }
    
    /**
     * Get connection size.
     *
     * @return connection size
     */
    public int getConnectionSize() {
        return cachedConnections.values().size();
    }
    
    /**
     * Mark cached connections as requiring session variable replay.
     */
    public void markSessionVariablesDirty() {
        synchronized (cachedConnections) {
            pendingReplayConnections.addAll(cachedConnections.values());
        }
    }
    
    /**
     * Add handler.
     *
     * @param handler handler to be added
     */
    public void add(final ProxyBackendHandler handler) {
        proxyBackendHandlers.add(handler);
    }
    
    /**
     * Mark a handler as in use.
     *
     * @param handler handler to be marked
     */
    public void markResourceInUse(final ProxyBackendHandler handler) {
        inUseProxyBackendHandlers.add(handler);
    }
    
    /**
     * Unmark a in use proxy backend handler.
     *
     * @param handler proxy backend handler to be added
     */
    public void unmarkResourceInUse(final ProxyBackendHandler handler) {
        inUseProxyBackendHandlers.remove(handler);
    }
    
    /**
     * Remove proxy backend handler resource.
     *
     * @param handler proxy backend handler to be removed
     */
    public void removeResource(final ProxyBackendHandler handler) {
        proxyBackendHandlers.remove(handler);
        inUseProxyBackendHandlers.remove(handler);
    }
    
    /**
     * Handle auto commit.
     *
     * @throws SQLException SQL exception
     */
    public void handleAutoCommit() throws SQLException {
        if (!connectionSession.isAutoCommit() && !connectionSession.getTransactionStatus().isInTransaction()) {
            ProxyBackendTransactionManager transactionManager = new ProxyBackendTransactionManager(this);
            transactionManager.begin();
        }
    }
    
    /**
     * Close resources used in execution.
     *
     * @throws BackendConnectionException backend connection exception
     */
    public void closeExecutionResources() throws BackendConnectionException {
        synchronized (closeLock) {
            Collection<Exception> result = new LinkedList<>(closeHandlers(false));
            if (!connectionSession.getTransactionStatus().isInConnectionHeldTransaction(TransactionUtils.getTransactionType(connectionSession.getConnectionContext().getTransactionContext()))
                    && !connectionSession.getTransactionStatus().isTableLocked()) {
                result.addAll(closeHandlers(true));
                result.addAll(closeConnections(false));
            } else if (closed.get()) {
                result.addAll(closeHandlers(true));
                result.addAll(closeConnections(true));
            }
            if (result.isEmpty()) {
                return;
            }
            throw new BackendConnectionException(result);
        }
    }
    
    /**
     * Release table locks held by connections of the current session.
     *
     * @return exceptions occurred during releasing table locks
     */
    public Collection<SQLException> releaseTableLocks() {
        return releaseTableLocks(new LinkedList<>());
    }
    
    private Collection<SQLException> releaseTableLocks(final Collection<Connection> failedConnections) {
        Collection<SQLException> result = new LinkedList<>();
        Collection<String> lockedDataSourceNames = connectionSession.getTransactionStatus().getTableLockedDataSourceNames();
        Collection<String> remainingDataSourceNames = new LinkedHashSet<>(lockedDataSourceNames.size(), 1F);
        synchronized (cachedConnections) {
            for (String each : lockedDataSourceNames) {
                if (!releaseTableLock(each, result, failedConnections)) {
                    remainingDataSourceNames.add(each);
                }
            }
        }
        connectionSession.getTransactionStatus().setTableLockedDataSourceNames(remainingDataSourceNames);
        connectionSession.getTransactionStatus().setTableLocked(!remainingDataSourceNames.isEmpty());
        return result;
    }
    
    private boolean releaseTableLock(final String dataSourceName, final Collection<SQLException> exceptions, final Collection<Connection> failedConnections) {
        boolean result = true;
        for (Entry<String, Connection> entry : cachedConnections.entries()) {
            if (dataSourceName.equals(getDataSourceNameOfCacheKey(entry.getKey()))) {
                result = executeUnlockTables(entry.getValue(), exceptions, failedConnections) && result;
            }
        }
        return result;
    }
    
    private boolean executeUnlockTables(final Connection connection, final Collection<SQLException> exceptions, final Collection<Connection> failedConnections) {
        try (Statement statement = connection.createStatement()) {
            statement.execute("UNLOCK TABLES");
            return true;
        } catch (final SQLException ex) {
            if (isConnectionClosed(connection)) {
                return true;
            }
            exceptions.add(ex);
            failedConnections.add(connection);
            return false;
        }
    }
    
    /**
     * Release table locks and throw the first failure, keeping the lock ownership of data sources whose unlock failed.
     *
     * @throws SQLException exception of the failed unlock
     */
    public void releaseTableLocksOrThrow() throws SQLException {
        Collection<SQLException> exceptions = releaseTableLocks();
        ShardingSpherePreconditions.checkMustEmpty(exceptions, () -> exceptions.iterator().next());
    }
    
    private String getDataSourceNameOfCacheKey(final String cacheKey) {
        return cacheKey.split("\\.", 2)[1];
    }
    
    /**
     * Close all resources.
     *
     * @return exceptions occurred during closing resources
     */
    public Collection<SQLException> closeAllResources() {
        synchronized (closeLock) {
            closed.set(true);
            Collection<SQLException> result = new LinkedList<>();
            result.addAll(closeHandlers(true));
            result.addAll(closeConnections(true));
            return result;
        }
    }
    
    /**
     * Judge whether connection manager is closed.
     *
     * @return closed or not
     */
    public boolean isClosed() {
        return closed.get();
    }
    
    /**
     * Close handlers.
     *
     * @param includeInUse include handlers in use
     * @return SQL exception when handler close
     */
    public Collection<SQLException> closeHandlers(final boolean includeInUse) {
        Collection<SQLException> result = new LinkedList<>();
        for (ProxyBackendHandler each : proxyBackendHandlers) {
            if (!includeInUse && inUseProxyBackendHandlers.contains(each)) {
                continue;
            }
            try {
                each.close();
            } catch (final SQLException ex) {
                result.add(ex);
            }
        }
        if (includeInUse) {
            inUseProxyBackendHandlers.clear();
        }
        proxyBackendHandlers.retainAll(inUseProxyBackendHandlers);
        return result;
    }
    
    /**
     * Close connections.
     *
     * @param forceRollback is force rollback
     * @return SQL exception when connections close
     */
    public Collection<SQLException> closeConnections(final boolean forceRollback) {
        Collection<SQLException> result = new LinkedList<>();
        synchronized (cachedConnections) {
            resetSessionVariablesIfNecessary(cachedConnections.values(), result);
            Collection<Connection> failedRollbackConnections = new LinkedList<>();
            if (forceRollback && connectionSession.getTransactionStatus().isInTransaction()) {
                rollbackConnections(result, failedRollbackConnections);
            }
            for (ConnectionCacheEntry each : removeCachedConnections(failedRollbackConnections)) {
                terminateConnection(each.getCacheKey(), each.getConnection());
            }
            Collection<Connection> failedUnlockConnections = new LinkedList<>();
            if (connectionSession.getTransactionStatus().isTableLocked()) {
                result.addAll(releaseTableLocks(failedUnlockConnections));
            }
            for (Entry<String, Connection> entry : cachedConnections.entries()) {
                if (failedUnlockConnections.contains(entry.getValue())) {
                    terminateConnection(entry.getKey(), entry.getValue());
                } else {
                    closeConnectionAndCollectException(entry.getValue(), result);
                }
            }
            cachedConnections.clear();
            pendingReplayConnections.clear();
            connectionSession.getTransactionStatus().setTableLockedDataSourceNames(Collections.emptySet());
            connectionSession.getTransactionStatus().setTableLocked(false);
        }
        connectionSession.getPreparedStatementCacheContext().closeAll();
        if (!forceRollback) {
            connectionPostProcessors.clear();
        }
        return result;
    }
    
    private void rollbackConnections(final Collection<SQLException> exceptions, final Collection<Connection> failedConnections) {
        for (Connection each : cachedConnections.values()) {
            try {
                each.rollback();
            } catch (final SQLException ex) {
                exceptions.add(ex);
                failedConnections.add(each);
            }
        }
    }
    
    private boolean isConnectionClosed(final Connection connection) {
        try {
            if (connection.isClosed()) {
                return true;
            }
        } catch (final SQLException ignored) {
        }
        return false;
    }
    
    private void resetSessionVariablesIfNecessary(final Collection<Connection> values, final Collection<SQLException> exceptions) {
        if (connectionSession.getRequiredSessionVariableRecorder().isEmpty() || values.isEmpty()) {
            return;
        }
        for (Connection each : values) {
            try {
                Optional<String> databaseType = getReplayDatabaseType(each.getMetaData().getDatabaseProductName());
                if (!databaseType.isPresent()) {
                    continue;
                }
                List<String> resetSQLs = connectionSession.getRequiredSessionVariableRecorder().toResetSQLs(databaseType.get());
                if (resetSQLs.isEmpty()) {
                    continue;
                }
                executeSessionVariableStatements(each, resetSQLs);
            } catch (final SQLException ex) {
                exceptions.add(ex);
            }
        }
        connectionSession.getRequiredSessionVariableRecorder().removeVariablesWithDefaultValue();
    }
    
    @RequiredArgsConstructor
    @Getter
    private static final class ConnectionCacheEntry {
        
        private final String cacheKey;
        
        private final Connection connection;
    }
}
