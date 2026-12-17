package com.settlegrid.clearing.domain;

import com.settlegrid.contracts.domain.ClearingStatus;
import com.settlegrid.contracts.domain.CurrencyCode;
import com.settlegrid.contracts.domain.RailType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "clearing_instructions")
public class ClearingInstructionEntity {
    @Id
    private UUID id;

    @Column(name = "saga_id", nullable = false, unique = true)
    private UUID sagaId;

    @Column(name = "correlation_id", nullable = false, length = 128)
    private String correlationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "rail_type", nullable = false, length = 32)
    private RailType railType;

    @Column(name = "source_account_id", nullable = false)
    private UUID sourceAccountId;

    @Column(name = "target_account_id", nullable = false)
    private UUID targetAccountId;

    @Column(name = "source_account_number", nullable = false, length = 64)
    private String sourceAccountNumber;

    @Column(name = "target_account_number", nullable = false, length = 64)
    private String targetAccountNumber;

    @Column(name = "source_institution", nullable = false, length = 32)
    private String sourceInstitution;

    @Column(name = "target_institution", nullable = false, length = 32)
    private String targetInstitution;

    @Column(name = "clearing_shard_index", nullable = false)
    private int clearingShardIndex;

    @Column(name = "amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(name = "fee_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal feeAmount;

    @Enumerated(EnumType.STRING)
    @Column(name = "currency", nullable = false, length = 3)
    private CurrencyCode currency;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private ClearingStatus status;

    @Column(name = "iso_msg_id", nullable = false, length = 64)
    private String isoMsgId;

    @Column(name = "pacs008_xml", nullable = false, columnDefinition = "TEXT")
    private String pacs008Xml;

    @Column(name = "pacs002_code", length = 16)
    private String pacs002Code;

    @Column(name = "failure_reason", length = 255)
    private String failureReason;

    @Column(name = "duplicate_callback_detected", nullable = false)
    private boolean duplicateCallbackDetected;

    @Column(name = "netting_batch_id")
    private UUID nettingBatchId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ClearingInstructionEntity() {
    }

    public ClearingInstructionEntity(
            UUID id,
            UUID sagaId,
            String correlationId,
            RailType railType,
            UUID sourceAccountId,
            UUID targetAccountId,
            String sourceAccountNumber,
            String targetAccountNumber,
            String sourceInstitution,
            String targetInstitution,
            int clearingShardIndex,
            BigDecimal amount,
            BigDecimal feeAmount,
            CurrencyCode currency,
            ClearingStatus status,
            String isoMsgId,
            String pacs008Xml,
            String pacs002Code,
            String failureReason,
            boolean duplicateCallbackDetected,
            Instant createdAt
    ) {
        this.id = id;
        this.sagaId = sagaId;
        this.correlationId = correlationId;
        this.railType = railType;
        this.sourceAccountId = sourceAccountId;
        this.targetAccountId = targetAccountId;
        this.sourceAccountNumber = sourceAccountNumber;
        this.targetAccountNumber = targetAccountNumber;
        this.sourceInstitution = sourceInstitution;
        this.targetInstitution = targetInstitution;
        this.clearingShardIndex = clearingShardIndex;
        this.amount = amount;
        this.feeAmount = feeAmount;
        this.currency = currency;
        this.status = status;
        this.isoMsgId = isoMsgId;
        this.pacs008Xml = pacs008Xml;
        this.pacs002Code = pacs002Code;
        this.failureReason = failureReason;
        this.duplicateCallbackDetected = duplicateCallbackDetected;
        this.createdAt = createdAt;
        this.updatedAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getSagaId() {
        return sagaId;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public RailType getRailType() {
        return railType;
    }

    public UUID getSourceAccountId() {
        return sourceAccountId;
    }

    public UUID getTargetAccountId() {
        return targetAccountId;
    }

    public String getSourceAccountNumber() {
        return sourceAccountNumber;
    }

    public String getTargetAccountNumber() {
        return targetAccountNumber;
    }

    public String getSourceInstitution() {
        return sourceInstitution;
    }

    public String getTargetInstitution() {
        return targetInstitution;
    }

    public int getClearingShardIndex() {
        return clearingShardIndex;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public BigDecimal getFeeAmount() {
        return feeAmount;
    }

    public CurrencyCode getCurrency() {
        return currency;
    }

    public ClearingStatus getStatus() {
        return status;
    }

    public void setStatus(ClearingStatus status) {
        this.status = status;
        this.updatedAt = Instant.now();
    }

    public String getIsoMsgId() {
        return isoMsgId;
    }

    public String getPacs008Xml() {
        return pacs008Xml;
    }

    public String getPacs002Code() {
        return pacs002Code;
    }

    public void setPacs002Code(String pacs002Code) {
        this.pacs002Code = pacs002Code;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public boolean isDuplicateCallbackDetected() {
        return duplicateCallbackDetected;
    }

    public UUID getNettingBatchId() {
        return nettingBatchId;
    }

    public void setNettingBatchId(UUID nettingBatchId) {
        this.nettingBatchId = nettingBatchId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
