package com.cronforge.auth.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.cassandra.core.mapping.Column;
import org.springframework.data.cassandra.core.mapping.PrimaryKey;
import org.springframework.data.cassandra.core.mapping.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Persisted SHA-256 hash of an issued opaque refresh token mapped to scheduler.refresh_tokens.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table("refresh_tokens")
public class RefreshToken {

    @PrimaryKey("token_hash")
    private String tokenHash;

    @Column("user_id")
    private UUID userId;

    @Column("expires_at")
    private Instant expiresAt;

    @Column("revoked")
    private boolean revoked;

    @Column("created_at")
    private Instant createdAt;
}
