package com.settlegrid.clearing.repository;

import com.settlegrid.clearing.domain.WebhookDeliveryEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface WebhookDeliveryRepository extends JpaRepository<WebhookDeliveryEntity, UUID> {
    List<WebhookDeliveryEntity> findTop50ByOrderByCreatedAtDesc();

    List<WebhookDeliveryEntity> findTop50ByEndpointIdInOrderByCreatedAtDesc(Collection<UUID> endpointIds);
}
