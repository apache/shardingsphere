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

package org.apache.shardingsphere.agent.core.advisor.config.yaml.fixture;

import lombok.NoArgsConstructor;

/**
 * YAML target object fixture.
 */
@SuppressWarnings("unused")
@NoArgsConstructor
public final class YamlTargetObjectFixture {
    
    public YamlTargetObjectFixture(final String value) {
    }
    
    /**
     * Call instance method.
     */
    public void call() {
    }
    
    /**
     * Call instance method.
     *
     * @param value value
     * @return value
     */
    public static String call(final String value) {
        return value;
    }
    
    /**
     * Call instance method.
     *
     * @param value1 value1
     * @param value2 value2
     */
    public void call(final String value1, final String value2) {
    }
    
    /**
     * Call static method.
     */
    public static void staticCall() {
    }
    
    /**
     * Call static method.
     *
     * @param value value
     */
    public static void staticCall(final String value) {
    }
    
    /**
     * Call static method.
     *
     * @param value1 value1
     * @param value2 value2
     */
    public static void staticCall(final String value1, final String value2) {
    }
}
