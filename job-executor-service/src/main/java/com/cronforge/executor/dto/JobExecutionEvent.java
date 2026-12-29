package com.cronforge.executor.dto;

import com.cronforge.executor.model.JobType;

import java.time.Instant;
import java.util.UUID;

/**
 * Kafka execution event contract consumed from job-execution-topic.
 * Must stay wire-compatible with the scheduler service's event payload.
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
