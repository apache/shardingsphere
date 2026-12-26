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

package org.apache.shardingsphere.database.connector.core.resultset;

import org.apache.shardingsphere.database.connector.core.spi.DatabaseTypedSPI;
import org.apache.shardingsphere.infra.spi.annotation.SingletonSPI;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;

/**
 * Dialect result set mapper.
 */
@SingletonSPI
public interface DialectResultSetMapper extends DatabaseTypedSPI {
    
    /**
     * Get smallint value from result set.
     *
     * @param resultSet result set
     * @param columnIndex column index
     * @return smallint value
     * @throws SQLException SQL exception
     */
    Object getSmallintValue(ResultSet resultSet, int columnIndex) throws SQLException;
    
    /**
     * Get date value from result set.
     *
     * @param resultSet result set
     * @param columnIndex column index
     * @return date value
     * @throws SQLException SQL exception
     */
    Object getDateValue(ResultSet resultSet, int columnIndex) throws SQLException;
    
    /**
     * Create a TIME reader for one result set.
     * Implementations must return a new reader when it holds result-set-specific state.
     *
     * @return TIME reader, or empty to preserve the caller's native JDBC getter
     */
    default Optional<ResultSetTimeValueReader> createTimeValueReader() {
        return Optional.empty();
    }
    
    /**
     * Get default value from result set for unhandled column types.
     *
     * @param resultSet result set
     * @param columnIndex column index
     * @param columnType column type from metadata
     * @return value for unhandled column type
     * @throws SQLException SQL exception
     */
    default Object getDefaultValue(final ResultSet resultSet, final int columnIndex, final int columnType) throws SQLException {
        return resultSet.getObject(columnIndex);
    }
    
    /**
     * Judge whether streams of non-ASCII character values have to be read from the driver.
     *
     * <p>Return {@code true} if the driver converts the column with the result charset or connection properties, so that the streams can not be derived from the string value.
     * The column must support being read more than once.</p>
     *
     * @param columnType column type
     * @return driver character stream is required or not
     */
    default boolean isDriverCharacterStreamRequired(final int columnType) {
        return false;
    }
    
    /**
     * Get text of ASCII and Unicode streams converted from binary value.
     *
     * @param value binary value
     * @return text of character streams, or empty if the streams contain the raw bytes
     */
    default Optional<String> getBinaryCharacterStreamText(final byte[] value) {
        return Optional.empty();
    }
    
    /**
     * Get charset of ASCII streams converted from character values.
     *
     * @return charset of ASCII streams
     */
    default Charset getAsciiStreamCharset() {
        return StandardCharsets.US_ASCII;
    }
}
