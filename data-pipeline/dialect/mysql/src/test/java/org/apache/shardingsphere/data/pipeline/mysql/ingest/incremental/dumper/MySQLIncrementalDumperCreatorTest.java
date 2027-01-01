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

package org.apache.shardingsphere.data.pipeline.mysql.ingest.incremental.dumper;

import org.apache.shardingsphere.data.pipeline.api.type.StandardPipelineDataSourceConfiguration;
import org.apache.shardingsphere.data.pipeline.core.channel.PipelineChannelAckCallback;
import org.apache.shardingsphere.data.pipeline.core.channel.memory.MemoryPipelineChannel;
import org.apache.shardingsphere.data.pipeline.core.datasource.PipelineDataSourceManager;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.incremental.CreateIncrementalDumperParameter;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.incremental.DialectIncrementalDumperCreator;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.incremental.IncrementalDumper;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.incremental.IncrementalDumperContext;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.mapper.ActualAndLogicTableNameMapper;
import org.apache.shardingsphere.data.pipeline.core.ingest.record.DataRecord;
import org.apache.shardingsphere.data.pipeline.core.ingest.record.PlaceholderRecord;
import org.apache.shardingsphere.data.pipeline.core.metadata.loader.PipelineTableMetaDataLoader;
import org.apache.shardingsphere.data.pipeline.mysql.ingest.incremental.binlog.event.rows.MySQLWriteRowsBinlogEvent;
import org.apache.shardingsphere.data.pipeline.mysql.ingest.incremental.binlog.position.MySQLBinlogPosition;
import org.apache.shardingsphere.data.pipeline.mysql.ingest.incremental.client.MySQLBinlogClient;
import org.apache.shardingsphere.database.connector.core.spi.DatabaseTypedSPILoader;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.internal.configuration.plugins.Plugins;

import java.io.Serializable;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collections;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.isA;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MySQLIncrementalDumperCreatorTest {
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "MySQL");
    
    private final DialectIncrementalDumperCreator creator = DatabaseTypedSPILoader.getService(DialectIncrementalDumperCreator.class, databaseType);
    
    private final IncrementalDumperContext dumperContext = mock(IncrementalDumperContext.class, RETURNS_DEEP_STUBS);
    
    private final PipelineDataSourceManager dataSourceManager = mock(PipelineDataSourceManager.class, RETURNS_DEEP_STUBS);
    
    @BeforeEach
    void setUp() {
        when(dumperContext.getCommonContext().getDataSourceConfig()).thenReturn(new StandardPipelineDataSourceConfiguration(Collections.singletonMap("url", "jdbc:mock://127.0.0.1/foo_ds")));
        when(dataSourceManager.getDataSource(dumperContext.getCommonContext().getDataSourceConfig()).getDatabaseType()).thenReturn(databaseType);
    }
    
    @Test
    void assertCreate() {
        MySQLBinlogPosition position = mock(MySQLBinlogPosition.class, RETURNS_DEEP_STUBS);
        CreateIncrementalDumperParameter param = new CreateIncrementalDumperParameter(dumperContext, position, null, null, dataSourceManager);
        assertThat(creator.create(param), isA(MySQLIncrementalDumper.class));
    }
    
    @ParameterizedTest(name = "lower_case_table_names={0}, table={1}")
    @MethodSource("provideTableNames")
    void assertCreateWithSourceTableNamePolicy(final int lowerCaseTableNames, final String tableName, final Class<?> expectedType) throws SQLException, ReflectiveOperationException {
        when(dumperContext.getCommonContext().getTableNameMapper()).thenReturn(new ActualAndLogicTableNameMapper(Collections.singletonMap("t_order", "t_order")));
        ResultSet resultSet = mock(ResultSet.class);
        when(dataSourceManager.getDataSource(dumperContext.getCommonContext().getDataSourceConfig()).getConnection().prepareStatement("SELECT @@lower_case_table_names").executeQuery())
                .thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true);
        when(resultSet.getInt(1)).thenReturn(lowerCaseTableNames);
        MemoryPipelineChannel channel = new MemoryPipelineChannel(1, mock(PipelineChannelAckCallback.class));
        CreateIncrementalDumperParameter param = new CreateIncrementalDumperParameter(dumperContext, new MySQLBinlogPosition("binlog-000001", 4L), channel,
                mock(PipelineTableMetaDataLoader.class, RETURNS_DEEP_STUBS), dataSourceManager);
        IncrementalDumper actual = creator.create(param);
        MySQLBinlogClient client = mock(MySQLBinlogClient.class);
        MySQLWriteRowsBinlogEvent event = new MySQLWriteRowsBinlogEvent("binlog-000001", 5L, 1L, "foo_ds", tableName, Collections.singletonList(new Serializable[]{101}));
        when(client.poll()).thenAnswer(invocation -> {
            actual.stop();
            return Collections.singletonList(event);
        });
        Plugins.getMemberAccessor().set(MySQLIncrementalDumper.class.getDeclaredField("client"), actual, client);
        actual.start();
        assertThat(channel.poll().get(0), isA(expectedType));
    }
    
    private static Stream<Arguments> provideTableNames() {
        return Stream.of(
                Arguments.of(0, "T_ORDER", PlaceholderRecord.class),
                Arguments.of(0, "t_order", DataRecord.class),
                Arguments.of(1, "T_ORDER", DataRecord.class),
                Arguments.of(2, "T_ORDER", DataRecord.class));
    }
}
