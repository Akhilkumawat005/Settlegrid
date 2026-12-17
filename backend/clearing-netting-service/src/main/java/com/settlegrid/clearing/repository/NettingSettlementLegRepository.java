package com.settlegrid.clearing.repository;

import com.settlegrid.clearing.domain.NettingSettlementLegEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface NettingSettlementLegRepository extends JpaRepository<NettingSettlementLegEntity, UUID> {
    List<NettingSettlementLegEntity> findByBatchId(UUID batchId);
}
