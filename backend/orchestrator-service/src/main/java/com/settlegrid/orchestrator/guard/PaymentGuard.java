package com.settlegrid.orchestrator.guard;

/**
 * Chain of Responsibility contract for pre-execution payment compliance and risk checks.
 */
public interface PaymentGuard {
    int order();

    void validate(PaymentGuardContext context);
}
