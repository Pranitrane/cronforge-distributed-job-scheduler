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
import com.cronforge.scheduler.model.ScheduleType;
import com.cronforge.scheduler.model.TaskSchedule;
import com.cronforge.scheduler.model.TaskScheduleKey;
import com.cronforge.scheduler.repository.JobByUserRepository;
import com.cronforge.scheduler.repository.JobRepository;
import com.cronforge.scheduler.repository.TaskExecutionHistoryRepository;
import com.cronforge.scheduler.repository.TaskScheduleRepository;
import com.cronforge.scheduler.util.ExecutionBucketUtil;
import com.cronforge.scheduler.util.ScheduleTimeCalculator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/**
 * Core job management business logic.
 * Keeps scheduler.jobs, scheduler.task_schedule, and scheduler.jobs_by_user synchronized.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JobService {

    private static final int DEFAULT_MAX_RETRIES = 3;
    private static final int MAX_HISTORY_LIMIT = 100;
    private static final int MAX_LIST_LIMIT = 100;

    private static final Set<JobStatus> EDITABLE_STATUSES =
            EnumSet.of(JobStatus.CREATED, JobStatus.SCHEDULED, JobStatus.PAUSED);

    private static final Set<JobStatus> NON_CANCELLABLE_STATUSES =
            EnumSet.of(JobStatus.RUNNING, JobStatus.SUCCESS, JobStatus.FAILED, JobStatus.CANCELLED);

    private final JobRepository jobRepository;
    private final JobByUserRepository jobByUserRepository;
    private final TaskScheduleRepository taskScheduleRepository;
    private final TaskExecutionHistoryRepository historyRepository;

    public Mono<JobResponse> createJob(CreateJobRequest request) {
        return createJob(null, request);
    }

    public Mono<JobResponse> createJob(UUID userId, CreateJobRequest request) {
        Instant now = Instant.now();
        ScheduleType scheduleType = request.scheduleType() != null
                ? request.scheduleType()
                : ScheduleType.ONE_TIME_SCHEDULED;

        String timezone;
        Instant scheduledAt;
        try {
            timezone = ScheduleTimeCalculator.normalizeTimezone(request.timezone());
            scheduledAt = ScheduleTimeCalculator.computeInitialRun(
                    scheduleType,
                    request.scheduledAt(),
                    request.intervalSeconds(),
                    request.cronExpression(),
                    timezone,
                    now
            );
        } catch (IllegalArgumentException ex) {
            return Mono.error(ex);
        }

        UUID jobId = UUID.randomUUID();
        String bucket = ExecutionBucketUtil.toBucket(scheduledAt);
        int maxRetries = request.maxRetries() != null ? request.maxRetries() : DEFAULT_MAX_RETRIES;

        Job job = Job.builder()
                .jobId(jobId)
                .userId(userId)
                .name(request.name().trim())
                .description(request.description())
                .jobType(request.jobType())
                .payload(request.payload())
                .status(JobStatus.SCHEDULED)
                .scheduledAt(scheduledAt)
                .executionBucket(bucket)
                .scheduleType(scheduleType)
                .intervalSeconds(scheduleType == ScheduleType.RECURRING_FIXED_INTERVAL ? request.intervalSeconds() : null)
                .cronExpression(scheduleType == ScheduleType.RECURRING_CRON ? request.cronExpression().trim() : null)
                .timezone(timezone)
                .maxRetries(maxRetries)
                .retryCount(0)
                .createdAt(now)
                .updatedAt(now)
                .build();

        TaskSchedule schedule = buildScheduleEntry(job);
        Mono<Void> indexByUser = userId != null
                ? jobByUserRepository.save(new JobByUser(new JobByUserKey(userId, now, jobId))).then()
                : Mono.empty();

        // Write source of truth first, then index into task_schedule and jobs_by_user.
        return jobRepository.save(job)
                .flatMap(savedJob -> taskScheduleRepository.save(schedule)
                        .then(indexByUser)
                        .thenReturn(savedJob))
                .doOnSuccess(savedJob -> log.info(
                        "Scheduled job jobId={} userId={} type={} bucket={} scheduledAt={}",
                        savedJob.getJobId(), savedJob.getUserId(), savedJob.getScheduleType(),
                        savedJob.getExecutionBucket(), savedJob.getScheduledAt()))
                .map(JobResponse::from);
    }

    public Flux<JobResponse> listUserJobs(UUID userId, int limit) {
        if (userId == null) {
            return Flux.error(new IllegalArgumentException("Authenticated userId is required to list jobs"));
        }
        if (limit < 1 || limit > MAX_LIST_LIMIT) {
            return Flux.error(new IllegalArgumentException("List limit must be between 1 and " + MAX_LIST_LIMIT));
        }

        // Preserve newest-first order returned by jobs_by_user clustering order.
        return jobByUserRepository.findLatestByUserId(userId, limit)
                .concatMap(entry -> jobRepository.findById(entry.getKey().getJobId()))
                .map(JobResponse::from);
    }

    public Mono<JobResponse> getJob(UUID jobId) {
        return getJob(null, jobId);
    }

    public Mono<JobResponse> getJob(UUID requesterId, UUID jobId) {
        return findOwnedJobOrThrow(requesterId, jobId)
                .map(JobResponse::from);
    }

    public Mono<JobResponse> updateJob(UUID jobId, UpdateJobRequest request) {
        return updateJob(null, jobId, request);
    }

    public Mono<JobResponse> updateJob(UUID requesterId, UUID jobId, UpdateJobRequest request) {
        return findOwnedJobOrThrow(requesterId, jobId)
                .flatMap(job -> {
                    if (!EDITABLE_STATUSES.contains(job.getStatus())) {
                        return Mono.error(new InvalidJobStateException(
                                "Cannot update job in status " + job.getStatus()));
                    }

                    String oldBucket = job.getExecutionBucket();
                    Instant oldScheduledAt = job.getScheduledAt();

                    if (request.name() != null) {
                        String trimmed = request.name().trim();
                        if (trimmed.isEmpty()) {
                            return Mono.error(new IllegalArgumentException("Job name must not be blank"));
                        }
                        job.setName(trimmed);
                    }
                    if (request.description() != null) {
                        job.setDescription(request.description());
                    }
                    if (request.payload() != null) {
                        job.setPayload(request.payload());
                    }
                    if (request.maxRetries() != null) {
                        job.setMaxRetries(request.maxRetries());
                    }

                    boolean scheduleChanged = false;
                    if (request.scheduledAt() != null && !request.scheduledAt().equals(oldScheduledAt)) {
                        job.setScheduledAt(request.scheduledAt());
                        job.setExecutionBucket(ExecutionBucketUtil.toBucket(request.scheduledAt()));
                        scheduleChanged = true;
                    }

                    job.setUpdatedAt(Instant.now());

                    Mono<Job> persistJob = jobRepository.save(job);
                    if (!scheduleChanged || job.getStatus() != JobStatus.SCHEDULED) {
                        return persistJob;
                    }

                    String newBucket = job.getExecutionBucket();
                    return persistJob.flatMap(savedJob -> {
                        Mono<Void> upsertNew = taskScheduleRepository.save(buildScheduleEntry(savedJob)).then();
                        if (oldBucket != null && !oldBucket.equals(newBucket)) {
                            return upsertNew
                                    .then(deleteScheduleEntry(oldBucket, jobId))
                                    .thenReturn(savedJob);
                        }
                        return upsertNew.thenReturn(savedJob);
                    });
                })
                .map(JobResponse::from);
    }

    public Mono<JobResponse> pauseJob(UUID jobId) {
        return pauseJob(null, jobId);
    }

    public Mono<JobResponse> pauseJob(UUID requesterId, UUID jobId) {
        return findOwnedJobOrThrow(requesterId, jobId)
                .flatMap(job -> {
                    if (job.getStatus() != JobStatus.SCHEDULED) {
                        return Mono.error(new InvalidJobStateException(
                                "Only SCHEDULED jobs can be paused; current status is " + job.getStatus()));
                    }

                    job.setStatus(JobStatus.PAUSED);
                    job.setUpdatedAt(Instant.now());

                    return jobRepository.save(job)
                            .flatMap(savedJob -> deleteScheduleEntry(savedJob.getExecutionBucket(), jobId)
                                    .thenReturn(savedJob));
                })
                .doOnSuccess(job -> log.info("Paused job jobId={}", job.getJobId()))
                .map(JobResponse::from);
    }

    public Mono<JobResponse> resumeJob(UUID jobId) {
        return resumeJob(null, jobId);
    }

    public Mono<JobResponse> resumeJob(UUID requesterId, UUID jobId) {
        return findOwnedJobOrThrow(requesterId, jobId)
                .flatMap(job -> {
                    if (job.getStatus() != JobStatus.PAUSED) {
                        return Mono.error(new InvalidJobStateException(
                                "Only PAUSED jobs can be resumed; current status is " + job.getStatus()));
                    }
                    if (!job.getScheduledAt().isAfter(Instant.now())) {
                        return Mono.error(new InvalidJobStateException(
                                "Cannot resume a job whose scheduledAt is in the past; reschedule it first"));
                    }

                    job.setStatus(JobStatus.SCHEDULED);
                    job.setExecutionBucket(ExecutionBucketUtil.toBucket(job.getScheduledAt()));
                    job.setUpdatedAt(Instant.now());

                    return jobRepository.save(job)
                            .flatMap(savedJob -> taskScheduleRepository.save(buildScheduleEntry(savedJob))
                                    .thenReturn(savedJob));
                })
                .doOnSuccess(job -> log.info("Resumed job jobId={} bucket={}", job.getJobId(), job.getExecutionBucket()))
                .map(JobResponse::from);
    }

    public Mono<JobResponse> cancelJob(UUID jobId) {
        return cancelJob(null, jobId);
    }

    public Mono<JobResponse> cancelJob(UUID requesterId, UUID jobId) {
        return findOwnedJobOrThrow(requesterId, jobId)
                .flatMap(job -> {
                    if (NON_CANCELLABLE_STATUSES.contains(job.getStatus())) {
                        return Mono.error(new InvalidJobStateException(
                                "Cannot cancel job in status " + job.getStatus()));
                    }

                    job.setStatus(JobStatus.CANCELLED);
                    job.setUpdatedAt(Instant.now());

                    return jobRepository.save(job)
                            .flatMap(savedJob -> deleteScheduleEntry(savedJob.getExecutionBucket(), jobId)
                                    .thenReturn(savedJob));
                })
                .doOnSuccess(job -> log.info("Cancelled job jobId={}", job.getJobId()))
                .map(JobResponse::from);
    }

    public Flux<JobExecutionHistoryResponse> getExecutionHistory(UUID jobId, int limit) {
        return getExecutionHistory(null, jobId, limit);
    }

    public Flux<JobExecutionHistoryResponse> getExecutionHistory(UUID requesterId, UUID jobId, int limit) {
        if (limit < 1 || limit > MAX_HISTORY_LIMIT) {
            return Flux.error(new IllegalArgumentException(
                    "History limit must be between 1 and " + MAX_HISTORY_LIMIT));
        }
        return findOwnedJobOrThrow(requesterId, jobId)
                .flatMapMany(job -> historyRepository.findLatestByJobId(jobId, limit))
                .map(JobExecutionHistoryResponse::from);
    }

    private Mono<Job> findOwnedJobOrThrow(UUID requesterId, UUID jobId) {
        return jobRepository.findById(jobId)
                .switchIfEmpty(Mono.error(new JobNotFoundException(jobId)))
                .flatMap(job -> {
                    if (requesterId != null && job.getUserId() != null && !requesterId.equals(job.getUserId())) {
                        return Mono.error(new ForbiddenJobAccessException(jobId));
                    }
                    return Mono.just(job);
                });
    }

    private TaskSchedule buildScheduleEntry(Job job) {
        TaskScheduleKey key = TaskScheduleKey.builder()
                .executionBucket(job.getExecutionBucket())
                .jobId(job.getJobId())
                .build();

        return TaskSchedule.builder()
                .key(key)
                .scheduledAt(job.getScheduledAt())
                .status(job.getStatus())
                .build();
    }

    private Mono<Void> deleteScheduleEntry(String executionBucket, UUID jobId) {
        if (executionBucket == null) {
            return Mono.empty();
        }
        TaskScheduleKey key = TaskScheduleKey.builder()
                .executionBucket(executionBucket)
                .jobId(jobId)
                .build();
        return taskScheduleRepository.deleteById(key);
    }
}
