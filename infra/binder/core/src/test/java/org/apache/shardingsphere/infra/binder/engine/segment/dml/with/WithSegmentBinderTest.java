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

package org.apache.shardingsphere.infra.binder.engine.segment.dml.with;

import com.cedarsoftware.util.CaseInsensitiveMap.CaseInsensitiveString;
import com.google.common.collect.LinkedHashMultimap;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.binder.engine.segment.dml.from.context.TableSegmentBinderContext;
import org.apache.shardingsphere.infra.binder.engine.statement.SQLStatementBinderContext;
import org.apache.shardingsphere.infra.exception.kernel.syntax.DuplicateCommonTableExpressionAliasException;
import org.apache.shardingsphere.infra.hint.HintValueContext;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.complex.CommonTableExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.AliasSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.WithSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

class WithSegmentBinderTest {
    
    @Test
    void assertPostgreSQLRejectsCaseInsensitiveDuplicateAliasesInSameWithClause() {
        DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "PostgreSQL");
        SelectStatement statement = SelectStatement.builder().databaseType(databaseType).build();
        SQLStatementBinderContext binderContext = new SQLStatementBinderContext(mock(ShardingSphereMetaData.class), "foo_db", new HintValueContext(), statement);
        CommonTableExpressionSegment first = new CommonTableExpressionSegment(5, 10, new AliasSegment(5, 7, new IdentifierValue("cte")), null, null);
        CommonTableExpressionSegment second = new CommonTableExpressionSegment(12, 17, new AliasSegment(12, 14, new IdentifierValue("CTE")), null, null);
        WithSegment with = new WithSegment(0, 17, Arrays.asList(first, second), false);
        assertThrows(DuplicateCommonTableExpressionAliasException.class, () -> WithSegmentBinder.bind(with, binderContext, LinkedHashMultimap.create()));
    }
    
    @Test
    void assertPostgreSQLRejectsRecursiveAliasShadowingEnclosingBinding() {
        DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "PostgreSQL");
        SelectStatement statement = SelectStatement.builder().databaseType(databaseType).build();
        SQLStatementBinderContext binderContext = new SQLStatementBinderContext(mock(ShardingSphereMetaData.class), "foo_db", new HintValueContext(), statement);
        binderContext.getExternalTableBinderContexts().put(CaseInsensitiveString.of("cte"), mock(TableSegmentBinderContext.class));
        CommonTableExpressionSegment local = new CommonTableExpressionSegment(5, 10, new AliasSegment(5, 7, new IdentifierValue("CTE")), null, null);
        WithSegment with = new WithSegment(0, 10, Collections.singletonList(local), true);
        assertThrows(DuplicateCommonTableExpressionAliasException.class, () -> WithSegmentBinder.bind(with, binderContext, LinkedHashMultimap.create()));
    }
}
