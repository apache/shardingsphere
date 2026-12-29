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

import org.apache.commons.text.RandomStringGenerator;
import org.apache.shardingsphere.data.pipeline.core.consistencycheck.ConsistencyCheckJobItemProgressContext;
import org.apache.shardingsphere.data.pipeline.core.consistencycheck.position.TableCheckRangePosition;
import org.apache.shardingsphere.data.pipeline.core.consistencycheck.result.RecordTableInventoryCheckCalculatedResult;
import org.apache.shardingsphere.data.pipeline.core.consistencycheck.result.TableInventoryCheckCalculatedResult;
import org.apache.shardingsphere.data.pipeline.core.consistencycheck.table.TableDataConsistencyChecker;
import org.apache.shardingsphere.data.pipeline.core.consistencycheck.table.TableInventoryCheckParameter;
import org.apache.shardingsphere.data.pipeline.core.datasource.PipelineDataSource;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.inventory.query.QueryType;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.inventory.query.Range;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.inventory.query.StreamingRangeType;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.inventory.query.calculator.TableInventoryCalculateParameter;
import org.apache.shardingsphere.data.pipeline.core.ingest.position.type.pk.UniqueKeyIngestPosition;
import org.apache.shardingsphere.data.pipeline.core.metadata.model.PipelineColumnMetaData;
import org.apache.shardingsphere.data.pipeline.core.util.DataSourceTestUtils;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.metadata.database.schema.QualifiedTable;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.infra.util.close.QuietlyCloser;
import org.apache.shardingsphere.infra.util.props.PropertiesBuilder;
import org.apache.shardingsphere.infra.util.props.PropertiesBuilder.Property;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecordTableInventoryCheckCalculatorTest {
    
    private static PipelineDataSource dataSource;
    
    @BeforeAll
    static void setUp() throws Exception {
        String databaseName = "check_calc_" + RandomStringGenerator.builder().withinRange('a', 'z').build().generate(9);
        dataSource = new PipelineDataSource(DataSourceTestUtils.createHikariDataSource(databaseName), TypedSPILoader.getService(DatabaseType.class, "H2"));
        createTableAndInitData(dataSource);
    }
    
    private static void createTableAndInitData(final PipelineDataSource dataSource) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            String sql = "CREATE TABLE t_order (user_id INT NOT NULL, order_id INT, status VARCHAR(12), PRIMARY KEY (user_id, order_id))";
            connection.createStatement().execute(sql);
            PreparedStatement preparedStatement = connection.prepareStatement("INSERT INTO t_order (user_id, order_id, status) VALUES (?, ?, ?)");
            insertRecord(preparedStatement, 1, 1);
            insertRecord(preparedStatement, 2, 2);
            insertRecord(preparedStatement, 3, 3);
            insertRecord(preparedStatement, 3, 4);
            insertRecord(preparedStatement, 3, 5);
            insertRecord(preparedStatement, 3, 6);
            insertRecord(preparedStatement, 3, 7);
            insertRecord(preparedStatement, 4, 8);
            insertRecord(preparedStatement, 5, 9);
            insertRecord(preparedStatement, 6, 10);
        }
    }
    
    private static void insertRecord(final PreparedStatement preparedStatement, final int userId, final int orderId) throws SQLException {
        preparedStatement.setInt(1, userId);
        preparedStatement.setInt(2, orderId);
        preparedStatement.setString(3, "OK");
        preparedStatement.executeUpdate();
    }
    
    @AfterAll
    static void tearDown() {
        dataSource.close();
    }
    
    @ParameterizedTest(name = "{0} after order {1}")
    @CsvSource({"SMALL,0,4", "LARGE,0,4", "SMALL,4,8", "LARGE,4,8"})
    void assertCalculateOfRangeQueryWithOrderIdUniqueKey(final StreamingRangeType streamingRangeType, final int lowerBound, final int expectedMaxOrderId) {
        RecordTableInventoryCheckCalculator calculator = new RecordTableInventoryCheckCalculator(4, streamingRangeType);
        TableInventoryCalculateParameter param = new TableInventoryCalculateParameter(dataSource, new QualifiedTable(null, "t_order"), Collections.emptyList(), buildOrderIdUniqueKey(),
                QueryType.RANGE_QUERY, null);
        param.setRange(Range.openClosed(lowerBound, null));
        Optional<TableInventoryCheckCalculatedResult> actual = calculator.calculateChunk(param);
        QuietlyCloser.close(param.getCalculationContext());
        assertTrue(actual.isPresent());
        assertThat(actual.get().getRecordsCount(), is(4));
        assertTrue(actual.get().getMaxUniqueKeyValue().isPresent());
        assertThat(actual.get().getMaxUniqueKeyValue().get(), is(expectedMaxOrderId));
    }
    
    @Test
    void assertCalculateOfRangeQueryWithOnlyUpperBound() {
        RecordTableInventoryCheckCalculator calculator = new RecordTableInventoryCheckCalculator(10, 1, StreamingRangeType.SMALL);
        TableInventoryCalculateParameter param = new TableInventoryCalculateParameter(dataSource, new QualifiedTable(null, "t_order"), Collections.emptyList(), buildUserIdUniqueKey(),
                QueryType.RANGE_QUERY, null);
        param.setRange(Range.openClosed(null, 3));
        Optional<TableInventoryCheckCalculatedResult> actual = calculator.calculateChunk(param);
        QuietlyCloser.close(param.getCalculationContext());
        assertTrue(actual.isPresent());
        assertThat(actual.get().getRecordsCount(), is(7));
        assertTrue(actual.get().getMaxUniqueKeyValue().isPresent());
        assertThat(actual.get().getMaxUniqueKeyValue().get(), is(3));
    }
    
    @ParameterizedTest(name = "{0} inclusive lower bound={1}")
    @CsvSource({"SMALL,true,8", "LARGE,true,8", "SMALL,false,3", "LARGE,false,3"})
    void assertCalculateOfRangeQueryWithMultiColumnUniqueKeys(final StreamingRangeType streamingRangeType, final boolean lowerInclusive, final int expectedRecordsCount) {
        RecordTableInventoryCheckCalculator calculator = new RecordTableInventoryCheckCalculator(1000, streamingRangeType);
        TableInventoryCalculateParameter param = new TableInventoryCalculateParameter(dataSource, new QualifiedTable(null, "t_order"), Collections.emptyList(), buildMultiColumnUniqueKeys(),
                QueryType.RANGE_QUERY, null);
        param.setRange(lowerInclusive ? Range.closed(3, 6) : Range.openClosed(3, 6));
        Optional<TableInventoryCheckCalculatedResult> actual = calculator.calculateChunk(param);
        QuietlyCloser.close(param.getCalculationContext());
        assertTrue(actual.isPresent());
        assertThat(actual.get().getRecordsCount(), is(expectedRecordsCount));
        assertTrue(actual.get().getMaxUniqueKeyValue().isPresent());
        assertThat(actual.get().getMaxUniqueKeyValue().get(), is(6));
    }
    
    @ParameterizedTest(name = "{0} [{1}, {2}]")
    @CsvSource({"SMALL,3,4,4", "LARGE,3,4,4", "SMALL,5,6,4", "LARGE,5,6,4", "SMALL,5,7,5", "LARGE,5,7,5"})
    void assertCalculateClosedRangeWithMultiColumnKeys(final StreamingRangeType streamingRangeType, final int lowerBound, final int upperBound, final int expectedRecordsCount) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            connection.createStatement().execute("DROP TABLE IF EXISTS test3");
            connection.createStatement().execute("CREATE TABLE test3 (user_id INT NOT NULL, order_id INT, status VARCHAR(12))");
            connection.createStatement().execute(
                    "INSERT INTO test3 (user_id,order_id,status) VALUES (3,1,'ok'),(3,2,'ok'),(4,3,'ok'),(4,4,'ok'),(5,5,'ok'),(5,6,'ok'),(6,7,'ok'),(6,8,'ok'),(7,9,'ok')");
        }
        RecordTableInventoryCheckCalculator calculator = new RecordTableInventoryCheckCalculator(1000, streamingRangeType);
        TableInventoryCalculateParameter param = new TableInventoryCalculateParameter(dataSource, new QualifiedTable(null, "test3"), Collections.emptyList(), buildMultiColumnUniqueKeys(),
                QueryType.RANGE_QUERY, null);
        param.setRange(Range.closed(lowerBound, upperBound));
        Optional<TableInventoryCheckCalculatedResult> actual = calculator.calculateChunk(param);
        QuietlyCloser.close(param.getCalculationContext());
        assertTrue(actual.isPresent());
        assertThat(actual.get().getRecordsCount(), is(expectedRecordsCount));
        assertTrue(actual.get().getMaxUniqueKeyValue().isPresent());
        assertThat(actual.get().getMaxUniqueKeyValue().get(), is(upperBound));
    }
    
    @ParameterizedTest(name = "{0} [{1}, {2}]")
    @CsvSource({"SMALL,3,2", "LARGE,3,2", "SMALL,7,8"})
    void assertCalculateOfEmptyRangeWithMultiColumnUniqueKeys(final StreamingRangeType streamingRangeType, final int lowerBound, final int upperBound) {
        RecordTableInventoryCheckCalculator calculator = new RecordTableInventoryCheckCalculator(1000, streamingRangeType);
        TableInventoryCalculateParameter param = new TableInventoryCalculateParameter(dataSource, new QualifiedTable(null, "t_order"), Collections.emptyList(), buildMultiColumnUniqueKeys(),
                QueryType.RANGE_QUERY, null);
        param.setRange(Range.closed(lowerBound, upperBound));
        Optional<TableInventoryCheckCalculatedResult> actual = calculator.calculateChunk(param);
        QuietlyCloser.close(param.getCalculationContext());
        assertFalse(actual.isPresent());
    }
    
    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("emptyTableRanges")
    void assertCalculateOfRangeQueryOnEmptyTableWithSingleColumnUniqueKey(final StreamingRangeType streamingRangeType, final Range<Integer> range) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            connection.createStatement().execute("DROP TABLE IF EXISTS test1");
            connection.createStatement().execute("CREATE TABLE test1 (user_id INT NOT NULL, order_id INT, status VARCHAR(12), PRIMARY KEY (user_id))");
        }
        TableInventoryCalculateParameter param = new TableInventoryCalculateParameter(dataSource, new QualifiedTable(null, "test1"), Collections.emptyList(), buildUserIdUniqueKey(),
                QueryType.RANGE_QUERY, null);
        param.setRange(range);
        RecordTableInventoryCheckCalculator calculator = new RecordTableInventoryCheckCalculator(5, streamingRangeType);
        Optional<TableInventoryCheckCalculatedResult> actual = calculator.calculateChunk(param);
        QuietlyCloser.close(param.getCalculationContext());
        assertFalse(actual.isPresent());
    }
    
    private static Stream<Arguments> emptyTableRanges() {
        return Stream.of(
                Arguments.of(StreamingRangeType.SMALL, Range.openClosed(0, null)),
                Arguments.of(StreamingRangeType.LARGE, Range.openClosed(0, null)),
                Arguments.of(StreamingRangeType.SMALL, Range.openClosed(null, null)),
                Arguments.of(StreamingRangeType.LARGE, Range.openClosed(null, null)));
    }
    
    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("emptyTableRanges")
    void assertCalculateOfRangeQueryOnEmptyTableWithMultiColumnUniqueKeys(final StreamingRangeType streamingRangeType, final Range<Integer> range) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            connection.createStatement().execute("DROP TABLE IF EXISTS test2");
            connection.createStatement().execute("CREATE TABLE test2 (user_id INT NOT NULL, order_id INT, status VARCHAR(12), PRIMARY KEY (user_id, order_id))");
        }
        TableInventoryCalculateParameter param = new TableInventoryCalculateParameter(dataSource, new QualifiedTable(null, "test2"), Collections.emptyList(), buildMultiColumnUniqueKeys(),
                QueryType.RANGE_QUERY, null);
        param.setRange(range);
        RecordTableInventoryCheckCalculator calculator = new RecordTableInventoryCheckCalculator(5, streamingRangeType);
        Optional<TableInventoryCheckCalculatedResult> actual = calculator.calculateChunk(param);
        QuietlyCloser.close(param.getCalculationContext());
        assertFalse(actual.isPresent());
    }
    
    @ParameterizedTest
    @CsvSource({"100,SMALL", "2,SMALL", "3,SMALL", "100,LARGE", "2,LARGE", "3,LARGE"})
    void assertCalculateOfRangeQueryAllWithOrderIdUniqueKeyWith3x(final int streamingChunkCount, final String streamingRangeType) {
        RecordTableInventoryCheckCalculator calculator = new RecordTableInventoryCheckCalculator(3, streamingChunkCount, StreamingRangeType.valueOf(streamingRangeType));
        TableInventoryCalculateParameter param = new TableInventoryCalculateParameter(dataSource, new QualifiedTable(null, "t_order"),
                Collections.emptyList(), buildOrderIdUniqueKey(), QueryType.RANGE_QUERY, null);
        param.setRange(Range.openClosed(null, null));
        Iterator<TableInventoryCheckCalculatedResult> resultIterator = calculator.calculate(param).iterator();
        RecordTableInventoryCheckCalculatedResult actual = (RecordTableInventoryCheckCalculatedResult) resultIterator.next();
        assertThat(actual.getRecordsCount(), is(3));
        assertRecord(actual.getRecords().get(0), 1, 1);
        assertRecord(actual.getRecords().get(1), 2, 2);
        assertRecord(actual.getRecords().get(2), 3, 3);
        assertTrue(actual.getMaxUniqueKeyValue().isPresent());
        assertThat(actual.getMaxUniqueKeyValue().get(), is(3));
        actual = (RecordTableInventoryCheckCalculatedResult) resultIterator.next();
        assertThat(actual.getRecordsCount(), is(3));
        assertRecord(actual.getRecords().get(0), 3, 4);
        assertRecord(actual.getRecords().get(1), 3, 5);
        assertRecord(actual.getRecords().get(2), 3, 6);
        assertTrue(actual.getMaxUniqueKeyValue().isPresent());
        assertThat(actual.getMaxUniqueKeyValue().get(), is(6));
        actual = (RecordTableInventoryCheckCalculatedResult) resultIterator.next();
        assertThat(actual.getRecordsCount(), is(3));
        assertRecord(actual.getRecords().get(0), 3, 7);
        assertRecord(actual.getRecords().get(1), 4, 8);
        assertRecord(actual.getRecords().get(2), 5, 9);
        assertTrue(actual.getMaxUniqueKeyValue().isPresent());
        assertThat(actual.getMaxUniqueKeyValue().get(), is(9));
        actual = (RecordTableInventoryCheckCalculatedResult) resultIterator.next();
        assertThat(actual.getRecordsCount(), is(1));
        assertRecord(actual.getRecords().get(0), 6, 10);
        assertTrue(actual.getMaxUniqueKeyValue().isPresent());
        assertThat(actual.getMaxUniqueKeyValue().get(), is(10));
        assertFalse(resultIterator.hasNext());
        QuietlyCloser.close(param.getCalculationContext());
    }
    
    @ParameterizedTest(name = "{0} chunk size={1}")
    @CsvSource({"SMALL,50", "LARGE,50", "SMALL,10"})
    void assertCalculateOfRangeQueryAllWithMultiColumnUniqueKeysInOneChunk(final StreamingRangeType streamingRangeType, final int chunkSize) {
        RecordTableInventoryCheckCalculator calculator = new RecordTableInventoryCheckCalculator(chunkSize, 100, streamingRangeType);
        TableInventoryCalculateParameter param = new TableInventoryCalculateParameter(dataSource, new QualifiedTable(null, "t_order"), Collections.emptyList(), buildMultiColumnUniqueKeys(),
                QueryType.RANGE_QUERY, null);
        param.setRange(Range.openClosed(null, null));
        Iterator<TableInventoryCheckCalculatedResult> resultIterator = calculator.calculate(param).iterator();
        RecordTableInventoryCheckCalculatedResult actual = (RecordTableInventoryCheckCalculatedResult) resultIterator.next();
        assertThat(actual.getRecordsCount(), is(10));
        assertRecord(actual.getRecords().get(0), 1, 1);
        assertRecord(actual.getRecords().get(1), 2, 2);
        assertRecord(actual.getRecords().get(2), 3, 3);
        assertRecord(actual.getRecords().get(3), 3, 4);
        assertRecord(actual.getRecords().get(4), 3, 5);
        assertRecord(actual.getRecords().get(5), 3, 6);
        assertRecord(actual.getRecords().get(6), 3, 7);
        assertRecord(actual.getRecords().get(7), 4, 8);
        assertRecord(actual.getRecords().get(8), 5, 9);
        assertRecord(actual.getRecords().get(9), 6, 10);
        assertTrue(actual.getMaxUniqueKeyValue().isPresent());
        assertThat(actual.getMaxUniqueKeyValue().get(), is(6));
        assertFalse(resultIterator.hasNext());
        QuietlyCloser.close(param.getCalculationContext());
    }
    
    @ParameterizedTest
    @CsvSource({"100,SMALL", "2,SMALL", "3,SMALL", "100,LARGE", "2,LARGE", "3,LARGE"})
    void assertCalculateOfRangeQueryAllWithMultiColumnUniqueKeysWith3x(final int streamingChunkCount, final String streamingRangeType) {
        RecordTableInventoryCheckCalculator calculator = new RecordTableInventoryCheckCalculator(3, streamingChunkCount, StreamingRangeType.valueOf(streamingRangeType));
        TableInventoryCalculateParameter param = new TableInventoryCalculateParameter(dataSource, new QualifiedTable(null, "t_order"),
                Collections.emptyList(), buildMultiColumnUniqueKeys(), QueryType.RANGE_QUERY, null);
        param.setRange(Range.openClosed(null, null));
        Iterator<TableInventoryCheckCalculatedResult> resultIterator = calculator.calculate(param).iterator();
        RecordTableInventoryCheckCalculatedResult actual = (RecordTableInventoryCheckCalculatedResult) resultIterator.next();
        assertThat(actual.getRecordsCount(), is(3));
        assertRecord(actual.getRecords().get(0), 1, 1);
        assertRecord(actual.getRecords().get(1), 2, 2);
        assertRecord(actual.getRecords().get(2), 3, 3);
        assertTrue(actual.getMaxUniqueKeyValue().isPresent());
        assertThat(actual.getMaxUniqueKeyValue().get(), is(3));
        actual = (RecordTableInventoryCheckCalculatedResult) resultIterator.next();
        assertThat(actual.getRecordsCount(), is(3));
        assertRecord(actual.getRecords().get(0), 3, 4);
        assertRecord(actual.getRecords().get(1), 3, 5);
        assertRecord(actual.getRecords().get(2), 3, 6);
        assertTrue(actual.getMaxUniqueKeyValue().isPresent());
        assertThat(actual.getMaxUniqueKeyValue().get(), is(3));
        actual = (RecordTableInventoryCheckCalculatedResult) resultIterator.next();
        assertThat(actual.getRecordsCount(), is(3));
        assertRecord(actual.getRecords().get(0), 3, 7);
        assertRecord(actual.getRecords().get(1), 4, 8);
        assertRecord(actual.getRecords().get(2), 5, 9);
        assertTrue(actual.getMaxUniqueKeyValue().isPresent());
        assertThat(actual.getMaxUniqueKeyValue().get(), is(5));
        actual = (RecordTableInventoryCheckCalculatedResult) resultIterator.next();
        assertThat(actual.getRecordsCount(), is(1));
        assertRecord(actual.getRecords().get(0), 6, 10);
        assertTrue(actual.getMaxUniqueKeyValue().isPresent());
        assertThat(actual.getMaxUniqueKeyValue().get(), is(6));
        assertFalse(resultIterator.hasNext());
        QuietlyCloser.close(param.getCalculationContext());
    }
    
    @ParameterizedTest
    @CsvSource({"100,SMALL", "3,SMALL", "4,SMALL", "100,LARGE", "3,LARGE", "4,LARGE"})
    void assertCalculateOfRangeQueryAllWithMultiColumnUniqueKeysWith2x(final int streamingChunkCount, final String streamingRangeType) {
        RecordTableInventoryCheckCalculator calculator = new RecordTableInventoryCheckCalculator(2, streamingChunkCount, StreamingRangeType.valueOf(streamingRangeType));
        TableInventoryCalculateParameter param = new TableInventoryCalculateParameter(dataSource, new QualifiedTable(null, "t_order"),
                Collections.emptyList(), buildMultiColumnUniqueKeys(), QueryType.RANGE_QUERY, null);
        param.setRange(Range.openClosed(null, null));
        Iterator<TableInventoryCheckCalculatedResult> resultIterator = calculator.calculate(param).iterator();
        RecordTableInventoryCheckCalculatedResult actual = (RecordTableInventoryCheckCalculatedResult) resultIterator.next();
        assertThat(actual.getRecordsCount(), is(2));
        assertRecord(actual.getRecords().get(0), 1, 1);
        assertRecord(actual.getRecords().get(1), 2, 2);
        assertTrue(actual.getMaxUniqueKeyValue().isPresent());
        assertThat(actual.getMaxUniqueKeyValue().get(), is(2));
        actual = (RecordTableInventoryCheckCalculatedResult) resultIterator.next();
        assertThat(actual.getRecordsCount(), is(2));
        assertRecord(actual.getRecords().get(0), 3, 3);
        assertRecord(actual.getRecords().get(1), 3, 4);
        assertTrue(actual.getMaxUniqueKeyValue().isPresent());
        assertThat(actual.getMaxUniqueKeyValue().get(), is(3));
        actual = (RecordTableInventoryCheckCalculatedResult) resultIterator.next();
        assertThat(actual.getRecordsCount(), is(2));
        assertRecord(actual.getRecords().get(0), 3, 5);
        assertRecord(actual.getRecords().get(1), 3, 6);
        assertTrue(actual.getMaxUniqueKeyValue().isPresent());
        assertThat(actual.getMaxUniqueKeyValue().get(), is(3));
        actual = (RecordTableInventoryCheckCalculatedResult) resultIterator.next();
        assertThat(actual.getRecordsCount(), is(2));
        assertRecord(actual.getRecords().get(0), 3, 7);
        assertRecord(actual.getRecords().get(1), 4, 8);
        assertTrue(actual.getMaxUniqueKeyValue().isPresent());
        assertThat(actual.getMaxUniqueKeyValue().get(), is(4));
        actual = (RecordTableInventoryCheckCalculatedResult) resultIterator.next();
        assertThat(actual.getRecordsCount(), is(2));
        assertRecord(actual.getRecords().get(0), 5, 9);
        assertRecord(actual.getRecords().get(1), 6, 10);
        assertTrue(actual.getMaxUniqueKeyValue().isPresent());
        assertThat(actual.getMaxUniqueKeyValue().get(), is(6));
        assertFalse(resultIterator.hasNext());
        QuietlyCloser.close(param.getCalculationContext());
    }
    
    @Test
    void assertDataMatchWithDifferentTailGroupIndexOrders() throws SQLException {
        createTailGroupTable("foo_order", "ASC");
        createTailGroupTable("bar_order", "DESC");
        ConsistencyCheckJobItemProgressContext progressContext = new ConsistencyCheckJobItemProgressContext("foo_job", 0, "H2");
        UniqueKeyIngestPosition<?> range = UniqueKeyIngestPosition.newInstance(Range.closed(7, 7));
        progressContext.getTableCheckRangePositions().add(new TableCheckRangePosition(0, "foo_ds", "t_order", range, range, null));
        TableInventoryCheckParameter param = new TableInventoryCheckParameter("foo_job", dataSource, dataSource, new QualifiedTable(null, "foo_order"), new QualifiedTable(null, "bar_order"),
                Collections.emptyList(), buildMultiColumnUniqueKeys(), null, progressContext);
        TableDataConsistencyChecker checker = TypedSPILoader.getService(TableDataConsistencyChecker.class, "DATA_MATCH", PropertiesBuilder.build(new Property("chunk-size", "2")));
        assertTrue(checker.buildTableInventoryChecker(param).checkSingleTableInventoryData().isMatched());
        assertThat(progressContext.getCheckedRecordsCount().get(), is(3L));
    }
    
    private void createTailGroupTable(final String tableName, final String orderIdDirection) throws SQLException {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE " + tableName + " (user_id INT NOT NULL, order_id INT NOT NULL)");
            statement.execute("CREATE UNIQUE INDEX idx_" + tableName + " ON " + tableName + " (user_id ASC, order_id " + orderIdDirection + ")");
            statement.execute("INSERT INTO " + tableName + " VALUES (7,1),(7,2),(7,3)");
            statement.execute("INSERT INTO " + tableName + " SELECT id + 100, 1 FROM SYSTEM_RANGE(1,1000) AS series(id)");
            statement.execute("ANALYZE TABLE " + tableName);
        }
    }
    
    private void assertRecord(final Map<String, Object> recordMap, final int userId, final int orderId) {
        assertThat(recordMap.get("user_id"), is(userId));
        assertThat(recordMap.get("order_id"), is(orderId));
    }
    
    @ParameterizedTest(name = "{0} user {1} order {2}")
    @CsvSource({"SMALL,3,3", "LARGE,3,3", "SMALL,6,10"})
    void assertCalculateOfPointQuery(final StreamingRangeType streamingRangeType, final int userId, final int orderId) {
        RecordTableInventoryCheckCalculator calculator = new RecordTableInventoryCheckCalculator(3, streamingRangeType);
        TableInventoryCalculateParameter param = new TableInventoryCalculateParameter(dataSource, new QualifiedTable(null, "t_order"), Collections.emptyList(), buildMultiColumnUniqueKeys(),
                QueryType.POINT_QUERY, null);
        param.setUniqueKeysValues(Arrays.asList(userId, orderId));
        Optional<TableInventoryCheckCalculatedResult> actual = calculator.calculateChunk(param);
        QuietlyCloser.close(param.getCalculationContext());
        assertTrue(actual.isPresent());
        assertThat(actual.get().getRecordsCount(), is(1));
        assertTrue(actual.get().getMaxUniqueKeyValue().isPresent());
        assertThat(actual.get().getMaxUniqueKeyValue().get(), is(userId));
    }
    
    @Test
    void assertCalculateOfPointQueryWithShardingColumn() {
        RecordTableInventoryCheckCalculator calculator = new RecordTableInventoryCheckCalculator(3, StreamingRangeType.SMALL);
        TableInventoryCalculateParameter param = new TableInventoryCalculateParameter(dataSource, new QualifiedTable(null, "t_order"), Collections.emptyList(), buildUserIdUniqueKey(),
                QueryType.POINT_QUERY, null);
        param.setUniqueKeysValues(Collections.singleton(3));
        param.setShardingColumnsNames(Collections.singletonList("order_id"));
        param.setShardingColumnsValues(Collections.singletonList(5));
        Optional<TableInventoryCheckCalculatedResult> actualResult = calculator.calculateChunk(param);
        QuietlyCloser.close(param.getCalculationContext());
        assertTrue(actualResult.isPresent());
        RecordTableInventoryCheckCalculatedResult actual = (RecordTableInventoryCheckCalculatedResult) actualResult.get();
        assertThat(actual.getRecordsCount(), is(1));
        assertRecord(actual.getRecords().get(0), 3, 5);
    }
    
    @ParameterizedTest(name = "{0} user {1}")
    @CsvSource({"SMALL,3,5", "LARGE,3,5", "SMALL,6,1"})
    void assertCalculateOfPointRangeQuery(final StreamingRangeType streamingRangeType, final int userId, final int expectedRecordsCount) {
        RecordTableInventoryCheckCalculator calculator = new RecordTableInventoryCheckCalculator(3, streamingRangeType);
        TableInventoryCalculateParameter param = new TableInventoryCalculateParameter(dataSource, new QualifiedTable(null, "t_order"), Collections.emptyList(), buildUserIdUniqueKey(),
                QueryType.POINT_QUERY, null);
        param.setUniqueKeysValues(Collections.singleton(userId));
        Optional<TableInventoryCheckCalculatedResult> actual = calculator.calculateChunk(param);
        QuietlyCloser.close(param.getCalculationContext());
        assertTrue(actual.isPresent());
        assertThat(actual.get().getRecordsCount(), is(expectedRecordsCount));
        assertTrue(actual.get().getMaxUniqueKeyValue().isPresent());
        assertThat(actual.get().getMaxUniqueKeyValue().get(), is(userId));
    }
    
    private List<PipelineColumnMetaData> buildUserIdUniqueKey() {
        return Collections.singletonList(new PipelineColumnMetaData(1, "user_id", Types.INTEGER, "integer", false, true, true));
    }
    
    private List<PipelineColumnMetaData> buildOrderIdUniqueKey() {
        return Collections.singletonList(new PipelineColumnMetaData(1, "order_id", Types.INTEGER, "integer", false, true, true));
    }
    
    private List<PipelineColumnMetaData> buildMultiColumnUniqueKeys() {
        return Arrays.asList(
                new PipelineColumnMetaData(1, "user_id", Types.INTEGER, "integer", false, true, true),
                new PipelineColumnMetaData(2, "order_id", Types.INTEGER, "integer", false, true, true));
    }
}
