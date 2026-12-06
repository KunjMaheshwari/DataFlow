package com.dayflow.zero.search.application;

import com.dayflow.zero.common.events.DomainEntityEvents.SearchIndexRemoveEvent;
import com.dayflow.zero.common.events.DomainEntityEvents.SearchIndexUpsertEvent;
import com.dayflow.zero.search.infrastructure.GlobalSearchRepository;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Synchronous intra-transaction listener keeping SQLite FTS5 `search_index` and
 * `search_metadata` consistent with authoritative domain tables without creating
 * cross-module dependency cycles.
 */
@Component
public class SearchIndexEventListener {

    private static final Logger log = LoggerFactory.getLogger(SearchIndexEventListener.class);

    private final GlobalSearchRepository repository;
    private final Clock clock;

    public SearchIndexEventListener(GlobalSearchRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @EventListener
    public void onUpsert(SearchIndexUpsertEvent event) {
        if (event == null || event.entityType() == null || event.entityId() == null) return;
        try {
            repository.upsert(event, clock.instant());
        } catch (Exception ex) {
            // Search failures must never corrupt domain records
            log.warn("Search index upsert skipped for {} ({}): {}",
                    event.entityType(), event.entityId(), ex.getMessage());
        }
    }

    @EventListener
    public void onRemove(SearchIndexRemoveEvent event) {
        if (event == null || event.entityType() == null || event.entityId() == null) return;
        try {
            repository.remove(event.entityType(), event.entityId());
        } catch (Exception ex) {
            log.warn("Search index removal skipped for {} ({}): {}",
                    event.entityType(), event.entityId(), ex.getMessage());
        }
    }
}
