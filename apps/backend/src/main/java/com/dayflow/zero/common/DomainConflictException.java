package com.dayflow.zero.common;

public class DomainConflictException extends DomainException {

    public DomainConflictException(String title, String detail) {
        super("CONFLICT", title, detail);
    }
}
