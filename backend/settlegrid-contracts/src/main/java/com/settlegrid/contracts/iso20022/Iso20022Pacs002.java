package com.settlegrid.contracts.iso20022;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.UUID;

/**
 * Canonical ISO 20022 pacs.002 Payment Status Report returned by clearing rails.
 */
public record Iso20022Pacs002(
        @NotBlank String statusMsgId,
        @NotBlank String originalMsgId,
        @NotNull UUID originalEndToEndSagaId,
        @NotBlank String txStatusCode,
        String reasonCode,
        String additionalInfo,
        @NotNull Instant reportedAt
) {
    public boolean isAccepted() {
        return "ACCP".equals(txStatusCode) || "ACSC".equals(txStatusCode);
    }
}
