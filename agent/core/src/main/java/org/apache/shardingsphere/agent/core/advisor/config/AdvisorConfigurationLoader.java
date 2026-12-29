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

package org.apache.shardingsphere.agent.core.advisor.config;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.shardingsphere.agent.core.advisor.config.yaml.loader.YamlAdvisorsConfigurationLoader;
import org.apache.shardingsphere.agent.core.advisor.config.yaml.swapper.YamlAdvisorsConfigurationSwapper;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Advisor configuration loader.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class AdvisorConfigurationLoader {
    
    private static final Logger LOGGER = Logger.getLogger(AdvisorConfigurationLoader.class.getName());
    
    /**
     * Load advisor configurations.
     *
     * @param pluginJars plugin jars
     * @param pluginTypes plugin types
     * @return loaded configurations
     */
    public static Map<String, AdvisorConfiguration> load(final Collection<JarFile> pluginJars, final Collection<String> pluginTypes) {
        Map<String, AdvisorConfiguration> result = new HashMap<>();
        for (String each : pluginTypes) {
            mergeConfigurations(result, loadAdvisorConfigurations(pluginJars, each));
        }
        mergeConfigurations(result, loadAdvisorConfigurations(pluginJars, "common"));
        return result;
    }
    
    private static void mergeConfigurations(final Map<String, AdvisorConfiguration> advisorConfigMap, final Collection<AdvisorConfiguration> toBeMergedAdvisorConfigs) {
        for (AdvisorConfiguration each : toBeMergedAdvisorConfigs) {
            advisorConfigMap.computeIfAbsent(each.getTargetClassName(), key -> new AdvisorConfiguration(each.getTargetClassName())).getAdvisors().addAll(each.getAdvisors());
        }
    }
    
    private static Collection<AdvisorConfiguration> loadAdvisorConfigurations(final Collection<JarFile> pluginJars, final String pluginType) {
        try (InputStream advisorsResourceStream = getResourceStream(pluginJars, pluginType)) {
            if (null == advisorsResourceStream) {
                LOGGER.log(Level.WARNING, "The configuration file for advice of plugin `{0}` is not found", new String[]{pluginType});
                return Collections.emptyList();
            }
            return YamlAdvisorsConfigurationSwapper.swap(YamlAdvisorsConfigurationLoader.load(advisorsResourceStream), pluginType);
        } catch (final IOException ignored) {
            return Collections.emptyList();
        }
    }
    
    @Nullable
    private static InputStream getResourceStream(final Collection<JarFile> pluginJars, final String pluginType) {
        String entryName = String.join("/", "META-INF", "conf", getFileName(pluginType));
        for (JarFile each : pluginJars) {
            JarEntry entry = each.getJarEntry(entryName);
            if (null != entry) {
                try {
                    return each.getInputStream(entry);
                } catch (final IOException ignored) {
                }
            }
        }
        return null;
    }
    
    private static String getFileName(final String pluginType) {
        return String.join("-", pluginType.toLowerCase(), "advisors.yaml");
    }
}
