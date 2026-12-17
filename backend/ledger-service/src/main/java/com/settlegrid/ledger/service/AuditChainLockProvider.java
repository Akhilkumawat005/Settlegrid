package com.settlegrid.ledger.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Component;

/**
 * Serializes audit-chain sequence assignment under PostgreSQL concurrency.
 */
@Component
public class AuditChainLockProvider {
    private static final long AUDIT_CHAIN_LOCK_KEY = 99887766L;

    @PersistenceContext
    private EntityManager entityManager;

    public void acquireChainLock() {
        if (entityManager != null) {
            entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(:key)")
                    .setParameter("key", AUDIT_CHAIN_LOCK_KEY)
                    .getSingleResult();
        }
    }
}
