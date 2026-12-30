package com.cronforge.auth.service;

import com.cronforge.auth.dto.AuthRequest;
import com.cronforge.auth.dto.AuthResponse;
import com.cronforge.auth.exception.EmailAlreadyExistsException;
import com.cronforge.auth.exception.InvalidCredentialsException;
import com.cronforge.auth.model.RefreshToken;
import com.cronforge.auth.model.User;
import com.cronforge.auth.model.UserByEmail;
import com.cronforge.auth.repository.RefreshTokenRepository;
import com.cronforge.auth.repository.UserByEmailRepository;
import com.cronforge.auth.repository.UserRegistrationRepository;
import com.cronforge.auth.repository.UserRepository;
import com.cronforge.auth.util.JwtUtil;
import com.cronforge.auth.util.TokenHashUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-30T08:00:00Z");
    private static final String TEST_SECRET = "test-secret-key-must-be-at-least-32-bytes-long";

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserByEmailRepository userByEmailRepository;

    @Mock
    private UserRegistrationRepository registrationRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    private PasswordEncoder passwordEncoder;
    private JwtUtil jwtUtil;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder();
        jwtUtil = new JwtUtil(TEST_SECRET, 15);
        authService = new AuthService(
                userRepository,
                userByEmailRepository,
                registrationRepository,
                refreshTokenRepository,
                passwordEncoder,
                jwtUtil,
                Duration.ofDays(7),
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC)
        );
    }

    @Test
    void registerNormalizesEmailHashesPasswordAndIssuesTokens() {
        when(registrationRepository.reserveEmailIfAbsent(eq("alice@cronforge.dev"), any(UUID.class), anyString(), eq(FIXED_NOW)))
                .thenReturn(Mono.just(true));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));

        AuthResponse response = authService.register(new AuthRequest("  Alice@CronForge.Dev ", "StrongPass123!")).block();

        assertThat(response).isNotNull();
        assertThat(response.email()).isEqualTo("alice@cronforge.dev");
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(jwtUtil.parseAndValidate(response.accessToken()).getSubject()).isEqualTo(response.userId().toString());

        ArgumentCaptor<RefreshToken> tokenCaptor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(tokenCaptor.capture());
        assertThat(tokenCaptor.getValue().getTokenHash())
                .isEqualTo(TokenHashUtil.sha256Hex(response.refreshToken()))
                .isNotEqualTo(response.refreshToken());
    }

    @Test
    void registerRejectsDuplicateEmailViaLwt() {
        when(registrationRepository.reserveEmailIfAbsent(eq("bob@cronforge.dev"), any(UUID.class), anyString(), eq(FIXED_NOW)))
                .thenReturn(Mono.just(false));

        assertThatThrownBy(() -> authService.register(new AuthRequest("bob@cronforge.dev", "StrongPass123!")).block())
                .isInstanceOf(EmailAlreadyExistsException.class);
        verify(userRepository, never()).save(any());
    }

    @Test
    void loginRejectsWrongPassword() {
        String hash = passwordEncoder.encode("CorrectPass!");
        UserByEmail user = new UserByEmail("carol@cronforge.dev", UUID.randomUUID(), hash, FIXED_NOW);
        when(userByEmailRepository.findById("carol@cronforge.dev")).thenReturn(Mono.just(user));

        assertThatThrownBy(() -> authService.login(new AuthRequest("carol@cronforge.dev", "WrongPass!")).block())
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Invalid email or password");
    }

    @Test
    void refreshRotatesOldTokenAndIssuesNewPair() {
        UUID userId = UUID.randomUUID();
        String oldRaw = TokenHashUtil.generateOpaqueToken();
        String oldHash = TokenHashUtil.sha256Hex(oldRaw);
        RefreshToken stored = RefreshToken.builder()
                .tokenHash(oldHash)
                .userId(userId)
                .expiresAt(FIXED_NOW.plus(Duration.ofDays(1)))
                .revoked(false)
                .createdAt(FIXED_NOW.minus(Duration.ofDays(1)))
                .build();
        User user = User.builder()
                .userId(userId)
                .email("dana@cronforge.dev")
                .passwordHash("hash")
                .createdAt(FIXED_NOW)
                .build();

        when(refreshTokenRepository.findById(oldHash)).thenReturn(Mono.just(stored));
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(userRepository.findById(userId)).thenReturn(Mono.just(user));

        AuthResponse rotated = authService.refresh(oldRaw).block();

        assertThat(rotated).isNotNull();
        assertThat(rotated.refreshToken()).isNotEqualTo(oldRaw);
        assertThat(stored.isRevoked()).isTrue();
        verify(refreshTokenRepository, times(2)).save(any(RefreshToken.class));
    }

    @Test
    void refreshRejectsRevokedOrExpiredToken() {
        String raw = TokenHashUtil.generateOpaqueToken();
        String hash = TokenHashUtil.sha256Hex(raw);
        RefreshToken revoked = RefreshToken.builder()
                .tokenHash(hash)
                .userId(UUID.randomUUID())
                .expiresAt(FIXED_NOW.plus(Duration.ofDays(1)))
                .revoked(true)
                .createdAt(FIXED_NOW)
                .build();

        when(refreshTokenRepository.findById(hash)).thenReturn(Mono.just(revoked));

        assertThatThrownBy(() -> authService.refresh(raw).block())
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessageContaining("revoked");
    }
}
