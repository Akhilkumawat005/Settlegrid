# ADR-002: Multilateral Liquidity Netting & Hot-Account Sharding

- **Status:** Accepted
- **Date:** 2026-12-16
- **Scope:** `ledger-service`, `clearing-netting-service`

## Context
High-volume payment platforms exhibit two classic bottlenecks:
1. **PostgreSQL Row-Lock Contention on Shared Accounts:** All transfers passing through a central `CLEARING_POOL` or `FEE_REVENUE` account serialize on a single row when using pessimistic locking (`SELECT ... FOR UPDATE`).
2. **Intraday Capital Lockup in Gross Settlement:** When institutions or merchants pay each other cyclically ($A \to B \to C \to A$), gross settlement moves full nominal liquidity on every hop.

## Decision
1. **Consistent-Hashed Sub-Ledger Sharding:** Hot system accounts (`SYSTEM_CLEARING`, `SYSTEM_FEE`) are partitioned into `K=8` logical shards (`*_SHARD_0` through `*_SHARD_7`). `HotAccountShardRouter` assigns postings deterministically by payment correlation ID hash, while `ledger-service` always locks participating accounts in ascending UUID order (`ORDER BY id ASC`) to mathematically prevent cyclic PostgreSQL deadlocks (`40P01`).
2. **Dual-Layer Reconciliation:**
   - **Layer 1 (Journal Equation):** Verifies $\sum \text{DEBIT} - \sum \text{CREDIT} = 0.0000$ per currency across all immutable `ledger_postings`.
   - **Layer 2 (Account Projection Consistency):** Verifies every account's materialized `balance` equals its signed sum of immutable postings (`driftedAccountCount == 0`), folding shard buckets into net system verification.
3. **Multilateral Cash-Flow Graph Netting:** Pending `MULTILATERAL_NETTED` obligations form a directed weighted graph $G=(V,E)$. `GreedyMinTransferNettingStrategy` computes net balances per node and matches largest net creditor with largest net debtor via priority queues in $O(N \log N)$, producing $\le N-1$ net settlement instructions with a verifiable zero-sum proof ($\sum \text{net}_i = 0$) and benchmarking against `BilateralOffsetNettingStrategy`.

## Consequences
- **Positive:** Collapses single-row lock contention by up to `K`x under concurrent load and reduces inter-institution settlement volume by eliminating cyclic liquidity traps.
- **Trade-off:** Reporting central clearing balances requires summing across `K` shard accounts (`SELECT SUM(balance)` across `SYSTEM_CLEARING_SHARD` / `SYSTEM_FEE_SHARD`), handled transparently by `ReconciliationService`.
