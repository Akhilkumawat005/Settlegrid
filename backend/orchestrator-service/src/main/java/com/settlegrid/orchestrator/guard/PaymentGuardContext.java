package com.settlegrid.orchestrator.guard;

import com.settlegrid.contracts.domain.CurrencyCode;
import com.settlegrid.contracts.domain.RailType;
import com.settlegrid.contracts.dto.LedgerDtos.AccountSnapshot;
import com.settlegrid.contracts.security.AuthenticatedPrincipal;

import java.math.BigDecimal;
import java.util.UUID;

public record PaymentGuardContext(
        AuthenticatedPrincipal principal,
        UUID sourceAccountId,
        UUID targetAccountId,
        BigDecimal amount,
        CurrencyCode currency,
        RailType railType,
        AccountSnapshot sourceAccount,
        AccountSnapshot targetAccount
) {
}
