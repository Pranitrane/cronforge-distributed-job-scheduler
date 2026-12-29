package com.cronforge.executor.consumer;

import com.cronforge.executor.dto.JobExecutionEvent;
import com.cronforge.executor.service.JobExecutionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Consumes job execution requests from Kafka and delegates them to JobExecutionService.
 * Malformed or unrecognized messages are logged and skipped safely to avoid poison-pill loops.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        name = "cronforge.executor.listener-enabled",
        havingValue = "true",
        matchIfMissing = true
)
public class JobExecutionConsumer {

    private final ObjectMapper objectMapper;
    private final JobExecutionService executionService;

    @KafkaListener(
            topics = "${cronforge.kafka.job-execution-topic:job-execution-topic}",
            groupId = "${spring.kafka.consumer.group-id:cronforge-executor}"
    )
    public void consume(String message) {
        JobExecutionEvent event = parseEvent(message);
        if (event == null) {
            return;
        }

        log.info("Consumed event eventId={} jobId={} executionId={} type={} attempt={}",
                event.eventId(), event.jobId(), event.executionId(), event.jobType(), event.attemptNumber());

        // Blocking on the Kafka listener thread ensures the offset is committed only after
        // execution and Cassandra state updates complete (provides backpressure and crash safety).
        executionService.execute(event).block();
    }

    JobExecutionEvent parseEvent(String message) {
        if (message == null || message.isBlank()) {
            log.warn("Ignoring blank Kafka message");
            return null;
        }

        JobExecutionEvent event;
        try {
            event = objectMapper.readValue(message, JobExecutionEvent.class);
        } catch (Exception ex) {
            log.warn("Skipping malformed Kafka message (likely legacy/non-event payload): {}", message);
            return null;
        }

        if (event.jobId() == null || event.executionId() == null || event.jobType() == null) {
            log.warn("Skipping incomplete JobExecutionEvent message: {}", message);
            return null;
        }

        if (!JobExecutionEvent.EVENT_TYPE_EXECUTION_REQUESTED.equals(event.eventType())) {
            log.warn("Skipping unsupported eventType={} for jobId={}", event.eventType(), event.jobId());
            return null;
        }

        return event;
    }
}
