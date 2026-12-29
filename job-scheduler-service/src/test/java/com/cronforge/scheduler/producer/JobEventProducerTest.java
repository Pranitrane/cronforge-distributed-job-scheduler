package com.cronforge.scheduler.producer;

import com.cronforge.scheduler.dto.JobExecutionEvent;
import com.cronforge.scheduler.model.JobType;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JobEventProducerTest {

    private static final String TOPIC = "job-execution-topic";

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    private ObjectMapper objectMapper;
    private JobEventProducer producer;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        producer = new JobEventProducer(kafkaTemplate, objectMapper, TOPIC);
    }

    @Test
    void publishSerializesEventAndKeysMessageByJobId() {
        UUID eventId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        UUID executionId = UUID.randomUUID();
        Instant scheduledAt = Instant.parse("2026-12-29T14:00:00Z");
        Instant publishedAt = Instant.parse("2026-12-29T14:00:01Z");

        JobExecutionEvent event = new JobExecutionEvent(
                eventId,
                jobId,
                executionId,
                JobType.HTTP,
                "{\"url\":\"https://example.com\"}",
                1,
                3,
                scheduledAt,
                publishedAt,
                JobExecutionEvent.EVENT_TYPE_EXECUTION_REQUESTED
        );

        ProducerRecord<String, String> record = new ProducerRecord<>(TOPIC, jobId.toString(), "{}");
        RecordMetadata metadata = new RecordMetadata(new TopicPartition(TOPIC, 0), 0L, 42, 0L, 0, 0);
        SendResult<String, String> sendResult = new SendResult<>(record, metadata);

        when(kafkaTemplate.send(eq(TOPIC), eq(jobId.toString()), anyString()))
                .thenReturn(CompletableFuture.completedFuture(sendResult));

        SendResult<String, String> result = producer.publish(event).block();

        assertThat(result).isNotNull();
        assertThat(result.getRecordMetadata().offset()).isEqualTo(42L);

        ArgumentCaptor<String> jsonCaptor = ArgumentCaptor.forClass(String.class);
        verify(kafkaTemplate).send(eq(TOPIC), eq(jobId.toString()), jsonCaptor.capture());

        JsonNode node = objectMapper.readTree(jsonCaptor.getValue());
        assertThat(node.get("eventId").asString()).isEqualTo(eventId.toString());
        assertThat(node.get("jobId").asString()).isEqualTo(jobId.toString());
        assertThat(node.get("executionId").asString()).isEqualTo(executionId.toString());
        assertThat(node.get("jobType").asString()).isEqualTo("HTTP");
        assertThat(node.get("attemptNumber").asInt()).isEqualTo(1);
        assertThat(node.get("maxRetries").asInt()).isEqualTo(3);
        assertThat(node.get("scheduledAt").asString()).isEqualTo("2026-12-29T14:00:00Z");
        assertThat(node.get("eventType").asString()).isEqualTo("JOB_EXECUTION_REQUESTED");
    }

    @Test
    void publishPropagatesKafkaBrokerFailure() {
        UUID jobId = UUID.randomUUID();
        JobExecutionEvent event = new JobExecutionEvent(
                UUID.randomUUID(),
                jobId,
                UUID.randomUUID(),
                JobType.NOOP,
                null,
                1,
                3,
                Instant.now(),
                Instant.now(),
                JobExecutionEvent.EVENT_TYPE_EXECUTION_REQUESTED
        );

        CompletableFuture<SendResult<String, String>> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new RuntimeException("Broker unavailable"));

        when(kafkaTemplate.send(eq(TOPIC), eq(jobId.toString()), anyString()))
                .thenReturn(failedFuture);

        assertThatThrownBy(() -> producer.publish(event).block())
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Broker unavailable");
    }
}
