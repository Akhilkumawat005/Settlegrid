package com.settlegrid.contracts.error;

import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

import java.net.URI;
import java.time.Instant;

/**
 * Shared RFC 7807 ProblemDetail factory for uniform API error contracts.
 */
public final class ProblemDetailBuilder {
    private ProblemDetailBuilder() {
    }

    public static ProblemDetail fromDomainException(DomainException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(ex.getErrorCode().getHttpStatus(), ex.getMessage());
        pd.setTitle(ex.getErrorCode().name());
        pd.setType(URI.create("https://settlegrid.dev/errors/" + ex.getErrorCode().getTypeUriSuffix()));
        pd.setProperty("errorCode", ex.getErrorCode().name());
        pd.setProperty("correlationId", MDC.get("correlationId"));
        pd.setProperty("timestamp", Instant.now().toString());
        return pd;
    }

    public static ProblemDetail validationError(String details) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, details);
        pd.setTitle("VALIDATION_FAILED");
        pd.setType(URI.create("https://settlegrid.dev/errors/validation/invalid-request"));
        pd.setProperty("errorCode", ErrorCode.INVALID_REQUEST.name());
        pd.setProperty("correlationId", MDC.get("correlationId"));
        pd.setProperty("timestamp", Instant.now().toString());
        return pd;
    }
}
