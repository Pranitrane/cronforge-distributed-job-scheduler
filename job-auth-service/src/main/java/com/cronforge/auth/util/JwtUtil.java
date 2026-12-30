package com.cronforge.auth.util;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

/**
 * Issues and verifies HMAC-SHA256 JWT access tokens containing userId (sub) and email claims.
 */
@Component
public class JwtUtil {

    private final SecretKey secretKey;
    private final Duration accessTokenTtl;

    public JwtUtil(
            @Value("${cronforge.jwt.secret}") String secret,
            @Value("${cronforge.jwt.access-token-expiration-minutes:15}") long accessTokenMinutes) {
        byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < 32) {
            throw new IllegalArgumentException("JWT secret must be at least 32 bytes (256 bits) long");
        }
        this.secretKey = Keys.hmacShaKeyFor(keyBytes);
        this.accessTokenTtl = Duration.ofMinutes(Math.max(1, accessTokenMinutes));
    }

    public String generateAccessToken(UUID userId, String email, Instant issuedAt) {
        Instant expiresAt = issuedAt.plus(accessTokenTtl);
        return Jwts.builder()
                .subject(userId.toString())
                .claim("email", email)
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(expiresAt))
                .signWith(secretKey)
                .compact();
    }

    public Claims parseAndValidate(String token) {
        return Jwts.parser()
                .verifyWith(secretKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public long getAccessTokenTtlSeconds() {
        return accessTokenTtl.toSeconds();
    }
}
