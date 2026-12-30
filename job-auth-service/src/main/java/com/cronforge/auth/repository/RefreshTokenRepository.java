package com.cronforge.auth.repository;

import com.cronforge.auth.model.RefreshToken;
import org.springframework.data.cassandra.repository.ReactiveCassandraRepository;

public interface RefreshTokenRepository extends ReactiveCassandraRepository<RefreshToken, String> {
}
