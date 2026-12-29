package com.cronforge.executor.repository;

import com.cronforge.executor.model.Job;
import org.springframework.data.cassandra.repository.ReactiveCassandraRepository;

import java.util.UUID;

/**
 * Reactive repository for scheduler.jobs.
 */
public interface JobRepository extends ReactiveCassandraRepository<Job, UUID> {
}
