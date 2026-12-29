package com.cronforge.scheduler.dto;

import com.cronforge.scheduler.model.JobType;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/**
 * Request body for scheduling a new job.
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

        @NotNull(message = "scheduledAt is required")
        @Future(message = "scheduledAt must be in the future")
        Instant scheduledAt,

        @Min(value = 0, message = "maxRetries cannot be negative")
        @Max(value = 10, message = "maxRetries cannot exceed 10")
        Integer maxRetries
) {
}
