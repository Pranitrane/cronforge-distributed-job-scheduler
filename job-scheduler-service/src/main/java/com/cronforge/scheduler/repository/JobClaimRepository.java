package com.cronforge.scheduler.repository;

import com.datastax.oss.driver.api.core.CqlSession;
import com.datastax.oss.driver.api.core.cql.PreparedStatement;
import com.datastax.oss.driver.api.core.cql.Row;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.UUID;

/**
 * Atomic compare-and-swap claim operations on scheduler.jobs using Cassandra
 * Lightweight Transactions (LWT / Paxos).
 *
 * Ensures at most one scheduler replica can claim a SCHEDULED job for dispatch.
 */
@Repository
@RequiredArgsConstructor
public class JobClaimRepository {

    private static final String CLAIM_CQL =
            "UPDATE jobs SET status = 'QUEUED', updated_at = ? WHERE job_id = ? IF status = 'SCHEDULED'";

    private static final String RELEASE_CQL =
            "UPDATE jobs SET status = 'SCHEDULED', updated_at = ? WHERE job_id = ? IF status = 'QUEUED'";

    private final CqlSession cqlSession;

    private volatile PreparedStatement claimStatement;
    private volatile PreparedStatement releaseStatement;

    /**
     * Atomically transitions a job from SCHEDULED to QUEUED.
     * Returns true ONLY for the single replica whose LWT succeeded ([applied] = true).
     */
    public Mono<Boolean> tryClaimForDispatch(UUID jobId, Instant now) {
        return Mono.fromCompletionStage(() ->
                        cqlSession.executeAsync(getClaimStatement().bind(now, jobId)))
                .map(resultSet -> {
                    Row row = resultSet.one();
                    return row != null && row.getBoolean("[applied]");
                });
    }

    /**
     * Rolls a claimed job back from QUEUED to SCHEDULED if Kafka publication fails.
     */
    public Mono<Boolean> releaseClaim(UUID jobId, Instant now) {
        return Mono.fromCompletionStage(() ->
                        cqlSession.executeAsync(getReleaseStatement().bind(now, jobId)))
                .map(resultSet -> {
                    Row row = resultSet.one();
                    return row != null && row.getBoolean("[applied]");
                });
    }

    private PreparedStatement getClaimStatement() {
        PreparedStatement ps = claimStatement;
        if (ps == null) {
            synchronized (this) {
                ps = claimStatement;
                if (ps == null) {
                    ps = cqlSession.prepare(CLAIM_CQL);
                    claimStatement = ps;
                }
            }
        }
        return ps;
    }

    private PreparedStatement getReleaseStatement() {
        PreparedStatement ps = releaseStatement;
        if (ps == null) {
            synchronized (this) {
                ps = releaseStatement;
                if (ps == null) {
                    ps = cqlSession.prepare(RELEASE_CQL);
                    releaseStatement = ps;
                }
            }
        }
        return ps;
    }
}
