package com.dayflow.zero.inbox.domain;

import com.dayflow.zero.common.DomainValidationException;
import java.util.Locale;

public enum ProcessingStatus {
    RECEIVED,
    QUEUED,
    PROCESSING,
    READY_FOR_REVIEW,
    NEEDS_OCR,
    FAILED,
    ARCHIVED;

    public boolean isRetryable() {
        return this == FAILED || this == NEEDS_OCR || this == RECEIVED;
    }

    public boolean isInFlight() {
        return this == RECEIVED || this == QUEUED || this == PROCESSING;
    }

    public static ProcessingStatus parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainValidationException("Invalid processing status", "Processing status must not be blank.");
        }
        try {
            return ProcessingStatus.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new DomainValidationException(
                    "Invalid processing status",
                    "Status '" + raw + "' is not supported.");
        }
    }
}
