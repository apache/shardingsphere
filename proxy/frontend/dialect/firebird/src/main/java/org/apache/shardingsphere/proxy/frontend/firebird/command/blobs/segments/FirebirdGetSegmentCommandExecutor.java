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

package org.apache.shardingsphere.proxy.frontend.firebird.command.blobs.segments;

import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidSegstrHandleException;
import org.apache.shardingsphere.database.protocol.firebird.packet.blobs.segments.FirebirdSegmentCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.commonresponses.generic.FirebirdGenericResponsePacket;
import org.apache.shardingsphere.database.protocol.packet.DatabasePacket;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.frontend.command.executor.CommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.blobs.FirebirdBlobHandleGenerator;
import org.apache.shardingsphere.proxy.frontend.firebird.command.blobs.FirebirdBlobReadCache;
import org.apache.shardingsphere.proxy.frontend.firebird.command.blobs.FirebirdBlobReadCache.BlobSegment;

import java.util.Collection;
import java.util.Collections;
import java.util.Optional;

/**
 * Get segment command executor for Firebird.
 *
 * <p>The requested length in the packet is the size of the client buffer receiving the length-prefixed
 * segments, so the returned segment data is capped at the requested length minus the 2-byte segment length
 * prefix, and at 65535 bytes representable by that prefix.</p>
 *
 * <p>Like Firebird, the last data of the BLOB comes with the end of BLOB state when the client buffer still has room
 * for another segment length prefix and at least one byte after it.</p>
 */
@RequiredArgsConstructor
public final class FirebirdGetSegmentCommandExecutor implements CommandExecutor {
    
    private static final int SEGMENT_STATE_COMPLETE = 0;
    
    private static final int SEGMENT_STATE_PARTIAL = 1;
    
    private static final int SEGMENT_STATE_EOF = 2;
    
    private static final int SEGMENT_LENGTH_PREFIX_SIZE = 2;
    
    private static final int MAX_SEGMENT_DATA_LENGTH = 0xFFFF;
    
    private final FirebirdSegmentCommandPacket packet;
    
    private final ConnectionSession connectionSession;
    
    @Override
    @HighFrequencyInvocation
    public Collection<DatabasePacket> execute() {
        int connectionId = connectionSession.getConnectionId();
        int blobHandle = FirebirdBlobHandleGenerator.getInstance().resolveBlobHandle(connectionId, packet.getBlobHandle());
        ShardingSpherePreconditions.checkState(FirebirdBlobHandleGenerator.getInstance().isAllocated(connectionId, blobHandle), () -> new InvalidSegstrHandleException(blobHandle));
        Optional<BlobSegment> blobSegment = FirebirdBlobReadCache.getInstance().readSegment(connectionId, blobHandle, getMaxSegmentDataLength(), SEGMENT_LENGTH_PREFIX_SIZE);
        if (!blobSegment.isPresent()) {
            return Collections.singleton(new FirebirdGenericResponsePacket().setHandle(SEGMENT_STATE_EOF));
        }
        BlobSegment segment = blobSegment.get();
        byte[] responseData = segment.getData();
        int segmentLength = responseData.length - SEGMENT_LENGTH_PREFIX_SIZE;
        responseData[0] = (byte) segmentLength;
        responseData[1] = (byte) (segmentLength >>> Byte.SIZE);
        int segmentState = segment.isComplete() ? getLastSegmentState(segmentLength) : SEGMENT_STATE_PARTIAL;
        return Collections.singleton(new FirebirdGenericResponsePacket().setHandle(segmentState).setDataBuffer(responseData));
    }
    
    private int getMaxSegmentDataLength() {
        return Math.min(Math.max(packet.getSegmentLength() - SEGMENT_LENGTH_PREFIX_SIZE, 0), MAX_SEGMENT_DATA_LENGTH);
    }
    
    private int getLastSegmentState(final int segmentDataLength) {
        return packet.getSegmentLength() - SEGMENT_LENGTH_PREFIX_SIZE - segmentDataLength > SEGMENT_LENGTH_PREFIX_SIZE ? SEGMENT_STATE_EOF : SEGMENT_STATE_COMPLETE;
    }
}
