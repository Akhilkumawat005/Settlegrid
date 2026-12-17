# SettleGrid

**Distributed Multi-Service Payment Clearing, Saga Orchestration & Multilateral Liquidity Netting Platform**

SettleGrid is an enterprise full-stack distributed payment clearing platform built with **Java 21, Spring Boot 3.5, PostgreSQL 17, Redis 7, Docker, and React 19 (TypeScript + Tailwind CSS)**.

---

## Problem Statement

Single-database CRUD payment demos hide the three hardest distributed-systems failure modes in modern payment infrastructure (FedNow, RTP, UPI, B2B correspondent clearing):

1. **Split-Brain Funds Across Independent Services:** Naive cross-service RPC calls leave debited balances stranded when an external clearing rail rejects (`pacs.002 RJCT`) or times out mid-flight, while distributed Two-Phase Commit (2PC) stalls under network latency.
2. **Gross Liquidity Traps & Hot-Account Lock Contention:** Settling cyclic B2B obligations ($A \to B \to C \to A$) individually locks unnecessary intraday capital, while `SELECT ... FOR UPDATE` on central clearing/fee rows serializes concurrent throughput and invites PostgreSQL deadlocks (`40P01`).
3. **Opaque Distributed Failure Triage & Security Risks:** Without tamper-evident audit lineage, PII-redacted incident context, idempotency tamper detection, and SSRF/HMAC defenses, operational debugging slows down and payment surfaces leak data.

SettleGrid addresses all three across three bounded Spring Boot microservices communicating over HMAC-authenticated internal APIs and a PostgreSQL `FOR UPDATE SKIP LOCKED` Transactional Outbox.

---

## Key Features & Technology Stack

### Tech Stack

| Layer | Technologies |
| :--- | :--- |
| **Backend Services** | Java 21, Spring Boot `3.5.14`, Spring Security, Spring Data JPA, Flyway, SpringDoc OpenAPI (`2.8.17`), JJWT (`0.12.6`) |
| **Persistence & Caching** | PostgreSQL `17` (3 isolated schemas: `orchestrator_schema`, `ledger_schema`, `clearing_schema`), Redis `7` (Lua rate limit & velocity scripts) |
| **Frontend Portal** | React 19, TypeScript, Vite 6, Tailwind CSS v4, Vitest `5.1`, Unprivileged Nginx (`1.27`) reverse proxy |
| **Infrastructure & Observability** | Docker & Docker Compose (dev, demo, prod, observability overlays), Prometheus (`v3.2.1`), Grafana (`11.5.2`) |
| **CI & DevSecOps** | GitHub Actions, Checkstyle, SpotBugs, JaCoCo, Testcontainers (`PostgreSQLContainer`), `npm audit`, Gitleaks, Trivy |

### Core Capabilities & OOP Design Patterns

| Layer / Module | Key Responsibilities | Patterns & Techniques |
| :--- | :--- | :--- |
| **`settlegrid-contracts`** | Shared DTOs, ISO 20022 `pacs.008`/`pacs.002` canonical payloads, RFC 7807 `ProblemDetail` builder, JWT claims codec, constant-time HMAC (`X-Service-Auth`), PII masking | **State Pattern** (`SagaState`), immutable Java 21 `record` contracts |
| **`orchestrator-service` (`:8081`)** | Auth/RBAC, payload-verified idempotency (`pg_advisory_xact_lock` + SHA-256), Redis Lua rate limiting & velocity quotas, Saga state machine, `SKIP LOCKED` Outbox poller, deterministic + optional Gemini triage | **Chain of Responsibility** (`CurrencyAndVelocityGuards.PaymentGuardChain`), **Saga + Transactional Outbox**, **Token-Family Refresh Rotation** |
| **`ledger-service` (`:8082`)** | Immutable double-entry journals (`NUMERIC(19,4)` + SQL append-only triggers), hot-account sharding (`S0..S7`), ascending UUID locking, dual-layer reconciliation, SHA-256 hash-chained audit trail | **Consistent-Hashed Sharding** (`HotAccountShardRouter`), **Deterministic Lock Ordering**, **Cryptographic Hash Chain** |
| **`clearing-netting-service` (`:8083`)** | ISO 20022 rail switch, multilateral graph netting vs bilateral offset baseline, controllable chaos fault injector, AES-256-GCM & SSRF-hardened merchant webhooks | **Strategy + Factory** (`ClearingRailStrategyFactory`), **$O(M + N \log N)$ Dual-Heap Min-Transfer Netting** |
| **`frontend` (`:3000`)** | Saga & Chaos Fault Lab, interactive SVG Multilateral Netting graph explorer, Dual-Layer Reconciliation & Hot-Shard monitor, Audit Chain & Webhook console | In-memory JWT storage, `HttpOnly; SameSite=Strict` refresh cookies, unprivileged Nginx edge proxy |

---

## Architecture & Repository Structure

```text
                       ┌──────────────────────────────────────┐
                       │   React 19 + TypeScript Portal       │
                       │   (Nginx Reverse Proxy :3000)        │
                       └──────────────────┬───────────────────┘
                                          │ REST + HttpOnly Refresh Cookie
        ┌─────────────────────────────────┼─────────────────────────────────┐
        ▼                                 ▼                                 ▼
┌───────────────────┐   X-Service   ┌─────────────────────┐   X-Service   ┌────────────────────────┐
│ orchestrator-svc  │◄────HMAC─────►│   ledger-service    │◄────HMAC─────►│ clearing-netting-svc   │
│      (:8081)      │   Auth Token  │       (:8082)       │   Auth Token  │        (:8083)         │
└─────────┬─────────┘               └──────────┬──────────┘               └───────────┬────────────┘
          │                                    │                                      │
          ▼                                    ▼                                      ▼
  [orchestrator_schema]                 [ledger_schema]                       [clearing_schema]
          │                             PostgreSQL 17
          └────────────────► [Redis 7: Lua Rate Limit, JTI Revocation, Velocity]
```

```text
settlegrid/
├── backend/
│   ├── settlegrid-contracts/      # Shared DTOs, ISO 20022 pacs.008/002, SagaState, JWT/HMAC utils
│   ├── orchestrator-service/      # :8081 Auth/RBAC, idempotency, guards, Saga & SKIP LOCKED outbox
│   ├── ledger-service/            # :8082 Double-entry core, S0–S7 shards, reconciliation, audit chain
│   ├── clearing-netting-service/  # :8083 Rail switch, O(N log N) netting, chaos, SSRF-safe webhooks
│   └── config/                    # Checkstyle & SpotBugs rules
├── frontend/                      # :3000 React 19 + TypeScript + Tailwind + Nginx proxy
├── observability/                 # Prometheus alerts + auto-provisioned Grafana dashboard
├── loadtest/                      # E2E verifier/benchmark (Python) & k6 concurrency load script
├── docs/                          # ADRs (docs/adr/) and demo screenshots/video (docs/media/)
└── docker-compose*.yml            # Base, observability, production, and public demo overlays
```

See [ARCHITECTURE.md](ARCHITECTURE.md), [SECURITY.md](SECURITY.md), and [docs/adr/](docs/adr/001-saga-orchestration-and-outbox.md) for deep technical trade-offs.

---

## Live Walkthrough & Screenshots

[![SettleGrid 60-Second Architecture & Live System Walkthrough](docs/media/settlegrid-demo-preview.gif)](docs/media/settlegrid-demo-60s.mp4)

> **▶ [Watch / Download Full 60s 720p H.264 MP4 Walkthrough (`docs/media/settlegrid-demo-60s.mp4`)](docs/media/settlegrid-demo-60s.mp4)** *(Covers edge RBAC auth, Saga chaos fault injection & deterministic reversal triage, $O(M + N \log N)$ multilateral netting SVG comparison, hot-account sharding `S0–S7`, and SHA-256 audit + SSRF validation.)*

| Zero-Trust RBAC Login (`01`) | Saga, Chaos Compensation & Triage (`02`) |
| :---: | :---: |
| ![Zero-Trust RBAC Login](docs/media/01-login-personas.png) | ![Saga & Chaos Lab](docs/media/02-saga-chaos-triage.png) |

| Multilateral Liquidity Netting (`89.54%` Saved) (`03`) | Dual-Layer Reconciliation & Hot Shards (`S0–S7`) (`04`) |
| :---: | :---: |
| ![Multilateral Netting](docs/media/03-multilateral-netting.png) | ![Ledger & Hot Shards](docs/media/04-ledger-hot-shards.png) |

<details>
<summary>View Security Screen: SHA-256 Audit Chain &amp; 422 SSRF Webhook Defense (<code>05</code>)</summary>

![Audit & Webhooks](docs/media/05-audit-ssrf-security.png)

</details>

---

## Prerequisites, Installation & Configuration

### Prerequisites
- **Docker Desktop** (or Docker Engine + Compose v2) — builds and runs the full stack without requiring local JDK or Maven installations
- Optional for local standalone tooling: **Node.js 22+ & npm** (frontend tests), **Python 3** (E2E verifier using stdlib only), **k6** (load test script)

### Installation & Local Quick Start

```powershell
Copy-Item .env.example .env   # Linux/macOS: cp .env.example .env
docker compose up -d --build
docker compose ps
```

### Optional Observability Stack (Prometheus + Grafana)

```powershell
docker compose -f docker-compose.yml -f docker-compose.observability.yml up -d --build
```

| Surface | URL |
| :--- | :--- |
| **Web Portal (React + Nginx)** | `http://localhost:3000` |
| **Orchestrator OpenAPI / Health** | `http://localhost:8081/swagger-ui.html` · `/actuator/health` |
| **Ledger OpenAPI / Health** | `http://localhost:8082/swagger-ui.html` · `/actuator/health` |
| **Clearing & Netting OpenAPI** | `http://localhost:8083/swagger-ui.html` · `/actuator/health` |
| **Prometheus / Grafana** | `http://127.0.0.1:9090` · `http://127.0.0.1:3001` (auto-provisioned SettleGrid dashboard) |

### Key Environment Variables

See [.env.example](.env.example) (local dev) and [.env.prod.example](.env.prod.example) (production). Never commit populated `.env` or `.env.prod` files.

| Variable | Purpose |
| :--- | :--- |
| `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, `POSTGRES_PORT` | Shared PostgreSQL 17 instance credentials and port (each service isolates its own schema) |
| `REDIS_HOST`, `REDIS_PORT`, `REDIS_PASSWORD` | Redis 7 connection for Lua rate limiting, JTI revocation, and velocity tracking |
| `JWT_SECRET`, `JWT_ISSUER`, `JWT_AUDIENCE`, `JWT_ACCESS_TTL_SECONDS`, `JWT_REFRESH_TTL_SECONDS` | Edge JWT signing key (>= 32 bytes; rotate in prod) and token TTL configuration |
| `INTERNAL_SERVICE_SECRET` | Shared HMAC-SHA256 key (`X-Service-Auth`) authenticating `/internal/**` cross-service calls |
| `WEBHOOK_ENCRYPTION_KEY`, `WEBHOOK_ALLOW_PRIVATE_TARGETS_FOR_TEST` | 32-byte AES-256-GCM master key for webhook signing secrets and SSRF private-IP test toggle (`false` in prod) |
| `AUTH_RATE_LIMIT_PER_MINUTE`, `PAYMENT_RATE_LIMIT_PER_MINUTE`, `DAILY_ACCOUNT_VELOCITY_LIMIT`, `LEDGER_HOT_SHARD_COUNT` | Sliding-window request quotas, daily account transfer cap, and hot-account shard count (`8`) |
| `BOOTSTRAP_DEMO_ENABLED`, `VITE_ENABLE_DEMO_PERSONAS`, `COOKIE_SECURE` | Demo persona seeding & UI buttons (`false`/`true` strictly enforced in `prod` profile) |
| `GEMINI_API_KEY`, `GEMINI_MODEL` | Optional Google Gemini key (blank = 100% local deterministic triage; sends PII-redacted traces when set) |

### Local Dev Personas (when `BOOTSTRAP_DEMO_ENABLED=true`)

| Role | Email | Password | Institution |
| :--- | :--- | :--- | :--- |
| `ADMIN` | `admin@settlegrid.dev` | `Admin@SettleGrid2026!` | `INST_ALPHA` |
| `OPERATOR` | `operator@settlegrid.dev` | `Operator@SettleGrid2026!` | `INST_BETA` |
| `AUDITOR` | `auditor@settlegrid.dev` | `Auditor@SettleGrid2026!` | `INST_GAMMA` |
| `MERCHANT` | `merchant@settlegrid.dev` | `Merchant@SettleGrid2026!` | `INST_DELTA` |
| `CUSTOMER` | `alice@settlegrid.dev` | `Customer@SettleGrid2026!` | `INST_ALPHA` |

---

## API Documentation Overview

Interactive Swagger UI and OpenAPI 3 JSON specs are served at `/swagger-ui.html` and `/v3/api-docs` on each backend service (`:8081`, `:8082`, `:8083`). All `/internal/**` endpoints reject unauthenticated traffic (`401`) and require `X-Service-Auth` HMAC tokens.

| Service | Endpoint Group | Role Access |
| :--- | :--- | :--- |
| **Orchestrator (`:8081`)** | `POST /api/v1/auth/register\|login\|refresh\|logout`, `GET /api/v1/auth/me` | Public signup (`CUSTOMER`/`MERCHANT` only); authenticated `/me` |
| **Orchestrator (`:8081`)** | `POST /api/v1/payments` (`Idempotency-Key`), `GET /api/v1/sagas`, `GET /api/v1/sagas/{sagaId}` | Owner-scoped (`CUSTOMER`/`MERCHANT`) or global (`OPERATOR`/`AUDITOR`/`ADMIN`) |
| **Orchestrator (`:8081`)** | `GET /api/v1/sagas/outbox`, `POST /api/v1/sagas/outbox/{id}/replay`, `POST /api/v1/triage/sagas/{sagaId}` | Outbox read/triage: `OPERATOR`/`AUDITOR`/`ADMIN`; DLQ replay: `OPERATOR`/`ADMIN` |
| **Ledger (`:8082`)** | `GET /api/v1/accounts`, `/accounts/directory`, `/accounts/{accountId}` | Owner-scoped or privileged |
| **Ledger (`:8082`)** | `GET /api/v1/ledger/journals`, `/reconciliation`, `/audit/logs`, `/audit/verify` | `ADMIN`, `AUDITOR`, `OPERATOR` |
| **Clearing (`:8083`)** | `GET /api/v1/netting/preview`, `/netting/batches`, `POST /api/v1/netting/execute` | Read: authenticated; execute: `OPERATOR`/`ADMIN` |
| **Clearing (`:8083`)** | `GET /api/v1/clearing/instructions`, `GET\|PUT /api/v1/chaos` | Instructions: `ADMIN`/`AUDITOR`/`OPERATOR`; chaos mutation: `OPERATOR`/`ADMIN` |
| **Clearing (`:8083`)** | `GET\|POST\|DELETE /api/v1/webhooks`, `GET /webhooks/deliveries`, `POST /webhooks/test-dispatch` | Manage: `MERCHANT` (owner-scoped)/`OPERATOR`/`ADMIN`; read-only audit: `AUDITOR` |

---

## Testing & Measured Benchmarks

### 1. Backend Quality Gate (Checkstyle, JUnit 5, SpotBugs)

```powershell
docker run --rm -v "${PWD}\backend:/workspace" -v settlegrid-m2:/root/.m2 -w /workspace `
  maven:3.9.9-eclipse-temurin-21-alpine `
  mvn -B clean checkstyle:check test spotbugs:check
```
*(In GitHub Actions CI with Docker socket access, `mvn -B checkstyle:check verify spotbugs:check` also executes `LedgerPostgresIT` via `maven-failsafe-plugin` and Testcontainers.)*

### 2. Frontend Build, Audit & Vitest Suite

```powershell
cd frontend
npm ci --no-audit --no-fund
npm audit --audit-level=high
npm run build
npm test
```

### 3. End-to-End Live Verification & Load Scripts

```powershell
# Python stdlib E2E functional, security & netting benchmark:
python loadtest/verify_e2e_and_benchmark.py

# Optional k6 concurrent load benchmark:
k6 run loadtest/transfer-netting-benchmark.js
```

Measured against the live Spring Boot `3.5.14` Docker Compose stack:

| Verification / Benchmark | Observed Result |
| :--- | :--- |
| **Backend Unit & WebMvc Tests** | `23/23` passed (`contracts` 4, `ledger` 6, `clearing` 6, `orchestrator` 7), `0` Checkstyle violations, `0` SpotBugs bugs |
| **Frontend Typecheck, Build & Vitest** | `tsc -b && vite build` passed; `5/5` Vitest tests passed; `0` high/critical `npm audit` vulnerabilities |
| **Security & Static Scans (CI-Exact)** | Gitleaks CLI (`v8.24.2`): `no leaks found`; Trivy (`0.59.1`, `vuln,misconfig,secret`): `0` `CRITICAL`/`HIGH` findings |
| **4-Institution Cyclic Netting (`$240 → $190 → $175 → $160`)** | Gross `$765.00` (4 transfers) · Bilateral Baseline `$765.00` (`0%` saved) · Multilateral Netting `$80.00` (3 legs, **`89.5425%` liquidity saved**, zero-sum verified) |
| **Concurrent Opposing Burst (40 reqs, 8 threads)** | `0` failures, `0` PostgreSQL deadlocks, `p50 = 161.9 ms`, `p95 = 281.8 ms` |
| **Dual-Layer Reconciliation & Hot Shards** | `fullyReconciled = true`, `driftedAccountCount = 0`, `8/8` clearing shards active, hash-chain verified (`961` records) |
| **Security & RBAC Probes** | `401` on unauthenticated internal/recon routes, `403` on `ADMIN` public signup and `CUSTOMER` clearing/webhook admin routes, `422` on idempotency payload tamper & SSRF probes (`127.0.0.1`, `169.254.169.254`) |

---

## Security & Privacy Summary

- **Zero-Trust Auth & Sessions:** Public `/api/v1/auth/register` permits only `CUSTOMER`/`MERCHANT` (`403` on privilege escalation); `HttpOnly; SameSite=Strict` refresh cookies rotate with token-family theft revocation; access JWTs stay in React memory (`never localStorage`); 5 failed logins trigger a 15-minute `423` lockout alongside Redis Lua rate limiting (`429`).
- **Cryptographic Integrity & SSRF Defense:** PostgreSQL `BEFORE UPDATE OR DELETE` triggers enforce append-only journals/postings/audits verified via a sequential SHA-256 hash chain; webhook secrets use AES-256-GCM; outbound webhook registration/delivery blocks loopback, link-local (`169.254/16`), RFC1918, CGNAT, and IPv6 ULA targets with HTTP redirects disabled (`Redirect.NEVER`).
- **Production Fail-Fast & Privacy:** `ProdSecretGuard` across all three services blocks startup in `prod` profile if dev secrets, weak DB/Redis passwords, `BOOTSTRAP_DEMO_ENABLED=true`, `COOKIE_SECURE=false`, or private webhook test flags remain set; optional Gemini triage redacts emails, IPs, and account numbers via `PiiMaskingUtil`.

See [SECURITY.md](SECURITY.md) for the complete threat model and responsible disclosure policy.

---

## Deployment Overlays

### Public Portfolio Demo Overlay (`docker-compose.demo.yml`)

For hosting a live resume demo behind an HTTPS reverse proxy (Caddy, Nginx + Certbot, or Cloudflare Tunnel) with rotated secrets in `.env.prod` while keeping the 1-click demo personas and seeded sandbox accounts active:

```powershell
Copy-Item .env.prod.example .env.prod   # Linux/macOS: cp .env.prod.example .env.prod
# Replace every CHANGE_ME placeholder with rotated 64-byte / 32-byte random secrets
docker compose --env-file .env.prod -f docker-compose.yml -f docker-compose.demo.yml up -d --build
```

### Production Deployment Overlay (`docker-compose.prod.yml`)

```powershell
Copy-Item .env.prod.example .env.prod   # Linux/macOS: cp .env.prod.example .env.prod
# Replace every CHANGE_ME placeholder with rotated 64-byte / 32-byte random secrets
docker compose --env-file .env.prod -f docker-compose.yml -f docker-compose.prod.yml up -d --build
```
*(In `prod` profile, `ProdSecretGuard` fails fast if dev/placeholder secrets or demo bootstrap flags remain enabled; place an HTTPS TLS terminator in front of `127.0.0.1:3000`.)*

---

## Known Limitations & Licensing

- **Single-Currency Transfers per Flow:** Each transfer settles within a single currency (`USD`, `EUR`, `INR`, or `GBP`); cross-currency FX conversion is not implemented.
- **Simulated Clearing Rails:** `clearing-netting-service` models ISO 20022 `pacs.008`/`pacs.002` rails and multilateral netting internally rather than connecting to external banking/ACH/FedNow networks; current Compose targets single-host deployments without multi-AZ HA replication or HSM/KMS key custody.
- **Testcontainers Execution:** Local Windows execution without native JDK/Maven uses containerized Maven for unit/WebMvc suites, while full PostgreSQL Testcontainers integration runs on `ubuntu-latest` in `.github/workflows/ci.yml` and end-to-end verification runs against live PostgreSQL 17 + Redis 7 via `loadtest/verify_e2e_and_benchmark.py`.
- **License:** Add your preferred open-source license file (`LICENSE`) before public release. See [SECURITY.md](SECURITY.md) and [CONTRIBUTING.md](CONTRIBUTING.md) for security boundaries and contribution workflow.
