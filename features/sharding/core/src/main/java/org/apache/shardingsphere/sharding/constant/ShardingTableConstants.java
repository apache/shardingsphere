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

package org.apache.shardingsphere.sharding.constant;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.util.regex.Pattern;

/**
 * Sharding table constants.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ShardingTableConstants {
    
    /**
     * Trailing numeric data node suffix pattern.
     */
    public static final Pattern DATA_NODE_SUFFIX_PATTERN = Pattern.compile("\\d+$");
    
    /**
     * Pattern for trailing digits or separator-prefixed alphanumeric suffixes ending in a letter.
     */
    public static final Pattern TABLE_SUFFIX_PATTERN = Pattern.compile("(\\d+|(?<=[-_])[a-zA-Z0-9]*[a-zA-Z])$");
    
    public static final char DEFAULT_PADDING_CHAR = '0';
}
