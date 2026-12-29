package com.cronforge.executor.handler;

import com.cronforge.executor.dto.HttpJobPayload;
import com.cronforge.executor.dto.JobExecutionEvent;
import com.cronforge.executor.model.JobType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.time.Duration;

/**
 * Executes HTTP jobs non-blockingly using Spring WebFlux WebClient.
 */
@Slf4j
@Component
public class HttpJobHandler implements JobHandler {

    private static final int MAX_RESULT_LENGTH = 1000;

    private final WebClient webClient;
    private final ObjectMapper objectMapper;
    private final Duration timeout;

    public HttpJobHandler(
            WebClient webClient,
            ObjectMapper objectMapper,
            @Value("${cronforge.executor.http-timeout-seconds:10}") long timeoutSeconds) {
        this.webClient = webClient;
        this.objectMapper = objectMapper;
        this.timeout = Duration.ofSeconds(Math.max(1, timeoutSeconds));
    }

    @Override
    public JobType supportedType() {
        return JobType.HTTP;
    }

    @Override
    public Mono<String> execute(JobExecutionEvent event) {
        HttpJobPayload payload;
        try {
            payload = parseAndValidate(event.payload());
        } catch (IllegalArgumentException ex) {
            return Mono.error(ex);
        }

        HttpMethod method = resolveMethod(payload.method());
        log.info("Executing HTTP job jobId={} executionId={} method={} url={}",
                event.jobId(), event.executionId(), method, payload.url());

        WebClient.RequestBodySpec requestSpec = webClient
                .method(method)
                .uri(payload.url())
                .headers(headers -> {
                    if (payload.headers() != null) {
                        payload.headers().forEach(headers::add);
                    }
                });

        WebClient.RequestHeadersSpec<?> headersSpec = requestSpec;
        if (payload.body() != null && !payload.body().isBlank()
                && (method == HttpMethod.POST || method == HttpMethod.PUT || method == HttpMethod.PATCH)) {
            headersSpec = requestSpec
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(payload.body());
        }

        return headersSpec
                .exchangeToMono(response -> response.bodyToMono(String.class)
                        .defaultIfEmpty("")
                        .flatMap(body -> {
                            String summary = truncate("HTTP " + response.statusCode().value()
                                    + (body.isBlank() ? "" : " - " + body));
                            if (response.statusCode().is2xxSuccessful()) {
                                return Mono.just(summary);
                            }
                            return Mono.error(new RuntimeException("Non-2xx response: " + summary));
                        }))
                .timeout(timeout);
    }

    private HttpJobPayload parseAndValidate(String rawPayload) {
        if (rawPayload == null || rawPayload.isBlank()) {
            throw new IllegalArgumentException("HTTP job payload must not be blank");
        }

        HttpJobPayload parsed;
        try {
            parsed = objectMapper.readValue(rawPayload, HttpJobPayload.class);
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid HTTP job payload JSON: " + ex.getMessage(), ex);
        }

        if (parsed.url() == null || parsed.url().isBlank()) {
            throw new IllegalArgumentException("HTTP job payload 'url' is required");
        }

        URI uri;
        try {
            uri = URI.create(parsed.url());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid HTTP job URL: " + parsed.url(), ex);
        }

        String scheme = uri.getScheme();
        if (scheme == null || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))) {
            throw new IllegalArgumentException("HTTP job URL must use http or https scheme");
        }

        return parsed;
    }

    private HttpMethod resolveMethod(String method) {
        if (method == null || method.isBlank()) {
            return HttpMethod.GET;
        }
        return HttpMethod.valueOf(method.trim().toUpperCase());
    }

    private String truncate(String value) {
        if (value.length() <= MAX_RESULT_LENGTH) {
            return value;
        }
        return value.substring(0, MAX_RESULT_LENGTH) + "...(truncated)";
    }
}
