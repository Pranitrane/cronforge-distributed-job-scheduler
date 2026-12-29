package com.cronforge.scheduler.exception;

/**
 * Thrown when an operation is not allowed in the job's current lifecycle state.
 */
public class InvalidJobStateException extends RuntimeException {

    public InvalidJobStateException(String message) {
        super(message);
    }
}
