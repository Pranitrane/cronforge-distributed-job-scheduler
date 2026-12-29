package com.cronforge.scheduler.repository;

import com.cronforge.scheduler.model.TaskExecutionHistory;
import com.cronforge.scheduler.model.TaskExecutionHistoryKey;
import org.springframework.data.cassandra.repository.Query;
import org.springframework.data.cassandra.repository.ReactiveCassandraRepository;
import reactor.core.publisher.Flux;

import java.util.UUID;

/**
 * Reactive repository for scheduler.task_execution_history
 * (partitioned by job_id, clustered by execution_id DESC).
 */
public interface TaskExecutionHistoryRepository
        extends ReactiveCassandraRepository<TaskExecutionHistory, TaskExecutionHistoryKey> {

    /**
     * Fetches all execution attempts for a job (newest first due to table clustering order).
     */
    Flux<TaskExecutionHistory> findByKeyJobId(UUID jobId);

    /**
     * Fetches the most recent execution attempts for a job.
     */
    @Query("SELECT * FROM task_execution_history WHERE job_id = :jobId LIMIT :limit")
    Flux<TaskExecutionHistory> findLatestByJobId(UUID jobId, int limit);
}
