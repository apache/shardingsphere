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

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;

import java.io.IOException;
import java.util.Collection;
import java.util.LinkedList;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Registry for Firebird BLOB.
 *
 * <p>In the Firebird protocol the client transfers a BLOB before the SQL statement: first create_blob,
 * then the data segments, and only then execute with an INSERT/UPDATE that carries a blob id instead of the content.
 * Routing depends on the SQL and the sharding key, so while the BLOB is being transferred the proxy does not know
 * yet which shard it should go to and cannot forward the data to a backend right away. That is why we buffer
 * the BLOB here: the client keeps sending put_segment, and once it calls close the BLOB is fully received
 * and can be substituted into the statement as a regular parameter on execute.</p>
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
@Slf4j
public final class FirebirdBlobWriteCache {
    
    private static final FirebirdBlobWriteCache INSTANCE = new FirebirdBlobWriteCache();
    
    private final Map<Integer, Map<Integer, FirebirdBlobWrite>> writesByHandle = new ConcurrentHashMap<>(16);
    
    private final Map<Integer, Map<Long, FirebirdBlobWrite>> writesById = new ConcurrentHashMap<>(16);
    
    public static FirebirdBlobWriteCache getInstance() {
        return INSTANCE;
    }
    
    /**
     * Register connection for BLOB writes.
     *
     * @param connectionId connection id
     */
    public void registerConnection(final int connectionId) {
        writesByHandle.put(connectionId, new ConcurrentHashMap<>(4));
        writesById.put(connectionId, new ConcurrentHashMap<>(4));
    }
    
    /**
     * Unregister connection for BLOB writes.
     *
     * @param connectionId connection id
     */
    @HighFrequencyInvocation
    @SneakyThrows(IOException.class)
    public void unregisterConnection(final int connectionId) {
        Map<Long, FirebirdBlobWrite> writes = writesById.get(connectionId);
        IOException exception = null;
        try {
            if (null != writes) {
                for (FirebirdBlobWrite each : writes.values()) {
                    each.markReleased();
                    try {
                        releaseWrite(connectionId, writes, each.getBlobId());
                    } catch (final IOException ex) {
                        if (null == exception) {
                            exception = ex;
                        } else {
                            exception.addSuppressed(ex);
                        }
                    }
                }
            }
        } finally {
            writesByHandle.remove(connectionId);
            writesById.remove(connectionId);
        }
        if (null != exception) {
            log.warn("Failed to release Firebird BLOB writes while unregistering connection {}", connectionId, exception);
            throw exception;
        }
    }
    
    private boolean releaseWrite(final int connectionId, final Map<Long, FirebirdBlobWrite> idMap, final long blobId) throws IOException {
        FirebirdBlobWrite write = idMap.get(blobId);
        if (null != write) {
            write.release();
            idMap.remove(blobId, write);
            Map<Integer, FirebirdBlobWrite> handleMap = writesByHandle.get(connectionId);
            return null != handleMap && handleMap.remove(write.getBlobHandle(), write);
        }
        return false;
    }
    
    /**
     * Register a new BLOB write by handle and id.
     *
     * @param connectionId connection id
     * @param blobHandle blob handle
     * @param blobId blob id
     * @param transactionId owning transaction id
     * @param streamBlob whether the BLOB is a stream BLOB
     */
    public void registerBlob(final int connectionId, final int blobHandle, final long blobId, final int transactionId, final boolean streamBlob) {
        FirebirdBlobWrite write = new FirebirdBlobWrite(blobHandle, blobId, transactionId, streamBlob);
        getHandleMap(connectionId).put(blobHandle, write);
        getIdMap(connectionId).put(blobId, write);
    }
    
    /**
     * Append segment data by handle.
     *
     * @param connectionId connection id
     * @param blobHandle blob handle
     * @param segment blob segment
     * @return optional current size of buffered data
     */
    public OptionalInt appendSegment(final int connectionId, final int blobHandle, final byte[] segment) {
        FirebirdBlobWrite write = getHandleMap(connectionId).get(blobHandle);
        if (null == write || write.isClosed()) {
            return OptionalInt.empty();
        }
        write.append(segment);
        return OptionalInt.of(write.getSize());
    }
    
    /**
     * Close write by handle.
     *
     * @param connectionId connection id
     * @param blobHandle blob handle
     * @return optional current size of buffered data
     */
    public OptionalInt closeWrite(final int connectionId, final int blobHandle) {
        Map<Integer, FirebirdBlobWrite> handleMap = getHandleMap(connectionId);
        FirebirdBlobWrite write = handleMap.get(blobHandle);
        if (null == write) {
            return OptionalInt.empty();
        }
        write.markClosed();
        handleMap.remove(blobHandle, write);
        return OptionalInt.of(write.getSize());
    }
    
    /**
     * Get blob id by handle.
     *
     * @param connectionId connection id
     * @param blobHandle blob handle
     * @return optional blob id
     */
    public OptionalLong getBlobId(final int connectionId, final int blobHandle) {
        FirebirdBlobWrite write = getHandleMap(connectionId).get(blobHandle);
        return null == write ? OptionalLong.empty() : OptionalLong.of(write.getBlobId());
    }
    
    /**
     * Get buffered blob data.
     *
     * @param connectionId connection id
     * @param blobId blob id
     * @return optional buffered bytes
     */
    public Optional<byte[]> getBlobData(final int connectionId, final long blobId) {
        FirebirdBlobWrite write = getIdMap(connectionId).get(blobId);
        return null == write ? Optional.empty() : write.getBytes();
    }
    
    /**
     * Get buffered blob size by handle.
     *
     * @param connectionId connection id
     * @param blobHandle blob handle
     * @return optional buffered size
     */
    public OptionalInt getBlobSizeByHandle(final int connectionId, final int blobHandle) {
        FirebirdBlobWrite write = getHandleMap(connectionId).get(blobHandle);
        return null == write ? OptionalInt.empty() : OptionalInt.of(write.getSize());
    }
    
    /**
     * Check if write is closed and created by transaction.
     *
     * @param connectionId connection id
     * @param transactionId transaction id
     * @param blobId blob id
     * @return whether write is closed and created by transaction
     */
    public boolean isClosedInTransaction(final int connectionId, final int transactionId, final long blobId) {
        FirebirdBlobWrite write = getIdMap(connectionId).get(blobId);
        return null != write && !write.isReleased() && write.isClosed() && transactionId == write.getTransactionId();
    }
    
    /**
     * Use data of a closed BLOB write in a statement of transaction.
     *
     * <p>The data stays available for reuse until the transaction ends.</p>
     *
     * @param connectionId connection id
     * @param blobId blob id
     * @param transactionId transaction id of the statement
     * @return BLOB data, or empty if the BLOB cannot be used by transaction
     */
    @HighFrequencyInvocation
    public Optional<byte[]> useBlobData(final int connectionId, final long blobId, final int transactionId) {
        FirebirdBlobWrite write = getIdMap(connectionId).get(blobId);
        if (null == write || !write.isClosed() || write.getTransactionId() != transactionId) {
            return Optional.empty();
        }
        Optional<byte[]> result = write.getBytes();
        write.markUsed();
        return result;
    }
    
    /**
     * Judge whether a buffered BLOB is a stream BLOB.
     *
     * @param connectionId connection id
     * @param blobId blob id
     * @return whether the BLOB is a stream BLOB
     */
    @HighFrequencyInvocation
    public boolean isStreamBlob(final int connectionId, final long blobId) {
        FirebirdBlobWrite write = getIdMap(connectionId).get(blobId);
        return null != write && write.isStreamBlob();
    }
    
    /**
     * Remove write by blob id.
     *
     * @param connectionId connection id
     * @param blobId blob id
     */
    @HighFrequencyInvocation
    @SneakyThrows(IOException.class)
    public void removeWrite(final int connectionId, final long blobId) {
        Map<Long, FirebirdBlobWrite> idMap = writesById.get(connectionId);
        if (null == idMap) {
            return;
        }
        releaseWrite(connectionId, idMap, blobId);
    }
    
    /**
     * Remove BLOB writes owned by a completed transaction and retain failed file deletions for retry.
     *
     * @param connectionId connection id
     * @param transactionId transaction id
     * @return handles of unclosed BLOB writes
     */
    @HighFrequencyInvocation
    public Collection<Integer> removeTransaction(final int connectionId, final int transactionId) {
        Collection<Integer> result = new LinkedList<>();
        Map<Long, FirebirdBlobWrite> idMap = writesById.get(connectionId);
        if (null == idMap) {
            return result;
        }
        IOException exception = null;
        for (FirebirdBlobWrite each : idMap.values()) {
            if (each.getTransactionId() == transactionId) {
                each.markReleased();
                try {
                    if (releaseWrite(connectionId, idMap, each.getBlobId())) {
                        result.add(each.getBlobHandle());
                    }
                } catch (final IOException ex) {
                    if (null == exception) {
                        exception = ex;
                    } else {
                        exception.addSuppressed(ex);
                    }
                }
            }
        }
        if (null != exception) {
            log.warn("Failed to release Firebird BLOB writes for connection {} and transaction {}", connectionId, transactionId, exception);
        }
        return result;
    }
    
    private Map<Integer, FirebirdBlobWrite> getHandleMap(final int connectionId) {
        Map<Integer, FirebirdBlobWrite> result = writesByHandle.get(connectionId);
        return null == result ? writesByHandle.computeIfAbsent(connectionId, key -> new ConcurrentHashMap<>(4)) : result;
    }
    
    private Map<Long, FirebirdBlobWrite> getIdMap(final int connectionId) {
        Map<Long, FirebirdBlobWrite> result = writesById.get(connectionId);
        return null == result ? writesById.computeIfAbsent(connectionId, key -> new ConcurrentHashMap<>(4)) : result;
    }
}
