package com.cronforge.scheduler.dto;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/**
 * Request body for updating or rescheduling an existing job.
 * Null fields keep their current persisted values.
 */
public record UpdateJobRequest(
        @Size(min = 1, max = 120, message = "Job name must be between 1 and 120 characters")
        String name,

        @Size(max = 500, message = "Description must be at most 500 characters")
        String description,

        String payload,

        @Future(message = "scheduledAt must be in the future")
        Instant scheduledAt,

        @Min(value = 0, message = "maxRetries cannot be negative")
        @Max(value = 10, message = "maxRetries cannot exceed 10")
        Integer maxRetries
) {
}
