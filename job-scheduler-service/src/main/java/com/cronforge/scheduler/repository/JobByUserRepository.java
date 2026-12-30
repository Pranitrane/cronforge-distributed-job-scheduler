package com.cronforge.scheduler.repository;

import com.cronforge.scheduler.model.JobByUser;
import com.cronforge.scheduler.model.JobByUserKey;
import org.springframework.data.cassandra.repository.Query;
import org.springframework.data.cassandra.repository.ReactiveCassandraRepository;
import reactor.core.publisher.Flux;

import java.util.UUID;

/**
 * Reactive repository for scheduler.jobs_by_user (single-partition listing per user).
 */
public interface JobByUserRepository extends ReactiveCassandraRepository<JobByUser, JobByUserKey> {

    @Query("SELECT * FROM jobs_by_user WHERE user_id = :userId LIMIT :limit")
    Flux<JobByUser> findLatestByUserId(UUID userId, int limit);
}
