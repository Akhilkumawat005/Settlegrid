package com.settlegrid.ledger.repository;

import com.settlegrid.ledger.domain.JournalTransactionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JournalTransactionRepository extends JpaRepository<JournalTransactionEntity, UUID> {
    Optional<JournalTransactionEntity> findByIdempotencyKey(String idempotencyKey);

    List<JournalTransactionEntity> findTop50ByOrderByCreatedAtDesc();

    List<JournalTransactionEntity> findBySagaIdOrderByCreatedAtAsc(UUID sagaId);
}
