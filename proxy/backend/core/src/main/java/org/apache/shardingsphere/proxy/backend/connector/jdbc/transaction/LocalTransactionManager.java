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

package org.apache.shardingsphere.proxy.backend.connector.jdbc.transaction;

import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.proxy.backend.connector.ProxyDatabaseConnectionManager;
import org.apache.shardingsphere.transaction.savepoint.ConnectionSavepointManager;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedList;

/**
 * Local transaction manager.
 */
@RequiredArgsConstructor
public final class LocalTransactionManager {
    
    private static final String COMMIT_RETAIN_SQL = "COMMIT RETAIN";
    
    private static final String ROLLBACK_RETAIN_SQL = "ROLLBACK RETAIN";
    
    private final ProxyDatabaseConnectionManager databaseConnectionManager;
    
    /**
     * Begin transaction.
     */
    public void begin() {
        databaseConnectionManager.getConnectionPostProcessors().add(target -> target.setAutoCommit(false));
    }
    
    /**
     * Commit transaction.
     *
     * @throws SQLException SQL exception
     */
    public void commit() throws SQLException {
        Collection<SQLException> exceptions = new LinkedList<>();
        if (databaseConnectionManager.getConnectionSession().getConnectionContext().getTransactionContext().isExceptionOccur()) {
            exceptions.addAll(rollbackConnections());
        } else {
            exceptions.addAll(commitConnections());
        }
        throwSQLExceptionIfNecessary(exceptions);
    }
    
    private Collection<SQLException> commitConnections() {
        Collection<SQLException> result = new LinkedList<>();
        for (Connection each : databaseConnectionManager.getCachedConnections().values()) {
            try {
                each.commit();
            } catch (final SQLException ex) {
                result.add(ex);
            }
        }
        return result;
    }
    
    /**
     * Commit transaction and retain it.
     *
     * @throws SQLException SQL exception
     */
    public void commitRetaining() throws SQLException {
        Collection<SQLException> exceptions = new LinkedList<>();
        if (databaseConnectionManager.getConnectionSession().getConnectionContext().getTransactionContext().isExceptionOccur()) {
            exceptions.addAll(executeRetainingSQL(ROLLBACK_RETAIN_SQL));
        } else {
            exceptions.addAll(executeRetainingSQL(COMMIT_RETAIN_SQL));
        }
        throwSQLExceptionIfNecessary(exceptions);
    }
    
    /**
     * Rollback transaction and retain it.
     *
     * @throws SQLException SQL exception
     */
    public void rollbackRetaining() throws SQLException {
        throwSQLExceptionIfNecessary(executeRetainingSQL(ROLLBACK_RETAIN_SQL));
    }
    
    private Collection<SQLException> executeRetainingSQL(final String sql) {
        Collection<SQLException> result = new LinkedList<>();
        for (Connection each : databaseConnectionManager.getCachedConnections().values()) {
            try (Statement statement = each.createStatement()) {
                statement.execute(sql);
                ConnectionSavepointManager.getInstance().transactionFinished(each);
            } catch (final SQLException ex) {
                result.add(ex);
            }
        }
        return result;
    }
    
    /**
     * Rollback transaction.
     *
     * @throws SQLException SQL exception
     */
    public void rollback() throws SQLException {
        if (databaseConnectionManager.getConnectionSession().getTransactionStatus().isInTransaction()) {
            Collection<SQLException> exceptions = new LinkedList<>(rollbackConnections());
            throwSQLExceptionIfNecessary(exceptions);
        }
    }
    
    private Collection<SQLException> rollbackConnections() {
        Collection<SQLException> result = new LinkedList<>();
        for (Connection each : databaseConnectionManager.getCachedConnections().values()) {
            try {
                each.rollback();
            } catch (final SQLException ex) {
                result.add(ex);
            }
        }
        return result;
    }
    
    private void throwSQLExceptionIfNecessary(final Collection<SQLException> exceptions) throws SQLException {
        if (exceptions.isEmpty()) {
            return;
        }
        Iterator<SQLException> iterator = exceptions.iterator();
        SQLException firstException = iterator.next();
        while (iterator.hasNext()) {
            firstException.setNextException(iterator.next());
        }
        throw firstException;
    }
}
