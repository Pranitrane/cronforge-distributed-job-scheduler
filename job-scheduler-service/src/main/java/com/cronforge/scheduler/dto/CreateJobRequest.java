package com.cronforge.scheduler.dto;

import com.cronforge.scheduler.model.JobType;
import com.cronforge.scheduler.model.ScheduleType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/**
 * Request body for scheduling a one-time or recurring job.
 * When scheduleType is omitted, it defaults to ONE_TIME_SCHEDULED (requiring future scheduledAt).
 */
public record CreateJobRequest(
        @NotBlank(message = "Job name is required")
        @Size(max = 120, message = "Job name must be at most 120 characters")
        String name,

        @Size(max = 500, message = "Description must be at most 500 characters")
        String description,

        @NotNull(message = "Job type is required")
        JobType jobType,

        String payload,

        Instant scheduledAt,

        @Min(value = 0, message = "maxRetries cannot be negative")
        @Max(value = 10, message = "maxRetries cannot exceed 10")
        Integer maxRetries,

        ScheduleType scheduleType,

        @Min(value = 10, message = "intervalSeconds must be at least 10")
        Integer intervalSeconds,

        String cronExpression,

        String timezone
) {
    /**
     * Convenience constructor matching the original 6-field one-time request contract.
     */
    public CreateJobRequest(
            String name,
            String description,
            JobType jobType,
            String payload,
            Instant scheduledAt,
            Integer maxRetries) {
        this(name, description, jobType, payload, scheduledAt, maxRetries,
                ScheduleType.ONE_TIME_SCHEDULED, null, null, "UTC");
    }
}
