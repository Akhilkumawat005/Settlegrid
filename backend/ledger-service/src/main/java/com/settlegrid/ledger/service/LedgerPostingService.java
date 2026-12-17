package com.settlegrid.ledger.service;

import com.settlegrid.contracts.domain.CurrencyCode;
import com.settlegrid.contracts.dto.LedgerDtos.AccountSnapshot;
import com.settlegrid.contracts.dto.LedgerDtos.BatchNetSettlementRequest;
import com.settlegrid.contracts.dto.LedgerDtos.CompensateReservationRequest;
import com.settlegrid.contracts.dto.LedgerDtos.FinalizeSettlementRequest;
import com.settlegrid.contracts.dto.LedgerDtos.NettedSagaFinalization;
import com.settlegrid.contracts.dto.LedgerDtos.ReserveFundsRequest;
import com.settlegrid.contracts.dto.LedgerDtos.ReserveFundsResponse;
import com.settlegrid.contracts.dto.LedgerDtos.SettlementJournalResponse;
import com.settlegrid.contracts.error.DomainException;
import com.settlegrid.contracts.error.ErrorCode;
import com.settlegrid.ledger.domain.AccountEntity;
import com.settlegrid.ledger.domain.AccountStatus;
import com.settlegrid.ledger.domain.AccountType;
import com.settlegrid.ledger.domain.JournalEntryType;
import com.settlegrid.ledger.domain.JournalTransactionEntity;
import com.settlegrid.ledger.domain.LedgerPostingEntity;
import com.settlegrid.ledger.domain.PostingDirection;
import com.settlegrid.ledger.repository.AccountRepository;
import com.settlegrid.ledger.repository.JournalTransactionRepository;
import com.settlegrid.ledger.repository.LedgerPostingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Core ACID double-entry posting engine enforcing deterministic ascending UUID lock ordering
 * (eliminating PostgreSQL 40P01 deadlocks) and hot-account sub-ledger sharding.
 */
@Service
public class LedgerPostingService {
    private final AccountRepository accountRepository;
    private final JournalTransactionRepository journalRepository;
    private final LedgerPostingRepository postingRepository;
    private final HotAccountShardRouter shardRouter;
    private final AuditChainService auditChainService;

    public LedgerPostingService(
            AccountRepository accountRepository,
            JournalTransactionRepository journalRepository,
            LedgerPostingRepository postingRepository,
            HotAccountShardRouter shardRouter,
            AuditChainService auditChainService
    ) {
        this.accountRepository = accountRepository;
        this.journalRepository = journalRepository;
        this.postingRepository = postingRepository;
        this.shardRouter = shardRouter;
        this.auditChainService = auditChainService;
    }

    @Transactional
    public AccountSnapshot createOrGetAccount(
            UUID accountId,
            String accountNumber,
            UUID ownerUserId,
            String institutionCode,
            AccountType accountType,
            CurrencyCode currency
    ) {
        Optional<AccountEntity> existing = accountRepository.findByAccountNumber(accountNumber);
        if (existing.isPresent()) {
            return toSnapshot(existing.get());
        }
        AccountEntity created = new AccountEntity(
                accountId != null ? accountId : UUID.randomUUID(),
                accountNumber,
                ownerUserId,
                institutionCode,
                accountType,
                null,
                currency,
                BigDecimal.ZERO.setScale(4),
                BigDecimal.ZERO.setScale(4),
                AccountStatus.ACTIVE,
                Instant.now()
        );
        return toSnapshot(accountRepository.save(created));
    }

    @Transactional
    public SettlementJournalResponse fundAccount(
            String idempotencyKey,
            String correlationId,
            UUID targetAccountId,
            BigDecimal amount,
            CurrencyCode currency,
            String actorMasked
    ) {
        Optional<JournalTransactionEntity> existing = journalRepository.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return buildExistingResponse(existing.get());
        }
        UUID treasuryId = accountRepository
                .findSystemAccountId(AccountType.SYSTEM_TREASURY, currency)
                .orElseThrow(() -> new DomainException(
                        ErrorCode.RESOURCE_NOT_FOUND, "System treasury missing for " + currency));

        Map<UUID, AccountEntity> locked = lockAccountsSorted(List.of(treasuryId, targetAccountId));
        AccountEntity lockedTreasury = locked.get(treasuryId);
        AccountEntity lockedTarget = locked.get(targetAccountId);
        if (lockedTarget.getCurrency() != currency) {
            throw new DomainException(ErrorCode.CURRENCY_MISMATCH, "Target account currency mismatch");
        }
        if (lockedTarget.getStatus() != AccountStatus.ACTIVE) {
            throw new DomainException(ErrorCode.ACCOUNT_NOT_ACTIVE, "Target account is not active");
        }

        Instant now = Instant.now();
        JournalTransactionEntity journal = new JournalTransactionEntity(
                UUID.randomUUID(), idempotencyKey, correlationId, null,
                JournalEntryType.FUNDING, currency, "Treasury liquidity funding", now
        );
        List<LedgerPostingEntity> postings = List.of(
                new LedgerPostingEntity(UUID.randomUUID(), journal.getId(), lockedTreasury.getId(),
                        PostingDirection.DEBIT, amount, currency, now),
                new LedgerPostingEntity(UUID.randomUUID(), journal.getId(), lockedTarget.getId(),
                        PostingDirection.CREDIT, amount, currency, now)
        );
        applyAndPersist(journal, postings, locked);
        auditChainService.append("ACCOUNT_FUNDED", actorMasked, correlationId,
                journal.getId() + "|" + lockedTarget.getAccountNumber() + "|" + amount.toPlainString());
        return new SettlementJournalResponse(journal.getId(), null, journal.getEntryType().name(), currency, amount, now);
    }

    @Transactional
    public ReserveFundsResponse reserveFunds(ReserveFundsRequest req) {
        Optional<JournalTransactionEntity> existing = journalRepository.findByIdempotencyKey(req.idempotencyKey());
        if (existing.isPresent()) {
            return buildExistingReserveResponse(existing.get());
        }

        int shardIdx = shardRouter.resolveShard(req.correlationId());
        UUID clearingShardId = accountRepository
                .findShardAccountId(AccountType.SYSTEM_CLEARING_SHARD, req.currency(), shardIdx)
                .orElseThrow(() -> new DomainException(ErrorCode.RESOURCE_NOT_FOUND, "Clearing shard missing"));

        Map<UUID, AccountEntity> locked = lockAccountsSorted(
                List.of(req.sourceAccountId(), req.targetAccountId(), clearingShardId)
        );
        AccountEntity source = locked.get(req.sourceAccountId());
        AccountEntity target = locked.get(req.targetAccountId());
        AccountEntity shard = locked.get(clearingShardId);

        if (source.getAccountType().isSystemAccount() || target.getAccountType().isSystemAccount()) {
            throw new DomainException(ErrorCode.SYSTEM_ACCOUNT_DIRECT_TRANSFER_FORBIDDEN,
                    "Direct external transfers cannot reference internal system accounts");
        }
        if (source.getStatus() != AccountStatus.ACTIVE || target.getStatus() != AccountStatus.ACTIVE) {
            throw new DomainException(ErrorCode.ACCOUNT_NOT_ACTIVE, "Source and target accounts must be ACTIVE");
        }
        if (source.getCurrency() != req.currency() || target.getCurrency() != req.currency()) {
            throw new DomainException(ErrorCode.CURRENCY_MISMATCH, "Account currency does not match payment currency");
        }
        if (source.getBalance().compareTo(req.amount()) < 0) {
            throw new DomainException(ErrorCode.INSUFFICIENT_FUNDS,
                    "Insufficient available balance on account " + source.getAccountNumber());
        }

        Instant now = Instant.now();
        JournalTransactionEntity journal = new JournalTransactionEntity(
                UUID.randomUUID(), req.idempotencyKey(), req.correlationId(), req.sagaId(),
                JournalEntryType.RESERVATION, req.currency(),
                "Saga funds reservation to clearing shard S" + shardIdx, now
        );
        List<LedgerPostingEntity> postings = List.of(
                new LedgerPostingEntity(UUID.randomUUID(), journal.getId(), source.getId(),
                        PostingDirection.DEBIT, req.amount(), req.currency(), now),
                new LedgerPostingEntity(UUID.randomUUID(), journal.getId(), shard.getId(),
                        PostingDirection.CREDIT, req.amount(), req.currency(), now)
        );
        source.setReservedBalance(source.getReservedBalance().add(req.amount()));
        applyAndPersist(journal, postings, locked);

        auditChainService.append("FUNDS_RESERVED", req.actorMasked(), req.correlationId(),
                req.sagaId() + "|" + shard.getAccountNumber() + "|" + req.amount().toPlainString());

        return new ReserveFundsResponse(
                journal.getId(), req.sagaId(), shardIdx, shard.getAccountNumber(), req.amount(), req.currency(), now
        );
    }

    @Transactional
    public SettlementJournalResponse finalizeSettlement(FinalizeSettlementRequest req) {
        Optional<JournalTransactionEntity> existing = journalRepository.findByIdempotencyKey(req.idempotencyKey());
        if (existing.isPresent()) {
            return buildExistingResponse(existing.get());
        }

        int feeShardIdx = shardRouter.resolveShard(req.correlationId() + ":fee");
        UUID clearingShardId = accountRepository
                .findShardAccountId(AccountType.SYSTEM_CLEARING_SHARD, req.currency(), req.clearingShardIndex())
                .orElseThrow(() -> new DomainException(ErrorCode.RESOURCE_NOT_FOUND, "Clearing shard missing"));
        UUID feeShardId = accountRepository
                .findShardAccountId(AccountType.SYSTEM_FEE_SHARD, req.currency(), feeShardIdx)
                .orElseThrow(() -> new DomainException(ErrorCode.RESOURCE_NOT_FOUND, "Fee shard missing"));

        Map<UUID, AccountEntity> locked = lockAccountsSorted(
                List.of(req.sourceAccountId(), req.targetAccountId(), clearingShardId, feeShardId)
        );
        AccountEntity source = locked.get(req.sourceAccountId());
        AccountEntity target = locked.get(req.targetAccountId());
        AccountEntity lockedClearing = locked.get(clearingShardId);
        AccountEntity lockedFee = locked.get(feeShardId);

        BigDecimal totalAmount = req.principalAmount().add(req.feeAmount());
        Instant now = Instant.now();
        JournalTransactionEntity journal = new JournalTransactionEntity(
                UUID.randomUUID(), req.idempotencyKey(), req.correlationId(), req.sagaId(),
                JournalEntryType.FINAL_SETTLEMENT, req.currency(),
                "Saga clearing finality for " + req.sagaId(), now
        );

        List<LedgerPostingEntity> postings = new ArrayList<>();
        postings.add(new LedgerPostingEntity(UUID.randomUUID(), journal.getId(), lockedClearing.getId(),
                PostingDirection.DEBIT, totalAmount, req.currency(), now));
        postings.add(new LedgerPostingEntity(UUID.randomUUID(), journal.getId(), target.getId(),
                PostingDirection.CREDIT, req.principalAmount(), req.currency(), now));
        if (req.feeAmount().signum() > 0) {
            postings.add(new LedgerPostingEntity(UUID.randomUUID(), journal.getId(), lockedFee.getId(),
                    PostingDirection.CREDIT, req.feeAmount(), req.currency(), now));
        }

        releaseReservedAmount(source, totalAmount);
        applyAndPersist(journal, postings, locked);

        auditChainService.append("SETTLEMENT_FINALIZED", req.actorMasked(), req.correlationId(),
                req.sagaId() + "|" + totalAmount.toPlainString());

        return new SettlementJournalResponse(
                journal.getId(), req.sagaId(), journal.getEntryType().name(), req.currency(), totalAmount, now
        );
    }

    @Transactional
    public SettlementJournalResponse compensateReservation(CompensateReservationRequest req) {
        Optional<JournalTransactionEntity> existing = journalRepository.findByIdempotencyKey(req.idempotencyKey());
        if (existing.isPresent()) {
            return buildExistingResponse(existing.get());
        }

        UUID clearingShardId = accountRepository
                .findShardAccountId(AccountType.SYSTEM_CLEARING_SHARD, req.currency(), req.clearingShardIndex())
                .orElseThrow(() -> new DomainException(ErrorCode.RESOURCE_NOT_FOUND, "Clearing shard missing"));

        Map<UUID, AccountEntity> locked = lockAccountsSorted(
                List.of(req.sourceAccountId(), clearingShardId)
        );
        AccountEntity source = locked.get(req.sourceAccountId());
        AccountEntity lockedClearing = locked.get(clearingShardId);

        Instant now = Instant.now();
        JournalTransactionEntity journal = new JournalTransactionEntity(
                UUID.randomUUID(), req.idempotencyKey(), req.correlationId(), req.sagaId(),
                JournalEntryType.COMPENSATION_REVERSAL, req.currency(),
                "Compensating reversal: " + req.reason(), now
        );
        List<LedgerPostingEntity> postings = List.of(
                new LedgerPostingEntity(UUID.randomUUID(), journal.getId(), lockedClearing.getId(),
                        PostingDirection.DEBIT, req.amount(), req.currency(), now),
                new LedgerPostingEntity(UUID.randomUUID(), journal.getId(), source.getId(),
                        PostingDirection.CREDIT, req.amount(), req.currency(), now)
        );
        releaseReservedAmount(source, req.amount());
        applyAndPersist(journal, postings, locked);

        auditChainService.append("SAGA_COMPENSATED", req.actorMasked(), req.correlationId(),
                req.sagaId() + "|" + req.reason() + "|" + req.amount().toPlainString());

        return new SettlementJournalResponse(
                journal.getId(), req.sagaId(), journal.getEntryType().name(), req.currency(), req.amount(), now
        );
    }

    @Transactional
    public SettlementJournalResponse executeBatchNetSettlement(BatchNetSettlementRequest req) {
        Optional<JournalTransactionEntity> existing = journalRepository.findByIdempotencyKey(req.idempotencyKey());
        if (existing.isPresent()) {
            return buildExistingResponse(existing.get());
        }

        Map<Integer, UUID> clearingByShard = new HashMap<>();
        accountRepository.findShardMappings(AccountType.SYSTEM_CLEARING_SHARD, req.currency())
                .forEach(m -> clearingByShard.put(m.getShardIndex(), m.getAccountId()));
        Map<Integer, UUID> feeByShard = new HashMap<>();
        accountRepository.findShardMappings(AccountType.SYSTEM_FEE_SHARD, req.currency())
                .forEach(m -> feeByShard.put(m.getShardIndex(), m.getAccountId()));

        Set<UUID> lockIds = new LinkedHashSet<>();
        for (NettedSagaFinalization item : req.sagas()) {
            lockIds.add(item.sourceAccountId());
            lockIds.add(item.targetAccountId());
            UUID cShard = clearingByShard.get(item.clearingShardIndex());
            if (cShard == null) {
                throw new DomainException(ErrorCode.RESOURCE_NOT_FOUND,
                        "Missing clearing shard " + item.clearingShardIndex());
            }
            lockIds.add(cShard);
            int feeIdx = shardRouter.resolveShard(item.sagaId().toString() + ":fee");
            UUID fShard = feeByShard.get(feeIdx);
            if (fShard == null) {
                throw new DomainException(ErrorCode.RESOURCE_NOT_FOUND, "Missing fee shard " + feeIdx);
            }
            lockIds.add(fShard);
        }

        Map<UUID, AccountEntity> locked = lockAccountsSorted(lockIds);
        Instant now = Instant.now();
        JournalTransactionEntity journal = new JournalTransactionEntity(
                UUID.randomUUID(), req.idempotencyKey(), req.correlationId(), req.batchId(),
                JournalEntryType.NETTING_BATCH, req.currency(),
                "Multilateral netting batch settlement (" + req.sagas().size() + " obligations)", now
        );

        List<LedgerPostingEntity> postings = new ArrayList<>();
        BigDecimal grandTotal = BigDecimal.ZERO;

        for (NettedSagaFinalization item : req.sagas()) {
            BigDecimal totalItem = item.principalAmount().add(item.feeAmount());
            grandTotal = grandTotal.add(totalItem);

            UUID clearingShardId = clearingByShard.get(item.clearingShardIndex());
            int feeIdx = shardRouter.resolveShard(item.sagaId().toString() + ":fee");
            UUID feeShardId = feeByShard.get(feeIdx);

            postings.add(new LedgerPostingEntity(UUID.randomUUID(), journal.getId(), clearingShardId,
                    PostingDirection.DEBIT, totalItem, req.currency(), now));
            postings.add(new LedgerPostingEntity(UUID.randomUUID(), journal.getId(), item.targetAccountId(),
                    PostingDirection.CREDIT, item.principalAmount(), req.currency(), now));
            if (item.feeAmount().signum() > 0) {
                postings.add(new LedgerPostingEntity(UUID.randomUUID(), journal.getId(), feeShardId,
                        PostingDirection.CREDIT, item.feeAmount(), req.currency(), now));
            }
            AccountEntity source = locked.get(item.sourceAccountId());
            releaseReservedAmount(source, totalItem);
        }

        applyAndPersist(journal, postings, locked);
        auditChainService.append("NETTING_BATCH_SETTLED", req.actorMasked(), req.correlationId(),
                req.batchId() + "|count=" + req.sagas().size() + "|gross=" + grandTotal.toPlainString());

        return new SettlementJournalResponse(
                journal.getId(), req.batchId(), journal.getEntryType().name(), req.currency(), grandTotal, now
        );
    }

    /**
     * Locks all distinct account IDs in strictly ascending UUID order to guarantee deadlock freedom.
     */
    private Map<UUID, AccountEntity> lockAccountsSorted(Collection<UUID> ids) {
        List<UUID> sorted = ids.stream().distinct().sorted().toList();
        List<AccountEntity> lockedList = accountRepository.findAllByIdInOrderByIdAscForUpdate(sorted);
        if (lockedList.size() != sorted.size()) {
            throw new DomainException(ErrorCode.RESOURCE_NOT_FOUND, "One or more accounts do not exist");
        }
        Map<UUID, AccountEntity> map = new HashMap<>(lockedList.size());
        for (AccountEntity entity : lockedList) {
            map.put(entity.getId(), entity);
        }
        return map;
    }

    private void applyAndPersist(
            JournalTransactionEntity journal,
            List<LedgerPostingEntity> postings,
            Map<UUID, AccountEntity> lockedAccounts
    ) {
        BigDecimal debitTotal = BigDecimal.ZERO;
        BigDecimal creditTotal = BigDecimal.ZERO;
        for (LedgerPostingEntity p : postings) {
            if (p.getDirection() == PostingDirection.DEBIT) {
                debitTotal = debitTotal.add(p.getAmount());
            } else {
                creditTotal = creditTotal.add(p.getAmount());
            }
        }
        if (debitTotal.compareTo(creditTotal) != 0) {
            throw new DomainException(ErrorCode.LEDGER_IMBALANCE_INVARIANT,
                    "Double-entry invariant violated: DEBIT=" + debitTotal + " != CREDIT=" + creditTotal);
        }

        for (LedgerPostingEntity p : postings) {
            AccountEntity acc = lockedAccounts.get(p.getAccountId());
            if (p.getDirection() == PostingDirection.CREDIT) {
                acc.setBalance(acc.getBalance().add(p.getAmount()));
            } else {
                acc.setBalance(acc.getBalance().subtract(p.getAmount()));
            }
        }

        journalRepository.save(journal);
        postingRepository.saveAll(postings);
        accountRepository.saveAll(lockedAccounts.values());
    }

    private void releaseReservedAmount(AccountEntity source, BigDecimal amount) {
        BigDecimal updated = source.getReservedBalance().subtract(amount);
        source.setReservedBalance(updated.signum() < 0 ? BigDecimal.ZERO.setScale(4) : updated);
    }

    private ReserveFundsResponse buildExistingReserveResponse(JournalTransactionEntity journal) {
        List<LedgerPostingEntity> postings = postingRepository.findByJournalIdOrderByCreatedAtAsc(journal.getId());
        LedgerPostingEntity credit = postings.stream()
                .filter(p -> p.getDirection() == PostingDirection.CREDIT)
                .findFirst()
                .orElseThrow(() -> new DomainException(ErrorCode.LEDGER_IMBALANCE_INVARIANT, "Missing credit leg"));
        AccountEntity shard = accountRepository.findById(credit.getAccountId())
                .orElseThrow(() -> new DomainException(ErrorCode.RESOURCE_NOT_FOUND, "Shard account missing"));
        return new ReserveFundsResponse(
                journal.getId(),
                journal.getSagaId(),
                shard.getShardIndex() != null ? shard.getShardIndex() : 0,
                shard.getAccountNumber(),
                credit.getAmount(),
                journal.getCurrency(),
                journal.getCreatedAt()
        );
    }

    private SettlementJournalResponse buildExistingResponse(JournalTransactionEntity journal) {
        List<LedgerPostingEntity> postings = postingRepository.findByJournalIdOrderByCreatedAtAsc(journal.getId());
        BigDecimal total = postings.stream()
                .filter(p -> p.getDirection() == PostingDirection.CREDIT)
                .map(LedgerPostingEntity::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new SettlementJournalResponse(
                journal.getId(), journal.getSagaId(), journal.getEntryType().name(),
                journal.getCurrency(), total, journal.getCreatedAt()
        );
    }

    public static AccountSnapshot toSnapshot(AccountEntity entity) {
        return new AccountSnapshot(
                entity.getId(),
                entity.getAccountNumber(),
                entity.getOwnerUserId(),
                entity.getInstitutionCode(),
                entity.getAccountType().name(),
                entity.getCurrency(),
                entity.getBalance(),
                entity.getReservedBalance(),
                entity.getStatus().name()
        );
    }
}
