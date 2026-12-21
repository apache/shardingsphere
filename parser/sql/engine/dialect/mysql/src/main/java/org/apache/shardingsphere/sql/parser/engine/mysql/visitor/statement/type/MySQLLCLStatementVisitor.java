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

package org.apache.shardingsphere.sql.parser.engine.mysql.visitor.statement.type;

import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.sql.parser.api.ASTNode;
import org.apache.shardingsphere.sql.parser.api.visitor.statement.type.LCLStatementVisitor;
import org.apache.shardingsphere.sql.parser.autogen.MySQLStatementParser.LockContext;
import org.apache.shardingsphere.sql.parser.autogen.MySQLStatementParser.LockOptionContext;
import org.apache.shardingsphere.sql.parser.autogen.MySQLStatementParser.TableLockContext;
import org.apache.shardingsphere.sql.parser.autogen.MySQLStatementParser.UnlockContext;
import org.apache.shardingsphere.sql.parser.engine.mysql.visitor.statement.MySQLStatementVisitor;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.AliasSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.lcl.LockStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.lcl.UnlockStatement;

import java.util.Collection;
import java.util.LinkedList;

/**
 * LCL statement visitor for MySQL.
 */
public final class MySQLLCLStatementVisitor extends MySQLStatementVisitor implements LCLStatementVisitor {
    
    public MySQLLCLStatementVisitor(final DatabaseType databaseType) {
        super(databaseType);
    }
    
    @Override
    public ASTNode visitLock(final LockContext ctx) {
        Collection<SimpleTableSegment> tables = new LinkedList<>();
        Collection<String> tableLockTypes = new LinkedList<>();
        if (null != ctx.tableLock()) {
            for (TableLockContext each : ctx.tableLock()) {
                SimpleTableSegment table = (SimpleTableSegment) visit(each.tableName());
                String lockType = getLockType(each.lockOption());
                if (isLowPriorityModifier(each)) {
                    lockType = String.format("LOW_PRIORITY %s", lockType);
                } else if (null != each.alias()) {
                    table.setAlias((AliasSegment) visit(each.alias()));
                }
                tables.add(table);
                tableLockTypes.add(lockType);
            }
        }
        return new LockStatement(getDatabaseType(), tables, tableLockTypes);
    }
    
    private String getLockType(final LockOptionContext ctx) {
        if (null != ctx.READ()) {
            return null == ctx.LOCAL() ? "READ" : "READ LOCAL";
        }
        return null == ctx.LOW_PRIORITY() ? "WRITE" : "LOW_PRIORITY WRITE";
    }
    
    private boolean isLowPriorityModifier(final TableLockContext ctx) {
        return null != ctx.alias() && null == ctx.AS() && "LOW_PRIORITY".equalsIgnoreCase(ctx.alias().getText());
    }
    
    @Override
    public ASTNode visitUnlock(final UnlockContext ctx) {
        return new UnlockStatement(getDatabaseType(), null != ctx.INSTANCE());
    }
}
