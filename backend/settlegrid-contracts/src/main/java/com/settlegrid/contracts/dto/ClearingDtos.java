package com.settlegrid.contracts.dto;

import com.settlegrid.contracts.domain.ClearingStatus;
import com.settlegrid.contracts.domain.CurrencyCode;
import com.settlegrid.contracts.domain.RailType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Cross-service contracts for ISO 20022 clearing instructions, multilateral netting, and chaos injection.
 */
public final class ClearingDtos {
    private ClearingDtos() {
    }

    public record SubmitClearingRequest(
            @NotNull UUID sagaId,
            @NotBlank String correlationId,
            @NotNull RailType railType,
            @NotNull UUID sourceAccountId,
            @NotNull UUID targetAccountId,
            @NotBlank String sourceAccountNumber,
            @NotBlank String targetAccountNumber,
            @NotBlank String sourceInstitution,
            @NotBlank String targetInstitution,
            int clearingShardIndex,
            @NotNull @DecimalMin("0.0001") BigDecimal amount,
            @NotNull @DecimalMin("0.0000") BigDecimal feeAmount,
            @NotNull CurrencyCode currency
    ) {
    }

    public record ClearingSubmissionResponse(
            UUID clearingInstructionId,
            UUID sagaId,
            RailType railType,
            ClearingStatus status,
            String isoMsgId,
            String pacs002Code,
            String failureReason,
            boolean duplicateCallbackDetected,
            Instant processedAt
    ) {
    }

    public record ChaosConfigDto(
            boolean injectTimeout,
            boolean injectRejection,
            boolean injectDuplicateCallback,
            @Min(0) @Max(10000) int simulatedLatencyMs,
            @NotBlank String rejectionReasonCode,
            Instant updatedAt
    ) {
    }
}
