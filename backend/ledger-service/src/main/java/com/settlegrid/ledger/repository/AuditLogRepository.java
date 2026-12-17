package com.settlegrid.ledger.repository;

import com.settlegrid.ledger.domain.AuditLogEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AuditLogRepository extends JpaRepository<AuditLogEntity, UUID> {
    Optional<AuditLogEntity> findTopByOrderBySeqNumDesc();

    List<AuditLogEntity> findAllByOrderBySeqNumAsc();

    List<AuditLogEntity> findTop100ByOrderBySeqNumDesc();
}
