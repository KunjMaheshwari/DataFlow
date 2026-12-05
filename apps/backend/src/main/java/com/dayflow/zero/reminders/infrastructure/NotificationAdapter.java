package com.dayflow.zero.reminders.infrastructure;

import com.dayflow.zero.reminders.domain.ReminderSourceType;

/**
 * Platform-independent notification delivery abstraction.
 * Keeps macOS/Windows/Linux specifics out of the reminder domain and scheduler.
 */
public interface NotificationAdapter {

    record DeliveryPayload(
            String reminderId,
            String title,
            String body,
            ReminderSourceType sourceType,
            String sourceEntityId,
            boolean soundEnabled
    ) {}

    record DeliveryOutcome(
            boolean delivered,
            boolean nativeDispatched,
            String errorMessage
    ) {
        public static DeliveryOutcome success(boolean nativeDispatched) {
            return new DeliveryOutcome(true, nativeDispatched, null);
        }

        public static DeliveryOutcome failure(String error) {
            return new DeliveryOutcome(false, false, error);
        }
    }

    DeliveryOutcome deliver(DeliveryPayload payload);

    String adapterName();

    boolean isNativeAvailable();

    String permissionState();

    void updateNativeState(boolean nativeAvailable, String permissionState);
}
