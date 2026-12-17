package com.settlegrid.orchestrator.repository;

import com.settlegrid.orchestrator.domain.IdempotencyRecordEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecordEntity, String> {
}
