package com.dayflow.zero.inbox.application;

import com.dayflow.zero.common.DomainConflictException;
import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.common.ResourceNotFoundException;
import com.dayflow.zero.common.TimeAndIdConfiguration;
import com.dayflow.zero.common.events.DomainEntityEvents;
import com.dayflow.zero.common.pagination.Pagination;
import com.dayflow.zero.inbox.domain.CaptureType;
import com.dayflow.zero.inbox.domain.ExtractionMethod;
import com.dayflow.zero.inbox.domain.ExtractionResult;
import com.dayflow.zero.inbox.domain.InboxItem;
import com.dayflow.zero.inbox.domain.InboxOverview;
import com.dayflow.zero.inbox.domain.ProcessingStatus;
import com.dayflow.zero.inbox.infrastructure.DocumentExtractionEngine;
import com.dayflow.zero.inbox.infrastructure.InboxFileStorageAdapter;
import com.dayflow.zero.inbox.infrastructure.InboxProcessingExecutor;
import com.dayflow.zero.inbox.infrastructure.InboxRepository;
import com.dayflow.zero.inbox.infrastructure.TesseractOcrAdapter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InboxService {

    private static final Logger log = LoggerFactory.getLogger(InboxService.class);

    public record FileCaptureOutcome(InboxItem item, boolean duplicate) {}

    public record InboxContentPayload(byte[] bytes, String mimeType, String originalFilename) {}

    public record InboxDiagnostics(
            boolean ocrEnabled,
            boolean ocrAvailable,
            String ocrVersion,
            String ocrLanguage,
            List<String> installedOcrLanguages,
            long maxUploadBytes,
            int maxPdfPages,
            int maxTextLength,
            List<String> supportedCaptureTypes
    ) {}

    private final InboxRepository repository;
    private final InboxFileStorageAdapter storageAdapter;
    private final InboxProcessingExecutor processingExecutor;
    private final TesseractOcrAdapter ocrAdapter;
    private final DocumentExtractionEngine extractionEngine;
    private final Clock clock;
    private final ApplicationEventPublisher eventPublisher;

    @Autowired
    public InboxService(
            InboxRepository repository,
            InboxFileStorageAdapter storageAdapter,
            InboxProcessingExecutor processingExecutor,
            TesseractOcrAdapter ocrAdapter,
            DocumentExtractionEngine extractionEngine,
            Clock clock,
            ApplicationEventPublisher eventPublisher) {
        this.repository = repository;
        this.storageAdapter = storageAdapter;
        this.processingExecutor = processingExecutor;
        this.ocrAdapter = ocrAdapter;
        this.extractionEngine = extractionEngine;
        this.clock = clock;
        this.eventPublisher = eventPublisher;
    }

    /**
     * Application-layer extraction hook so Documents reuses Smart Inbox's PDFBox/Tesseract
     * extraction pipeline without violating module infrastructure boundaries.
     */
    public ExtractionResult extractFile(CaptureType captureType, Path filePath) {
        return extractionEngine.extract(captureType, filePath);
    }

    /**
     * Quick text capture. Immediately available for review (no OCR/document processing required).
     * Text captures are never deduplicated by content.
     */
    @Transactional
    public InboxItem captureText(String rawTitle, String rawContent) {
        String content = InboxItem.validateTextContent(rawContent);
        String title = (rawTitle == null || rawTitle.isBlank())
                ? deriveTitleFromText(content)
                : InboxItem.validateTitle(rawTitle);

        Instant now = clock.instant();
        InboxItem item = new InboxItem(
                TimeAndIdConfiguration.newEntityId(),
                title,
                CaptureType.TEXT,
                null,
                null,
                CaptureType.TEXT.mimeType(),
                content.getBytes(StandardCharsets.UTF_8).length,
                null,
                ProcessingStatus.READY_FOR_REVIEW,
                content,
                content.length(),
                null,
                ExtractionMethod.DIRECT_TEXT,
                null,
                null,
                now,
                now,
                now,
                null,
                null,
                now,
                now
        );
        repository.insert(item);
        publishInboxSearchUpsert(item);
        eventPublisher.publishEvent(new DomainEntityEvents.AutomationTriggerEvent(
                "INBOX_ITEM_READY_FOR_REVIEW", "INBOX_ITEM", item.id(),
                java.util.Map.of(
                        "title", item.title(),
                        "INBOX_PROCESSING_STATUS", item.processingStatus().name()),
                "ready"));
        log.info("Captured text inbox item (id={})", item.id());
        return item;
    }

    /**
     * Universal file capture (PDF, PNG, JPEG).
     * Validates magic bytes & size, performs SHA-256 duplicate detection against active (non-archived) items,
     * writes original atomically outside DB transaction, persists metadata with compensating cleanup,
     * and enqueues asynchronous extraction.
     */
    public FileCaptureOutcome captureFile(String rawFilename, byte[] bytes) {
        InboxFileStorageAdapter.ValidatedUpload validated = storageAdapter.validateUpload(rawFilename, bytes);

        Optional<InboxItem> existing = repository.findActiveBySha256(validated.sha256Checksum());
        if (existing.isPresent()) {
            log.info("Duplicate file detected (existingId={}, sha256Prefix={})",
                    existing.get().id(), validated.sha256Checksum().substring(0, 12));
            return new FileCaptureOutcome(existing.get(), true);
        }

        InboxFileStorageAdapter.StoredFile stored = storageAdapter.storeAtomically(validated.captureType(), bytes);
        try {
            InboxItem created = insertQueuedFileRecord(validated, stored.storageReference());
            processingExecutor.enqueue(created.id());
            log.info("Captured file inbox item (id={}, type={}, size={})",
                    created.id(), created.captureType(), created.fileSizeBytes());
            return new FileCaptureOutcome(created, false);
        } catch (RuntimeException ex) {
            storageAdapter.deleteQuietly(stored.storageReference());
            throw ex;
        }
    }

    @Transactional
    protected InboxItem insertQueuedFileRecord(
            InboxFileStorageAdapter.ValidatedUpload validated,
            String storageReference) {
        Instant now = clock.instant();
        String title = deriveTitleFromFilename(validated.sanitizedFilename());
        InboxItem item = new InboxItem(
                TimeAndIdConfiguration.newEntityId(),
                title,
                validated.captureType(),
                validated.sanitizedFilename(),
                storageReference,
                validated.captureType().mimeType(),
                validated.byteSize(),
                validated.sha256Checksum(),
                ProcessingStatus.QUEUED,
                "",
                0,
                null,
                null,
                null,
                null,
                now,
                null,
                null,
                null,
                null,
                now,
                now
        );
        repository.insert(item);
        publishInboxSearchUpsert(item);
        return item;
    }

    @Transactional(readOnly = true)
    public Pagination.PageResponse<InboxItem> listInbox(
            ProcessingStatus statusFilter,
            CaptureType typeFilter,
            String query,
            boolean includeArchived,
            Pagination.PageRequest pageRequest) {
        return repository.list(statusFilter, typeFilter, query, includeArchived, pageRequest);
    }

    @Transactional(readOnly = true)
    public InboxOverview getOverview() {
        return repository.getOverview();
    }

    @Transactional(readOnly = true)
    public InboxItem getItem(String id) {
        TimeAndIdConfiguration.requireValidId(id, "id");
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Inbox item", id));
    }

    public InboxContentPayload loadContent(String id) {
        InboxItem item = getItem(id);
        if (!item.captureType().isFileBacked() || item.storageReference() == null) {
            throw new DomainValidationException(
                    "No binary content",
                    "Text captures do not have an attached binary file.");
        }
        byte[] bytes = storageAdapter.readBytes(item.storageReference());
        return new InboxContentPayload(bytes, item.mimeType(), item.originalFilename());
    }

    @Transactional
    public InboxItem updateItem(String id, String rawTitle, String rawExtractedText) {
        InboxItem current = getItem(id);
        if (rawTitle == null && rawExtractedText == null) {
            throw new DomainValidationException(
                    "Empty update",
                    "Provide at least 'title' or 'extractedText' to update.");
        }
        String nextTitle = rawTitle != null ? InboxItem.validateTitle(rawTitle) : current.title();
        String nextText = rawExtractedText != null
                ? InboxItem.validateEditableExtractedText(rawExtractedText)
                : current.extractedText();

        repository.updateEdits(id, nextTitle, nextText, clock.instant());
        InboxItem updated = getItem(id);
        publishInboxSearchUpsert(updated);
        return updated;
    }

    public InboxItem retryProcessing(String id) {
        InboxItem item = getItem(id);
        if (!item.captureType().isFileBacked()) {
            throw new DomainConflictException(
                    "Retry not applicable",
                    "Text items do not require file extraction.");
        }
        if (item.processingStatus() == ProcessingStatus.ARCHIVED) {
            throw new DomainConflictException(
                    "Cannot retry archived item",
                    "Archived inbox items cannot be reprocessed.");
        }
        if (item.processingStatus() == ProcessingStatus.PROCESSING || item.processingStatus() == ProcessingStatus.QUEUED) {
            return item;
        }
        markQueuedTransactional(id);
        processingExecutor.enqueue(id);
        return getItem(id);
    }

    @Transactional
    protected void markQueuedTransactional(String id) {
        repository.markQueued(id, clock.instant());
    }

    @Transactional
    public InboxItem markReviewed(String id) {
        InboxItem item = getItem(id);
        if (item.processingStatus() == ProcessingStatus.ARCHIVED) {
            throw new DomainConflictException("Item archived", "Archived items cannot be marked reviewed.");
        }
        repository.markReviewed(id, clock.instant());
        InboxItem reviewed = getItem(id);
        publishInboxSearchUpsert(reviewed);
        return reviewed;
    }

    @Transactional
    public InboxItem archiveItem(String id) {
        getItem(id);
        repository.markArchived(id, clock.instant());
        InboxItem archived = getItem(id);
        publishInboxSearchUpsert(archived);
        return archived;
    }

    @Transactional
    public void deleteItem(String id) {
        InboxItem item = getItem(id);
        repository.deleteById(id);
        eventPublisher.publishEvent(new DomainEntityEvents.SearchIndexRemoveEvent("INBOX_ITEM", id));
        if (item.storageReference() != null) {
            storageAdapter.deleteQuietly(item.storageReference());
        }
        log.info("Deleted inbox item (id={})", id);
    }

    public InboxDiagnostics getDiagnostics() {
        TesseractOcrAdapter.OcrDiagnostics ocr = ocrAdapter.inspectDiagnostics();
        return new InboxDiagnostics(
                ocr.enabled(),
                ocr.available(),
                ocr.version(),
                ocr.configuredLanguage(),
                ocr.installedLanguages(),
                InboxItem.MAX_UPLOAD_BYTES,
                InboxItem.MAX_PDF_PAGES,
                InboxItem.MAX_TEXT_LENGTH,
                List.of("TEXT", "PDF", "PNG", "JPEG")
        );
    }

    private void publishInboxSearchUpsert(InboxItem it) {
        eventPublisher.publishEvent(new DomainEntityEvents.SearchIndexUpsertEvent(
                "INBOX_ITEM", it.id(), it.title(),
                it.extractedText() != null ? it.extractedText() : "",
                it.captureType().name() + " " + it.processingStatus().name(),
                it.captureType().name(), it.processingStatus().name(),
                it.capturedAt().toString().substring(0, 10),
                it.archivedAt() != null, "inbox"));
    }

    private static String deriveTitleFromText(String content) {
        String firstLine = content.trim().split("\\R", 2)[0].trim();
        if (firstLine.length() > 80) {
            return firstLine.substring(0, 77).trim() + "...";
        }
        return firstLine.isEmpty() ? "Untitled Note" : firstLine;
    }

    private static String deriveTitleFromFilename(String filename) {
        int dot = filename.lastIndexOf('.');
        String stem = dot > 0 ? filename.substring(0, dot) : filename;
        stem = stem.replace('_', ' ').replace('-', ' ').trim();
        return stem.isEmpty() ? filename : InboxItem.validateTitle(stem);
    }
}
