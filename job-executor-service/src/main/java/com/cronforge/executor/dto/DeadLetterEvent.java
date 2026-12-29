package com.cronforge.executor.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Diagnostic envelope published to job-execution-dlq when a message cannot be parsed
 * or a job exhausts all configured retries.
 */
public record DeadLetterEvent(
        UUID dlqEventId,
        String originalTopic,
        UUID jobId,
        UUID executionId,
        Integer attemptNumber,
        String reason,
        String errorMessage,
        String rawPayload,
        Instant failedAt
) {
    public static final String REASON_RETRIES_EXHAUSTED = "RETRIES_EXHAUSTED";
    public static final String REASON_MALFORMED_MESSAGE = "MALFORMED_MESSAGE";
    public static final String REASON_UNSUPPORTED_EVENT = "UNSUPPORTED_EVENT";
}
