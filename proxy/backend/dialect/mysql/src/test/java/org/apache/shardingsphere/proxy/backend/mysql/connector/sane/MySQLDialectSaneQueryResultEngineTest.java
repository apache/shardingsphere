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

package org.apache.shardingsphere.proxy.backend.mysql.connector.sane;

import org.apache.shardingsphere.database.connector.core.spi.DatabaseTypedSPILoader;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.executor.sql.execute.result.ExecuteResult;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.impl.raw.type.RawMemoryQueryResult;
import org.apache.shardingsphere.infra.executor.sql.execute.result.update.UpdateResult;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.proxy.backend.connector.sane.DialectSaneQueryResultEngine;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dal.VariableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ExpressionProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ProjectionsSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ShorthandProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.TableNameSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dal.SetStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.InsertStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.MySQLShowOtherStatement;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.Collections;
import java.util.Optional;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MySQLDialectSaneQueryResultEngineTest {
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "MySQL");
    
    private final DialectSaneQueryResultEngine engine = DatabaseTypedSPILoader.getService(DialectSaneQueryResultEngine.class, databaseType);
    
    @Test
    void assertGetSaneQueryResultForSyntaxError() {
        SQLException ex = new SQLException("", "", 1064, null);
        assertThat(engine.getSaneQueryResult(null, ex), is(Optional.empty()));
    }
    
    @Test
    void assertGetSaneQueryResultForSelectStatementWithFrom() {
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).from(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("t")))).build();
        assertThat(engine.getSaneQueryResult(selectStatement, new SQLException("")), is(Optional.empty()));
    }
    
    @Test
    void assertGetSaneQueryResultWithExpressionProjections() {
        SelectStatement selectStatement = createSelectWithExpressionProjections();
        Optional<ExecuteResult> actual = engine.getSaneQueryResult(selectStatement, new SQLException(""));
        assertTrue(actual.isPresent());
        assertThat(actual.get(), isA(RawMemoryQueryResult.class));
        RawMemoryQueryResult actualResult = (RawMemoryQueryResult) actual.get();
        assertThat(actualResult.getRowCount(), is(1L));
        assertTrue(actualResult.next());
        assertThat(actualResult.getValue(1, String.class), is("0"));
        assertThat(actualResult.getValue(2, String.class), is("1"));
        assertFalse(actualResult.next());
    }
    
    private SelectStatement createSelectWithExpressionProjections() {
        SelectStatement result = SelectStatement.builder().databaseType(databaseType).projections(new ProjectionsSegment(0, 0)).build();
        result.getProjections().getProjections().add(new ExpressionProjectionSegment(0, 0, "@@session.transaction_read_only", new VariableSegment(0, 0, "transaction_read_only")));
        result.getProjections().getProjections().add(new ExpressionProjectionSegment(0, 0, "unknown_variable"));
        return result;
    }
    
    @Test
    void assertGetSaneQueryResultWithUnsupportedProjection() {
        SelectStatement selectStatement = createSelectWithExpressionProjections();
        selectStatement.getProjections().getProjections().add(new ShorthandProjectionSegment(0, 0));
        assertThat(engine.getSaneQueryResult(selectStatement, new SQLException("")), is(Optional.empty()));
    }
    
    @Test
    void assertGetSaneQueryResultForSelectNoProjectionsStatementWithoutFrom() {
        SelectStatement selectStatement = SelectStatement.builder().databaseType(databaseType).projections(new ProjectionsSegment(0, 0)).build();
        assertThat(engine.getSaneQueryResult(selectStatement, new SQLException("")), is(Optional.empty()));
    }
    
    @Test
    void assertGetSaneQueryResultForSetStatement() {
        Optional<ExecuteResult> actual = engine.getSaneQueryResult(new SetStatement(databaseType, Collections.emptyList()), new SQLException(""));
        assertTrue(actual.isPresent());
        assertThat(actual.get(), isA(UpdateResult.class));
    }
    
    @Test
    void assertGetSaneQueryResultForShowOtherStatement() {
        Optional<ExecuteResult> actual = engine.getSaneQueryResult(new MySQLShowOtherStatement(databaseType), new SQLException(""));
        assertTrue(actual.isPresent());
        assertThat(actual.get(), isA(RawMemoryQueryResult.class));
        RawMemoryQueryResult actualResult = (RawMemoryQueryResult) actual.get();
        assertThat(actualResult.getRowCount(), is(1L));
        assertTrue(actualResult.next());
        assertThat(actualResult.getValue(1, String.class), is("1"));
        assertFalse(actualResult.next());
    }
    
    @Test
    void assertGetSaneQueryResultForOtherStatements() {
        assertThat(engine.getSaneQueryResult(InsertStatement.builder().databaseType(databaseType).build(), new SQLException("")), is(Optional.empty()));
    }
    
    @Test
    void assertGetType() {
        assertThat(engine.getType().getType(), is("MySQL"));
    }
}
