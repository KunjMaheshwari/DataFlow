package com.dayflow.zero.reminders.domain;

import java.time.Instant;

public record ReminderDiagnostics(
        String schedulerStatus,
        long pendingCount,
        long dueCount,
        long failedCount,
        long unreadNotificationCount,
        Instant lastSchedulerRunAt,
        String nativeAdapterName,
        boolean nativeNotificationAvailable,
        String notificationPermissionState
) {}
