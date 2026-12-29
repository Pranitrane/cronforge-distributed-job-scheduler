package com.cronforge.scheduler.dto;

import com.cronforge.scheduler.model.Job;
import com.cronforge.scheduler.model.JobStatus;
import com.cronforge.scheduler.model.JobType;

import java.time.Instant;
import java.util.UUID;

/**
 * API representation of a scheduled job.
 */
public record JobResponse(
        UUID jobId,
        String name,
        String description,
        JobType jobType,
        String payload,
        JobStatus status,
        Instant scheduledAt,
        String executionBucket,
        int maxRetries,
        int retryCount,
        Instant createdAt,
        Instant updatedAt
) {
    public static JobResponse from(Job job) {
        return new JobResponse(
                job.getJobId(),
                job.getName(),
                job.getDescription(),
                job.getJobType(),
                job.getPayload(),
                job.getStatus(),
                job.getScheduledAt(),
                job.getExecutionBucket(),
                job.getMaxRetries(),
                job.getRetryCount(),
                job.getCreatedAt(),
                job.getUpdatedAt()
        );
    }
}
