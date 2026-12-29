package com.cronforge.executor.handler;

import com.cronforge.executor.model.JobType;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Resolves the JobHandler implementation matching a given JobType.
 */
@Component
public class JobHandlerRegistry {

    private final Map<JobType, JobHandler> handlers = new EnumMap<>(JobType.class);

    public JobHandlerRegistry(List<JobHandler> discoveredHandlers) {
        for (JobHandler handler : discoveredHandlers) {
            JobHandler previous = handlers.putIfAbsent(handler.supportedType(), handler);
            if (previous != null) {
                throw new IllegalStateException(
                        "Duplicate JobHandler registered for type " + handler.supportedType());
            }
        }
    }

    public JobHandler getHandler(JobType jobType) {
        if (jobType == null) {
            throw new IllegalArgumentException("JobType must not be null");
        }
        JobHandler handler = handlers.get(jobType);
        if (handler == null) {
            throw new IllegalArgumentException("No JobHandler registered for type: " + jobType);
        }
        return handler;
    }
}
