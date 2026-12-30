package com.cronforge.scheduler.controller;

import com.cronforge.scheduler.config.JwtWebFilter;
import com.cronforge.scheduler.dto.CreateJobRequest;
import com.cronforge.scheduler.dto.JobExecutionHistoryResponse;
import com.cronforge.scheduler.dto.JobResponse;
import com.cronforge.scheduler.dto.UpdateJobRequest;
import com.cronforge.scheduler.service.JobService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.UUID;

/**
 * Reactive REST API for creating, listing, managing, and inspecting scheduled jobs.
 */
@RestController
@RequestMapping("/api/v1/jobs")
@RequiredArgsConstructor
public class JobController {

    private final JobService jobService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<JobResponse> createJob(
            ServerWebExchange exchange,
            @Valid @RequestBody CreateJobRequest request) {
        return jobService.createJob(getUserId(exchange), request);
    }

    @GetMapping
    public Flux<JobResponse> listJobs(
            ServerWebExchange exchange,
            @RequestParam(defaultValue = "50") int limit) {
        return jobService.listUserJobs(getUserId(exchange), limit);
    }

    @GetMapping("/{jobId}")
    public Mono<JobResponse> getJob(
            ServerWebExchange exchange,
            @PathVariable UUID jobId) {
        return jobService.getJob(getUserId(exchange), jobId);
    }

    @PutMapping("/{jobId}")
    public Mono<JobResponse> updateJob(
            ServerWebExchange exchange,
            @PathVariable UUID jobId,
            @Valid @RequestBody UpdateJobRequest request) {
        return jobService.updateJob(getUserId(exchange), jobId, request);
    }

    @DeleteMapping("/{jobId}")
    public Mono<JobResponse> cancelJob(
            ServerWebExchange exchange,
            @PathVariable UUID jobId) {
        return jobService.cancelJob(getUserId(exchange), jobId);
    }

    @PatchMapping("/{jobId}/pause")
    public Mono<JobResponse> pauseJob(
            ServerWebExchange exchange,
            @PathVariable UUID jobId) {
        return jobService.pauseJob(getUserId(exchange), jobId);
    }

    @PatchMapping("/{jobId}/resume")
    public Mono<JobResponse> resumeJob(
            ServerWebExchange exchange,
            @PathVariable UUID jobId) {
        return jobService.resumeJob(getUserId(exchange), jobId);
    }

    @GetMapping("/{jobId}/history")
    public Flux<JobExecutionHistoryResponse> getExecutionHistory(
            ServerWebExchange exchange,
            @PathVariable UUID jobId,
            @RequestParam(defaultValue = "20") int limit) {
        return jobService.getExecutionHistory(getUserId(exchange), jobId, limit);
    }

    private UUID getUserId(ServerWebExchange exchange) {
        return exchange.getAttribute(JwtWebFilter.USER_ID_ATTRIBUTE);
    }
}
