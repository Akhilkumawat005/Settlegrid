package com.settlegrid.ledger.domain;

public enum AccountType {
    CUSTOMER,
    MERCHANT,
    SYSTEM_TREASURY,
    SYSTEM_CLEARING_SHARD,
    SYSTEM_FEE_SHARD;

    public boolean isSystemAccount() {
        return this == SYSTEM_TREASURY || this == SYSTEM_CLEARING_SHARD || this == SYSTEM_FEE_SHARD;
    }
}
