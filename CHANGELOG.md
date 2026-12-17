# Changelog

## [0.1.0] - 2026-12-17
### Added
- Multi-service distributed banking & payment platform (`orchestrator-service`, `ledger-service`, `clearing-netting-service`, `settlegrid-contracts`).
- Orchestration Saga state machine with PostgreSQL `FOR UPDATE SKIP LOCKED` Transactional Outbox and compensating reversal journals.
- Consistent-hashed hot-account sharding (`SYSTEM_CLEARING_SHARD_0..7`, `SYSTEM_FEE_SHARD_0..7`) with ascending UUID lock ordering and dual-layer reconciliation.
- $O(M + N \log N)$ Multilateral Liquidity Netting engine with bilateral baseline comparison and zero-sum conservation verification.
- ISO 20022 `pacs.008` / `pacs.002` clearing switch with Chaos Fault Injector and SSRF-hardened AES-256-GCM webhooks.
- Tamper-evident SHA-256 hash-chained audit trail and privacy-safe deterministic/Gemini incident triage.
- React 19 + TypeScript operations portal with SVG Multilateral Netting graph visualizer.
- Production hardening (`docker-compose.prod.yml`, `.env.prod.example`, `ProdSecretGuard`) and GitHub Actions CI + PR template (`ci.yml`, Gitleaks, Trivy, `npm audit`, Checkstyle, SpotBugs).
