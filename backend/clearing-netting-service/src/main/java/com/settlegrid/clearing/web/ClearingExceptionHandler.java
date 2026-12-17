package com.settlegrid.clearing.web;

import com.settlegrid.contracts.error.DomainException;
import com.settlegrid.contracts.error.ProblemDetailBuilder;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.stream.Collectors;

@RestControllerAdvice
public class ClearingExceptionHandler {
    @ExceptionHandler(DomainException.class)
    public ProblemDetail onDomainException(DomainException ex) {
        return ProblemDetailBuilder.fromDomainException(ex);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail onValidationException(MethodArgumentNotValidException ex) {
        String msg = ex.getBindingResult().getFieldErrors().stream()
                .map(err -> err.getField() + ": " + err.getDefaultMessage())
                .collect(Collectors.joining("; "));
        return ProblemDetailBuilder.validationError(msg);
    }
}
