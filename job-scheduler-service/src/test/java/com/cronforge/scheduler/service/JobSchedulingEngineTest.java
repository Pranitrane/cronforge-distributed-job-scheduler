package com.cronforge.scheduler.service;

import com.cronforge.scheduler.dto.JobExecutionEvent;
import com.cronforge.scheduler.model.Job;
import com.cronforge.scheduler.model.JobStatus;
import com.cronforge.scheduler.model.JobType;
import com.cronforge.scheduler.model.TaskExecutionHistory;
import com.cronforge.scheduler.model.TaskSchedule;
import com.cronforge.scheduler.model.TaskScheduleKey;
import com.cronforge.scheduler.producer.JobEventProducer;
import com.cronforge.scheduler.repository.JobClaimRepository;
import com.cronforge.scheduler.repository.JobRepository;
import com.cronforge.scheduler.repository.TaskExecutionHistoryRepository;
import com.cronforge.scheduler.repository.TaskScheduleRepository;
import com.cronforge.scheduler.util.ExecutionBucketUtil;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.support.SendResult;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JobSchedulingEngineTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-29T14:05:30Z");

    @Mock
    private JobRepository jobRepository;

    @Mock
    private JobClaimRepository jobClaimRepository;

    @Mock
    private TaskScheduleRepository taskScheduleRepository;

    @Mock
    private TaskExecutionHistoryRepository historyRepository;

    @Mock
    private JobEventProducer eventProducer;

    private JobSchedulingEngine engine;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        engine = new JobSchedulingEngine(
                jobRepository,
                jobClaimRepository,
                taskScheduleRepository,
                historyRepository,
                eventProducer,
                2,
                fixedClock
        );
        lenient().when(taskScheduleRepository.findByKeyExecutionBucket(anyString())).thenReturn(Flux.empty());
    }

    @Test
    void claimsDispatchesDueJobWritesHistoryAndDeletesBucketRow() {
        UUID jobId = UUID.randomUUID();
        Instant scheduledAt = Instant.parse("2026-12-29T14:05:00Z");
        String bucket = ExecutionBucketUtil.toBucket(scheduledAt);
        TaskScheduleKey key = new TaskScheduleKey(bucket, jobId);
        TaskSchedule entry = new TaskSchedule(key, scheduledAt, JobStatus.SCHEDULED);
        Job job = sampleJob(jobId, JobStatus.SCHEDULED, scheduledAt, bucket);

        when(taskScheduleRepository.findByKeyExecutionBucket(bucket)).thenReturn(Flux.just(entry));
        when(jobRepository.findById(jobId)).thenReturn(Mono.just(job));
        when(jobClaimRepository.tryClaimForDispatch(jobId, FIXED_NOW)).thenReturn(Mono.just(true));
        when(eventProducer.publish(any(JobExecutionEvent.class))).thenReturn(Mono.just(fakeSendResult(jobId)));
        when(historyRepository.save(any(TaskExecutionHistory.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(taskScheduleRepository.deleteById(key)).thenReturn(Mono.empty());

        int dispatched = engine.pollAndDispatchDueJobs();

        assertThat(dispatched).isEqualTo(1);
        verify(jobClaimRepository).tryClaimForDispatch(jobId, FIXED_NOW);
        verify(jobClaimRepository, never()).releaseClaim(any(), any());

        ArgumentCaptor<JobExecutionEvent> eventCaptor = ArgumentCaptor.forClass(JobExecutionEvent.class);
        verify(eventProducer).publish(eventCaptor.capture());
        assertThat(eventCaptor.getValue().jobId()).isEqualTo(jobId);
        assertThat(eventCaptor.getValue().attemptNumber()).isEqualTo(1);
        assertThat(eventCaptor.getValue().eventType()).isEqualTo(JobExecutionEvent.EVENT_TYPE_EXECUTION_REQUESTED);

        ArgumentCaptor<TaskExecutionHistory> historyCaptor = ArgumentCaptor.forClass(TaskExecutionHistory.class);
        verify(historyRepository).save(historyCaptor.capture());
        assertThat(historyCaptor.getValue().getKey().getExecutionId()).isEqualTo(eventCaptor.getValue().executionId());
        assertThat(historyCaptor.getValue().getStatus()).isEqualTo(JobStatus.QUEUED);

        verify(taskScheduleRepository).deleteById(key);
    }

    @Test
    void skipsDispatchWhenAnotherReplicaWinsLwtClaim() {
        UUID jobId = UUID.randomUUID();
        Instant scheduledAt = Instant.parse("2026-12-29T14:05:00Z");
        String bucket = ExecutionBucketUtil.toBucket(scheduledAt);
        TaskScheduleKey key = new TaskScheduleKey(bucket, jobId);
        TaskSchedule entry = new TaskSchedule(key, scheduledAt, JobStatus.SCHEDULED);
        Job job = sampleJob(jobId, JobStatus.SCHEDULED, scheduledAt, bucket);

        when(taskScheduleRepository.findByKeyExecutionBucket(bucket)).thenReturn(Flux.just(entry));
        when(jobRepository.findById(jobId)).thenReturn(Mono.just(job));
        when(jobClaimRepository.tryClaimForDispatch(jobId, FIXED_NOW)).thenReturn(Mono.just(false));

        assertThat(engine.pollAndDispatchDueJobs()).isZero();
        verify(eventProducer, never()).publish(any());
        verify(historyRepository, never()).save(any());
        verify(taskScheduleRepository, never()).deleteById(any(TaskScheduleKey.class));
    }

    @Test
    void catchesUpMissedBucketWithinLookbackWindow() {
        UUID jobId = UUID.randomUUID();
        Instant missedTime = Instant.parse("2026-12-29T14:03:10Z");
        String missedBucket = ExecutionBucketUtil.toBucket(missedTime);
        TaskScheduleKey key = new TaskScheduleKey(missedBucket, jobId);
        TaskSchedule entry = new TaskSchedule(key, missedTime, JobStatus.SCHEDULED);
        Job job = sampleJob(jobId, JobStatus.SCHEDULED, missedTime, missedBucket);

        when(taskScheduleRepository.findByKeyExecutionBucket(missedBucket)).thenReturn(Flux.just(entry));
        when(jobRepository.findById(jobId)).thenReturn(Mono.just(job));
        when(jobClaimRepository.tryClaimForDispatch(jobId, FIXED_NOW)).thenReturn(Mono.just(true));
        when(eventProducer.publish(any(JobExecutionEvent.class))).thenReturn(Mono.just(fakeSendResult(jobId)));
        when(historyRepository.save(any(TaskExecutionHistory.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(taskScheduleRepository.deleteById(key)).thenReturn(Mono.empty());

        assertThat(engine.pollAndDispatchDueJobs()).isEqualTo(1);
    }

    @Test
    void skipsJobScheduledLaterInCurrentMinute() {
        UUID jobId = UUID.randomUUID();
        Instant laterSameMinute = Instant.parse("2026-12-29T14:05:50Z");
        String bucket = ExecutionBucketUtil.toBucket(laterSameMinute);
        TaskSchedule entry = new TaskSchedule(new TaskScheduleKey(bucket, jobId), laterSameMinute, JobStatus.SCHEDULED);

        when(taskScheduleRepository.findByKeyExecutionBucket(bucket)).thenReturn(Flux.just(entry));

        assertThat(engine.pollAndDispatchDueJobs()).isZero();
        verify(jobClaimRepository, never()).tryClaimForDispatch(any(), any());
        verify(eventProducer, never()).publish(any());
        verify(taskScheduleRepository, never()).deleteById(any(TaskScheduleKey.class));
    }

    @Test
    void cleansUpStaleEntryWithoutPublishingWhenJobIsPaused() {
        UUID jobId = UUID.randomUUID();
        Instant scheduledAt = Instant.parse("2026-12-29T14:05:00Z");
        String bucket = ExecutionBucketUtil.toBucket(scheduledAt);
        TaskScheduleKey key = new TaskScheduleKey(bucket, jobId);
        TaskSchedule entry = new TaskSchedule(key, scheduledAt, JobStatus.SCHEDULED);
        Job pausedJob = sampleJob(jobId, JobStatus.PAUSED, scheduledAt, bucket);

        when(taskScheduleRepository.findByKeyExecutionBucket(bucket)).thenReturn(Flux.just(entry));
        when(jobRepository.findById(jobId)).thenReturn(Mono.just(pausedJob));
        when(taskScheduleRepository.deleteById(key)).thenReturn(Mono.empty());

        assertThat(engine.pollAndDispatchDueJobs()).isZero();
        verify(jobClaimRepository, never()).tryClaimForDispatch(any(), any());
        verify(eventProducer, never()).publish(any());
        verify(taskScheduleRepository).deleteById(key);
    }

    @Test
    void releasesClaimWhenKafkaPublishFails() {
        UUID jobId = UUID.randomUUID();
        Instant scheduledAt = Instant.parse("2026-12-29T14:05:00Z");
        String bucket = ExecutionBucketUtil.toBucket(scheduledAt);
        TaskScheduleKey key = new TaskScheduleKey(bucket, jobId);
        TaskSchedule entry = new TaskSchedule(key, scheduledAt, JobStatus.SCHEDULED);
        Job job = sampleJob(jobId, JobStatus.SCHEDULED, scheduledAt, bucket);

        when(taskScheduleRepository.findByKeyExecutionBucket(bucket)).thenReturn(Flux.just(entry));
        when(jobRepository.findById(jobId)).thenReturn(Mono.just(job));
        when(jobClaimRepository.tryClaimForDispatch(jobId, FIXED_NOW)).thenReturn(Mono.just(true));
        when(eventProducer.publish(any(JobExecutionEvent.class)))
                .thenReturn(Mono.error(new RuntimeException("Kafka down")));
        when(jobClaimRepository.releaseClaim(jobId, FIXED_NOW)).thenReturn(Mono.just(true));

        assertThat(engine.pollAndDispatchDueJobs()).isZero();
        verify(jobClaimRepository).releaseClaim(jobId, FIXED_NOW);
        verify(historyRepository, never()).save(any());
        verify(taskScheduleRepository, never()).deleteById(any(TaskScheduleKey.class));
    }

    private Job sampleJob(UUID jobId, JobStatus status, Instant scheduledAt, String bucket) {
        return Job.builder()
                .jobId(jobId)
                .name("Scheduled Task")
                .jobType(JobType.NOOP)
                .payload("{\"ping\":true}")
                .status(status)
                .scheduledAt(scheduledAt)
                .executionBucket(bucket)
                .maxRetries(3)
                .retryCount(0)
                .createdAt(scheduledAt.minusSeconds(120))
                .updatedAt(scheduledAt.minusSeconds(120))
                .build();
    }

    private SendResult<String, String> fakeSendResult(UUID jobId) {
        ProducerRecord<String, String> record = new ProducerRecord<>("job-execution-topic", jobId.toString(), "{}");
        RecordMetadata metadata = new RecordMetadata(new TopicPartition("job-execution-topic", 0), 0L, 1, 0L, 0, 0);
        return new SendResult<>(record, metadata);
    }
}
