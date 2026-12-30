package com.cronforge.scheduler.controller;

import com.cronforge.scheduler.dto.CreateJobRequest;
import com.cronforge.scheduler.dto.JobExecutionHistoryResponse;
import com.cronforge.scheduler.dto.JobResponse;
import com.cronforge.scheduler.exception.GlobalExceptionHandler;
import com.cronforge.scheduler.exception.InvalidJobStateException;
import com.cronforge.scheduler.exception.JobNotFoundException;
import com.cronforge.scheduler.model.JobStatus;
import com.cronforge.scheduler.model.JobType;
import com.cronforge.scheduler.model.ScheduleType;
import com.cronforge.scheduler.service.JobService;
import com.cronforge.scheduler.util.ExecutionBucketUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JobControllerTest {

    @Mock
    private JobService jobService;

    private WebTestClient webTestClient;

    @BeforeEach
    void setUp() {
        JobController controller = new JobController(jobService);
        webTestClient = WebTestClient.bindToController(controller)
                .controllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void createJobReturns201() {
        UUID jobId = UUID.randomUUID();
        Instant scheduledAt = Instant.now().plus(15, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        JobResponse response = sampleResponse(jobId, JobStatus.SCHEDULED, scheduledAt);

        when(jobService.createJob(isNull(), any(CreateJobRequest.class))).thenReturn(Mono.just(response));

        CreateJobRequest request = new CreateJobRequest(
                "Send Digest",
                "Daily digest job",
                JobType.NOOP,
                "{\"ok\":true}",
                scheduledAt,
                3
        );

        webTestClient.post()
                .uri("/api/v1/jobs")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(request)
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.jobId").isEqualTo(jobId.toString())
                .jsonPath("$.status").isEqualTo("SCHEDULED");
    }

    @Test
    void createJobWithInvalidPayloadReturns400AndFieldErrors() {
        CreateJobRequest invalidRequest = new CreateJobRequest(
                "   ",
                null,
                null,
                null,
                Instant.now().minus(5, ChronoUnit.MINUTES),
                -1
        );

        webTestClient.post()
                .uri("/api/v1/jobs")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(invalidRequest)
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.status").isEqualTo(400)
                .jsonPath("$.validationErrors.name").exists()
                .jsonPath("$.validationErrors.jobType").exists()
                .jsonPath("$.validationErrors.maxRetries").exists();
    }

    @Test
    void getJobReturns404WhenMissing() {
        UUID missingId = UUID.randomUUID();
        when(jobService.getJob(isNull(), eq(missingId))).thenReturn(Mono.error(new JobNotFoundException(missingId)));

        webTestClient.get()
                .uri("/api/v1/jobs/{jobId}", missingId)
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .jsonPath("$.status").isEqualTo(404);
    }

    @Test
    void pauseJobReturns409OnInvalidState() {
        UUID jobId = UUID.randomUUID();
        when(jobService.pauseJob(isNull(), eq(jobId)))
                .thenReturn(Mono.error(new InvalidJobStateException("Only SCHEDULED jobs can be paused")));

        webTestClient.patch()
                .uri("/api/v1/jobs/{jobId}/pause", jobId)
                .exchange()
                .expectStatus().isEqualTo(409)
                .expectBody()
                .jsonPath("$.status").isEqualTo(409);
    }

    @Test
    void cancelJobReturns200WithCancelledStatus() {
        UUID jobId = UUID.randomUUID();
        Instant scheduledAt = Instant.now().plus(15, ChronoUnit.MINUTES);
        when(jobService.cancelJob(isNull(), eq(jobId)))
                .thenReturn(Mono.just(sampleResponse(jobId, JobStatus.CANCELLED, scheduledAt)));

        webTestClient.delete()
                .uri("/api/v1/jobs/{jobId}", jobId)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.status").isEqualTo("CANCELLED");
    }

    @Test
    void getHistoryReturnsAttemptsUsingDefaultLimit() {
        UUID jobId = UUID.randomUUID();
        UUID execId = UUID.randomUUID();
        Instant now = Instant.now();
        JobExecutionHistoryResponse entry = new JobExecutionHistoryResponse(
                jobId, execId, now, now.plusSeconds(1), JobStatus.SUCCESS, 1, "OK", null
        );
        when(jobService.getExecutionHistory(isNull(), eq(jobId), eq(20))).thenReturn(Flux.just(entry));

        webTestClient.get()
                .uri("/api/v1/jobs/{jobId}/history", jobId)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$[0].executionId").isEqualTo(execId.toString())
                .jsonPath("$[0].status").isEqualTo("SUCCESS");
    }

    private JobResponse sampleResponse(UUID jobId, JobStatus status, Instant scheduledAt) {
        return new JobResponse(
                jobId,
                null,
                "Send Digest",
                "Daily digest job",
                JobType.NOOP,
                "{\"ok\":true}",
                status,
                scheduledAt,
                ExecutionBucketUtil.toBucket(scheduledAt),
                ScheduleType.ONE_TIME_SCHEDULED,
                null,
                null,
                "UTC",
                3,
                0,
                scheduledAt.minusSeconds(60),
                scheduledAt.minusSeconds(60)
        );
    }
}
