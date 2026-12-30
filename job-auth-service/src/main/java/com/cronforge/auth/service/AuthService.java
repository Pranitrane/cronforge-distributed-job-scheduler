package com.cronforge.auth.service;

import com.cronforge.auth.dto.AuthRequest;
import com.cronforge.auth.dto.AuthResponse;
import com.cronforge.auth.exception.EmailAlreadyExistsException;
import com.cronforge.auth.exception.InvalidCredentialsException;
import com.cronforge.auth.model.RefreshToken;
import com.cronforge.auth.model.User;
import com.cronforge.auth.repository.RefreshTokenRepository;
import com.cronforge.auth.repository.UserByEmailRepository;
import com.cronforge.auth.repository.UserRegistrationRepository;
import com.cronforge.auth.repository.UserRepository;
import com.cronforge.auth.util.JwtUtil;
import com.cronforge.auth.util.TokenHashUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

/**
 * Handles user registration, login, rotating refresh tokens, and logout.
 */
@Slf4j
@Service
public class AuthService {

    private final UserRepository userRepository;
    private final UserByEmailRepository userByEmailRepository;
    private final UserRegistrationRepository registrationRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final Duration refreshTokenTtl;
    private final Clock clock;

    @Autowired
    public AuthService(
            UserRepository userRepository,
            UserByEmailRepository userByEmailRepository,
            UserRegistrationRepository registrationRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtUtil jwtUtil,
            @Value("${cronforge.jwt.refresh-token-expiration-days:7}") long refreshTokenDays) {
        this(userRepository, userByEmailRepository, registrationRepository, refreshTokenRepository,
                passwordEncoder, jwtUtil, Duration.ofDays(Math.max(1, refreshTokenDays)), Clock.systemUTC());
    }

    AuthService(
            UserRepository userRepository,
            UserByEmailRepository userByEmailRepository,
            UserRegistrationRepository registrationRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtUtil jwtUtil,
            Duration refreshTokenTtl,
            Clock clock) {
        this.userRepository = userRepository;
        this.userByEmailRepository = userByEmailRepository;
        this.registrationRepository = registrationRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
        this.refreshTokenTtl = refreshTokenTtl;
        this.clock = clock;
    }

    public Mono<AuthResponse> register(AuthRequest request) {
        String email = normalizeEmail(request.email());
        UUID userId = UUID.randomUUID();
        Instant now = clock.instant();

        // Offload CPU-intensive BCrypt hashing off Netty event-loop threads.
        return Mono.fromCallable(() -> passwordEncoder.encode(request.password()))
                .subscribeOn(Schedulers.boundedElastic())
                .flatMap(passwordHash -> registrationRepository
                        .reserveEmailIfAbsent(email, userId, passwordHash, now)
                        .flatMap(reserved -> {
                            if (!Boolean.TRUE.equals(reserved)) {
                                return Mono.error(new EmailAlreadyExistsException(email));
                            }
                            User user = User.builder()
                                    .userId(userId)
                                    .email(email)
                                    .passwordHash(passwordHash)
                                    .createdAt(now)
                                    .build();
                            return userRepository.save(user)
                                    .flatMap(saved -> issueTokens(saved.getUserId(), saved.getEmail(), now));
                        }))
                .doOnSuccess(resp -> log.info("Registered user userId={} email={}", resp.userId(), resp.email()));
    }

    public Mono<AuthResponse> login(AuthRequest request) {
        String email = normalizeEmail(request.email());
        Instant now = clock.instant();

        return userByEmailRepository.findById(email)
                .switchIfEmpty(Mono.error(new InvalidCredentialsException("Invalid email or password")))
                .flatMap(user -> Mono.fromCallable(() -> passwordEncoder.matches(request.password(), user.getPasswordHash()))
                        .subscribeOn(Schedulers.boundedElastic())
                        .flatMap(matches -> {
                            if (!Boolean.TRUE.equals(matches)) {
                                return Mono.error(new InvalidCredentialsException("Invalid email or password"));
                            }
                            return issueTokens(user.getUserId(), user.getEmail(), now);
                        }))
                .doOnSuccess(resp -> log.info("User logged in userId={}", resp.userId()));
    }

    public Mono<AuthResponse> refresh(String rawRefreshToken) {
        Instant now = clock.instant();
        String tokenHash = TokenHashUtil.sha256Hex(rawRefreshToken);

        return refreshTokenRepository.findById(tokenHash)
                .switchIfEmpty(Mono.error(new InvalidCredentialsException("Invalid refresh token")))
                .flatMap(stored -> {
                    if (stored.isRevoked() || !stored.getExpiresAt().isAfter(now)) {
                        return Mono.error(new InvalidCredentialsException("Refresh token is expired or revoked"));
                    }

                    // Rotate: revoke old refresh token and issue a fresh pair.
                    stored.setRevoked(true);
                    return refreshTokenRepository.save(stored)
                            .then(userRepository.findById(stored.getUserId()))
                            .switchIfEmpty(Mono.error(new InvalidCredentialsException("User no longer exists")))
                            .flatMap(user -> issueTokens(user.getUserId(), user.getEmail(), now));
                });
    }

    public Mono<Void> logout(String rawRefreshToken) {
        String tokenHash = TokenHashUtil.sha256Hex(rawRefreshToken);
        return refreshTokenRepository.findById(tokenHash)
                .flatMap(stored -> {
                    stored.setRevoked(true);
                    return refreshTokenRepository.save(stored);
                })
                .then();
    }

    private Mono<AuthResponse> issueTokens(UUID userId, String email, Instant now) {
        String accessToken = jwtUtil.generateAccessToken(userId, email, now);
        String rawRefreshToken = TokenHashUtil.generateOpaqueToken();
        String refreshTokenHash = TokenHashUtil.sha256Hex(rawRefreshToken);

        RefreshToken entity = RefreshToken.builder()
                .tokenHash(refreshTokenHash)
                .userId(userId)
                .expiresAt(now.plus(refreshTokenTtl))
                .revoked(false)
                .createdAt(now)
                .build();

        return refreshTokenRepository.save(entity)
                .thenReturn(new AuthResponse(
                        userId,
                        email,
                        accessToken,
                        rawRefreshToken,
                        "Bearer",
                        jwtUtil.getAccessTokenTtlSeconds()
                ));
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
