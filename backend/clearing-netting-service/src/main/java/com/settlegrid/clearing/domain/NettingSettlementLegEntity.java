package com.settlegrid.clearing.domain;

import com.settlegrid.contracts.domain.CurrencyCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "netting_settlement_legs")
public class NettingSettlementLegEntity {
    @Id
    private UUID id;

    @Column(name = "batch_id", nullable = false)
    private UUID batchId;

    @Column(name = "payer_institution", nullable = false, length = 32)
    private String payerInstitution;

    @Column(name = "receiver_institution", nullable = false, length = 32)
    private String receiverInstitution;

    @Column(name = "amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(name = "currency", nullable = false, length = 3)
    private CurrencyCode currency;

    protected NettingSettlementLegEntity() {
    }

    public NettingSettlementLegEntity(
            UUID id,
            UUID batchId,
            String payerInstitution,
            String receiverInstitution,
            BigDecimal amount,
            CurrencyCode currency
    ) {
        this.id = id;
        this.batchId = batchId;
        this.payerInstitution = payerInstitution;
        this.receiverInstitution = receiverInstitution;
        this.amount = amount;
        this.currency = currency;
    }

    public UUID getId() {
        return id;
    }

    public UUID getBatchId() {
        return batchId;
    }

    public String getPayerInstitution() {
        return payerInstitution;
    }

    public String getReceiverInstitution() {
        return receiverInstitution;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public CurrencyCode getCurrency() {
        return currency;
    }
}
