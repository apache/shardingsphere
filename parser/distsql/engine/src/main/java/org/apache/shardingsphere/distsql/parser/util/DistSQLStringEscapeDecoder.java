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

package org.apache.shardingsphere.distsql.parser.util;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * DistSQL string escape decoder.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class DistSQLStringEscapeDecoder {
    
    /**
     * Decode standard escapes.
     *
     * @param value value to be decoded
     * @return decoded value
     */
    public static String decode(final String value) {
        if (!value.contains("\\")) {
            return value;
        }
        StringBuilder result = new StringBuilder(value.length());
        int index = 0;
        while (index < value.length()) {
            if ('\\' != value.charAt(index)) {
                result.append(value.charAt(index++));
                continue;
            }
            int backslashEndIndex = findBackslashEnd(value, index);
            int backslashCount = backslashEndIndex - index;
            appendBackslashPairs(backslashCount, result);
            if (0 != backslashCount % 2) {
                if (backslashEndIndex < value.length() && appendStandardEscape(value.charAt(backslashEndIndex), result)) {
                    backslashEndIndex++;
                } else {
                    result.append('\\');
                }
            }
            index = backslashEndIndex;
        }
        return result.toString();
    }
    
    private static int findBackslashEnd(final String value, final int index) {
        int result = index;
        while (result < value.length() && '\\' == value.charAt(result)) {
            result++;
        }
        return result;
    }
    
    private static void appendBackslashPairs(final int backslashCount, final StringBuilder decoded) {
        int backslashPairCount = backslashCount / 2;
        while (backslashPairCount-- > 0) {
            decoded.append('\\');
        }
    }
    
    private static boolean appendStandardEscape(final char value, final StringBuilder builder) {
        switch (value) {
            case 'b':
                builder.append('\b');
                break;
            case 't':
                builder.append('\t');
                break;
            case 'n':
                builder.append('\n');
                break;
            case 'f':
                builder.append('\f');
                break;
            case 'r':
                builder.append('\r');
                break;
            case 's':
                builder.append(' ');
                break;
            case '"':
            case '\'':
                builder.append(value);
                break;
            default:
                return false;
        }
        return true;
    }
}
