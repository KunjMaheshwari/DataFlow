package com.dayflow.zero.common;

import java.util.List;

/**
 * Raised when a domain invariant or business validation rule is violated,
 * independent of HTTP/Jakarta Bean Validation.
 */
public class DomainValidationException extends DomainException {

    private final List<ApiError.FieldErrorDetail> fieldErrors;

    public DomainValidationException(String title, String detail) {
        this(title, detail, List.of());
    }

    public DomainValidationException(
            String title, String detail, List<ApiError.FieldErrorDetail> fieldErrors) {
        super("VALIDATION_ERROR", title, detail);
        this.fieldErrors = fieldErrors == null ? List.of() : List.copyOf(fieldErrors);
    }

    public List<ApiError.FieldErrorDetail> getFieldErrors() {
        return fieldErrors;
    }
}
