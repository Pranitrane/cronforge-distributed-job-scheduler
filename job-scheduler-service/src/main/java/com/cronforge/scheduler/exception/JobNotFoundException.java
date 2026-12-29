package com.cronforge.scheduler.exception;

import java.util.UUID;

/**
 * Thrown when a requested job does not exist in scheduler.jobs.
 */
public class JobNotFoundException extends RuntimeException {

    public JobNotFoundException(UUID jobId) {
        super("Job not found: " + jobId);
    }
}
