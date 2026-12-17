package com.settlegrid.clearing.netting;

import com.settlegrid.clearing.netting.NettingModels.DirectedObligation;
import com.settlegrid.clearing.netting.NettingModels.NetTransferLeg;
import com.settlegrid.clearing.netting.NettingModels.NettingResult;
import com.settlegrid.contracts.error.DomainException;
import com.settlegrid.contracts.error.ErrorCode;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.TreeMap;

/**
 * O(M + N log N) multilateral cash-flow graph debt simplification using dual max-heaps.
 * Eliminates cyclic institutional obligations into <= N - 1 net settlement legs while
 * enforcing a strict zero-sum conservation invariant across all participants.
 */
@Component
public class GreedyMinTransferNettingStrategy implements NettingAlgorithmStrategy {
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    @Override
    public String algorithmCode() {
        return "MULTILATERAL_MIN_TRANSFER";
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

        Map<String, BigDecimal> netPositions = new TreeMap<>();
        BigDecimal grossVolume = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);

        for (DirectedObligation ob : obligations) {
            BigDecimal amt = ob.amount().setScale(4, RoundingMode.HALF_UP);
            grossVolume = grossVolume.add(amt);
            netPositions.merge(ob.payerInstitution(), amt.negate(), BigDecimal::add);
            netPositions.merge(ob.receiverInstitution(), amt, BigDecimal::add);
        }

        BigDecimal conservationSum = netPositions.values().stream()
                .reduce(BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP), BigDecimal::add);
        if (conservationSum.compareTo(BigDecimal.ZERO) != 0) {
            throw new DomainException(
                    ErrorCode.NETTING_CONSERVATION_VIOLATED,
                    "Multilateral net balance sum non-zero: " + conservationSum.toPlainString()
            );
        }

        Comparator<NodeBalance> heapOrder = Comparator
                .comparing(NodeBalance::amount, Comparator.reverseOrder())
                .thenComparing(NodeBalance::institution);

        PriorityQueue<NodeBalance> creditors = new PriorityQueue<>(heapOrder);
        PriorityQueue<NodeBalance> debtors = new PriorityQueue<>(heapOrder);

        for (Map.Entry<String, BigDecimal> entry : netPositions.entrySet()) {
            int sign = entry.getValue().compareTo(BigDecimal.ZERO);
            if (sign > 0) {
                creditors.add(new NodeBalance(entry.getKey(), entry.getValue()));
            } else if (sign < 0) {
                debtors.add(new NodeBalance(entry.getKey(), entry.getValue().abs()));
            }
        }

        List<NetTransferLeg> legs = new ArrayList<>();
        BigDecimal netVolume = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);

        while (!creditors.isEmpty() && !debtors.isEmpty()) {
            NodeBalance creditor = creditors.poll();
            NodeBalance debtor = debtors.poll();

            BigDecimal transfer = creditor.amount().min(debtor.amount()).setScale(4, RoundingMode.HALF_UP);
            if (transfer.compareTo(BigDecimal.ZERO) > 0) {
                legs.add(new NetTransferLeg(debtor.institution(), creditor.institution(), transfer));
                netVolume = netVolume.add(transfer);
            }
            if (creditor.amount().compareTo(transfer) > 0) {
                creditors.add(new NodeBalance(creditor.institution(), creditor.amount().subtract(transfer)));
            }
            if (debtor.amount().compareTo(transfer) > 0) {
                debtors.add(new NodeBalance(debtor.institution(), debtor.amount().subtract(transfer)));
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

    private record NodeBalance(String institution, BigDecimal amount) {
    }
}
