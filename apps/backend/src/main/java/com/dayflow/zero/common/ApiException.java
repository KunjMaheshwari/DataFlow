package com.dayflow.zero.common;

import org.springframework.http.HttpStatus;

public class ApiException extends RuntimeException {

    private final String code;
    private final String title;
    private final HttpStatus status;

    public ApiException(String code, String title, HttpStatus status, String detail) {
        super(detail);
        this.code = code;
        this.title = title;
        this.status = status;
    }

    public String getCode() {
        return code;
    }

    public String getTitle() {
        return title;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
