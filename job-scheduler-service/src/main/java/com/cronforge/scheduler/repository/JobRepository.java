package com.cronforge.scheduler.repository;

import com.cronforge.scheduler.model.Job;
import org.springframework.data.cassandra.repository.ReactiveCassandraRepository;

import java.util.UUID;

/**
 * Reactive repository for scheduler.jobs (partitioned by job_id).
 */
public interface JobRepository extends ReactiveCassandraRepository<Job, UUID> {
}
