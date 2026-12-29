package com.cronforge.executor.model;

/**
 * Lifecycle states of a scheduled job.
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
