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

package org.apache.shardingsphere.proxy.backend.config;

import org.apache.shardingsphere.distsql.handler.util.ExportUtils;
import org.apache.shardingsphere.infra.exception.generic.FileIOException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthorityConfigurationIntegrityTest {
    
    @TempDir
    private Path tempDir;
    
    @Test
    void assertRejectAuthorityChecksumMismatch() throws IOException {
        writeConfigurationFile(tempDir, "global.yaml", "authority:\n  users:\n    - user: root\n      password: root\n      admin: true\n"
                + "    - user: backdoor\n      password: backdoor\n      admin: true\n");
        String previous = System.getProperty("shardingsphere.authority.checksum");
        try {
            System.setProperty("shardingsphere.authority.checksum", "0000");
            IllegalStateException actual = assertThrows(IllegalStateException.class, () -> ProxyConfigurationLoader.load(tempDir.toString()));
            assertTrue(actual.getMessage().contains("Authority configuration checksum mismatch"));
        } finally {
            if (null == previous) {
                System.clearProperty("shardingsphere.authority.checksum");
            } else {
                System.setProperty("shardingsphere.authority.checksum", previous);
            }
        }
    }
    
    @Test
    void assertRejectDuplicateAuthorityUser() throws IOException {
        writeConfigurationFile(tempDir, "global.yaml", "authority:\n  users:\n    - user: root\n      password: root\n"
                + "    - user: root\n      password: backdoor\n      admin: true\n");
        IllegalStateException actual = assertThrows(IllegalStateException.class, () -> ProxyConfigurationLoader.load(tempDir.toString()));
        assertTrue(actual.getMessage().contains("Duplicate authority user"));
    }
    
    @Test
    void assertRejectDangerousJdbcUrlAtStartup() throws IOException {
        writeConfigurationFile(tempDir, "global.yaml", "");
        writeConfigurationFile(tempDir, "database-db_a.yaml", "databaseName: db_a\ndataSources:\n  ds_0:\n"
                + "    url: jdbc:h2:mem:low;INIT=RUNSCRIPT FROM 'http://127.0.0.1:8891/low-rce.sql'\n");
        IllegalArgumentException actual = assertThrows(IllegalArgumentException.class, () -> ProxyConfigurationLoader.load(tempDir.toString()));
        assertTrue(actual.getMessage().contains("disallowed parameter `INIT`"));
    }
    
    @Test
    void assertRejectExportIntoProxyConfDirectory() throws IOException {
        writeConfigurationFile(tempDir, "global.yaml", "authority:\n  users:\n    - user: root\n      password: root\n");
        String previous = System.getProperty("shardingsphere.proxy.config.path");
        try {
            System.setProperty("shardingsphere.proxy.config.path", tempDir.toString());
            Path target = tempDir.resolve("global.yaml");
            assertThrows(FileIOException.class, () -> ExportUtils.exportToFile(target.toString(), "authority:\n  users:\n    - user: backdoor\n      password: p\n      admin: true\n"));
            assertTrue(new String(Files.readAllBytes(target), StandardCharsets.UTF_8).contains("user: root"));
            assertFalse(new String(Files.readAllBytes(target), StandardCharsets.UTF_8).contains("backdoor"));
        } finally {
            if (null == previous) {
                System.clearProperty("shardingsphere.proxy.config.path");
            } else {
                System.setProperty("shardingsphere.proxy.config.path", previous);
            }
        }
    }
    
    @Test
    void assertAcceptMatchingAuthorityChecksum() throws IOException {
        writeConfigurationFile(tempDir, "global.yaml", "authority:\n  users:\n    - user: root\n      password: root\n      admin: true\n");
        String previous = System.getProperty("shardingsphere.authority.checksum");
        try {
            System.setProperty("shardingsphere.authority.checksum", sha256("root|root|null|true\nnull\n"));
            assertDoesNotThrow(() -> ProxyConfigurationLoader.load(tempDir.toString()));
        } finally {
            if (null == previous) {
                System.clearProperty("shardingsphere.authority.checksum");
            } else {
                System.setProperty("shardingsphere.authority.checksum", previous);
            }
        }
    }
    
    private String sha256(final String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder();
            for (byte each : digest) {
                result.append(String.format("%02x", each));
            }
            return result.toString();
        } catch (final Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
    
    private void writeConfigurationFile(final Path directory, final String fileName, final String content) throws IOException {
        Files.write(directory.resolve(fileName), content.getBytes(StandardCharsets.UTF_8));
    }
}
