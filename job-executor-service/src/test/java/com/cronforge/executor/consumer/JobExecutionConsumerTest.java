package com.cronforge.executor.consumer;

import com.cronforge.executor.dto.DeadLetterEvent;
import com.cronforge.executor.dto.JobExecutionEvent;
import com.cronforge.executor.model.JobType;
import com.cronforge.executor.producer.DeadLetterProducer;
import com.cronforge.executor.service.JobExecutionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JobExecutionConsumerTest {

    @Mock
    private JobExecutionService executionService;

    @Mock
    private DeadLetterProducer deadLetterProducer;

    private ObjectMapper objectMapper;
    private JobExecutionConsumer consumer;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        consumer = new JobExecutionConsumer(objectMapper, executionService, deadLetterProducer, "job-execution-topic");
    }

    @Test
    void consumesValidEventAndDelegatesToExecutionService() {
        UUID jobId = UUID.randomUUID();
        UUID execId = UUID.randomUUID();
        JobExecutionEvent event = new JobExecutionEvent(
                UUID.randomUUID(),
                jobId,
                execId,
                JobType.NOOP,
                "{\"hello\":\"world\"}",
                1,
                3,
                Instant.parse("2026-12-29T18:00:00Z"),
                Instant.parse("2026-12-29T18:00:01Z"),
                JobExecutionEvent.EVENT_TYPE_EXECUTION_REQUESTED
        );
        String json = objectMapper.writeValueAsString(event);
        when(executionService.execute(any(JobExecutionEvent.class))).thenReturn(Mono.empty());

        consumer.consume(json);

        ArgumentCaptor<JobExecutionEvent> captor = ArgumentCaptor.forClass(JobExecutionEvent.class);
        verify(executionService).execute(captor.capture());
        assertThat(captor.getValue().jobId()).isEqualTo(jobId);
        assertThat(captor.getValue().executionId()).isEqualTo(execId);
        assertThat(captor.getValue().jobType()).isEqualTo(JobType.NOOP);
    }

    @Test
    void skipsLegacyPlainTextAndMalformedMessagesWithoutThrowing() {
        when(deadLetterProducer.publish(any(DeadLetterEvent.class))).thenReturn(Mono.empty());

        consumer.consume("hello cronforge");
        consumer.consume("CronForge Kafka integration test");
        consumer.consume("{\"jobId\":\"test-001\",\"name\":\"Sample Job\",\"status\":\"READY\"}");
        consumer.consume("   ");

        verify(executionService, never()).execute(any());
        verify(deadLetterProducer, times(3)).publish(any(DeadLetterEvent.class));
    }

    @Test
    void skipsIncompleteOrUnsupportedEventType() {
        when(deadLetterProducer.publish(any(DeadLetterEvent.class))).thenReturn(Mono.empty());
        UUID jobId = UUID.randomUUID();
        JobExecutionEvent unsupported = new JobExecutionEvent(
                UUID.randomUUID(),
                jobId,
                UUID.randomUUID(),
                JobType.NOOP,
                null,
                1,
                3,
                Instant.now(),
                Instant.now(),
                "UNKNOWN_EVENT"
        );

        consumer.consume(objectMapper.writeValueAsString(unsupported));

        verify(executionService, never()).execute(any());
        ArgumentCaptor<DeadLetterEvent> dlqCaptor = ArgumentCaptor.forClass(DeadLetterEvent.class);
        verify(deadLetterProducer).publish(dlqCaptor.capture());
        assertThat(dlqCaptor.getValue().reason()).isEqualTo(DeadLetterEvent.REASON_UNSUPPORTED_EVENT);
    }
}
