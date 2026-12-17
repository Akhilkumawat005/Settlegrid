package com.settlegrid.contracts.error;

import org.springframework.http.HttpStatus;

/**
 * Canonical RFC 7807 machine-readable domain error codes.
 */
public enum ErrorCode {
    INVALID_REQUEST(HttpStatus.BAD_REQUEST, "validation/invalid-request"),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "auth/unauthorized"),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "auth/invalid-credentials"),
    ACCOUNT_LOCKED(HttpStatus.LOCKED, "auth/account-locked"),
    PRIVILEGE_ESCALATION_DENIED(HttpStatus.FORBIDDEN, "auth/privilege-escalation-denied"),
    FORBIDDEN_RESOURCE(HttpStatus.FORBIDDEN, "auth/forbidden-resource"),
    RATE_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "security/rate-limit-exceeded"),
    SSRF_TARGET_BLOCKED(HttpStatus.UNPROCESSABLE_ENTITY, "security/ssrf-target-blocked"),
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "domain/resource-not-found"),
    DUPLICATE_RESOURCE(HttpStatus.CONFLICT, "domain/duplicate-resource"),
    IDEMPOTENCY_PAYLOAD_MISMATCH(HttpStatus.UNPROCESSABLE_ENTITY, "payment/idempotency-payload-mismatch"),
    IDEMPOTENCY_IN_PROGRESS(HttpStatus.CONFLICT, "payment/idempotency-in-progress"),
    INSUFFICIENT_FUNDS(HttpStatus.UNPROCESSABLE_ENTITY, "ledger/insufficient-funds"),
    SYSTEM_ACCOUNT_DIRECT_TRANSFER_FORBIDDEN(HttpStatus.FORBIDDEN, "ledger/system-account-forbidden"),
    CURRENCY_MISMATCH(HttpStatus.UNPROCESSABLE_ENTITY, "ledger/currency-mismatch"),
    ACCOUNT_NOT_ACTIVE(HttpStatus.UNPROCESSABLE_ENTITY, "ledger/account-not-active"),
    VELOCITY_LIMIT_EXCEEDED(HttpStatus.UNPROCESSABLE_ENTITY, "risk/velocity-limit-exceeded"),
    ILLEGAL_SAGA_TRANSITION(HttpStatus.CONFLICT, "saga/illegal-state-transition"),
    LEDGER_IMBALANCE_INVARIANT(HttpStatus.INTERNAL_SERVER_ERROR, "ledger/imbalance-invariant-violated"),
    NETTING_CONSERVATION_VIOLATED(HttpStatus.INTERNAL_SERVER_ERROR, "netting/zero-sum-invariant-violated"),
    DOWNSTREAM_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "infra/downstream-unavailable");

    private final HttpStatus httpStatus;
    private final String typeUriSuffix;

    ErrorCode(HttpStatus httpStatus, String typeUriSuffix) {
        this.httpStatus = httpStatus;
        this.typeUriSuffix = typeUriSuffix;
    }

    public HttpStatus getHttpStatus() {
        return httpStatus;
    }

    public String getTypeUriSuffix() {
        return typeUriSuffix;
    }
}
