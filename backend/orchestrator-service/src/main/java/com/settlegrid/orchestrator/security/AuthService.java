package com.settlegrid.orchestrator.security;

import com.settlegrid.contracts.crypto.DigestUtil;
import com.settlegrid.contracts.domain.Role;
import com.settlegrid.contracts.error.DomainException;
import com.settlegrid.contracts.error.ErrorCode;
import com.settlegrid.contracts.security.JwtClaimsCodec;
import com.settlegrid.orchestrator.domain.RefreshTokenEntity;
import com.settlegrid.orchestrator.domain.UserEntity;
import com.settlegrid.orchestrator.repository.RefreshTokenRepository;
import com.settlegrid.orchestrator.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

/**
 * Identity service implementing BCrypt authentication, brute-force lockout, privilege-escalation
 * blocking on public registration, and refresh-token rotation with family theft detection.
 */
@Service
public class AuthService {
    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final Duration LOCKOUT_DURATION = Duration.ofMinutes(15);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtClaimsCodec jwtCodec;
    private final RedisSecurityService redisSecurityService;
    private final long accessTtlSeconds;
    private final long refreshTtlSeconds;

    public AuthService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtClaimsCodec jwtCodec,
            RedisSecurityService redisSecurityService,
            @Value("${settlegrid.security.access-ttl-seconds:900}") long accessTtlSeconds,
            @Value("${settlegrid.security.refresh-ttl-seconds:604800}") long refreshTtlSeconds
    ) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtCodec = jwtCodec;
        this.redisSecurityService = redisSecurityService;
        this.accessTtlSeconds = accessTtlSeconds;
        this.refreshTtlSeconds = refreshTtlSeconds;
    }

    @Transactional
    public UserProfile registerPublicUser(String email, String password, String fullName, Role requestedRole) {
        Role role = requestedRole != null ? requestedRole : Role.CUSTOMER;
        if (role != Role.CUSTOMER && role != Role.MERCHANT) {
            throw new DomainException(
                    ErrorCode.PRIVILEGE_ESCALATION_DENIED,
                    "Public registration is restricted to CUSTOMER and MERCHANT roles"
            );
        }
        String normalizedEmail = email.trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new DomainException(ErrorCode.DUPLICATE_RESOURCE, "Email is already registered");
        }
        UserEntity user = new UserEntity(
                UUID.randomUUID(),
                normalizedEmail,
                passwordEncoder.encode(password),
                fullName.trim(),
                role,
                role == Role.MERCHANT ? "INST_MERCH" : "INST_RETAIL",
                Instant.now()
        );
        userRepository.save(user);
        return toProfile(user);
    }

    @Transactional
    public AuthSession login(String email, String password) {
        UserEntity user = userRepository.findByEmailIgnoreCase(email.trim())
                .orElseThrow(() -> new DomainException(ErrorCode.INVALID_CREDENTIALS, "Invalid email or password"));

        Instant now = Instant.now();
        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(now)) {
            throw new DomainException(
                    ErrorCode.ACCOUNT_LOCKED,
                    "Account locked due to repeated failed attempts. Retry after " + user.getLockedUntil()
            );
        }

        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            int nextAttempts = user.getFailedAttempts() + 1;
            user.setFailedAttempts(nextAttempts);
            if (nextAttempts >= MAX_FAILED_ATTEMPTS) {
                user.setLockedUntil(now.plus(LOCKOUT_DURATION));
                user.setFailedAttempts(0);
            }
            userRepository.save(user);
            throw new DomainException(ErrorCode.INVALID_CREDENTIALS, "Invalid email or password");
        }

        if (user.getFailedAttempts() > 0 || user.getLockedUntil() != null) {
            user.setFailedAttempts(0);
            user.setLockedUntil(null);
            userRepository.save(user);
        }

        String accessToken = jwtCodec.issueAccessToken(
                user.getId(), user.getEmail(), user.getRole(), user.getInstitutionCode(), accessTtlSeconds, now);
        String rawRefresh = generateSecureRefreshToken();
        RefreshTokenEntity refreshEntity = new RefreshTokenEntity(
                UUID.randomUUID(),
                user.getId(),
                UUID.randomUUID(),
                DigestUtil.sha256Hex(rawRefresh),
                now.plusSeconds(refreshTtlSeconds),
                now
        );
        refreshTokenRepository.save(refreshEntity);

        return new AuthSession(accessToken, rawRefresh, accessTtlSeconds, toProfile(user));
    }

    @Transactional
    public AuthSession rotateRefreshToken(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new DomainException(ErrorCode.UNAUTHORIZED, "Missing refresh cookie");
        }
        String hash = DigestUtil.sha256Hex(rawRefreshToken);
        RefreshTokenEntity existing = refreshTokenRepository.findByTokenHash(hash)
                .orElseThrow(() -> new DomainException(ErrorCode.UNAUTHORIZED, "Invalid refresh token"));

        Instant now = Instant.now();
        if (existing.isRevoked() || existing.getExpiresAt().isBefore(now)) {
            refreshTokenRepository.revokeFamily(existing.getFamilyId());
            throw new DomainException(
                    ErrorCode.UNAUTHORIZED,
                    "Refresh token reuse or expiration detected; token family revoked"
            );
        }

        UserEntity user = userRepository.findById(existing.getUserId())
                .orElseThrow(() -> new DomainException(ErrorCode.UNAUTHORIZED, "User not found"));

        String nextRawRefresh = generateSecureRefreshToken();
        UUID nextId = UUID.randomUUID();
        existing.setRevoked(true);
        existing.setReplacedById(nextId);
        refreshTokenRepository.save(existing);

        RefreshTokenEntity nextEntity = new RefreshTokenEntity(
                nextId,
                user.getId(),
                existing.getFamilyId(),
                DigestUtil.sha256Hex(nextRawRefresh),
                now.plusSeconds(refreshTtlSeconds),
                now
        );
        refreshTokenRepository.save(nextEntity);

        String accessToken = jwtCodec.issueAccessToken(
                user.getId(), user.getEmail(), user.getRole(), user.getInstitutionCode(), accessTtlSeconds, now);
        return new AuthSession(accessToken, nextRawRefresh, accessTtlSeconds, toProfile(user));
    }

    @Transactional
    public void logout(String accessJti, Instant accessExpiresAt, String rawRefreshToken) {
        if (accessJti != null) {
            Duration remaining = accessExpiresAt != null
                    ? Duration.between(Instant.now(), accessExpiresAt)
                    : Duration.ofSeconds(accessTtlSeconds);
            redisSecurityService.revokeJti(accessJti, remaining);
        }
        if (rawRefreshToken != null && !rawRefreshToken.isBlank()) {
            Optional<RefreshTokenEntity> found = refreshTokenRepository
                    .findByTokenHash(DigestUtil.sha256Hex(rawRefreshToken));
            found.ifPresent(token -> refreshTokenRepository.revokeFamily(token.getFamilyId()));
        }
    }

    private static String generateSecureRefreshToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static UserProfile toProfile(UserEntity user) {
        return new UserProfile(
                user.getId(), user.getEmail(), user.getFullName(), user.getRole(), user.getInstitutionCode());
    }

    public record UserProfile(UUID id, String email, String fullName, Role role, String institutionCode) {
    }

    public record AuthSession(String accessToken, String refreshToken, long expiresInSeconds, UserProfile user) {
    }
}
