package com.cronforge.scheduler.model;

/**
 * Supported job execution types.
 * NOOP is intended for safe local scheduling and end-to-end pipeline verification.
 */
public enum JobType {
    HTTP,
    NOOP
}
