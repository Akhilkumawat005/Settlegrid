package com.settlegrid.orchestrator.security;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Fails fast if the service boots with SPRING_PROFILES_ACTIVE=prod using dev defaults or demo seeding.
 */
@Component
@Profile("prod")
public class ProdSecretGuard {
    private final String jwtSecret;
    private final String internalSecret;
    private final String postgresPassword;
    private final String redisPassword;
    private final boolean demoEnabled;
    private final boolean cookieSecure;

    public ProdSecretGuard(
            @Value("${settlegrid.security.jwt-secret}") String jwtSecret,
            @Value("${settlegrid.security.internal-service-secret}") String internalSecret,
            @Value("${spring.datasource.password}") String postgresPassword,
            @Value("${spring.data.redis.password}") String redisPassword,
            @Value("${settlegrid.bootstrap.demo-enabled:false}") boolean demoEnabled,
            @Value("${settlegrid.security.cookie-secure:true}") boolean cookieSecure
    ) {
        this.jwtSecret = jwtSecret;
        this.internalSecret = internalSecret;
        this.postgresPassword = postgresPassword;
        this.redisPassword = redisPassword;
        this.demoEnabled = demoEnabled;
        this.cookieSecure = cookieSecure;
    }

    @PostConstruct
    public void validateProductionReadiness() {
        if (demoEnabled) {
            throw new IllegalStateException("BOOTSTRAP_DEMO_ENABLED must be false in prod profile");
        }
        if (!cookieSecure) {
            throw new IllegalStateException("COOKIE_SECURE must be true in prod profile");
        }
        if (isWeakOrDefault(jwtSecret) || isWeakOrDefault(internalSecret)) {
            throw new IllegalStateException("Production secrets must be rotated (cannot use dev/placeholder values)");
        }
        if (isWeakInfraPassword(postgresPassword) || isWeakInfraPassword(redisPassword)) {
            throw new IllegalStateException("Production database/redis passwords must be rotated");
        }
    }

    private static boolean isWeakOrDefault(String secret) {
        return secret == null
                || secret.length() < 32
                || secret.contains("SettleGridLocal")
                || secret.contains("SettleGridInternal")
                || secret.contains("CHANGE_ME");
    }

    private static boolean isWeakInfraPassword(String password) {
        return password == null
                || password.length() < 12
                || password.contains("SettleGridDev")
                || password.contains("CHANGE_ME");
    }
}
