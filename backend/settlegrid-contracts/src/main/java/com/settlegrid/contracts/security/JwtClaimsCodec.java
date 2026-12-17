package com.settlegrid.contracts.security;

import com.settlegrid.contracts.domain.Role;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;

/**
 * Shared JWT token builder and parser ensuring consistent issuer, audience, JTI, and role claims.
 */
public final class JwtClaimsCodec {
    private final SecretKey key;
    private final String issuer;
    private final String audience;

    public JwtClaimsCodec(String secret, String issuer, String audience) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalArgumentException("JWT secret must be at least 32 bytes");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.issuer = issuer;
        this.audience = audience;
    }

    public String issueAccessToken(
            UUID userId,
            String email,
            Role role,
            String institutionCode,
            long ttlSeconds,
            Instant now
    ) {
        String jti = UUID.randomUUID().toString();
        return Jwts.builder()
                .id(jti)
                .subject(userId.toString())
                .issuer(issuer)
                .audience().add(audience).and()
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(ttlSeconds)))
                .claim("email", email)
                .claim("role", role.name())
                .claim("inst", institutionCode)
                .signWith(key)
                .compact();
    }

    public Optional<ParsedToken> parseAndVerify(String bearerToken) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .requireIssuer(issuer)
                    .requireAudience(audience)
                    .build()
                    .parseSignedClaims(bearerToken)
                    .getPayload();
            UUID userId = UUID.fromString(claims.getSubject());
            String email = claims.get("email", String.class);
            Role role = Role.valueOf(claims.get("role", String.class));
            String inst = claims.get("inst", String.class);
            Instant exp = claims.getExpiration().toInstant();
            return Optional.of(new ParsedToken(
                    claims.getId(),
                    new AuthenticatedPrincipal(userId, email, role, inst != null ? inst : "INST_DEFAULT"),
                    exp
            ));
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    public record ParsedToken(String jti, AuthenticatedPrincipal principal, Instant expiresAt) {
    }
}
