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

package org.apache.shardingsphere.sharding.rewrite.token.generator.impl;

import lombok.RequiredArgsConstructor;
import lombok.Setter;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.binder.context.segment.select.orderby.OrderByItem;
import org.apache.shardingsphere.infra.binder.context.statement.SQLStatementContext;
import org.apache.shardingsphere.infra.binder.context.statement.type.dml.SelectStatementContext;
import org.apache.shardingsphere.infra.rewrite.sql.token.common.generator.OptionalSQLTokenGenerator;
import org.apache.shardingsphere.infra.rewrite.sql.token.common.generator.aware.RouteContextAware;
import org.apache.shardingsphere.infra.route.context.RouteContext;
import org.apache.shardingsphere.infra.route.context.RouteUnit;
import org.apache.shardingsphere.sharding.rewrite.token.generator.IgnoreForSingleRoute;
import org.apache.shardingsphere.sharding.rewrite.token.pojo.OrderByToken;
import org.apache.shardingsphere.sharding.rewrite.token.pojo.ShardingTokenUtils;
import org.apache.shardingsphere.sharding.rule.ShardingRule;
import org.apache.shardingsphere.sql.parser.statement.core.extractor.TableExtractor;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.ColumnOrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.ExpressionOrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.OwnerSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.Map;
import java.util.Optional;

/**
 * Sharding order by token generator.
 */
@HighFrequencyInvocation
@RequiredArgsConstructor
@Setter
public final class ShardingOrderByTokenGenerator implements OptionalSQLTokenGenerator<SelectStatementContext>, IgnoreForSingleRoute, RouteContextAware {
    
    private final ShardingRule rule;
    
    private RouteContext routeContext;
    
    @Override
    public boolean isGenerateSQLToken(final SQLStatementContext sqlStatementContext) {
        return sqlStatementContext instanceof SelectStatementContext && ((SelectStatementContext) sqlStatementContext).getOrderByContext().isGenerated();
    }
    
    @Override
    public OrderByToken generateSQLToken(final SelectStatementContext selectStatementContext) {
        TableExtractor tableExtractor = new TableExtractor();
        tableExtractor.extractTablesFromSelect(selectStatementContext.getSqlStatement());
        Map<RouteUnit, Collection<String>> orderByItems = new HashMap<>(routeContext.getRouteUnits().size(), 1F);
        for (RouteUnit each : routeContext.getRouteUnits()) {
            orderByItems.put(each, getOrderByItems(selectStatementContext, tableExtractor, ShardingTokenUtils.getLogicAndActualTableMap(each, selectStatementContext, rule)));
        }
        return new OrderByToken(getGenerateOrderByStartIndex(selectStatementContext), getOrderByItems(selectStatementContext, tableExtractor, Collections.emptyMap()), orderByItems);
    }
    
    private Collection<String> getOrderByItems(final SelectStatementContext selectStatementContext, final TableExtractor tableExtractor, final Map<String, String> logicAndActualTables) {
        Collection<String> result = new LinkedList<>();
        for (OrderByItem each : selectStatementContext.getOrderByContext().getItems()) {
            result.add(String.join(" ", getColumnLabel(each, tableExtractor, logicAndActualTables), each.getSegment().getOrderDirection().name()));
        }
        return result;
    }
    
    private String getColumnLabel(final OrderByItem orderByItem, final TableExtractor tableExtractor, final Map<String, String> logicAndActualTables) {
        if (orderByItem.getSegment() instanceof ColumnOrderByItemSegment) {
            return getColumnLabel((ColumnOrderByItemSegment) orderByItem.getSegment(), tableExtractor, logicAndActualTables);
        }
        if (orderByItem.getSegment() instanceof ExpressionOrderByItemSegment) {
            return ((ExpressionOrderByItemSegment) orderByItem.getSegment()).getText();
        }
        return String.valueOf(orderByItem.getIndex());
    }
    
    private String getColumnLabel(final ColumnOrderByItemSegment columnOrderByItemSegment, final TableExtractor tableExtractor, final Map<String, String> logicAndActualTables) {
        Optional<OwnerSegment> owner = columnOrderByItemSegment.getColumn().getOwner();
        if (!owner.isPresent() || !tableExtractor.needRewrite(owner.get()) || !logicAndActualTables.containsKey(owner.get().getIdentifier().getValue())) {
            return columnOrderByItemSegment.getText();
        }
        Collection<String> result = new LinkedList<>();
        result.add(owner.get().getIdentifier().getQuoteCharacter().wrap(logicAndActualTables.get(owner.get().getIdentifier().getValue())));
        result.add(columnOrderByItemSegment.getColumn().getIdentifier().getValueWithQuoteCharacters());
        if (null != columnOrderByItemSegment.getColumn().getNestedObjectAttributes()) {
            columnOrderByItemSegment.getColumn().getNestedObjectAttributes().forEach(each -> result.add(each.getValueWithQuoteCharacters()));
        }
        return String.join(".", result);
    }
    
    private int getGenerateOrderByStartIndex(final SelectStatementContext selectStatementContext) {
        return getLastClauseStopIndex(selectStatementContext) + 1;
    }
    
    private int getLastClauseStopIndex(final SelectStatementContext selectStatementContext) {
        SelectStatement sqlStatement = selectStatementContext.getSqlStatement();
        if (sqlStatement.getWindow().isPresent()) {
            return sqlStatement.getWindow().get().getStopIndex();
        }
        if (sqlStatement.getHaving().isPresent()) {
            return sqlStatement.getHaving().get().getStopIndex();
        }
        if (sqlStatement.getGroupBy().isPresent()) {
            return sqlStatement.getGroupBy().get().getStopIndex();
        }
        return sqlStatement.getWhere().isPresent() ? sqlStatement.getWhere().get().getStopIndex() : getLastTableStopIndex(selectStatementContext.getTablesContext().getSimpleTables());
    }
    
    private int getLastTableStopIndex(final Collection<SimpleTableSegment> tables) {
        Iterator<SimpleTableSegment> iterator = tables.iterator();
        if (!iterator.hasNext()) {
            return 0;
        }
        int result = iterator.next().getStopIndex();
        while (iterator.hasNext()) {
            result = Math.max(result, iterator.next().getStopIndex());
        }
        return result;
    }
}
