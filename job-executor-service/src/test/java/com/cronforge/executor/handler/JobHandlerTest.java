package com.cronforge.executor.handler;

import com.cronforge.executor.dto.JobExecutionEvent;
import com.cronforge.executor.model.JobType;
import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JobHandlerTest {

    @Test
    void registryRoutesDiscoveredHandlersAndRejectsDuplicates() {
        NoopJobHandler noopHandler = new NoopJobHandler();
        HttpJobHandler httpHandler = new HttpJobHandler(WebClient.create(), new ObjectMapper(), 5);

        JobHandlerRegistry registry = new JobHandlerRegistry(List.of(noopHandler, httpHandler));

        assertThat(registry.getHandler(JobType.NOOP)).isSameAs(noopHandler);
        assertThat(registry.getHandler(JobType.HTTP)).isSameAs(httpHandler);
        assertThatThrownBy(() -> registry.getHandler(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new JobHandlerRegistry(List.of(noopHandler, new NoopJobHandler())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Duplicate");
    }

    @Test
    void noopHandlerReturnsSuccessSummary() {
        NoopJobHandler handler = new NoopJobHandler();
        String result = handler.execute(sampleEvent(JobType.NOOP, "{\"test\":true}")).block();

        assertThat(result).isEqualTo("NOOP executed successfully");
    }

    @Test
    void httpHandlerRejectsInvalidPayloadsAndUnsafeSchemes() {
        HttpJobHandler handler = new HttpJobHandler(WebClient.create(), new ObjectMapper(), 5);

        assertThatThrownBy(() -> handler.execute(sampleEvent(JobType.HTTP, " ")).block())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("blank");

        assertThatThrownBy(() -> handler.execute(sampleEvent(JobType.HTTP, "{bad json")).block())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid HTTP job payload");

        assertThatThrownBy(() -> handler.execute(sampleEvent(JobType.HTTP, "{\"url\":\"file:///etc/passwd\"}")).block())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("http or https");
    }

    private JobExecutionEvent sampleEvent(JobType type, String payload) {
        return new JobExecutionEvent(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                type,
                payload,
                1,
                3,
                Instant.now(),
                Instant.now(),
                JobExecutionEvent.EVENT_TYPE_EXECUTION_REQUESTED
        );
    }
}
