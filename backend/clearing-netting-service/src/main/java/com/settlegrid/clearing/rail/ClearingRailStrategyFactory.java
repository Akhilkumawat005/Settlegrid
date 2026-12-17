package com.settlegrid.clearing.rail;

import com.settlegrid.contracts.domain.RailType;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Factory mapping RailType values to their polymorphic ClearingRailStrategy implementations.
 */
@Component
public class ClearingRailStrategyFactory {
    private final Map<RailType, ClearingRailStrategy> strategies = new EnumMap<>(RailType.class);

    public ClearingRailStrategyFactory(List<ClearingRailStrategy> strategyList) {
        for (ClearingRailStrategy strategy : strategyList) {
            strategies.put(strategy.supportedRail(), strategy);
        }
    }

    public ClearingRailStrategy resolve(RailType railType) {
        ClearingRailStrategy strategy = strategies.get(railType);
        if (strategy == null) {
            throw new IllegalArgumentException("No clearing rail strategy registered for " + railType);
        }
        return strategy;
    }
}
