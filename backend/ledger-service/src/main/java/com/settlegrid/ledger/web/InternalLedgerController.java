package com.settlegrid.ledger.web;

import com.settlegrid.contracts.domain.CurrencyCode;
import com.settlegrid.contracts.dto.LedgerDtos.AccountSnapshot;
import com.settlegrid.contracts.dto.LedgerDtos.BatchNetSettlementRequest;
import com.settlegrid.contracts.dto.LedgerDtos.CompensateReservationRequest;
import com.settlegrid.contracts.dto.LedgerDtos.FinalizeSettlementRequest;
import com.settlegrid.contracts.dto.LedgerDtos.ReserveFundsRequest;
import com.settlegrid.contracts.dto.LedgerDtos.ReserveFundsResponse;
import com.settlegrid.contracts.dto.LedgerDtos.SettlementJournalResponse;
import com.settlegrid.ledger.domain.AccountType;
import com.settlegrid.ledger.service.AccountService;
import com.settlegrid.ledger.service.LedgerPostingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Authenticated internal API consumed exclusively by orchestrator-service and clearing-netting-service.
 */
@RestController
@RequestMapping("/internal/ledger")
public class InternalLedgerController {
    private final LedgerPostingService postingService;
    private final AccountService accountService;

    public InternalLedgerController(LedgerPostingService postingService, AccountService accountService) {
        this.postingService = postingService;
        this.accountService = accountService;
    }

    @GetMapping("/accounts/{accountId}")
    public AccountSnapshot getAccount(@PathVariable UUID accountId) {
        return accountService.getInternalAccount(accountId);
    }

    @PostMapping("/accounts")
    @ResponseStatus(HttpStatus.CREATED)
    public AccountSnapshot provisionAccount(@Valid @RequestBody ProvisionAccountRequest req) {
        return postingService.createOrGetAccount(
                req.accountId(),
                req.accountNumber(),
                req.ownerUserId(),
                req.institutionCode(),
                req.accountType(),
                req.currency()
        );
    }

    @PostMapping("/fund")
    public SettlementJournalResponse fundAccount(@Valid @RequestBody FundAccountRequest req) {
        return postingService.fundAccount(
                req.idempotencyKey(),
                req.correlationId(),
                req.targetAccountId(),
                req.amount(),
                req.currency(),
                req.actorMasked()
        );
    }

    @PostMapping("/reserve")
    public ReserveFundsResponse reserveFunds(@Valid @RequestBody ReserveFundsRequest req) {
        return postingService.reserveFunds(req);
    }

    @PostMapping("/finalize")
    public SettlementJournalResponse finalizeSettlement(@Valid @RequestBody FinalizeSettlementRequest req) {
        return postingService.finalizeSettlement(req);
    }

    @PostMapping("/compensate")
    public SettlementJournalResponse compensateReservation(@Valid @RequestBody CompensateReservationRequest req) {
        return postingService.compensateReservation(req);
    }

    @PostMapping("/batch-net-settle")
    public SettlementJournalResponse batchNetSettle(@Valid @RequestBody BatchNetSettlementRequest req) {
        return postingService.executeBatchNetSettlement(req);
    }

    public record ProvisionAccountRequest(
            UUID accountId,
            @NotBlank String accountNumber,
            UUID ownerUserId,
            @NotBlank String institutionCode,
            @NotNull AccountType accountType,
            @NotNull CurrencyCode currency
    ) {
    }

    public record FundAccountRequest(
            @NotBlank String idempotencyKey,
            @NotBlank String correlationId,
            @NotNull UUID targetAccountId,
            @NotNull @DecimalMin("0.0001") BigDecimal amount,
            @NotNull CurrencyCode currency,
            @NotBlank String actorMasked
    ) {
    }
}
