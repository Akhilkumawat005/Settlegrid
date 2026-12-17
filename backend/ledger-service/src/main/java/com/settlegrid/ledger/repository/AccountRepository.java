package com.settlegrid.ledger.repository;

import com.settlegrid.contracts.domain.CurrencyCode;
import com.settlegrid.ledger.domain.AccountEntity;
import com.settlegrid.ledger.domain.AccountType;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AccountRepository extends JpaRepository<AccountEntity, UUID> {

    Optional<AccountEntity> findByAccountNumber(String accountNumber);

    List<AccountEntity> findByOwnerUserIdOrderByCreatedAtAsc(UUID ownerUserId);

    List<AccountEntity> findByAccountTypeAndCurrencyOrderByShardIndexAsc(AccountType accountType, CurrencyCode currency);

    @Query("""
            SELECT a.id FROM AccountEntity a
            WHERE a.accountType = :accountType
              AND a.currency = :currency
              AND a.shardIndex IS NULL
            """)
    Optional<UUID> findSystemAccountId(
            @Param("accountType") AccountType accountType,
            @Param("currency") CurrencyCode currency
    );

    @Query("""
            SELECT a.id FROM AccountEntity a
            WHERE a.accountType = :accountType
              AND a.currency = :currency
              AND a.shardIndex = :shardIndex
            """)
    Optional<UUID> findShardAccountId(
            @Param("accountType") AccountType accountType,
            @Param("currency") CurrencyCode currency,
            @Param("shardIndex") int shardIndex
    );

    @Query("""
            SELECT a.shardIndex AS shardIndex, a.id AS accountId
            FROM AccountEntity a
            WHERE a.accountType = :accountType AND a.currency = :currency
            ORDER BY a.shardIndex ASC
            """)
    List<ShardIdProjection> findShardMappings(
            @Param("accountType") AccountType accountType,
            @Param("currency") CurrencyCode currency
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM AccountEntity a WHERE a.id IN :ids ORDER BY a.id ASC")
    List<AccountEntity> findAllByIdInOrderByIdAscForUpdate(@Param("ids") Collection<UUID> ids);

    interface ShardIdProjection {
        Integer getShardIndex();

        UUID getAccountId();
    }
}
