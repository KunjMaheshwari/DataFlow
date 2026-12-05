package com.dayflow.zero.commitments.domain;

import com.dayflow.zero.common.DomainValidationException;
import java.util.Locale;

public enum CommitmentType {
    BILL_PAYMENT,
    SUBSCRIPTION,
    INSURANCE,
    RENEWAL,
    APPOINTMENT,
    INTERVIEW,
    FOLLOW_UP,
    DOCUMENT_EXPIRY,
    WARRANTY,
    ASSIGNMENT,
    OTHER;

    public static CommitmentType parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return OTHER;
        }
        try {
            return CommitmentType.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new DomainValidationException(
                    "Invalid commitment type",
                    "Commitment type '" + raw + "' is not supported.");
        }
    }
}
