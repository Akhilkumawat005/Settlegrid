package com.settlegrid.clearing.netting;

import com.settlegrid.clearing.netting.NettingModels.DirectedObligation;
import com.settlegrid.clearing.netting.NettingModels.NetTransferLeg;
import com.settlegrid.clearing.netting.NettingModels.NettingResult;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Pairwise bilateral netting baseline used to quantify the extra liquidity reduction
 * unlocked by multilateral cycle elimination.
 */
@Component
public class BilateralOffsetNettingStrategy implements NettingAlgorithmStrategy {
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    @Override
    public String algorithmCode() {
        return "BILATERAL_PAIRWISE_OFFSET";
    }

    @Override
    public NettingResult compute(List<DirectedObligation> obligations) {
        if (obligations == null || obligations.isEmpty()) {
            return new NettingResult(
                    algorithmCode(),
                    0,
                    BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP),
                    0,
                    BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP),
                    BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP),
                    true,
                    Map.of(),
                    List.of()
            );
        }

        Map<String, BigDecimal> pairNet = new TreeMap<>();
        Map<String, BigDecimal> netPositions = new TreeMap<>();
        BigDecimal grossVolume = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);

        for (DirectedObligation ob : obligations) {
            BigDecimal amt = ob.amount().setScale(4, RoundingMode.HALF_UP);
            grossVolume = grossVolume.add(amt);
            netPositions.merge(ob.payerInstitution(), amt.negate(), BigDecimal::add);
            netPositions.merge(ob.receiverInstitution(), amt, BigDecimal::add);

            String a = ob.payerInstitution();
            String b = ob.receiverInstitution();
            if (a.compareTo(b) < 0) {
                pairNet.merge(a + "|" + b, amt, BigDecimal::add);
            } else if (a.compareTo(b) > 0) {
                pairNet.merge(b + "|" + a, amt.negate(), BigDecimal::add);
            }
        }

        List<NetTransferLeg> legs = new ArrayList<>();
        BigDecimal netVolume = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);

        for (Map.Entry<String, BigDecimal> entry : pairNet.entrySet()) {
            String[] pair = entry.getKey().split("\\|");
            BigDecimal net = entry.getValue().setScale(4, RoundingMode.HALF_UP);
            int sign = net.compareTo(BigDecimal.ZERO);
            if (sign > 0) {
                legs.add(new NetTransferLeg(pair[0], pair[1], net));
                netVolume = netVolume.add(net);
            } else if (sign < 0) {
                BigDecimal abs = net.abs();
                legs.add(new NetTransferLeg(pair[1], pair[0], abs));
                netVolume = netVolume.add(abs);
            }
        }

        BigDecimal savingsPct = grossVolume.compareTo(BigDecimal.ZERO) > 0
                ? grossVolume.subtract(netVolume)
                        .multiply(HUNDRED)
                        .divide(grossVolume, 4, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);

        return new NettingResult(
                algorithmCode(),
                obligations.size(),
                grossVolume,
                legs.size(),
                netVolume,
                savingsPct,
                true,
                netPositions,
                legs
        );
    }
}
