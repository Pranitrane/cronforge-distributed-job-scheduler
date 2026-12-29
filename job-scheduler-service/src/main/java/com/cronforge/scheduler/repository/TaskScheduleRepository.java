package com.cronforge.scheduler.repository;

import com.cronforge.scheduler.model.TaskSchedule;
import com.cronforge.scheduler.model.TaskScheduleKey;
import org.springframework.data.cassandra.repository.ReactiveCassandraRepository;
import reactor.core.publisher.Flux;

/**
 * Reactive repository for scheduler.task_schedule (partitioned by execution_bucket).
 */
public interface TaskScheduleRepository extends ReactiveCassandraRepository<TaskSchedule, TaskScheduleKey> {

    /**
     * Fetches all jobs scheduled in a single UTC minute bucket.
     */
    Flux<TaskSchedule> findByKeyExecutionBucket(String executionBucket);
}
