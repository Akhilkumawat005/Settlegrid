package com.settlegrid.clearing.domain;

import com.settlegrid.contracts.domain.CurrencyCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "netting_batches")
public class NettingBatchEntity {
    @Id
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "currency", nullable = false, length = 3)
    private CurrencyCode currency;

    @Column(name = "algorithm_used", nullable = false, length = 48)
    private String algorithmUsed;

    @Column(name = "obligation_count", nullable = false)
    private int obligationCount;

    @Column(name = "gross_volume", nullable = false, precision = 19, scale = 4)
    private BigDecimal grossVolume;

    @Column(name = "net_transfer_count", nullable = false)
    private int netTransferCount;

    @Column(name = "net_volume", nullable = false, precision = 19, scale = 4)
    private BigDecimal netVolume;

    @Column(name = "liquidity_savings_pct", nullable = false, precision = 7, scale = 4)
    private BigDecimal liquiditySavingsPct;

    @Column(name = "bilateral_transfer_count", nullable = false)
    private int bilateralTransferCount;

    @Column(name = "bilateral_volume", nullable = false, precision = 19, scale = 4)
    private BigDecimal bilateralVolume;

    @Column(name = "zero_sum_verified", nullable = false)
    private boolean zeroSumVerified;

    @Column(name = "ledger_journal_id")
    private UUID ledgerJournalId;

    @Column(name = "executed_by", nullable = false, length = 128)
    private String executedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected NettingBatchEntity() {
    }

    public NettingBatchEntity(
            UUID id,
            CurrencyCode currency,
            String algorithmUsed,
            int obligationCount,
            BigDecimal grossVolume,
            int netTransferCount,
            BigDecimal netVolume,
            BigDecimal liquiditySavingsPct,
            int bilateralTransferCount,
            BigDecimal bilateralVolume,
            boolean zeroSumVerified,
            UUID ledgerJournalId,
            String executedBy,
            Instant createdAt
    ) {
        this.id = id;
        this.currency = currency;
        this.algorithmUsed = algorithmUsed;
        this.obligationCount = obligationCount;
        this.grossVolume = grossVolume;
        this.netTransferCount = netTransferCount;
        this.netVolume = netVolume;
        this.liquiditySavingsPct = liquiditySavingsPct;
        this.bilateralTransferCount = bilateralTransferCount;
        this.bilateralVolume = bilateralVolume;
        this.zeroSumVerified = zeroSumVerified;
        this.ledgerJournalId = ledgerJournalId;
        this.executedBy = executedBy;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public CurrencyCode getCurrency() {
        return currency;
    }

    public String getAlgorithmUsed() {
        return algorithmUsed;
    }

    public int getObligationCount() {
        return obligationCount;
    }

    public BigDecimal getGrossVolume() {
        return grossVolume;
    }

    public int getNetTransferCount() {
        return netTransferCount;
    }

    public BigDecimal getNetVolume() {
        return netVolume;
    }

    public BigDecimal getLiquiditySavingsPct() {
        return liquiditySavingsPct;
    }

    public int getBilateralTransferCount() {
        return bilateralTransferCount;
    }

    public BigDecimal getBilateralVolume() {
        return bilateralVolume;
    }

    public boolean isZeroSumVerified() {
        return zeroSumVerified;
    }

    public UUID getLedgerJournalId() {
        return ledgerJournalId;
    }

    public String getExecutedBy() {
        return executedBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
