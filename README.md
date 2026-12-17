# SettleGrid

**Distributed Multi-Service Payment Clearing, Saga Orchestration & Multilateral Liquidity Netting Platform**

SettleGrid is an enterprise full-stack distributed payment clearing platform built with **Java 21, Spring Boot 3.5, PostgreSQL 17, Redis 7, Docker, and React 19 (TypeScript + Tailwind CSS)**.

Instead of a single-database CRUD ledger, SettleGrid models three bounded microservices communicating over HMAC-authenticated internal APIs and a PostgreSQL `FOR UPDATE SKIP LOCKED` Transactional Outbox, combining deterministic Saga compensation, consistent-hashed hot-account sharding, and an $O(M + N \log N)$ multilateral liquidity netting engine.

---

## Core Engineering Capabilities & Design Patterns

| Layer / Module | Key Responsibilities | Patterns & Techniques |
| :--- | :--- | :--- |
| **`settlegrid-contracts`** | Shared DTOs, ISO 20022 `pacs.008`/`pacs.002` canonical models, RFC 7807 `ProblemDetail` builder, JWT claims codec, constant-time service HMAC (`X-Service-Auth`), PII masking | **State Pattern** (`SagaState`), immutable Java 21 `record` contracts |
| **`orchestrator-service` (`:8081`)** | Public auth/RBAC, payload-verified idempotency (`pg_advisory_xact_lock` + SHA-256), Redis Lua rate limiting & daily velocity limits, Saga lifecycle, Transactional Outbox worker, read-only incident triage (local deterministic + optional Gemini API) | **Chain of Responsibility** (`CurrencyAndVelocityGuards.PaymentGuardChain`), **Saga + Transactional Outbox**, **Token-Family Refresh Rotation** |
| **`ledger-service` (`:8082`)** | Immutable double-entry journals (`NUMERIC(19,4)` + SQL immutability triggers), hot-account clearing/fee sharding (`S0..S7`), ascending UUID lock ordering, dual-layer reconciliation, SHA-256 hash-chained audit trail | **Consistent-Hashed Sharding** (`HotAccountShardRouter`), **Deterministic Lock Ordering**, **Cryptographic Hash Chain** |
| **`clearing-netting-service` (`:8083`)** | ISO 20022 rail switch, multilateral graph netting vs bilateral offset baseline, controllable chaos fault injector, AES-256-GCM & SSRF-hardened merchant webhooks | **Strategy + Factory** (`ClearingRailStrategyFactory`), **$O(M + N \log N)$ Dual-Heap Min-Transfer Netting** |
| **`frontend` (`:3000`)** | Saga & Chaos Fault Lab, interactive SVG Multilateral Netting graph explorer, Dual-Layer Reconciliation & Hot-Shard distribution monitor, Audit Chain & Webhook console | In-memory JWT storage, `HttpOnly` refresh cookies, unprivileged Nginx reverse proxy |

## Repository Structure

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

See [ARCHITECTURE.md](ARCHITECTURE.md), [SECURITY.md](SECURITY.md), and ADRs in `docs/adr/` for full design trade-offs.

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

## Quick Start

Prerequisites: **Docker Desktop** (or Docker Engine + Compose v2). Copy `.env.example` to `.env` (leave `GEMINI_API_KEY=` blank for 100% local deterministic triage, or supply a Gemini API key to enable optional read-only AI enrichment):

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

### Local Dev Personas (when `BOOTSTRAP_DEMO_ENABLED=true`)

| Role | Email | Password | Institution |
| :--- | :--- | :--- | :--- |
| `ADMIN` | `admin@settlegrid.dev` | `Admin@SettleGrid2026!` | `INST_ALPHA` |
| `OPERATOR` | `operator@settlegrid.dev` | `Operator@SettleGrid2026!` | `INST_BETA` |
| `AUDITOR` | `auditor@settlegrid.dev` | `Auditor@SettleGrid2026!` | `INST_GAMMA` |
| `MERCHANT` | `merchant@settlegrid.dev` | `Merchant@SettleGrid2026!` | `INST_DELTA` |
| `CUSTOMER` | `alice@settlegrid.dev` | `Customer@SettleGrid2026!` | `INST_ALPHA` |

---

## Verification & Measured Benchmarks

### 1. Backend Quality Gate (Checkstyle, JUnit 5, SpotBugs)

```powershell
docker run --rm -v "${PWD}\backend:/workspace" -v settlegrid-m2:/root/.m2 -w /workspace `
  maven:3.9.9-eclipse-temurin-21-alpine `
  mvn -B clean checkstyle:check test spotbugs:check
```
*(In CI with Docker socket access, `mvn -B checkstyle:check verify spotbugs:check` also executes `LedgerPostgresIT` via Testcontainers.)*

### 2. Frontend Build & Vitest Suite

```powershell
cd frontend
npm ci --no-audit --no-fund
npm run build
npm test
```

### 3. End-to-End Live Verification & Benchmark (`loadtest/verify_e2e_and_benchmark.py`)

With the Docker stack running (requires Python 3 stdlib only, zero external packages):

```powershell
python loadtest/verify_e2e_and_benchmark.py
```

Measured against the live Spring Boot 3.5.14 Docker Compose stack:

| Verification / Benchmark | Observed Result |
| :--- | :--- |
| **Backend Unit & WebMvc Tests** | `23/23` passed (`contracts` 4, `ledger` 6, `clearing` 6, `orchestrator` 7), `0` Checkstyle violations, `0` SpotBugs bugs |
| **Frontend Typecheck, Build & Vitest** | `tsc -b && vite build` passed; `5/5` Vitest tests passed; `0` high/critical npm audit vulnerabilities |
| **4-Institution Cyclic Netting (`$240 → $190 → $175 → $160`)** | Gross `$765.00` (4 transfers) · Bilateral Baseline `$765.00` (`0%` saved) · Multilateral Netting `$80.00` (3 legs, **`89.5425%` liquidity saved**, zero-sum verified) |
| **Concurrent Opposing Burst (40 reqs, 8 threads)** | `0` failures, `0` PostgreSQL deadlocks, `p50 = 161.9 ms`, `p95 = 281.8 ms` |
| **Dual-Layer Reconciliation & Hot Shards** | `fullyReconciled = true`, `driftedAccountCount = 0`, `8/8` clearing shards active, hash-chain verified (`961` records) |
| **Security & RBAC Probes** | `401` on unauthenticated internal/recon routes, `403` on `ADMIN` public signup and `CUSTOMER` clearing/webhook admin routes, `422` on idempotency payload tamper & SSRF probes (`127.0.0.1`, `169.254.169.254`) |

---

### Public Portfolio Demo Overlay (`docker-compose.demo.yml`)

For hosting a live resume demo behind an HTTPS reverse proxy (Caddy, Nginx + Certbot, or Cloudflare Tunnel) with rotated secrets in `.env.prod` while keeping the 1-click demo personas and seeded sandbox accounts active:

```powershell
Copy-Item .env.prod.example .env.prod
# Replace every CHANGE_ME placeholder with rotated 64-byte / 32-byte random secrets
docker compose --env-file .env.prod -f docker-compose.yml -f docker-compose.demo.yml up -d --build
```

### Production Deployment Overlay (`docker-compose.prod.yml`)

```powershell
Copy-Item .env.prod.example .env.prod
# Replace every CHANGE_ME placeholder with rotated 64-byte / 32-byte random secrets
docker compose --env-file .env.prod -f docker-compose.yml -f docker-compose.prod.yml up -d --build
```
*(In `prod` profile, `ProdSecretGuard` fails fast if dev/placeholder secrets or demo bootstrap flags remain enabled.)*

## Known Limitations & Licensing

- **Single-Currency Transfers per Flow:** Each transfer settles within a single currency (`USD`, `EUR`, `INR`, or `GBP`); cross-currency FX conversion is not implemented.
- **Testcontainers Execution:** Local Windows execution without native JDK/Maven uses containerized Maven for unit/WebMvc suites, while full PostgreSQL Testcontainers integration runs on `ubuntu-latest` in `.github/workflows/ci.yml` and end-to-end Docker Compose verification runs against real PostgreSQL 17 + Redis 7 via `loadtest/verify_e2e_and_benchmark.py`.
- **License:** Add your preferred open-source license file (`LICENSE`) before public release. See [SECURITY.md](SECURITY.md) and [CONTRIBUTING.md](CONTRIBUTING.md) for security boundaries and development workflow.
