package com.settlegrid.contracts.domain;

/**
 * Lifecycle state of an ISO 20022 clearing instruction inside clearing-netting-service.
 */
public enum ClearingStatus {
    PENDING,
    QUEUED_FOR_NETTING,
    ACCEPTED,
    REJECTED,
    TIMEOUT_UNKNOWN,
    NETTED_SETTLED
}
