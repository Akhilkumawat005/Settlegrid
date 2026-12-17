package com.settlegrid.clearing.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "webhook_endpoints")
public class WebhookEndpointEntity {
    @Id
    private UUID id;

    @Column(name = "owner_user_id", nullable = false)
    private UUID ownerUserId;

    @Column(name = "target_url", nullable = false, length = 512)
    private String targetUrl;

    @Column(name = "secret_ciphertext", nullable = false, columnDefinition = "TEXT")
    private String secretCiphertext;

    @Column(name = "secret_iv", nullable = false, length = 64)
    private String secretIv;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected WebhookEndpointEntity() {
    }

    public WebhookEndpointEntity(
            UUID id,
            UUID ownerUserId,
            String targetUrl,
            String secretCiphertext,
            String secretIv,
            boolean active,
            Instant createdAt
    ) {
        this.id = id;
        this.ownerUserId = ownerUserId;
        this.targetUrl = targetUrl;
        this.secretCiphertext = secretCiphertext;
        this.secretIv = secretIv;
        this.active = active;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOwnerUserId() {
        return ownerUserId;
    }

    public String getTargetUrl() {
        return targetUrl;
    }

    public String getSecretCiphertext() {
        return secretCiphertext;
    }

    public String getSecretIv() {
        return secretIv;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
