# ADR-003: Zero-Trust Inter-Service Security, Privacy Minimization & Tamper-Evident Audit Chain

- **Status:** Accepted
- **Date:** 2026-12-16
- **Scope:** All SettleGrid services & frontend portal

## Context
Financial systems require strict defense-in-depth across client edge, internal service boundaries, outbound webhooks, and audit logs. Relying only on network isolation or trusting internal HTTP calls exposes lateral movement risks, while unmasked logs or unencrypted secrets leak sensitive user and merchant credentials.

## Decision
1. **Edge Authentication & Session Hardening:**
   - Short-lived JWTs (`iss`, `aud`, `jti`, `role`) stored strictly in React memory (`never localStorage`).
   - `HttpOnly; SameSite=Strict` 256-bit refresh cookies hashed (SHA-256) in PostgreSQL with **token-family reuse detection** (reuse invalidates the entire token family).
   - Redis Lua atomic sliding-window rate limiting and 5-attempt login lockout (`423 ACCOUNT_LOCKED`).
   - Public registration strictly allows `CUSTOMER` or `MERCHANT` (`403 PRIVILEGE_ESCALATION_DENIED` on `ADMIN`/`AUDITOR`/`OPERATOR`).
2. **Signed Inter-Service Authentication (`X-Service-Auth`):**
   - Internal endpoints (`/internal/**`) reject unauthenticated callers even inside the Docker bridge network; services authenticate with short-lived HMAC-SHA256 signed service assertions verified via constant-time comparison (`MessageDigest.isEqual`).
3. **Cryptographic Hash-Chained Audit Log:**
   - Every ledger finality and security mutation appends a sequential `audit_log` entry storing `seq_num`, `prev_hash`, and `chain_hash = SHA256(seq_num | event_type | actor_masked | payload_hash | prev_hash)`, verified live via `/api/v1/audit/verify`.
4. **Privacy-Safe Optional AI Triage:**
   - Gemini incident triage (`POST /api/v1/triage/sagas/{id}`) is strictly read-only, optional (falls back to deterministic diagnosis if `GEMINI_API_KEY` is unset), and masks emails, IPs, and account numbers via `PiiMaskingUtil` prior to external call.
5. **SSRF-Hardened Webhooks:**
   - Signing secrets encrypted at rest with AES-256-GCM; outbound webhook delivery rejects loopback, link-local, RFC1918 private, CGNAT, and ULA targets and disables HTTP redirects (`Redirect.NEVER`).

## Consequences
- **Positive:** Protects against horizontal IDOR, privilege escalation, SSRF, silent DB tampering, and credential leaks.
- **Trade-off:** Requires configuring shared internal service key (`INTERNAL_SERVICE_SECRET`) and AES encryption key (`WEBHOOK_ENCRYPTION_KEY`) via environment variables in `.env` / secret managers.
