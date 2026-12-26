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

import com.google.common.io.ByteStreams;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.apache.shardingsphere.database.connector.core.resultset.DialectResultSetMapper;
import org.apache.shardingsphere.database.connector.core.resultset.ResultSetMapper;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.type.memory.row.DriverCharacterStream;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.type.memory.row.MemoryQueryResultDataRow;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

/**
 * Query result data row loader.
 */
@RequiredArgsConstructor
public final class QueryResultDataRowLoader {
    
    private final DatabaseType databaseType;
    
    /**
     * Dialect mapper to read driver character streams, or {@code null} to skip them.
     */
    private final DialectResultSetMapper driverCharacterStreamMapper;
    
    public QueryResultDataRowLoader(final DatabaseType databaseType) {
        this(databaseType, null);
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
        boolean[] driverCharacterStreamColumns = getDriverCharacterStreamColumns(columnCount, resultSet);
        do {
            result.add(loadRow(columnCount, resultSet, resultSetMapper, driverCharacterStreamColumns));
        } while (resultSet.next());
        return result;
    }
    
    private boolean[] getDriverCharacterStreamColumns(final int columnCount, final ResultSet resultSet) throws SQLException {
        boolean[] result = new boolean[columnCount];
        if (null == driverCharacterStreamMapper) {
            return result;
        }
        for (int columnIndex = 1; columnIndex <= columnCount; columnIndex++) {
            result[columnIndex - 1] = driverCharacterStreamMapper.isDriverCharacterStreamRequired(resultSet.getMetaData().getColumnType(columnIndex));
        }
        return result;
    }
    
    private MemoryQueryResultDataRow loadRow(final int columnCount, final ResultSet resultSet, final ResultSetMapper resultSetMapper,
                                             final boolean[] driverCharacterStreamColumns) throws SQLException {
        List<Object> rowData = new ArrayList<>(columnCount);
        Map<Integer, DriverCharacterStream> driverCharacterStreams = null;
        for (int columnIndex = 1; columnIndex <= columnCount; columnIndex++) {
            Object rowValue = resultSetMapper.load(resultSet, columnIndex);
            boolean isNull = resultSet.wasNull();
            rowData.add(isNull ? null : rowValue);
            if (isNull || !driverCharacterStreamColumns[columnIndex - 1] || !(rowValue instanceof String) || isASCII((String) rowValue)) {
                continue;
            }
            DriverCharacterStream driverCharacterStream = loadDriverCharacterStream(resultSet, columnIndex, (String) rowValue);
            if (null == driverCharacterStream) {
                continue;
            }
            if (null == driverCharacterStreams) {
                driverCharacterStreams = new HashMap<>();
            }
            driverCharacterStreams.put(columnIndex, driverCharacterStream);
        }
        return null == driverCharacterStreams ? new MemoryQueryResultDataRow(rowData) : new MemoryQueryResultDataRow(rowData, driverCharacterStreams);
    }
    
    private boolean isASCII(final String value) {
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) > 127) {
                return false;
            }
        }
        return true;
    }
    
    @SneakyThrows(IOException.class)
    private DriverCharacterStream loadDriverCharacterStream(final ResultSet resultSet, final int columnIndex, final String value) throws SQLException {
        byte[] asciiBytes;
        try (InputStream asciiStream = resultSet.getAsciiStream(columnIndex)) {
            asciiBytes = ByteStreams.toByteArray(asciiStream);
        }
        byte[] binaryBytes = resultSet.getBytes(columnIndex);
        if (Arrays.equals(asciiBytes, value.getBytes(driverCharacterStreamMapper.getAsciiStreamCharset())) && Arrays.equals(binaryBytes, value.getBytes(StandardCharsets.UTF_8))) {
            return null;
        }
        return new DriverCharacterStream(asciiBytes, Arrays.equals(asciiBytes, binaryBytes) ? asciiBytes : binaryBytes);
    }
}
