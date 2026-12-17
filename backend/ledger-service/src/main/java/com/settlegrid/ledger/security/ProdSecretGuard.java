package com.settlegrid.ledger.security;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Fails fast if ledger-service boots in prod profile with dev defaults or placeholder secrets.
 */
@Component
@Profile("prod")
public class ProdSecretGuard {
    private final String jwtSecret;
    private final String internalSecret;
    private final String postgresPassword;

    public ProdSecretGuard(
            @Value("${settlegrid.security.jwt-secret}") String jwtSecret,
            @Value("${settlegrid.security.internal-service-secret}") String internalSecret,
            @Value("${spring.datasource.password}") String postgresPassword
    ) {
        this.jwtSecret = jwtSecret;
        this.internalSecret = internalSecret;
        this.postgresPassword = postgresPassword;
    }

    @PostConstruct
    public void validateProductionReadiness() {
        if (isWeakOrDefault(jwtSecret) || isWeakOrDefault(internalSecret)) {
            throw new IllegalStateException("Production secrets must be rotated (cannot use dev/placeholder values)");
        }
        if (postgresPassword == null || postgresPassword.length() < 12
                || postgresPassword.contains("SettleGridDev") || postgresPassword.contains("CHANGE_ME")) {
            throw new IllegalStateException("Production database password must be rotated");
        }
    }

    private static boolean isWeakOrDefault(String secret) {
        return secret == null
                || secret.length() < 32
                || secret.contains("SettleGridLocal")
                || secret.contains("SettleGridInternal")
                || secret.contains("CHANGE_ME");
    }
}
