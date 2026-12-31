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

package org.apache.shardingsphere.data.pipeline.core.ingest.dumper.inventory.query.calculator;

import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.data.pipeline.core.datasource.PipelineDataSource;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.inventory.column.InventoryColumnValueReaderEngine;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.inventory.query.QueryType;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.inventory.query.Range;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.inventory.query.StreamingRangeType;
import org.apache.shardingsphere.data.pipeline.core.ingest.position.type.pk.UniqueKeyIngestPosition;
import org.apache.shardingsphere.data.pipeline.core.metadata.model.PipelineColumnMetaData;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.metadata.database.schema.QualifiedTable;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AbstractRecordTableInventoryCalculatorTest {
    
    private static final String CLOSED_RANGE_SQL = "SELECT foo_key,foo_id FROM foo_tbl WHERE foo_key>=? AND foo_key<=? ORDER BY foo_key ASC, foo_id ASC LIMIT ?";
    
    private static final String OPEN_RANGE_SQL = "SELECT foo_key,foo_id FROM foo_tbl WHERE foo_key>? AND foo_key<=? ORDER BY foo_key ASC, foo_id ASC LIMIT ?";
    
    private static final String POINT_SQL = "SELECT foo_key,foo_id FROM foo_tbl WHERE foo_key=? ORDER BY foo_key ASC, foo_id ASC";
    
    @Mock
    private PipelineDataSource dataSource;
    
    @Mock
    private Connection connection;
    
    @BeforeEach
    void setUp() throws SQLException {
        when(dataSource.getDatabaseType()).thenReturn(TypedSPILoader.getService(DatabaseType.class, "FIXTURE"));
        when(dataSource.getConnection()).thenReturn(connection);
    }
    
    @Test
    void assertCalculateWithEqualBounds() throws SQLException {
        PreparedStatement initialPage = mockQuery(new TestRow("foo_key", 1), new TestRow("foo_key", 2), new TestRow("foo_key", 3));
        PreparedStatement emptyPage = mockQuery();
        PreparedStatement tailGroup = mockQuery(new TestRow("foo_key", 1), new TestRow("foo_key", 2), new TestRow("foo_key", 3));
        when(connection.prepareStatement(CLOSED_RANGE_SQL, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)).thenReturn(initialPage);
        when(connection.prepareStatement(OPEN_RANGE_SQL, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)).thenReturn(emptyPage);
        when(connection.prepareStatement(POINT_SQL, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)).thenReturn(tailGroup);
        Iterator<List<TestRow>> actual = new TestCalculator(100).calculate(createParameter(Range.closed("foo_key", "foo_key"))).iterator();
        assertThat(actual.next(), is(Arrays.asList(new TestRow("foo_key", 1), new TestRow("foo_key", 2))));
        assertThat(actual.next(), is(Collections.singletonList(new TestRow("foo_key", 3))));
        assertFalse(actual.hasNext());
        assertRangeBindings(initialPage, "foo_key", "foo_key", 200);
        verify(tailGroup).setObject(1, "foo_key");
        verify(tailGroup).executeQuery();
    }
    
    private PreparedStatement mockQuery(final TestRow... rows) throws SQLException {
        return mockQuery(mockResultSet(rows));
    }
    
    private PreparedStatement mockQuery(final ResultSet resultSet) throws SQLException {
        PreparedStatement result = mock(PreparedStatement.class);
        when(result.executeQuery()).thenReturn(resultSet);
        return result;
    }
    
    private ResultSet mockResultSet(final TestRow... rows) throws SQLException {
        ResultSet result = mock(ResultSet.class);
        if (0 != rows.length) {
            AtomicInteger cursor = new AtomicInteger(-1);
            when(result.next()).thenAnswer(invocation -> cursor.incrementAndGet() < rows.length);
            when(result.getString(1)).thenAnswer(invocation -> rows[cursor.get()].getKey());
            when(result.getInt(2)).thenAnswer(invocation -> rows[cursor.get()].getId());
        }
        return result;
    }
    
    private TableInventoryCalculateParameter createParameter(final Range<?> range) {
        List<PipelineColumnMetaData> uniqueKeys = Arrays.asList(
                new PipelineColumnMetaData(1, "foo_key", Types.VARCHAR, "VARCHAR", false, true, true),
                new PipelineColumnMetaData(2, "foo_id", Types.INTEGER, "INTEGER", false, true, true));
        TableInventoryCalculateParameter result = new TableInventoryCalculateParameter(dataSource, new QualifiedTable(null, "foo_tbl"), Arrays.asList("foo_key", "foo_id"), uniqueKeys,
                QueryType.RANGE_QUERY, null);
        result.setRange(range);
        return result;
    }
    
    private void assertRangeBindings(final PreparedStatement statement, final String lowerBound, final String upperBound, final int limit) throws SQLException {
        verify(statement).setObject(1, lowerBound);
        verify(statement).setObject(2, upperBound);
        verify(statement).setObject(3, limit);
    }
    
    @Test
    void assertCalculateWithTailGroupAcrossLimit() throws SQLException {
        ResultSet initialRows = mockResultSet(new TestRow("foo_key", 1), new TestRow("foo_key", 2));
        PreparedStatement initialPage = mockQuery(initialRows);
        PreparedStatement nextPage = mockQuery(new TestRow("foo_next", 4));
        PreparedStatement emptyPage = mockQuery();
        PreparedStatement firstTailGroup = mockQuery(new TestRow("foo_key", 1), new TestRow("foo_key", 2), new TestRow("foo_key", 3));
        PreparedStatement nextTailGroup = mockQuery(new TestRow("foo_next", 4));
        when(connection.prepareStatement(CLOSED_RANGE_SQL, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)).thenReturn(initialPage);
        when(connection.prepareStatement(OPEN_RANGE_SQL, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)).thenReturn(nextPage, emptyPage);
        when(connection.prepareStatement(POINT_SQL, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)).thenReturn(firstTailGroup, nextTailGroup);
        Iterator<List<TestRow>> actual = new TestCalculator(1).calculate(createParameter(Range.closed("foo_key", "foo_next"))).iterator();
        assertThat(actual.next(), is(Arrays.asList(new TestRow("foo_key", 1), new TestRow("foo_key", 2))));
        InOrder rangeResources = inOrder(initialRows, initialPage, connection);
        rangeResources.verify(initialRows).close();
        rangeResources.verify(initialPage).close();
        rangeResources.verify(connection).close();
        rangeResources.verify(connection).prepareStatement(POINT_SQL, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY);
        assertThat(actual.next(), is(Arrays.asList(new TestRow("foo_key", 3), new TestRow("foo_next", 4))));
        assertFalse(actual.hasNext());
        assertRangeBindings(initialPage, "foo_key", "foo_next", 2);
        verify(firstTailGroup).setObject(1, "foo_key");
        assertRangeBindings(nextPage, "foo_key", "foo_next", 2);
        verify(nextTailGroup).setObject(1, "foo_next");
        assertRangeBindings(emptyPage, "foo_next", "foo_next", 2);
    }
    
    @Test
    void assertCalculateAcrossMultiplePagesAfterOversizedGroup() throws SQLException {
        TestRow[] oversizedGroup = createRows("foo_a", 7);
        TestRow[] completeGroup = createRows("foo_b", 5);
        TestRow[] secondPageTail = createRows("foo_c", 1);
        TestRow[] thirdPageRows = createRows("foo_d", 6);
        TestRow[] fourthPageRows = createRows("foo_e", 6);
        TestRow[] lastPageRows = createRows("foo_f", 1);
        PreparedStatement initialPage = mockQuery(Arrays.copyOf(oversizedGroup, 6));
        PreparedStatement secondPage = mockQuery(Stream.concat(Arrays.stream(completeGroup), Arrays.stream(secondPageTail)).toArray(TestRow[]::new));
        PreparedStatement thirdPage = mockQuery(thirdPageRows);
        PreparedStatement fourthPage = mockQuery(fourthPageRows);
        PreparedStatement lastPage = mockQuery(lastPageRows);
        PreparedStatement emptyPage = mockQuery();
        PreparedStatement oversizedGroupQuery = mockQuery(oversizedGroup);
        PreparedStatement secondTailQuery = mockQuery(secondPageTail);
        PreparedStatement thirdTailQuery = mockQuery(thirdPageRows);
        PreparedStatement fourthTailQuery = mockQuery(fourthPageRows);
        PreparedStatement lastTailQuery = mockQuery(lastPageRows);
        when(connection.prepareStatement(CLOSED_RANGE_SQL, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)).thenReturn(initialPage);
        when(connection.prepareStatement(OPEN_RANGE_SQL, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)).thenReturn(secondPage, thirdPage, fourthPage, lastPage, emptyPage);
        when(connection.prepareStatement(POINT_SQL, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY))
                .thenReturn(oversizedGroupQuery, secondTailQuery, thirdTailQuery, fourthTailQuery, lastTailQuery);
        Collection<TestRow> expected = Stream.of(oversizedGroup, completeGroup, secondPageTail, thirdPageRows, fourthPageRows, lastPageRows).flatMap(Arrays::stream).collect(Collectors.toList());
        Iterator<List<TestRow>> actual = new TestCalculator(3).calculate(createParameter(Range.closed("foo_a", "foo_f"))).iterator();
        Collection<TestRow> actualRows = new ArrayList<>(expected.size());
        for (int batch = 0; batch < 6; batch++) {
            actualRows.addAll(actual.next());
        }
        verify(secondPage).executeQuery();
        verify(secondTailQuery, never()).executeQuery();
        for (int batch = 6; batch < 14; batch++) {
            actualRows.addAll(actual.next());
        }
        assertThat(actualRows, is(expected));
        assertFalse(actual.hasNext());
        assertRangeBindings(initialPage, "foo_a", "foo_f", 6);
        assertRangeBindings(secondPage, "foo_a", "foo_f", 6);
        assertRangeBindings(thirdPage, "foo_c", "foo_f", 6);
        assertRangeBindings(fourthPage, "foo_d", "foo_f", 6);
        assertRangeBindings(lastPage, "foo_e", "foo_f", 6);
        assertRangeBindings(emptyPage, "foo_f", "foo_f", 6);
        verify(oversizedGroupQuery).setObject(1, "foo_a");
        verify(oversizedGroupQuery).executeQuery();
        verify(secondTailQuery).setObject(1, "foo_c");
        verify(secondTailQuery).executeQuery();
        verify(thirdTailQuery).setObject(1, "foo_d");
        verify(thirdTailQuery).executeQuery();
        verify(fourthTailQuery).setObject(1, "foo_e");
        verify(fourthTailQuery).executeQuery();
        verify(lastTailQuery).setObject(1, "foo_f");
        verify(lastTailQuery).executeQuery();
    }
    
    private TestRow[] createRows(final String key, final int count) {
        return IntStream.rangeClosed(1, count).mapToObj(id -> new TestRow(key, id)).toArray(TestRow[]::new);
    }
    
    @Test
    void assertCalculateFromSavedOffset() throws SQLException {
        UniqueKeyIngestPosition<?> position = UniqueKeyIngestPosition.decode("s,foo_key,foo_next");
        TestRow firstRow = new TestRow("foo_key", 3);
        TestRow secondRow = new TestRow("foo_key", 4);
        TestRow thirdRow = new TestRow("foo_key", 5);
        TestRow nextKeyRow = new TestRow("foo_next", 6);
        PreparedStatement initialPage = mockQuery(firstRow, secondRow, thirdRow, nextKeyRow);
        PreparedStatement emptyPage = mockQuery();
        PreparedStatement tailGroup = mockQuery(nextKeyRow);
        when(connection.prepareStatement(CLOSED_RANGE_SQL, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)).thenReturn(initialPage);
        when(connection.prepareStatement(OPEN_RANGE_SQL, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)).thenReturn(emptyPage);
        when(connection.prepareStatement(POINT_SQL, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)).thenReturn(tailGroup);
        Iterator<List<TestRow>> actual = new TestCalculator(100).calculate(createParameter(Range.closed(position.getLowerBound(), position.getUpperBound()))).iterator();
        assertThat(actual.next(), is(Arrays.asList(firstRow, secondRow)));
        assertThat(actual.next(), is(Arrays.asList(thirdRow, nextKeyRow)));
        assertFalse(actual.hasNext());
        assertRangeBindings(initialPage, "foo_key", "foo_next", 200);
        verify(tailGroup).setObject(1, "foo_next");
        verify(tailGroup).executeQuery();
        assertRangeBindings(emptyPage, "foo_next", "foo_next", 200);
    }
    
    @RequiredArgsConstructor
    @Getter
    @EqualsAndHashCode
    private static final class TestRow {
        
        private final String key;
        
        private final int id;
    }
    
    private static final class TestCalculator extends AbstractRecordTableInventoryCalculator<List<TestRow>, TestRow> {
        
        private TestCalculator(final int streamingChunkCount) {
            super(2, streamingChunkCount, StreamingRangeType.SMALL);
        }
        
        @Override
        protected TestRow readRecord(final ResultSet resultSet, final ResultSetMetaData resultSetMetaData, final InventoryColumnValueReaderEngine columnValueReaderEngine) throws SQLException {
            return new TestRow(resultSet.getString(1), resultSet.getInt(2));
        }
        
        @Override
        protected Object getFirstUniqueKeyValue(final TestRow row, final String firstUniqueKey) {
            return row.getKey();
        }
        
        @Override
        protected List<TestRow> convertRecordsToResult(final List<TestRow> records, final Object maxUniqueKeyValue) {
            return records;
        }
    }
}
