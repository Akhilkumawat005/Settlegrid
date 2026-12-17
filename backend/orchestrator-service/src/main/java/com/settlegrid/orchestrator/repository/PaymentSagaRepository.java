package com.settlegrid.orchestrator.repository;

import com.settlegrid.contracts.domain.SagaState;
import com.settlegrid.orchestrator.domain.PaymentSagaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface PaymentSagaRepository extends JpaRepository<PaymentSagaEntity, UUID> {
    List<PaymentSagaEntity> findByInitiatorUserIdOrderByCreatedAtDesc(UUID initiatorUserId);

    List<PaymentSagaEntity> findTop50ByOrderByCreatedAtDesc();

    long countByState(SagaState state);
}
