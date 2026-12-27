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

package org.apache.shardingsphere.sql.parser.statement.core.value.identifier;

import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.ToString;
import org.apache.shardingsphere.database.connector.core.metadata.database.enums.QuoteCharacter;
import org.apache.shardingsphere.sql.parser.statement.core.util.SQLUtils;
import org.apache.shardingsphere.sql.parser.statement.core.value.ValueASTNode;

/**
 * Identifier value.
 */
@RequiredArgsConstructor
@Getter
@EqualsAndHashCode
@ToString
public final class IdentifierValue implements ValueASTNode<String> {
    
    private final String value;
    
    private final QuoteCharacter quoteCharacter;
    
    @Getter(AccessLevel.NONE)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private boolean escapeQuoteCharacters;
    
    public IdentifierValue(final String text) {
        quoteCharacter = QuoteCharacter.getQuoteCharacter(text);
        value = null == text ? null : unwrap(text);
    }
    
    private String unwrap(final String text) {
        return QuoteCharacter.BACK_QUOTE == quoteCharacter ? SQLUtils.getRealContentInBackticks(text) : quoteCharacter.unwrap(text);
    }
    
    /**
     * Create identifier value from a decoded double-quoted name.
     *
     * @param value decoded identifier name
     * @return identifier value whose internal double quotes are escaped when rendered
     */
    public static IdentifierValue fromDecodedQuotedName(final String value) {
        IdentifierValue result = new IdentifierValue(value, QuoteCharacter.QUOTE);
        result.escapeQuoteCharacters = true;
        return result;
    }
    
    /**
     * Get value with quote characters, i.e. `table1` or `field1`
     *
     * @return value with quote characters
     */
    public String getValueWithQuoteCharacters() {
        if (null == value) {
            return "";
        }
        return quoteCharacter.wrap(escapeQuoteCharacters ? value.replace("\"", "\"\"") : value);
    }
}
