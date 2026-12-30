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

package org.apache.shardingsphere.proxy.arguments;

import lombok.SneakyThrows;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.internal.configuration.plugins.Plugins;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Optional;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BootstrapArgumentsTest {
    
    @Test
    void assertBootstrapArgumentsWithoutArguments() {
        BootstrapArguments bootstrapArgs = new BootstrapArguments(new String[]{});
        assertFalse(bootstrapArgs.getPort().isPresent());
        assertThat(bootstrapArgs.getConfigurationPath(), is(getDefaultConfigPath()));
        assertThat(bootstrapArgs.getAddresses(), is(Collections.singletonList("0.0.0.0")));
        assertFalse(bootstrapArgs.getSocketPath().isPresent());
    }
    
    @SneakyThrows(ReflectiveOperationException.class)
    private static String getDefaultConfigPath() {
        return (String) Plugins.getMemberAccessor().get(BootstrapArguments.class.getDeclaredField("DEFAULT_CONFIG_PATH"), null);
    }
    
    @Test
    void assertBootstrapArgumentsWithNegativePort() {
        BootstrapArguments bootstrapArgs = new BootstrapArguments(new String[]{"-1"});
        assertFalse(bootstrapArgs.getPort().isPresent());
        assertThat(bootstrapArgs.getConfigurationPath(), is(getDefaultConfigPath()));
        assertThat(bootstrapArgs.getAddresses(), is(Collections.singletonList("0.0.0.0")));
        assertFalse(bootstrapArgs.getSocketPath().isPresent());
    }
    
    @Test
    void assertBootstrapArgumentsWithNonNumericPort() {
        BootstrapArguments bootstrapArgs = new BootstrapArguments(new String[]{"WrongArgument"});
        IllegalArgumentException actual = assertThrows(IllegalArgumentException.class, bootstrapArgs::getPort);
        assertThat(actual.getMessage(), is("Invalid port `WrongArgument`."));
        assertThat(bootstrapArgs.getConfigurationPath(), is(getDefaultConfigPath()));
        assertThat(bootstrapArgs.getAddresses(), is(Collections.singletonList("0.0.0.0")));
        assertFalse(bootstrapArgs.getSocketPath().isPresent());
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("provideBootstrapArguments")
    void assertBootstrapArgumentsWithoutSocketPath(final String scenario, final String[] args, final int expectedPort, final String expectedConfigPath, final Collection<String> expectedAddresses) {
        BootstrapArguments bootstrapArgs = new BootstrapArguments(args);
        assertThat(scenario, bootstrapArgs.getPort(), is(Optional.of(expectedPort)));
        assertThat(scenario, bootstrapArgs.getConfigurationPath(), is(expectedConfigPath));
        assertThat(scenario, bootstrapArgs.getAddresses(), is(expectedAddresses));
        assertFalse(bootstrapArgs.getSocketPath().isPresent());
    }
    
    private static Stream<Arguments> provideBootstrapArguments() {
        return Stream.of(
                Arguments.of("valid port uses default configuration path", new String[]{"3306"}, 3306, getDefaultConfigPath(), Collections.singletonList("0.0.0.0")),
                Arguments.of("pad leading slash", new String[]{"0", "test/"}, 0, "/test/", Collections.singletonList("0.0.0.0")),
                Arguments.of("pad trailing slash", new String[]{"0", "/test"}, 0, "/test/", Collections.singletonList("0.0.0.0")),
                Arguments.of("default addresses when arguments less than three", new String[]{"0", "conf"}, 0, "/conf/", Collections.singletonList("0.0.0.0")),
                Arguments.of("only inet addresses", new String[]{"0", "conf", "127.0.0.1,1.1.1.1"}, 0, "/conf/", Arrays.asList("127.0.0.1", "1.1.1.1")));
    }
    
    @Test
    void assertBootstrapArgumentsWithSocketPath() {
        BootstrapArguments bootstrapArgs = new BootstrapArguments(new String[]{"0", "conf", "127.0.0.1,/tmp/shardingsphere.sock"});
        assertThat(bootstrapArgs.getPort(), is(Optional.of(0)));
        assertThat(bootstrapArgs.getConfigurationPath(), is("/conf/"));
        assertThat(bootstrapArgs.getAddresses(), is(Collections.singletonList("127.0.0.1")));
        assertThat(bootstrapArgs.getSocketPath(), is(Optional.of("/tmp/shardingsphere.sock")));
    }
    
    @Test
    void assertBootstrapArgumentsWithInvalidSocketPath() {
        BootstrapArguments bootstrapArgs = new BootstrapArguments(new String[]{"0", "conf", "127.0.0.1,\0"});
        assertThat(bootstrapArgs.getPort(), is(Optional.of(0)));
        assertThat(bootstrapArgs.getConfigurationPath(), is("/conf/"));
        assertThat(bootstrapArgs.getAddresses(), is(Collections.singletonList("127.0.0.1")));
        IllegalArgumentException actual = assertThrows(IllegalArgumentException.class, bootstrapArgs::getSocketPath);
        assertThat(actual.getMessage(), is("Invalid path `\0`."));
    }
}
