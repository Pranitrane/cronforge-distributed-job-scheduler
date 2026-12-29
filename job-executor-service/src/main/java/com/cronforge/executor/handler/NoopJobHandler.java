package com.cronforge.executor.handler;

import com.cronforge.executor.dto.JobExecutionEvent;
import com.cronforge.executor.model.JobType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/**
 * Safe no-op handler for local scheduling and end-to-end pipeline verification.
 */
@Slf4j
@Component
public class NoopJobHandler implements JobHandler {

    @Override
    public JobType supportedType() {
        return JobType.NOOP;
    }

    @Override
    public Mono<String> execute(JobExecutionEvent event) {
        log.info("Executing NOOP job jobId={} executionId={} attempt={} payload={}",
                event.jobId(), event.executionId(), event.attemptNumber(), event.payload());
        return Mono.just("NOOP executed successfully");
    }
}
