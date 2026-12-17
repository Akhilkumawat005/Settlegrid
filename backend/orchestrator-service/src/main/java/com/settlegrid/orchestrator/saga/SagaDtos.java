package com.settlegrid.orchestrator.saga;

import com.settlegrid.contracts.domain.CurrencyCode;
import com.settlegrid.contracts.domain.RailType;
import com.settlegrid.contracts.domain.SagaState;
import com.settlegrid.orchestrator.domain.OutboxEventEntity;
import com.settlegrid.orchestrator.domain.OutboxStatus;
import com.settlegrid.orchestrator.domain.PaymentSagaEntity;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class SagaDtos {
    private SagaDtos() {
    }

    public record InitiatePaymentRequest(
            @NotNull UUID sourceAccountId,
            @NotNull UUID targetAccountId,
            @NotNull @DecimalMin("0.0100") BigDecimal amount,
            @NotNull CurrencyCode currency,
            @NotNull RailType railType,
            String memo
    ) {
    }

    public record SagaView(
            UUID id,
            String idempotencyKey,
            String correlationId,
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
            Integer clearingShardIndex,
            UUID reservationJournalId,
            UUID settlementJournalId,
            UUID compensationJournalId,
            UUID clearingInstructionId,
            String failureCode,
            String failureReason,
            boolean idempotentReplay,
            Instant createdAt,
            Instant updatedAt
    ) {
        public static SagaView from(PaymentSagaEntity e, boolean replay) {
            return new SagaView(
                    e.getId(), e.getIdempotencyKey(), e.getCorrelationId(),
                    e.getSourceAccountId(), e.getTargetAccountId(),
                    e.getSourceAccountNumber(), e.getTargetAccountNumber(),
                    e.getSourceInstitution(), e.getTargetInstitution(),
                    e.getAmount(), e.getFeeAmount(), e.getCurrency(), e.getRailType(),
                    e.getState(), e.getClearingShardIndex(),
                    e.getReservationJournalId(), e.getSettlementJournalId(),
                    e.getCompensationJournalId(), e.getClearingInstructionId(),
                    e.getFailureCode(), e.getFailureReason(),
                    replay, e.getCreatedAt(), e.getUpdatedAt()
            );
        }
    }

    public record OutboxEventView(
            UUID id,
            UUID aggregateId,
            String eventType,
            OutboxStatus status,
            int attemptCount,
            Instant nextAttemptAt,
            String lastError,
            Instant createdAt
    ) {
        public static OutboxEventView from(OutboxEventEntity e) {
            return new OutboxEventView(
                    e.getId(), e.getAggregateId(), e.getEventType(),
                    e.getStatus(), e.getAttemptCount(), e.getNextAttemptAt(),
                    e.getLastError(), e.getCreatedAt()
            );
        }
    }

    public record NettedBatchCallbackPayload(List<UUID> sagaIds, UUID settlementJournalId) {
    }
}
