package com.cronforge.executor.producer;

import com.cronforge.executor.dto.DeadLetterEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import tools.jackson.databind.ObjectMapper;

/**
 * Publishes unprocessable messages and permanently failed jobs to the dead-letter topic.
 */
@Slf4j
@Component
public class DeadLetterProducer {

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final String dlqTopic;

    public DeadLetterProducer(
            KafkaTemplate<String, String> kafkaTemplate,
            ObjectMapper objectMapper,
            @Value("${cronforge.kafka.dlq-topic:job-execution-dlq}") String dlqTopic) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
        this.dlqTopic = dlqTopic;
    }

    public Mono<Void> publish(DeadLetterEvent event) {
        String key = event.jobId() != null ? event.jobId().toString() : "unparseable";

        return Mono.fromCallable(() -> objectMapper.writeValueAsString(event))
                .flatMap(json -> Mono.fromFuture(() -> kafkaTemplate.send(dlqTopic, key, json)))
                .doOnSuccess(result -> log.warn(
                        "Published DLQ event dlqEventId={} topic={} reason={} jobId={} executionId={} offset={}",
                        event.dlqEventId(), dlqTopic, event.reason(),
                        event.jobId(), event.executionId(), result.getRecordMetadata().offset()))
                .onErrorResume(ex -> {
                    log.error("Failed to publish DLQ event dlqEventId={} reason={} jobId={}",
                            event.dlqEventId(), event.reason(), event.jobId(), ex);
                    return Mono.empty();
                })
                .then();
    }
}
