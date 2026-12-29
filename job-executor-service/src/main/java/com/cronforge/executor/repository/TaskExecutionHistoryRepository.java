package com.cronforge.executor.repository;

import com.cronforge.executor.model.TaskExecutionHistory;
import com.cronforge.executor.model.TaskExecutionHistoryKey;
import org.springframework.data.cassandra.repository.ReactiveCassandraRepository;

/**
 * Reactive repository for scheduler.task_execution_history.
 */
public interface TaskExecutionHistoryRepository
        extends ReactiveCassandraRepository<TaskExecutionHistory, TaskExecutionHistoryKey> {
}
