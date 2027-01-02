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

package org.apache.shardingsphere.distsql.handler.util;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.shardingsphere.infra.exception.generic.FileIOException;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Locale;

/**
 * Export utility class.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ExportUtils {
    
    private static final String PROXY_CONFIG_PATH_PROPERTY = "shardingsphere.proxy.config.path";
    
    private static final String EXPORT_ALLOWED_PATHS_PROPERTY = "shardingsphere.export.allowed.paths";
    
    /**
     * Export configuration data to specified file.
     *
     * @param filePath file path
     * @param exportedData exported configuration data
     * @throws FileIOException file IO exception
     */
    @SuppressWarnings("ResultOfMethodCallIgnored")
    public static void exportToFile(final String filePath, final String exportedData) {
        File file = new File(filePath);
        Path target = validateFilePath(file);
        if (!file.exists() && null != target.getParent()) {
            target.getParent().toFile().mkdirs();
        }
        try (OutputStream output = Files.newOutputStream(target)) {
            output.write(exportedData.getBytes());
            output.flush();
        } catch (final IOException ignore) {
            throw new FileIOException(file);
        }
    }
    
    private static Path validateFilePath(final File file) {
        try {
            Path path = Paths.get(file.toURI());
            if (Files.isSymbolicLink(path)) {
                throw new FileIOException(file);
            }
            Path normalized = path.toAbsolutePath().normalize();
            Path existing = normalized;
            while (null != existing && !Files.exists(existing, LinkOption.NOFOLLOW_LINKS)) {
                existing = existing.getParent();
            }
            Path resolved = null == existing ? normalized : existing.toRealPath().resolve(existing.relativize(normalized)).normalize();
            Path configPath = getProxyConfigPath();
            if (null != configPath && (resolved.startsWith(configPath) || normalized.startsWith(configPath))) {
                throw new FileIOException(file);
            }
            String allowedPaths = System.getProperty(EXPORT_ALLOWED_PATHS_PROPERTY, "");
            if (!allowedPaths.trim().isEmpty()) {
                Path actual = resolved;
                boolean allowed = Arrays.stream(allowedPaths.split(",")).map(String::trim).filter(each -> !each.isEmpty())
                        .map(each -> Paths.get(each).toAbsolutePath().normalize()).anyMatch(actual::startsWith);
                if (!allowed) {
                    throw new FileIOException(file);
                }
            }
            return normalized;
        } catch (final IOException ex) {
            throw new FileIOException(file);
        }
    }
    
    private static Path getProxyConfigPath() {
        String configuredPath = System.getProperty(PROXY_CONFIG_PATH_PROPERTY, System.getenv().getOrDefault("PROXY_DEFAULT_CONFIG_PATH", "/conf/"));
        Path result = Paths.get(configuredPath).toAbsolutePath().normalize();
        try {
            return result.toRealPath();
        } catch (final IOException ignored) {
            return result;
        }
    }
}
