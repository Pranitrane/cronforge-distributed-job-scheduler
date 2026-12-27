package com.cronforge.scheduler.controller;

import com.datastax.oss.driver.api.core.CqlSession;
import com.datastax.oss.driver.api.core.cql.Row;

import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.web.bind.annotation.*;

import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.Map;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/api/infrastructure")
public class InfrastructureCheckController {

    private static final String TOPIC = "job-execution-topic";

    private final CqlSession cqlSession;
    private final KafkaTemplate<String, String> kafkaTemplate;

    public InfrastructureCheckController(
            CqlSession cqlSession,
            KafkaTemplate<String, String> kafkaTemplate) {

        this.cqlSession = cqlSession;
        this.kafkaTemplate = kafkaTemplate;
    }

    // Test Cassandra connection
    @GetMapping("/cassandra")
    public Mono<Map<String, Object>> checkCassandra() {

        return Mono.fromCallable(() -> {

            Row row = cqlSession.execute(
                    "SELECT release_version FROM system.local"
            ).one();

            if (row == null) {
                throw new IllegalStateException(
                        "Cassandra returned no result"
                );
            }

            return Map.<String, Object>of(
                    "service", "Cassandra",
                    "status", "UP",
                    "version", row.getString("release_version")
            );

        }).subscribeOn(Schedulers.boundedElastic());
    }

    // Test Kafka connection by publishing a message
    @PostMapping("/kafka-test")
    public Mono<Map<String, Object>> testKafka(
            @RequestBody KafkaTestRequest request) {

        return Mono.fromCallable(() -> {

            var result = kafkaTemplate.send(
                    TOPIC,
                    "connectivity-test",
                    request.message()
            ).get(10, TimeUnit.SECONDS);

            var metadata = result.getRecordMetadata();

            return Map.<String, Object>of(
                    "service", "Kafka",
                    "status", "UP",
                    "topic", metadata.topic(),
                    "partition", metadata.partition(),
                    "offset", metadata.offset()
            );

        }).subscribeOn(Schedulers.boundedElastic());
    }

    public record KafkaTestRequest(String message) {
    }
}