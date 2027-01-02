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

package org.apache.shardingsphere.database.protocol.firebird.payload;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.firebirdsql.encodings.EncodingDefinition;
import org.firebirdsql.encodings.EncodingFactory;
import org.firebirdsql.encodings.IEncodingFactory;

import java.nio.charset.Charset;

/**
 * Firebird encoding utility class.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class FirebirdEncodingUtils {
    
    private static final IEncodingFactory ENCODING_FACTORY = EncodingFactory.getPlatformDefault();
    
    private static final EncodingDefinition NONE = ENCODING_FACTORY.getEncodingDefinitionByFirebirdName(EncodingFactory.ENCODING_NAME_NONE);
    
    private static final EncodingDefinition OCTETS = ENCODING_FACTORY.getEncodingDefinitionByFirebirdName(EncodingFactory.ENCODING_NAME_OCTETS);
    
    /**
     * Get encoding definition of connection charset.
     *
     * @param charset connection charset
     * @return encoding definition, or definition of NONE if Firebird does not support the charset
     */
    @HighFrequencyInvocation
    public static EncodingDefinition getEncodingDefinition(final Charset charset) {
        EncodingDefinition result = ENCODING_FACTORY.getEncodingDefinitionByCharset(charset);
        return null == result ? NONE : result;
    }
    
    /**
     * Get encoding definition of value with declared character set.
     *
     * <p>Firebird only keeps the declared character set if it is NONE or OCTETS, otherwise it transliterates the value to the connection charset.</p>
     *
     * @param characterSet declared character set
     * @param charset connection charset
     * @return encoding definition
     */
    @HighFrequencyInvocation
    public static EncodingDefinition getEncodingDefinition(final String characterSet, final Charset charset) {
        if ("OCTETS".equalsIgnoreCase(characterSet) || "BINARY".equalsIgnoreCase(characterSet)) {
            return OCTETS;
        }
        return "NONE".equalsIgnoreCase(characterSet) ? NONE : getEncodingDefinition(charset);
    }
}
