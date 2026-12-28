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

package org.apache.shardingsphere.data.pipeline.core.job.progress.persist;

import lombok.SneakyThrows;
import org.apache.shardingsphere.data.pipeline.core.context.PipelineJobItemContext;
import org.apache.shardingsphere.data.pipeline.core.job.PipelineJob;
import org.apache.shardingsphere.data.pipeline.core.job.PipelineJobRegistry;
import org.apache.shardingsphere.data.pipeline.core.job.engine.PipelineJobRunnerManager;
import org.apache.shardingsphere.data.pipeline.core.job.id.PipelineJobIdUtils;
import org.apache.shardingsphere.data.pipeline.core.job.service.PipelineJobItemManager;
import org.apache.shardingsphere.data.pipeline.core.job.type.PipelineJobOption;
import org.apache.shardingsphere.data.pipeline.core.job.type.PipelineJobType;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.test.infra.framework.extension.log.LogCaptureAssertion;
import org.apache.shardingsphere.test.infra.framework.extension.log.LogCaptureExtension;
import org.apache.shardingsphere.test.infra.framework.extension.log.LogCaptureSettings;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.mockito.ScopedMock;
import org.mockito.internal.configuration.plugins.Plugins;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(LogCaptureExtension.class)
@LogCaptureSettings(suppressOutput = true)
class PipelineJobProgressPersistServiceTest {
    
    @SuppressWarnings("unchecked")
    @AfterEach
    void tearDown() {
        getJobProgressPersistMap().clear();
    }
    
    @SuppressWarnings("unchecked")
    @SneakyThrows(ReflectiveOperationException.class)
    private Map<String, Map<Integer, PipelineJobProgressPersistContext>> getJobProgressPersistMap() {
        Field field = PipelineJobProgressPersistService.class.getDeclaredField("JOB_PROGRESS_PERSIST_MAP");
        return (Map<String, Map<Integer, PipelineJobProgressPersistContext>>) Plugins.getMemberAccessor().get(field, PipelineJobProgressPersistService.class);
    }
    
    @Test
    void assertAdd() {
        PipelineJobProgressPersistService.add("foo_id", 1);
        Map<String, Map<Integer, PipelineJobProgressPersistContext>> jobProgressPersistMap = getJobProgressPersistMap();
        assertThat(jobProgressPersistMap.get("foo_id").get(1).getUnhandledEventCount().get(), is(0L));
    }
    
    @Test
    void assertRemove() {
        PipelineJobProgressPersistService.add("foo_id", 1);
        PipelineJobProgressPersistService.remove("foo_id");
        Map<String, Map<Integer, PipelineJobProgressPersistContext>> jobProgressPersistMap = getJobProgressPersistMap();
        assertFalse(jobProgressPersistMap.containsKey("foo_id"));
    }
    
    @Test
    void assertNotifyPersist() {
        PipelineJobProgressPersistService.add("foo_id", 1);
        PipelineJobProgressPersistService.notifyPersist("foo_id", 1);
        Map<String, Map<Integer, PipelineJobProgressPersistContext>> jobProgressPersistMap = getJobProgressPersistMap();
        assertThat(jobProgressPersistMap.get("foo_id").get(1).getUnhandledEventCount().get(), is(1L));
    }
    
    @Test
    void assertPersistNowSkipsWhenUnhandledCountIsZero() {
        PipelineJobProgressPersistService.add("foo_id", 1);
        assertDoesNotThrow(() -> PipelineJobProgressPersistService.persistNow("foo_id", 1));
    }
    
    @Test
    void assertNotifyPersistSchedulesPendingItem() {
        String jobId = "foo_scheduler_job";
        int shardingItem = 2;
        PipelineJob job = mock(PipelineJob.class);
        PipelineJobRunnerManager runnerManager = mock(PipelineJobRunnerManager.class);
        when(job.getJobRunnerManager()).thenReturn(runnerManager);
        PipelineJobRegistry.add(jobId, job);
        try {
            PipelineJobProgressPersistService.add(jobId, shardingItem);
            PipelineJobProgressPersistService.notifyPersist(jobId, shardingItem);
            verify(runnerManager, timeout(5000L).atLeastOnce()).getTasksRunner(shardingItem);
            assertThat(getJobProgressPersistMap().get(jobId).get(shardingItem).getUnhandledEventCount().get(), is(1L));
        } finally {
            PipelineJobProgressPersistService.remove(jobId);
            PipelineJobRegistry.stop(jobId);
        }
    }
    
    @Test
    void assertNotifyPersistWhenScheduledItemContextPresent() throws Exception {
        String jobId = "jTS02_scheduler";
        int shardingItem = 2;
        PipelineJobItemContext jobItemContext = mock(PipelineJobItemContext.class);
        PipelineJobType<?> jobType = mock(PipelineJobType.class, RETURNS_DEEP_STUBS);
        when(jobType.getType()).thenReturn("TS");
        Field field = PipelineJobProgressPersistService.class.getDeclaredField("JOB_PERSIST_EXECUTOR");
        ExecutorService executor = (ExecutorService) Plugins.getMemberAccessor().get(field, PipelineJobProgressPersistService.class);
        AtomicReference<PipelineJobItemManager<?>> itemManager = new AtomicReference<>();
        Collection<ScopedMock> mocks = new ArrayList<>(3);
        try (AutoCloseable ignored = () -> executor.submit(() -> mocks.forEach(ScopedMock::close)).get(5L, TimeUnit.SECONDS)) {
            executor.submit(() -> {
                MockedStatic<PipelineJobRegistry> registry = mockStatic(PipelineJobRegistry.class);
                mocks.add(registry);
                registry.when(() -> PipelineJobRegistry.getItemContext(jobId, shardingItem)).thenReturn(Optional.of(jobItemContext));
                MockedStatic<TypedSPILoader> loader = mockStatic(TypedSPILoader.class);
                mocks.add(loader);
                loader.when(() -> TypedSPILoader.getService(PipelineJobType.class, "TS")).thenReturn(jobType);
                mocks.add(mockConstruction(PipelineJobItemManager.class, (mock, context) -> itemManager.set(mock)));
            }).get(5L, TimeUnit.SECONDS);
            PipelineJobProgressPersistService.add(jobId, shardingItem);
            PipelineJobProgressPersistContext persistContext = getJobProgressPersistMap().get(jobId).get(shardingItem);
            PipelineJobProgressPersistService.notifyPersist(jobId, shardingItem);
            Awaitility.await().atMost(5L, TimeUnit.SECONDS).untilAsserted(() -> assertThat(persistContext.getUnhandledEventCount().get(), is(0L)));
            verify(itemManager.get()).updateProgress(jobItemContext);
        } finally {
            PipelineJobProgressPersistService.remove(jobId);
        }
    }
    
    @SuppressWarnings("rawtypes")
    @Test
    void assertPersistNowUpdatesProgressWhenJobItemContextPresent() {
        String jobId = "foo_id_success";
        int shardingItem = 1;
        PipelineJobProgressPersistService.add(jobId, shardingItem);
        PipelineJobProgressPersistService.notifyPersist(jobId, shardingItem);
        PipelineJobItemContext jobItemContext = mock(PipelineJobItemContext.class);
        PipelineJobType<?> jobType = mock(PipelineJobType.class);
        PipelineJobOption jobOption = mock(PipelineJobOption.class);
        when(jobOption.getYamlJobItemProgressSwapper()).thenReturn(null);
        when(jobType.getOption()).thenReturn(jobOption);
        when(jobType.getType()).thenReturn("TEST");
        try (
                MockedStatic<PipelineJobRegistry> jobRegistry = mockStatic(PipelineJobRegistry.class);
                MockedStatic<PipelineJobIdUtils> jobIdUtilsMock = mockStatic(PipelineJobIdUtils.class);
                MockedStatic<TypedSPILoader> typedSpiLoaderStatic = mockStatic(TypedSPILoader.class);
                MockedConstruction<PipelineJobItemManager> mockedConstruction = mockConstruction(PipelineJobItemManager.class,
                        (mock, context) -> doNothing().when(mock).updateProgress(jobItemContext))) {
            jobRegistry.when(() -> PipelineJobRegistry.getItemContext(jobId, shardingItem)).thenReturn(Optional.of(jobItemContext));
            jobIdUtilsMock.when(() -> PipelineJobIdUtils.parseJobType(jobId)).thenReturn(jobType);
            typedSpiLoaderStatic.when(() -> TypedSPILoader.getService(PipelineJobType.class, "TEST")).thenReturn(jobType);
            PipelineJobProgressPersistService.persistNow(jobId, shardingItem);
            assertThat(getJobProgressPersistMap().get(jobId).get(shardingItem).getUnhandledEventCount().get(), is(0L));
            verify(mockedConstruction.constructed().get(0)).updateProgress(jobItemContext);
        }
    }
    
    @Test
    void assertPersistNowSkipsWhenJobItemContextMissing() {
        String jobId = "foo_id_missing_context";
        int shardingItem = 1;
        PipelineJobProgressPersistService.add(jobId, shardingItem);
        PipelineJobProgressPersistService.notifyPersist(jobId, shardingItem);
        PipelineJobProgressPersistService.persistNow(jobId, shardingItem);
        assertThat(getJobProgressPersistMap().get(jobId).get(shardingItem).getUnhandledEventCount().get(), is(1L));
    }
    
    @Test
    void assertPersistNowHandlesSubsequentExceptionLoggingBranches(final LogCaptureAssertion logCaptureAssertion) throws ClassNotFoundException {
        synchronized (Class.forName(PipelineJobProgressPersistService.class.getName() + "$PersistJobContextRunnable")) {
            String jobId = "foo_id_exception_follow";
            int shardingItem = 1;
            PipelineJobProgressPersistService.add(jobId, shardingItem);
            PipelineJobProgressPersistContext persistContext = getJobProgressPersistMap().get(jobId).get(shardingItem);
            try {
                persistContext.getUnhandledEventCount().set(-1L);
                assertDoesNotThrow(() -> PipelineJobProgressPersistService.persistNow(jobId, shardingItem));
                logCaptureAssertion.assertErrorLog(actualException -> {
                    assertThat(actualException.getClassName(), is(IllegalStateException.class.getName()));
                    assertThat(actualException.getMessage(), is("Current unhandled event count must be greater than or equal to 0"));
                });
                assertTrue(persistContext.getFirstExceptionLogged().get());
                try (MockedStatic<ThreadLocalRandom> ignored = mockStatic(ThreadLocalRandom.class)) {
                    ThreadLocalRandom randomMock = mock(ThreadLocalRandom.class);
                    when(ThreadLocalRandom.current()).thenReturn(randomMock);
                    when(randomMock.nextInt(60)).thenReturn(5, 4);
                    assertDoesNotThrow(() -> PipelineJobProgressPersistService.persistNow(jobId, shardingItem));
                    logCaptureAssertion.assertErrorLog(actualException -> {
                        assertThat(actualException.getClassName(), is(IllegalStateException.class.getName()));
                        assertThat(actualException.getMessage(), is("Current unhandled event count must be greater than or equal to 0"));
                    });
                    assertDoesNotThrow(() -> PipelineJobProgressPersistService.persistNow(jobId, shardingItem));
                    verify(randomMock, times(2)).nextInt(60);
                }
            } finally {
                persistContext.getUnhandledEventCount().set(0L);
            }
        }
    }
}
