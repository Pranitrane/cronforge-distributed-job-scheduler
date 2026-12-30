package com.cronforge.auth.util;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtAndTokenUtilTest {

    private static final String TEST_SECRET = "test-secret-key-must-be-at-least-32-bytes-long";

    @Test
    void jwtRoundTripsUserIdAndEmail() {
        JwtUtil jwtUtil = new JwtUtil(TEST_SECRET, 15);
        UUID userId = UUID.randomUUID();

        String token = jwtUtil.generateAccessToken(userId, "user@cronforge.dev", Instant.now());
        Claims claims = jwtUtil.parseAndValidate(token);

        assertThat(claims.getSubject()).isEqualTo(userId.toString());
        assertThat(claims.get("email", String.class)).isEqualTo("user@cronforge.dev");
        assertThat(jwtUtil.getAccessTokenTtlSeconds()).isEqualTo(900L);
    }

    @Test
    void jwtRejectsShortSecretAndTamperedToken() {
        assertThatThrownBy(() -> new JwtUtil("short", 15))
                .isInstanceOf(IllegalArgumentException.class);

        JwtUtil jwtUtil = new JwtUtil(TEST_SECRET, 15);
        String token = jwtUtil.generateAccessToken(UUID.randomUUID(), "a@b.com", Instant.now());

        assertThatThrownBy(() -> jwtUtil.parseAndValidate(token + "x"))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void opaqueTokensAreUniqueAndHashesAreDeterministic() {
        String t1 = TokenHashUtil.generateOpaqueToken();
        String t2 = TokenHashUtil.generateOpaqueToken();

        assertThat(t1).isNotBlank().isNotEqualTo(t2);
        assertThat(TokenHashUtil.sha256Hex(t1))
                .hasSize(64)
                .isEqualTo(TokenHashUtil.sha256Hex(t1))
                .isNotEqualTo(TokenHashUtil.sha256Hex(t2));
    }
}
