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

package org.apache.shardingsphere.infra.executor.sql.execute.result.query.impl.driver.jdbc.type.memory;

import org.apache.shardingsphere.database.connector.core.resultset.ResultSetMapper;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.impl.driver.jdbc.type.util.TimestampWithOriginalLocalDateTime;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.type.memory.row.MemoryQueryResultDataRow;

import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedList;
import java.util.List;

/**
 * Query result data row loader.
 */
public final class QueryResultDataRowLoader {
    
    private static final boolean[] EMPTY_TIMESTAMP_COLUMNS = new boolean[0];
    
    private final DatabaseType databaseType;
    
    private final boolean preserveTimestampWallTime;
    
    @HighFrequencyInvocation
    public QueryResultDataRowLoader(final DatabaseType databaseType) {
        this(databaseType, false);
    }
    
    /**
     * Create a row loader with optional preservation of original MySQL TIMESTAMP wall times.
     *
     * @param databaseType database type
     * @param preserveTimestampWallTime whether to retain original TIMESTAMP wall times
     */
    @HighFrequencyInvocation
    public QueryResultDataRowLoader(final DatabaseType databaseType, final boolean preserveTimestampWallTime) {
        this.databaseType = databaseType;
        this.preserveTimestampWallTime = preserveTimestampWallTime;
    }
    
    /**
     * Load query result data row.
     *
     * @param columnCount column count
     * @param resultSet result set
     * @return query result data row
     * @throws SQLException SQL exception
     */
    @HighFrequencyInvocation
    public Collection<MemoryQueryResultDataRow> load(final int columnCount, final ResultSet resultSet) throws SQLException {
        Collection<MemoryQueryResultDataRow> result = new LinkedList<>();
        if (!resultSet.next()) {
            return result;
        }
        ResultSetMapper resultSetMapper = new ResultSetMapper(databaseType);
        boolean[] timestampColumns = getTimestampColumns(columnCount, resultSet);
        do {
            result.add(loadRow(columnCount, resultSet, resultSetMapper, timestampColumns));
        } while (resultSet.next());
        return result;
    }
    
    @HighFrequencyInvocation
    private boolean[] getTimestampColumns(final int columnCount, final ResultSet resultSet) throws SQLException {
        if (!preserveTimestampWallTime) {
            return EMPTY_TIMESTAMP_COLUMNS;
        }
        boolean[] result = new boolean[columnCount];
        ResultSetMetaData metaData = resultSet.getMetaData();
        for (int columnIndex = 1; columnIndex <= columnCount; columnIndex++) {
            result[columnIndex - 1] = "TIMESTAMP".equalsIgnoreCase(metaData.getColumnTypeName(columnIndex));
        }
        return result;
    }
    
    private MemoryQueryResultDataRow loadRow(final int columnCount, final ResultSet resultSet, final ResultSetMapper resultSetMapper, final boolean[] timestampColumns) throws SQLException {
        List<Object> rowData = new ArrayList<>(columnCount);
        for (int columnIndex = 1; columnIndex <= columnCount; columnIndex++) {
            Object rowValue = resultSetMapper.load(resultSet, columnIndex);
            if (preserveTimestampWallTime && rowValue instanceof Timestamp && timestampColumns[columnIndex - 1]) {
                rowValue = new TimestampWithOriginalLocalDateTime((Timestamp) rowValue, resultSet.getObject(columnIndex, LocalDateTime.class));
            }
            rowData.add(resultSet.wasNull() ? null : rowValue);
        }
        return new MemoryQueryResultDataRow(rowData);
    }
}
