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

package org.apache.shardingsphere.mcp.support.resource;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.io.ByteArrayOutputStream;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * MCP URI path segment utilities.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class MCPUriPathSegmentUtils {
    
    /**
     * Encode one MCP resource URI path segment.
     *
     * @param pathSegment raw path segment
     * @return encoded path segment
     */
    public static String encodePathSegment(final String pathSegment) {
        return URLEncoder.encode(pathSegment, StandardCharsets.UTF_8).replace("+", "%20");
    }
    
    /**
     * Decode one MCP resource URI path segment.
     *
     * @param pathSegment encoded path segment
     * @return decoded path segment, or empty when percent encoding is malformed
     */
    public static Optional<String> decodePathSegment(final String pathSegment) {
        StringBuilder result = new StringBuilder(pathSegment.length());
        int index = 0;
        while (index < pathSegment.length()) {
            if ('%' != pathSegment.charAt(index)) {
                result.append(pathSegment.charAt(index));
                index++;
                continue;
            }
            index = appendPercentEncodedText(pathSegment, index, result);
            if (index < 0) {
                return Optional.empty();
            }
        }
        return Optional.of(result.toString());
    }
    
    private static int appendPercentEncodedText(final String pathSegment, final int startIndex, final StringBuilder target) {
        int result = startIndex;
        ByteArrayOutputStream encodedBytes = new ByteArrayOutputStream();
        while (result < pathSegment.length() && '%' == pathSegment.charAt(result)) {
            Optional<Integer> decodedByte = decodePercentEncodedByte(pathSegment, result);
            if (decodedByte.isEmpty()) {
                return -1;
            }
            encodedBytes.write(decodedByte.get());
            result += 3;
        }
        Optional<String> decodedText = decodeUtf8(encodedBytes.toByteArray());
        if (decodedText.isEmpty()) {
            return -1;
        }
        target.append(decodedText.get());
        return result;
    }
    
    private static Optional<Integer> decodePercentEncodedByte(final String pathSegment, final int percentIndex) {
        if (percentIndex + 2 >= pathSegment.length()) {
            return Optional.empty();
        }
        int high = Character.digit(pathSegment.charAt(percentIndex + 1), 16);
        int low = Character.digit(pathSegment.charAt(percentIndex + 2), 16);
        return high < 0 || low < 0 ? Optional.empty() : Optional.of((high << 4) | low);
    }
    
    private static Optional<String> decodeUtf8(final byte[] encodedBytes) {
        try {
            return Optional.of(
                    StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(encodedBytes)).toString());
        } catch (final CharacterCodingException ignored) {
            return Optional.empty();
        }
    }
}
