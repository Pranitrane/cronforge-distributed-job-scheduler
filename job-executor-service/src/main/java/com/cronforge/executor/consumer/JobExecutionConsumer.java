package com.cronforge.executor.consumer;

import com.cronforge.executor.dto.DeadLetterEvent;
import com.cronforge.executor.dto.JobExecutionEvent;
import com.cronforge.executor.producer.DeadLetterProducer;
import com.cronforge.executor.service.JobExecutionService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.UUID;

/**
 * Consumes job execution requests from Kafka and delegates them to JobExecutionService.
 * Malformed or unrecognized messages are routed to the dead-letter topic so partitions stay healthy.
 */
@Slf4j
@Component
@ConditionalOnProperty(
        name = "cronforge.executor.listener-enabled",
        havingValue = "true",
        matchIfMissing = true
)
public class JobExecutionConsumer {

    private final ObjectMapper objectMapper;
    private final JobExecutionService executionService;
    private final DeadLetterProducer deadLetterProducer;
    private final String sourceTopic;

    public JobExecutionConsumer(
            ObjectMapper objectMapper,
            JobExecutionService executionService,
            DeadLetterProducer deadLetterProducer,
            @Value("${cronforge.kafka.job-execution-topic:job-execution-topic}") String sourceTopic) {
        this.objectMapper = objectMapper;
        this.executionService = executionService;
        this.deadLetterProducer = deadLetterProducer;
        this.sourceTopic = sourceTopic;
    }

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
            log.warn("Routing malformed Kafka message to DLQ: {}", message);
            sendToDlq(null, null, null, DeadLetterEvent.REASON_MALFORMED_MESSAGE, ex.getMessage(), message);
            return null;
        }

        if (event.jobId() == null || event.executionId() == null || event.jobType() == null) {
            log.warn("Routing incomplete JobExecutionEvent to DLQ: {}", message);
            sendToDlq(event.jobId(), event.executionId(), event.attemptNumber(),
                    DeadLetterEvent.REASON_MALFORMED_MESSAGE,
                    "Missing required fields (jobId, executionId, or jobType)", message);
            return null;
        }

        if (!JobExecutionEvent.EVENT_TYPE_EXECUTION_REQUESTED.equals(event.eventType())) {
            log.warn("Routing unsupported eventType={} for jobId={} to DLQ", event.eventType(), event.jobId());
            sendToDlq(event.jobId(), event.executionId(), event.attemptNumber(),
                    DeadLetterEvent.REASON_UNSUPPORTED_EVENT,
                    "Unsupported eventType: " + event.eventType(), message);
            return null;
        }

        return event;
    }

    private void sendToDlq(
            UUID jobId,
            UUID executionId,
            Integer attemptNumber,
            String reason,
            String errorMessage,
            String rawPayload) {
        DeadLetterEvent dlqEvent = new DeadLetterEvent(
                UUID.randomUUID(),
                sourceTopic,
                jobId,
                executionId,
                attemptNumber,
                reason,
                errorMessage,
                rawPayload,
                Instant.now()
        );
        deadLetterProducer.publish(dlqEvent).block();
    }
}
