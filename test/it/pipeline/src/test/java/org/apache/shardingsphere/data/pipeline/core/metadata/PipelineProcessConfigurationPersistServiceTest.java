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

package org.apache.shardingsphere.data.pipeline.core.metadata;

import org.apache.shardingsphere.data.pipeline.core.job.progress.config.yaml.config.YamlPipelineProcessConfiguration;
import org.apache.shardingsphere.data.pipeline.core.job.progress.config.yaml.config.YamlPipelineReadConfiguration;
import org.apache.shardingsphere.data.pipeline.core.job.progress.config.yaml.config.YamlPipelineWriteConfiguration;
import org.apache.shardingsphere.data.pipeline.core.job.progress.config.yaml.swapper.YamlPipelineProcessConfigurationSwapper;
import org.apache.shardingsphere.infra.algorithm.core.yaml.YamlAlgorithmConfiguration;
import org.apache.shardingsphere.infra.util.yaml.YamlConfiguration;
import org.apache.shardingsphere.infra.util.yaml.YamlEngine;
import org.apache.shardingsphere.test.it.data.pipeline.core.util.PipelineContextUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Arrays;
import java.util.Collection;
import java.util.Optional;
import java.util.Properties;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

class PipelineProcessConfigurationPersistServiceTest {
    
    @BeforeAll
    static void beforeClass() {
        PipelineContextUtils.initPipelineContextManager();
    }
    
    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("persistAndLoadArguments")
    void assertPersistAndLoad(final String jobType, final String types) {
        YamlPipelineProcessConfiguration expected = createYamlPipelineProcessConfiguration(types);
        PipelineProcessConfigurationPersistService persistService = new PipelineProcessConfigurationPersistService();
        YamlPipelineProcessConfigurationSwapper swapper = new YamlPipelineProcessConfigurationSwapper();
        persistService.persist(PipelineContextUtils.getContextKey(), jobType, swapper.swapToObject(expected));
        YamlPipelineProcessConfiguration actual = swapper.swapToYamlConfiguration(persistService.load(PipelineContextUtils.getContextKey(), jobType));
        assertYamlConfiguration(actual.getRead(), null == expected.getRead() ? new YamlPipelineReadConfiguration() : expected.getRead());
        assertYamlConfiguration(actual.getWrite(), null == expected.getWrite() ? new YamlPipelineWriteConfiguration() : expected.getWrite());
        assertThat(Optional.ofNullable(actual.getStreamChannel()).map(YamlEngine::marshal), is(Optional.ofNullable(expected.getStreamChannel()).map(YamlEngine::marshal)));
    }
    
    private static Stream<Arguments> persistAndLoadArguments() {
        Collection<String> types = Arrays.asList("READ", "WRITE", "STREAM_CHANNEL", "READ-WRITE", "READ-STREAM_CHANNEL", "WRITE-STREAM_CHANNEL", "READ-WRITE-STREAM_CHANNEL");
        return Stream.of("MIGRATION", "STREAMING").flatMap(jobType -> types.stream().map(type -> Arguments.of(jobType, type)));
    }
    
    private YamlPipelineProcessConfiguration createYamlPipelineProcessConfiguration(final String types) {
        YamlPipelineProcessConfiguration result = new YamlPipelineProcessConfiguration();
        // Ref AlterTransmissionRuleExecutor
        result.setRead(null);
        result.setWrite(null);
        result.setStreamChannel(null);
        for (String each : types.split("-")) {
            switch (each.trim()) {
                case "READ":
                    result.setRead(createYamlPipelineReadConfiguration());
                    break;
                case "WRITE":
                    result.setWrite(createYamlPipelineWriteConfiguration());
                    break;
                case "STREAM_CHANNEL":
                    result.setStreamChannel(createYamlStreamChannelConfiguration());
                    break;
                default:
                    throw new IllegalArgumentException("Unknown type: " + each);
            }
        }
        return result;
    }
    
    private YamlPipelineReadConfiguration createYamlPipelineReadConfiguration() {
        YamlPipelineReadConfiguration result = new YamlPipelineReadConfiguration();
        result.setWorkerThread(10);
        result.setBatchSize(1000);
        result.setShardingSize(10000000);
        YamlAlgorithmConfiguration rateLimiter = new YamlAlgorithmConfiguration();
        result.setRateLimiter(rateLimiter);
        rateLimiter.setType("QPS");
        Properties props = new Properties();
        rateLimiter.setProps(props);
        props.setProperty("qps", "500");
        return result;
    }
    
    private YamlPipelineWriteConfiguration createYamlPipelineWriteConfiguration() {
        YamlPipelineWriteConfiguration result = new YamlPipelineWriteConfiguration();
        result.setWorkerThread(10);
        result.setBatchSize(1000);
        YamlAlgorithmConfiguration rateLimiter = new YamlAlgorithmConfiguration();
        result.setRateLimiter(rateLimiter);
        rateLimiter.setType("TPS");
        Properties props = new Properties();
        rateLimiter.setProps(props);
        props.setProperty("tps", "2000");
        return result;
    }
    
    private YamlAlgorithmConfiguration createYamlStreamChannelConfiguration() {
        YamlAlgorithmConfiguration result = new YamlAlgorithmConfiguration();
        result.setType("MEMORY");
        Properties props = new Properties();
        result.setProps(props);
        props.setProperty("block-queue-size", "1000");
        return result;
    }
    
    private void assertYamlConfiguration(final YamlConfiguration actual, final YamlConfiguration expected) {
        assertThat(YamlEngine.marshal(actual), is(YamlEngine.marshal(expected)));
    }
}
