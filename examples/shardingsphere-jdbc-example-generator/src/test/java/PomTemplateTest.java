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

import freemarker.template.Configuration;
import freemarker.template.Template;
import freemarker.template.TemplateException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringWriter;
import java.util.HashMap;
import java.util.Map;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;

/**
 * Test case for pom template generation.
 */
public class PomTemplateTest {
    
    private Configuration templateConfig;
    
    /**
     * Set up the template loader.
     */
    @BeforeEach
    public void setUp() {
        templateConfig = new Configuration(Configuration.VERSION_2_3_31);
        templateConfig.setClassLoaderForTemplateLoading(getClass().getClassLoader(), "/template");
    }
    
    /**
     * Assert that standalone mode uses the JDBC repository by default.
     *
     * @throws IOException if the template cannot be read or written
     * @throws TemplateException if template processing fails
     */
    @Test
    public void assertStandaloneRepositoryDefaultsToJdbcDependency() throws IOException, TemplateException {
        String content = renderPomTemplate(createBaseDataModel());
        assertThat(content, containsString("shardingsphere-standalone-mode-repository-jdbc"));
    }
    
    /**
     * Assert that the JDBC repository adds its dependency.
     *
     * @throws IOException if the template cannot be read or written
     * @throws TemplateException if template processing fails
     */
    @Test
    public void assertStandaloneJdbcRepository() throws IOException, TemplateException {
        Map<String, Object> dataModel = createBaseDataModel();
        dataModel.put("repository", "JDBC");
        String content = renderPomTemplate(dataModel);
        assertThat(content, containsString("shardingsphere-standalone-mode-repository-jdbc"));
    }
    
    /**
     * Assert that the file repository excludes the JDBC dependency.
     *
     * @throws IOException if the template cannot be read or written
     * @throws TemplateException if template processing fails
     */
    @Test
    public void assertNoStandaloneJdbcRepository() throws IOException, TemplateException {
        Map<String, Object> dataModel = createBaseDataModel();
        dataModel.put("repository", "File");
        String content = renderPomTemplate(dataModel);
        assertThat(content, not(containsString("shardingsphere-standalone-mode-repository-jdbc")));
    }
    
    /**
     * Assert that the generated POM includes the sharding dependencies.
     *
     * @throws IOException if the template cannot be read or written
     * @throws TemplateException if template processing fails
     */
    @Test
    public void assertShardingDependencies() throws IOException, TemplateException {
        String content = renderPomTemplate(createBaseDataModel());
        assertThat(content, containsString("shardingsphere-sharding-core"));
        assertThat(content, containsString("shardingsphere-broadcast-core"));
    }

    /**
     * Assert that cluster mode includes the ZooKeeper repository dependency.
     *
     * @throws IOException if the template cannot be read or written
     * @throws TemplateException if template processing fails
     */
    @Test
    public void assertClusterZookeeperRepositoryDependency() throws IOException, TemplateException {
        Map<String, Object> dataModel = createBaseDataModel();
        dataModel.put("mode", "cluster-zookeeper");
        String content = renderPomTemplate(dataModel);
        assertThat(content, containsString("shardingsphere-cluster-mode-repository-zookeeper"));
    }

    /**
     * Assert that cluster mode includes the etcd repository dependency.
     *
     * @throws IOException if the template cannot be read or written
     * @throws TemplateException if template processing fails
     */
    @Test
    public void assertClusterEtcdRepositoryDependency() throws IOException, TemplateException {
        Map<String, Object> dataModel = createBaseDataModel();
        dataModel.put("mode", "cluster-etcd");
        String content = renderPomTemplate(dataModel);
        assertThat(content, containsString("shardingsphere-cluster-mode-repository-etcd"));
    }

    private Map<String, Object> createBaseDataModel() {
        Map<String, Object> result = new HashMap<>(6, 1F);
        result.put("mode", "standalone");
        result.put("feature", "sharding");
        result.put("framework", "spring-boot-starter-jdbc");
        result.put("transaction", "local");
        result.put("shardingsphereVersion", "5.5.4-SNAPSHOT");
        result.put("namespace", "generator-demo");
        return result;
    }
    
    private String renderPomTemplate(final Map<String, Object> dataModel) throws IOException, TemplateException {
        return renderTemplate("pom.ftl", dataModel);
    }
    
    private String renderTemplate(final String templateName, final Map<String, Object> dataModel) throws IOException, TemplateException {
        Template template = templateConfig.getTemplate(templateName);
        StringWriter writer = new StringWriter();
        template.process(dataModel, writer);
        return writer.toString();
    }
    
    /**
     * Assert that the cluster configuration renders the namespace.
     *
     * @throws IOException if the template cannot be read or written
     * @throws TemplateException if template processing fails
     */
    @Test
    public void assertClusterNamespaceRendered() throws IOException, TemplateException {
        Map<String, Object> dataModel = new HashMap<>(1, 1F);
        dataModel.put("namespace", "ns-value");
        String content = renderTemplate("resources/yaml/mode/cluster-zookeeper.ftl", dataModel);
        assertThat(content, containsString("namespace: ns-value"));
    }
}
