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

import org.apache.shardingsphere.driver.executor.callback.add.StatementAddCallback;
import org.apache.shardingsphere.driver.executor.callback.execute.StatementExecuteCallback;
import org.apache.shardingsphere.driver.executor.callback.execute.StatementExecuteUpdateCallback;
import org.apache.shardingsphere.driver.executor.callback.replay.StatementReplayCallback;
import org.apache.shardingsphere.driver.executor.engine.DriverExecuteExecutor;
import org.apache.shardingsphere.driver.executor.engine.DriverExecuteQueryExecutor;
import org.apache.shardingsphere.driver.executor.engine.DriverExecuteUpdateExecutor;
import org.apache.shardingsphere.driver.executor.engine.transaction.DriverTransactionSQLStatementExecutor;
import org.apache.shardingsphere.driver.jdbc.core.connection.ShardingSphereConnection;
import org.apache.shardingsphere.driver.jdbc.core.statement.StatementManager;
import org.apache.shardingsphere.infra.executor.audit.SQLAuditEngine;
import org.apache.shardingsphere.infra.executor.sql.prepare.driver.jdbc.JDBCDriverType;
import org.apache.shardingsphere.infra.executor.sql.prepare.driver.jdbc.StatementOption;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.session.query.QueryContext;
import org.apache.shardingsphere.sqlfederation.engine.SQLFederationEngine;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import java.sql.SQLException;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class DriverExecutorFacadeTest {
    
    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void assertInsertValueSplitStateFollowsLatestExecution() throws SQLException {
        ShardingSphereConnection connection = mock(ShardingSphereConnection.class, RETURNS_DEEP_STUBS);
        when(connection.getContextManager().getMetaDataContexts().getMetaData().getProps().<Integer>getValue(any())).thenReturn(1);
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        ShardingSphereMetaData metaData = mock(ShardingSphereMetaData.class, RETURNS_DEEP_STUBS);
        QueryContext queryContext = mock(QueryContext.class, RETURNS_DEEP_STUBS);
        try (
                MockedConstruction<SQLFederationEngine> ignoredFederationEngines = mockConstruction(SQLFederationEngine.class);
                MockedConstruction<DriverExecuteQueryExecutor> ignoredQueryExecutors = mockConstruction(DriverExecuteQueryExecutor.class);
                MockedConstruction<DriverExecuteUpdateExecutor> updateExecutors = mockConstruction(DriverExecuteUpdateExecutor.class);
                MockedConstruction<DriverExecuteExecutor> executeExecutors = mockConstruction(DriverExecuteExecutor.class);
                MockedConstruction<DriverTransactionSQLStatementExecutor> ignoredTransactionExecutors = mockConstruction(DriverTransactionSQLStatementExecutor.class);
                MockedStatic<SQLAuditEngine> ignoredAuditEngine = mockStatic(SQLAuditEngine.class)) {
            DriverExecutorFacade facade = new DriverExecutorFacade(connection, mock(StatementOption.class), mock(StatementManager.class), JDBCDriverType.STATEMENT, database);
            DriverExecuteUpdateExecutor updateExecutor = updateExecutors.constructed().get(0);
            when(updateExecutor.executeUpdate(any(), any(), any(), any(), any(), any())).thenReturn(1);
            when(updateExecutor.isInsertValueSplit()).thenReturn(true);
            DriverExecuteExecutor executeExecutor = executeExecutors.constructed().get(0);
            when(executeExecutor.execute(any(), any(), any(), any(), any(), any())).thenReturn(false);
            when(executeExecutor.isInsertValueSplit()).thenReturn(false);
            assertThat(facade.executeUpdate(database, metaData, queryContext, mock(StatementExecuteUpdateCallback.class),
                    mock(StatementAddCallback.class), mock(StatementReplayCallback.class)), is(1));
            assertTrue(facade.isInsertValueSplit());
            assertFalse(facade.execute(database, metaData, queryContext, mock(StatementExecuteCallback.class), mock(StatementAddCallback.class), mock(StatementReplayCallback.class)));
            assertFalse(facade.isInsertValueSplit());
        }
    }
}
