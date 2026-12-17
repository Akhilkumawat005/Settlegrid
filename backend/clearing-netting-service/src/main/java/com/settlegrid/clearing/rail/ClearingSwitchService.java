package com.settlegrid.clearing.rail;

import com.settlegrid.clearing.domain.ChaosConfigEntity;
import com.settlegrid.clearing.domain.ClearingInstructionEntity;
import com.settlegrid.clearing.repository.ChaosConfigRepository;
import com.settlegrid.clearing.repository.ClearingInstructionRepository;
import com.settlegrid.contracts.dto.ClearingDtos.ChaosConfigDto;
import com.settlegrid.contracts.dto.ClearingDtos.ClearingSubmissionResponse;
import com.settlegrid.contracts.dto.ClearingDtos.SubmitClearingRequest;
import com.settlegrid.contracts.iso20022.Iso20022Pacs008;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Service
public class ClearingSwitchService {
    private static final String DEFAULT_CHAOS_ID = "DEFAULT";

    private final ClearingInstructionRepository instructionRepository;
    private final ChaosConfigRepository chaosConfigRepository;
    private final ClearingRailStrategyFactory strategyFactory;

    public ClearingSwitchService(
            ClearingInstructionRepository instructionRepository,
            ChaosConfigRepository chaosConfigRepository,
            ClearingRailStrategyFactory strategyFactory
    ) {
        this.instructionRepository = instructionRepository;
        this.chaosConfigRepository = chaosConfigRepository;
        this.strategyFactory = strategyFactory;
    }

    public ClearingSubmissionResponse submitClearing(SubmitClearingRequest req) {
        ChaosConfigEntity chaos = chaosConfigRepository.findById(DEFAULT_CHAOS_ID)
                .orElseGet(() -> new ChaosConfigEntity(DEFAULT_CHAOS_ID, false, false, false, 0, "AC04", Instant.now()));

        if (chaos.getSimulatedLatencyMs() > 0) {
            try {
                Thread.sleep(Math.min(chaos.getSimulatedLatencyMs(), 10_000));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
        return persistClearing(req, chaos);
    }

    @Transactional
    protected ClearingSubmissionResponse persistClearing(SubmitClearingRequest req, ChaosConfigEntity chaos) {
        Optional<ClearingInstructionEntity> existing = instructionRepository.findBySagaId(req.sagaId());
        if (existing.isPresent()) {
            ClearingInstructionEntity found = existing.get();
            return toResponse(found);
        }

        String msgId = "PACS008-" + req.sagaId().toString().substring(0, 13).toUpperCase();
        Iso20022Pacs008 pacs008 = new Iso20022Pacs008(
                msgId,
                req.sagaId(),
                req.sourceInstitution() + "BICXX",
                req.sourceAccountNumber(),
                req.targetInstitution() + "BICXX",
                req.targetAccountNumber(),
                req.amount(),
                req.currency(),
                req.railType().name(),
                Instant.now()
        );

        ClearingRailStrategy strategy = strategyFactory.resolve(req.railType());
        ClearingInstructionEntity saved = instructionRepository.save(strategy.execute(req, pacs008, chaos));
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<ClearingInstructionEntity> recentInstructions() {
        return instructionRepository.findTop50ByOrderByCreatedAtDesc();
    }

    @Transactional(readOnly = true)
    public ChaosConfigDto getChaosConfig() {
        ChaosConfigEntity chaos = chaosConfigRepository.findById(DEFAULT_CHAOS_ID)
                .orElseGet(() -> new ChaosConfigEntity(DEFAULT_CHAOS_ID, false, false, false, 0, "AC04", Instant.now()));
        return new ChaosConfigDto(
                chaos.isInjectTimeout(),
                chaos.isInjectRejection(),
                chaos.isInjectDuplicateCallback(),
                chaos.getSimulatedLatencyMs(),
                chaos.getRejectionReasonCode(),
                chaos.getUpdatedAt()
        );
    }

    @Transactional
    public ChaosConfigDto updateChaosConfig(ChaosConfigDto dto) {
        ChaosConfigEntity chaos = chaosConfigRepository.findById(DEFAULT_CHAOS_ID)
                .orElseGet(() -> new ChaosConfigEntity(DEFAULT_CHAOS_ID, false, false, false, 0, "AC04", Instant.now()));
        chaos.setInjectTimeout(dto.injectTimeout());
        chaos.setInjectRejection(dto.injectRejection());
        chaos.setInjectDuplicateCallback(dto.injectDuplicateCallback());
        chaos.setSimulatedLatencyMs(dto.simulatedLatencyMs());
        chaos.setRejectionReasonCode(dto.rejectionReasonCode());
        chaos.setUpdatedAt(Instant.now());
        ChaosConfigEntity saved = chaosConfigRepository.save(chaos);
        return new ChaosConfigDto(
                saved.isInjectTimeout(),
                saved.isInjectRejection(),
                saved.isInjectDuplicateCallback(),
                saved.getSimulatedLatencyMs(),
                saved.getRejectionReasonCode(),
                saved.getUpdatedAt()
        );
    }

    private static ClearingSubmissionResponse toResponse(ClearingInstructionEntity entity) {
        return new ClearingSubmissionResponse(
                entity.getId(),
                entity.getSagaId(),
                entity.getRailType(),
                entity.getStatus(),
                entity.getIsoMsgId(),
                entity.getPacs002Code(),
                entity.getFailureReason(),
                entity.isDuplicateCallbackDetected(),
                entity.getUpdatedAt()
        );
    }
}
