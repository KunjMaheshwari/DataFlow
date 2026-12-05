package com.dayflow.zero.reminders.domain;

import com.dayflow.zero.common.DomainValidationException;
import java.util.Locale;

public enum DeliveryChannel {
    IN_APP,
    NATIVE_DESKTOP,
    BOTH;

    public static DeliveryChannel parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return BOTH;
        }
        try {
            return DeliveryChannel.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new DomainValidationException(
                    "Invalid delivery channel",
                    "Delivery channel '" + raw + "' is not supported.");
        }
    }
}
