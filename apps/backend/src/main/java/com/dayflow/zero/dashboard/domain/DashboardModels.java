package com.dayflow.zero.dashboard.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Pure domain read-model DTOs for the DayFlow Zero Dashboard & Productivity Overview.
 */
public final class DashboardModels {

    private DashboardModels() {}

    public record DailySummary(
            long tasksDueToday,
            long tasksCompletedToday,
            long activePendingTasks,
            long overdueTasks,
            long upcomingCommitmentsCount,
            long overdueCommitmentsCount,
            long dueRemindersCount
    ) {}

    public record FocusItem(
            String id,
            String sourceType,
            String title,
            String priority,
            String status,
            Instant dueAt,
            boolean overdue,
            String categoryLabel,
            boolean completed
    ) {}

    public record SchedulePreviewItem(
            String id,
            String sourceType,
            String sourceEntityId,
            String category,
            String title,
            Instant startsAt,
            Instant endsAt,
            boolean allDay,
            boolean dateOnly,
            boolean completed,
            String priority,
            String location
    ) {}

    public record InboxPreviewItem(
            String id,
            String title,
            String captureType,
            String processingStatus,
            Instant capturedAt
    ) {}

    public record InboxSnapshot(
            long awaitingReviewCount,
            long processingCount,
            long needsOcrCount,
            long failedCount,
            List<InboxPreviewItem> recentItems
    ) {}

    public record UpcomingCommitmentItem(
            String id,
            String title,
            String commitmentType,
            String status,
            String effectiveStatus,
            String priority,
            Instant dueAt,
            Long daysRemaining,
            BigDecimal amount,
            String currency
    ) {}

    public record ReminderPreviewItem(
            String id,
            String title,
            String sourceType,
            String sourceEntityId,
            String status,
            String effectiveStatus,
            Instant scheduledAt,
            Instant snoozedUntil
    ) {}

    public record ReminderSnapshot(
            long upcomingCount,
            long dueCount,
            long failedCount,
            long unreadNotificationCount,
            List<ReminderPreviewItem> items
    ) {}

    public record DailyCompletionPoint(
            String date,
            String dayLabel,
            long completedCount
    ) {}

    public record ProductivityMetrics(
            String period,
            String fromDate,
            String toDate,
            String timezone,
            long completedToday,
            long completedInPeriod,
            long pendingTasks,
            long overdueTasks,
            long commitmentsDueSoon,
            double completionRatePercent,
            List<DailyCompletionPoint> dailyTrend
    ) {}

    public record PersonalAdminPreviewItem(
            String id,
            String obligationType,
            String title,
            String provider,
            String date,
            long daysRemaining,
            String status,
            Long amountMinor,
            String currency,
            Integer minorUnitScale
    ) {}

    public record PersonalAdminSnapshot(
            long totalActiveObligations,
            long billsDueSoon,
            long upcomingSubscriptionRenewals,
            long insuranceRenewals,
            long expiringWarranties,
            long expiringDocuments,
            long overdueObligations,
            List<PersonalAdminPreviewItem> upcomingItems
    ) {}

    public record DashboardOverview(
            String greeting,
            String profileDisplayName,
            String timezone,
            String currentDate,
            String weekday,
            DailySummary dailySummary,
            List<FocusItem> focusItems,
            List<SchedulePreviewItem> upcomingSchedule,
            InboxSnapshot inboxSnapshot,
            List<UpcomingCommitmentItem> upcomingCommitments,
            ReminderSnapshot reminderSnapshot,
            ProductivityMetrics productivity,
            PersonalAdminSnapshot personalAdminSnapshot,
            List<String> degradedSections
    ) {}

    public record TodayDashboardView(
            String currentDate,
            String timezone,
            DailySummary dailySummary,
            List<FocusItem> focusItems,
            List<SchedulePreviewItem> todaySchedule
    ) {}

    public record UpcomingDashboardView(
            Instant from,
            Instant to,
            String timezone,
            List<SchedulePreviewItem> scheduleEntries,
            List<UpcomingCommitmentItem> upcomingCommitments
    ) {}
}
