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
public class RtgsInstantRailStrategy implements ClearingRailStrategy {
    @Override
    public RailType supportedRail() {
        return RailType.RTGS_INSTANT;
    }

    @Override
    public ClearingInstructionEntity execute(
            SubmitClearingRequest req,
            Iso20022Pacs008 pacs008,
            ChaosConfigEntity chaos
    ) {
        ClearingStatus status = ClearingStatus.ACCEPTED;
        String pacs002Code = "ACCP";
        String failureReason = null;
        boolean dupDetected = false;

        if (chaos != null && chaos.isInjectTimeout()) {
            status = ClearingStatus.TIMEOUT_UNKNOWN;
            pacs002Code = "TIMO";
            failureReason = "Simulated ISO 20022 pacs.002 gateway timeout after ledger reservation";
        } else if (chaos != null && chaos.isInjectRejection()) {
            status = ClearingStatus.REJECTED;
            pacs002Code = chaos.getRejectionReasonCode();
            failureReason = "Simulated clearing rail rejection (" + pacs002Code + ")";
        } else if (chaos != null && chaos.isInjectDuplicateCallback()) {
            dupDetected = true;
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
                status,
                pacs008.msgId(),
                pacs008.toCanonicalXml(),
                pacs002Code,
                failureReason,
                dupDetected,
                Instant.now()
        );
    }
}
