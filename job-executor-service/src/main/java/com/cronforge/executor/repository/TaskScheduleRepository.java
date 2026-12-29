package com.cronforge.executor.repository;

import com.cronforge.executor.model.TaskSchedule;
import com.cronforge.executor.model.TaskScheduleKey;
import org.springframework.data.cassandra.repository.ReactiveCassandraRepository;

/**
 * Reactive repository for scheduler.task_schedule.
 */
public interface TaskScheduleRepository extends ReactiveCassandraRepository<TaskSchedule, TaskScheduleKey> {
}
