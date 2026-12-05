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
}
