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

import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.exception.generic.UnsupportedSQLOperationException;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.TableNameSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.lcl.LockStatement;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LockTableStatementCheckerTest {
    
    private final DatabaseType mysqlDatabaseType = TypedSPILoader.getService(DatabaseType.class, "MySQL");
    
    private final DatabaseType postgresqlDatabaseType = TypedSPILoader.getService(DatabaseType.class, "PostgreSQL");
    
    @Test
    void assertCheckForNonLockStatement() {
        assertDoesNotThrow(() -> LockTableStatementChecker.check(new SQLStatement(mysqlDatabaseType)));
    }
    
    @Test
    void assertCheckForMySQL() {
        assertThrows(UnsupportedSQLOperationException.class, () -> LockTableStatementChecker.check(createLockStatement(mysqlDatabaseType)));
    }
    
    @Test
    void assertCheckForPostgreSQL() {
        assertDoesNotThrow(() -> LockTableStatementChecker.check(createLockStatement(postgresqlDatabaseType)));
    }
    
    @Test
    void assertCheckForLockInstance() {
        assertDoesNotThrow(() -> LockTableStatementChecker.check(new LockStatement(mysqlDatabaseType, Collections.emptyList(), Collections.emptyList())));
    }
    
    private LockStatement createLockStatement(final DatabaseType databaseType) {
        return new LockStatement(databaseType, Collections.singletonList(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t_order")))), Collections.singletonList("READ"));
    }
}
