package com.dayflow.zero.common.events;

import java.time.Instant;

/**
 * Lightweight intra-process domain lifecycle events published through Spring's
 * ApplicationEventPublisher so modules remain strictly acyclic while keeping
 * cross-module state (e.g., reminders for tasks, commitments, calendar events)
 * transactionally consistent.
 */
public final class DomainEntityEvents {

    private DomainEntityEvents() {}

    public record SourceEntityDeletedEvent(
            String sourceType,
            String sourceEntityId
    ) {}

    public record SourceEntityCreatedEvent(
            String sourceType,
            String sourceEntityId,
            String title,
            Instant dueAt,
            String category
    ) {}

    /**
     * Synchronous intra-transaction search index upsert event.
     * Callers must never pass sensitive identifiers (policy/serial/document numbers,
     * payment secrets, or vault file paths) into any field.
     */
    public record SearchIndexUpsertEvent(
            String entityType,
            String entityId,
            String title,
            String body,
            String tagsText,
            String category,
            String status,
            String relevantDate,
            boolean archived,
            String routeId
    ) {}

    public record SearchIndexRemoveEvent(
            String entityType,
            String entityId
    ) {}

    /**
     * Lightweight intra-process domain trigger event for Local Workflow Automation (Phase 12).
     * Never carries sensitive identifiers or executable payloads.
     */
    public record AutomationTriggerEvent(
            String triggerType,
            String entityType,
            String entityId,
            java.util.Map<String, Object> attributes,
            String idempotencySuffix
    ) {}
}
