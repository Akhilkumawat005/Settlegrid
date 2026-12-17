package com.settlegrid.contracts.dto;

import com.settlegrid.contracts.domain.CurrencyCode;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Cross-service contracts for ledger reservations, finality, netting settlement, and compensation.
 */
public final class LedgerDtos {
    private LedgerDtos() {
    }

    public record AccountSnapshot(
            UUID id,
            String accountNumber,
            UUID ownerUserId,
            String institutionCode,
            String accountType,
            CurrencyCode currency,
            BigDecimal balance,
            BigDecimal reservedBalance,
            String status
    ) {
    }

    public record ReserveFundsRequest(
            @NotNull UUID sagaId,
            @NotBlank String idempotencyKey,
            @NotBlank String correlationId,
            @NotNull UUID sourceAccountId,
            @NotNull UUID targetAccountId,
            @NotNull @DecimalMin("0.0001") BigDecimal amount,
            @NotNull CurrencyCode currency,
            @NotBlank String actorMasked
    ) {
    }

    public record ReserveFundsResponse(
            UUID journalId,
            UUID sagaId,
            int clearingShardIndex,
            String clearingShardAccountNumber,
            BigDecimal reservedAmount,
            CurrencyCode currency,
            Instant recordedAt
    ) {
    }

    public record FinalizeSettlementRequest(
            @NotNull UUID sagaId,
            @NotBlank String idempotencyKey,
            @NotBlank String correlationId,
            @NotNull UUID sourceAccountId,
            @NotNull UUID targetAccountId,
            int clearingShardIndex,
            @NotNull @DecimalMin("0.0001") BigDecimal principalAmount,
            @NotNull @DecimalMin("0.0000") BigDecimal feeAmount,
            @NotNull CurrencyCode currency,
            @NotBlank String actorMasked
    ) {
    }

    public record CompensateReservationRequest(
            @NotNull UUID sagaId,
            @NotBlank String idempotencyKey,
            @NotBlank String correlationId,
            @NotNull UUID sourceAccountId,
            int clearingShardIndex,
            @NotNull @DecimalMin("0.0001") BigDecimal amount,
            @NotNull CurrencyCode currency,
            @NotBlank String reason,
            @NotBlank String actorMasked
    ) {
    }

    public record SettlementJournalResponse(
            UUID journalId,
            UUID sagaId,
            String entryType,
            CurrencyCode currency,
            BigDecimal totalAmount,
            Instant recordedAt
    ) {
    }

    public record NettedSagaFinalization(
            @NotNull UUID sagaId,
            @NotNull UUID sourceAccountId,
            @NotNull UUID targetAccountId,
            int clearingShardIndex,
            @NotNull @DecimalMin("0.0001") BigDecimal principalAmount,
            @NotNull @DecimalMin("0.0000") BigDecimal feeAmount
    ) {
    }

    public record BatchNetSettlementRequest(
            @NotNull UUID batchId,
            @NotBlank String idempotencyKey,
            @NotBlank String correlationId,
            @NotNull CurrencyCode currency,
            @NotEmpty List<NettedSagaFinalization> sagas,
            @NotBlank String actorMasked
    ) {
        public BatchNetSettlementRequest {
            sagas = sagas == null ? List.of() : List.copyOf(sagas);
        }
    }
}
