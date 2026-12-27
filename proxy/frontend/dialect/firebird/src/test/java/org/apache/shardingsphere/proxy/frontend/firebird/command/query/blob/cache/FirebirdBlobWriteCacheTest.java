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

package org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob.cache;

import lombok.SneakyThrows;
import org.apache.shardingsphere.database.exception.core.exception.protocol.DatabaseProtocolException;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.blob.FirebirdBlobTransliteration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.internal.configuration.plugins.Plugins;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FirebirdBlobWriteCacheTest {
    
    private static final FirebirdBlobWriteCache CACHE = FirebirdBlobWriteCache.getInstance();
    
    @AfterEach
    void tearDown() {
        getHandleCache().clear();
        getIdCache().clear();
    }
    
    @Test
    void assertRegisterAndUnregisterConnection() {
        int connectionId = 1;
        CACHE.registerConnection(connectionId);
        Map<Integer, Map<Integer, FirebirdBlobWrite>> handleMap = getHandleCache();
        Map<Integer, Map<Long, FirebirdBlobWrite>> idMap = getIdCache();
        assertTrue(handleMap.containsKey(connectionId));
        assertTrue(idMap.containsKey(connectionId));
        CACHE.unregisterConnection(connectionId);
        assertFalse(handleMap.containsKey(connectionId));
        assertFalse(idMap.containsKey(connectionId));
    }
    
    @Test
    void assertRegisterBlobCreatesMappingsWhenConnectionMissing() {
        CACHE.registerBlob(2, 3, 4L, 1, false);
        OptionalLong actualBlobId = CACHE.getBlobId(2, 3);
        assertTrue(actualBlobId.isPresent());
        assertThat(actualBlobId.getAsLong(), is(4L));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("missingWriteProvider")
    void assertMissingWriteReturnsEmpty(final String caseName, final BooleanSupplier invocation) {
        assertFalse(invocation.getAsBoolean(), caseName);
    }
    
    @Test
    void assertIsClosedInTransactionStatusTransitions() {
        int connectionId = 6;
        int blobHandle = 8;
        long blobId = 9L;
        CACHE.registerConnection(connectionId);
        assertFalse(CACHE.isClosedInTransaction(connectionId, 1, blobId));
        CACHE.registerBlob(connectionId, blobHandle, blobId, 1, false);
        OptionalInt actualSizeAfterAppend = CACHE.appendSegment(connectionId, blobHandle, new byte[]{1, 2, 3});
        assertTrue(actualSizeAfterAppend.isPresent());
        assertThat(actualSizeAfterAppend.getAsInt(), is(3));
        assertFalse(CACHE.isClosedInTransaction(connectionId, 1, blobId));
        OptionalInt actualSizeAfterClose = CACHE.closeWrite(connectionId, blobHandle);
        assertTrue(actualSizeAfterClose.isPresent());
        assertThat(actualSizeAfterClose.getAsInt(), is(3));
        assertFalse(CACHE.getBlobId(connectionId, blobHandle).isPresent());
        assertTrue(CACHE.isClosedInTransaction(connectionId, 1, blobId));
        Optional<byte[]> actualBlobData = CACHE.getBlobData(connectionId, blobId);
        assertTrue(actualBlobData.isPresent());
        assertThat(actualBlobData.get(), is(new byte[]{1, 2, 3}));
        CACHE.removeWrite(connectionId, blobId);
        assertFalse(getHandleCache().get(connectionId).containsKey(blobHandle));
        assertFalse(getIdCache().get(connectionId).containsKey(blobId));
    }
    
    @Test
    void assertRemoveWriteDoesNotRemoveReusedHandle() {
        int connectionId = 12;
        int blobHandle = 8;
        long oldBlobId = 9L;
        long expectedBlobId = 10L;
        CACHE.registerConnection(connectionId);
        CACHE.registerBlob(connectionId, blobHandle, oldBlobId, 1, false);
        CACHE.closeWrite(connectionId, blobHandle);
        CACHE.registerBlob(connectionId, blobHandle, expectedBlobId, 1, false);
        CACHE.removeWrite(connectionId, oldBlobId);
        OptionalLong actualBlobId = CACHE.getBlobId(connectionId, blobHandle);
        assertTrue(actualBlobId.isPresent());
        assertThat(actualBlobId.getAsLong(), is(expectedBlobId));
    }
    
    @Test
    void assertRemoveWriteWhenWriteMissing() {
        int connectionId = 7;
        CACHE.registerConnection(connectionId);
        CACHE.removeWrite(connectionId, 11L);
        assertTrue(getHandleCache().get(connectionId).isEmpty());
        assertTrue(getIdCache().get(connectionId).isEmpty());
    }
    
    @Test
    void assertIsClosedInTransactionWithOtherTransaction() {
        int connectionId = 13;
        CACHE.registerConnection(connectionId);
        CACHE.registerBlob(connectionId, 8, 9L, 1, false);
        CACHE.closeWrite(connectionId, 8);
        assertTrue(CACHE.isClosedInTransaction(connectionId, 1, 9L));
        assertFalse(CACHE.isClosedInTransaction(connectionId, 2, 9L));
    }
    
    @Test
    void assertRemoveWritesOfTransaction() {
        int connectionId = 14;
        CACHE.registerConnection(connectionId);
        CACHE.registerBlob(connectionId, 1, 11L, 1, false);
        CACHE.closeWrite(connectionId, 1);
        CACHE.registerBlob(connectionId, 2, 12L, 1, false);
        CACHE.registerBlob(connectionId, 3, 13L, 2, false);
        Collection<Integer> actualUnclosedHandles = CACHE.removeWrites(connectionId, 1);
        assertThat(actualUnclosedHandles, is(Collections.singletonList(2)));
        assertFalse(CACHE.getBlobData(connectionId, 11L).isPresent());
        assertFalse(CACHE.getBlobData(connectionId, 12L).isPresent());
        assertFalse(CACHE.getBlobId(connectionId, 2).isPresent());
        assertTrue(CACHE.getBlobData(connectionId, 13L).isPresent());
        assertTrue(CACHE.getBlobId(connectionId, 3).isPresent());
    }
    
    @Test
    void assertAppendSegmentTransliteratesCharacterSet() {
        int connectionId = 20;
        int blobHandle = 21;
        long blobId = 22L;
        CACHE.registerConnection(connectionId);
        CACHE.registerBlob(connectionId, blobHandle, blobId, 1, false,
                new FirebirdBlobTransliteration(Charset.forName("windows-1251"), StandardCharsets.UTF_8));
        CACHE.appendSegment(connectionId, blobHandle, new byte[]{(byte) 0xD2, (byte) 0xE5, (byte) 0xEA});
        CACHE.appendSegment(connectionId, blobHandle, new byte[]{(byte) 0xF1, (byte) 0xF2});
        CACHE.closeWrite(connectionId, blobHandle);
        byte[] actual = CACHE.getBlobData(connectionId, blobId).get();
        assertThat(actual.length, is(10));
        assertThat(new String(actual, StandardCharsets.UTF_8), is("Текст"));
    }
    
    @Test
    void assertAppendSegmentTransliteratesMultiByteSourceAcrossSegments() {
        int connectionId = 23;
        int blobHandle = 24;
        long blobId = 25L;
        CACHE.registerConnection(connectionId);
        CACHE.registerBlob(connectionId, blobHandle, blobId, 1, false,
                new FirebirdBlobTransliteration(StandardCharsets.UTF_8, Charset.forName("windows-1251")));
        byte[] utf8Bytes = "Текст".getBytes(StandardCharsets.UTF_8);
        for (byte each : utf8Bytes) {
            CACHE.appendSegment(connectionId, blobHandle, new byte[]{each});
        }
        CACHE.closeWrite(connectionId, blobHandle);
        assertThat(CACHE.getBlobData(connectionId, blobId).get(), is(new byte[]{(byte) 0xD2, (byte) 0xE5, (byte) 0xEA, (byte) 0xF1, (byte) 0xF2}));
    }
    
    @Test
    void assertAppendSegmentRejectsMalformedSourceBytes() {
        int connectionId = 26;
        int blobHandle = 27;
        long blobId = 28L;
        CACHE.registerConnection(connectionId);
        CACHE.registerBlob(connectionId, blobHandle, blobId, 1, false,
                new FirebirdBlobTransliteration(StandardCharsets.UTF_8, Charset.forName("windows-1251")));
        assertThrows(DatabaseProtocolException.class, () -> CACHE.appendSegment(connectionId, blobHandle, new byte[]{(byte) 0xFF}));
    }
    
    @SuppressWarnings("unchecked")
    @SneakyThrows(ReflectiveOperationException.class)
    private Map<Integer, Map<Integer, FirebirdBlobWrite>> getHandleCache() {
        return (Map<Integer, Map<Integer, FirebirdBlobWrite>>) Plugins.getMemberAccessor().get(FirebirdBlobWriteCache.class.getDeclaredField("writesByHandle"), CACHE);
    }
    
    @SuppressWarnings("unchecked")
    @SneakyThrows(ReflectiveOperationException.class)
    private Map<Integer, Map<Long, FirebirdBlobWrite>> getIdCache() {
        return (Map<Integer, Map<Long, FirebirdBlobWrite>>) Plugins.getMemberAccessor().get(FirebirdBlobWriteCache.class.getDeclaredField("writesById"), CACHE);
    }
    
    private static Stream<Arguments> missingWriteProvider() {
        return Stream.of(
                Arguments.of("append missing write returns empty", (BooleanSupplier) () -> CACHE.appendSegment(3, 5, new byte[]{1}).isPresent()),
                Arguments.of("close missing write returns empty", (BooleanSupplier) () -> CACHE.closeWrite(4, 6).isPresent()),
                Arguments.of("get blob data missing write returns empty", (BooleanSupplier) () -> CACHE.getBlobData(5, 7L).isPresent()),
                Arguments.of("get blob id missing write returns empty", (BooleanSupplier) () -> CACHE.getBlobId(8, 10).isPresent()));
    }
}
