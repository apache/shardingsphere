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

package org.apache.shardingsphere.database.protocol.firebird.constant.protocol;

import com.google.common.base.Preconditions;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.HashMap;
import java.util.Map;

/**
 * Firebird protocol version.
 */
@RequiredArgsConstructor
@Getter
public enum FirebirdProtocolVersion {
    
    PROTOCOL_VERSION10(10),
    
    PROTOCOL_VERSION11(FirebirdProtocolVersion.FB_PROTOCOL_FLAG | 11),
    
    PROTOCOL_VERSION12(FirebirdProtocolVersion.FB_PROTOCOL_FLAG | 12),
    
    PROTOCOL_VERSION13(FirebirdProtocolVersion.FB_PROTOCOL_FLAG | 13),
    
    PROTOCOL_VERSION14(FirebirdProtocolVersion.FB_PROTOCOL_FLAG | 14),
    
    PROTOCOL_VERSION15(FirebirdProtocolVersion.FB_PROTOCOL_FLAG | 15),
    
    PROTOCOL_VERSION16(FirebirdProtocolVersion.FB_PROTOCOL_FLAG | 16),
    
    PROTOCOL_VERSION17(FirebirdProtocolVersion.FB_PROTOCOL_FLAG | 17),
    
    PROTOCOL_VERSION18(FirebirdProtocolVersion.FB_PROTOCOL_FLAG | 18),
    
    PROTOCOL_VERSION19(FirebirdProtocolVersion.FB_PROTOCOL_FLAG | 19);
    
    private static final Map<Integer, FirebirdProtocolVersion> FIREBIRD_PROTOCOL_VERSION_CACHE = new HashMap<>();
    
    private static final int FB_PROTOCOL_FLAG = 0x8000;
    
    private final int code;
    
    static {
        for (FirebirdProtocolVersion each : values()) {
            FIREBIRD_PROTOCOL_VERSION_CACHE.put(each.code, each);
        }
    }
    
    /**
     * Value of.
     *
     * @param code protocol version code
     * @return Firebird arch type
     */
    public static FirebirdProtocolVersion valueOf(final int code) {
        FirebirdProtocolVersion result = FIREBIRD_PROTOCOL_VERSION_CACHE.get(code);
        Preconditions.checkNotNull(result, "Cannot find '%s' in arch type", code);
        return result;
    }
}
