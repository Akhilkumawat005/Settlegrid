package com.settlegrid.ledger.service;

import com.settlegrid.contracts.domain.Role;
import com.settlegrid.contracts.dto.LedgerDtos.AccountSnapshot;
import com.settlegrid.contracts.error.DomainException;
import com.settlegrid.contracts.error.ErrorCode;
import com.settlegrid.ledger.domain.AccountEntity;
import com.settlegrid.ledger.domain.JournalTransactionEntity;
import com.settlegrid.ledger.repository.AccountRepository;
import com.settlegrid.ledger.repository.JournalTransactionRepository;
import com.settlegrid.ledger.repository.LedgerPostingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Service
public class AccountService {
    private final AccountRepository accountRepository;
    private final JournalTransactionRepository journalRepository;
    private final LedgerPostingRepository postingRepository;

    public AccountService(
            AccountRepository accountRepository,
            JournalTransactionRepository journalRepository,
            LedgerPostingRepository postingRepository
    ) {
        this.accountRepository = accountRepository;
        this.journalRepository = journalRepository;
        this.postingRepository = postingRepository;
    }

    @Transactional(readOnly = true)
    public List<AccountSnapshot> listVisibleAccounts(UUID callerUserId, Role callerRole) {
        List<AccountEntity> entities = isPrivilegedReader(callerRole)
                ? accountRepository.findAll()
                : accountRepository.findByOwnerUserIdOrderByCreatedAtAsc(callerUserId);
        return entities.stream().map(LedgerPostingService::toSnapshot).toList();
    }

    @Transactional(readOnly = true)
    public List<RecipientDirectoryEntry> listDirectoryTargets() {
        return accountRepository.findAll().stream()
                .filter(a -> !a.getAccountType().isSystemAccount())
                .sorted(Comparator.comparing(AccountEntity::getAccountNumber))
                .map(a -> new RecipientDirectoryEntry(
                        a.getId(),
                        a.getAccountNumber(),
                        a.getInstitutionCode(),
                        a.getAccountType().name(),
                        a.getCurrency().name(),
                        a.getStatus().name()
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public AccountSnapshot getAccount(UUID accountId, UUID callerUserId, Role callerRole) {
        AccountEntity acc = accountRepository.findById(accountId)
                .orElseThrow(() -> new DomainException(ErrorCode.RESOURCE_NOT_FOUND, "Account not found"));
        if (!isPrivilegedReader(callerRole) && !callerUserId.equals(acc.getOwnerUserId())) {
            throw new DomainException(ErrorCode.FORBIDDEN_RESOURCE, "You cannot access this account");
        }
        return LedgerPostingService.toSnapshot(acc);
    }

    @Transactional(readOnly = true)
    public AccountSnapshot getInternalAccount(UUID accountId) {
        AccountEntity acc = accountRepository.findById(accountId)
                .orElseThrow(() -> new DomainException(ErrorCode.RESOURCE_NOT_FOUND, "Account not found"));
        return LedgerPostingService.toSnapshot(acc);
    }

    @Transactional(readOnly = true)
    public List<JournalWithPostings> listRecentJournals() {
        return journalRepository.findTop50ByOrderByCreatedAtDesc().stream()
                .map(this::toJournalView)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<JournalWithPostings> listJournalsForSaga(UUID sagaId) {
        return journalRepository.findBySagaIdOrderByCreatedAtAsc(sagaId).stream()
                .map(this::toJournalView)
                .toList();
    }

    private JournalWithPostings toJournalView(JournalTransactionEntity j) {
        List<PostingLine> lines = postingRepository.findByJournalIdOrderByCreatedAtAsc(j.getId()).stream()
                .map(p -> new PostingLine(
                        p.getId(),
                        p.getAccountId(),
                        p.getDirection().name(),
                        p.getAmount(),
                        p.getCurrency().name()
                ))
                .toList();
        return new JournalWithPostings(
                j.getId(), j.getIdempotencyKey(), j.getCorrelationId(), j.getSagaId(),
                j.getEntryType().name(), j.getCurrency().name(), j.getDescription(), j.getCreatedAt(),
                lines
        );
    }

    private static boolean isPrivilegedReader(Role role) {
        return role == Role.ADMIN || role == Role.AUDITOR || role == Role.OPERATOR;
    }

    public record RecipientDirectoryEntry(
            UUID id,
            String accountNumber,
            String institutionCode,
            String accountType,
            String currency,
            String status
    ) {
    }

    public record PostingLine(UUID id, UUID accountId, String direction, BigDecimal amount, String currency) {
    }

    public record JournalWithPostings(
            UUID id,
            String idempotencyKey,
            String correlationId,
            UUID sagaId,
            String entryType,
            String currency,
            String description,
            Instant createdAt,
            List<PostingLine> postings
    ) {
        public JournalWithPostings {
            postings = postings == null ? List.of() : List.copyOf(postings);
        }
    }
}
