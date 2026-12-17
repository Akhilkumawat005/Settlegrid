## Summary
<!-- Concise explanation of what changed and why. -->

## Linked Architecture / ADR
- [ ] Updated [ARCHITECTURE.md](../ARCHITECTURE.md) or added an ADR under `docs/adr/` if module boundaries or persistence invariants changed.

## Engineering & Financial Integrity Checklist
- [ ] Double-entry invariants (`SUM(DEBIT) == SUM(CREDIT)`) and deterministic ascending lock order preserved.
- [ ] State transitions and idempotency payload hashes remain backward-compatible.
- [ ] No hardcoded secrets, personal machine paths, or unredacted PII in logs/responses.
- [ ] RBAC and SSRF/input validation rules verified for new endpoints.

## Verification
- [ ] `mvn -B checkstyle:check verify spotbugs:check` (backend)
- [ ] `npm run build && npm test` (frontend)
- [ ] `python loadtest/verify_e2e_and_benchmark.py` (if cross-service flows changed)
