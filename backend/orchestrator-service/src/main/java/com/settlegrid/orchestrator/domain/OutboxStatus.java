package com.settlegrid.orchestrator.domain;

public enum OutboxStatus {
    PENDING,
    PROCESSING,
    COMPLETED,
    DEAD_LETTER
}
