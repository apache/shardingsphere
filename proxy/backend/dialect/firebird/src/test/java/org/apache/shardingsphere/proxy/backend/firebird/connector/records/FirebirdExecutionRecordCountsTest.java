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

package org.apache.shardingsphere.proxy.backend.firebird.connector.records;

import org.apache.shardingsphere.database.connector.core.spi.DatabaseTypedSPILoader;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.proxy.backend.connector.records.DialectExecutionRecordCounts;
import org.apache.shardingsphere.proxy.backend.connector.records.ExecutionRecordCounts;
import org.firebirdsql.jdbc.FirebirdStatement;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.sql.Statement;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FirebirdExecutionRecordCountsTest {
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "Firebird");
    
    private final DialectExecutionRecordCounts recordCounts = DatabaseTypedSPILoader.getService(DialectExecutionRecordCounts.class, databaseType);
    
    @Test
    void assertGetRecordCounts() throws SQLException {
        Statement statement = mock(Statement.class);
        FirebirdStatement firebirdStatement = mock(FirebirdStatement.class);
        when(statement.unwrap(FirebirdStatement.class)).thenReturn(firebirdStatement);
        when(firebirdStatement.getInsertedRowsCount()).thenReturn(1);
        when(firebirdStatement.getUpdatedRowsCount()).thenReturn(2);
        ExecutionRecordCounts actual = recordCounts.getRecordCounts(statement);
        assertThat(actual.getInserted(), is(1L));
        assertThat(actual.getUpdated(), is(2L));
    }
}
