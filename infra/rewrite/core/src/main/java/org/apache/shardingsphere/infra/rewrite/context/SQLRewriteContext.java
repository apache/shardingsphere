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

package org.apache.shardingsphere.infra.rewrite.context;

import lombok.AccessLevel;
import lombok.Getter;
import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.InsertStatementContext;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.rewrite.parameter.builder.ParameterBuilder;
import org.apache.shardingsphere.infra.rewrite.parameter.builder.impl.GroupedParameterBuilder;
import org.apache.shardingsphere.infra.rewrite.parameter.builder.impl.StandardParameterBuilder;
import org.apache.shardingsphere.infra.rewrite.sql.token.common.generator.SQLTokenGenerator;
import org.apache.shardingsphere.infra.rewrite.sql.token.common.generator.SQLTokenGenerators;
import org.apache.shardingsphere.infra.rewrite.sql.token.common.pojo.SQLToken;
import org.apache.shardingsphere.infra.session.connection.ConnectionContext;
import org.apache.shardingsphere.infra.session.query.QueryContext;
import org.apache.shardingsphere.sql.parser.statement.core.segment.SQLSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.assignment.ColumnAssignmentSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.OnDuplicateKeyColumnsSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.predicate.WhereSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.ParameterMarkerSegment;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * SQL rewrite context.
 */
@Getter
public final class SQLRewriteContext {
    
    private final ShardingSphereDatabase database;
    
    private final SQLStatementContext sqlStatementContext;
    
    private final String sql;
    
    private final List<Object> parameters;
    
    private final ParameterBuilder parameterBuilder;
    
    private final List<SQLToken> sqlTokens = new ArrayList<>();
    
    @Getter(AccessLevel.NONE)
    private final SQLTokenGenerators sqlTokenGenerators = new SQLTokenGenerators();
    
    private final ConnectionContext connectionContext;
    
    public SQLRewriteContext(final ShardingSphereDatabase database, final QueryContext queryContext) {
        this.database = database;
        sqlStatementContext = queryContext.getSqlStatementContext();
        sql = queryContext.getSql();
        parameters = queryContext.getParameters();
        connectionContext = queryContext.getConnectionContext();
        parameterBuilder = containsGroupedParameter(sqlStatementContext) ? buildGroupedParameterBuilder(sqlStatementContext) : new StandardParameterBuilder(parameters);
    }
    
    private boolean containsGroupedParameter(final SQLStatementContext sqlStatementContext) {
        return containsInsertValues(sqlStatementContext);
    }
    
    private GroupedParameterBuilder buildGroupedParameterBuilder(final SQLStatementContext sqlStatementContext) {
        List<List<Object>> groupedParams = new ArrayList<>();
        List<Object> beforeGenericParams = new ArrayList<>();
        List<Object> afterGenericParams = new ArrayList<>();
        if (sqlStatementContext instanceof InsertStatementContext) {
            groupedParams.addAll(((InsertStatementContext) sqlStatementContext).getGroupedParameters());
            InsertStatementContext insertStatementContext = (InsertStatementContext) sqlStatementContext;
            if (!insertStatementContext.getInsertValueContexts().isEmpty()) {
                beforeGenericParams.addAll(parameters.subList(0, insertStatementContext.getInsertValueContexts().get(0).getParametersOffset()));
            } else if (insertStatementContext.getSqlStatement().getTable().isPresent()) {
                appendDefaultValuesBeforeParameters(insertStatementContext, beforeGenericParams);
            }
            appendOnConflictTargetParameters(insertStatementContext, afterGenericParams);
            afterGenericParams.addAll(insertStatementContext.getOnDuplicateKeyUpdateParameters());
            insertStatementContext.getSqlStatement().getWhere().ifPresent(optional -> appendSegmentParameters(insertStatementContext, optional, afterGenericParams));
            if (!parameters.isEmpty()) {
                insertStatementContext.getSqlStatement().getReturning().ifPresent(optional -> appendSegmentParameters(insertStatementContext, optional, afterGenericParams));
            }
        }
        return new GroupedParameterBuilder(groupedParams, beforeGenericParams, afterGenericParams);
    }
    
    private void appendDefaultValuesBeforeParameters(final InsertStatementContext sqlStatementContext, final Collection<Object> beforeGenericParams) {
        int tableStartIndex = sqlStatementContext.getSqlStatement().getTable().get().getStartIndex();
        for (ParameterMarkerSegment each : sqlStatementContext.getSqlStatement().getParameterMarkers()) {
            if (each.getStartIndex() < tableStartIndex) {
                beforeGenericParams.add(parameters.get(each.getParameterIndex()));
            }
        }
    }
    
    private void appendOnConflictTargetParameters(final InsertStatementContext insertStatementContext, final List<Object> afterGenericParams) {
        if (!insertStatementContext.getSqlStatement().getOnDuplicateKeyColumns().isPresent()) {
            return;
        }
        OnDuplicateKeyColumnsSegment conflict = insertStatementContext.getSqlStatement().getOnDuplicateKeyColumns().get();
        int actionStartIndex = insertStatementContext.getSqlStatement().getWhere().map(WhereSegment::getStartIndex).orElse(Integer.MAX_VALUE);
        for (ColumnAssignmentSegment each : conflict.getColumns()) {
            actionStartIndex = Math.min(actionStartIndex, each.getStartIndex());
        }
        for (ParameterMarkerSegment each : insertStatementContext.getSqlStatement().getParameterMarkers()) {
            if (each.getStartIndex() >= conflict.getStartIndex() && each.getStopIndex() <= conflict.getStopIndex() && each.getStartIndex() < actionStartIndex) {
                afterGenericParams.add(parameters.get(each.getParameterIndex()));
            }
        }
    }
    
    private void appendSegmentParameters(final InsertStatementContext insertStatementContext, final SQLSegment segment, final Collection<Object> afterGenericParams) {
        for (ParameterMarkerSegment each : insertStatementContext.getSqlStatement().getParameterMarkers()) {
            if (each.getStartIndex() >= segment.getStartIndex() && each.getStopIndex() <= segment.getStopIndex()) {
                afterGenericParams.add(parameters.get(each.getParameterIndex()));
            }
        }
    }
    
    private boolean containsInsertValues(final SQLStatementContext sqlStatementContext) {
        if (!(sqlStatementContext instanceof InsertStatementContext)) {
            return false;
        }
        return null == ((InsertStatementContext) sqlStatementContext).getInsertSelectContext();
    }
    
    /**
     * Add SQL token generators.
     *
     * @param sqlTokenGenerators SQL token generators
     */
    public void addSQLTokenGenerators(final Collection<SQLTokenGenerator> sqlTokenGenerators) {
        this.sqlTokenGenerators.addAll(sqlTokenGenerators);
    }
    
    /**
     * Generate SQL tokens.
     */
    public void generateSQLTokens() {
        sqlTokens.addAll(sqlTokenGenerators.generateSQLTokens(database, sqlStatementContext, parameters, connectionContext));
    }
}
