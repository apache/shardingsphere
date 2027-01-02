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

package org.apache.shardingsphere.test.e2e.sql.it.protocol;

import com.zaxxer.hikari.HikariDataSource;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.test.e2e.env.runtime.E2ETestEnvironment;
import org.apache.shardingsphere.test.e2e.env.runtime.type.ArtifactEnvironment.Adapter;
import org.apache.shardingsphere.test.e2e.env.runtime.type.ArtifactEnvironment.Mode;
import org.apache.shardingsphere.test.e2e.sql.env.SQLE2EEnvironmentEngine;
import org.apache.shardingsphere.test.e2e.sql.framework.type.SQLCommandType;
import org.firebirdsql.gds.ISCConstants;
import org.firebirdsql.gds.TransactionParameterBuffer;
import org.firebirdsql.gds.impl.wire.WireProtocolConstants;
import org.firebirdsql.gds.impl.wire.XdrOutputStream;
import org.firebirdsql.gds.ng.FbStatement;
import org.firebirdsql.gds.ng.FbTransaction;
import org.firebirdsql.gds.ng.SqlCountProcessor;
import org.firebirdsql.gds.ng.fields.RowValue;
import org.firebirdsql.gds.ng.wire.FbWireDatabase;
import org.firebirdsql.gds.ng.wire.GenericResponse;
import org.firebirdsql.jdbc.FirebirdConnection;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.function.Executable;

import java.io.IOException;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;

@EnabledIf("isEnabled")
class FirebirdStatementHandleE2EIT {
    
    private static final String DATABASE_TYPE = "Firebird";
    
    private static final String SCENARIO = "db";
    
    private static final int NEVER_ALLOCATED_HANDLE = 0x7FFF;
    
    private SQLE2EEnvironmentEngine environmentEngine;
    
    private Connection connection;
    
    private FbWireDatabase database;
    
    @BeforeEach
    void setUp() throws SQLException {
        Mode mode = E2ETestEnvironment.getInstance().getArtifactEnvironment().getModes().iterator().next();
        String key = String.join("-", SQLCommandType.DML.toString(), SCENARIO, Adapter.PROXY.getValue(), DATABASE_TYPE, mode.name());
        environmentEngine = new SQLE2EEnvironmentEngine(key, SCENARIO, TypedSPILoader.getService(DatabaseType.class, DATABASE_TYPE), mode, Adapter.PROXY);
        connection = environmentEngine.getTargetDataSource().getConnection();
        database = (FbWireDatabase) connection.unwrap(FirebirdConnection.class).getFbDatabase();
    }
    
    @AfterEach
    void tearDown() throws SQLException {
        environmentEngine.getTargetDataSource().unwrap(HikariDataSource.class).evictConnection(connection);
    }
    
    @Test
    void assertGetSQLInfoWithNeverAllocatedHandle() {
        assertErrorCode(() -> getInsertCount(NEVER_ALLOCATED_HANDLE), ISCConstants.isc_bad_req_handle);
    }
    
    private void assertErrorCode(final Executable executable, final int expectedErrorCode) {
        assertThat(assertThrows(SQLException.class, executable).getErrorCode(), is(expectedErrorCode));
    }
    
    private long getInsertCount(final int statementHandle) throws SQLException, IOException {
        SqlCountProcessor countProcessor = new SqlCountProcessor();
        XdrOutputStream out = database.getXdrStreamAccess().getXdrOut();
        out.writeInt(WireProtocolConstants.op_info_sql);
        out.writeInt(statementHandle);
        out.writeInt(0);
        out.writeBuffer(countProcessor.getRecordCountInfoItems());
        out.writeInt(64);
        return countProcessor.process(flushAndReadResponse(out).getData()).getLongInsertCount();
    }
    
    private GenericResponse flushAndReadResponse(final XdrOutputStream out) throws SQLException, IOException {
        out.flush();
        return database.readGenericResponse(null);
    }
    
    @Test
    void assertDropWithNeverAllocatedHandle() {
        assertErrorCode(() -> freeStatement(NEVER_ALLOCATED_HANDLE, ISCConstants.DSQL_drop), ISCConstants.isc_bad_req_handle);
    }
    
    private void freeStatement(final int statementHandle, final int option) throws SQLException, IOException {
        XdrOutputStream out = database.getXdrStreamAccess().getXdrOut();
        out.writeInt(WireProtocolConstants.op_free_statement);
        out.writeInt(statementHandle);
        out.writeInt(option);
        flushAndReadResponse(out);
    }
    
    @Test
    void assertGetSQLInfoOfUnpreparedStatement() throws SQLException, IOException {
        int statementHandle = allocateStatement();
        assertErrorCode(() -> getInsertCount(statementHandle), ISCConstants.isc_unprepared_stmt);
        freeStatement(statementHandle, ISCConstants.DSQL_drop);
    }
    
    private int allocateStatement() throws SQLException, IOException {
        XdrOutputStream out = database.getXdrStreamAccess().getXdrOut();
        out.writeInt(WireProtocolConstants.op_allocate_statement);
        out.writeInt(database.getHandle());
        return flushAndReadResponse(out).getObjectHandle();
    }
    
    @Test
    void assertGetSQLInfoAfterDrop() throws SQLException, IOException {
        int statementHandle = allocateStatement();
        freeStatement(statementHandle, ISCConstants.DSQL_drop);
        assertErrorCode(() -> getInsertCount(statementHandle), ISCConstants.isc_bad_req_handle);
    }
    
    @Test
    void assertGetSQLInfoAfterUnprepare() throws SQLException, IOException {
        FbTransaction transaction = startTransaction();
        int statementHandle = allocateStatement();
        prepareStatement(transaction, statementHandle);
        freeStatement(statementHandle, ISCConstants.DSQL_unprepare);
        assertErrorCode(() -> getInsertCount(statementHandle), ISCConstants.isc_unprepared_stmt);
        freeStatement(statementHandle, ISCConstants.DSQL_drop);
        transaction.rollback();
    }
    
    private FbTransaction startTransaction() throws SQLException {
        TransactionParameterBuffer transactionParameterBuffer = database.createTransactionParameterBuffer();
        transactionParameterBuffer.addArgument(ISCConstants.isc_tpb_read_committed);
        transactionParameterBuffer.addArgument(ISCConstants.isc_tpb_rec_version);
        transactionParameterBuffer.addArgument(ISCConstants.isc_tpb_write);
        return database.startTransaction(transactionParameterBuffer);
    }
    
    private void prepareStatement(final FbTransaction transaction, final int statementHandle) throws SQLException, IOException {
        XdrOutputStream out = database.getXdrStreamAccess().getXdrOut();
        out.writeInt(WireProtocolConstants.op_prepare_statement);
        out.writeInt(transaction.getHandle());
        out.writeInt(statementHandle);
        out.writeInt(database.getConnectionDialect());
        out.writeString("INSERT INTO T_OCTETS (ID) VALUES (?)", database.getEncoding());
        out.writeBuffer(new byte[]{ISCConstants.isc_info_sql_stmt_type});
        out.writeInt(64);
        flushAndReadResponse(out);
    }
    
    @Test
    void assertDropWithPlaceholderHandleAfterTransaction() throws SQLException, IOException {
        int statementHandle = allocateStatement();
        FbTransaction transaction = startTransaction();
        assertErrorCode(() -> freeStatement(WireProtocolConstants.INVALID_OBJECT, ISCConstants.DSQL_drop), ISCConstants.isc_bad_req_handle);
        freeStatement(statementHandle, ISCConstants.DSQL_drop);
        transaction.rollback();
    }
    
    @Test
    void assertPrepareWithPlaceholderHandleAfterTransaction() throws SQLException, IOException {
        int statementHandle = allocateStatement();
        FbTransaction transaction = startTransaction();
        assertErrorCode(() -> prepareStatement(transaction, WireProtocolConstants.INVALID_OBJECT), ISCConstants.isc_bad_req_handle);
        assertErrorCode(() -> getInsertCount(statementHandle), ISCConstants.isc_unprepared_stmt);
        freeStatement(statementHandle, ISCConstants.DSQL_drop);
        transaction.rollback();
    }
    
    @Test
    void assertDropWithPlaceholderHandleAfterAllocate() throws SQLException, IOException {
        int statementHandle = allocateStatement();
        freeStatement(WireProtocolConstants.INVALID_OBJECT, ISCConstants.DSQL_drop);
        assertErrorCode(() -> getInsertCount(statementHandle), ISCConstants.isc_bad_req_handle);
    }
    
    @Test
    void assertCommitAfterInvalidHandle() throws SQLException, IOException {
        try {
            FbTransaction transaction = startTransaction();
            FbStatement statement = executeInsert(transaction, 4101);
            assertThat(getInsertCount(WireProtocolConstants.INVALID_OBJECT), is(1L));
            statement.close();
            assertErrorCode(() -> getInsertCount(NEVER_ALLOCATED_HANDLE), ISCConstants.isc_bad_req_handle);
            assertErrorCode(() -> freeStatement(NEVER_ALLOCATED_HANDLE, ISCConstants.DSQL_drop), ISCConstants.isc_bad_req_handle);
            assertErrorCode(() -> prepareStatement(transaction, NEVER_ALLOCATED_HANDLE), ISCConstants.isc_bad_req_handle);
            executeInsert(transaction, 4102).close();
            transaction.commit();
            assertInsertedRows();
        } finally {
            deleteInsertedRows();
        }
    }
    
    private FbStatement executeInsert(final FbTransaction transaction, final int id) throws SQLException {
        FbStatement result = database.createStatement(transaction);
        result.prepare(String.format("INSERT INTO T_OCTETS (ID) VALUES (%d)", id));
        result.execute(RowValue.EMPTY_ROW_VALUE);
        return result;
    }
    
    private void assertInsertedRows() throws SQLException {
        try (
                Connection actualConnection = environmentEngine.getActualDataSourceMap().get("db_0").getConnection();
                Statement statement = actualConnection.createStatement();
                ResultSet resultSet = statement.executeQuery("SELECT ID FROM T_OCTETS WHERE ID IN (4101, 4102) ORDER BY ID")) {
            resultSet.next();
            assertThat(resultSet.getInt("ID"), is(4101));
            resultSet.next();
            assertThat(resultSet.getInt("ID"), is(4102));
        }
    }
    
    private void deleteInsertedRows() throws SQLException {
        try (Connection actualConnection = environmentEngine.getActualDataSourceMap().get("db_0").getConnection(); Statement statement = actualConnection.createStatement()) {
            statement.executeUpdate("DELETE FROM T_OCTETS WHERE ID IN (4101, 4102)");
        }
    }
    
    private static boolean isEnabled() {
        E2ETestEnvironment environment = E2ETestEnvironment.getInstance();
        return environment.isValid() && environment.getScenarios().contains(SCENARIO) && environment.getArtifactEnvironment().getAdapters().contains(Adapter.PROXY.getValue())
                && environment.getArtifactEnvironment().getDatabaseTypes().contains(TypedSPILoader.getService(DatabaseType.class, DATABASE_TYPE));
    }
}
