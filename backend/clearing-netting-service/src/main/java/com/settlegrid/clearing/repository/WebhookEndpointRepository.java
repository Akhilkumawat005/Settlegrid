package com.settlegrid.clearing.repository;

import com.settlegrid.clearing.domain.WebhookEndpointEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface WebhookEndpointRepository extends JpaRepository<WebhookEndpointEntity, UUID> {
    List<WebhookEndpointEntity> findByOwnerUserIdOrderByCreatedAtDesc(UUID ownerUserId);

    List<WebhookEndpointEntity> findByActiveTrue();
}
