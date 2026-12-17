package com.settlegrid.orchestrator.saga;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Component;

/**
 * Acquires a PostgreSQL transaction-scoped advisory lock keyed by Idempotency-Key hash.
 */
@Component
public class IdempotencyLockProvider {
    @PersistenceContext
    private EntityManager entityManager;

    public void acquireIdempotencyLock(String idempotencyKey) {
        if (entityManager != null) {
            entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(hashtext(:key))")
                    .setParameter("key", idempotencyKey)
                    .getSingleResult();
        }
    }
}
