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
 * Email-keyed lookup table mapped to scheduler.users_by_email.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table("users_by_email")
public class UserByEmail {

    @PrimaryKey("email")
    private String email;

    @Column("user_id")
    private UUID userId;

    @Column("password_hash")
    private String passwordHash;

    @Column("created_at")
    private Instant createdAt;
}
