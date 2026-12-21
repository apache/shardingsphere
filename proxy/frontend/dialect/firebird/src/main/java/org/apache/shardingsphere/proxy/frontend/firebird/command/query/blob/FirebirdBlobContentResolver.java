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

package org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidSegstrIdException;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.execute.protocol.FirebirdBlobBinaryProtocolValue;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob.cache.FirebirdBlobWriteCache;

/**
 * Firebird BLOB parameter content resolver.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class FirebirdBlobContentResolver {
    
    /**
     * Resolve a BLOB parameter by ID.
     *
     * @param connectionId connection ID
     * @param transactionId transaction ID
     * @param blobId BLOB ID
     * @return BLOB content
     * @throws InvalidSegstrIdException if the BLOB is unavailable in this connection or transaction
     */
    @HighFrequencyInvocation
    public static byte[] resolve(final int connectionId, final int transactionId, final long blobId) {
        if (0L == blobId) {
            return new byte[0];
        }
        if (blobId < 0L) {
            byte[] result = FirebirdBlobBinaryProtocolValue.getBlobContent(connectionId, blobId);
            ShardingSpherePreconditions.checkNotNull(result, () -> new InvalidSegstrIdException(blobId));
            return result;
        }
        FirebirdBlobWriteCache cache = FirebirdBlobWriteCache.getInstance();
        ShardingSpherePreconditions.checkState(cache.isClosedInTransaction(connectionId, transactionId, blobId), () -> new InvalidSegstrIdException(blobId));
        return cache.getBlobData(connectionId, blobId).get();
    }
}
