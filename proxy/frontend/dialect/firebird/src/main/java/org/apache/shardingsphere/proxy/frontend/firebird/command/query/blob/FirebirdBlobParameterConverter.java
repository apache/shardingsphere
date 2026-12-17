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

import org.apache.shardingsphere.database.exception.core.exception.SQLDialectException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.BlobFilterNotFoundException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.BlobTruncationException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.ConversionErrorException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.DateTimeRangeExceededException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidTimeZoneException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.MalformedStringException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.NumericOutOfRangeException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.ParameterConversionException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.StringTruncationException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.UnsupportedBlobFilterException;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.FirebirdBinaryColumnType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdBatchColumnDescriptor;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.prepare.FirebirdReturnColumnPacket;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.firebirdsql.gds.ISCConstants;
import org.jspecify.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CoderResult;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Month;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * BLOB parameter converter for Firebird.
 *
 * <p>Mirrors how Firebird moves a BLOB value of a client message to the statement parameter: {@code mapInOut}, {@code blb::move} and {@code move_to_string}.
 * A text BLOB is moved to a text BLOB parameter with transliteration between two different real character sets.
 * A BLOB is moved to an OCTETS parameter as raw bytes.
 * Other non-BLOB parameters receive text read through the BLOB filter in the parameter character set or ASCII before conversion to the parameter type.
 * Firebird describes text parameters in the character set of the connection if it is a real one; otherwise the text keeps the character set of the BLOB.
 * Numeric, boolean and temporal parameters are converted before JDBC binding.
 * An error of the move is reported as {@link ParameterConversionException}.</p>
 */
@HighFrequencyInvocation
public final class FirebirdBlobParameterConverter {
    
    private static final int MAX_STRING_LENGTH = 65535;
    
    private static final int CHARSET_ASCII = 2;
    
    private static final int CHARSET_SJIS = 5;
    
    private static final int CHARSET_EUCJ = 6;
    
    private static final int CHARSET_KSC5601 = 44;
    
    private static final int CHARSET_BIG5 = 56;
    
    private static final int CHARSET_GB2312 = 57;
    
    private static final Collection<Integer> UTF8_CHARSET_IDS = Arrays.asList(3, 4);
    
    private static final Collection<Integer> DOUBLE_BYTE_CHARSET_IDS = Arrays.asList(CHARSET_SJIS, CHARSET_EUCJ, CHARSET_KSC5601, CHARSET_BIG5, CHARSET_GB2312);
    
    private static final int VALIDATION_BUFFER_SIZE = 1024;
    
    private static final int EXPONENT_LIMIT = 3276;
    
    private static final int MAX_DOUBLE_EXPONENT = 308;
    
    private static final int POWER_OF_TEN_STEP = 32;
    
    private static final int INT128_BITS = 128;
    
    private static final int MAX_DECIMAL_DIGITS = 39;
    
    private static final BigInteger INT128_LIMIT_BY_TEN = BigInteger.ONE.shiftLeft(INT128_BITS - 1).divide(BigInteger.TEN);
    
    private static final Pattern DATE_PATTERN = Pattern.compile("(\\d{1,4}|[a-zA-Z]{3,9})([ \\t]*+[./-][ \\t]*+|[ \\t]++)(\\d{1,2}|[a-zA-Z]{3,9})(?:([ \\t]*+[./-][ \\t]*+|[ \\t]++)(\\d{1,4})?)?");
    
    private static final Pattern TIME_PATTERN = Pattern.compile("(\\d{1,2})[ \\t]*+:[ \\t]*+(\\d{1,2})(?:[ \\t]*+:[ \\t]*+(\\d{1,2}))?(?:[ \\t]*+[.:][ \\t]*+(\\d{1,4}))?");
    
    private static final Pattern OFFSET_PATTERN = Pattern.compile("[+-][ \\t]*+(\\d++)[ \\t]*+:[ \\t]*+(\\d++)");
    
    private static final LocalDate TIME_ZONE_BASE_DATE = LocalDate.of(2020, 1, 1);
    
    private static final Map<String, String> TIME_ZONE_REGIONS = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    
    private static final Month[] MONTHS = Month.values();
    
    private static final String UNMAPPABLE_REPLACEMENT = String.valueOf(Character.MIN_VALUE);
    
    static {
        for (String each : ZoneId.getAvailableZoneIds()) {
            TIME_ZONE_REGIONS.put(each, each);
        }
        TIME_ZONE_REGIONS.putAll(ZoneId.SHORT_IDS);
        TIME_ZONE_REGIONS.put("EST", "-05:00");
        TIME_ZONE_REGIONS.put("MST", "-07:00");
        TIME_ZONE_REGIONS.put("HST", "-10:00");
        TIME_ZONE_REGIONS.put("Canada/East-Saskatchewan", "America/Regina");
        TIME_ZONE_REGIONS.put("Factory", "GMT");
        TIME_ZONE_REGIONS.put("GMT+0", "GMT");
        TIME_ZONE_REGIONS.put("GMT-0", "GMT");
        TIME_ZONE_REGIONS.put("ROC", "Asia/Taipei");
        TIME_ZONE_REGIONS.put("US/Pacific-New", "America/Los_Angeles");
    }
    
    private final int connectionCharsetId;
    
    private final Optional<Charset> connectionCharset;
    
    private final Map<Charset, CharsetDecoder> wellFormedDecoders = new HashMap<>(2, 1F);
    
    private final Map<Charset, CharsetDecoder> replacingDecoders = new HashMap<>(2, 1F);
    
    public FirebirdBlobParameterConverter(final int connectionCharsetId) {
        this.connectionCharsetId = connectionCharsetId;
        connectionCharset = FirebirdBlobParameterBufferUtils.findJavaCharset(connectionCharsetId);
    }
    
    /**
     * Judge whether Firebird reads the BLOB while it moves the message to the parameter.
     *
     * <p>Firebird reads the BLOB to convert it to another type, sub type or character set, or to validate text moved from {@code NONE} or {@code BINARY};
     * otherwise it moves the BLOB ID, and the BLOB is read when the statement uses it.</p>
     *
     * @param field BLOB field of message
     * @param parameter statement parameter
     * @return whether Firebird reads the BLOB while it moves the message
     */
    public boolean isReadOnMove(final FirebirdBatchColumnDescriptor field, final FirebirdReturnColumnPacket parameter) {
        if (FirebirdBinaryColumnType.BLOB != parameter.getColumnType()) {
            return true;
        }
        if (isBlobValidationRequired(field, parameter)) {
            return true;
        }
        Optional<Integer> parameterSubType = parameter.findBlobSubType();
        if (ISCConstants.BLOB_SUB_TYPE_BINARY == field.getSubType() || !parameterSubType.isPresent() || ISCConstants.BLOB_SUB_TYPE_BINARY == parameterSubType.get()) {
            return false;
        }
        int fieldCharsetId = getFieldCharsetId(field);
        return field.getSubType() != parameterSubType.get() || ISCConstants.BLOB_SUB_TYPE_TEXT == field.getSubType()
                && fieldCharsetId > ISCConstants.CS_BINARY && connectionCharsetId > ISCConstants.CS_BINARY && fieldCharsetId != connectionCharsetId;
    }
    
    private boolean isBlobValidationRequired(final FirebirdBatchColumnDescriptor field, final FirebirdReturnColumnPacket parameter) {
        Optional<Integer> parameterSubType = parameter.findBlobSubType();
        int fieldCharsetId = ISCConstants.BLOB_SUB_TYPE_TEXT == field.getSubType() ? getFieldCharsetId(field) : ISCConstants.CS_BINARY;
        return parameterSubType.isPresent() && ISCConstants.BLOB_SUB_TYPE_TEXT == parameterSubType.get() && connectionCharsetId > ISCConstants.CS_BINARY
                && (ISCConstants.BLOB_SUB_TYPE_BINARY == field.getSubType() || ISCConstants.BLOB_SUB_TYPE_TEXT == field.getSubType())
                && (ISCConstants.CS_NONE == fieldCharsetId || ISCConstants.CS_BINARY == fieldCharsetId);
    }
    
    private int getFieldCharsetId(final FirebirdBatchColumnDescriptor field) {
        return FirebirdBlobParameterBufferUtils.getActualCharset(field.getScale(), connectionCharsetId);
    }
    
    /**
     * Convert BLOB value of message to parameter value.
     *
     * @param content BLOB content
     * @param field BLOB field of message
     * @param parameter statement parameter
     * @return parameter value
     * @throws ParameterConversionException if Firebird cannot move the BLOB value to the parameter
     */
    public Object convert(final byte[] content, final FirebirdBatchColumnDescriptor field, final FirebirdReturnColumnPacket parameter) {
        try {
            return convertValue(content, field, parameter);
        } catch (final SQLDialectException ex) {
            throw new ParameterConversionException(ex);
        }
    }
    
    private Object convertValue(final byte[] content, final FirebirdBatchColumnDescriptor field, final FirebirdReturnColumnPacket parameter) {
        FirebirdBinaryColumnType type = parameter.getColumnType();
        if (FirebirdBinaryColumnType.BLOB == type) {
            return toBlob(content, field, parameter);
        }
        if (isText(type)) {
            return toText(content, field, parameter);
        }
        String value = new String(readText(content, field, CHARSET_ASCII), StandardCharsets.ISO_8859_1);
        switch (type) {
            case BOOLEAN:
                return toBoolean(value);
            case SHORT:
            case LONG:
            case INT64:
                return toInteger(value, type);
            case NUMERIC:
            case DECIMAL:
                return toExactNumber(value, parameter);
            case FLOAT:
            case DOUBLE:
                return toNumber(value, type);
            case DATE:
            case TIME:
            case TIMESTAMP:
            case TIME_TZ:
            case TIMESTAMP_TZ:
                return toDateTime(value, type);
            default:
                return value;
        }
    }
    
    private Object toBlob(final byte[] content, final FirebirdBatchColumnDescriptor field, final FirebirdReturnColumnPacket parameter) {
        if (isBlobValidationRequired(field, parameter)) {
            checkBlobWellFormed(content);
            return content;
        }
        if (!isReadOnMove(field, parameter)) {
            return content;
        }
        int targetSubType = parameter.findBlobSubType().get();
        ShardingSpherePreconditions.checkState(ISCConstants.BLOB_SUB_TYPE_TEXT == targetSubType, () -> new BlobFilterNotFoundException(field.getSubType(), targetSubType));
        byte[] text = filter(content, field, connectionCharsetId);
        return connectionCharset.isPresent() ? decode(text, connectionCharset.get(), false) : text;
    }
    
    private void checkBlobWellFormed(final byte[] content) {
        if (CHARSET_ASCII == connectionCharsetId) {
            for (byte each : content) {
                ShardingSpherePreconditions.checkState(each >= 0, MalformedStringException::new);
            }
        } else if (UTF8_CHARSET_IDS.contains(connectionCharsetId)) {
            checkUtf8BlobWellFormed(content);
        } else if (DOUBLE_BYTE_CHARSET_IDS.contains(connectionCharsetId)) {
            checkDoubleByteBlobWellFormed(content);
        }
    }
    
    private void checkUtf8BlobWellFormed(final byte[] content) {
        CharsetDecoder decoder = wellFormedDecoders.computeIfAbsent(connectionCharset.get(), each -> createDecoder(each, CodingErrorAction.REPORT));
        decoder.reset();
        ByteBuffer input = ByteBuffer.wrap(content);
        CharBuffer chars = CharBuffer.allocate(Math.min(content.length, VALIDATION_BUFFER_SIZE));
        CoderResult result;
        do {
            result = decoder.decode(input, chars, true);
            chars.clear();
        } while (result.isOverflow());
        ShardingSpherePreconditions.checkState(result.isUnderflow(), MalformedStringException::new);
    }
    
    private void checkDoubleByteBlobWellFormed(final byte[] content) {
        int index = 0;
        while (index < content.length) {
            int first = content[index++] & 0xFF;
            if (isDoubleByteStart(first)) {
                ShardingSpherePreconditions.checkState(index < content.length, MalformedStringException::new);
                int second = content[index++] & 0xFF;
                if (CHARSET_GB2312 == connectionCharsetId) {
                    ShardingSpherePreconditions.checkState(first >= 0xA1 && first <= 0xFE && second >= 0xA1 && second <= 0xFE, MalformedStringException::new);
                }
            }
        }
    }
    
    private boolean isDoubleByteStart(final int value) {
        if (CHARSET_SJIS == connectionCharsetId) {
            return value >= 0x80 && value <= 0x9F || value >= 0xE0 && value <= 0xEF;
        }
        if (CHARSET_BIG5 == connectionCharsetId) {
            return value >= 0xA1 && value <= 0xFE;
        }
        return value >= 0x80;
    }
    
    private boolean isText(final FirebirdBinaryColumnType type) {
        return FirebirdBinaryColumnType.TEXT == type || FirebirdBinaryColumnType.VARYING == type || FirebirdBinaryColumnType.LEGACY_TEXT == type || FirebirdBinaryColumnType.LEGACY_VARYING == type;
    }
    
    private Object toText(final byte[] content, final FirebirdBatchColumnDescriptor field, final FirebirdReturnColumnPacket parameter) {
        Optional<Integer> length = parameter.findColumnLength();
        if (parameter.isOctetsColumn()) {
            byte[] octets = readText(content, field, ISCConstants.CS_BINARY);
            return length.isPresent() ? truncateOctets(octets, length.get()) : octets;
        }
        byte[] text = readText(content, field, connectionCharset.isPresent() ? connectionCharsetId : ISCConstants.CS_NONE);
        Optional<Charset> textCharset = connectionCharset.isPresent() ? connectionCharset : findFieldCharset(field);
        if (!textCharset.isPresent()) {
            return text;
        }
        String result = decode(text, textCharset.get(), true);
        return length.isPresent() ? truncate(result, length.get()) : result;
    }
    
    private byte[] truncateOctets(final byte[] octets, final int length) {
        if (octets.length <= length) {
            return octets;
        }
        int end = octets.length;
        while (end > length && 0 == octets[end - 1]) {
            end--;
        }
        ShardingSpherePreconditions.checkState(end == length, () -> new StringTruncationException(length, octets.length));
        return Arrays.copyOf(octets, length);
    }
    
    private Optional<Charset> findFieldCharset(final FirebirdBatchColumnDescriptor field) {
        return ISCConstants.BLOB_SUB_TYPE_TEXT == field.getSubType() ? FirebirdBlobParameterBufferUtils.findJavaCharset(getFieldCharsetId(field)) : Optional.empty();
    }
    
    private String truncate(final String text, final int length) {
        int textLength = text.codePointCount(0, text.length());
        if (textLength <= length) {
            return text;
        }
        int trimmedEnd = text.length();
        while (trimmedEnd > 0 && ' ' == text.charAt(trimmedEnd - 1)) {
            trimmedEnd--;
        }
        ShardingSpherePreconditions.checkState(textLength - (text.length() - trimmedEnd) <= length, () -> new StringTruncationException(length, textLength));
        return text.substring(0, text.offsetByCodePoints(0, length));
    }
    
    private boolean toBoolean(final String value) {
        int start = 0;
        int end = value.length();
        while (start < end && isBooleanWhitespace(value.charAt(start))) {
            start++;
        }
        while (end > start && isBooleanWhitespace(value.charAt(end - 1))) {
            end--;
        }
        String literal = value.substring(start, end);
        if ("TRUE".equalsIgnoreCase(literal)) {
            return true;
        }
        ShardingSpherePreconditions.checkState("FALSE".equalsIgnoreCase(literal), () -> createConversionError(value));
        return false;
    }
    
    private boolean isBooleanWhitespace(final char value) {
        return ' ' == value || value >= '\t' && value <= '\r';
    }
    
    private Number toInteger(final String value, final FirebirdBinaryColumnType type) {
        if (FirebirdBinaryColumnType.SHORT == type) {
            return (short) toLong(value, Short.SIZE, 0);
        }
        if (FirebirdBinaryColumnType.LONG == type) {
            return (int) toLong(value, Integer.SIZE, 0);
        }
        return toLong(value, Long.SIZE, 0);
    }
    
    private long toLong(final String value, final int bits, final int targetScale) {
        int start = skipSpaces(value);
        long maxValue = Long.MAX_VALUE >>> Long.SIZE - bits;
        if (!isHex(value, start)) {
            return toDecimalLong(value, start, maxValue, targetScale);
        }
        long hex = toHexLong(value, start + 2, bits);
        if (Short.SIZE == bits) {
            hex = (short) hex;
        } else if (Integer.SIZE == bits) {
            hex = (int) hex;
        }
        return adjustForScale(hex, -targetScale, maxValue / 10);
    }
    
    private int skipSpaces(final String value) {
        int result = 0;
        while (result < value.length() && ' ' == value.charAt(result)) {
            result++;
        }
        return result;
    }
    
    private boolean isHex(final String value, final int start) {
        return start + 2 < value.length() && '0' == value.charAt(start) && 'X' == Character.toUpperCase(value.charAt(start + 1));
    }
    
    private long toHexLong(final String value, final int start, final int bits) {
        int digitsEnd = start;
        while (digitsEnd < value.length() && '\0' != value.charAt(digitsEnd) && ' ' != value.charAt(digitsEnd)) {
            digitsEnd++;
        }
        ShardingSpherePreconditions.checkState(isSpacesToEnd(value, digitsEnd) && (value.length() - start) * 4L <= bits, () -> createConversionError(value));
        long result = 0L;
        for (int i = start; i < digitsEnd; i++) {
            char each = value.charAt(i);
            ShardingSpherePreconditions.checkState(each < 128 && Character.digit(each, 16) >= 0, () -> createConversionError(value));
            result = result * 16 + Character.digit(each, 16);
        }
        return digitsEnd - start <= 8 ? result & 0xFFFFFFFFL : result;
    }
    
    private boolean isSpacesToEnd(final String value, final int start) {
        for (int i = start; i < value.length(); i++) {
            if (' ' != value.charAt(i)) {
                return false;
            }
        }
        return true;
    }
    
    private ConversionErrorException createConversionError(final String value) {
        StringBuilder result = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char each = value.charAt(i);
            result.append(each < ' ' || each > Byte.MAX_VALUE ? String.format("#x%02x", (int) each) : String.valueOf(each));
        }
        return new ConversionErrorException(result.toString());
    }
    
    private long toDecimalLong(final String value, final int start, final long maxValue, final int targetScale) {
        long limit = maxValue / 10;
        long result = 0L;
        int scale = 0;
        int sign = 0;
        boolean digitSeen = false;
        boolean fraction = false;
        int index = start;
        for (; index < value.length() && !isExponent(value.charAt(index)); index++) {
            char each = value.charAt(index);
            if (each >= '0' && each <= '9') {
                digitSeen = true;
                if (Long.compareUnsigned(result, limit) > 0) {
                    ShardingSpherePreconditions.checkState(fraction && isZerosToEnd(value, index), NumericOutOfRangeException::new);
                    index = value.length();
                    break;
                }
                ShardingSpherePreconditions.checkState(result != limit || each <= (-1 == sign ? '8' : '7'), NumericOutOfRangeException::new);
                result = result * 10 + each - '0';
                if (fraction) {
                    scale--;
                }
            } else if ('.' == each && !fraction) {
                fraction = true;
            } else if ('-' == each && !digitSeen && 0 == sign && !fraction) {
                sign = -1;
            } else if ('+' == each && !digitSeen && 0 == sign && !fraction) {
                sign = 1;
            } else {
                ShardingSpherePreconditions.checkState(' ' == each && isSpacesToEnd(value, index), () -> createConversionError(value));
                index = value.length();
                break;
            }
        }
        ShardingSpherePreconditions.checkState(digitSeen, () -> createConversionError(value));
        if (-1 == sign && result != -maxValue - 1) {
            result = -result;
        }
        if (index < value.length()) {
            scale += toExponent(value, index + 1);
        }
        return adjustForScale(result, -scale - targetScale, limit);
    }
    
    private boolean isExponent(final char value) {
        return 'e' == value || 'E' == value;
    }
    
    private boolean isZerosToEnd(final String value, final int start) {
        for (int i = start; i < value.length(); i++) {
            if ('0' != value.charAt(i)) {
                return false;
            }
        }
        return true;
    }
    
    private int toExponent(final String value, final int start) {
        int result = 0;
        int sign = 0;
        boolean digitSeen = false;
        for (int index = start; index < value.length(); index++) {
            char each = value.charAt(index);
            if (each >= '0' && each <= '9') {
                digitSeen = true;
                result = result * 10 + each - '0';
                ShardingSpherePreconditions.checkState(result < EXPONENT_LIMIT, NumericOutOfRangeException::new);
            } else if ('-' == each && !digitSeen && 0 == sign) {
                sign = -1;
            } else if ('+' == each && !digitSeen && 0 == sign) {
                sign = 1;
            } else {
                ShardingSpherePreconditions.checkState(' ' == each && isSpacesToEnd(value, index), () -> createConversionError(value));
                break;
            }
        }
        ShardingSpherePreconditions.checkState(digitSeen, () -> createConversionError(value));
        return -1 == sign ? -result : result;
    }
    
    private long adjustForScale(final long value, final int scale, final long limit) {
        long result = value;
        if (scale > 0) {
            long fraction = 0L;
            for (int i = scale; i > 0; i--) {
                fraction = 1 == i ? result % 10 : fraction;
                result /= 10;
            }
            if (fraction > 4) {
                return result + 1;
            }
            return fraction < -4 ? result - 1 : result;
        }
        for (int i = scale; i < 0; i++) {
            ShardingSpherePreconditions.checkState(result <= limit && result >= -limit, NumericOutOfRangeException::new);
            result *= 10;
        }
        return result;
    }
    
    private BigDecimal toExactNumber(final String value, final FirebirdReturnColumnPacket parameter) {
        FirebirdBinaryColumnType storageType = parameter.getStorageType();
        int scale = parameter.getScale();
        switch (storageType) {
            case SHORT:
            case LONG:
            case INT64:
                return BigDecimal.valueOf(toLong(value, storageType.getLength() * Byte.SIZE, scale), scale);
            case INT128:
                BigDecimal result = ((BigDecimal) toNumber(value, parameter.getColumnType())).setScale(scale, RoundingMode.HALF_UP);
                ShardingSpherePreconditions.checkState(result.unscaledValue().bitLength() < INT128_BITS, NumericOutOfRangeException::new);
                return result;
            default:
                return (BigDecimal) toNumber(value, parameter.getColumnType());
        }
    }
    
    private Number toNumber(final String value, final FirebirdBinaryColumnType type) {
        int start = skipSpaces(value);
        boolean exact = FirebirdBinaryColumnType.DECIMAL == type || FirebirdBinaryColumnType.NUMERIC == type;
        if (exact && isHex(value, start)) {
            return toHexDecimal(value, start + 2);
        }
        int index = start;
        boolean negative = index < value.length() && '-' == value.charAt(index);
        if (negative || index < value.length() && '+' == value.charAt(index)) {
            index++;
        }
        double mantissa = 0D;
        boolean digitSeen = false;
        int point = -1;
        int digits = 0;
        for (; index < value.length(); index++) {
            char each = value.charAt(index);
            if (each >= '0' && each <= '9') {
                digitSeen = true;
                if (!exact) {
                    mantissa = mantissa * 10D + (each - '0');
                } else if (digits >= MAX_DECIMAL_DIGITS - 1 && new BigDecimal(value.substring(start, index)).unscaledValue().abs().compareTo(INT128_LIMIT_BY_TEN) > 0) {
                    ShardingSpherePreconditions.checkState(-1 != point && isZerosToEnd(value, index), NumericOutOfRangeException::new);
                    return toBigDecimal(value.substring(start, index), 0);
                } else if (0 != digits || '0' != each) {
                    digits++;
                }
            } else if ('.' == each && -1 == point) {
                point = index;
            } else {
                break;
            }
        }
        ShardingSpherePreconditions.checkState(digitSeen, () -> createConversionError(value));
        int exponent = getExponent(value, index);
        if (exact) {
            return toBigDecimal(value.substring(start, index), exponent);
        }
        int fractionDigits = -1 == point ? 0 : index - point - 1;
        double result = scaleDouble(negative ? -mantissa : mantissa, fractionDigits - exponent);
        if (FirebirdBinaryColumnType.FLOAT == type) {
            ShardingSpherePreconditions.checkState(Math.abs(result) <= Float.MAX_VALUE, NumericOutOfRangeException::new);
            return (float) result;
        }
        return result;
    }
    
    private BigDecimal toHexDecimal(final String value, final int start) {
        String digits = value.substring(start).trim();
        ShardingSpherePreconditions.checkState(value.length() - start <= INT128_BITS / 4 && isSpacesToEnd(value, start + digits.length()), () -> createConversionError(value));
        if (digits.isEmpty()) {
            return BigDecimal.ZERO;
        }
        for (int i = 0; i < digits.length(); i++) {
            ShardingSpherePreconditions.checkState(Character.digit(digits.charAt(i), 16) >= 0, () -> createConversionError(value));
        }
        BigInteger number = new BigInteger(digits, 16);
        return new BigDecimal(number.testBit(INT128_BITS - 1) ? number.subtract(BigInteger.ONE.shiftLeft(INT128_BITS)) : number);
    }
    
    private BigDecimal toBigDecimal(final String mantissa, final int exponent) {
        BigDecimal result = new BigDecimal(mantissa).scaleByPowerOfTen(exponent);
        ShardingSpherePreconditions.checkState(result.unscaledValue().bitLength() < INT128_BITS, NumericOutOfRangeException::new);
        if (result.scale() < 0 && 0 != result.signum()) {
            ShardingSpherePreconditions.checkState(result.precision() - result.scale() <= MAX_DECIMAL_DIGITS && result.toBigInteger().bitLength() < INT128_BITS, NumericOutOfRangeException::new);
        }
        return result;
    }
    
    private int getExponent(final String value, final int index) {
        if (index < value.length() && isExponent(value.charAt(index))) {
            return toExponent(value, index + 1);
        }
        ShardingSpherePreconditions.checkState(isSpacesToEnd(value, index), () -> createConversionError(value));
        return 0;
    }
    
    private double scaleDouble(final double value, final int scale) {
        ShardingSpherePreconditions.checkState(Math.abs(scale) <= MAX_DOUBLE_EXPONENT, NumericOutOfRangeException::new);
        double result = value;
        if (0 != scale) {
            int power = Math.abs(scale);
            double factor = Math.pow(10D, power / POWER_OF_TEN_STEP * POWER_OF_TEN_STEP) * Math.pow(10D, power % POWER_OF_TEN_STEP);
            result = scale > 0 ? value / factor : value * factor;
        }
        ShardingSpherePreconditions.checkState(Double.isFinite(result), NumericOutOfRangeException::new);
        return result;
    }
    
    private Object toDateTime(final String value, final FirebirdBinaryColumnType type) {
        String literal = trimDateTime(value);
        try {
            if ("NOW".equalsIgnoreCase(literal)) {
                ZonedDateTime now = ZonedDateTime.now().truncatedTo(ChronoUnit.MILLIS);
                return FirebirdBinaryColumnType.TIMESTAMP_TZ == type ? now : toTemporalValue(now.toLocalDateTime(), type, null);
            }
            if (FirebirdBinaryColumnType.TIME == type || FirebirdBinaryColumnType.TIME_TZ == type) {
                return toTime(value, literal, null, type);
            }
            Matcher date = DATE_PATTERN.matcher(literal);
            if (!date.lookingAt()) {
                return toRelativeDate(literal, value, type);
            }
            if (date.end() == literal.length()) {
                return toTemporalValue(toDate(date, value, type).atStartOfDay(), type, null);
            }
            ShardingSpherePreconditions.checkState(FirebirdBinaryColumnType.DATE != type && null != date.group(5) && !Character.isDigit(literal.charAt(date.end())),
                    () -> createConversionError(value));
            String suffix = trimDateTime(literal.substring(date.end()));
            if (Character.isDigit(suffix.charAt(0))) {
                return toTime(value, suffix, date, type);
            }
            ZoneId zone = parseTimeZone(suffix);
            return toTemporalValue(toDate(date, value, type).atStartOfDay(), type, zone);
        } catch (final DateTimeException | NumberFormatException ex) {
            throw createConversionError(value);
        }
    }
    
    private String trimDateTime(final String value) {
        int start = 0;
        int end = value.length();
        while (start < end && isDateTimeSpace(value.charAt(start))) {
            start++;
        }
        while (end > start && isDateTimeSpace(value.charAt(end - 1))) {
            end--;
        }
        return value.substring(start, end);
    }
    
    private boolean isDateTimeSpace(final char value) {
        return ' ' == value || '\t' == value;
    }
    
    private Object toTemporalValue(final LocalDateTime dateTime, final FirebirdBinaryColumnType type, @Nullable final ZoneId zone) {
        if (FirebirdBinaryColumnType.DATE == type) {
            return dateTime.toLocalDate();
        }
        if (FirebirdBinaryColumnType.TIME_TZ == type || FirebirdBinaryColumnType.TIMESTAMP_TZ == type) {
            ZonedDateTime zoned = dateTime.atZone(null == zone ? ZoneId.systemDefault() : zone);
            if (!(zoned.getZone() instanceof ZoneOffset)) {
                return zoned;
            }
            return FirebirdBinaryColumnType.TIME_TZ == type ? zoned.toOffsetDateTime().toOffsetTime() : zoned.toOffsetDateTime();
        }
        LocalDateTime local = null == zone ? dateTime : dateTime.atZone(zone).withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
        return FirebirdBinaryColumnType.TIME == type ? local.toLocalTime() : local;
    }
    
    private Object toTime(final String value, final String literal, @Nullable final Matcher date, final FirebirdBinaryColumnType type) {
        Matcher time = TIME_PATTERN.matcher(literal);
        ShardingSpherePreconditions.checkState(time.lookingAt() && (time.end() == literal.length() || !Character.isDigit(literal.charAt(time.end()))), () -> createConversionError(value));
        String zone = trimDateTime(literal.substring(time.end()));
        if (null == time.group(4) && (zone.startsWith(":") || zone.startsWith("."))) {
            ShardingSpherePreconditions.checkState(1 == zone.length(), () -> createConversionError(value));
            zone = "";
        }
        ZoneId zoneId = zone.isEmpty() ? null : parseTimeZone(zone);
        LocalTime clock = toLocalTime(time);
        if (FirebirdBinaryColumnType.TIME == type) {
            return null == zoneId ? clock : LocalDate.now().atTime(clock).atZone(zoneId).withZoneSameInstant(ZoneId.systemDefault()).toLocalTime();
        }
        LocalDate day = null == date ? TIME_ZONE_BASE_DATE : toDate(date, value, type);
        return toTemporalValue(day.atTime(clock), type, zoneId);
    }
    
    private ZoneId parseTimeZone(final String zone) {
        try {
            if ('+' != zone.charAt(0) && '-' != zone.charAt(0)) {
                String region = TIME_ZONE_REGIONS.get(zone);
                ShardingSpherePreconditions.checkNotNull(region, () -> new InvalidTimeZoneException(zone));
                return ZoneId.of(region);
            }
            Matcher offset = OFFSET_PATTERN.matcher(zone);
            ShardingSpherePreconditions.checkState(offset.matches(), () -> new InvalidTimeZoneException(zone));
            int hours = Integer.parseInt(offset.group(1));
            int minutes = Integer.parseInt(offset.group(2));
            ShardingSpherePreconditions.checkState(minutes < 60 && (hours < 14 || 14 == hours && 0 == minutes),
                    () -> new InvalidTimeZoneException(String.format(Locale.ROOT, "%c%02d:%02d", zone.charAt(0), hours, minutes)));
            int sign = '-' == zone.charAt(0) ? -1 : 1;
            return ZoneOffset.ofHoursMinutes(sign * hours, sign * minutes);
        } catch (final DateTimeException | NumberFormatException ex) {
            throw new InvalidTimeZoneException(zone);
        }
    }
    
    private LocalTime toLocalTime(final Matcher time) {
        int second = null == time.group(3) ? 0 : Integer.parseInt(time.group(3));
        String fraction = time.group(4);
        int nanos = null == fraction ? 0 : Integer.parseInt(fraction) * (int) Math.pow(10, 9 - fraction.length());
        return LocalTime.of(Integer.parseInt(time.group(1)), Integer.parseInt(time.group(2)), second, nanos);
    }
    
    private Object toRelativeDate(final String literal, final String value, final FirebirdBinaryColumnType type) {
        int days = 0;
        if ("TOMORROW".equalsIgnoreCase(literal)) {
            days = 1;
        } else if ("YESTERDAY".equalsIgnoreCase(literal)) {
            days = -1;
        } else {
            ShardingSpherePreconditions.checkState("TODAY".equalsIgnoreCase(literal), () -> createConversionError(value));
        }
        if (FirebirdBinaryColumnType.TIMESTAMP_TZ == type) {
            return LocalDate.now(ZoneOffset.UTC).plusDays(days).atStartOfDay(ZoneOffset.UTC).withZoneSameInstant(ZoneId.systemDefault());
        }
        LocalDate result = LocalDate.now().plusDays(days);
        return FirebirdBinaryColumnType.DATE == type ? result : result.atStartOfDay();
    }
    
    private LocalDate toDate(final Matcher date, final String value, final FirebirdBinaryColumnType type) {
        String first = date.group(1);
        String separator = date.group(2).trim();
        String second = date.group(3);
        String third = date.group(5);
        ShardingSpherePreconditions.checkState(null == date.group(4) || separator.equals(date.group(4).trim()), () -> createConversionError(value));
        if (first.length() >= 3 && Character.isDigit(first.charAt(0))) {
            ShardingSpherePreconditions.checkState(null != third && third.length() <= 2, () -> createConversionError(value));
            return createDate(toYear(first), toMonth(second, value), Integer.parseInt(third), value, type);
        }
        int year = null == third ? LocalDate.now().getYear() : toYear(third);
        boolean dayFirst = Character.isLetter(second.charAt(0)) || ".".equals(separator) && Character.isDigit(first.charAt(0));
        return createDate(year, toMonth(dayFirst ? second : first, value), Integer.parseInt(dayFirst ? first : second), value, type);
    }
    
    private LocalDate createDate(final int year, final int month, final int day, final String value, final FirebirdBinaryColumnType type) {
        LocalDate result = LocalDate.of(year, 1, 1).plusMonths(month - 1L).plusDays(day - 1L);
        ShardingSpherePreconditions.checkState(result.getYear() > 0 && result.getYear() <= 9999, () -> new DateTimeRangeExceededException(FirebirdBinaryColumnType.DATE != type));
        ShardingSpherePreconditions.checkState(result.getMonthValue() == month && result.getDayOfMonth() == day, () -> createConversionError(value));
        return result;
    }
    
    private int toYear(final String year) {
        int result = Integer.parseInt(year);
        if (year.length() <= 2) {
            int start = LocalDate.now().getYear() - 50;
            return start + Math.floorMod(result - start, 100);
        }
        return result;
    }
    
    private int toMonth(final String month, final String value) {
        if (Character.isDigit(month.charAt(0))) {
            return Integer.parseInt(month);
        }
        for (Month each : MONTHS) {
            if (each.name().regionMatches(true, 0, month, 0, month.length())) {
                return each.getValue();
            }
        }
        throw createConversionError(value);
    }
    
    private byte[] readText(final byte[] content, final FirebirdBatchColumnDescriptor field, final int charsetId) {
        byte[] result = filter(content, field, charsetId);
        ShardingSpherePreconditions.checkState(result.length <= MAX_STRING_LENGTH, BlobTruncationException::new);
        return result;
    }
    
    private byte[] filter(final byte[] content, final FirebirdBatchColumnDescriptor field, final int charsetId) {
        int subType = field.getSubType();
        if (ISCConstants.BLOB_SUB_TYPE_TEXT == subType) {
            Optional<FirebirdBlobTransliterator> transliterator = FirebirdBlobParameterBufferUtils.createTextTransliterator(field.getScale(), charsetId, connectionCharsetId);
            return transliterator.isPresent() ? transliterator.get().read(content) : content;
        }
        if (ISCConstants.CS_BINARY == charsetId) {
            return content;
        }
        if (ISCConstants.BLOB_SUB_TYPE_BINARY == subType) {
            return filterText(content);
        }
        throw FirebirdBlobParameterBufferUtils.hasInternalTextFilter(subType) ? new UnsupportedBlobFilterException() : new BlobFilterNotFoundException(subType, ISCConstants.BLOB_SUB_TYPE_TEXT);
    }
    
    private byte[] filterText(final byte[] content) {
        ByteArrayOutputStream result = new ByteArrayOutputStream(content.length);
        for (byte each : content) {
            if ('\n' != each) {
                result.write(isPrintable(each) ? each : '.');
            }
        }
        return result.toByteArray();
    }
    
    private boolean isPrintable(final byte value) {
        return value >= '\b' && value <= '\r' || value >= ' ' && value < Byte.MAX_VALUE;
    }
    
    private String decode(final byte[] text, final Charset charset, final boolean wellFormed) {
        CharsetDecoder decoder = wellFormed
                ? wellFormedDecoders.computeIfAbsent(charset, each -> createDecoder(each, CodingErrorAction.REPORT))
                : replacingDecoders.computeIfAbsent(charset, each -> createDecoder(each, CodingErrorAction.REPLACE));
        try {
            return decoder.reset().decode(ByteBuffer.wrap(text)).toString();
        } catch (final CharacterCodingException ex) {
            throw new MalformedStringException();
        }
    }
    
    private CharsetDecoder createDecoder(final Charset charset, final CodingErrorAction malformedInputAction) {
        return charset.newDecoder().onMalformedInput(malformedInputAction).onUnmappableCharacter(CodingErrorAction.REPLACE).replaceWith(UNMAPPABLE_REPLACEMENT);
    }
}
