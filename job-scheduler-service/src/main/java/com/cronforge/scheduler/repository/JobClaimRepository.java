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
 * Uses prepareAsync + executeAsync exclusively so calls chained after reactive
 * repository lookups never block a DataStax driver I/O thread.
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
        return prepareClaimStatement()
                .flatMap(ps -> Mono.fromCompletionStage(() -> cqlSession.executeAsync(ps.bind(now, jobId))))
                .map(resultSet -> {
                    Row row = resultSet.one();
                    return row != null && row.getBoolean("[applied]");
                });
    }

    /**
     * Rolls a claimed job back from QUEUED to SCHEDULED if Kafka publication fails.
     */
    public Mono<Boolean> releaseClaim(UUID jobId, Instant now) {
        return prepareReleaseStatement()
                .flatMap(ps -> Mono.fromCompletionStage(() -> cqlSession.executeAsync(ps.bind(now, jobId))))
                .map(resultSet -> {
                    Row row = resultSet.one();
                    return row != null && row.getBoolean("[applied]");
                });
    }

    private Mono<PreparedStatement> prepareClaimStatement() {
        PreparedStatement cached = claimStatement;
        if (cached != null) {
            return Mono.just(cached);
        }
        return Mono.fromCompletionStage(() -> cqlSession.prepareAsync(CLAIM_CQL))
                .doOnNext(ps -> claimStatement = ps);
    }

    private Mono<PreparedStatement> prepareReleaseStatement() {
        PreparedStatement cached = releaseStatement;
        if (cached != null) {
            return Mono.just(cached);
        }
        return Mono.fromCompletionStage(() -> cqlSession.prepareAsync(RELEASE_CQL))
                .doOnNext(ps -> releaseStatement = ps);
    }
}
