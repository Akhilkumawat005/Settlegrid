# Security & Privacy Policy

## Threat Model & Defense Controls

| Attack Vector | Control Implemented | Enforcement Location |
| :--- | :--- | :--- |
| **Privilege Escalation on Signup** | Public `/api/v1/auth/register` strictly restricts accounts to `CUSTOMER` or `MERCHANT`; requesting elevated roles returns `403 PRIVILEGE_ESCALATION_DENIED`. | `AuthService.java` |
| **Brute-Force Credential Stuffing** | Atomic Redis Lua sliding-window rate limiter (`429`) + 5-failure 15-minute lockout (`423 ACCOUNT_LOCKED`). | `OrchestratorRateLimitFilter.java`, `AuthService.java` |
| **Refresh Token Theft / Replay** | 256-bit `HttpOnly; SameSite=Strict` refresh cookie stored as SHA-256 digest; reuse of a rotated token revokes the entire token family. | `AuthService.java`, `AuthController.java` |
| **Lateral Unauthenticated Internal Calls** | All `/internal/**` endpoints require `X-Service-Auth` HMAC-SHA256 assertions verified via constant-time `MessageDigest.isEqual`. | `ServiceAuthTokenUtil.java`, `SettleGridAuthFilter.java` |
| **Horizontal IDOR** | Non-privileged actors can access only accounts and sagas owned by their authenticated `userId`. | `ActorAuthorizationGuard.java`, `AccountService.java` |
| **Idempotency Payload Tampering** | PostgreSQL advisory lock + SHA-256 request digest check returns `422 IDEMPOTENCY_PAYLOAD_MISMATCH` if an existing key is reused with altered payload. | `SagaOrchestrationService.java` |
| **SSRF via Merchant Webhooks** | Rejects non-HTTP/S, loopback, link-local (`169.254/16`), RFC1918 private, CGNAT (`100.64/10`), and IPv6 ULA targets; disables redirects (`Redirect.NEVER`). | `SsrfUrlValidator.java`, `WebhookService.java` |
| **Webhook Secret Leakage at Rest** | Signing secrets encrypted with AES-256-GCM using unique 96-bit IVs per endpoint. | `AesGcmCryptoUtil.java` |
| **Silent Database Tampering** | PostgreSQL `BEFORE UPDATE OR DELETE` immutability triggers on journals/postings/audits + sequential SHA-256 hash chain (`/api/v1/audit/verify`). | `V1__init_ledger_schema.sql`, `AuditChainService.java` |

## Privacy & Data Flow Boundaries

- **Local Processing:** All core financial state, double-entry postings, and audit trails remain strictly inside local PostgreSQL and Redis instances.
- **Optional External AI Triage:** Only when `GEMINI_API_KEY` is explicitly configured and an operator invokes `/api/v1/triage/sagas/{id}`, `IncidentTriageService` sends a **PII-redacted** trace summary (emails, IPs, and account numbers masked via `PiiMaskingUtil`) to the Gemini API. When `GEMINI_API_KEY` is empty, triage runs 100% locally.
- **Browser Storage:** Access JWTs are stored strictly in React memory (`never localStorage`).

## Responsible Disclosure

If you identify a security issue in SettleGrid, please report it privately to the repository maintainer with reproduction steps rather than opening a public issue with exploit details.
