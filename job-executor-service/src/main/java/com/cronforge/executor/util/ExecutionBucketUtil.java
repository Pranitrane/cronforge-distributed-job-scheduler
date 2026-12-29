package com.cronforge.executor.util;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

/**
 * Generates UTC minute-level execution bucket keys matching the scheduler service.
 */
public final class ExecutionBucketUtil {

    private static final DateTimeFormatter BUCKET_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm").withZone(ZoneOffset.UTC);

    private ExecutionBucketUtil() {
    }

    public static String toBucket(Instant instant) {
        if (instant == null) {
            throw new IllegalArgumentException("Timestamp must not be null");
        }
        return BUCKET_FORMATTER.format(instant.truncatedTo(ChronoUnit.MINUTES));
    }
}
