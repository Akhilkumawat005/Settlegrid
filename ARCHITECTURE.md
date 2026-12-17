# SettleGrid Architecture Specification

**Distributed Multi-Service Payment Clearing, Saga Orchestration & Multilateral Liquidity Netting Platform**

---

## 1. Problem & Architectural Thesis

Modern real-time payment platforms (FedNow, RTP, UPI, B2B correspondent clearinghouses) face three coupled systems-engineering failure modes that single-database CRUD applications ignore:

1. **Non-Atomic Cross-Service Execution (Split-Brain Funds):** Payment lifecycles span independent bounded contexts (Compliance/Risk → Ledger Reservation → ISO 20022 Clearing Rail → Final Settlement). Distributed Two-Phase Commit (2PC) does not scale and stalls under partition; naive RPC calls leak funds when a rail times out after an account debit.
2. **Gross Settlement Liquidity Trap & Hot-Account Contention:** Settling every B2B or marketplace obligation individually locks excessive working capital across cyclic payment graphs ($A \to B \to C \to A$) and forces PostgreSQL `SELECT ... FOR UPDATE` serialization pileups on shared clearing/fee accounts.
3. **Opaque Distributed Failure Diagnostics:** When a payment stalls in an unknown rail state or a callback arrives out of order, correlating logs across orchestrator, ledger, outbox workers, and external callbacks slows Mean Time to Resolution (MTTR).

**SettleGrid** solves all three cleanly across three bounded Java 21 / Spring Boot 3.4 services backed by isolated PostgreSQL schemas and Redis 7, plus an interactive React 19 + TypeScript operations portal.

---

## 2. System Topology & Bounded Contexts

```text
                       ┌──────────────────────────────────────┐
                       │   React 19 + TypeScript Portal       │
                       │   (Nginx Reverse Proxy :3000)        │
                       └──────────────────┬───────────────────┘
                                          │ HTTPS / REST + HttpOnly Refresh
        ┌─────────────────────────────────┼─────────────────────────────────┐
        │                                 │                                 │
        ▼                                 ▼                                 ▼
┌───────────────────┐          ┌─────────────────────┐          ┌────────────────────────┐
│orchestrator-svc   │  Signed  │   ledger-service    │  Signed  │clearing-netting-svc    │
│    (:8081)        │◄────────►│      (:8082)        │◄────────►│       (:8083)          │
│                   │  Service │                     │  Service │                        │
│• JWT Auth + RBAC  │  Token   │• Double-Entry Core  │  Token   │• ISO 20022 Switch      │
│• Idempotency GW   │          │• Hot-Shard Router   │          │  (pain.001/pacs.008/002)│
│• Guard Chain      │          │• Deterministic Lock │          │• Multilateral Netting  │
│• Saga State Mach. │          │• Dual Reconciliation│          │  Graph Engine O(N log N)│
│• Outbox Poller    │          │• SHA-256 Audit Chain│          │• Chaos Fault Injector  │
│• Gemini Triage    │          │                     │          │• SSRF-Safe Webhooks    │
└─────────┬─────────┘          └──────────┬──────────┘          └───────────┬────────────┘
          │                               │                                 │
          ▼                               ▼                                 ▼
   [orchestrator_schema]           [ledger_schema]                  [clearing_schema]
          │                        PostgreSQL 17
          └──────────────────────► [Redis 7: Lua Rate Limit, JTI Revocation, Velocity]
```

### Bounded Service Responsibilities

| Module / Service | Responsibility | Isolated Persistence |
| :--- | :--- | :--- |
| **`settlegrid-contracts`** | Shared DTOs, ISO 20022 canonical payloads, RFC 7807 error codes, SHA-256 & PII masking utils, service HMAC auth verifier | Library only (zero DB) |
| **`orchestrator-service`** | Public auth, RBAC, payload-verified idempotency, Chain-of-Responsibility guards, Saga state machine, Outbox worker, Redis velocity/rate limits, optional Gemini triage | `orchestrator_schema` |
| **`ledger-service`** | Immutable double-entry postings (`NUMERIC(19,4)`), hot-account shard routing (`0..7`), sorted lock ordering (`40P01` deadlock prevention), dual-layer reconciliation, hash-chained audit trail | `ledger_schema` |
| **`clearing-netting-service`** | ISO 20022 clearing strategies (`RTGS_INSTANT`, `MULTILATERAL_NETTED`, `CROSS_RAIL_ACH`), Bilateral vs Multilateral Netting graph engine, Chaos Fault Injector, AES-GCM/SSRF-safe webhooks | `clearing_schema` |
| **`frontend`** | Stripe/Linear-inspired precision console: Saga & Chaos Lab, Multilateral Netting Graph Explorer, Ledger & Hot-Shard Monitor, Audit & Triage Inspector | Stateless SPA |

---

## 3. Object-Oriented Design Patterns Implemented

| Pattern | Concrete Classes | Engineering Purpose |
| :--- | :--- | :--- |
| **State** | `SagaState` (`settlegrid-contracts`), `ClearingStatus` (`settlegrid-contracts`) | Enforces legal lifecycle transition graphs; rejects out-of-order callbacks & illegal mutations |
| **Chain of Responsibility** | `CurrencyAndVelocityGuards.PaymentGuardChain`, `PaymentGuard` (`ActorAuthorizationGuard`, `AccountEligibilityGuard`, `CurrencyConsistencyGuard`, `VelocityQuotaGuard`) | Modular, ordered pre-execution checks (`Authorization` → `Eligibility` → `Currency` → `Velocity`) |
| **Strategy + Factory** | `ClearingRailStrategy`, `ClearingRailStrategyFactory`, `NettingAlgorithmStrategy` | Swappable clearing behaviors (`RTGS_INSTANT` vs `MULTILATERAL_NETTED` vs `CROSS_RAIL_ACH`) and `Bilateral` vs `Multilateral` netting comparison |
| **Saga + Transactional Outbox** | `SagaOrchestrationService`, `OutboxEventEntity`, `OutboxRelayScheduler` | Ensures DB mutations and event publication are atomic (`SKIP LOCKED`), with deterministic compensating reversals on rail rejection/timeout |
| **Consistent-Hashed Sharding** | `HotAccountShardRouter` | Distributes concurrent writes on hot central clearing/fee accounts across `SYSTEM_CLEARING_SHARD_0..7` and `SYSTEM_FEE_SHARD_0..7` |

---

## 4. End-to-End Payment & Netting Flows

### 4.1 Instant RTGS & Chaos Compensation Flow
1. Client sends `POST /api/v1/payments` with `Idempotency-Key` header and `railType=RTGS_INSTANT`.
2. `SagaOrchestrationService` delegates to `IdempotencyLockProvider` (`pg_advisory_xact_lock`), hashes request payload with SHA-256, and either replays cached `201/200` result or rejects tampered payloads (`422 IDEMPOTENCY_PAYLOAD_MISMATCH`).
3. Remaining guards validate actor ownership, active account status, currency consistency, and Redis Lua sliding-window velocity limits.
4. Saga starts in `INITIATED` → `GUARDS_PASSED`, calls `ledger-service` (`POST /internal/ledger/reserve`) to atomically move funds from `SRC_ACCOUNT` → `SYSTEM_CLEARING_SHARD_k` using **sorted row locks** (`ORDER BY id ASC`).
5. Saga transitions to `FUNDS_RESERVED` and atomically writes an `outbox_events` record (`SUBMIT_CLEARING`) in the **same transaction**.
6. `OutboxRelayScheduler` (`FOR UPDATE SKIP LOCKED`) dispatches `pacs.008` to `clearing-netting-service`:
   - **Normal / Success (`pacs.002 ACCP`):** `ledger-service` finalizes `SYSTEM_CLEARING_SHARD_k` → `DST_ACCOUNT` + `SYSTEM_FEE_SHARD_m`; Saga becomes `SETTLED`; audit chain appends tamper-evident entry; merchant webhook dispatched.
   - **Injected Fault / Rejection (`pacs.002 RJCT` or Timeout Exhausted):** Saga enters `COMPENSATING`, calls `ledger-service` (`POST /internal/ledger/compensate`) to post an **immutable reversing journal** (`SYSTEM_CLEARING_SHARD_k` → `SRC_ACCOUNT`), and settles in `COMPENSATED`. Zero lost funds, zero mutable deletes.

### 4.2 Multilateral Liquidity Netting Flow (`MULTILATERAL_NETTED`)
1. Payments routed to `MULTILATERAL_NETTED` are reserved in `SYSTEM_CLEARING_SHARD_k` and recorded as `QUEUED_FOR_NETTING` instructions inside `clearing_schema.clearing_instructions`.
2. Operator executes `POST /api/v1/netting/execute` (comparing **Bilateral Offset** vs **Multilateral Graph Netting**):
   - Computes exact net position $net_i = \sum inflow_i - \sum outflow_i$ per participant.
   - Verifies strict **zero-sum conservation invariant**: $\sum net_i = 0$.
   - Greedy max-creditor / max-debtor min-heap pairing resolves all $M$ obligations in at most $N - 1$ net settlement transfers in $O(N \log N)$ time.
3. Net transfers finalize through `ledger-service` in a single atomic batch (`POST /internal/ledger/netting/settle`), updating all constituent Sagas to `SETTLED` via signed callback and computing exact **Liquidity Savings %** (`1 - NetVolume / GrossVolume`).
