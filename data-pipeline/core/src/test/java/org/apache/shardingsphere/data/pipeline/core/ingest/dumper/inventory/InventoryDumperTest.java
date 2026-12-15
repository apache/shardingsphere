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
import org.apache.shardingsphere.data.pipeline.core.datasource.PipelineDataSource;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.DumperCommonContext;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.inventory.position.type.UniqueKeyInventoryDataRecordPositionCreator;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.inventory.query.Range;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.mapper.ActualAndLogicTableNameMapper;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.mapper.TableAndSchemaNameMapper;
import org.apache.shardingsphere.data.pipeline.core.ingest.position.type.pk.UniqueKeyIngestPosition;
import org.apache.shardingsphere.data.pipeline.core.job.progress.JobItemInventoryTasksProgress;
import org.apache.shardingsphere.data.pipeline.core.job.progress.yaml.swapper.YamlJobItemInventoryTasksProgressSwapper;
import org.apache.shardingsphere.data.pipeline.core.metadata.model.PipelineColumnMetaData;
import org.apache.shardingsphere.data.pipeline.core.task.progress.InventoryTaskProgress;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.test.infra.fixture.jdbc.MockedDataSource;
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

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class InventoryDumperTest {
    
    private final Connection connection = mock(Connection.class);
    
    private final PreparedStatement firstStatement = mock(PreparedStatement.class);
    
    private final ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
    
    @Test
    void assertStartFromRestoredOpenRange() throws SQLException {
        createDumper(Range.openClosed(BigInteger.valueOf(100L), BigInteger.valueOf(200L))).start();
        verify(connection, atLeastOnce()).prepareStatement(sqlCaptor.capture(), eq(ResultSet.TYPE_FORWARD_ONLY), eq(ResultSet.CONCUR_READ_ONLY));
        assertThat(sqlCaptor.getAllValues().get(0), is("SELECT * FROM foo_tbl WHERE id>? AND id<=? ORDER BY id ASC LIMIT ?"));
        verify(firstStatement).setBigDecimal(1, BigDecimal.valueOf(100L));
        verify(firstStatement).setBigDecimal(2, BigDecimal.valueOf(200L));
    }
    
    private InventoryDumper createDumper(final Range<BigInteger> range) throws SQLException {
        DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "FIXTURE");
        PreparedStatement followUpStatement = mock(PreparedStatement.class);
        ResultSet emptyResultSet = mock(ResultSet.class);
        when(connection.prepareStatement(anyString(), eq(ResultSet.TYPE_FORWARD_ONLY), eq(ResultSet.CONCUR_READ_ONLY))).thenReturn(firstStatement, followUpStatement);
        when(firstStatement.executeQuery()).thenReturn(emptyResultSet);
        when(followUpStatement.executeQuery()).thenReturn(emptyResultSet);
        PipelineDataSourceConfiguration dataSourceConfig = mock(PipelineDataSourceConfiguration.class);
        when(dataSourceConfig.getDatabaseType()).thenReturn(databaseType);
        InventoryDumperContext dumperContext = new InventoryDumperContext(
                new DumperCommonContext("foo_ds", dataSourceConfig, new ActualAndLogicTableNameMapper(Collections.emptyMap()), new TableAndSchemaNameMapper(Collections.emptyMap())));
        dumperContext.setLogicTableName("foo_tbl");
        dumperContext.setActualTableName("foo_tbl");
        dumperContext.setUniqueKeyColumns(Collections.singletonList(new PipelineColumnMetaData(1, "id", Types.BIGINT, "BIGINT", false, true, true)));
        String taskId = "foo_ds.foo_tbl#0";
        JobItemInventoryTasksProgress progress = new JobItemInventoryTasksProgress(Collections.singletonMap(taskId, new InventoryTaskProgress(UniqueKeyIngestPosition.ofInteger(range))));
        YamlJobItemInventoryTasksProgressSwapper swapper = new YamlJobItemInventoryTasksProgressSwapper();
        dumperContext.getCommonContext().setPosition(swapper.swapToObject(swapper.swapToYaml(progress)).getProgresses().get(taskId).getPosition());
        PipelineDataSource dataSource = new PipelineDataSource(new MockedDataSource(connection), databaseType);
        return new InventoryDumper(dumperContext, mock(PipelineChannel.class), dataSource, new UniqueKeyInventoryDataRecordPositionCreator());
    }
    
    @Test
    void assertStartFromRestoredClosedRange() throws SQLException {
        createDumper(Range.closed(BigInteger.valueOf(150L), BigInteger.valueOf(200L))).start();
        verify(connection, atLeastOnce()).prepareStatement(sqlCaptor.capture(), eq(ResultSet.TYPE_FORWARD_ONLY), eq(ResultSet.CONCUR_READ_ONLY));
        assertThat(sqlCaptor.getAllValues().get(0), is("SELECT * FROM foo_tbl WHERE id>=? AND id<=? ORDER BY id ASC LIMIT ?"));
        verify(firstStatement).setBigDecimal(1, BigDecimal.valueOf(150L));
        verify(firstStatement).setBigDecimal(2, BigDecimal.valueOf(200L));
    }
}
