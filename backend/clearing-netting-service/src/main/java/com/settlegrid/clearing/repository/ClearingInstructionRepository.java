package com.settlegrid.clearing.repository;

import com.settlegrid.clearing.domain.ClearingInstructionEntity;
import com.settlegrid.contracts.domain.ClearingStatus;
import com.settlegrid.contracts.domain.CurrencyCode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ClearingInstructionRepository extends JpaRepository<ClearingInstructionEntity, UUID> {
    Optional<ClearingInstructionEntity> findBySagaId(UUID sagaId);

    List<ClearingInstructionEntity> findByStatusAndCurrencyOrderByCreatedAtAsc(ClearingStatus status, CurrencyCode currency);

    List<ClearingInstructionEntity> findTop50ByOrderByCreatedAtDesc();
}
