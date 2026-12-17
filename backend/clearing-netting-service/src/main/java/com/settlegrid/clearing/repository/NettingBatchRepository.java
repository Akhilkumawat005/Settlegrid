package com.settlegrid.clearing.repository;

import com.settlegrid.clearing.domain.NettingBatchEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface NettingBatchRepository extends JpaRepository<NettingBatchEntity, UUID> {
    List<NettingBatchEntity> findTop20ByOrderByCreatedAtDesc();
}
