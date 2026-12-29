package com.cronforge.executor.service;

import com.cronforge.executor.dto.DeadLetterEvent;
import com.cronforge.executor.dto.JobExecutionEvent;
import com.cronforge.executor.handler.JobHandlerRegistry;
import com.cronforge.executor.model.Job;
import com.cronforge.executor.model.JobStatus;
import com.cronforge.executor.model.TaskExecutionHistory;
import com.cronforge.executor.model.TaskExecutionHistoryKey;
import com.cronforge.executor.model.TaskSchedule;
import com.cronforge.executor.model.TaskScheduleKey;
import com.cronforge.executor.producer.DeadLetterProducer;
import com.cronforge.executor.repository.JobRepository;
import com.cronforge.executor.repository.TaskExecutionHistoryRepository;
import com.cronforge.executor.repository.TaskScheduleRepository;
import com.cronforge.executor.util.ExecutionBucketUtil;
import com.cronforge.executor.util.NextRunCalculator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/**
 * Executes dispatched job events idempotently, updates job and execution history state,
 * schedules exponential-backoff retries, and routes permanently failed jobs to the DLQ.
 */
@Slf4j
@Service
public class JobExecutionService {

    private static final long MAX_RETRY_DELAY_SECONDS = 3600L;
    private static final int MAX_ERROR_LENGTH = 1000;

    private static final Set<JobStatus> SKIPPABLE_JOB_STATUSES =
            EnumSet.of(JobStatus.CANCELLED, JobStatus.PAUSED, JobStatus.SUCCESS, JobStatus.FAILED);

    private static final Set<JobStatus> ALREADY_HANDLED_ATTEMPT_STATUSES =
            EnumSet.of(JobStatus.RUNNING, JobStatus.SUCCESS, JobStatus.FAILED, JobStatus.RETRY_PENDING);

    private final JobRepository jobRepository;
    private final TaskScheduleRepository taskScheduleRepository;
    private final TaskExecutionHistoryRepository historyRepository;
    private final JobHandlerRegistry handlerRegistry;
    private final DeadLetterProducer deadLetterProducer;
    private final String sourceTopic;
    private final long baseRetryDelaySeconds;
    private final Clock clock;

    @Autowired
    public JobExecutionService(
            JobRepository jobRepository,
            TaskScheduleRepository taskScheduleRepository,
            TaskExecutionHistoryRepository historyRepository,
            JobHandlerRegistry handlerRegistry,
            DeadLetterProducer deadLetterProducer,
            @Value("${cronforge.kafka.job-execution-topic:job-execution-topic}") String sourceTopic,
            @Value("${cronforge.executor.base-retry-delay-seconds:30}") long baseRetryDelaySeconds) {
        this(jobRepository, taskScheduleRepository, historyRepository, handlerRegistry,
                deadLetterProducer, sourceTopic, baseRetryDelaySeconds, Clock.systemUTC());
    }

    JobExecutionService(
            JobRepository jobRepository,
            TaskScheduleRepository taskScheduleRepository,
            TaskExecutionHistoryRepository historyRepository,
            JobHandlerRegistry handlerRegistry,
            DeadLetterProducer deadLetterProducer,
            String sourceTopic,
            long baseRetryDelaySeconds,
            Clock clock) {
        this.jobRepository = jobRepository;
        this.taskScheduleRepository = taskScheduleRepository;
        this.historyRepository = historyRepository;
        this.handlerRegistry = handlerRegistry;
        this.deadLetterProducer = deadLetterProducer;
        this.sourceTopic = sourceTopic;
        this.baseRetryDelaySeconds = Math.max(1L, baseRetryDelaySeconds);
        this.clock = clock;
    }

    public Mono<Void> execute(JobExecutionEvent event) {
        if (event == null || event.jobId() == null || event.executionId() == null) {
            log.warn("Ignoring incomplete JobExecutionEvent: {}", event);
            return Mono.empty();
        }

        TaskExecutionHistoryKey historyKey = new TaskExecutionHistoryKey(event.jobId(), event.executionId());

        return jobRepository.findById(event.jobId())
                .switchIfEmpty(Mono.defer(() -> {
                    log.warn("Skipping execution because job does not exist jobId={} executionId={}",
                            event.jobId(), event.executionId());
                    return Mono.empty();
                }))
                .flatMap(job -> {
                    if (SKIPPABLE_JOB_STATUSES.contains(job.getStatus())) {
                        log.info("Skipping jobId={} executionId={} because current job status is {}",
                                job.getJobId(), event.executionId(), job.getStatus());
                        return Mono.empty();
                    }

                    return historyRepository.findById(historyKey)
                            .defaultIfEmpty(TaskExecutionHistory.builder()
                                    .key(historyKey)
                                    .status(JobStatus.QUEUED)
                                    .attemptNumber(event.attemptNumber())
                                    .build())
                            .flatMap(history -> {
                                if (ALREADY_HANDLED_ATTEMPT_STATUSES.contains(history.getStatus())) {
                                    log.info("Skipping duplicate delivery jobId={} executionId={} attemptStatus={}",
                                            job.getJobId(), event.executionId(), history.getStatus());
                                    return Mono.empty();
                                }
                                return runAttempt(job, history, event);
                            });
                });
    }

    private Mono<Void> runAttempt(Job job, TaskExecutionHistory history, JobExecutionEvent event) {
        Instant startedAt = clock.instant();

        job.setStatus(JobStatus.RUNNING);
        job.setUpdatedAt(startedAt);

        history.setStartedAt(startedAt);
        history.setStatus(JobStatus.RUNNING);
        history.setAttemptNumber(event.attemptNumber());

        return historyRepository.save(history)
                .then(jobRepository.save(job))
                .then(Mono.defer(() -> handlerRegistry.getHandler(event.jobType()).execute(event)))
                .flatMap(result -> markSucceeded(job, history, result))
                .onErrorResume(ex -> handleFailure(job, history, event, ex));
    }

    private Mono<Void> markSucceeded(Job job, TaskExecutionHistory history, String result) {
        Instant completedAt = clock.instant();

        history.setStatus(JobStatus.SUCCESS);
        history.setCompletedAt(completedAt);
        history.setResult(result);
        history.setErrorMessage(null);

        var nextRunOpt = NextRunCalculator.computeNextRun(job, completedAt);
        if (nextRunOpt.isPresent()) {
            Instant nextRun = nextRunOpt.get();
            String nextBucket = ExecutionBucketUtil.toBucket(nextRun);

            job.setStatus(JobStatus.SCHEDULED);
            job.setRetryCount(0);
            job.setScheduledAt(nextRun);
            job.setExecutionBucket(nextBucket);
            job.setUpdatedAt(completedAt);

            TaskSchedule nextSchedule = TaskSchedule.builder()
                    .key(new TaskScheduleKey(nextBucket, job.getJobId()))
                    .scheduledAt(nextRun)
                    .status(JobStatus.SCHEDULED)
                    .build();

            log.info("Recurring job succeeded; scheduled next run jobId={} executionId={} nextRun={} nextBucket={}",
                    job.getJobId(), history.getKey().getExecutionId(), nextRun, nextBucket);

            return historyRepository.save(history)
                    .then(jobRepository.save(job))
                    .then(taskScheduleRepository.save(nextSchedule))
                    .then();
        }

        job.setStatus(JobStatus.SUCCESS);
        job.setUpdatedAt(completedAt);

        log.info("Job executed successfully jobId={} executionId={} attempt={}",
                job.getJobId(), history.getKey().getExecutionId(), history.getAttemptNumber());

        return historyRepository.save(history)
                .then(jobRepository.save(job))
                .then();
    }

    private Mono<Void> handleFailure(
            Job job,
            TaskExecutionHistory history,
            JobExecutionEvent event,
            Throwable ex) {
        Instant completedAt = clock.instant();
        String errorMessage = truncate(ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName());

        history.setCompletedAt(completedAt);
        history.setErrorMessage(errorMessage);

        // attemptNumber=1 is initial run; retries occur while attemptNumber <= maxRetries.
        if (event.attemptNumber() <= job.getMaxRetries()) {
            long delaySeconds = computeBackoffSeconds(event.attemptNumber());
            Instant nextRun = completedAt.plusSeconds(delaySeconds);
            String nextBucket = ExecutionBucketUtil.toBucket(nextRun);

            history.setStatus(JobStatus.RETRY_PENDING);

            job.setStatus(JobStatus.SCHEDULED);
            job.setRetryCount(event.attemptNumber());
            job.setScheduledAt(nextRun);
            job.setExecutionBucket(nextBucket);
            job.setUpdatedAt(completedAt);

            TaskSchedule retrySchedule = TaskSchedule.builder()
                    .key(new TaskScheduleKey(nextBucket, job.getJobId()))
                    .scheduledAt(nextRun)
                    .status(JobStatus.SCHEDULED)
                    .build();

            log.warn("Job attempt failed; scheduling retry jobId={} executionId={} attempt={} maxRetries={} delaySeconds={} nextBucket={} error={}",
                    job.getJobId(), history.getKey().getExecutionId(), event.attemptNumber(),
                    job.getMaxRetries(), delaySeconds, nextBucket, errorMessage);

            return historyRepository.save(history)
                    .then(jobRepository.save(job))
                    .then(taskScheduleRepository.save(retrySchedule))
                    .then();
        }

        history.setStatus(JobStatus.FAILED);
        job.setStatus(JobStatus.FAILED);
        job.setUpdatedAt(completedAt);

        DeadLetterEvent dlqEvent = new DeadLetterEvent(
                UUID.randomUUID(),
                sourceTopic,
                job.getJobId(),
                event.executionId(),
                event.attemptNumber(),
                DeadLetterEvent.REASON_RETRIES_EXHAUSTED,
                errorMessage,
                event.payload(),
                completedAt
        );

        log.error("Job failed permanently after exhausting retries jobId={} executionId={} attempt={} maxRetries={} error={}",
                job.getJobId(), history.getKey().getExecutionId(), event.attemptNumber(),
                job.getMaxRetries(), errorMessage);

        return historyRepository.save(history)
                .then(jobRepository.save(job))
                .then(deadLetterProducer.publish(dlqEvent));
    }

    long computeBackoffSeconds(int failedAttemptNumber) {
        int exponent = Math.min(Math.max(0, failedAttemptNumber - 1), 10);
        long delay = baseRetryDelaySeconds * (1L << exponent);
        return Math.min(delay, MAX_RETRY_DELAY_SECONDS);
    }

    private String truncate(String value) {
        if (value.length() <= MAX_ERROR_LENGTH) {
            return value;
        }
        return value.substring(0, MAX_ERROR_LENGTH) + "...(truncated)";
    }
}
