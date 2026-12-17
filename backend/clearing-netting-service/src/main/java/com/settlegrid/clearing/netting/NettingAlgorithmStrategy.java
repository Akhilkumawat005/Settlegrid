package com.settlegrid.clearing.netting;

import com.settlegrid.clearing.netting.NettingModels.DirectedObligation;
import com.settlegrid.clearing.netting.NettingModels.NettingResult;

import java.util.List;

/**
 * Strategy interface for liquidity netting algorithms.
 */
public interface NettingAlgorithmStrategy {
    String algorithmCode();

    NettingResult compute(List<DirectedObligation> obligations);
}
