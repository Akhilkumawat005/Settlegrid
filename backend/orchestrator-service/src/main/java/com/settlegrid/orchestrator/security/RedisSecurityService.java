package com.settlegrid.orchestrator.security;

import com.settlegrid.contracts.error.DomainException;
import com.settlegrid.contracts.error.ErrorCode;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

/**
 * Redis-backed atomic Lua rate limiting, JTI revocation store, and daily account velocity tracker.
 */
@Service
public class RedisSecurityService {
    private static final DefaultRedisScript<Long> RATE_LIMIT_LUA = new DefaultRedisScript<>(
            """
            local current = redis.call('INCR', KEYS[1])
            if current == 1 then
                redis.call('EXPIRE', KEYS[1], tonumber(ARGV[1]))
            end
            return current
            """,
            Long.class
    );

    private final StringRedisTemplate redisTemplate;

    public RedisSecurityService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public boolean allowRequest(String bucketKey, int maxPerMinute) {
        try {
            Long count = redisTemplate.execute(RATE_LIMIT_LUA, List.of(bucketKey), "60");
            return count == null || count <= maxPerMinute;
        } catch (Exception ex) {
            return true;
        }
    }

    public void revokeJti(String jti, Duration remainingTtl) {
        if (jti == null || jti.isBlank()) {
            return;
        }
        try {
            Duration ttl = remainingTtl.isNegative() || remainingTtl.isZero()
                    ? Duration.ofMinutes(15)
                    : remainingTtl;
            redisTemplate.opsForValue().set("revoked:jti:" + jti, "1", ttl);
        } catch (Exception ignored) {
            // Best-effort revocation if Redis is temporarily unreachable
        }
    }

    public boolean isJtiRevoked(String jti) {
        if (jti == null || jti.isBlank()) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(redisTemplate.hasKey("revoked:jti:" + jti));
        } catch (Exception ex) {
            return false;
        }
    }

    public void checkAndRecordDailyVelocity(UUID accountId, BigDecimal amount, BigDecimal dailyLimit) {
        String key = "velocity:" + accountId + ":" + LocalDate.now(ZoneOffset.UTC);
        try {
            String raw = redisTemplate.opsForValue().get(key);
            BigDecimal current = raw != null ? new BigDecimal(raw) : BigDecimal.ZERO;
            BigDecimal next = current.add(amount);
            if (next.compareTo(dailyLimit) > 0) {
                throw new DomainException(
                        ErrorCode.VELOCITY_LIMIT_EXCEEDED,
                        "Daily account velocity limit (" + dailyLimit.toPlainString() + ") exceeded"
                );
            }
            redisTemplate.opsForValue().set(key, next.toPlainString(), Duration.ofHours(25));
        } catch (DomainException ex) {
            throw ex;
        } catch (Exception ignored) {
            if (amount.compareTo(dailyLimit) > 0) {
                throw new DomainException(
                        ErrorCode.VELOCITY_LIMIT_EXCEEDED,
                        "Transfer amount exceeds daily velocity limit"
                );
            }
        }
    }
}
