package com.dayflow.zero.reminders.domain;

import java.time.Instant;

public record AppNotification(
        String id,
        String reminderId,
        String title,
        String body,
        ReminderSourceType sourceType,
        String sourceEntityId,
        NotificationStatus status,
        boolean nativeDelivered,
        Instant deliveredAt,
        Instant readAt,
        Instant dismissedAt,
        Instant createdAt
) {
    public enum NotificationStatus {
        UNREAD,
        READ,
        DISMISSED
    }
}
