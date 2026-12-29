package com.cronforge.scheduler.util;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ExecutionBucketUtilTest {

    @Test
    void toBucketUsesUtcAndTruncatesToMinute() {
        Instant istInstant = OffsetDateTime.parse("2026-12-29T18:35:49+05:30").toInstant();

        String bucket = ExecutionBucketUtil.toBucket(istInstant);

        assertThat(bucket).isEqualTo("2026-12-29T13:05");
    }

    @Test
    void toBucketStartRoundTripsBucketKey() {
        Instant expected = Instant.parse("2026-12-29T13:05:00Z");

        assertThat(ExecutionBucketUtil.toBucketStart("2026-12-29T13:05")).isEqualTo(expected);
    }

    @Test
    void rejectsNullOrBlankInputs() {
        assertThatThrownBy(() -> ExecutionBucketUtil.toBucket(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ExecutionBucketUtil.toBucketStart("  "))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
