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

package org.apache.shardingsphere.sql.parser.statement.core.statement.type.lcl;

import lombok.Getter;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.attribute.SQLStatementAttributes;
import org.apache.shardingsphere.sql.parser.statement.core.statement.attribute.type.TableSQLStatementAttribute;

import java.util.Collection;

/**
 * Lock statement whose table lock types keep the lock mode expression of each locked table in the table declaration order,
 * such as {@code READ} or {@code READ LOCAL}; empty when the dialect applies one lock mode to the whole statement.
 */
@Getter
public final class LockStatement extends LCLStatement {
    
    private final Collection<SimpleTableSegment> tables;
    
    private final Collection<String> tableLockTypes;
    
    private final SQLStatementAttributes attributes;
    
    public LockStatement(final DatabaseType databaseType, final Collection<SimpleTableSegment> tables, final Collection<String> tableLockTypes) {
        super(databaseType);
        this.tables = tables;
        this.tableLockTypes = tableLockTypes;
        attributes = isMySQLFamilyDatabase(databaseType) ? new SQLStatementAttributes(new TableSQLStatementAttribute(tables)) : new SQLStatementAttributes();
    }
    
    private static boolean isMySQLFamilyDatabase(final DatabaseType databaseType) {
        return "MySQL".equalsIgnoreCase(databaseType.getTrunkDatabaseType().orElse(databaseType).getType());
    }
}
