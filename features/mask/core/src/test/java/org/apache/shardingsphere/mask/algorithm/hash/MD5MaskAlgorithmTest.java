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

package org.apache.shardingsphere.mask.algorithm.hash;

import org.apache.shardingsphere.infra.util.props.PropertiesBuilder;
import org.apache.shardingsphere.infra.util.props.PropertiesBuilder.Property;
import org.apache.shardingsphere.mask.algorithm.parameterized.MaskAlgorithmAssertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Properties;
import java.util.stream.Stream;

class MD5MaskAlgorithmTest {
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("assertMaskArguments")
    void assertMask(@SuppressWarnings("unused") final String name, final Properties props, final Object plainValue, final Object maskedValue) {
        MaskAlgorithmAssertions.assertMask("MD5", props, plainValue, maskedValue);
    }
    
    private static Stream<Arguments> assertMaskArguments() {
        return Stream.of(
                Arguments.of("null_value", new Properties(), null, null),
                Arguments.of("without_salt", new Properties(), "abc123456", "0659c7992e268962384eb17fafe88364"),
                Arguments.of("with_salt", PropertiesBuilder.build(new Property("salt", "202cb962ac5907")), "abc123456", "02d44390e9354b72dd2aa78d55016f7f"));
    }
}
