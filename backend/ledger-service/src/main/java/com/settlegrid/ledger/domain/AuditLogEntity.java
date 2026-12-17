package com.settlegrid.ledger.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "audit_logs")
public class AuditLogEntity {
    @Id
    private UUID id;

    @Column(name = "seq_num", nullable = false, unique = true)
    private long seqNum;

    @Column(name = "event_type", nullable = false, length = 64)
    private String eventType;

    @Column(name = "actor_masked", nullable = false, length = 128)
    private String actorMasked;

    @Column(name = "correlation_id", nullable = false, length = 128)
    private String correlationId;

    @Column(name = "payload_hash", nullable = false, length = 64)
    private String payloadHash;

    @Column(name = "prev_hash", nullable = false, length = 64)
    private String prevHash;

    @Column(name = "chain_hash", nullable = false, length = 64)
    private String chainHash;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AuditLogEntity() {
    }

    public AuditLogEntity(
            UUID id,
            long seqNum,
            String eventType,
            String actorMasked,
            String correlationId,
            String payloadHash,
            String prevHash,
            String chainHash,
            Instant createdAt
    ) {
        this.id = id;
        this.seqNum = seqNum;
        this.eventType = eventType;
        this.actorMasked = actorMasked;
        this.correlationId = correlationId;
        this.payloadHash = payloadHash;
        this.prevHash = prevHash;
        this.chainHash = chainHash;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public long getSeqNum() {
        return seqNum;
    }

    public String getEventType() {
        return eventType;
    }

    public String getActorMasked() {
        return actorMasked;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public String getPayloadHash() {
        return payloadHash;
    }

    public String getPrevHash() {
        return prevHash;
    }

    public String getChainHash() {
        return chainHash;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
