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

package org.apache.shardingsphere.driver.executor.engine.facade;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.exception.generic.UnsupportedSQLOperationException;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.lcl.LockStatement;

/**
 * Lock table statement checker of ShardingSphere-JDBC.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class LockTableStatementChecker {
    
    /**
     * Check whether the lock table statement can keep its lock lifetime on the backend connections of ShardingSphere-JDBC,
     * which keeps no session affinity for the connections holding the locks.
     *
     * @param sqlStatement SQL statement
     * @throws UnsupportedSQLOperationException unsupported lock table statement
     */
    public static void check(final SQLStatement sqlStatement) {
        if (sqlStatement instanceof LockStatement && !((LockStatement) sqlStatement).getTables().isEmpty() && isMySQLBasedDatabase(sqlStatement.getDatabaseType())) {
            throw new UnsupportedSQLOperationException("LOCK TABLES is only supported in ShardingSphere-Proxy because ShardingSphere-JDBC can not keep the connections that hold the table locks");
        }
    }
    
    private static boolean isMySQLBasedDatabase(final DatabaseType databaseType) {
        return "MySQL".equalsIgnoreCase(databaseType.getTrunkDatabaseType().orElse(databaseType).getType());
    }
}
