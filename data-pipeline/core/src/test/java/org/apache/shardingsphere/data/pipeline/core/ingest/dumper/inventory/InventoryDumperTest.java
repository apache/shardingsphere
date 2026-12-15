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

package org.apache.shardingsphere.data.pipeline.core.ingest.dumper.inventory;

import org.apache.shardingsphere.data.pipeline.api.PipelineDataSourceConfiguration;
import org.apache.shardingsphere.data.pipeline.core.channel.PipelineChannel;
import org.apache.shardingsphere.data.pipeline.core.constant.PipelineSQLOperationType;
import org.apache.shardingsphere.data.pipeline.core.datasource.PipelineDataSource;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.DumperCommonContext;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.inventory.position.type.UniqueKeyInventoryDataRecordPositionCreator;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.inventory.query.Range;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.mapper.ActualAndLogicTableNameMapper;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.mapper.TableAndSchemaNameMapper;
import org.apache.shardingsphere.data.pipeline.core.ingest.position.IngestPosition;
import org.apache.shardingsphere.data.pipeline.core.ingest.position.type.pk.UniqueKeyIngestPosition;
import org.apache.shardingsphere.data.pipeline.core.ingest.record.DataRecord;
import org.apache.shardingsphere.data.pipeline.core.job.progress.JobItemInventoryTasksProgress;
import org.apache.shardingsphere.data.pipeline.core.job.progress.yaml.swapper.YamlJobItemInventoryTasksProgressSwapper;
import org.apache.shardingsphere.data.pipeline.core.metadata.model.PipelineColumnMetaData;
import org.apache.shardingsphere.data.pipeline.core.task.InventoryTaskAckCallback;
import org.apache.shardingsphere.data.pipeline.core.task.progress.InventoryTaskProgress;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.test.infra.fixture.jdbc.MockedDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicReference;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class InventoryDumperTest {
    
    private static final String TABLE_NAME = "foo_tbl";
    
    private static final String TASK_ID = "foo_ds.foo_tbl#0";
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "FIXTURE");
    
    private final Connection connection = mock(Connection.class);
    
    private final PreparedStatement firstStatement = mock(PreparedStatement.class);
    
    private final ArgumentCaptor<String> actualSQL = ArgumentCaptor.forClass(String.class);
    
    private final UniqueKeyInventoryDataRecordPositionCreator positionCreator = new UniqueKeyInventoryDataRecordPositionCreator();
    
    private InventoryDumperContext dumperContext;
    
    private InventoryDumper dumper;
    
    @BeforeEach
    void setUp() throws SQLException {
        PreparedStatement followUpStatement = mock(PreparedStatement.class);
        ResultSet emptyResultSet = mock(ResultSet.class);
        when(connection.prepareStatement(anyString(), eq(ResultSet.TYPE_FORWARD_ONLY), eq(ResultSet.CONCUR_READ_ONLY))).thenReturn(firstStatement, followUpStatement);
        when(firstStatement.executeQuery()).thenReturn(emptyResultSet);
        when(followUpStatement.executeQuery()).thenReturn(emptyResultSet);
        PipelineDataSourceConfiguration dataSourceConfig = mock(PipelineDataSourceConfiguration.class);
        when(dataSourceConfig.getDatabaseType()).thenReturn(databaseType);
        dumperContext = new InventoryDumperContext(new DumperCommonContext("foo_ds", dataSourceConfig, new ActualAndLogicTableNameMapper(Collections.emptyMap()),
                new TableAndSchemaNameMapper(Collections.emptyMap())));
        dumperContext.setLogicTableName(TABLE_NAME);
        dumperContext.setActualTableName(TABLE_NAME);
        dumperContext.setUniqueKeyColumns(Collections.singletonList(new PipelineColumnMetaData(1, "id", Types.BIGINT, "BIGINT", false, true, true)));
        dumperContext.getCommonContext().setPosition(UniqueKeyIngestPosition.ofInteger(Range.openClosed(BigInteger.valueOf(100L), BigInteger.valueOf(200L))));
        dumper = new InventoryDumper(dumperContext, mock(PipelineChannel.class), new PipelineDataSource(new MockedDataSource(connection), databaseType), positionCreator);
    }
    
    @Test
    void assertStartFromFreshRange() throws SQLException {
        dumper.start();
        verify(connection, atLeastOnce()).prepareStatement(actualSQL.capture(), eq(ResultSet.TYPE_FORWARD_ONLY), eq(ResultSet.CONCUR_READ_ONLY));
        assertThat(actualSQL.getAllValues().get(0), is("SELECT * FROM foo_tbl WHERE id>? AND id<=? ORDER BY id ASC LIMIT ?"));
        verify(firstStatement).setBigDecimal(1, BigDecimal.valueOf(100L));
        verify(firstStatement).setBigDecimal(2, BigDecimal.valueOf(200L));
    }
    
    @Test
    void assertStartFromRestoredRange() throws SQLException {
        dumperContext.getCommonContext().setPosition(restorePosition(dumperContext.getCommonContext().getPosition()));
        dumper.start();
        verify(connection, atLeastOnce()).prepareStatement(actualSQL.capture(), eq(ResultSet.TYPE_FORWARD_ONLY), eq(ResultSet.CONCUR_READ_ONLY));
        assertThat(actualSQL.getAllValues().get(0), is("SELECT * FROM foo_tbl WHERE id>? AND id<=? ORDER BY id ASC LIMIT ?"));
        verify(firstStatement).setBigDecimal(1, BigDecimal.valueOf(100L));
        verify(firstStatement).setBigDecimal(2, BigDecimal.valueOf(200L));
    }
    
    private IngestPosition restorePosition(final IngestPosition position) {
        YamlJobItemInventoryTasksProgressSwapper swapper = new YamlJobItemInventoryTasksProgressSwapper();
        JobItemInventoryTasksProgress progress = new JobItemInventoryTasksProgress(Collections.singletonMap(TASK_ID, new InventoryTaskProgress(position)));
        return swapper.swapToObject(swapper.swapToYaml(progress)).getProgresses().get(TASK_ID).getPosition();
    }
    
    @Test
    void assertStartFromAcknowledgedRange() throws SQLException {
        ResultSet acknowledgedRow = mock(ResultSet.class);
        when(acknowledgedRow.getObject("id")).thenReturn(150L);
        DataRecord record = new DataRecord(PipelineSQLOperationType.INSERT, TABLE_NAME, positionCreator.create(dumperContext, acknowledgedRow), 1);
        AtomicReference<IngestPosition> acknowledgedPosition = new AtomicReference<>(dumperContext.getCommonContext().getPosition());
        new InventoryTaskAckCallback(acknowledgedPosition).onAck(Collections.singletonList(record));
        dumperContext.getCommonContext().setPosition(restorePosition(acknowledgedPosition.get()));
        dumper.start();
        verify(connection, atLeastOnce()).prepareStatement(actualSQL.capture(), eq(ResultSet.TYPE_FORWARD_ONLY), eq(ResultSet.CONCUR_READ_ONLY));
        assertThat(actualSQL.getAllValues().get(0), is("SELECT * FROM foo_tbl WHERE id>=? AND id<=? ORDER BY id ASC LIMIT ?"));
        verify(firstStatement).setBigDecimal(1, BigDecimal.valueOf(150L));
        verify(firstStatement).setBigDecimal(2, BigDecimal.valueOf(200L));
    }
}
