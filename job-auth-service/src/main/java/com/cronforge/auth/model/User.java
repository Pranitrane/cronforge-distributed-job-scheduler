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
 * Primary user account mapped to scheduler.users.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table("users")
public class User {

    @PrimaryKey("user_id")
    private UUID userId;

    @Column("email")
    private String email;

    @Column("password_hash")
    private String passwordHash;

    @Column("created_at")
    private Instant createdAt;
}
