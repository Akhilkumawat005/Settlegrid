package com.settlegrid.ledger.domain;

import com.settlegrid.contracts.domain.CurrencyCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "accounts")
public class AccountEntity {
    @Id
    private UUID id;

    @Column(name = "account_number", nullable = false, unique = true, length = 64)
    private String accountNumber;

    @Column(name = "owner_user_id")
    private UUID ownerUserId;

    @Column(name = "institution_code", nullable = false, length = 32)
    private String institutionCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_type", nullable = false, length = 32)
    private AccountType accountType;

    @Column(name = "shard_index")
    private Integer shardIndex;

    @Enumerated(EnumType.STRING)
    @Column(name = "currency", nullable = false, length = 3)
    private CurrencyCode currency;

    @Column(name = "balance", nullable = false, precision = 19, scale = 4)
    private BigDecimal balance;

    @Column(name = "reserved_balance", nullable = false, precision = 19, scale = 4)
    private BigDecimal reservedBalance;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    private AccountStatus status;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AccountEntity() {
    }

    public AccountEntity(
            UUID id,
            String accountNumber,
            UUID ownerUserId,
            String institutionCode,
            AccountType accountType,
            Integer shardIndex,
            CurrencyCode currency,
            BigDecimal balance,
            BigDecimal reservedBalance,
            AccountStatus status,
            Instant createdAt
    ) {
        this.id = id;
        this.accountNumber = accountNumber;
        this.ownerUserId = ownerUserId;
        this.institutionCode = institutionCode;
        this.accountType = accountType;
        this.shardIndex = shardIndex;
        this.currency = currency;
        this.balance = balance;
        this.reservedBalance = reservedBalance;
        this.status = status;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public String getAccountNumber() {
        return accountNumber;
    }

    public UUID getOwnerUserId() {
        return ownerUserId;
    }

    public String getInstitutionCode() {
        return institutionCode;
    }

    public AccountType getAccountType() {
        return accountType;
    }

    public Integer getShardIndex() {
        return shardIndex;
    }

    public CurrencyCode getCurrency() {
        return currency;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public void setBalance(BigDecimal balance) {
        this.balance = balance;
    }

    public BigDecimal getReservedBalance() {
        return reservedBalance;
    }

    public void setReservedBalance(BigDecimal reservedBalance) {
        this.reservedBalance = reservedBalance;
    }

    public AccountStatus getStatus() {
        return status;
    }

    public void setStatus(AccountStatus status) {
        this.status = status;
    }

    public Long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
