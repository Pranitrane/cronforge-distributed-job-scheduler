package com.cronforge.scheduler.util;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

/**
 * Generates and parses UTC minute-level execution buckets (e.g., 2026-12-29T18:30).
 * Centralizing this ensures the API and scheduling engine always compute identical partition keys.
 */
public final class ExecutionBucketUtil {

    private static final DateTimeFormatter BUCKET_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm").withZone(ZoneOffset.UTC);

    private ExecutionBucketUtil() {
    }

    /**
     * Converts any instant to its UTC minute bucket key.
     */
    public static String toBucket(Instant instant) {
        if (instant == null) {
            throw new IllegalArgumentException("Timestamp must not be null");
        }
        return BUCKET_FORMATTER.format(instant.truncatedTo(ChronoUnit.MINUTES));
    }

    /**
     * Converts a UTC minute bucket key back to the start Instant of that minute.
     */
    public static Instant toBucketStart(String bucket) {
        if (bucket == null || bucket.isBlank()) {
            throw new IllegalArgumentException("Execution bucket must not be blank");
        }
        return LocalDateTime.parse(bucket, BUCKET_FORMATTER).toInstant(ZoneOffset.UTC);
    }
}
