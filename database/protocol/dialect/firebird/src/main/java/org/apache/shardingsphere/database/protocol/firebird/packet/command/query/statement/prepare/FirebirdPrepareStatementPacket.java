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

package org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.prepare;

import io.netty.buffer.ByteBuf;
import lombok.Getter;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.info.type.sql.FirebirdSQLInfoPacketType;
import org.apache.shardingsphere.database.protocol.firebird.payload.FirebirdPacketPayload;
import org.apache.shardingsphere.database.protocol.packet.sql.SQLReceivedPacket;
import org.apache.shardingsphere.infra.hint.HintValueContext;
import org.apache.shardingsphere.infra.hint.SQLHintUtils;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Firebird allocate statement packet.
 */
@Getter
public final class FirebirdPrepareStatementPacket extends FirebirdCommandPacket implements SQLReceivedPacket {
    
    private static final char YEN_SIGN = 0x00A5;
    
    private static final char OVERLINE = 0x203E;
    
    private static final String REMAPPED_ASCII_SYNTAX = new String(new char[]{YEN_SIGN, OVERLINE});
    
    private static final byte[] SJIS_SINGLE_BYTE_PROBE = new byte[]{0x5C, 0x7E};
    
    private final int transactionId;
    
    private final int statementId;
    
    private final int sqlDialect;
    
    private final HintValueContext hintValueContext;
    
    private final String sql;
    
    private final List<FirebirdSQLInfoPacketType> infoItems = new ArrayList<>();
    
    private int currentItemIdx = -1;
    
    private final int maxLength;
    
    public FirebirdPrepareStatementPacket(final FirebirdPacketPayload payload) {
        payload.skipReserved(4);
        transactionId = payload.readInt4();
        statementId = payload.readInt4();
        sqlDialect = payload.readInt4();
        String originSQL = readSQL(payload);
        hintValueContext = SQLHintUtils.extractHint(originSQL);
        sql = SQLHintUtils.removeHint(originSQL);
        parseInfo(payload.readBuffer());
        maxLength = payload.readInt4();
    }
    
    private String readSQL(final FirebirdPacketPayload payload) {
        String result = payload.readString();
        return requiresAsciiSyntaxRestore(payload.getCharset(), result) ? restoreAsciiSyntax(result) : result;
    }
    
    private boolean requiresAsciiSyntaxRestore(final Charset charset, final String sql) {
        return null != charset && containsRemappedAsciiSyntax(sql) && REMAPPED_ASCII_SYNTAX.equals(new String(SJIS_SINGLE_BYTE_PROBE, charset));
    }
    
    private boolean containsRemappedAsciiSyntax(final String sql) {
        for (int i = 0; i < sql.length(); i++) {
            char current = sql.charAt(i);
            if (YEN_SIGN == current || OVERLINE == current) {
                return true;
            }
        }
        return false;
    }
    
    private String restoreAsciiSyntax(final String sql) {
        int length = sql.length();
        StringBuilder result = new StringBuilder(length);
        Set<Character> unmatchedQDelimiters = new HashSet<>();
        int i = 0;
        while (i < length) {
            i = appendNextSQLToken(sql, i, unmatchedQDelimiters, result);
        }
        return result.toString();
    }
    
    private int appendNextSQLToken(final String sql, final int index, final Set<Character> unmatchedQDelimiters, final StringBuilder result) {
        char current = sql.charAt(index);
        if (startsWith(sql, index, '-', '-')) {
            return appendLineComment(sql, index, result);
        }
        if (startsWith(sql, index, '/', '*')) {
            return appendBlockComment(sql, index, result);
        }
        if (isQStringStart(sql, index)) {
            return appendQString(sql, index, unmatchedQDelimiters, result);
        }
        if ('\'' == current || '"' == current) {
            return appendQuotedToken(sql, index, current, result);
        }
        result.append(restoreAsciiChar(current));
        return index + 1;
    }
    
    private boolean startsWith(final String sql, final int index, final char first, final char second) {
        return first == sql.charAt(index) && index + 1 < sql.length() && second == sql.charAt(index + 1);
    }
    
    private int appendLineComment(final String sql, final int startIndex, final StringBuilder result) {
        int i = startIndex;
        int length = sql.length();
        while (i < length) {
            char current = sql.charAt(i);
            result.append(restoreAsciiChar(current));
            i++;
            if ('\n' == current || '\r' == current) {
                return i;
            }
        }
        return i;
    }
    
    private int appendBlockComment(final String sql, final int startIndex, final StringBuilder result) {
        result.append("/*");
        int i = startIndex + 2;
        int length = sql.length();
        while (i < length) {
            if (startsWith(sql, i, '*', '/')) {
                result.append("*/");
                return i + 2;
            }
            result.append(restoreAsciiChar(sql.charAt(i)));
            i++;
        }
        return i;
    }
    
    private boolean isQStringStart(final String sql, final int index) {
        char current = sql.charAt(index);
        if ('Q' != current && 'q' != current) {
            return false;
        }
        if (index + 4 >= sql.length() || '\'' != sql.charAt(index + 1)) {
            return false;
        }
        return 0 == index || !isIdentifierPart(sql.charAt(index - 1));
    }
    
    private boolean isIdentifierPart(final char current) {
        return Character.isLetterOrDigit(current) || '_' == current || '$' == current;
    }
    
    private int appendQString(final String sql, final int startIndex, final Set<Character> unmatchedQDelimiters, final StringBuilder result) {
        char openDelimiter = sql.charAt(startIndex + 2);
        char closeDelimiter = getQStringCloseDelimiter(openDelimiter);
        int closeIndex = findQStringCloseIndex(sql, startIndex + 3, closeDelimiter, unmatchedQDelimiters);
        if (closeIndex < 0) {
            unmatchedQDelimiters.add(closeDelimiter);
            result.append(sql.charAt(startIndex));
            return startIndex + 1;
        }
        result.append(sql.charAt(startIndex)).append('\'').append(restoreAsciiChar(openDelimiter)).append(sql, startIndex + 3, closeIndex).append(restoreAsciiChar(closeDelimiter)).append('\'');
        return closeIndex + 2;
    }
    
    private char getQStringCloseDelimiter(final char openDelimiter) {
        switch (openDelimiter) {
            case '(':
                return ')';
            case '[':
                return ']';
            case '{':
                return '}';
            case '<':
                return '>';
            default:
                return openDelimiter;
        }
    }
    
    private int findQStringCloseIndex(final String sql, final int startIndex, final char closeDelimiter, final Set<Character> unmatchedQDelimiters) {
        if (unmatchedQDelimiters.contains(closeDelimiter)) {
            return -1;
        }
        for (int i = startIndex; i + 1 < sql.length(); i++) {
            if (closeDelimiter == sql.charAt(i) && '\'' == sql.charAt(i + 1)) {
                return i;
            }
        }
        return -1;
    }
    
    private int appendQuotedToken(final String sql, final int startIndex, final char quote, final StringBuilder result) {
        result.append(quote);
        int i = startIndex + 1;
        int length = sql.length();
        while (i < length) {
            char current = sql.charAt(i);
            result.append(current);
            i++;
            if (quote == current) {
                if (i < length && quote == sql.charAt(i)) {
                    result.append(quote);
                    i++;
                } else {
                    return i;
                }
            }
        }
        return i;
    }
    
    private char restoreAsciiChar(final char current) {
        if (YEN_SIGN == current) {
            return '\\';
        }
        return OVERLINE == current ? '~' : current;
    }
    
    private void parseInfo(final ByteBuf buffer) {
        while (buffer.isReadable()) {
            infoItems.add(FirebirdSQLInfoPacketType.valueOf(buffer.readByte()));
        }
    }
    
    /**
     * Check whether the statement handle is valid.
     *
     * @return whether the statement handle is valid
     */
    public boolean isValidStatementHandle() {
        return 0xFFFF != statementId;
    }
    
    /**
     * Move to the next info item.
     *
     * @return {@code true} if there is a next item, {@code false} otherwise
     */
    public boolean nextItem() {
        ++currentItemIdx;
        return currentItemIdx < infoItems.size();
    }
    
    /**
     * Get the current SQL information item.
     *
     * @return current SQL information item
     */
    public FirebirdSQLInfoPacketType getCurrentItem() {
        return infoItems.get(currentItemIdx);
    }
    
    @Override
    public String getSQL() {
        return sql;
    }
    
    @Override
    protected void write(final FirebirdPacketPayload payload) {
    }
    
    /**
     * Get length of packet.
     *
     * @param payload Firebird packet payload
     * @return Length of packet
     */
    public static int getLength(final FirebirdPacketPayload payload) {
        int length = 16;
        length += payload.getBufferLength(length);
        length += payload.getBufferLength(length);
        return length + 4;
    }
}
