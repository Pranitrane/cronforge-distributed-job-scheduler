package com.cronforge.executor.dto;

import java.util.Map;

/**
 * JSON structure expected inside JobExecutionEvent.payload for HTTP jobs.
 */
public record HttpJobPayload(
        String url,
        String method,
        Map<String, String> headers,
        String body
) {
}
