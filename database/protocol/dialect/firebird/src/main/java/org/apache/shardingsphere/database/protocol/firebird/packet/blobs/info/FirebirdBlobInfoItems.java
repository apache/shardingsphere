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

package org.apache.shardingsphere.database.protocol.firebird.packet.blobs.info;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.database.protocol.firebird.packet.commonrequests.FirebirdInfoItem;

import java.util.HashMap;
import java.util.Map;

/**
 * Firebird blob info items.
 */
@RequiredArgsConstructor
@Getter
public enum FirebirdBlobInfoItems implements FirebirdInfoItem {
    
    NUM_SEGMENTS(4),
    MAX_SEGMENT(5),
    TOTAL_LENGTH(6),
    TYPE(7);
    
    private static final Map<Integer, FirebirdBlobInfoItems> FIREBIRD_BLOB_INFO_TYPE_CACHE = new HashMap<>();
    
    private final int code;
    
    static {
        for (FirebirdBlobInfoItems each : values()) {
            FIREBIRD_BLOB_INFO_TYPE_CACHE.put(each.code, each);
        }
    }
    
    /**
     * Value of.
     *
     * @param code blob info item code
     * @return BLOB info item or {@code null} if the code is unrecognized
     */
    public static FirebirdBlobInfoItems valueOf(final int code) {
        return FIREBIRD_BLOB_INFO_TYPE_CACHE.get(code);
    }
    
    @Override
    public boolean isCommon() {
        return false;
    }
}
