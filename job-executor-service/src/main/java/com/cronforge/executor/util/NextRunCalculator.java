package com.cronforge.executor.util;

import com.cronforge.executor.model.Job;
import com.cronforge.executor.model.ScheduleType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.support.CronExpression;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Optional;

/**
 * Computes the next scheduled execution time for recurring jobs.
 */
@Slf4j
public final class NextRunCalculator {

    private NextRunCalculator() {
    }

    public static Optional<Instant> computeNextRun(Job job, Instant baseTime) {
        if (job == null || job.getScheduleType() == null) {
            return Optional.empty();
        }

        return switch (job.getScheduleType()) {
            case ONE_TIME_IMMEDIATE, ONE_TIME_SCHEDULED -> Optional.empty();

            case RECURRING_FIXED_INTERVAL -> {
                if (job.getIntervalSeconds() == null || job.getIntervalSeconds() <= 0) {
                    log.warn("Recurring fixed-interval job {} missing valid intervalSeconds", job.getJobId());
                    yield Optional.empty();
                }
                yield Optional.of(baseTime.plusSeconds(job.getIntervalSeconds()));
            }

            case RECURRING_CRON -> {
                if (job.getCronExpression() == null || job.getCronExpression().isBlank()) {
                    log.warn("Recurring cron job {} missing cronExpression", job.getJobId());
                    yield Optional.empty();
                }
                try {
                    ZoneId zoneId = ZoneId.of(job.getTimezone() != null && !job.getTimezone().isBlank()
                            ? job.getTimezone()
                            : "UTC");
                    CronExpression cron = CronExpression.parse(job.getCronExpression().trim());
                    ZonedDateTime next = cron.next(ZonedDateTime.ofInstant(baseTime, zoneId));
                    yield Optional.ofNullable(next).map(ZonedDateTime::toInstant);
                } catch (Exception ex) {
                    log.error("Failed to compute next cron run for jobId={} cron={}",
                            job.getJobId(), job.getCronExpression(), ex);
                    yield Optional.empty();
                }
            }
        };
    }
}
