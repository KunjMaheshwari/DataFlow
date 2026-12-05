package com.dayflow.zero.system.domain;

import com.dayflow.zero.common.ApiError;
import com.dayflow.zero.common.DomainValidationException;
import java.util.List;

/**
 * Value object enforcing domain invariants for persisted application setting keys,
 * independent of HTTP validation.
 */
public record SettingKey(String value) {

    public static final int MAX_LENGTH = 128;
    private static final String PATTERN = "^[a-zA-Z0-9._-]+$";

    public SettingKey {
        if (value == null || value.isBlank() || value.length() > MAX_LENGTH || !value.matches(PATTERN)) {
            throw new DomainValidationException(
                    "Invalid setting key",
                    "Setting keys must be 1-128 alphanumeric, dot, dash, or underscore characters.",
                    List.of(new ApiError.FieldErrorDetail(
                            "key",
                            "Must match " + PATTERN + " and be at most " + MAX_LENGTH + " characters.")));
        }
    }
}
