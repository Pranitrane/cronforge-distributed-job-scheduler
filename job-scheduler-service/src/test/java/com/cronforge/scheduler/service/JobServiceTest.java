package com.cronforge.scheduler.service;

import com.cronforge.scheduler.dto.CreateJobRequest;
import com.cronforge.scheduler.dto.JobExecutionHistoryResponse;
import com.cronforge.scheduler.dto.JobResponse;
import com.cronforge.scheduler.dto.UpdateJobRequest;
import com.cronforge.scheduler.exception.ForbiddenJobAccessException;
import com.cronforge.scheduler.exception.InvalidJobStateException;
import com.cronforge.scheduler.exception.JobNotFoundException;
import com.cronforge.scheduler.model.Job;
import com.cronforge.scheduler.model.JobByUser;
import com.cronforge.scheduler.model.JobByUserKey;
import com.cronforge.scheduler.model.JobStatus;
import com.cronforge.scheduler.model.JobType;
import com.cronforge.scheduler.model.TaskExecutionHistory;
import com.cronforge.scheduler.model.TaskExecutionHistoryKey;
import com.cronforge.scheduler.model.TaskSchedule;
import com.cronforge.scheduler.model.TaskScheduleKey;
import com.cronforge.scheduler.repository.JobByUserRepository;
import com.cronforge.scheduler.repository.JobRepository;
import com.cronforge.scheduler.repository.TaskExecutionHistoryRepository;
import com.cronforge.scheduler.repository.TaskScheduleRepository;
import com.cronforge.scheduler.util.ExecutionBucketUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JobServiceTest {

    @Mock
    private JobRepository jobRepository;

    @Mock
    private JobByUserRepository jobByUserRepository;

    @Mock
    private TaskScheduleRepository taskScheduleRepository;

    @Mock
    private TaskExecutionHistoryRepository historyRepository;

    private JobService jobService;

    @BeforeEach
    void setUp() {
        jobService = new JobService(jobRepository, jobByUserRepository, taskScheduleRepository, historyRepository);
    }

    @Test
    void createJobPersistsJobAndScheduleBucketWithDefaultRetries() {
        Instant scheduledAt = Instant.now().plus(10, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        CreateJobRequest request = new CreateJobRequest(
                "  Daily Report  ",
                "Generates daily report",
                JobType.HTTP,
                "{\"url\":\"https://example.com\"}",
                scheduledAt,
                null
        );

        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(taskScheduleRepository.save(any(TaskSchedule.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));

        JobResponse response = jobService.createJob(request).block();

        assertThat(response).isNotNull();
        assertThat(response.name()).isEqualTo("Daily Report");
        assertThat(response.status()).isEqualTo(JobStatus.SCHEDULED);
        assertThat(response.maxRetries()).isEqualTo(3);
        assertThat(response.retryCount()).isZero();
        assertThat(response.executionBucket()).isEqualTo(ExecutionBucketUtil.toBucket(scheduledAt));

        ArgumentCaptor<TaskSchedule> scheduleCaptor = ArgumentCaptor.forClass(TaskSchedule.class);
        verify(taskScheduleRepository).save(scheduleCaptor.capture());
        assertThat(scheduleCaptor.getValue().getKey().getJobId()).isEqualTo(response.jobId());
        assertThat(scheduleCaptor.getValue().getKey().getExecutionBucket()).isEqualTo(response.executionBucket());
    }

    @Test
    void getJobThrowsNotFoundWhenMissing() {
        UUID missingId = UUID.randomUUID();
        when(jobRepository.findById(missingId)).thenReturn(Mono.empty());

        assertThatThrownBy(() -> jobService.getJob(missingId).block())
                .isInstanceOf(JobNotFoundException.class);
    }

    @Test
    void updateJobReschedulingAcrossBucketsMovesScheduleEntry() {
        UUID jobId = UUID.randomUUID();
        Instant oldTime = Instant.now().plus(10, ChronoUnit.MINUTES);
        Instant newTime = Instant.now().plus(30, ChronoUnit.MINUTES);
        String oldBucket = ExecutionBucketUtil.toBucket(oldTime);
        String newBucket = ExecutionBucketUtil.toBucket(newTime);

        Job existing = sampleJob(jobId, JobStatus.SCHEDULED, oldTime, oldBucket);
        when(jobRepository.findById(jobId)).thenReturn(Mono.just(existing));
        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(taskScheduleRepository.save(any(TaskSchedule.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(taskScheduleRepository.deleteById(any(TaskScheduleKey.class))).thenReturn(Mono.empty());

        JobResponse updated = jobService.updateJob(
                jobId,
                new UpdateJobRequest("Renamed", null, null, newTime, 5)
        ).block();

        assertThat(updated).isNotNull();
        assertThat(updated.name()).isEqualTo("Renamed");
        assertThat(updated.maxRetries()).isEqualTo(5);
        assertThat(updated.executionBucket()).isEqualTo(newBucket);

        verify(taskScheduleRepository).save(any(TaskSchedule.class));
        verify(taskScheduleRepository).deleteById(new TaskScheduleKey(oldBucket, jobId));
    }

    @Test
    void pauseJobRemovesScheduleEntry() {
        UUID jobId = UUID.randomUUID();
        Instant scheduledAt = Instant.now().plus(10, ChronoUnit.MINUTES);
        String bucket = ExecutionBucketUtil.toBucket(scheduledAt);
        Job existing = sampleJob(jobId, JobStatus.SCHEDULED, scheduledAt, bucket);

        when(jobRepository.findById(jobId)).thenReturn(Mono.just(existing));
        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(taskScheduleRepository.deleteById(any(TaskScheduleKey.class))).thenReturn(Mono.empty());

        JobResponse paused = jobService.pauseJob(jobId).block();

        assertThat(paused).isNotNull();
        assertThat(paused.status()).isEqualTo(JobStatus.PAUSED);
        verify(taskScheduleRepository).deleteById(new TaskScheduleKey(bucket, jobId));
    }

    @Test
    void resumeJobRejectsPastScheduledTime() {
        UUID jobId = UUID.randomUUID();
        Instant pastTime = Instant.now().minus(5, ChronoUnit.MINUTES);
        Job paused = sampleJob(jobId, JobStatus.PAUSED, pastTime, ExecutionBucketUtil.toBucket(pastTime));

        when(jobRepository.findById(jobId)).thenReturn(Mono.just(paused));

        assertThatThrownBy(() -> jobService.resumeJob(jobId).block())
                .isInstanceOf(InvalidJobStateException.class)
                .hasMessageContaining("past");
        verify(taskScheduleRepository, never()).save(any());
    }

    @Test
    void resumeJobRestoresScheduleEntryForFuturePausedJob() {
        UUID jobId = UUID.randomUUID();
        Instant futureTime = Instant.now().plus(15, ChronoUnit.MINUTES);
        String bucket = ExecutionBucketUtil.toBucket(futureTime);
        Job paused = sampleJob(jobId, JobStatus.PAUSED, futureTime, bucket);

        when(jobRepository.findById(jobId)).thenReturn(Mono.just(paused));
        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(taskScheduleRepository.save(any(TaskSchedule.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));

        JobResponse resumed = jobService.resumeJob(jobId).block();

        assertThat(resumed).isNotNull();
        assertThat(resumed.status()).isEqualTo(JobStatus.SCHEDULED);
        verify(taskScheduleRepository).save(any(TaskSchedule.class));
    }

    @Test
    void cancelJobRejectsRunningJob() {
        UUID jobId = UUID.randomUUID();
        Instant now = Instant.now();
        Job running = sampleJob(jobId, JobStatus.RUNNING, now, ExecutionBucketUtil.toBucket(now));

        when(jobRepository.findById(jobId)).thenReturn(Mono.just(running));

        assertThatThrownBy(() -> jobService.cancelJob(jobId).block())
                .isInstanceOf(InvalidJobStateException.class);
        verify(jobRepository, never()).save(any());
    }

    @Test
    void cancelJobSoftCancelsAndDeletesScheduleEntry() {
        UUID jobId = UUID.randomUUID();
        Instant futureTime = Instant.now().plus(15, ChronoUnit.MINUTES);
        String bucket = ExecutionBucketUtil.toBucket(futureTime);
        Job scheduled = sampleJob(jobId, JobStatus.SCHEDULED, futureTime, bucket);

        when(jobRepository.findById(jobId)).thenReturn(Mono.just(scheduled));
        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(taskScheduleRepository.deleteById(any(TaskScheduleKey.class))).thenReturn(Mono.empty());

        JobResponse cancelled = jobService.cancelJob(jobId).block();

        assertThat(cancelled).isNotNull();
        assertThat(cancelled.status()).isEqualTo(JobStatus.CANCELLED);
        verify(taskScheduleRepository).deleteById(new TaskScheduleKey(bucket, jobId));
    }

    @Test
    void getExecutionHistoryValidatesLimitAndReturnsMappedRecords() {
        UUID jobId = UUID.randomUUID();
        UUID execId = UUID.randomUUID();
        Instant now = Instant.now();
        Job job = sampleJob(jobId, JobStatus.SUCCESS, now, ExecutionBucketUtil.toBucket(now));
        TaskExecutionHistory entry = TaskExecutionHistory.builder()
                .key(new TaskExecutionHistoryKey(jobId, execId))
                .startedAt(now)
                .completedAt(now.plusSeconds(1))
                .status(JobStatus.SUCCESS)
                .attemptNumber(1)
                .result("OK")
                .build();

        when(jobRepository.findById(jobId)).thenReturn(Mono.just(job));
        when(historyRepository.findLatestByJobId(jobId, 10)).thenReturn(Flux.just(entry));

        List<JobExecutionHistoryResponse> history = jobService.getExecutionHistory(jobId, 10).collectList().block();
        assertThat(history).hasSize(1);
        assertThat(history.get(0).executionId()).isEqualTo(execId);
        assertThat(history.get(0).result()).isEqualTo("OK");

        assertThatThrownBy(() -> jobService.getExecutionHistory(jobId, 0).collectList().block())
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void createAndListJobsByUserAndEnforceOwnership() {
        UUID ownerId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        Instant scheduledAt = Instant.now().plus(10, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);

        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(taskScheduleRepository.save(any(TaskSchedule.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(jobByUserRepository.save(any(JobByUser.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));

        JobResponse created = jobService.createJob(ownerId, new CreateJobRequest(
                "Owned Job", "Test", JobType.NOOP, null, scheduledAt, 2)).block();

        assertThat(created).isNotNull();
        assertThat(created.userId()).isEqualTo(ownerId);
        verify(jobByUserRepository).save(any(JobByUser.class));

        Job stored = sampleJob(created.jobId(), JobStatus.SCHEDULED, scheduledAt, created.executionBucket());
        stored.setUserId(ownerId);
        when(jobRepository.findById(created.jobId())).thenReturn(Mono.just(stored));
        when(jobByUserRepository.findLatestByUserId(ownerId, 20))
                .thenReturn(Flux.just(new JobByUser(new JobByUserKey(ownerId, created.createdAt(), created.jobId()))));

        List<JobResponse> listed = jobService.listUserJobs(ownerId, 20).collectList().block();
        assertThat(listed).hasSize(1);
        assertThat(listed.get(0).jobId()).isEqualTo(created.jobId());

        assertThatThrownBy(() -> jobService.getJob(otherUserId, created.jobId()).block())
                .isInstanceOf(ForbiddenJobAccessException.class);
    }

    private Job sampleJob(UUID jobId, JobStatus status, Instant scheduledAt, String bucket) {
        return Job.builder()
                .jobId(jobId)
                .name("Sample")
                .jobType(JobType.NOOP)
                .status(status)
                .scheduledAt(scheduledAt)
                .executionBucket(bucket)
                .maxRetries(3)
                .retryCount(0)
                .createdAt(scheduledAt.minusSeconds(60))
                .updatedAt(scheduledAt.minusSeconds(60))
                .build();
    }
}
