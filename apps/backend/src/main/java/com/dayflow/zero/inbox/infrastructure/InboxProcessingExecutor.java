package com.dayflow.zero.inbox.infrastructure;

import com.dayflow.zero.common.events.DomainEntityEvents;
import com.dayflow.zero.inbox.domain.ExtractionResult;
import com.dayflow.zero.inbox.domain.InboxItem;
import com.dayflow.zero.inbox.domain.ProcessingStatus;
import jakarta.annotation.PreDestroy;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Lightweight, bounded, local-only single-worker executor for PDF/image extraction.
 * Prevents duplicate concurrent processing of the same item and automatically recovers
 * items left in RECEIVED/QUEUED/PROCESSING after an abrupt application restart.
 */
@Component
public class InboxProcessingExecutor {

    private static final Logger log = LoggerFactory.getLogger(InboxProcessingExecutor.class);
    private static final int MAX_QUEUE_CAPACITY = 256;

    private final InboxRepository repository;
    private final InboxFileStorageAdapter storageAdapter;
    private final DocumentExtractionEngine extractionEngine;
    private final Clock clock;
    private final ApplicationEventPublisher eventPublisher;

    private final Set<String> inFlightIds = ConcurrentHashMap.newKeySet();
    private final ThreadPoolExecutor executor;

    @Autowired
    public InboxProcessingExecutor(
            InboxRepository repository,
            InboxFileStorageAdapter storageAdapter,
            DocumentExtractionEngine extractionEngine,
            Clock clock,
            ApplicationEventPublisher eventPublisher) {
        this.repository = repository;
        this.storageAdapter = storageAdapter;
        this.extractionEngine = extractionEngine;
        this.clock = clock;
        this.eventPublisher = eventPublisher;
        this.executor = new ThreadPoolExecutor(
                1,
                1,
                0L,
                TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(MAX_QUEUE_CAPACITY),
                runnable -> {
                    Thread t = new Thread(runnable, "dayflow-inbox-worker");
                    t.setDaemon(true);
                    return t;
                }
        );
    }

    public InboxProcessingExecutor(
            InboxRepository repository,
            InboxFileStorageAdapter storageAdapter,
            DocumentExtractionEngine extractionEngine,
            Clock clock) {
        this(repository, storageAdapter, extractionEngine, clock, e -> {});
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recoverOnStartup() {
        List<String> recoveredIds = repository.recoverInterruptedItems(clock.instant());
        if (!recoveredIds.isEmpty()) {
            log.info("Recovering {} interrupted inbox item(s) after startup", recoveredIds.size());
            for (String id : recoveredIds) {
                enqueue(id);
            }
        }
    }

    public boolean enqueue(String itemId) {
        if (!inFlightIds.add(itemId)) {
            return false;
        }
        try {
            executor.submit(() -> processItem(itemId));
            return true;
        } catch (RuntimeException rejected) {
            inFlightIds.remove(itemId);
            log.warn("Inbox processing queue rejected item {}: {}", itemId, rejected.getMessage());
            return false;
        }
    }

    void processItem(String itemId) {
        try {
            InboxItem item = repository.findById(itemId).orElse(null);
            if (item == null || !item.captureType().isFileBacked() || item.processingStatus() == ProcessingStatus.ARCHIVED) {
                return;
            }

            repository.markProcessingStarted(itemId, clock.instant());

            // File reading and extraction occur strictly outside any database transaction
            Path filePath = storageAdapter.resolveForReading(item.storageReference());
            ExtractionResult result = extractionEngine.extract(item.captureType(), filePath);

            repository.updateExtractionOutcome(
                    itemId,
                    result.status(),
                    result.extractedText(),
                    result.pageCount(),
                    result.method(),
                    result.errorCode(),
                    result.errorMessage(),
                    clock.instant()
            );
            repository.findById(itemId).ifPresent(updated -> {
                    eventPublisher.publishEvent(new DomainEntityEvents.SearchIndexUpsertEvent(
                            "INBOX_ITEM", updated.id(), updated.title(),
                            updated.extractedText() != null ? updated.extractedText() : "",
                            updated.captureType().name() + " " + updated.processingStatus().name(),
                            updated.captureType().name(), updated.processingStatus().name(),
                            updated.capturedAt().toString().substring(0, 10),
                            updated.archivedAt() != null, "inbox"));
                    if (updated.processingStatus() == ProcessingStatus.READY_FOR_REVIEW) {
                        eventPublisher.publishEvent(new DomainEntityEvents.AutomationTriggerEvent(
                                "INBOX_ITEM_READY_FOR_REVIEW", "INBOX_ITEM", updated.id(),
                                java.util.Map.of(
                                        "title", updated.title(),
                                        "INBOX_PROCESSING_STATUS", updated.processingStatus().name()),
                                "ready"));
                    }
            });
            log.info("Completed inbox extraction (id={}, type={}, status={})",
                    itemId, item.captureType(), result.status());
        } catch (Exception e) {
            log.error("Inbox extraction failed unexpectedly for id={}: {}", itemId, e.getMessage());
            try {
                repository.updateExtractionOutcome(
                        itemId,
                        ProcessingStatus.FAILED,
                        "",
                        null,
                        null,
                        "EXTRACTION_EXCEPTION",
                        e.getMessage() != null ? e.getMessage() : "Unexpected extraction error",
                        clock.instant()
                );
            } catch (Exception ignored) {
                // Best-effort failure persistence
            }
        } finally {
            inFlightIds.remove(itemId);
        }
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
        try {
            executor.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }
}
