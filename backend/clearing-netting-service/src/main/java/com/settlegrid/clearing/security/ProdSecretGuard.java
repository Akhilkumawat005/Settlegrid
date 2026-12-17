package com.settlegrid.clearing.security;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Fails fast if clearing-netting-service boots in prod profile with dev secrets or permissive SSRF settings.
 */
@Component
@Profile("prod")
public class ProdSecretGuard {
    private final String jwtSecret;
    private final String internalSecret;
    private final String webhookEncryptionKey;
    private final String postgresPassword;
    private final boolean allowPrivateWebhookTargets;

    public ProdSecretGuard(
            @Value("${settlegrid.security.jwt-secret}") String jwtSecret,
            @Value("${settlegrid.security.internal-service-secret}") String internalSecret,
            @Value("${settlegrid.webhooks.encryption-key}") String webhookEncryptionKey,
            @Value("${spring.datasource.password}") String postgresPassword,
            @Value("${settlegrid.webhooks.allow-private-targets-for-test:false}") boolean allowPrivateWebhookTargets
    ) {
        this.jwtSecret = jwtSecret;
        this.internalSecret = internalSecret;
        this.webhookEncryptionKey = webhookEncryptionKey;
        this.postgresPassword = postgresPassword;
        this.allowPrivateWebhookTargets = allowPrivateWebhookTargets;
    }

    @PostConstruct
    public void validateProductionReadiness() {
        if (allowPrivateWebhookTargets) {
            throw new IllegalStateException("WEBHOOK_ALLOW_PRIVATE_TARGETS_FOR_TEST must be false in prod profile");
        }
        if (isWeakOrDefault(jwtSecret) || isWeakOrDefault(internalSecret) || isWeakOrDefault(webhookEncryptionKey)) {
            throw new IllegalStateException("Production secrets and webhook key must be rotated");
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
                || secret.contains("SettleGridAes256")
                || secret.contains("CHANGE_ME");
    }
}
