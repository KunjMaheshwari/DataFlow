package com.dayflow.zero.inbox.domain;

import com.dayflow.zero.common.DomainValidationException;
import java.util.Locale;

public enum CaptureType {
    TEXT("text/plain", null),
    PDF("application/pdf", "pdf"),
    PNG("image/png", "png"),
    JPEG("image/jpeg", "jpg");

    private final String mimeType;
    private final String extension;

    CaptureType(String mimeType, String extension) {
        this.mimeType = mimeType;
        this.extension = extension;
    }

    public String mimeType() {
        return mimeType;
    }

    public String extension() {
        return extension;
    }

    public boolean isFileBacked() {
        return this != TEXT;
    }

    public static CaptureType parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainValidationException("Invalid capture type", "Capture type must be TEXT, PDF, PNG, or JPEG.");
        }
        try {
            return CaptureType.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new DomainValidationException(
                    "Invalid capture type",
                    "Capture type '" + raw + "' is not supported. Allowed: TEXT, PDF, PNG, JPEG.");
        }
    }
}
