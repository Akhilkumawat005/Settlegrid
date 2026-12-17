package com.settlegrid.clearing.netting;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public final class NettingModels {
    private NettingModels() {
    }

    public record DirectedObligation(String payerInstitution, String receiverInstitution, BigDecimal amount) {
    }

    public record NetTransferLeg(String payerInstitution, String receiverInstitution, BigDecimal amount) {
    }

    public record NettingResult(
            String algorithmCode,
            int obligationCount,
            BigDecimal grossVolume,
            int netTransferCount,
            BigDecimal netVolume,
            BigDecimal liquiditySavingsPct,
            boolean zeroSumVerified,
            Map<String, BigDecimal> netPositions,
            List<NetTransferLeg> legs
    ) {
        public NettingResult {
            netPositions = netPositions == null ? Map.of() : Map.copyOf(netPositions);
            legs = legs == null ? List.of() : List.copyOf(legs);
        }
    }
}
