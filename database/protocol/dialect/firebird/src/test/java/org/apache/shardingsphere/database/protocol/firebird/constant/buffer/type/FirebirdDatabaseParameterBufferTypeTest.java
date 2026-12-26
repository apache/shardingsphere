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

package org.apache.shardingsphere.database.protocol.firebird.constant.buffer.type;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.apache.shardingsphere.database.protocol.firebird.constant.FirebirdValueFormat;
import org.apache.shardingsphere.database.protocol.firebird.constant.buffer.FirebirdParameterBuffer;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FirebirdDatabaseParameterBufferTypeTest {
    
    @Test
    void assertValueOf() {
        assertThat(FirebirdDatabaseParameterBufferType.valueOf(4), is(FirebirdDatabaseParameterBufferType.PAGE_SIZE));
        assertThat(FirebirdDatabaseParameterBufferType.valueOf(103), is(FirebirdDatabaseParameterBufferType.MAX_BLOB_CACHE_SIZE));
        assertThat(FirebirdDatabaseParameterBufferType.MAX_BLOB_CACHE_SIZE.getFormat(), is(FirebirdValueFormat.INT));
        assertThat(FirebirdDatabaseParameterBufferType.valueOf(104), is(FirebirdDatabaseParameterBufferType.MAX_INLINE_BLOB_SIZE));
        assertThat(FirebirdDatabaseParameterBufferType.MAX_INLINE_BLOB_SIZE.getFormat(), is(FirebirdValueFormat.INT));
        assertThrows(NullPointerException.class, () -> FirebirdDatabaseParameterBufferType.valueOf(999));
    }
    
    @Test
    void assertIsTraditionalType() {
        assertTrue(FirebirdDatabaseParameterBufferType.isTraditionalType(1));
        assertFalse(FirebirdDatabaseParameterBufferType.isTraditionalType(2));
    }
    
    @Test
    void assertCreateBuffer() {
        ByteBuf buffer = Unpooled.buffer();
        buffer.writeByte(1);
        buffer.writeByte(FirebirdDatabaseParameterBufferType.MAX_BLOB_CACHE_SIZE.getCode()).writeByte(4).writeIntLE(1000);
        buffer.writeByte(FirebirdDatabaseParameterBufferType.MAX_INLINE_BLOB_SIZE.getCode()).writeByte(4).writeIntLE(0);
        buffer.writeByte(200).writeByte(3).writeBytes(new byte[]{1, 2, 3});
        buffer.writeByte(FirebirdDatabaseParameterBufferType.USER_NAME.getCode()).writeByte(8).writeCharSequence("foo_user", StandardCharsets.UTF_8);
        FirebirdParameterBuffer actual = FirebirdDatabaseParameterBufferType.createBuffer();
        actual.parseBuffer(buffer);
        assertThat(actual.<Integer>getValue(FirebirdDatabaseParameterBufferType.MAX_BLOB_CACHE_SIZE), is(1000));
        assertThat(actual.<Integer>getValue(FirebirdDatabaseParameterBufferType.MAX_INLINE_BLOB_SIZE), is(0));
        assertThat(actual.getValue(FirebirdDatabaseParameterBufferType.USER_NAME), is("foo_user"));
        assertFalse(buffer.isReadable());
    }
}
