package com.cronforge.executor.handler;

import com.cronforge.executor.dto.JobExecutionEvent;
import com.cronforge.executor.model.JobType;
import reactor.core.publisher.Mono;

/**
 * Strategy interface for executing a specific JobType.
 * Implementations are auto-discovered by JobHandlerRegistry (Open/Closed Principle).
 */
public interface JobHandler {

    JobType supportedType();

    Mono<String> execute(JobExecutionEvent event);
}
