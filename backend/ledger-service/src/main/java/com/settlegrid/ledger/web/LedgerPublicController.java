package com.settlegrid.ledger.web;

import com.settlegrid.contracts.dto.LedgerDtos.AccountSnapshot;
import com.settlegrid.contracts.security.AuthenticatedPrincipal;
import com.settlegrid.ledger.domain.AuditLogEntity;
import com.settlegrid.ledger.service.AccountService;
import com.settlegrid.ledger.service.AccountService.JournalWithPostings;
import com.settlegrid.ledger.service.AccountService.RecipientDirectoryEntry;
import com.settlegrid.ledger.service.AuditChainService;
import com.settlegrid.ledger.service.AuditChainService.AuditVerificationReport;
import com.settlegrid.ledger.service.ReconciliationService;
import com.settlegrid.ledger.service.ReconciliationService.ReconciliationReport;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class LedgerPublicController {
    private final AccountService accountService;
    private final ReconciliationService reconciliationService;
    private final AuditChainService auditChainService;

    public LedgerPublicController(
            AccountService accountService,
            ReconciliationService reconciliationService,
            AuditChainService auditChainService
    ) {
        this.accountService = accountService;
        this.reconciliationService = reconciliationService;
        this.auditChainService = auditChainService;
    }

    @GetMapping("/accounts")
    public List<AccountSnapshot> myAccounts(@AuthenticationPrincipal AuthenticatedPrincipal principal) {
        return accountService.listVisibleAccounts(principal.userId(), principal.role());
    }

    @GetMapping("/accounts/directory")
    public List<RecipientDirectoryEntry> directory() {
        return accountService.listDirectoryTargets();
    }

    @GetMapping("/accounts/{accountId}")
    public AccountSnapshot getAccount(
            @PathVariable UUID accountId,
            @AuthenticationPrincipal AuthenticatedPrincipal principal
    ) {
        return accountService.getAccount(accountId, principal.userId(), principal.role());
    }

    @GetMapping("/ledger/journals")
    public List<JournalWithPostings> recentJournals() {
        return accountService.listRecentJournals();
    }

    @GetMapping("/ledger/journals/saga/{sagaId}")
    public List<JournalWithPostings> journalsForSaga(@PathVariable UUID sagaId) {
        return accountService.listJournalsForSaga(sagaId);
    }

    @GetMapping("/reconciliation")
    public ReconciliationReport reconcile() {
        return reconciliationService.runDualLayerReconciliation();
    }

    @GetMapping("/audit/logs")
    public List<AuditLogEntity> auditLogs() {
        return auditChainService.recentEntries();
    }

    @GetMapping("/audit/verify")
    public AuditVerificationReport verifyAuditChain() {
        return auditChainService.verifyChain();
    }
}
