package com.dayflow.zero.tasks.domain;

import com.dayflow.zero.common.DomainValidationException;
import java.time.Instant;
import java.util.List;

public record Task(
        String id,
        String title,
        String description,
        TaskStatus status,
        TaskPriority priority,
        Instant dueAt,
        Instant startAt,
        Integer estimatedDurationMinutes,
        Integer actualDurationMinutes,
        String categoryId,
        String parentTaskId,
        String sourceInboxItemId,
        int position,
        Instant completedAt,
        Instant archivedAt,
        Instant createdAt,
        Instant updatedAt
) {
    public static final int MAX_TITLE_LENGTH = 200;
    public static final int MAX_DESCRIPTION_LENGTH = 20_000;
    public static final int MAX_HIERARCHY_DEPTH = 3;

    public static String validateTitle(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            throw new DomainValidationException("Invalid task title", "Task title must not be blank.");
        }
        String trimmed = raw.trim();
        if (trimmed.length() > MAX_TITLE_LENGTH) {
            throw new DomainValidationException(
                    "Task title too long",
                    "Task title must be at most " + MAX_TITLE_LENGTH + " characters.");
        }
        return trimmed;
    }

    public static String validateDescription(String raw) {
        if (raw == null) return "";
        if (raw.length() > MAX_DESCRIPTION_LENGTH) {
            throw new DomainValidationException(
                    "Task description too long",
                    "Description must be at most " + MAX_DESCRIPTION_LENGTH + " characters.");
        }
        return raw;
    }

    public static void validateDurations(Integer estimated, Integer actual) {
        if (estimated != null && (estimated < 1 || estimated > 14400)) {
            throw new DomainValidationException(
                    "Invalid estimated duration",
                    "Estimated duration must be between 1 and 14400 minutes.");
        }
        if (actual != null && (actual < 0 || actual > 14400)) {
            throw new DomainValidationException(
                    "Invalid actual duration",
                    "Actual duration must be between 0 and 14400 minutes.");
        }
    }

    public record TaskCategory(
            String id,
            String name,
            String description,
            Instant createdAt,
            Instant updatedAt
    ) {}

    public record TaskTag(
            String id,
            String name,
            Instant createdAt,
            Instant updatedAt
    ) {}

    public record RecurringRule(
            String id,
            String taskId,
            RecurrenceFrequency frequency,
            int intervalValue,
            String timezone,
            Instant nextOccurrenceAt,
            boolean active,
            Instant createdAt,
            Instant updatedAt
    ) {}

    public record SubtaskProgress(int completed, int total) {}

    public record TaskDependencySummary(String id, String title, TaskStatus status) {}

    public record TaskDetails(
            Task task,
            List<TaskTag> tags,
            SubtaskProgress subtaskProgress,
            List<Task> subtasks,
            List<TaskDependencySummary> prerequisites,
            RecurringRule recurrence
    ) {}

    public record TaskOverview(
            long allActive,
            long today,
            long upcoming,
            long overdue,
            long inProgress,
            long blocked,
            long completed,
            long archived
    ) {}
}
