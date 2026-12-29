package com.cronforge.scheduler.dto;

import com.cronforge.scheduler.model.JobType;

import java.time.Instant;
import java.util.UUID;

/**
 * Kafka event published to job-execution-topic when a scheduled job is due.
 * Includes jobType and payload so executor workers can process it without calling back into the scheduler.
 */
public record JobExecutionEvent(
        UUID eventId,
        UUID jobId,
        UUID executionId,
        JobType jobType,
        String payload,
        int attemptNumber,
        int maxRetries,
        Instant scheduledAt,
        Instant publishedAt,
        String eventType
) {
    public static final String EVENT_TYPE_EXECUTION_REQUESTED = "JOB_EXECUTION_REQUESTED";
}
