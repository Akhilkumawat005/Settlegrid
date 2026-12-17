package com.settlegrid.contracts.domain;

/**
 * Payment clearing rail strategies supported by SettleGrid.
 */
public enum RailType {
    /** Immediate gross settlement via synchronous ISO 20022 pacs.008/pacs.002 clearing. */
    RTGS_INSTANT,
    /** Queued into an obligation window for graph-based multilateral liquidity netting. */
    MULTILATERAL_NETTED,
    /** Asynchronous deferred batch clearing rail with controllable settlement windows. */
    CROSS_RAIL_ACH
}
