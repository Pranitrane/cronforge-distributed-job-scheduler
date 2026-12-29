package com.cronforge.scheduler.producer;

import com.cronforge.scheduler.dto.JobExecutionEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import tools.jackson.databind.ObjectMapper;

/**
 * Publishes job execution events to Kafka keyed by jobId for per-job partition ordering.
 */
@Slf4j
@Component
public class JobEventProducer {

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final String topic;

    public JobEventProducer(
            KafkaTemplate<String, String> kafkaTemplate,
            ObjectMapper objectMapper,
            @Value("${cronforge.kafka.job-execution-topic:job-execution-topic}") String topic) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
        this.topic = topic;
    }

    /**
     * Serializes and asynchronously publishes an execution event without blocking caller threads.
     * Errors are propagated so the scheduling engine can leave the job recoverable on broker failures.
     */
    public Mono<SendResult<String, String>> publish(JobExecutionEvent event) {
        return Mono.fromCallable(() -> objectMapper.writeValueAsString(event))
                .flatMap(json -> Mono.fromFuture(() ->
                        kafkaTemplate.send(topic, event.jobId().toString(), json)))
                .doOnSuccess(result -> {
                    var meta = result.getRecordMetadata();
                    log.info("Published event eventId={} jobId={} executionId={} topic={} partition={} offset={}",
                            event.eventId(),
                            event.jobId(),
                            event.executionId(),
                            meta.topic(),
                            meta.partition(),
                            meta.offset());
                })
                .doOnError(ex -> log.error(
                        "Failed to publish event eventId={} jobId={} executionId={} topic={}",
                        event.eventId(),
                        event.jobId(),
                        event.executionId(),
                        topic,
                        ex));
    }
}
