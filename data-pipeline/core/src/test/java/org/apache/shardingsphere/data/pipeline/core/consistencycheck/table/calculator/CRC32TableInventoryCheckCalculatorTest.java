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

package org.apache.shardingsphere.data.pipeline.core.consistencycheck.table.calculator;

import ch.qos.logback.classic.spi.ThrowableProxy;
import lombok.SneakyThrows;
import org.apache.shardingsphere.data.pipeline.core.consistencycheck.result.TableInventoryCheckCalculatedResult;
import org.apache.shardingsphere.data.pipeline.core.datasource.PipelineDataSource;
import org.apache.shardingsphere.data.pipeline.core.exception.PipelineJobCancelingException;
import org.apache.shardingsphere.data.pipeline.core.exception.data.PipelineTableDataConsistencyCheckLoadingFailedException;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.inventory.query.QueryType;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.inventory.query.calculator.TableInventoryCalculateParameter;
import org.apache.shardingsphere.data.pipeline.core.metadata.model.PipelineColumnMetaData;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.metadata.database.schema.QualifiedTable;
import org.apache.shardingsphere.infra.metadata.identifier.DatabaseIdentifierContextFactory;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.test.infra.framework.extension.log.LogCaptureAssertion;
import org.apache.shardingsphere.test.infra.framework.extension.log.LogCaptureExtension;
import org.apache.shardingsphere.test.infra.framework.extension.log.LogCaptureSettings;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.SQLInvalidAuthorizationSpecException;
import java.sql.SQLRecoverableException;
import java.sql.Types;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith({MockitoExtension.class, LogCaptureExtension.class})
@LogCaptureSettings(suppressOutput = true)
class CRC32TableInventoryCheckCalculatorTest {
    
    private TableInventoryCalculateParameter parameter;
    
    @Mock
    private PipelineDataSource pipelineDataSource;
    
    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private Connection connection;
    
    @BeforeEach
    void setUp() throws SQLException {
        DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "FIXTURE");
        List<PipelineColumnMetaData> uniqueKeys = Collections.singletonList(new PipelineColumnMetaData(1, "id", Types.INTEGER, "integer", false, true, true));
        parameter = new TableInventoryCalculateParameter(pipelineDataSource, new QualifiedTable(null, "foo_tbl"), Arrays.asList("foo_col", "bar_col"), uniqueKeys, QueryType.RANGE_QUERY, null);
        when(pipelineDataSource.getDatabaseType()).thenReturn(databaseType);
        when(pipelineDataSource.getIdentifierContext()).thenReturn(DatabaseIdentifierContextFactory.createDefault());
        when(pipelineDataSource.getConnection()).thenReturn(connection);
    }
    
    @Test
    void assertCalculateSuccess() throws SQLException {
        PreparedStatement preparedStatement0 = mockPreparedStatement(123L);
        when(connection.prepareStatement("SELECT CRC32(foo_col) FROM foo_tbl")).thenReturn(preparedStatement0);
        PreparedStatement preparedStatement1 = mockPreparedStatement(456L);
        when(connection.prepareStatement("SELECT CRC32(bar_col) FROM foo_tbl")).thenReturn(preparedStatement1);
        Iterator<TableInventoryCheckCalculatedResult> actual = new CRC32TableInventoryCheckCalculator().calculate(parameter).iterator();
        assertThat(actual.next().getRecordsCount(), is(10));
        assertFalse(actual.hasNext());
    }
    
    private PreparedStatement mockPreparedStatement(final long expectedCRC32Result) throws SQLException {
        ResultSet resultSet = mock(ResultSet.class);
        PreparedStatement result = mock(PreparedStatement.class, RETURNS_DEEP_STUBS);
        when(result.executeQuery()).thenReturn(resultSet);
        when(resultSet.getLong(1)).thenReturn(expectedCRC32Result);
        when(resultSet.getInt(2)).thenReturn(10);
        return result;
    }
    
    @Test
    void assertCalculateWithCancelingDuringQuery() throws SQLException {
        CRC32TableInventoryCheckCalculator calculator = new CRC32TableInventoryCheckCalculator();
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        when(connection.prepareStatement("SELECT CRC32(foo_col) FROM foo_tbl")).thenReturn(preparedStatement);
        Lock connectionLock = new ReentrantLock();
        CountDownLatch queryStarted = new CountDownLatch(1);
        CountDownLatch queryCanceled = new CountDownLatch(1);
        when(preparedStatement.executeQuery()).thenAnswer(invocation -> executeQueryUntilCanceled(connectionLock, queryStarted, queryCanceled));
        lenient().when(preparedStatement.isClosed()).thenAnswer(invocation -> isClosedAfterQuery(connectionLock));
        doAnswer(invocation -> {
            queryCanceled.countDown();
            return null;
        }).when(preparedStatement).cancel();
        CompletableFuture<Void> cancelFuture = CompletableFuture.runAsync(() -> cancelAfterQueryStarted(calculator, queryStarted));
        Throwable actual = assertThrows(PipelineTableDataConsistencyCheckLoadingFailedException.class, () -> calculator.calculate(parameter)).getCause();
        assertThat(actual.getMessage(), is("Query execution was interrupted"));
        cancelFuture.join();
    }
    
    private ResultSet executeQueryUntilCanceled(final Lock connectionLock, final CountDownLatch queryStarted, final CountDownLatch queryCanceled) throws InterruptedException, SQLException {
        connectionLock.lock();
        try {
            queryStarted.countDown();
            throw new SQLException(queryCanceled.await(5L, TimeUnit.SECONDS) ? "Query execution was interrupted" : "Query was not canceled");
        } finally {
            connectionLock.unlock();
        }
    }
    
    private boolean isClosedAfterQuery(final Lock connectionLock) {
        connectionLock.lock();
        try {
            return false;
        } finally {
            connectionLock.unlock();
        }
    }
    
    @SneakyThrows(InterruptedException.class)
    private void cancelAfterQueryStarted(final CRC32TableInventoryCheckCalculator calculator, final CountDownLatch queryStarted) {
        assertTrue(queryStarted.await(5L, TimeUnit.SECONDS));
        calculator.cancel();
    }
    
    @Test
    void assertCalculateWithCancelingIgnoredByDriver() throws SQLException {
        CRC32TableInventoryCheckCalculator calculator = new CRC32TableInventoryCheckCalculator();
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        when(connection.prepareStatement("SELECT CRC32(foo_col) FROM foo_tbl")).thenReturn(preparedStatement);
        CountDownLatch queryCanceled = new CountDownLatch(1);
        when(preparedStatement.executeQuery()).thenAnswer(invocation -> {
            calculator.cancel();
            throw new SQLException(queryCanceled.await(5L, TimeUnit.SECONDS) ? "Query execution was interrupted" : "Query was not canceled");
        });
        doNothing().doAnswer(invocation -> {
            queryCanceled.countDown();
            return null;
        }).when(preparedStatement).cancel();
        Throwable actual = assertThrows(PipelineTableDataConsistencyCheckLoadingFailedException.class, () -> calculator.calculate(parameter)).getCause();
        assertThat(actual.getMessage(), is("Query execution was interrupted"));
    }
    
    @Test
    void assertCalculateWithCancelingBeforeNextColumn() throws SQLException {
        CRC32TableInventoryCheckCalculator calculator = new CRC32TableInventoryCheckCalculator();
        PreparedStatement preparedStatement0 = mock(PreparedStatement.class);
        when(connection.prepareStatement("SELECT CRC32(foo_col) FROM foo_tbl")).thenReturn(preparedStatement0);
        ResultSet resultSet = mock(ResultSet.class);
        when(preparedStatement0.executeQuery()).thenAnswer(invocation -> {
            calculator.cancel();
            return resultSet;
        });
        PreparedStatement preparedStatement1 = mock(PreparedStatement.class);
        when(connection.prepareStatement("SELECT CRC32(bar_col) FROM foo_tbl")).thenReturn(preparedStatement1);
        assertThrows(PipelineJobCancelingException.class, () -> calculator.calculate(parameter));
        verify(preparedStatement1, never()).executeQuery();
    }
    
    @Test
    void assertCalculateWithCancelingBlockedDuringLastColumn() throws SQLException {
        CRC32TableInventoryCheckCalculator calculator = new CRC32TableInventoryCheckCalculator();
        PreparedStatement preparedStatement0 = mockPreparedStatement(123L);
        when(connection.prepareStatement("SELECT CRC32(foo_col) FROM foo_tbl")).thenReturn(preparedStatement0);
        PreparedStatement preparedStatement1 = mock(PreparedStatement.class);
        when(connection.prepareStatement("SELECT CRC32(bar_col) FROM foo_tbl")).thenReturn(preparedStatement1);
        ResultSet resultSet = mock(ResultSet.class);
        CountDownLatch queryStarted = new CountDownLatch(1);
        CountDownLatch cancelStarted = new CountDownLatch(1);
        CountDownLatch cancelReleased = new CountDownLatch(1);
        when(preparedStatement1.executeQuery()).thenAnswer(invocation -> {
            queryStarted.countDown();
            assertTrue(cancelStarted.await(5L, TimeUnit.SECONDS));
            return resultSet;
        });
        doAnswer(invocation -> {
            cancelStarted.countDown();
            cancelReleased.await(5L, TimeUnit.SECONDS);
            return null;
        }).when(preparedStatement1).cancel();
        CompletableFuture<Void> cancelFuture = CompletableFuture.runAsync(() -> cancelAfterQueryStarted(calculator, queryStarted));
        try {
            assertThrows(PipelineJobCancelingException.class, () -> calculator.calculate(parameter));
        } finally {
            cancelReleased.countDown();
            cancelFuture.join();
        }
    }
    
    @Test
    void assertCalculateWithAnotherCancelRetryBlocked() throws SQLException, InterruptedException {
        PreparedStatement blockedStatement = mock(PreparedStatement.class);
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        when(connection.prepareStatement("SELECT CRC32(foo_col) FROM foo_tbl")).thenReturn(blockedStatement, preparedStatement);
        CountDownLatch blockedQueryReleased = new CountDownLatch(1);
        CRC32TableInventoryCheckCalculator blockedCalculator = new CRC32TableInventoryCheckCalculator();
        mockQueryCanceledWhileExecuting(blockedCalculator, blockedStatement, blockedQueryReleased);
        CountDownLatch retryBlocked = new CountDownLatch(1);
        doNothing().doAnswer(invocation -> {
            retryBlocked.countDown();
            blockedQueryReleased.await(10L, TimeUnit.SECONDS);
            return null;
        }).when(blockedStatement).cancel();
        CompletableFuture<Void> blockedFuture = CompletableFuture.runAsync(() -> assertCanceledByDriver(blockedCalculator));
        try {
            assertTrue(retryBlocked.await(5L, TimeUnit.SECONDS));
            CountDownLatch queryCanceled = new CountDownLatch(1);
            CRC32TableInventoryCheckCalculator calculator = new CRC32TableInventoryCheckCalculator();
            mockQueryCanceledWhileExecuting(calculator, preparedStatement, queryCanceled);
            doNothing().doAnswer(invocation -> countDown(queryCanceled)).when(preparedStatement).cancel();
            assertCanceledByDriver(calculator);
        } finally {
            blockedQueryReleased.countDown();
            blockedFuture.join();
        }
    }
    
    private void mockQueryCanceledWhileExecuting(final CRC32TableInventoryCheckCalculator calculator, final PreparedStatement preparedStatement,
                                                 final CountDownLatch queryCanceled) throws SQLException {
        when(preparedStatement.executeQuery()).thenAnswer(invocation -> {
            calculator.cancel();
            throw new SQLException(queryCanceled.await(8L, TimeUnit.SECONDS) ? "Query execution was interrupted" : "Query was not canceled");
        });
    }
    
    private void assertCanceledByDriver(final CRC32TableInventoryCheckCalculator calculator) {
        Throwable actual = assertThrows(PipelineTableDataConsistencyCheckLoadingFailedException.class, () -> calculator.calculate(parameter)).getCause();
        assertThat(actual.getMessage(), is("Query execution was interrupted"));
    }
    
    private Object countDown(final CountDownLatch latch) {
        latch.countDown();
        return null;
    }
    
    @Test
    void assertCalculateWithRecoverableCancelFailure() throws SQLException {
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        when(connection.prepareStatement("SELECT CRC32(foo_col) FROM foo_tbl")).thenReturn(preparedStatement);
        CountDownLatch queryCanceled = new CountDownLatch(1);
        CRC32TableInventoryCheckCalculator calculator = new CRC32TableInventoryCheckCalculator();
        mockQueryCanceledWhileExecuting(calculator, preparedStatement, queryCanceled);
        doThrow(new SQLRecoverableException("Communications link failure")).doAnswer(invocation -> countDown(queryCanceled)).when(preparedStatement).cancel();
        assertCanceledByDriver(calculator);
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("permanentCancelFailures")
    void assertCalculateWithPermanentCancelFailure(final String name, final Exception cancelFailure) throws SQLException {
        PreparedStatement preparedStatement = mock(PreparedStatement.class);
        when(connection.prepareStatement("SELECT CRC32(foo_col) FROM foo_tbl")).thenReturn(preparedStatement);
        CountDownLatch cancelAttempts = new CountDownLatch(2);
        doAnswer(invocation -> {
            cancelAttempts.countDown();
            throw cancelFailure;
        }).when(preparedStatement).cancel();
        CRC32TableInventoryCheckCalculator calculator = new CRC32TableInventoryCheckCalculator();
        when(preparedStatement.executeQuery()).thenAnswer(invocation -> {
            calculator.cancel();
            assertFalse(cancelAttempts.await(1L, TimeUnit.SECONDS));
            return mock(ResultSet.class);
        });
        assertThrows(PipelineJobCancelingException.class, () -> calculator.calculate(parameter));
    }
    
    private static Stream<Arguments> permanentCancelFailures() {
        return Stream.of(
                Arguments.of("authorization failure", new SQLInvalidAuthorizationSpecException("Access denied", "28000")),
                Arguments.of("unsupported cancellation", new SQLFeatureNotSupportedException("Not supported")),
                Arguments.of("driver runtime failure", new IllegalStateException("Statement is unusable")));
    }
    
    @Test
    void assertCalculateFailed(final LogCaptureAssertion logCaptureAssertion) throws SQLException {
        SQLException expectedException = new SQLException("");
        when(connection.prepareStatement(anyString())).thenThrow(expectedException);
        assertThrows(PipelineTableDataConsistencyCheckLoadingFailedException.class, () -> new CRC32TableInventoryCheckCalculator().calculate(parameter));
        logCaptureAssertion.assertErrorLog(actualException -> assertThat(((ThrowableProxy) actualException).getThrowable(), sameInstance(expectedException)));
    }
}
