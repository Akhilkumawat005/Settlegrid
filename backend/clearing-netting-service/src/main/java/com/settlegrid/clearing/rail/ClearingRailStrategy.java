package com.settlegrid.clearing.rail;

import com.settlegrid.clearing.domain.ChaosConfigEntity;
import com.settlegrid.clearing.domain.ClearingInstructionEntity;
import com.settlegrid.contracts.domain.RailType;
import com.settlegrid.contracts.dto.ClearingDtos.SubmitClearingRequest;
import com.settlegrid.contracts.iso20022.Iso20022Pacs008;

/**
 * Strategy pattern interface encapsulating per-rail clearing semantics and ISO 20022 simulation.
 */
public interface ClearingRailStrategy {
    RailType supportedRail();

    ClearingInstructionEntity execute(
            SubmitClearingRequest request,
            Iso20022Pacs008 pacs008,
            ChaosConfigEntity chaos
    );
}
