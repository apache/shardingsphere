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

package org.apache.shardingsphere.test.e2e.operation.pipeline.util;

import com.google.common.base.Strings;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.apache.shardingsphere.data.pipeline.core.job.JobStatus;
import org.apache.shardingsphere.data.pipeline.core.job.type.PipelineJobType;
import org.apache.shardingsphere.database.connector.opengauss.type.OpenGaussDatabaseType;
import org.apache.shardingsphere.test.e2e.env.runtime.E2ETestEnvironment;
import org.apache.shardingsphere.test.e2e.env.runtime.type.RunEnvironment;
import org.apache.shardingsphere.test.e2e.operation.pipeline.cases.PipelineContainerComposer;
import org.awaitility.Awaitility;

import java.sql.SQLException;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * DistSQL operations for pipeline end-to-end tests.
 */
@Getter
@Slf4j
public final class PipelineE2EDistSQLFacade {
    
    private static final String PIPELINE_RULE_SQL_TEMPLATE = """
            ALTER %s RULE(
            READ(WORKER_THREAD=20, BATCH_SIZE=1000, SHARDING_SIZE=100000, RATE_LIMITER (TYPE(NAME='QPS',PROPERTIES('qps'='500')))),
            WRITE(WORKER_THREAD=20, BATCH_SIZE=1000, RATE_LIMITER (TYPE(NAME='TPS',PROPERTIES('tps'='2000')))),
            STREAM_CHANNEL(TYPE(NAME='MEMORY', PROPERTIES('block-queue-size'=1000))))
            """;
    
    private final PipelineContainerComposer containerComposer;
    
    private final String jobTypeName;
    
    public PipelineE2EDistSQLFacade(final PipelineContainerComposer containerComposer, final PipelineJobType<?> jobType) {
        this.containerComposer = containerComposer;
        jobTypeName = jobType.getType();
    }
    
    /**
     * Register storage unit.
     *
     * @param storageUnitName storage unit name
     * @throws SQLException SQL exception
     */
    public void registerStorageUnit(final String storageUnitName) throws SQLException {
        String username = ProxyDatabaseTypeUtils.isOracleBranch(containerComposer.getDatabaseType()) ? storageUnitName : containerComposer.getUsername();
        String registerStorageUnitSQL = ("REGISTER STORAGE UNIT ${ds} ( "
                + "URL='${url}', "
                + "USER='${user}', "
                + "PASSWORD='${password}', "
                + "PROPERTIES('driverClassName'='${driverClassName}'))")
                .replace("${ds}", storageUnitName)
                .replace("${user}", username)
                .replace("${password}", containerComposer.getPassword())
                .replace("${driverClassName}", containerComposer.getDriverClassName())
                .replace("${url}", containerComposer.getActualJdbcUrlTemplate(storageUnitName,
                        RunEnvironment.Type.DOCKER == E2ETestEnvironment.getInstance().getRunEnvironment().getType()));
        containerComposer.proxyExecuteOneSQLWithLog(registerStorageUnitSQL, 0);
        int timeout = containerComposer.getDatabaseType() instanceof OpenGaussDatabaseType ? 60 : 10;
        Awaitility.waitAtMost(timeout, TimeUnit.SECONDS).ignoreExceptions().pollInterval(3L, TimeUnit.SECONDS).until(() -> containerComposer.showStorageUnitsName().contains(storageUnitName));
    }
    
    /**
     * Load all single tables.
     *
     * @throws SQLException if there's DistSQL execution failure
     */
    public void loadAllSingleTables() throws SQLException {
        containerComposer.proxyExecuteWithLog("LOAD SINGLE TABLE *.*", 5);
    }
    
    /**
     * Create broadcast rule.
     *
     * @param tableName table name
     * @throws SQLException if there's DistSQL execution failure
     */
    public void createBroadcastRule(final String tableName) throws SQLException {
        containerComposer.proxyExecuteWithLog(String.format("CREATE BROADCAST TABLE RULE %s", tableName), 2);
    }
    
    /**
     * Alter pipeline rule.
     *
     * @throws SQLException if there's DistSQL execution failure
     */
    public void alterPipelineRule() throws SQLException {
        containerComposer.proxyExecuteWithLog(String.format(PIPELINE_RULE_SQL_TEMPLATE, jobTypeName), 2);
    }
    
    /**
     * List job ids.
     *
     * @return job ids
     */
    public List<String> listJobIds() {
        return listJobs().stream().map(a -> a.get("id").toString()).toList();
    }
    
    /**
     * List jobs.
     *
     * @return jobs
     */
    public List<Map<String, Object>> listJobs() {
        return containerComposer.queryForListWithLog(String.format("SHOW %s LIST", jobTypeName));
    }
    
    /**
     * Get job id by table name.
     *
     * @param tableName table name
     * @return job id
     */
    public String getJobIdByTableName(final String tableName) {
        return listJobs().stream().filter(a -> a.get("tables").toString().equals(tableName)).findFirst()
                .orElseThrow(() -> new RuntimeException("Could not find job by table name: `" + tableName + "` table`")).get("id").toString();
    }
    
    /**
     * Pause job.
     *
     * @param jobId job id
     * @throws SQLException SQL exception
     */
    public void pauseJob(final String jobId) throws SQLException {
        containerComposer.proxyExecuteWithLog(String.format("STOP %s %s", jobTypeName, jobId), 1);
    }
    
    /**
     * Resume job.
     *
     * @param jobId job id
     * @throws SQLException SQL exception
     */
    public void resumeJob(final String jobId) throws SQLException {
        containerComposer.proxyExecuteWithLog(String.format("START %s %s", jobTypeName, jobId), 5);
    }
    
    /**
     * Rollback job.
     *
     * @param jobId job id
     * @throws SQLException SQL exception
     */
    public void rollback(final String jobId) throws SQLException {
        String sql = String.format("ROLLBACK %s %s", jobTypeName, jobId);
        containerComposer.proxyExecuteWithLog(sql, 2);
    }
    
    /**
     * Commit job.
     *
     * @param jobId job id
     * @throws SQLException SQL exception
     */
    public void commit(final String jobId) throws SQLException {
        String sql = String.format("COMMIT %s %s", jobTypeName, jobId);
        containerComposer.proxyExecuteWithLog(sql, 0);
        Awaitility.waitAtMost(10, TimeUnit.SECONDS).until(() -> !listJobIds().contains(jobId));
    }
    
    /**
     * Drop job.
     *
     * @param jobId job id
     * @throws SQLException SQL exception
     */
    public void drop(final String jobId) throws SQLException {
        containerComposer.proxyExecuteWithLog(String.format("DROP %s %s", jobTypeName, jobId), 0);
    }
    
    /**
     * Wait job preparing stage finished.
     *
     * @param jobId job id
     */
    public void waitJobPreparingStageFinished(final String jobId) {
        String sql = buildShowJobStatusDistSQL(jobId);
        for (int i = 0; i < 5; i++) {
            List<Map<String, Object>> jobStatusRecords = containerComposer.queryForListWithLog(sql);
            log.info("Wait job preparing stage finished, job status records: {}", jobStatusRecords);
            Set<String> statusSet = jobStatusRecords.stream().map(each -> String.valueOf(each.get("status"))).collect(Collectors.toSet());
            if (statusSet.contains(JobStatus.PREPARING.name()) || statusSet.contains(JobStatus.RUNNING.name())) {
                containerComposer.sleepSeconds(2);
                continue;
            }
            break;
        }
    }
    
    /**
     * Wait job incremental stage started.
     *
     * @param jobId job id
     * @throws IllegalStateException if job incremental stage not started
     */
    public void waitJobIncrementalStageStarted(final String jobId) {
        String sql = buildShowJobStatusDistSQL(jobId);
        JobStatus jobStatus = JobStatus.EXECUTE_INCREMENTAL_TASK;
        for (int i = 0; i < 10; i++) {
            List<Map<String, Object>> jobStatusRecords = containerComposer.queryForListWithLog(sql);
            log.info("Wait job Incremental stage started, job status records: {}", jobStatusRecords);
            List<String> statusList = jobStatusRecords.stream().map(each -> String.valueOf(each.get("status"))).toList();
            if (statusList.stream().allMatch(each -> each.equals(jobStatus.name()))) {
                return;
            }
            containerComposer.sleepSeconds(2);
        }
        throw new IllegalStateException("Job status not reached: " + jobStatus);
    }
    
    /**
     * Wait job incremental stage finished.
     *
     * @param jobId job id
     * @return result
     */
    public List<Map<String, Object>> waitJobIncrementalStageFinished(final String jobId) {
        String sql = buildShowJobStatusDistSQL(jobId);
        for (int i = 0; i < 10; i++) {
            List<Map<String, Object>> jobStatusRecords = containerComposer.queryForListWithLog(sql);
            log.info("Wait job incremental stage finished, job status records: {}", jobStatusRecords);
            Set<String> statusSet = new HashSet<>(jobStatusRecords.size(), 1F);
            List<Integer> incrementalIdleSecondsList = new LinkedList<>();
            collectJobStatus(jobStatusRecords, statusSet, incrementalIdleSecondsList);
            if (Collections.min(incrementalIdleSecondsList) <= 5) {
                containerComposer.sleepSeconds(3);
                continue;
            }
            if (1 == statusSet.size() && statusSet.contains(JobStatus.EXECUTE_INCREMENTAL_TASK.name())) {
                return jobStatusRecords;
            }
        }
        return Collections.emptyList();
    }
    
    private void collectJobStatus(final Collection<Map<String, Object>> jobStatusRecords, final Set<String> statusSet, final Collection<Integer> incrementalIdleSecondsList) {
        for (Map<String, Object> each : jobStatusRecords) {
            assertTrue(Strings.isNullOrEmpty((String) each.get("error_message")), "error_message: `" + each.get("error_message") + "`");
            statusSet.add(each.get("status").toString());
            String incrementalIdleSeconds = (String) each.get("incremental_idle_seconds");
            incrementalIdleSecondsList.add(Strings.isNullOrEmpty(incrementalIdleSeconds) ? 0 : Integer.parseInt(incrementalIdleSeconds));
        }
    }
    
    private String buildShowJobStatusDistSQL(final String jobId) {
        return String.format("SHOW %s STATUS %s", jobTypeName, jobId);
    }
    
    /**
     * Start check and verify.
     *
     * @param jobId job id
     * @param algorithmType algorithm type
     * @throws SQLException SQL exception
     */
    public void startCheckAndVerify(final String jobId, final String algorithmType) throws SQLException {
        startCheck(jobId, algorithmType, Collections.emptyMap());
        verifyCheck(jobId);
    }
    
    /**
     * Start check.
     *
     * @param jobId job id
     * @param algorithmType algorithm type
     * @param algorithmProps algorithm properties
     * @throws SQLException SQL exception
     */
    public void startCheck(final String jobId, final String algorithmType, final Map<String, String> algorithmProps) throws SQLException {
        containerComposer.proxyExecuteWithLog(buildConsistencyCheckDistSQL(jobId, algorithmType, algorithmProps), 0);
    }
    
    private String buildConsistencyCheckDistSQL(final String jobId, final String algorithmType, final Map<String, String> algorithmProps) {
        if (null == algorithmProps || algorithmProps.isEmpty()) {
            return String.format("CHECK %s %s BY TYPE (NAME='%s')", jobTypeName, jobId, algorithmType);
        }
        String sqlTemplate = "CHECK %s %s BY TYPE (NAME='%s', PROPERTIES("
                + algorithmProps.entrySet().stream().map(entry -> String.format("'%s'='%s'", entry.getKey(), entry.getValue())).collect(Collectors.joining(","))
                + "))";
        return String.format(sqlTemplate, jobTypeName, jobId, algorithmType);
    }
    
    /**
     * Verify check.
     *
     * @param jobId job id
     */
    public void verifyCheck(final String jobId) {
        List<Map<String, Object>> checkStatusRecords = Collections.emptyList();
        for (int i = 0; i < 10; i++) {
            checkStatusRecords = queryCheckJobStatus(jobId);
            if (checkStatusRecords.isEmpty()) {
                containerComposer.sleepSeconds(3);
                continue;
            }
            List<String> checkEndTimeList = checkStatusRecords.stream().map(map -> map.get("check_end_time").toString()).filter(each -> !Strings.isNullOrEmpty(each)).toList();
            if (checkEndTimeList.size() == checkStatusRecords.size()) {
                break;
            } else {
                containerComposer.sleepSeconds(3);
            }
        }
        log.info("Verify check, results: {}", checkStatusRecords);
        assertFalse(checkStatusRecords.isEmpty());
        for (Map<String, Object> each : checkStatusRecords) {
            assertThat(each.get("inventory_finished_percentage").toString(), is("100"));
            assertTrue(Boolean.parseBoolean(each.get("result").toString()));
        }
    }
    
    /**
     * Query check job status.
     *
     * @param jobId job id
     * @return check job status
     * @throws RuntimeException if there is underlying SQL exception, e.g. job id not found
     */
    public List<Map<String, Object>> queryCheckJobStatus(final String jobId) {
        return containerComposer.queryForListWithLog(buildShowCheckJobStatusDistSQL(jobId));
    }
    
    private String buildShowCheckJobStatusDistSQL(final String jobId) {
        return String.format("SHOW %s CHECK STATUS %s", jobTypeName, jobId);
    }
    
    /**
     * Drop check.
     *
     * @param jobId job id
     * @throws SQLException SQL exception
     */
    public void dropCheck(final String jobId) throws SQLException {
        containerComposer.proxyExecuteWithLog(String.format("DROP %s CHECK %s", jobTypeName, jobId), 2);
    }
}
