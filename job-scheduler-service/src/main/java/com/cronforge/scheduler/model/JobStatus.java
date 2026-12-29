package com.cronforge.scheduler.model;

/**
 * Represents the lifecycle states of a scheduled job.
 */
public enum JobStatus {
    CREATED,
    SCHEDULED,
    QUEUED,
    RUNNING,
    SUCCESS,
    FAILED,
    RETRY_PENDING,
    PAUSED,
    CANCELLED
}
