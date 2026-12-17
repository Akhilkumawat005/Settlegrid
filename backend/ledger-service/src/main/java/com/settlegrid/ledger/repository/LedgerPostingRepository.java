package com.settlegrid.ledger.repository;

import com.settlegrid.ledger.domain.LedgerPostingEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public interface LedgerPostingRepository extends JpaRepository<LedgerPostingEntity, UUID> {

    List<LedgerPostingEntity> findByJournalIdOrderByCreatedAtAsc(UUID journalId);

    List<LedgerPostingEntity> findByAccountIdOrderByCreatedAtDesc(UUID accountId);

    @Query("""
            SELECT p.currency AS currency,
                   COALESCE(SUM(CASE WHEN p.direction = 'DEBIT' THEN p.amount ELSE 0 END), 0) AS totalDebits,
                   COALESCE(SUM(CASE WHEN p.direction = 'CREDIT' THEN p.amount ELSE 0 END), 0) AS totalCredits
            FROM LedgerPostingEntity p
            GROUP BY p.currency
            """)
    List<CurrencyTotalsProjection> summarizeByCurrency();

    @Query("""
            SELECT p.accountId AS accountId,
                   COALESCE(SUM(CASE WHEN p.direction = 'CREDIT' THEN p.amount ELSE -p.amount END), 0) AS netBalance,
                   COUNT(p) AS postingCount
            FROM LedgerPostingEntity p
            GROUP BY p.accountId
            """)
    List<AccountBalanceProjection> summarizeBalancePerAccount();

    interface CurrencyTotalsProjection {
        String getCurrency();

        BigDecimal getTotalDebits();

        BigDecimal getTotalCredits();
    }

    interface AccountBalanceProjection {
        UUID getAccountId();

        BigDecimal getNetBalance();

        long getPostingCount();
    }
}
