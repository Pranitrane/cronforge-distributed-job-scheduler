package com.cronforge.scheduler.model;

/**
 * Supported scheduling modes for jobs.
 */
public enum ScheduleType {
    ONE_TIME_IMMEDIATE,
    ONE_TIME_SCHEDULED,
    RECURRING_FIXED_INTERVAL,
    RECURRING_CRON
}
