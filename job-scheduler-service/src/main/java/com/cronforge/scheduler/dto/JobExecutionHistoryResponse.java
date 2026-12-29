package com.cronforge.scheduler.dto;

import com.cronforge.scheduler.model.JobStatus;
import com.cronforge.scheduler.model.TaskExecutionHistory;

import java.time.Instant;
import java.util.UUID;

/**
 * API representation of a single job execution attempt.
 */
public record JobExecutionHistoryResponse(
        UUID jobId,
        UUID executionId,
        Instant startedAt,
        Instant completedAt,
        JobStatus status,
        int attemptNumber,
        String result,
        String errorMessage
) {
    public static JobExecutionHistoryResponse from(TaskExecutionHistory history) {
        return new JobExecutionHistoryResponse(
                history.getKey().getJobId(),
                history.getKey().getExecutionId(),
                history.getStartedAt(),
                history.getCompletedAt(),
                history.getStatus(),
                history.getAttemptNumber(),
                history.getResult(),
                history.getErrorMessage()
        );
    }
}
