package com.settlegrid.contracts.security;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;

/**
 * Constant-time HMAC-SHA256 internal service assertion generator and verifier.
 * Prevents lateral unauthenticated calls to /internal/** service ports.
 */
public final class ServiceAuthTokenUtil {
    public static final String SERVICE_AUTH_HEADER = "X-Service-Auth";
    private static final String HMAC_ALGO = "HmacSHA256";
    private static final long MAX_CLOCK_SKEW_SECONDS = 300L;

    private ServiceAuthTokenUtil() {
    }

    public static String issueToken(String callerServiceName, String sharedSecret, Instant now) {
        if (callerServiceName == null || callerServiceName.isBlank()) {
            throw new IllegalArgumentException("callerServiceName is required");
        }
        if (sharedSecret == null || sharedSecret.length() < 32) {
            throw new IllegalArgumentException("sharedSecret must be at least 32 characters");
        }
        String payload = callerServiceName + "|" + now.getEpochSecond();
        String encodedPayload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        byte[] sigBytes = hmacSha256(encodedPayload, sharedSecret);
        String encodedSig = Base64.getUrlEncoder().withoutPadding().encodeToString(sigBytes);
        return encodedPayload + "." + encodedSig;
    }

    public static Optional<String> verifyToken(String token, String sharedSecret, Instant now) {
        if (token == null || sharedSecret == null || sharedSecret.length() < 32) {
            return Optional.empty();
        }
        String[] parts = token.split("\\.");
        if (parts.length != 2) {
            return Optional.empty();
        }
        byte[] expectedSig = hmacSha256(parts[0], sharedSecret);
        byte[] actualSig;
        try {
            actualSig = Base64.getUrlDecoder().decode(parts[1]);
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
        if (!MessageDigest.isEqual(expectedSig, actualSig)) {
            return Optional.empty();
        }
        try {
            String decoded = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8);
            int sep = decoded.indexOf('|');
            if (sep <= 0) {
                return Optional.empty();
            }
            String serviceName = decoded.substring(0, sep);
            long issuedAt = Long.parseLong(decoded.substring(sep + 1));
            if (Math.abs(now.getEpochSecond() - issuedAt) > MAX_CLOCK_SKEW_SECONDS) {
                return Optional.empty();
            }
            return Optional.of(serviceName);
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    private static byte[] hmacSha256(String data, String secret) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGO);
            SecretKeySpec keySpec = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_ALGO);
            mac.init(keySpec);
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("HMAC-SHA256 failed", ex);
        }
    }
}
