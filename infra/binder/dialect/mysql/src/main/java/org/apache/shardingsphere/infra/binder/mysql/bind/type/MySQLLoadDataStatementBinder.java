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

package org.apache.shardingsphere.infra.binder.mysql.bind.type;

import com.cedarsoftware.util.CaseInsensitiveMap.CaseInsensitiveString;
import com.google.common.collect.LinkedHashMultimap;
import com.google.common.collect.Multimap;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context.TableSegmentBinderContext;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.type.SimpleTableSegmentBinder;
import org.apache.shardingsphere.infra.binder.engine.statement.SQLStatementBinder;
import org.apache.shardingsphere.infra.binder.engine.statement.SQLStatementBinderContext;
import org.apache.shardingsphere.infra.binder.engine.statement.SQLStatementCopyUtils;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dal.PartitionDefinitionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.mysql.dml.MySQLLoadDataStatement;

/**
 * Load data statement binder for MySQL.
 */
public final class MySQLLoadDataStatementBinder implements SQLStatementBinder<MySQLLoadDataStatement> {
    
    @Override
    public MySQLLoadDataStatement bind(final MySQLLoadDataStatement sqlStatement, final SQLStatementBinderContext binderContext) {
        Multimap<CaseInsensitiveString, TableSegmentBinderContext> tableBinderContexts = LinkedHashMultimap.create();
        return copy(sqlStatement, SimpleTableSegmentBinder.bind(sqlStatement.getTable(), binderContext, tableBinderContexts));
    }
    
    private MySQLLoadDataStatement copy(final MySQLLoadDataStatement sqlStatement, final SimpleTableSegment boundTableSegment) {
        MySQLLoadDataStatement result = new MySQLLoadDataStatement(sqlStatement.getDatabaseType(), boundTableSegment);
        result.setStopIndex(sqlStatement.getStopIndex());
        result.setColumnListStartIndex(sqlStatement.getColumnListStartIndex());
        result.setColumnListStopIndex(sqlStatement.getColumnListStopIndex());
        result.setLocal(sqlStatement.isLocal());
        result.setIgnore(sqlStatement.isIgnore());
        result.setReplace(sqlStatement.isReplace());
        sqlStatement.getPartitionDefinition().ifPresent(optional -> result.setPartitionDefinition(new PartitionDefinitionSegment(optional.getStartIndex(), optional.getStopIndex(),
                boundTableSegment, result.getPartitions())));
        result.setFileName(sqlStatement.getFileName());
        result.getPartitions().addAll(sqlStatement.getPartitions());
        sqlStatement.getColumnSeparator().ifPresent(result::setColumnSeparator);
        sqlStatement.getLineDelimiter().ifPresent(result::setLineDelimiter);
        sqlStatement.getIgnoreLines().ifPresent(result::setIgnoreLines);
        result.getColumnList().addAll(sqlStatement.getColumnList());
        sqlStatement.getSetAssignments().ifPresent(result::setSetAssignments);
        sqlStatement.getProperties().ifPresent(result::setProperties);
        SQLStatementCopyUtils.copyAttributes(sqlStatement, result);
        return result;
    }
}
