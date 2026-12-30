package com.cronforge.auth.repository;

import com.datastax.oss.driver.api.core.CqlSession;
import com.datastax.oss.driver.api.core.cql.PreparedStatement;
import com.datastax.oss.driver.api.core.cql.Row;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.UUID;

/**
 * Atomic email reservation using Cassandra Lightweight Transaction (IF NOT EXISTS).
 * Prevents concurrent duplicate registrations without secondary indexes or relational unique constraints.
 * Uses prepareAsync + executeAsync exclusively to stay non-blocking on driver I/O threads.
 */
@Repository
@RequiredArgsConstructor
public class UserRegistrationRepository {

    private static final String RESERVE_EMAIL_CQL =
            "INSERT INTO users_by_email (email, user_id, password_hash, created_at) "
                    + "VALUES (?, ?, ?, ?) IF NOT EXISTS";

    private final CqlSession cqlSession;

    private volatile PreparedStatement reserveStatement;

    public Mono<Boolean> reserveEmailIfAbsent(String email, UUID userId, String passwordHash, Instant createdAt) {
        return getReserveStatement()
                .flatMap(ps -> Mono.fromCompletionStage(() ->
                        cqlSession.executeAsync(ps.bind(email, userId, passwordHash, createdAt))))
                .map(resultSet -> {
                    Row row = resultSet.one();
                    return row != null && row.getBoolean("[applied]");
                });
    }

    private Mono<PreparedStatement> getReserveStatement() {
        PreparedStatement cached = reserveStatement;
        if (cached != null) {
            return Mono.just(cached);
        }
        return Mono.fromCompletionStage(() -> cqlSession.prepareAsync(RESERVE_EMAIL_CQL))
                .doOnNext(ps -> reserveStatement = ps);
    }
}
