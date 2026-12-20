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

package org.apache.shardingsphere.mode.metadata.manager.resource;

import ch.qos.logback.classic.spi.ThrowableProxy;
import lombok.SneakyThrows;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.config.props.temporary.TemporaryConfigurationProperties;
import org.apache.shardingsphere.infra.instance.ComputeNodeInstanceContext;
import org.apache.shardingsphere.infra.metadata.ShardingSphereMetaData;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.resource.ResourceMetaData;
import org.apache.shardingsphere.infra.metadata.database.resource.node.StorageNode;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereView;
import org.apache.shardingsphere.infra.rule.ShardingSphereRule;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.mode.metadata.MetaDataContexts;
import org.apache.shardingsphere.mode.metadata.factory.MetaDataContextsFactory;
import org.apache.shardingsphere.mode.metadata.persist.MetaDataPersistFacade;
import org.apache.shardingsphere.test.infra.fixture.jdbc.MockedDataSource;
import org.apache.shardingsphere.test.infra.framework.extension.log.LogCaptureAssertion;
import org.apache.shardingsphere.test.infra.framework.extension.log.LogCaptureExtension;
import org.apache.shardingsphere.test.infra.framework.extension.log.LogCaptureSettings;
import org.apache.shardingsphere.test.infra.framework.extension.mock.AutoMockExtension;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.MockedConstruction;

import java.sql.SQLException;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

@ExtendWith({AutoMockExtension.class, LogCaptureExtension.class})
@LogCaptureSettings(suppressOutput = true)
class StorageUnitManagerTest {
    
    private static final String DATABASE_NAME = "foo_db";
    
    @Test
    void assertRegisterSuccess() {
        final MetaDataContexts metaDataContexts = mockMetaDataContexts();
        ResourceSwitchManager resourceSwitchManager = mock(ResourceSwitchManager.class);
        SwitchingResource switchingResource = new SwitchingResource(Collections.emptyMap(), Collections.emptyMap(), Collections.emptyList(), Collections.emptyMap());
        when(resourceSwitchManager.switchByRegisterStorageUnit(any(ResourceMetaData.class), any(Map.class), anyBoolean())).thenReturn(switchingResource);
        MetaDataContexts reloadMetaDataContexts = mock(MetaDataContexts.class, RETURNS_DEEP_STUBS);
        ShardingSphereSchema schema = new ShardingSphereSchema("foo_schema", TypedSPILoader.getService(DatabaseType.class, "FIXTURE"));
        schema.putView(new ShardingSphereView("removed_view", "SELECT 1"));
        when(reloadMetaDataContexts.getMetaData().getDatabase(DATABASE_NAME).getAllSchemas()).thenReturn(Collections.singleton(schema));
        ShardingSphereView current = new ShardingSphereView("current_view", "SELECT 2");
        MetaDataPersistFacade facade = mock(MetaDataPersistFacade.class, RETURNS_DEEP_STUBS);
        when(facade.getDatabaseMetaDataFacade().getView().load(DATABASE_NAME, "foo_schema")).thenReturn(Collections.singleton(current));
        try (
                MockedConstruction<MetaDataContextsFactory> ignored = mockConstruction(MetaDataContextsFactory.class,
                        (mock, context) -> when(mock.createBySwitchResource(DATABASE_NAME, switchingResource, metaDataContexts)).thenReturn(reloadMetaDataContexts))) {
            new StorageUnitManager(metaDataContexts, mock(ComputeNodeInstanceContext.class), resourceSwitchManager, facade).register(DATABASE_NAME, Collections.emptyMap());
        }
        assertThat(schema.getAllViews(), contains(sameInstance(current)));
        verify(metaDataContexts).update(reloadMetaDataContexts);
        verify(reloadMetaDataContexts.getMetaData(), never()).putDatabase(any(ShardingSphereDatabase.class));
        verifyClosableRuleInvoked(metaDataContexts);
    }
    
    @Test
    void assertRegisterLogsErrorWhenSQLException(final LogCaptureAssertion logCaptureAssertion) {
        MetaDataContexts metaDataContexts = mockMetaDataContexts();
        ResourceSwitchManager resourceSwitchManager = mock(ResourceSwitchManager.class);
        SQLException expectedException = new SQLException("register error");
        doAnswer(invocation -> {
            throw expectedException;
        }).when(resourceSwitchManager).switchByRegisterStorageUnit(any(ResourceMetaData.class), any(Map.class), anyBoolean());
        assertDoesNotThrow(() -> createManager(metaDataContexts, resourceSwitchManager).register(DATABASE_NAME, Collections.emptyMap()));
        verify(metaDataContexts, never()).update(any(MetaDataContexts.class));
        verify(metaDataContexts.getMetaData(), never()).putDatabase(any(ShardingSphereDatabase.class));
        logCaptureAssertion.assertErrorLog(actualException -> assertThat(((ThrowableProxy) actualException).getThrowable(), sameInstance(expectedException)));
    }
    
    @Test
    void assertRegisterClosesNewDataSourcesWhenReloadFails() {
        MetaDataContexts metaDataContexts = mockMetaDataContexts();
        ResourceSwitchManager resourceSwitchManager = mock(ResourceSwitchManager.class);
        MockedDataSource newDataSource = new MockedDataSource();
        MockedDataSource staleDataSource = new MockedDataSource();
        SwitchingResource switchingResource = new SwitchingResource(Collections.singletonMap(new StorageNode("new_ds"), newDataSource),
                Collections.singletonMap(new StorageNode("stale_ds"), staleDataSource), Collections.emptyList(), Collections.emptyMap());
        when(resourceSwitchManager.switchByRegisterStorageUnit(any(ResourceMetaData.class), any(Map.class), anyBoolean())).thenReturn(switchingResource);
        try (
                MockedConstruction<MetaDataContextsFactory> ignored = mockConstruction(MetaDataContextsFactory.class,
                        (mock, context) -> when(mock.createBySwitchResource(DATABASE_NAME, switchingResource, metaDataContexts)).thenThrow(new IllegalStateException("reload error")))) {
            assertThrows(IllegalStateException.class, () -> createManager(metaDataContexts, resourceSwitchManager).register(DATABASE_NAME, Collections.emptyMap()));
        }
        Awaitility.await().pollDelay(10L, TimeUnit.MILLISECONDS).until(newDataSource::isClosed);
        assertFalse(staleDataSource.isClosed());
        verify(metaDataContexts, never()).update(any(MetaDataContexts.class));
    }
    
    @Test
    void assertAlterSuccess() {
        final MetaDataContexts metaDataContexts = mockMetaDataContexts();
        ResourceSwitchManager resourceSwitchManager = mock(ResourceSwitchManager.class);
        SwitchingResource switchingResource = new SwitchingResource(Collections.emptyMap(), Collections.emptyMap(), Collections.emptyList(), Collections.emptyMap());
        when(resourceSwitchManager.switchByAlterStorageUnit(any(ResourceMetaData.class), any(Map.class), anyBoolean())).thenReturn(switchingResource);
        MetaDataContexts reloadMetaDataContexts = mock(MetaDataContexts.class, RETURNS_DEEP_STUBS);
        try (
                MockedConstruction<MetaDataContextsFactory> ignored = mockConstruction(MetaDataContextsFactory.class,
                        (mock, context) -> when(mock.createBySwitchResource(DATABASE_NAME, switchingResource, metaDataContexts)).thenReturn(reloadMetaDataContexts))) {
            createManager(metaDataContexts, resourceSwitchManager).alter(DATABASE_NAME, Collections.emptyMap());
        }
        verify(metaDataContexts).update(reloadMetaDataContexts);
        verifyClosableRuleInvoked(metaDataContexts);
    }
    
    @Test
    void assertAlterLogsErrorWhenSQLException(final LogCaptureAssertion logCaptureAssertion) {
        MetaDataContexts metaDataContexts = mockMetaDataContexts();
        ResourceSwitchManager resourceSwitchManager = mock(ResourceSwitchManager.class);
        SQLException expectedException = new SQLException("alter error");
        doAnswer(invocation -> {
            throw expectedException;
        }).when(resourceSwitchManager).switchByAlterStorageUnit(any(ResourceMetaData.class), any(Map.class), anyBoolean());
        assertDoesNotThrow(() -> createManager(metaDataContexts, resourceSwitchManager).alter(DATABASE_NAME, Collections.emptyMap()));
        verify(metaDataContexts, never()).update(any(MetaDataContexts.class));
        verify(metaDataContexts.getMetaData(), never()).putDatabase(any(ShardingSphereDatabase.class));
        logCaptureAssertion.assertErrorLog(actualException -> assertThat(((ThrowableProxy) actualException).getThrowable(), sameInstance(expectedException)));
    }
    
    @Test
    void assertUnregisterSuccess() {
        final MetaDataContexts metaDataContexts = mockMetaDataContexts();
        ResourceSwitchManager resourceSwitchManager = mock(ResourceSwitchManager.class);
        SwitchingResource switchingResource = new SwitchingResource(Collections.emptyMap(), Collections.emptyMap(), Collections.emptyList(), Collections.emptyMap());
        when(resourceSwitchManager.switchByUnregisterStorageUnit(any(ResourceMetaData.class), any(Collection.class))).thenReturn(switchingResource);
        MetaDataContexts reloadMetaDataContexts = mock(MetaDataContexts.class, RETURNS_DEEP_STUBS);
        try (
                MockedConstruction<MetaDataContextsFactory> ignored = mockConstruction(MetaDataContextsFactory.class,
                        (mock, context) -> when(mock.createBySwitchResource(DATABASE_NAME, switchingResource, metaDataContexts)).thenReturn(reloadMetaDataContexts))) {
            createManager(metaDataContexts, resourceSwitchManager).unregister(DATABASE_NAME, "ds_0");
        }
        verify(metaDataContexts).update(reloadMetaDataContexts);
        verifyClosableRuleInvoked(metaDataContexts);
    }
    
    @Test
    void assertUnregisterLogsErrorWhenSQLException(final LogCaptureAssertion logCaptureAssertion) {
        MetaDataContexts metaDataContexts = mockMetaDataContexts();
        ResourceSwitchManager resourceSwitchManager = mock(ResourceSwitchManager.class);
        SQLException expectedException = new SQLException("unregister error");
        doAnswer(invocation -> {
            throw expectedException;
        }).when(resourceSwitchManager).switchByUnregisterStorageUnit(any(ResourceMetaData.class), any(Collection.class));
        assertDoesNotThrow(() -> createManager(metaDataContexts, resourceSwitchManager).unregister(DATABASE_NAME, "ds_0"));
        verify(metaDataContexts, never()).update(any(MetaDataContexts.class));
        verify(metaDataContexts.getMetaData(), never()).putDatabase(any(ShardingSphereDatabase.class));
        logCaptureAssertion.assertErrorLog(actualException -> assertThat(((ThrowableProxy) actualException).getThrowable(), sameInstance(expectedException)));
    }
    
    private MetaDataContexts mockMetaDataContexts() {
        MetaDataContexts result = mock(MetaDataContexts.class);
        ShardingSphereMetaData metaData = mock(ShardingSphereMetaData.class);
        when(result.getMetaData()).thenReturn(metaData);
        ShardingSphereDatabase database = mock(ShardingSphereDatabase.class, RETURNS_DEEP_STUBS);
        when(database.getResourceMetaData()).thenReturn(new ResourceMetaData(Collections.emptyMap(), Collections.emptyMap()));
        when(database.getRuleMetaData().getRules()).thenReturn(Arrays.asList(mock(ShardingSphereRule.class, withSettings().extraInterfaces(AutoCloseable.class)), mock(ShardingSphereRule.class)));
        when(metaData.getDatabase(DATABASE_NAME)).thenReturn(database);
        lenient().when(metaData.getTemporaryProps()).thenReturn(new TemporaryConfigurationProperties(new Properties()));
        return result;
    }
    
    private StorageUnitManager createManager(final MetaDataContexts metaDataContexts, final ResourceSwitchManager resourceSwitchManager) {
        return new StorageUnitManager(metaDataContexts, mock(ComputeNodeInstanceContext.class), resourceSwitchManager, mock(MetaDataPersistFacade.class));
    }
    
    @SneakyThrows(Exception.class)
    private void verifyClosableRuleInvoked(final MetaDataContexts metaDataContexts) {
        verify((AutoCloseable) metaDataContexts.getMetaData().getDatabase(DATABASE_NAME).getRuleMetaData().getRules().iterator().next()).close();
    }
}
