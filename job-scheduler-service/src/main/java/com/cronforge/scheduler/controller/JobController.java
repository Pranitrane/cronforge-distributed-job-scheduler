package com.cronforge.scheduler.controller;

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
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.UUID;

/**
 * Reactive REST API for creating, managing, and inspecting scheduled jobs.
 */
@RestController
@RequestMapping("/api/v1/jobs")
@RequiredArgsConstructor
public class JobController {

    private final JobService jobService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<JobResponse> createJob(@Valid @RequestBody CreateJobRequest request) {
        return jobService.createJob(request);
    }

    @GetMapping("/{jobId}")
    public Mono<JobResponse> getJob(@PathVariable UUID jobId) {
        return jobService.getJob(jobId);
    }

    @PutMapping("/{jobId}")
    public Mono<JobResponse> updateJob(
            @PathVariable UUID jobId,
            @Valid @RequestBody UpdateJobRequest request) {
        return jobService.updateJob(jobId, request);
    }

    @DeleteMapping("/{jobId}")
    public Mono<JobResponse> cancelJob(@PathVariable UUID jobId) {
        return jobService.cancelJob(jobId);
    }

    @PatchMapping("/{jobId}/pause")
    public Mono<JobResponse> pauseJob(@PathVariable UUID jobId) {
        return jobService.pauseJob(jobId);
    }

    @PatchMapping("/{jobId}/resume")
    public Mono<JobResponse> resumeJob(@PathVariable UUID jobId) {
        return jobService.resumeJob(jobId);
    }

    @GetMapping("/{jobId}/history")
    public Flux<JobExecutionHistoryResponse> getExecutionHistory(
            @PathVariable UUID jobId,
            @RequestParam(defaultValue = "20") int limit) {
        return jobService.getExecutionHistory(jobId, limit);
    }
}
