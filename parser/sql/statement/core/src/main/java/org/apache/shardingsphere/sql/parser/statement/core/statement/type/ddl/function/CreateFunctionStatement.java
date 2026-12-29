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

package org.apache.shardingsphere.sql.parser.statement.core.statement.type.ddl.function;

import lombok.Getter;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.sql.parser.statement.core.extractor.TableExtractor;
import org.apache.shardingsphere.sql.parser.statement.core.segment.ddl.routine.FunctionNameSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.ddl.routine.RoutineBodySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.procedure.CursorForLoopStatementSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.procedure.ProcedureBodyEndNameSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.procedure.ProcedureCallNameSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.procedure.SQLStatementSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.attribute.SQLStatementAttributes;
import org.apache.shardingsphere.sql.parser.statement.core.statement.attribute.type.PackageTypeNamesSQLStatementAttribute;
import org.apache.shardingsphere.sql.parser.statement.core.statement.attribute.type.ProcedureCallNamesSQLStatementAttribute;
import org.apache.shardingsphere.sql.parser.statement.core.statement.attribute.type.TableSQLStatementAttribute;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.ddl.DDLStatement;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.Optional;

/**
 * Create function statement.
 */
@Getter
public class CreateFunctionStatement extends DDLStatement {
    
    private final FunctionNameSegment functionName;
    
    private final RoutineBodySegment routineBody;
    
    private final List<SQLStatementSegment> sqlStatements;
    
    private final List<ProcedureCallNameSegment> procedureCallNames;
    
    private final List<ProcedureBodyEndNameSegment> functionBodyEndNameSegments;
    
    private final List<ExpressionSegment> dynamicSqlStatementExpressions;
    
    private final List<CursorForLoopStatementSegment> cursorForLoopStatements = new ArrayList<>();
    
    private final Collection<ColumnSegment> columns = new LinkedList<>();
    
    private final SQLStatementAttributes attributes;
    
    public CreateFunctionStatement(final DatabaseType databaseType,
                                   final FunctionNameSegment functionName, final RoutineBodySegment routineBody, final List<ExpressionSegment> dynamicSqlStatementExpressions) {
        super(databaseType);
        this.functionName = functionName;
        this.routineBody = routineBody;
        sqlStatements = Collections.emptyList();
        procedureCallNames = Collections.emptyList();
        functionBodyEndNameSegments = Collections.emptyList();
        this.dynamicSqlStatementExpressions = dynamicSqlStatementExpressions;
        attributes = new SQLStatementAttributes(new TableSQLStatementAttribute(getTables(routineBody, Collections.emptyList())), new ProcedureCallNamesSQLStatementAttribute(procedureCallNames),
                new PackageTypeNamesSQLStatementAttribute());
    }
    
    public CreateFunctionStatement(final DatabaseType databaseType, final FunctionNameSegment functionName, final RoutineBodySegment routineBody,
                                   final List<SQLStatementSegment> sqlStatements, final List<ProcedureCallNameSegment> procedureCallNames,
                                   final List<ProcedureBodyEndNameSegment> functionBodyEndNameSegments, final List<ExpressionSegment> dynamicSqlStatementExpressions) {
        super(databaseType);
        this.functionName = functionName;
        this.routineBody = routineBody;
        this.sqlStatements = sqlStatements;
        this.procedureCallNames = procedureCallNames;
        this.functionBodyEndNameSegments = functionBodyEndNameSegments;
        this.dynamicSqlStatementExpressions = dynamicSqlStatementExpressions;
        attributes = new SQLStatementAttributes(new TableSQLStatementAttribute(getTables(routineBody, Collections.emptyList())), new ProcedureCallNamesSQLStatementAttribute(procedureCallNames),
                new PackageTypeNamesSQLStatementAttribute());
    }
    
    public CreateFunctionStatement(final DatabaseType databaseType, final FunctionNameSegment functionName, final RoutineBodySegment routineBody,
                                   final List<SQLStatementSegment> sqlStatements, final List<ProcedureCallNameSegment> procedureCallNames,
                                   final List<ProcedureBodyEndNameSegment> functionBodyEndNameSegments, final Collection<SimpleTableSegment> tables,
                                   final List<ExpressionSegment> dynamicSqlStatementExpressions) {
        super(databaseType);
        this.functionName = functionName;
        this.routineBody = routineBody;
        this.sqlStatements = sqlStatements;
        this.procedureCallNames = procedureCallNames;
        this.functionBodyEndNameSegments = functionBodyEndNameSegments;
        this.dynamicSqlStatementExpressions = dynamicSqlStatementExpressions;
        attributes = new SQLStatementAttributes(new TableSQLStatementAttribute(getTables(routineBody, tables)), new ProcedureCallNamesSQLStatementAttribute(procedureCallNames),
                new PackageTypeNamesSQLStatementAttribute());
    }
    
    private Collection<SimpleTableSegment> getTables(final RoutineBodySegment routineBody, final Collection<SimpleTableSegment> tables) {
        Collection<SimpleTableSegment> result = new LinkedList<>(null == routineBody ? Collections.emptyList() : new TableExtractor().extractExistTableFromRoutineBody(routineBody));
        result.addAll(tables);
        return result;
    }
    
    /**
     * Get function name segment.
     *
     * @return function name segment
     */
    public Optional<FunctionNameSegment> getFunctionName() {
        return Optional.ofNullable(functionName);
    }
    
    /**
     * Get routine body.
     *
     * @return routine body
     */
    public Optional<RoutineBodySegment> getRoutineBody() {
        return Optional.ofNullable(routineBody);
    }
}
