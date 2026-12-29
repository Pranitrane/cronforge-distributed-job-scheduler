package com.cronforge.scheduler.util;

import com.cronforge.scheduler.model.ScheduleType;
import org.springframework.scheduling.support.CronExpression;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * Validates recurring/one-time schedule definitions and computes initial execution timestamps.
 */
public final class ScheduleTimeCalculator {

    private static final String DEFAULT_TIMEZONE = "UTC";
    private static final int MIN_INTERVAL_SECONDS = 10;

    private ScheduleTimeCalculator() {
    }

    public static String normalizeTimezone(String timezone) {
        if (timezone == null || timezone.isBlank()) {
            return DEFAULT_TIMEZONE;
        }
        String trimmed = timezone.trim();
        try {
            return ZoneId.of(trimmed).getId();
        } catch (DateTimeException ex) {
            throw new IllegalArgumentException("Invalid IANA timezone: " + trimmed, ex);
        }
    }

    public static Instant computeInitialRun(
            ScheduleType scheduleType,
            Instant requestedScheduledAt,
            Integer intervalSeconds,
            String cronExpression,
            String normalizedTimezone,
            Instant now) {

        ScheduleType effectiveType = scheduleType != null ? scheduleType : ScheduleType.ONE_TIME_SCHEDULED;
        ZoneId zoneId = ZoneId.of(normalizedTimezone);

        return switch (effectiveType) {
            case ONE_TIME_IMMEDIATE -> now;

            case ONE_TIME_SCHEDULED -> {
                if (requestedScheduledAt == null) {
                    throw new IllegalArgumentException("scheduledAt is required for ONE_TIME_SCHEDULED jobs");
                }
                if (!requestedScheduledAt.isAfter(now)) {
                    throw new IllegalArgumentException("scheduledAt must be in the future");
                }
                yield requestedScheduledAt;
            }

            case RECURRING_FIXED_INTERVAL -> {
                if (intervalSeconds == null || intervalSeconds < MIN_INTERVAL_SECONDS) {
                    throw new IllegalArgumentException(
                            "intervalSeconds must be at least " + MIN_INTERVAL_SECONDS + " for RECURRING_FIXED_INTERVAL jobs");
                }
                if (requestedScheduledAt != null) {
                    if (!requestedScheduledAt.isAfter(now)) {
                        throw new IllegalArgumentException("scheduledAt must be in the future");
                    }
                    yield requestedScheduledAt;
                }
                yield now.plusSeconds(intervalSeconds);
            }

            case RECURRING_CRON -> {
                CronExpression cron = parseCron(cronExpression);
                if (requestedScheduledAt != null) {
                    if (!requestedScheduledAt.isAfter(now)) {
                        throw new IllegalArgumentException("scheduledAt must be in the future");
                    }
                    yield requestedScheduledAt;
                }
                ZonedDateTime next = cron.next(ZonedDateTime.ofInstant(now, zoneId));
                if (next == null) {
                    throw new IllegalArgumentException("Cron expression produces no future execution time: " + cronExpression);
                }
                yield next.toInstant();
            }
        };
    }

    public static CronExpression parseCron(String cronExpression) {
        if (cronExpression == null || cronExpression.isBlank()) {
            throw new IllegalArgumentException("cronExpression is required for RECURRING_CRON jobs");
        }
        try {
            return CronExpression.parse(cronExpression.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    "Invalid Spring 6-field cron expression (sec min hour day month dow): " + cronExpression, ex);
        }
    }
}
