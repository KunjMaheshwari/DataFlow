package com.dayflow.zero.common;

/**
 * Base class for HTTP-agnostic domain exceptions. Mapped to RFC 9457 ApiError
 * responses at the API boundary by GlobalExceptionHandler.
 */
public abstract class DomainException extends RuntimeException {

    private final String code;
    private final String title;

    protected DomainException(String code, String title, String detail) {
        super(detail);
        this.code = code;
        this.title = title;
    }

    public String getCode() {
        return code;
    }

    public String getTitle() {
        return title;
    }
}
