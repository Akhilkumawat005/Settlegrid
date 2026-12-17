package com.settlegrid.clearing.repository;

import com.settlegrid.clearing.domain.ChaosConfigEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChaosConfigRepository extends JpaRepository<ChaosConfigEntity, String> {
}
