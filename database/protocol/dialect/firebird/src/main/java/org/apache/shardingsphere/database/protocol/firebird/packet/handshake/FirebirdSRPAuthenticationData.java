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

package org.apache.shardingsphere.database.protocol.firebird.packet.handshake;

import com.google.common.base.Strings;
import lombok.Getter;
import lombok.SneakyThrows;
import org.apache.shardingsphere.database.exception.core.exception.protocol.DatabaseProtocolException;
import org.apache.shardingsphere.database.exception.firebird.exception.connection.LoginErrorException;
import org.firebirdsql.util.ByteArrayHelper;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Locale;

/**
 * SRP authentication plugin data for Firebird.
 * Basically a copy of SrpClient implementation from Jaybird JDBC driver but for server side.
 *
 * @see <a href="http://srp.stanford.edu/design.html">SRP Protocol Design</a>
 * @see <a href="https://github.com/FirebirdSQL/jaybird/blob/master/src/main/org/firebirdsql/gds/ng/wire/auth/srp/SrpClient.java">Jaybird implementation</a>
 */
@Getter
public final class FirebirdSRPAuthenticationData {
    
    private static final int SRP_KEY_SIZE = 128;
    
    private static final int SRP_SALT_SIZE = 32;
    
    private static final BigInteger N = new BigInteger("E67D2E994B2F900C3F41F08F5BB2627ED0D49EE1FE767A52EFCD565CD6E768812C3E1E9CE8F0A8BEA6CB13CD29DDEBF7A96D4A93B55D488DF"
            + "099A15C89DCB0640738EB2CBDD9A8F7BAB561AB1B0DC1C6CDABF303264A08D1BCA932D1F1EE428B619D970F342ABA9A65793B8B2F041AE5364350C16F735F56ECBCA87BD57B29E7", 16);
    
    private static final BigInteger G = new BigInteger("2");
    
    private static final BigInteger K = new BigInteger("1277432915985975349439481660349303019122249719989");
    
    private static final SecureRandom RANDOM = new SecureRandom();
    
    private static final byte SEPARATOR_BYTE = (byte) ':';
    
    private final MessageDigest sha1Md;
    
    private final String clientProofHashAlgorithm;
    
    private final BigInteger clientPublicKey;
    
    private final BigInteger publicKey;
    
    private final BigInteger privateKey;
    
    private final byte[] salt;
    
    private final BigInteger verifier;
    
    private byte[] sessionKey;
    
    @SneakyThrows(NoSuchAlgorithmException.class)
    public FirebirdSRPAuthenticationData(final String hashAlgorithm, final String username, final String password, final String userPublicKey) {
        sha1Md = MessageDigest.getInstance("SHA-1");
        clientProofHashAlgorithm = hashAlgorithm;
        clientPublicKey = parseClientPublicKey(userPublicKey);
        privateKey = generateSecret();
        salt = generateSalt();
        verifier = G.modPow(getUserHash(normalizeLogin(username), password, salt), N);
        publicKey = computePublicKey();
    }
    
    private static BigInteger fromBigByteArray(final byte[] bytes) {
        return new BigInteger(1, bytes);
    }
    
    private static byte[] toBigByteArray(final BigInteger n) {
        return stripLeadingZeroes(n.toByteArray());
    }
    
    private static byte[] stripLeadingZeroes(final byte[] bytes) {
        if (0 != bytes[0]) {
            return bytes;
        }
        int i = 1;
        while (i < bytes.length && 0 == bytes[i]) {
            i++;
        }
        return Arrays.copyOfRange(bytes, i, bytes.length);
    }
    
    private static BigInteger parseClientPublicKey(final String userPublicKey) {
        if (Strings.isNullOrEmpty(userPublicKey) || userPublicKey.length() > SRP_KEY_SIZE * 2 || !userPublicKey.matches("[0-9a-fA-F]+")) {
            throw new LoginErrorException();
        }
        final BigInteger result;
        try {
            result = new BigInteger(padHexBinary(userPublicKey), 16);
        } catch (final NumberFormatException ex) {
            throw new LoginErrorException();
        }
        if (result.signum() <= 0 || result.compareTo(N) >= 0 || 0 == result.mod(N).signum()) {
            throw new LoginErrorException();
        }
        return result;
    }
    
    private static String padHexBinary(final String hexString) {
        return (0 != hexString.length() % 2) ? '0' + hexString : hexString;
    }
    
    private byte[] sha1(final byte[] bytes) {
        try {
            return sha1Md.digest(bytes);
        } finally {
            sha1Md.reset();
        }
    }
    
    private byte[] sha1(final byte[] bytes1, final byte[] bytes2) {
        try {
            sha1Md.update(bytes1);
            return sha1Md.digest(bytes2);
        } finally {
            sha1Md.reset();
        }
    }
    
    private static byte[] pad(final BigInteger n) {
        byte[] byteArray = toBigByteArray(n);
        return byteArray.length > SRP_KEY_SIZE ? Arrays.copyOfRange(byteArray, byteArray.length - SRP_KEY_SIZE, byteArray.length) : byteArray;
    }
    
    private static BigInteger generateSecret() {
        return new BigInteger(SRP_KEY_SIZE, RANDOM);
    }
    
    private static byte[] generateSalt() {
        byte[] result = new byte[SRP_SALT_SIZE];
        RANDOM.nextBytes(result);
        return result;
    }
    
    private BigInteger computePublicKey() {
        BigInteger gb = G.modPow(privateKey, N);
        BigInteger kv = K.multiply(verifier).mod(N);
        return kv.add(gb).mod(N);
    }
    
    private BigInteger getUserHash(final String user, final String password, final byte[] salt) {
        byte[] hash1;
        try {
            sha1Md.update(user.getBytes(StandardCharsets.UTF_8));
            sha1Md.update(SEPARATOR_BYTE);
            hash1 = sha1Md.digest(password.getBytes(StandardCharsets.UTF_8));
        } finally {
            sha1Md.reset();
        }
        return fromBigByteArray(sha1(salt, hash1));
    }
    
    /**
     * Generate server proof for SRP (Secure Remote Password) authentication.
     *
     * @param user username used in the authentication process
     * @return byte array containing the server proof
     */
    public byte[] serverProof(final String user) {
        byte[] serverSessionKey = computeServerSessionKey();
        BigInteger n1 = fromBigByteArray(sha1(toBigByteArray(N)));
        BigInteger n2 = fromBigByteArray(sha1(toBigByteArray(G)));
        byte[] clientProof = clientProofHash(toBigByteArray(n1.modPow(n2, N)), stripLeadingZeroes(sha1(normalizeLogin(user).getBytes(StandardCharsets.UTF_8))), salt, toBigByteArray(clientPublicKey),
                toBigByteArray(publicKey), serverSessionKey);
        sessionKey = serverSessionKey;
        return clientProof;
    }
    
    private byte[] computeServerSessionKey() {
        BigInteger u = getScramble(clientPublicKey, publicKey);
        BigInteger vu = verifier.modPow(u, N);
        BigInteger avu = clientPublicKey.multiply(vu).mod(N);
        BigInteger sessionSecret = avu.modPow(privateKey, N);
        return sha1(toBigByteArray(sessionSecret));
    }
    
    private BigInteger getScramble(final BigInteger x, final BigInteger y) {
        return fromBigByteArray(sha1(pad(x), pad(y)));
    }
    
    /**
     * Get the public key in hexadecimal.
     *
     * @return public key in hexadecimal
     */
    public String getPublicKeyHex() {
        return ByteArrayHelper.toHexString(pad(publicKey));
    }
    
    private byte[] clientProofHash(final byte[]... arrays) {
        try {
            MessageDigest md = MessageDigest.getInstance(clientProofHashAlgorithm);
            for (byte[] each : arrays) {
                md.update(each);
            }
            return md.digest();
        } catch (final NoSuchAlgorithmException ignored) {
            throw new DatabaseProtocolException("Unrecognised hash algorithm `%s`.", clientProofHashAlgorithm);
        }
    }
    
    /**
     * Normalizes a login by uppercasing unquoted usernames, or stripping and unescaping (double) quoted user names.
     *
     * @param login login to process
     * @return normalized login
     */
    static String normalizeLogin(final String login) {
        if (Strings.isNullOrEmpty(login)) {
            return login;
        }
        if (login.length() > 2 && '"' == login.charAt(0) && '"' == login.charAt(login.length() - 1)) {
            return normalizeQuotedLogin(login);
        }
        return login.toUpperCase(Locale.ROOT);
    }
    
    private static String normalizeQuotedLogin(final String login) {
        StringBuilder sb = new StringBuilder(login.length() - 2);
        sb.append(login, 1, login.length() - 1);
        for (int idx = 0; idx < sb.length(); idx++) {
            if ('"' == sb.charAt(idx)) {
                sb.deleteCharAt(idx);
                if (idx >= sb.length() || '"' != sb.charAt(idx)) {
                    return sb.substring(0, idx);
                }
            }
        }
        return sb.toString();
    }
}
