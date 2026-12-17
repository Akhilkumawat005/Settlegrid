package com.settlegrid.clearing.rail;

import com.settlegrid.clearing.domain.ChaosConfigEntity;
import com.settlegrid.clearing.domain.ClearingInstructionEntity;
import com.settlegrid.contracts.domain.ClearingStatus;
import com.settlegrid.contracts.domain.RailType;
import com.settlegrid.contracts.dto.ClearingDtos.SubmitClearingRequest;
import com.settlegrid.contracts.iso20022.Iso20022Pacs008;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

@Component
public class MultilateralNettedRailStrategy implements ClearingRailStrategy {
    @Override
    public RailType supportedRail() {
        return RailType.MULTILATERAL_NETTED;
    }

    @Override
    public ClearingInstructionEntity execute(
            SubmitClearingRequest req,
            Iso20022Pacs008 pacs008,
            ChaosConfigEntity chaos
    ) {
        if (chaos != null && chaos.isInjectRejection()) {
            return new ClearingInstructionEntity(
                    UUID.randomUUID(),
                    req.sagaId(),
                    req.correlationId(),
                    req.railType(),
                    req.sourceAccountId(),
                    req.targetAccountId(),
                    req.sourceAccountNumber(),
                    req.targetAccountNumber(),
                    req.sourceInstitution(),
                    req.targetInstitution(),
                    req.clearingShardIndex(),
                    req.amount(),
                    req.feeAmount(),
                    req.currency(),
                    ClearingStatus.REJECTED,
                    pacs008.msgId(),
                    pacs008.toCanonicalXml(),
                    chaos.getRejectionReasonCode(),
                    "Simulated multilateral compliance rejection (" + chaos.getRejectionReasonCode() + ")",
                    false,
                    Instant.now()
            );
        }

        return new ClearingInstructionEntity(
                UUID.randomUUID(),
                req.sagaId(),
                req.correlationId(),
                req.railType(),
                req.sourceAccountId(),
                req.targetAccountId(),
                req.sourceAccountNumber(),
                req.targetAccountNumber(),
                req.sourceInstitution(),
                req.targetInstitution(),
                req.clearingShardIndex(),
                req.amount(),
                req.feeAmount(),
                req.currency(),
                ClearingStatus.QUEUED_FOR_NETTING,
                pacs008.msgId(),
                pacs008.toCanonicalXml(),
                "PDNG",
                null,
                false,
                Instant.now()
        );
    }
}
