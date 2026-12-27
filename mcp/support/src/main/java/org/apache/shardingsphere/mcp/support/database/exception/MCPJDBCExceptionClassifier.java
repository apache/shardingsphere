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

package org.apache.shardingsphere.mcp.support.database.exception;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.mcp.support.database.spi.MCPDialectSQLExceptionClassifier;

import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.SQLInvalidAuthorizationSpecException;
import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLSyntaxErrorException;
import java.sql.SQLTimeoutException;
import java.sql.SQLTransientConnectionException;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * MCP JDBC exception classifier.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class MCPJDBCExceptionClassifier {
    
    private static final Set<String> OBJECT_NOT_VISIBLE_SQL_STATES = Set.of("3D000", "3F000", "42P01", "42703", "42704", "42883", "42S02", "42S22");
    
    /**
     * Classify JDBC exception without database dialect evidence.
     *
     * @param cause cause
     * @return error category
     */
    public static MCPJDBCErrorCategory classify(final Throwable cause) {
        return classify(cause, ignored -> Optional.empty());
    }
    
    /**
     * Classify JDBC exception for a database type.
     *
     * @param databaseType database type
     * @param cause cause
     * @return error category
     */
    public static MCPJDBCErrorCategory classify(final String databaseType, final Throwable cause) {
        Optional<MCPDialectSQLExceptionClassifier> dialectClassifier = TypedSPILoader.findService(MCPDialectSQLExceptionClassifier.class, databaseType);
        return classify(cause, dialectClassifier.isPresent() ? dialectClassifier.get()::classify : ignored -> Optional.empty());
    }
    
    private static MCPJDBCErrorCategory classify(final Throwable cause, final Function<SQLException, Optional<MCPJDBCErrorCategory>> dialectClassifier) {
        Deque<Throwable> pending = new ArrayDeque<>();
        pending.add(cause);
        Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        MCPJDBCErrorCategory candidate = MCPJDBCErrorCategory.QUERY_FAILED;
        while (!pending.isEmpty()) {
            Throwable current = pending.removeFirst();
            if (!visited.add(current)) {
                continue;
            }
            switch (current) {
                case MCPDatabaseQueryFailedException ex:
                    return ex.getCategory();
                case MCPDatabaseSQLSyntaxException ignored:
                    return MCPJDBCErrorCategory.SYNTAX;
                case SQLException ex:
                    Optional<MCPJDBCErrorCategory> category = classifySQLException(dialectClassifier, ex);
                    if (category.isPresent() && MCPJDBCErrorCategory.QUERY_FAILED != category.get()) {
                        return category.get();
                    }
                    if (category.isEmpty() && current instanceof SQLSyntaxErrorException) {
                        candidate = MCPJDBCErrorCategory.SYNTAX;
                    }
                    addIfPresent(pending, ex.getNextException());
                    break;
                default:
                    break;
            }
            addIfPresent(pending, current.getCause());
        }
        return candidate;
    }
    
    private static Optional<MCPJDBCErrorCategory> classifySQLException(final Function<SQLException, Optional<MCPJDBCErrorCategory>> dialectClassifier, final SQLException cause) {
        Optional<MCPJDBCErrorCategory> standardCategory = classifyJDBCInvariant(cause);
        if (standardCategory.isPresent()) {
            return standardCategory;
        }
        Optional<MCPJDBCErrorCategory> dialectCategory = dialectClassifier.apply(cause);
        return dialectCategory.isPresent() ? dialectCategory : classifyPortable(cause);
    }
    
    private static Optional<MCPJDBCErrorCategory> classifyJDBCInvariant(final SQLException cause) {
        String sqlState = cause.getSQLState();
        if (cause instanceof SQLTimeoutException || "HYT00".equals(sqlState) || "HYT01".equals(sqlState)) {
            return Optional.of(MCPJDBCErrorCategory.TIMEOUT);
        }
        if (cause instanceof SQLFeatureNotSupportedException || startsWith(sqlState, "0A")) {
            return Optional.of(MCPJDBCErrorCategory.FEATURE_NOT_SUPPORTED);
        }
        if (cause instanceof SQLTransientConnectionException || cause instanceof SQLNonTransientConnectionException || startsWith(sqlState, "08")) {
            return Optional.of(MCPJDBCErrorCategory.CONNECTION);
        }
        return Optional.empty();
    }
    
    private static Optional<MCPJDBCErrorCategory> classifyPortable(final SQLException cause) {
        String sqlState = cause.getSQLState();
        if (cause instanceof SQLInvalidAuthorizationSpecException || startsWith(sqlState, "28")) {
            return Optional.of(MCPJDBCErrorCategory.AUTHENTICATION);
        }
        if ("42501".equals(sqlState)) {
            return Optional.of(MCPJDBCErrorCategory.AUTHORIZATION);
        }
        if (null != sqlState && OBJECT_NOT_VISIBLE_SQL_STATES.contains(sqlState)) {
            return Optional.of(MCPJDBCErrorCategory.OBJECT_NOT_VISIBLE);
        }
        return "42601".equals(sqlState) ? Optional.of(MCPJDBCErrorCategory.SYNTAX) : Optional.empty();
    }
    
    private static boolean startsWith(final String value, final String prefix) {
        return null != value && value.startsWith(prefix);
    }
    
    private static void addIfPresent(final Deque<Throwable> pending, final Throwable cause) {
        if (null != cause) {
            pending.addLast(cause);
        }
    }
}
