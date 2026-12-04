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

package org.apache.shardingsphere.infra.executor.sql.execute.result.query.type.memory;

import com.google.common.io.BaseEncoding;
import lombok.Getter;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.QueryResult;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.QueryResultMetaData;
import org.apache.shardingsphere.infra.executor.sql.execute.result.query.type.memory.row.MemoryQueryResultDataRow;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.sql.Blob;
import java.sql.Clob;
import java.sql.SQLException;
import java.sql.SQLXML;
import java.util.Calendar;
import java.util.Collection;
import java.util.Iterator;

/**
 * Abstract memory query result.
 */
public abstract class AbstractMemoryQueryResult implements QueryResult {
    
    @Getter
    private final QueryResultMetaData metaData;
    
    private final Iterator<MemoryQueryResultDataRow> rows;
    
    @Getter
    private MemoryQueryResultDataRow currentRow;
    
    @Getter
    private long rowCount;
    
    private final boolean hexadecimalBinaryCharacterStream;
    
    private final Charset asciiStreamCharset;
    
    private boolean wasNull;
    
    protected AbstractMemoryQueryResult(final QueryResultMetaData metaData, final Collection<MemoryQueryResultDataRow> rows) {
        this(metaData, rows, false, StandardCharsets.US_ASCII);
    }
    
    protected AbstractMemoryQueryResult(final QueryResultMetaData metaData, final Collection<MemoryQueryResultDataRow> rows, final boolean hexadecimalBinaryCharacterStream,
                                        final Charset asciiStreamCharset) {
        this.metaData = metaData;
        this.rows = rows.iterator();
        rowCount = rows.size();
        this.hexadecimalBinaryCharacterStream = hexadecimalBinaryCharacterStream;
        this.asciiStreamCharset = asciiStreamCharset;
    }
    
    @Override
    public final boolean next() {
        if (rows.hasNext()) {
            currentRow = rows.next();
            rowCount--;
            return true;
        }
        currentRow = null;
        return false;
    }
    
    @Override
    public final Object getValue(final int columnIndex, final Class<?> type) {
        Object result = currentRow.getValue().get(columnIndex - 1);
        wasNull = null == result;
        return result;
    }
    
    @Override
    public final Object getCalendarValue(final int columnIndex, final Class<?> type, @SuppressWarnings("UseOfObsoleteDateTimeApi") final Calendar calendar) {
        Object result = currentRow.getValue().get(columnIndex - 1);
        wasNull = null == result;
        return result;
    }
    
    @Override
    public final InputStream getInputStream(final int columnIndex, final String type) throws SQLException {
        Object value = currentRow.getValue().get(columnIndex - 1);
        wasNull = null == value;
        if (null == value) {
            return null;
        }
        if (value instanceof byte[]) {
            return hexadecimalBinaryCharacterStream && !"Binary".equals(type) ? getHexadecimalInputStream((byte[]) value, type) : new ByteArrayInputStream((byte[]) value);
        }
        if (value instanceof Blob) {
            return ((Blob) value).getBinaryStream();
        }
        if ("Unicode".equals(type)) {
            return new ByteArrayInputStream(getString(value).getBytes(StandardCharsets.UTF_16BE));
        }
        if (value instanceof Clob) {
            return ((Clob) value).getAsciiStream();
        }
        if (value instanceof SQLXML) {
            return "Ascii".equals(type) ? new ByteArrayInputStream(((SQLXML) value).getString().getBytes(asciiStreamCharset)) : ((SQLXML) value).getBinaryStream();
        }
        // TODO Support connection property character encoding
        return new ByteArrayInputStream(value.toString().getBytes("Ascii".equals(type) ? asciiStreamCharset : StandardCharsets.UTF_8));
    }
    
    private InputStream getHexadecimalInputStream(final byte[] value, final String type) {
        return new ByteArrayInputStream(BaseEncoding.base16().encode(value).getBytes("Unicode".equals(type) ? StandardCharsets.UTF_16BE : StandardCharsets.US_ASCII));
    }
    
    private String getString(final Object value) throws SQLException {
        if (value instanceof Clob) {
            return ((Clob) value).getSubString(1L, (int) ((Clob) value).length());
        }
        if (value instanceof SQLXML) {
            return ((SQLXML) value).getString();
        }
        return value.toString();
    }
    
    @Override
    public Reader getCharacterStream(final int columnIndex) throws SQLException {
        Object value = currentRow.getValue().get(columnIndex - 1);
        wasNull = null == value;
        if (null == value) {
            return null;
        }
        if (value instanceof Clob) {
            return ((Clob) value).getCharacterStream();
        }
        if (value instanceof SQLXML) {
            return ((SQLXML) value).getCharacterStream();
        }
        // TODO Support connection property character encoding
        if (value instanceof byte[]) {
            return new InputStreamReader(new ByteArrayInputStream((byte[]) value), StandardCharsets.UTF_8);
        }
        if (value instanceof Blob) {
            return new InputStreamReader(((Blob) value).getBinaryStream(), StandardCharsets.UTF_8);
        }
        return new StringReader(value.toString());
    }
    
    @Override
    public final boolean wasNull() {
        return wasNull;
    }
    
    @Override
    public final void close() {
    }
}
