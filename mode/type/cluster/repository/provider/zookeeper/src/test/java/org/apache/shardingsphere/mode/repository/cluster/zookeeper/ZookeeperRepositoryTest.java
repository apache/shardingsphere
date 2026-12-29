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

package org.apache.shardingsphere.mode.repository.cluster.zookeeper;

import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.api.BackgroundVersionable;
import org.apache.curator.framework.api.CreateBuilder;
import org.apache.curator.framework.api.DeleteBuilder;
import org.apache.curator.framework.api.ExistsBuilder;
import org.apache.curator.framework.api.GetChildrenBuilder;
import org.apache.curator.framework.api.GetDataBuilder;
import org.apache.curator.framework.api.ProtectACLCreateModeStatPathAndBytesable;
import org.apache.curator.framework.api.SetDataBuilder;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.mode.repository.cluster.ClusterPersistRepository;
import org.apache.shardingsphere.mode.repository.cluster.exception.ClusterRepositoryPersistException;
import org.apache.zookeeper.CreateMode;
import org.apache.zookeeper.KeeperException.ConnectionLossException;
import org.apache.zookeeper.KeeperException.NoNodeException;
import org.apache.zookeeper.data.Stat;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.internal.configuration.plugins.Plugins;

import javax.annotation.Nullable;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ZookeeperRepositoryTest {
    
    private ZookeeperRepository repository;
    
    private RepositoryClientFixture fixture;
    
    @BeforeEach
    void setUp() throws Exception {
        repository = (ZookeeperRepository) TypedSPILoader.getService(ClusterPersistRepository.class, "ZooKeeper");
        fixture = new RepositoryClientFixture();
        Plugins.getMemberAccessor().set(ZookeeperRepository.class.getDeclaredField("client"), repository, fixture.createClient());
    }
    
    @AfterEach
    void tearDown() {
        repository.close();
    }
    
    @Test
    void assertPersist() {
        repository.persist("/test", "value1");
        assertThat(repository.query("/test"), is("value1"));
    }
    
    @Test
    void assertUpdate() {
        repository.persist("/test", "value1");
        repository.persist("/test", "value2");
        assertThat(repository.query("/test"), is("value2"));
    }
    
    @Test
    void assertPersistThrowsExceptionWhenConnectionLost() {
        fixture.throwConnectionLossOnCheckExists = true;
        assertThrows(ClusterRepositoryPersistException.class, () -> repository.persist("/test", "value"));
    }
    
    @Test
    void assertGetChildrenKeysThrowsExceptionWhenConnectionLost() {
        fixture.throwConnectionLossOnGetChildren = true;
        assertThrows(ClusterRepositoryPersistException.class, () -> repository.getChildrenKeys("/test/children/keys"));
    }
    
    @Test
    void assertIsExistedThrowsExceptionWhenConnectionLost() {
        fixture.throwConnectionLossOnCheckExists = true;
        assertThrows(ClusterRepositoryPersistException.class, () -> repository.isExisted("/test"));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("persistEphemeralData")
    void assertPersistEphemeral(final String name, final boolean existed, final String key, final String value) {
        if (existed) {
            fixture.ephemeralData.put(key, "old_value".getBytes(StandardCharsets.UTF_8));
        }
        repository.persistEphemeral(key, value);
        assertThat(repository.query(key), is(value));
    }
    
    private static Stream<Arguments> persistEphemeralData() {
        return Stream.of(
                Arguments.of("not existed key", false, "/test/ephemeral", "value3"),
                Arguments.of("existed key", true, "/test/ephemeral", "value4"),
                Arguments.of("existed child key", true, "/test/ephemeral/child", "value5"));
    }
    
    @Test
    void assertPersistEphemeralThrowsExceptionWhenConnectionLost() {
        fixture.throwConnectionLossOnCheckExists = true;
        assertThrows(ClusterRepositoryPersistException.class, () -> repository.persistEphemeral("/test/ephemeral", "value3"));
    }
    
    @Test
    void assertGetChildrenKeys() {
        repository.persist("/test/children/keys/1", "value1");
        repository.persist("/test/children/keys/2", "value2");
        List<String> actual = repository.getChildrenKeys("/test/children/keys");
        assertThat(actual, is(Arrays.asList("2", "1")));
    }
    
    @Test
    void assertDeleteNotExistKey() {
        repository.delete("/test/children/1");
        assertNull(repository.query("/test/children/1"));
    }
    
    @Test
    void assertDeleteExistKey() {
        repository.persist("/test/children/1", "value1");
        repository.delete("/test/children/1");
        assertNull(repository.query("/test/children/1"));
    }
    
    private static final class RepositoryClientFixture {
        
        private final Map<String, byte[]> persistentData = new LinkedHashMap<>();
        
        private final Map<String, byte[]> ephemeralData = new LinkedHashMap<>();
        
        private boolean throwConnectionLossOnCheckExists;
        
        private boolean throwConnectionLossOnGetChildren;
        
        private CuratorFramework createClient() {
            return (CuratorFramework) Proxy.newProxyInstance(CuratorFramework.class.getClassLoader(), new Class[]{CuratorFramework.class}, this::handleClientInvocation);
        }
        
        @Nullable
        private Object handleClientInvocation(final Object proxy, final Method method, final Object[] args) {
            switch (method.getName()) {
                case "checkExists":
                    return createExistsBuilder();
                case "create":
                    return createCreateBuilder();
                case "setData":
                    return createSetDataBuilder();
                case "delete":
                    return createDeleteBuilder();
                case "getChildren":
                    return createGetChildrenBuilder();
                case "getData":
                    return createGetDataBuilder();
                case "close":
                    return null;
                default:
                    return getDefaultValue(method.getReturnType());
            }
        }
        
        private ExistsBuilder createExistsBuilder() {
            return (ExistsBuilder) Proxy.newProxyInstance(ExistsBuilder.class.getClassLoader(), new Class[]{ExistsBuilder.class}, (proxy, method, args) -> {
                if ("forPath".equals(method.getName())) {
                    if (throwConnectionLossOnCheckExists) {
                        throw new ConnectionLossException();
                    }
                    String key = (String) args[0];
                    return persistentData.containsKey(key) || ephemeralData.containsKey(key) ? new Stat() : null;
                }
                return getDefaultValue(method.getReturnType());
            });
        }
        
        private CreateBuilder createCreateBuilder() {
            ProtectACLCreateModeStatPathAndBytesable<String> protect = (ProtectACLCreateModeStatPathAndBytesable<String>) Proxy.newProxyInstance(
                    ProtectACLCreateModeStatPathAndBytesable.class.getClassLoader(), new Class[]{ProtectACLCreateModeStatPathAndBytesable.class}, new CreateInvocationHandler());
            return (CreateBuilder) Proxy.newProxyInstance(CreateBuilder.class.getClassLoader(), new Class[]{CreateBuilder.class}, (proxy, method, args) -> {
                if ("creatingParentsIfNeeded".equals(method.getName())) {
                    return protect;
                }
                return getDefaultValue(method.getReturnType());
            });
        }
        
        private SetDataBuilder createSetDataBuilder() {
            return (SetDataBuilder) Proxy.newProxyInstance(SetDataBuilder.class.getClassLoader(), new Class[]{SetDataBuilder.class},
                    (proxy, method, args) -> {
                        if ("forPath".equals(method.getName())) {
                            return handleSetDataForPath(args);
                        }
                        return getDefaultValue(method.getReturnType());
                    });
        }
        
        private Stat handleSetDataForPath(final Object[] args) {
            String key = (String) args[0];
            byte[] value = (byte[]) args[1];
            if (persistentData.containsKey(key)) {
                persistentData.put(key, value);
            } else if (ephemeralData.containsKey(key)) {
                ephemeralData.put(key, value);
            }
            return new Stat();
        }
        
        private DeleteBuilder createDeleteBuilder() {
            BackgroundVersionable backgroundVersionable = (BackgroundVersionable) Proxy.newProxyInstance(
                    BackgroundVersionable.class.getClassLoader(), new Class[]{BackgroundVersionable.class}, (proxy, method, args) -> {
                        if ("forPath".equals(method.getName())) {
                            deleteRecursively((String) args[0]);
                            return null;
                        }
                        return getDefaultValue(method.getReturnType());
                    });
            return (DeleteBuilder) Proxy.newProxyInstance(DeleteBuilder.class.getClassLoader(), new Class[]{DeleteBuilder.class}, (proxy, method, args) -> {
                if ("deletingChildrenIfNeeded".equals(method.getName())) {
                    return backgroundVersionable;
                }
                return getDefaultValue(method.getReturnType());
            });
        }
        
        private void deleteRecursively(final String key) {
            deleteEntries(persistentData, key);
            deleteEntries(ephemeralData, key);
        }
        
        private void deleteEntries(final Map<String, byte[]> data, final String key) {
            Collection<String> keys = new ArrayList<>(data.keySet());
            for (String each : keys) {
                if (key.equals(each) || each.startsWith(key + "/")) {
                    data.remove(each);
                }
            }
        }
        
        private GetChildrenBuilder createGetChildrenBuilder() {
            return (GetChildrenBuilder) Proxy.newProxyInstance(GetChildrenBuilder.class.getClassLoader(), new Class[]{GetChildrenBuilder.class}, (proxy, method, args) -> {
                if ("forPath".equals(method.getName())) {
                    if (throwConnectionLossOnGetChildren) {
                        throw new ConnectionLossException();
                    }
                    return getChildren((String) args[0]);
                }
                return getDefaultValue(method.getReturnType());
            });
        }
        
        private List<String> getChildren(final String key) {
            List<String> result = new ArrayList<>();
            collectChildren(result, persistentData, key);
            collectChildren(result, ephemeralData, key);
            return result;
        }
        
        private void collectChildren(final Collection<String> children, final Map<String, byte[]> data, final String key) {
            String prefix = key + "/";
            for (String each : data.keySet()) {
                if (each.startsWith(prefix)) {
                    String child = each.substring(prefix.length());
                    if (!child.contains("/")) {
                        children.add(child);
                    }
                }
            }
        }
        
        private GetDataBuilder createGetDataBuilder() {
            return (GetDataBuilder) Proxy.newProxyInstance(GetDataBuilder.class.getClassLoader(), new Class[]{GetDataBuilder.class},
                    (proxy, method, args) -> {
                        if ("forPath".equals(method.getName())) {
                            return handleGetDataForPath(args);
                        }
                        return getDefaultValue(method.getReturnType());
                    });
        }
        
        private byte[] handleGetDataForPath(final Object[] args) throws NoNodeException {
            byte[] result = persistentData.get(args[0]);
            if (null == result) {
                result = ephemeralData.get(args[0]);
            }
            if (null == result) {
                throw new NoNodeException();
            }
            return result;
        }
        
        @Nullable
        private static Object getDefaultValue(final Class<?> returnType) {
            if (!returnType.isPrimitive()) {
                return null;
            }
            if (boolean.class == returnType) {
                return false;
            }
            if (byte.class == returnType) {
                return (byte) 0;
            }
            if (short.class == returnType) {
                return (short) 0;
            }
            if (int.class == returnType) {
                return 0;
            }
            if (long.class == returnType) {
                return 0L;
            }
            if (float.class == returnType) {
                return 0F;
            }
            if (double.class == returnType) {
                return 0D;
            }
            if (char.class == returnType) {
                return '\0';
            }
            return null;
        }
        
        private final class CreateInvocationHandler implements InvocationHandler {
            
            private CreateMode createMode = CreateMode.PERSISTENT;
            
            @Override
            public Object invoke(final Object proxy, final Method method, final Object[] args) {
                if ("withMode".equals(method.getName())) {
                    createMode = (CreateMode) args[0];
                    return proxy;
                }
                if ("forPath".equals(method.getName())) {
                    Map<String, byte[]> target = CreateMode.EPHEMERAL == createMode ? ephemeralData : persistentData;
                    target.put((String) args[0], (byte[]) args[1]);
                    return args[0];
                }
                return getDefaultValue(method.getReturnType());
            }
        }
    }
}
