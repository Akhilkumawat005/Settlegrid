package com.settlegrid.clearing.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "chaos_config")
public class ChaosConfigEntity {
    @Id
    private String id;

    @Column(name = "inject_timeout", nullable = false)
    private boolean injectTimeout;

    @Column(name = "inject_rejection", nullable = false)
    private boolean injectRejection;

    @Column(name = "inject_duplicate_callback", nullable = false)
    private boolean injectDuplicateCallback;

    @Column(name = "simulated_latency_ms", nullable = false)
    private int simulatedLatencyMs;

    @Column(name = "rejection_reason_code", nullable = false, length = 16)
    private String rejectionReasonCode;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ChaosConfigEntity() {
    }

    public ChaosConfigEntity(
            String id,
            boolean injectTimeout,
            boolean injectRejection,
            boolean injectDuplicateCallback,
            int simulatedLatencyMs,
            String rejectionReasonCode,
            Instant updatedAt
    ) {
        this.id = id;
        this.injectTimeout = injectTimeout;
        this.injectRejection = injectRejection;
        this.injectDuplicateCallback = injectDuplicateCallback;
        this.simulatedLatencyMs = simulatedLatencyMs;
        this.rejectionReasonCode = rejectionReasonCode;
        this.updatedAt = updatedAt;
    }

    public String getId() {
        return id;
    }

    public boolean isInjectTimeout() {
        return injectTimeout;
    }

    public void setInjectTimeout(boolean injectTimeout) {
        this.injectTimeout = injectTimeout;
    }

    public boolean isInjectRejection() {
        return injectRejection;
    }

    public void setInjectRejection(boolean injectRejection) {
        this.injectRejection = injectRejection;
    }

    public boolean isInjectDuplicateCallback() {
        return injectDuplicateCallback;
    }

    public void setInjectDuplicateCallback(boolean injectDuplicateCallback) {
        this.injectDuplicateCallback = injectDuplicateCallback;
    }

    public int getSimulatedLatencyMs() {
        return simulatedLatencyMs;
    }

    public void setSimulatedLatencyMs(int simulatedLatencyMs) {
        this.simulatedLatencyMs = simulatedLatencyMs;
    }

    public String getRejectionReasonCode() {
        return rejectionReasonCode;
    }

    public void setRejectionReasonCode(String rejectionReasonCode) {
        this.rejectionReasonCode = rejectionReasonCode;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
