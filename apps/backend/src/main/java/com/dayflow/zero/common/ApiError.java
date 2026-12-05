package com.dayflow.zero.common;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import org.slf4j.MDC;

/**
 * Standard RFC 9457 / Problem Details compatible error response envelope.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(
        String code,
        String title,
        int status,
        String detail,
        Instant timestamp,
        String requestId,
        List<FieldErrorDetail> errors
) {
    public record FieldErrorDetail(String field, String message) {}

    public static ApiError of(String code, String title, int status, String detail) {
        return new ApiError(code, title, status, detail, Instant.now(), MDC.get(CorrelationIdFilter.MDC_KEY), null);
    }

    public static ApiError withFieldErrors(
            String code, String title, int status, String detail, List<FieldErrorDetail> errors) {
        return new ApiError(code, title, status, detail, Instant.now(), MDC.get(CorrelationIdFilter.MDC_KEY), errors);
    }
}
