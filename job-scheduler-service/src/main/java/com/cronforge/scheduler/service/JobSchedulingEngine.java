package com.cronforge.scheduler.service;

import com.cronforge.scheduler.dto.JobExecutionEvent;
import com.cronforge.scheduler.model.Job;
import com.cronforge.scheduler.model.JobStatus;
import com.cronforge.scheduler.model.TaskExecutionHistory;
import com.cronforge.scheduler.model.TaskExecutionHistoryKey;
import com.cronforge.scheduler.model.TaskSchedule;
import com.cronforge.scheduler.producer.JobEventProducer;
import com.cronforge.scheduler.repository.JobRepository;
import com.cronforge.scheduler.repository.TaskExecutionHistoryRepository;
import com.cronforge.scheduler.repository.TaskScheduleRepository;
import com.cronforge.scheduler.util.ExecutionBucketUtil;
import com.datastax.oss.driver.api.core.uuid.Uuids;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Periodically scans current and missed UTC minute buckets in scheduler.task_schedule
 * and dispatches due jobs to Kafka.
 *
 * Publishes to Kafka BEFORE marking a job QUEUED and removing the bucket row so a
 * broker outage leaves the job recoverable on the next poll (at-least-once semantics).
 */
@Slf4j
@Service
@ConditionalOnProperty(
        name = "cronforge.scheduler.enabled",
        havingValue = "true",
        matchIfMissing = true
)
public class JobSchedulingEngine {

    private final JobRepository jobRepository;
    private final TaskScheduleRepository taskScheduleRepository;
    private final TaskExecutionHistoryRepository historyRepository;
    private final JobEventProducer eventProducer;
    private final int lookbackMinutes;
    private final Clock clock;

    @Autowired
    public JobSchedulingEngine(
            JobRepository jobRepository,
            TaskScheduleRepository taskScheduleRepository,
            TaskExecutionHistoryRepository historyRepository,
            JobEventProducer eventProducer,
            @Value("${cronforge.scheduler.lookback-minutes:5}") int lookbackMinutes) {
        this(jobRepository, taskScheduleRepository, historyRepository, eventProducer,
                lookbackMinutes, Clock.systemUTC());
    }

    JobSchedulingEngine(
            JobRepository jobRepository,
            TaskScheduleRepository taskScheduleRepository,
            TaskExecutionHistoryRepository historyRepository,
            JobEventProducer eventProducer,
            int lookbackMinutes,
            Clock clock) {
        this.jobRepository = jobRepository;
        this.taskScheduleRepository = taskScheduleRepository;
        this.historyRepository = historyRepository;
        this.eventProducer = eventProducer;
        this.lookbackMinutes = Math.max(0, lookbackMinutes);
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${cronforge.scheduler.poll-interval-ms:5000}")
    public void scheduledPoll() {
        int dispatched = pollAndDispatchDueJobs();
        if (dispatched > 0) {
            log.info("Scheduler poll dispatched {} due job(s)", dispatched);
        }
    }

    /**
     * Scans buckets from oldest lookback minute up to the current UTC minute and dispatches due jobs.
     * Exposed package-private/public for deterministic testing.
     */
    public int pollAndDispatchDueJobs() {
        Instant now = clock.instant();
        List<String> buckets = buildBucketsToScan(now);

        Integer count = Flux.fromIterable(buckets)
                .concatMap(bucket -> taskScheduleRepository.findByKeyExecutionBucket(bucket)
                        .concatMap(entry -> dispatchEntry(entry, now)
                                .onErrorResume(ex -> {
                                    log.error("Failed to dispatch jobId={} from bucket={}; will retry on next poll",
                                            entry.getKey().getJobId(), bucket, ex);
                                    return Mono.just(false);
                                })))
                .filter(Boolean::booleanValue)
                .count()
                .map(Long::intValue)
                .block();

        return count != null ? count : 0;
    }

    Mono<Boolean> dispatchEntry(TaskSchedule entry, Instant now) {
        if (entry.getScheduledAt() != null && entry.getScheduledAt().isAfter(now)) {
            return Mono.just(false);
        }

        UUID jobId = entry.getKey().getJobId();
        String bucket = entry.getKey().getExecutionBucket();

        return jobRepository.findById(jobId)
                .switchIfEmpty(Mono.defer(() -> {
                    log.warn("Removing orphaned schedule entry for missing jobId={} bucket={}", jobId, bucket);
                    return taskScheduleRepository.deleteById(entry.getKey()).then(Mono.empty());
                }))
                .flatMap(job -> processLoadedJob(job, entry, now))
                .defaultIfEmpty(false);
    }

    private Mono<Boolean> processLoadedJob(Job job, TaskSchedule entry, Instant now) {
        String entryBucket = entry.getKey().getExecutionBucket();

        // Guard against stale schedule rows left by pause/cancel/reschedule/prior dispatch.
        if (job.getStatus() != JobStatus.SCHEDULED || !entryBucket.equals(job.getExecutionBucket())) {
            log.debug("Cleaning up stale schedule entry jobId={} bucket={} currentStatus={} currentBucket={}",
                    job.getJobId(), entryBucket, job.getStatus(), job.getExecutionBucket());
            return taskScheduleRepository.deleteById(entry.getKey()).thenReturn(false);
        }

        if (job.getScheduledAt() != null && job.getScheduledAt().isAfter(now)) {
            return Mono.just(false);
        }

        UUID executionId = Uuids.timeBased();
        int attemptNumber = job.getRetryCount() + 1;

        JobExecutionEvent event = new JobExecutionEvent(
                UUID.randomUUID(),
                job.getJobId(),
                executionId,
                job.getJobType(),
                job.getPayload(),
                attemptNumber,
                job.getMaxRetries(),
                job.getScheduledAt(),
                now,
                JobExecutionEvent.EVENT_TYPE_EXECUTION_REQUESTED
        );

        TaskExecutionHistory historyEntry = TaskExecutionHistory.builder()
                .key(new TaskExecutionHistoryKey(job.getJobId(), executionId))
                .startedAt(now)
                .status(JobStatus.QUEUED)
                .attemptNumber(attemptNumber)
                .build();

        // Publish BEFORE updating Cassandra state or deleting the schedule row.
        return eventProducer.publish(event)
                .flatMap(sendResult -> {
                    job.setStatus(JobStatus.QUEUED);
                    job.setUpdatedAt(now);
                    return historyRepository.save(historyEntry)
                            .then(jobRepository.save(job))
                            .then(taskScheduleRepository.deleteById(entry.getKey()))
                            .thenReturn(true);
                });
    }

    private List<String> buildBucketsToScan(Instant now) {
        Instant currentMinute = now.truncatedTo(ChronoUnit.MINUTES);
        List<String> buckets = new ArrayList<>(lookbackMinutes + 1);
        for (int i = lookbackMinutes; i >= 0; i--) {
            buckets.add(ExecutionBucketUtil.toBucket(currentMinute.minus(i, ChronoUnit.MINUTES)));
        }
        return buckets;
    }
}
