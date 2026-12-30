package com.cronforge.scheduler.config;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class JwtWebFilterTest {

    private static final String SECRET = "test-secret-key-must-be-at-least-32-bytes-long";

    @Test
    void allowsPublicHealthEndpointWithoutToken() {
        JwtWebFilter filter = new JwtWebFilter(SECRET, true);
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/health"));
        AtomicBoolean invoked = new AtomicBoolean(false);
        WebFilterChain chain = ex -> {
            invoked.set(true);
            return Mono.empty();
        };

        filter.filter(exchange, chain).block();
        assertThat(invoked).isTrue();
    }

    @Test
    void rejectsProtectedJobEndpointWithoutBearerToken() {
        JwtWebFilter filter = new JwtWebFilter(SECRET, true);
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/jobs"));
        AtomicBoolean invoked = new AtomicBoolean(false);

        filter.filter(exchange, ex -> {
            invoked.set(true);
            return Mono.empty();
        }).block();

        assertThat(invoked).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void acceptsValidJwtAndSetsUserIdAttribute() {
        JwtWebFilter filter = new JwtWebFilter(SECRET, true);
        UUID userId = UUID.randomUUID();
        String token = Jwts.builder()
                .subject(userId.toString())
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(Instant.now().plusSeconds(300)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();

        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/jobs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
        );
        AtomicBoolean invoked = new AtomicBoolean(false);

        filter.filter(exchange, ex -> {
            invoked.set(true);
            return Mono.empty();
        }).block();

        assertThat(invoked).isTrue();
        assertThat(exchange.<UUID>getAttribute(JwtWebFilter.USER_ID_ATTRIBUTE)).isEqualTo(userId);
    }
}
