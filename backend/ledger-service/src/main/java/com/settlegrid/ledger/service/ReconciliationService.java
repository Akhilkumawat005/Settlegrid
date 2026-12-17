package com.settlegrid.ledger.service;

import com.settlegrid.ledger.domain.AccountEntity;
import com.settlegrid.ledger.domain.AccountType;
import com.settlegrid.ledger.repository.AccountRepository;
import com.settlegrid.ledger.repository.JournalTransactionRepository;
import com.settlegrid.ledger.repository.LedgerPostingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Dual-layer ledger reconciliation verifier and hot-shard contention telemetry service.
 */
@Service
public class ReconciliationService {
    private final AccountRepository accountRepository;
    private final JournalTransactionRepository journalRepository;
    private final LedgerPostingRepository postingRepository;

    public ReconciliationService(
            AccountRepository accountRepository,
            JournalTransactionRepository journalRepository,
            LedgerPostingRepository postingRepository
    ) {
        this.accountRepository = accountRepository;
        this.journalRepository = journalRepository;
        this.postingRepository = postingRepository;
    }

    @Transactional(readOnly = true)
    public ReconciliationReport runDualLayerReconciliation() {
        List<LedgerPostingRepository.CurrencyTotalsProjection> currencyTotals = postingRepository.summarizeByCurrency();
        List<CurrencyReconciliation> layer1 = new ArrayList<>();
        boolean layer1Balanced = true;

        for (LedgerPostingRepository.CurrencyTotalsProjection row : currencyTotals) {
            BigDecimal debits = row.getTotalDebits();
            BigDecimal credits = row.getTotalCredits();
            BigDecimal discrepancy = debits.subtract(credits);
            if (discrepancy.compareTo(BigDecimal.ZERO) != 0) {
                layer1Balanced = false;
            }
            layer1.add(new CurrencyReconciliation(row.getCurrency(), debits, credits, discrepancy));
        }

        List<AccountEntity> allAccounts = accountRepository.findAll();
        Map<UUID, LedgerPostingRepository.AccountBalanceProjection> derivedMap = new HashMap<>();
        for (LedgerPostingRepository.AccountBalanceProjection proj : postingRepository.summarizeBalancePerAccount()) {
            derivedMap.put(proj.getAccountId(), proj);
        }

        List<AccountDrift> driftedAccounts = new ArrayList<>();
        List<ShardMetrics> shardMetrics = new ArrayList<>();

        for (AccountEntity acc : allAccounts) {
            LedgerPostingRepository.AccountBalanceProjection derived = derivedMap.get(acc.getId());
            BigDecimal expectedBalance = derived != null ? derived.getNetBalance() : BigDecimal.ZERO.setScale(4);
            long postingCount = derived != null ? derived.getPostingCount() : 0L;
            BigDecimal drift = acc.getBalance().subtract(expectedBalance);

            if (drift.compareTo(BigDecimal.ZERO) != 0) {
                driftedAccounts.add(new AccountDrift(
                        acc.getId(), acc.getAccountNumber(), acc.getCurrency().name(),
                        acc.getBalance(), expectedBalance, drift
                ));
            }
            if (acc.getAccountType() == AccountType.SYSTEM_CLEARING_SHARD
                    || acc.getAccountType() == AccountType.SYSTEM_FEE_SHARD) {
                shardMetrics.add(new ShardMetrics(
                        acc.getAccountType().name(),
                        acc.getCurrency().name(),
                        acc.getShardIndex() != null ? acc.getShardIndex() : 0,
                        acc.getAccountNumber(),
                        acc.getBalance(),
                        postingCount
                ));
            }
        }

        boolean fullyReconciled = layer1Balanced && driftedAccounts.isEmpty();
        return new ReconciliationReport(
                fullyReconciled,
                journalRepository.count(),
                postingRepository.count(),
                allAccounts.size(),
                driftedAccounts.size(),
                layer1,
                driftedAccounts,
                shardMetrics,
                Instant.now()
        );
    }

    public record CurrencyReconciliation(
            String currency,
            BigDecimal totalDebits,
            BigDecimal totalCredits,
            BigDecimal netDiscrepancy
    ) {
    }

    public record AccountDrift(
            UUID accountId,
            String accountNumber,
            String currency,
            BigDecimal storedBalance,
            BigDecimal derivedBalance,
            BigDecimal drift
    ) {
    }

    public record ShardMetrics(
            String shardType,
            String currency,
            int shardIndex,
            String accountNumber,
            BigDecimal balance,
            long postingCount
    ) {
    }

    public record ReconciliationReport(
            boolean fullyReconciled,
            long totalJournals,
            long totalPostings,
            int totalAccountsChecked,
            int driftedAccountCount,
            List<CurrencyReconciliation> layer1CurrencyTotals,
            List<AccountDrift> layer2DriftedAccounts,
            List<ShardMetrics> hotShardDistribution,
            Instant checkedAt
    ) {
        public ReconciliationReport {
            layer1CurrencyTotals = layer1CurrencyTotals == null ? List.of() : List.copyOf(layer1CurrencyTotals);
            layer2DriftedAccounts = layer2DriftedAccounts == null ? List.of() : List.copyOf(layer2DriftedAccounts);
            hotShardDistribution = hotShardDistribution == null ? List.of() : List.copyOf(hotShardDistribution);
        }
    }
}
