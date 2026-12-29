package com.cronforge.executor.service;

import com.cronforge.executor.dto.DeadLetterEvent;
import com.cronforge.executor.dto.JobExecutionEvent;
import com.cronforge.executor.handler.JobHandler;
import com.cronforge.executor.handler.JobHandlerRegistry;
import com.cronforge.executor.model.Job;
import com.cronforge.executor.model.JobStatus;
import com.cronforge.executor.model.JobType;
import com.cronforge.executor.model.ScheduleType;
import com.cronforge.executor.model.TaskExecutionHistory;
import com.cronforge.executor.model.TaskExecutionHistoryKey;
import com.cronforge.executor.model.TaskSchedule;
import com.cronforge.executor.producer.DeadLetterProducer;
import com.cronforge.executor.repository.JobRepository;
import com.cronforge.executor.repository.TaskExecutionHistoryRepository;
import com.cronforge.executor.repository.TaskScheduleRepository;
import com.cronforge.executor.util.ExecutionBucketUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JobExecutionServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-29T18:00:00Z");

    @Mock
    private JobRepository jobRepository;

    @Mock
    private TaskScheduleRepository taskScheduleRepository;

    @Mock
    private TaskExecutionHistoryRepository historyRepository;

    @Mock
    private JobHandlerRegistry handlerRegistry;

    @Mock
    private JobHandler handler;

    @Mock
    private DeadLetterProducer deadLetterProducer;

    private JobExecutionService service;

    @BeforeEach
    void setUp() {
        service = new JobExecutionService(
                jobRepository,
                taskScheduleRepository,
                historyRepository,
                handlerRegistry,
                deadLetterProducer,
                "job-execution-topic",
                30L,
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC)
        );
    }

    @Test
    void executesQueuedJobAndMarksSuccess() {
        UUID jobId = UUID.randomUUID();
        UUID execId = UUID.randomUUID();
        Job job = sampleJob(jobId, JobStatus.QUEUED, 3, 0);
        JobExecutionEvent event = sampleEvent(jobId, execId, 1, 3);
        TaskExecutionHistoryKey key = new TaskExecutionHistoryKey(jobId, execId);
        TaskExecutionHistory queuedHistory = TaskExecutionHistory.builder()
                .key(key)
                .status(JobStatus.QUEUED)
                .attemptNumber(1)
                .build();

        when(jobRepository.findById(jobId)).thenReturn(Mono.just(job));
        when(historyRepository.findById(key)).thenReturn(Mono.just(queuedHistory));
        when(historyRepository.save(any(TaskExecutionHistory.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(handlerRegistry.getHandler(JobType.NOOP)).thenReturn(handler);
        when(handler.execute(event)).thenReturn(Mono.just("NOOP executed successfully"));

        service.execute(event).block();

        ArgumentCaptor<Job> jobCaptor = ArgumentCaptor.forClass(Job.class);
        verify(jobRepository, times(2)).save(jobCaptor.capture());
        assertThat(jobCaptor.getValue().getStatus()).isEqualTo(JobStatus.SUCCESS);

        ArgumentCaptor<TaskExecutionHistory> historyCaptor = ArgumentCaptor.forClass(TaskExecutionHistory.class);
        verify(historyRepository, times(2)).save(historyCaptor.capture());
        assertThat(historyCaptor.getValue().getStatus()).isEqualTo(JobStatus.SUCCESS);
        assertThat(historyCaptor.getValue().getResult()).isEqualTo("NOOP executed successfully");
        verify(taskScheduleRepository, never()).save(any());
    }

    @Test
    void skipsDuplicateDeliveryWhenAttemptAlreadySucceeded() {
        UUID jobId = UUID.randomUUID();
        UUID execId = UUID.randomUUID();
        Job job = sampleJob(jobId, JobStatus.QUEUED, 3, 0);
        TaskExecutionHistoryKey key = new TaskExecutionHistoryKey(jobId, execId);
        TaskExecutionHistory doneHistory = TaskExecutionHistory.builder()
                .key(key)
                .status(JobStatus.SUCCESS)
                .attemptNumber(1)
                .build();

        when(jobRepository.findById(jobId)).thenReturn(Mono.just(job));
        when(historyRepository.findById(key)).thenReturn(Mono.just(doneHistory));

        service.execute(sampleEvent(jobId, execId, 1, 3)).block();

        verify(handlerRegistry, never()).getHandler(any());
        verify(jobRepository, never()).save(any());
    }

    @Test
    void schedulesExponentialBackoffRetryWhenRetriesRemain() {
        UUID jobId = UUID.randomUUID();
        UUID execId = UUID.randomUUID();
        Job job = sampleJob(jobId, JobStatus.QUEUED, 3, 1);
        JobExecutionEvent event = sampleEvent(jobId, execId, 2, 3);
        TaskExecutionHistoryKey key = new TaskExecutionHistoryKey(jobId, execId);

        when(jobRepository.findById(jobId)).thenReturn(Mono.just(job));
        when(historyRepository.findById(key)).thenReturn(Mono.empty());
        when(historyRepository.save(any(TaskExecutionHistory.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(taskScheduleRepository.save(any(TaskSchedule.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(handlerRegistry.getHandler(JobType.NOOP)).thenReturn(handler);
        when(handler.execute(event)).thenReturn(Mono.error(new RuntimeException("Upstream 503")));

        service.execute(event).block();

        // Attempt 2 backoff = 30s * 2^(2-1) = 60s -> 18:01:00Z
        Instant expectedRetryAt = FIXED_NOW.plusSeconds(60);
        String expectedBucket = ExecutionBucketUtil.toBucket(expectedRetryAt);

        ArgumentCaptor<Job> jobCaptor = ArgumentCaptor.forClass(Job.class);
        verify(jobRepository, times(2)).save(jobCaptor.capture());
        Job savedJob = jobCaptor.getValue();
        assertThat(savedJob.getStatus()).isEqualTo(JobStatus.SCHEDULED);
        assertThat(savedJob.getRetryCount()).isEqualTo(2);
        assertThat(savedJob.getScheduledAt()).isEqualTo(expectedRetryAt);
        assertThat(savedJob.getExecutionBucket()).isEqualTo(expectedBucket);

        ArgumentCaptor<TaskSchedule> scheduleCaptor = ArgumentCaptor.forClass(TaskSchedule.class);
        verify(taskScheduleRepository).save(scheduleCaptor.capture());
        assertThat(scheduleCaptor.getValue().getKey().getExecutionBucket()).isEqualTo(expectedBucket);
        assertThat(scheduleCaptor.getValue().getStatus()).isEqualTo(JobStatus.SCHEDULED);

        ArgumentCaptor<TaskExecutionHistory> historyCaptor = ArgumentCaptor.forClass(TaskExecutionHistory.class);
        verify(historyRepository, times(2)).save(historyCaptor.capture());
        assertThat(historyCaptor.getValue().getStatus()).isEqualTo(JobStatus.RETRY_PENDING);
        assertThat(historyCaptor.getValue().getErrorMessage()).isEqualTo("Upstream 503");
    }

    @Test
    void marksJobFailedPermanentlyWhenRetriesExhausted() {
        UUID jobId = UUID.randomUUID();
        UUID execId = UUID.randomUUID();
        Job job = sampleJob(jobId, JobStatus.QUEUED, 2, 2);
        JobExecutionEvent event = sampleEvent(jobId, execId, 3, 2);
        TaskExecutionHistoryKey key = new TaskExecutionHistoryKey(jobId, execId);

        when(jobRepository.findById(jobId)).thenReturn(Mono.just(job));
        when(historyRepository.findById(key)).thenReturn(Mono.empty());
        when(historyRepository.save(any(TaskExecutionHistory.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(handlerRegistry.getHandler(JobType.NOOP)).thenReturn(handler);
        when(handler.execute(event)).thenReturn(Mono.error(new RuntimeException("Permanent error")));
        when(deadLetterProducer.publish(any(DeadLetterEvent.class))).thenReturn(Mono.empty());

        service.execute(event).block();

        ArgumentCaptor<Job> jobCaptor = ArgumentCaptor.forClass(Job.class);
        verify(jobRepository, times(2)).save(jobCaptor.capture());
        assertThat(jobCaptor.getValue().getStatus()).isEqualTo(JobStatus.FAILED);

        ArgumentCaptor<TaskExecutionHistory> historyCaptor = ArgumentCaptor.forClass(TaskExecutionHistory.class);
        verify(historyRepository, times(2)).save(historyCaptor.capture());
        assertThat(historyCaptor.getValue().getStatus()).isEqualTo(JobStatus.FAILED);

        ArgumentCaptor<DeadLetterEvent> dlqCaptor = ArgumentCaptor.forClass(DeadLetterEvent.class);
        verify(deadLetterProducer).publish(dlqCaptor.capture());
        assertThat(dlqCaptor.getValue().reason()).isEqualTo(DeadLetterEvent.REASON_RETRIES_EXHAUSTED);
        assertThat(dlqCaptor.getValue().jobId()).isEqualTo(jobId);
        assertThat(dlqCaptor.getValue().errorMessage()).isEqualTo("Permanent error");
        verify(taskScheduleRepository, never()).save(any());
    }

    @Test
    void reschedulesRecurringFixedIntervalJobAfterSuccessAndResetsRetryCount() {
        UUID jobId = UUID.randomUUID();
        UUID execId = UUID.randomUUID();
        Job job = Job.builder()
                .jobId(jobId)
                .name("Recurring Job")
                .jobType(JobType.NOOP)
                .status(JobStatus.QUEUED)
                .scheduleType(ScheduleType.RECURRING_FIXED_INTERVAL)
                .intervalSeconds(60)
                .timezone("UTC")
                .scheduledAt(FIXED_NOW)
                .executionBucket(ExecutionBucketUtil.toBucket(FIXED_NOW))
                .maxRetries(3)
                .retryCount(2)
                .createdAt(FIXED_NOW.minusSeconds(120))
                .updatedAt(FIXED_NOW.minusSeconds(60))
                .build();
        JobExecutionEvent event = sampleEvent(jobId, execId, 3, 3);
        TaskExecutionHistoryKey key = new TaskExecutionHistoryKey(jobId, execId);

        when(jobRepository.findById(jobId)).thenReturn(Mono.just(job));
        when(historyRepository.findById(key)).thenReturn(Mono.empty());
        when(historyRepository.save(any(TaskExecutionHistory.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(taskScheduleRepository.save(any(TaskSchedule.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(handlerRegistry.getHandler(JobType.NOOP)).thenReturn(handler);
        when(handler.execute(event)).thenReturn(Mono.just("NOOP executed successfully"));

        service.execute(event).block();

        Instant expectedNext = FIXED_NOW.plusSeconds(60);
        String expectedBucket = ExecutionBucketUtil.toBucket(expectedNext);

        ArgumentCaptor<Job> jobCaptor = ArgumentCaptor.forClass(Job.class);
        verify(jobRepository, times(2)).save(jobCaptor.capture());
        Job savedJob = jobCaptor.getValue();
        assertThat(savedJob.getStatus()).isEqualTo(JobStatus.SCHEDULED);
        assertThat(savedJob.getRetryCount()).isZero();
        assertThat(savedJob.getScheduledAt()).isEqualTo(expectedNext);
        assertThat(savedJob.getExecutionBucket()).isEqualTo(expectedBucket);

        ArgumentCaptor<TaskSchedule> scheduleCaptor = ArgumentCaptor.forClass(TaskSchedule.class);
        verify(taskScheduleRepository).save(scheduleCaptor.capture());
        assertThat(scheduleCaptor.getValue().getKey().getExecutionBucket()).isEqualTo(expectedBucket);
    }

    private Job sampleJob(UUID jobId, JobStatus status, int maxRetries, int retryCount) {
        return Job.builder()
                .jobId(jobId)
                .name("Executor Job")
                .jobType(JobType.NOOP)
                .status(status)
                .scheduledAt(FIXED_NOW)
                .executionBucket(ExecutionBucketUtil.toBucket(FIXED_NOW))
                .maxRetries(maxRetries)
                .retryCount(retryCount)
                .createdAt(FIXED_NOW.minusSeconds(60))
                .updatedAt(FIXED_NOW.minusSeconds(60))
                .build();
    }

    private JobExecutionEvent sampleEvent(UUID jobId, UUID execId, int attempt, int maxRetries) {
        return new JobExecutionEvent(
                UUID.randomUUID(),
                jobId,
                execId,
                JobType.NOOP,
                "{\"ok\":true}",
                attempt,
                maxRetries,
                FIXED_NOW,
                FIXED_NOW,
                JobExecutionEvent.EVENT_TYPE_EXECUTION_REQUESTED
        );
    }
}
