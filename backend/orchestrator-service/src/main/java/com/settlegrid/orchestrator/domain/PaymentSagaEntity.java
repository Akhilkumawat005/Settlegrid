package com.settlegrid.orchestrator.domain;

import com.settlegrid.contracts.domain.CurrencyCode;
import com.settlegrid.contracts.domain.RailType;
import com.settlegrid.contracts.domain.SagaState;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payment_sagas")
public class PaymentSagaEntity {
    @Id
    private UUID id;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 128)
    private String idempotencyKey;

    @Column(name = "correlation_id", nullable = false, length = 128)
    private String correlationId;

    @Column(name = "initiator_user_id", nullable = false)
    private UUID initiatorUserId;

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

    @Column(name = "amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(name = "fee_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal feeAmount;

    @Enumerated(EnumType.STRING)
    @Column(name = "currency", nullable = false, length = 3)
    private CurrencyCode currency;

    @Enumerated(EnumType.STRING)
    @Column(name = "rail_type", nullable = false, length = 32)
    private RailType railType;

    @Enumerated(EnumType.STRING)
    @Column(name = "state", nullable = false, length = 32)
    private SagaState state;

    @Column(name = "clearing_shard_index")
    private Integer clearingShardIndex;

    @Column(name = "reservation_journal_id")
    private UUID reservationJournalId;

    @Column(name = "settlement_journal_id")
    private UUID settlementJournalId;

    @Column(name = "compensation_journal_id")
    private UUID compensationJournalId;

    @Column(name = "clearing_instruction_id")
    private UUID clearingInstructionId;

    @Column(name = "failure_code", length = 64)
    private String failureCode;

    @Column(name = "failure_reason", length = 255)
    private String failureReason;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PaymentSagaEntity() {
    }

    public PaymentSagaEntity(
            UUID id,
            String idempotencyKey,
            String correlationId,
            UUID initiatorUserId,
            UUID sourceAccountId,
            UUID targetAccountId,
            String sourceAccountNumber,
            String targetAccountNumber,
            String sourceInstitution,
            String targetInstitution,
            BigDecimal amount,
            BigDecimal feeAmount,
            CurrencyCode currency,
            RailType railType,
            SagaState state,
            Instant createdAt
    ) {
        this.id = id;
        this.idempotencyKey = idempotencyKey;
        this.correlationId = correlationId;
        this.initiatorUserId = initiatorUserId;
        this.sourceAccountId = sourceAccountId;
        this.targetAccountId = targetAccountId;
        this.sourceAccountNumber = sourceAccountNumber;
        this.targetAccountNumber = targetAccountNumber;
        this.sourceInstitution = sourceInstitution;
        this.targetInstitution = targetInstitution;
        this.amount = amount;
        this.feeAmount = feeAmount;
        this.currency = currency;
        this.railType = railType;
        this.state = state;
        this.createdAt = createdAt;
        this.updatedAt = createdAt;
    }

    public void advanceTo(SagaState nextState) {
        this.state = this.state.transitionTo(nextState);
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public UUID getInitiatorUserId() {
        return initiatorUserId;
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

    public BigDecimal getAmount() {
        return amount;
    }

    public BigDecimal getFeeAmount() {
        return feeAmount;
    }

    public CurrencyCode getCurrency() {
        return currency;
    }

    public RailType getRailType() {
        return railType;
    }

    public SagaState getState() {
        return state;
    }

    public Integer getClearingShardIndex() {
        return clearingShardIndex;
    }

    public void setClearingShardIndex(Integer clearingShardIndex) {
        this.clearingShardIndex = clearingShardIndex;
    }

    public UUID getReservationJournalId() {
        return reservationJournalId;
    }

    public void setReservationJournalId(UUID reservationJournalId) {
        this.reservationJournalId = reservationJournalId;
    }

    public UUID getSettlementJournalId() {
        return settlementJournalId;
    }

    public void setSettlementJournalId(UUID settlementJournalId) {
        this.settlementJournalId = settlementJournalId;
    }

    public UUID getCompensationJournalId() {
        return compensationJournalId;
    }

    public void setCompensationJournalId(UUID compensationJournalId) {
        this.compensationJournalId = compensationJournalId;
    }

    public UUID getClearingInstructionId() {
        return clearingInstructionId;
    }

    public void setClearingInstructionId(UUID clearingInstructionId) {
        this.clearingInstructionId = clearingInstructionId;
    }

    public String getFailureCode() {
        return failureCode;
    }

    public void setFailureCode(String failureCode) {
        this.failureCode = failureCode;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public void setFailureReason(String failureReason) {
        this.failureReason = failureReason;
    }

    public Long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
