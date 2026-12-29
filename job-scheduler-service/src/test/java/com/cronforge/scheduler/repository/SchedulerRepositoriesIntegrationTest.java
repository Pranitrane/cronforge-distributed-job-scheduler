package com.cronforge.scheduler.repository;

import com.cronforge.scheduler.model.Job;
import com.cronforge.scheduler.model.JobStatus;
import com.cronforge.scheduler.model.JobType;
import com.cronforge.scheduler.model.TaskExecutionHistory;
import com.cronforge.scheduler.model.TaskExecutionHistoryKey;
import com.cronforge.scheduler.model.TaskSchedule;
import com.cronforge.scheduler.model.TaskScheduleKey;
import com.datastax.oss.driver.api.core.uuid.Uuids;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Live Cassandra persistence verification for all three scheduler repositories.
 * Run with: $env:RUN_INTEGRATION_TESTS="true"; .\mvnw.cmd test -Dtest=SchedulerRepositoriesIntegrationTest
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "RUN_INTEGRATION_TESTS", matches = "true")
class SchedulerRepositoriesIntegrationTest {

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private JobClaimRepository jobClaimRepository;

    @Autowired
    private TaskScheduleRepository taskScheduleRepository;

    @Autowired
    private TaskExecutionHistoryRepository historyRepository;

    @Test
    void persistsAndQueriesAllSchedulerTables() {
        UUID jobId = UUID.randomUUID();
        String bucket = "2099-01-01T00:00";
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        Instant scheduledAt = now.plusSeconds(300);

        UUID execId1 = Uuids.timeBased();
        UUID execId2 = Uuids.timeBased();

        Job job = Job.builder()
                .jobId(jobId)
                .name("Integration Test Job")
                .description("Verifies Cassandra repository mapping")
                .jobType(JobType.NOOP)
                .payload("{\"message\":\"test\"}")
                .status(JobStatus.SCHEDULED)
                .scheduledAt(scheduledAt)
                .executionBucket(bucket)
                .maxRetries(3)
                .retryCount(0)
                .createdAt(now)
                .updatedAt(now)
                .build();

        TaskScheduleKey scheduleKey = TaskScheduleKey.builder()
                .executionBucket(bucket)
                .jobId(jobId)
                .build();

        TaskSchedule schedule = TaskSchedule.builder()
                .key(scheduleKey)
                .scheduledAt(scheduledAt)
                .status(JobStatus.SCHEDULED)
                .build();

        TaskExecutionHistoryKey historyKey1 = TaskExecutionHistoryKey.builder()
                .jobId(jobId)
                .executionId(execId1)
                .build();

        TaskExecutionHistoryKey historyKey2 = TaskExecutionHistoryKey.builder()
                .jobId(jobId)
                .executionId(execId2)
                .build();

        TaskExecutionHistory attempt1 = TaskExecutionHistory.builder()
                .key(historyKey1)
                .startedAt(now)
                .completedAt(now.plusSeconds(1))
                .status(JobStatus.FAILED)
                .attemptNumber(1)
                .errorMessage("Simulated failure")
                .build();

        TaskExecutionHistory attempt2 = TaskExecutionHistory.builder()
                .key(historyKey2)
                .startedAt(now.plusSeconds(2))
                .completedAt(now.plusSeconds(3))
                .status(JobStatus.SUCCESS)
                .attemptNumber(2)
                .result("OK")
                .build();

        try {
            // Save and read back Job
            jobRepository.save(job).block();
            Job loadedJob = jobRepository.findById(jobId).block();
            assertThat(loadedJob).isNotNull();
            assertThat(loadedJob.getName()).isEqualTo("Integration Test Job");
            assertThat(loadedJob.getJobType()).isEqualTo(JobType.NOOP);
            assertThat(loadedJob.getStatus()).isEqualTo(JobStatus.SCHEDULED);
            assertThat(loadedJob.getScheduledAt()).isEqualTo(scheduledAt);
            assertThat(loadedJob.getExecutionBucket()).isEqualTo(bucket);

            // Save and read back TaskSchedule by bucket
            taskScheduleRepository.save(schedule).block();
            List<TaskSchedule> dueJobs = taskScheduleRepository.findByKeyExecutionBucket(bucket)
                    .collectList()
                    .block();
            assertThat(dueJobs).isNotNull()
                    .extracting(entry -> entry.getKey().getJobId())
                    .contains(jobId);

            // Save and verify timeuuid DESC ordering + LIMIT in TaskExecutionHistory
            historyRepository.save(attempt1).block();
            historyRepository.save(attempt2).block();

            List<TaskExecutionHistory> latestOne = historyRepository.findLatestByJobId(jobId, 1)
                    .collectList()
                    .block();
            assertThat(latestOne).hasSize(1);
            assertThat(latestOne.get(0).getAttemptNumber()).isEqualTo(2);
            assertThat(latestOne.get(0).getStatus()).isEqualTo(JobStatus.SUCCESS);

            List<TaskExecutionHistory> allAttempts = historyRepository.findByKeyJobId(jobId)
                    .collectList()
                    .block();
            assertThat(allAttempts).hasSize(2);
            assertThat(allAttempts)
                    .extracting(TaskExecutionHistory::getAttemptNumber)
                    .containsExactly(2, 1);

            // Verify non-blocking LWT claim & release chained directly on reactive driver thread
            Boolean firstClaim = jobRepository.findById(jobId)
                    .flatMap(found -> jobClaimRepository.tryClaimForDispatch(found.getJobId(), now.plusSeconds(5)))
                    .block();
            Boolean secondClaim = jobClaimRepository.tryClaimForDispatch(jobId, now.plusSeconds(6)).block();
            Boolean released = jobClaimRepository.releaseClaim(jobId, now.plusSeconds(7)).block();
            Boolean reclaimAfterRelease = jobClaimRepository.tryClaimForDispatch(jobId, now.plusSeconds(8)).block();

            assertThat(firstClaim).isTrue();
            assertThat(secondClaim).isFalse();
            assertThat(released).isTrue();
            assertThat(reclaimAfterRelease).isTrue();
        } finally {
            // Clean up synthetic test records so Cassandra stays clean
            historyRepository.deleteById(historyKey1).block();
            historyRepository.deleteById(historyKey2).block();
            taskScheduleRepository.deleteById(scheduleKey).block();
            jobRepository.deleteById(jobId).block();
        }
    }
}
