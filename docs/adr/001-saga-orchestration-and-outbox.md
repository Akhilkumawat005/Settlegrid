# ADR-001: Multi-Service Saga Orchestration & Transactional Outbox

- **Status:** Accepted
- **Date:** 2026-12-16
- **Scope:** `orchestrator-service`, `ledger-service`, `clearing-netting-service`

## Context
A distributed payment spans independent domains (risk validation, ledger fund reservation, external rail clearing, and webhook notification). Using distributed Two-Phase Commit (2PC/XA) introduces blocking locks across services and collapses under network latency or partial availability. Conversely, firing direct asynchronous HTTP/broker events after a local commit creates a dual-write window where a process crash loses events permanently.

## Decision
1. **Orchestration-Based Saga:** `orchestrator-service` owns a persistent `payment_sagas` state machine (`SagaState`) driving explicit forward and compensating transitions across `ledger-service` and `clearing-netting-service`.
2. **Transactional Outbox with Lease-Based `SKIP LOCKED`:** Every Saga state transition inserts an event into `orchestrator_schema.outbox_events` within the same PostgreSQL ACID transaction. The poller claims ready rows using `SELECT ... FOR UPDATE SKIP LOCKED`, assigns a 30-second processing lease (`locked_until`), retries with exponential backoff, and routes exhausted records to `DEAD_LETTER` for operator replay.
3. **Compensating Reversal Journals (Never Update/Delete):** When `clearing-netting-service` rejects (`pacs.002 RJCT`) or exhausts retries, `orchestrator-service` transitions to `COMPENSATING` and instructs `ledger-service` to append a **reversing journal entry** keyed by a deterministic compensation idempotency key.

## Consequences
- **Positive:** Eliminates dual-write divergence, guarantees crash recovery without an external ZooKeeper/Kafka cluster, and preserves full immutable accounting lineage.
- **Trade-off:** Polling latency (200–500ms default interval) introduces bounded eventual finality on async rails compared to synchronous in-memory dispatch, which is explicitly surfaced via Saga state endpoints.
