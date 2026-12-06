package com.dayflow.zero.dashboard.domain;

import java.util.List;

/**
 * Pure, deterministic domain models for Productivity Analytics (Phase 12 Component B).
 * All calculations derive strictly from persisted domain records; zero AI involvement.
 */
public final class AnalyticsModels {

    private AnalyticsModels() {}

    public record AnalyticsOverview(
            String timezone,
            long totalTasks,
            long completedTasks,
            long pendingTasks,
            long overdueTasks,
            double completionPercentage,
            long activeCommitments,
            long upcomingObligations,
            boolean hasData
    ) {}

    public record DailyAnalytics(
            String date,
            String timezone,
            long tasksCompletedToday,
            long tasksCreatedToday,
            long tasksOverdueToday,
            long commitmentsDueToday,
            double completionRate,
            boolean hasData
    ) {}

    public record TrendPoint(
            String date,
            String label,
            long tasksCompleted,
            long tasksCreated,
            long overdueTasks,
            long commitmentsCompleted
    ) {}

    public record WeeklyAnalytics(
            String fromDate,
            String toDate,
            String timezone,
            long totalCompleted,
            long totalCreated,
            long totalCommitmentsCompleted,
            List<TrendPoint> days,
            boolean hasData
    ) {}

    public record MonthlyAnalytics(
            String month,
            String fromDate,
            String toDate,
            String timezone,
            long tasksCompleted,
            long tasksCreated,
            double completionPercentage,
            long outstandingCommitments,
            long previousMonthCompleted,
            double changeVsPreviousMonthPercent,
            List<TrendPoint> weeklyTrend,
            boolean hasData
    ) {}

    public record CategoryCount(
            String categoryName,
            long count
    ) {}

    public record WorkloadBucket(
            String priority,
            long count
    ) {}

    public record ProductivityInsights(
            String timezone,
            boolean sufficientData,
            String mostProductiveDay,
            long mostProductiveDayCount,
            Double averageCompletionHours,
            List<CategoryCount> frequentlyOverdueCategories,
            List<WorkloadBucket> workloadDistribution,
            String trendSummary,
            String emptyStateMessage
    ) {}
}
