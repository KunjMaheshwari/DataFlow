package com.dayflow.zero.common;

public class ResourceNotFoundException extends DomainException {

    public ResourceNotFoundException(String resourceName, String id) {
        super(
                "NOT_FOUND",
                resourceName + " not found",
                resourceName + " with id '" + id + "' was not found.");
    }
}
