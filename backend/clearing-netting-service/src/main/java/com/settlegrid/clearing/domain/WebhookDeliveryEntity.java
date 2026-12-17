package com.settlegrid.clearing.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "webhook_deliveries")
public class WebhookDeliveryEntity {
    @Id
    private UUID id;

    @Column(name = "endpoint_id", nullable = false)
    private UUID endpointId;

    @Column(name = "event_type", nullable = false, length = 64)
    private String eventType;

    @Column(name = "correlation_id", nullable = false, length = 128)
    private String correlationId;

    @Column(name = "payload_json", nullable = false, columnDefinition = "TEXT")
    private String payloadJson;

    @Column(name = "signature_header", nullable = false, length = 128)
    private String signatureHeader;

    @Column(name = "http_status")
    private Integer httpStatus;

    @Column(name = "status", nullable = false, length = 24)
    private String status;

    @Column(name = "error_message", length = 255)
    private String errorMessage;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected WebhookDeliveryEntity() {
    }

    public WebhookDeliveryEntity(
            UUID id,
            UUID endpointId,
            String eventType,
            String correlationId,
            String payloadJson,
            String signatureHeader,
            Integer httpStatus,
            String status,
            String errorMessage,
            Instant createdAt
    ) {
        this.id = id;
        this.endpointId = endpointId;
        this.eventType = eventType;
        this.correlationId = correlationId;
        this.payloadJson = payloadJson;
        this.signatureHeader = signatureHeader;
        this.httpStatus = httpStatus;
        this.status = status;
        this.errorMessage = errorMessage;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getEndpointId() {
        return endpointId;
    }

    public String getEventType() {
        return eventType;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public String getPayloadJson() {
        return payloadJson;
    }

    public String getSignatureHeader() {
        return signatureHeader;
    }

    public Integer getHttpStatus() {
        return httpStatus;
    }

    public String getStatus() {
        return status;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
