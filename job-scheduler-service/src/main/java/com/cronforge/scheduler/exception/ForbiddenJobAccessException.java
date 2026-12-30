package com.cronforge.scheduler.exception;

import java.util.UUID;

/**
 * Thrown when an authenticated user attempts to access or modify another user's job.
 */
public class ForbiddenJobAccessException extends RuntimeException {
    public ForbiddenJobAccessException(UUID jobId) {
        super("You do not have permission to access job: " + jobId);
    }
}
