package com.cronforge.scheduler.util;

import com.cronforge.scheduler.model.ScheduleType;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ScheduleTimeCalculatorTest {

    private static final Instant NOW = Instant.parse("2026-12-29T18:00:00Z");

    @Test
    void computesImmediateAndFixedIntervalInitialRuns() {
        assertThat(ScheduleTimeCalculator.computeInitialRun(
                ScheduleType.ONE_TIME_IMMEDIATE, null, null, null, "UTC", NOW))
                .isEqualTo(NOW);

        assertThat(ScheduleTimeCalculator.computeInitialRun(
                ScheduleType.RECURRING_FIXED_INTERVAL, null, 120, null, "UTC", NOW))
                .isEqualTo(NOW.plusSeconds(120));
    }

    @Test
    void computesNextCronRunInSpecifiedTimezone() {
        // 18:00:00Z == 23:30:00 IST (+05:30). Next 00:00:00 IST == 18:30:00Z.
        Instant nextRun = ScheduleTimeCalculator.computeInitialRun(
                ScheduleType.RECURRING_CRON, null, null, "0 0 0 * * *", "Asia/Kolkata", NOW);

        assertThat(nextRun).isEqualTo(Instant.parse("2026-12-29T18:30:00Z"));
    }

    @Test
    void rejectsInvalidTimezoneIntervalAndCron() {
        assertThatThrownBy(() -> ScheduleTimeCalculator.normalizeTimezone("Mars/Phobos"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("timezone");

        assertThatThrownBy(() -> ScheduleTimeCalculator.computeInitialRun(
                ScheduleType.RECURRING_FIXED_INTERVAL, null, 5, null, "UTC", NOW))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at least 10");

        assertThatThrownBy(() -> ScheduleTimeCalculator.computeInitialRun(
                ScheduleType.RECURRING_CRON, null, null, "not a cron", "UTC", NOW))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cron");
    }
}
