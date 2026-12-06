package com.dayflow.zero.documents.application;

import com.dayflow.zero.commitments.application.CommitmentService;
import com.dayflow.zero.common.DomainConflictException;
import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.common.ResourceNotFoundException;
import com.dayflow.zero.common.TimeAndIdConfiguration;
import com.dayflow.zero.common.events.DomainEntityEvents;
import com.dayflow.zero.common.pagination.Pagination;
import com.dayflow.zero.documents.domain.DocumentModels;
import com.dayflow.zero.documents.domain.DocumentModels.DocumentAuditEntry;
import com.dayflow.zero.documents.domain.DocumentModels.DocumentCategory;
import com.dayflow.zero.documents.domain.DocumentModels.DocumentDetails;
import com.dayflow.zero.documents.domain.DocumentModels.DocumentExtractionInfo;
import com.dayflow.zero.documents.domain.DocumentModels.DocumentFolder;
import com.dayflow.zero.documents.domain.DocumentModels.DocumentPreviewMetadata;
import com.dayflow.zero.documents.domain.DocumentModels.DocumentReference;
import com.dayflow.zero.documents.domain.DocumentModels.DocumentSourceType;
import com.dayflow.zero.documents.domain.DocumentModels.DocumentSummary;
import com.dayflow.zero.documents.domain.DocumentModels.DocumentVersion;
import com.dayflow.zero.documents.domain.DocumentModels.ExtractionMethod;
import com.dayflow.zero.documents.domain.DocumentModels.ExtractionStatus;
import com.dayflow.zero.documents.domain.DocumentModels.ImportDocumentOutcome;
import com.dayflow.zero.documents.domain.DocumentModels.ReferenceTargetType;
import com.dayflow.zero.documents.domain.DocumentModels.StorageOverview;
import com.dayflow.zero.documents.domain.DocumentModels.SupportedFileFormat;
import com.dayflow.zero.documents.infrastructure.DocumentRepository;
import com.dayflow.zero.documents.infrastructure.DocumentVaultAdapter;
import com.dayflow.zero.inbox.application.InboxService;
import com.dayflow.zero.inbox.domain.CaptureType;
import com.dayflow.zero.inbox.domain.ExtractionResult;
import com.dayflow.zero.inbox.domain.InboxItem;
import com.dayflow.zero.personaladmin.application.PersonalAdminService;
import com.dayflow.zero.tasks.application.TaskService;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DocumentService {

    private static final Logger log = LoggerFactory.getLogger(DocumentService.class);

    public record DocumentContentPayload(
            byte[] bytes,
            String mimeType,
            String originalFilename
    ) {}

    public record UpdateMetadataCommand(
            String displayName,
            String description,
            boolean folderIdProvided,
            String folderId,
            boolean categoryIdProvided,
            String categoryId,
            List<String> tags
    ) {}

    private final DocumentRepository repository;
    private final DocumentVaultAdapter vaultAdapter;
    private final InboxService inboxService;
    private final TaskService taskService;
    private final CommitmentService commitmentService;
    private final PersonalAdminService personalAdminService;
    private final Clock clock;
    private final ApplicationEventPublisher eventPublisher;

    public DocumentService(
            DocumentRepository repository,
            DocumentVaultAdapter vaultAdapter,
            InboxService inboxService,
            TaskService taskService,
            CommitmentService commitmentService,
            PersonalAdminService personalAdminService,
            Clock clock,
            ApplicationEventPublisher eventPublisher) {
        this.repository = repository;
        this.vaultAdapter = vaultAdapter;
        this.inboxService = inboxService;
        this.taskService = taskService;
        this.commitmentService = commitmentService;
        this.personalAdminService = personalAdminService;
        this.clock = clock;
        this.eventPublisher = eventPublisher;
    }

    // ==================== IMPORT ====================

    @Transactional
    public ImportDocumentOutcome importDocument(
            String rawFilename,
            byte[] bytes,
            String displayNameOverride,
            String description,
            String folderId,
            String categoryId,
            List<String> rawTags,
            boolean allowDuplicate) {
        DocumentVaultAdapter.ValidatedDocumentFile validated = vaultAdapter.validate(rawFilename, bytes);

        if (!allowDuplicate) {
            Optional<DocumentSummary> existing = repository.findActiveBySha256(validated.sha256Checksum());
            if (existing.isPresent()) {
                log.info("Duplicate document content detected (existingId={}, shaPrefix={})",
                        existing.get().id(), validated.sha256Checksum().substring(0, 12));
                return new ImportDocumentOutcome(true, existing.get(), null);
            }
        }

        if (folderId != null && !folderId.isBlank()) {
            requireActiveFolder(folderId.trim());
        } else {
            folderId = null;
        }
        if (categoryId != null && !categoryId.isBlank()) {
            requireCategory(categoryId.trim());
        } else {
            categoryId = "cat-other";
        }

        String displayName = (displayNameOverride != null && !displayNameOverride.isBlank())
                ? DocumentModels.validateDisplayName(displayNameOverride)
                : DocumentModels.validateDisplayName(stripExtension(validated.sanitizedFilename()));
        String desc = DocumentModels.normalizeDescription(description);
        List<String> tags = DocumentModels.normalizeTags(rawTags);

        DocumentVaultAdapter.StoredDocumentBlob stored = vaultAdapter.storeAtomically(
                validated.format(), validated.sha256Checksum(), bytes);
        try {
            Instant now = clock.instant();
            String docId = TimeAndIdConfiguration.newEntityId();
            String versionId = TimeAndIdConfiguration.newEntityId();

            DocumentExtractionInfo extraction = runLocalExtraction(
                    docId, versionId, validated.format(), stored.absolutePath(), bytes, now);

            repository.insertDocument(
                    docId, displayName, desc, folderId, categoryId, versionId,
                    DocumentSourceType.IMPORT, null, false, now);

            DocumentVersion version = new DocumentVersion(
                    versionId, docId, 1, validated.sanitizedFilename(), stored.storageRef(),
                    validated.format().mimeType(), validated.format().extension(),
                    validated.byteSize(), validated.sha256Checksum(),
                    extraction.pageCount(), "Initial import", true, now);
            repository.insertVersion(version);
            repository.replaceTagsForDocument(docId, tags, now);
            repository.upsertExtraction(extraction);
            repository.insertAudit(docId, "IMPORTED", "Imported v1 (" + validated.format().name() + ")", now);

            DocumentSummary summary = repository.findSummaryById(docId).orElseThrow();
            publishDocumentSearchUpsert(summary, extraction.extractedText());
            eventPublisher.publishEvent(new DomainEntityEvents.AutomationTriggerEvent(
                    "DOCUMENT_ADDED", "DOCUMENT", docId,
                    java.util.Map.of(
                            "title", summary.displayName(),
                            "DOCUMENT_CATEGORY", summary.categoryName() != null ? summary.categoryName() : ""),
                    "added"));

            log.info("Imported library document (id={}, format={}, sizeBytes={})",
                    docId, validated.format(), validated.byteSize());
            return new ImportDocumentOutcome(false, null, getDetails(docId, false));
        } catch (RuntimeException ex) {
            vaultAdapter.deleteQuietly(stored.storageRef());
            throw ex;
        }
    }

    @Transactional
    public DocumentDetails importFromInboxItem(String inboxItemId, String folderId, String categoryId) {
        InboxItem item = inboxService.getItem(inboxItemId);
        byte[] bytes;
        String filename;
        if (item.captureType() == CaptureType.TEXT) {
            String text = item.extractedText() != null ? item.extractedText() : "";
            bytes = text.getBytes(StandardCharsets.UTF_8);
            filename = sanitizeFilenameStem(item.title()) + ".txt";
        } else {
            InboxService.InboxContentPayload payload = inboxService.loadContent(inboxItemId);
            bytes = payload.bytes();
            filename = payload.originalFilename() != null ? payload.originalFilename() : item.title() + "." + item.captureType().extension();
        }

        ImportDocumentOutcome outcome = importDocument(
                filename, bytes, item.title(), "", folderId, categoryId, List.of(), true);
        String docId = outcome.createdDocument().summary().id();
        Instant now = clock.instant();
        // Record link back to Smart Inbox item without duplicating inbox content
        addReferenceInternal(docId, ReferenceTargetType.INBOX_ITEM, item.id(), item.title(), now);
        repository.insertAudit(docId, "PROMOTED_FROM_INBOX", "Imported from Smart Inbox item", now);
        return getDetails(docId, false);
    }

    // ==================== LIST, DETAILS & SEARCH ====================

    @Transactional(readOnly = true)
    public Pagination.PageResponse<DocumentSummary> listDocuments(
            String view,
            String folderId,
            String categoryId,
            String tag,
            String fileExtension,
            String query,
            Pagination.PageRequest pageRequest) {
        return repository.listDocuments(view, folderId, categoryId, tag, fileExtension, query, pageRequest);
    }

    @Transactional(readOnly = true)
    public Pagination.PageResponse<DocumentSummary> searchDocuments(
            String query,
            String categoryId,
            String folderId,
            String fileExtension,
            Pagination.PageRequest pageRequest) {
        return repository.searchFts(query, categoryId, folderId, fileExtension, pageRequest);
    }

    @Transactional
    public DocumentDetails getDetails(String id, boolean recordAccess) {
        TimeAndIdConfiguration.requireValidId(id, "id");
        DocumentSummary summary = repository.findSummaryById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Document", id));
        if (recordAccess && summary.archivedAt() == null) {
            Instant now = clock.instant();
            repository.updateLastAccessed(id, now);
            summary = repository.findSummaryById(id).orElse(summary);
        }
        DocumentExtractionInfo extraction = repository.findExtractionByDocumentId(id)
                .orElse(new DocumentExtractionInfo(
                        id, summary.currentVersionId(), ExtractionStatus.NOT_APPLICABLE,
                        ExtractionMethod.NONE, "", 0, summary.pageCount(), null, null, null, summary.updatedAt()));
        List<DocumentVersion> versions = repository.listVersions(id, summary.currentVersionId());
        List<DocumentReference> refs = repository.listReferences(id);
        List<DocumentAuditEntry> audit = repository.listAuditLog(id);
        return new DocumentDetails(summary, extraction, versions, refs, audit);
    }

    // ==================== METADATA, STAR, ARCHIVE & DELETE ====================

    @Transactional
    public DocumentDetails updateMetadata(String id, UpdateMetadataCommand cmd) {
        DocumentSummary cur = requireDocument(id);
        String nextName = cmd.displayName() != null
                ? DocumentModels.validateDisplayName(cmd.displayName())
                : cur.displayName();
        String nextDesc = cmd.description() != null
                ? DocumentModels.normalizeDescription(cmd.description())
                : cur.description();
        String nextFolder = cmd.folderIdProvided()
                ? (cmd.folderId() != null && !cmd.folderId().isBlank() ? requireActiveFolder(cmd.folderId().trim()).id() : null)
                : cur.folderId();
        String nextCategory = cmd.categoryIdProvided()
                ? (cmd.categoryId() != null && !cmd.categoryId().isBlank() ? requireCategory(cmd.categoryId().trim()).id() : null)
                : cur.categoryId();

        Instant now = clock.instant();
        repository.updateDocumentMetadata(id, nextName, nextDesc, nextFolder, nextCategory, now);
        if (cmd.tags() != null) {
            repository.replaceTagsForDocument(id, DocumentModels.normalizeTags(cmd.tags()), now);
        }
        repository.insertAudit(id, "METADATA_UPDATED", "Updated document metadata", now);

        DocumentSummary updated = repository.findSummaryById(id).orElseThrow();
        String extractedText = repository.findExtractionByDocumentId(id)
                .map(DocumentExtractionInfo::extractedText)
                .orElse("");
        publishDocumentSearchUpsert(updated, extractedText);
        return getDetails(id, false);
    }

    @Transactional
    public DocumentDetails setStarred(String id, boolean starred) {
        requireDocument(id);
        Instant now = clock.instant();
        repository.updateStarred(id, starred, now);
        repository.insertAudit(id, starred ? "STARRED" : "UNSTARRED",
                starred ? "Marked as starred" : "Removed star", now);
        return getDetails(id, false);
    }

    @Transactional
    public DocumentDetails archive(String id) {
        requireDocument(id);
        Instant now = clock.instant();
        repository.updateArchived(id, now, now);
        DocumentSummary archived = repository.findSummaryById(id).orElseThrow();
        String extractedText = repository.findExtractionByDocumentId(id)
                .map(DocumentExtractionInfo::extractedText)
                .orElse("");
        publishDocumentSearchUpsert(archived, extractedText);
        repository.insertAudit(id, "ARCHIVED", "Archived document", now);
        return getDetails(id, false);
    }

    @Transactional
    public DocumentDetails restore(String id) {
        requireDocument(id);
        Instant now = clock.instant();
        repository.updateArchived(id, null, now);
        DocumentSummary restored = repository.findSummaryById(id).orElseThrow();
        String extractedText = repository.findExtractionByDocumentId(id)
                .map(DocumentExtractionInfo::extractedText)
                .orElse("");
        publishDocumentSearchUpsert(restored, extractedText);
        repository.insertAudit(id, "RESTORED", "Restored document from archive", now);
        return getDetails(id, false);
    }

    @Transactional
    public void deleteDocument(String id) {
        DocumentSummary cur = requireDocument(id);
        List<DocumentVersion> versions = repository.listVersions(id, cur.currentVersionId());
        eventPublisher.publishEvent(new DomainEntityEvents.SearchIndexRemoveEvent("DOCUMENT", id));
        repository.deleteDocumentById(id);
        for (DocumentVersion v : versions) {
            if (repository.countReferencesToStorageRef(v.storageRef()) == 0) {
                vaultAdapter.deleteQuietly(v.storageRef());
            }
        }
        log.info("Deleted library document (id={}, versionsRemoved={})", id, versions.size());
    }

    // ==================== CONTENT & PREVIEW ====================

    @Transactional
    public DocumentContentPayload getContent(String id, String versionId) {
        DocumentSummary doc = requireDocument(id);
        String targetVersionId = (versionId != null && !versionId.isBlank()) ? versionId : doc.currentVersionId();
        DocumentVersion version = repository.findVersionById(id, targetVersionId, doc.currentVersionId())
                .orElseThrow(() -> new ResourceNotFoundException("DocumentVersion", targetVersionId));
        if (doc.archivedAt() == null) {
            repository.updateLastAccessed(id, clock.instant());
        }
        byte[] bytes = vaultAdapter.readBytes(version.storageRef());
        return new DocumentContentPayload(bytes, version.mimeType(), version.originalFilename());
    }

    @Transactional(readOnly = true)
    public DocumentPreviewMetadata getPreviewMetadata(String id) {
        DocumentSummary doc = requireDocument(id);
        String ext = doc.fileExtension() != null ? doc.fileExtension().toLowerCase() : "";
        String kind = switch (ext) {
            case "pdf" -> "PDF";
            case "png", "jpg", "jpeg", "webp" -> "IMAGE";
            case "txt" -> "TEXT";
            default -> "UNSUPPORTED";
        };
        String textContent = null;
        if ("TEXT".equals(kind)) {
            DocumentVersion v = repository.findVersionById(id, doc.currentVersionId(), doc.currentVersionId())
                    .orElseThrow(() -> new ResourceNotFoundException("DocumentVersion", doc.currentVersionId()));
            byte[] bytes = vaultAdapter.readBytes(v.storageRef());
            textContent = new String(bytes, StandardCharsets.UTF_8);
        }
        String extracted = repository.findExtractionByDocumentId(id)
                .map(DocumentExtractionInfo::extractedText)
                .orElse("");
        return new DocumentPreviewMetadata(
                id, doc.displayName(), doc.mimeType(), doc.fileExtension(),
                doc.fileSizeBytes(), doc.pageCount(), doc.previewable(), kind,
                textContent, extracted, doc.createdAt());
    }

    // ==================== VERSIONS ====================

    @Transactional(readOnly = true)
    public List<DocumentVersion> listVersions(String documentId) {
        DocumentSummary doc = requireDocument(documentId);
        return repository.listVersions(documentId, doc.currentVersionId());
    }

    @Transactional
    public DocumentDetails uploadNewVersion(String documentId, String rawFilename, byte[] bytes, String changeNote) {
        DocumentSummary doc = requireDocument(documentId);
        DocumentVaultAdapter.ValidatedDocumentFile validated = vaultAdapter.validate(rawFilename, bytes);
        DocumentVaultAdapter.StoredDocumentBlob stored = vaultAdapter.storeAtomically(
                validated.format(), validated.sha256Checksum(), bytes);
        try {
            Instant now = clock.instant();
            int nextNum = repository.nextVersionNumber(documentId);
            String versionId = TimeAndIdConfiguration.newEntityId();
            DocumentExtractionInfo extraction = runLocalExtraction(
                    documentId, versionId, validated.format(), stored.absolutePath(), bytes, now);

            DocumentVersion version = new DocumentVersion(
                    versionId, documentId, nextNum, validated.sanitizedFilename(), stored.storageRef(),
                    validated.format().mimeType(), validated.format().extension(),
                    validated.byteSize(), validated.sha256Checksum(),
                    extraction.pageCount(),
                    DocumentModels.normalizeDescription(changeNote),
                    true, now);
            repository.insertVersion(version);
            repository.updateCurrentVersion(documentId, versionId, now);
            repository.upsertExtraction(extraction);
            repository.insertAudit(documentId, "VERSION_ADDED", "Uploaded version v" + nextNum, now);

            DocumentSummary updated = repository.findSummaryById(documentId).orElseThrow();
            publishDocumentSearchUpsert(updated, extraction.extractedText());
            return getDetails(documentId, false);
        } catch (RuntimeException ex) {
            vaultAdapter.deleteQuietly(stored.storageRef());
            throw ex;
        }
    }

    @Transactional
    public DocumentDetails restoreVersion(String documentId, String versionId) {
        DocumentSummary doc = requireDocument(documentId);
        DocumentVersion target = repository.findVersionById(documentId, versionId, doc.currentVersionId())
                .orElseThrow(() -> new ResourceNotFoundException("DocumentVersion", versionId));
        Instant now = clock.instant();
        repository.updateCurrentVersion(documentId, target.id(), now);

        SupportedFileFormat fmt = SupportedFileFormat.fromMimeOrExtension(target.mimeType(), target.originalFilename());
        if (fmt != null) {
            Path path = vaultAdapter.resolveForReading(target.storageRef());
            byte[] bytes = vaultAdapter.readBytes(target.storageRef());
            DocumentExtractionInfo extraction = runLocalExtraction(documentId, target.id(), fmt, path, bytes, now);
            repository.upsertExtraction(extraction);
            DocumentSummary updated = repository.findSummaryById(documentId).orElseThrow();
            publishDocumentSearchUpsert(updated, extraction.extractedText());
        }
        repository.insertAudit(documentId, "VERSION_RESTORED", "Restored version v" + target.versionNumber(), now);
        return getDetails(documentId, false);
    }

    // ==================== EXTRACTION ====================

    @Transactional
    public DocumentDetails reprocessExtraction(String documentId) {
        DocumentSummary doc = requireDocument(documentId);
        DocumentVersion cur = repository.findVersionById(documentId, doc.currentVersionId(), doc.currentVersionId())
                .orElseThrow(() -> new ResourceNotFoundException("DocumentVersion", doc.currentVersionId()));
        SupportedFileFormat fmt = SupportedFileFormat.fromMimeOrExtension(cur.mimeType(), cur.originalFilename());
        if (fmt == null) {
            throw new DomainValidationException("Extraction unsupported", "This file format does not support local extraction.");
        }
        Instant now = clock.instant();
        Path path = vaultAdapter.resolveForReading(cur.storageRef());
        byte[] bytes = vaultAdapter.readBytes(cur.storageRef());
        DocumentExtractionInfo info = runLocalExtraction(documentId, cur.id(), fmt, path, bytes, now);
        repository.upsertExtraction(info);
        repository.insertAudit(documentId, "EXTRACTION_REPROCESSED", "Status: " + info.status(), now);
        publishDocumentSearchUpsert(doc, info.extractedText());
        return getDetails(documentId, false);
    }

    private void publishDocumentSearchUpsert(DocumentSummary doc, String extractedText) {
        String body = (doc.description() + "\n" + (extractedText != null ? extractedText : "")).trim();
        String tagsText = String.join(" ",
                doc.categoryName() != null ? doc.categoryName() : "",
                doc.folderName() != null ? doc.folderName() : "",
                String.join(" ", doc.tags())).trim();
        eventPublisher.publishEvent(new DomainEntityEvents.SearchIndexUpsertEvent(
                "DOCUMENT", doc.id(), doc.displayName(), body, tagsText,
                doc.categoryName() != null ? doc.categoryName() : "",
                doc.fileExtension() != null ? doc.fileExtension().toUpperCase() : "",
                doc.createdAt().toString().substring(0, 10),
                doc.archivedAt() != null, "documents"));
    }

    // ==================== FOLDERS ====================

    @Transactional(readOnly = true)
    public List<DocumentFolder> listFolders(boolean includeArchived) {
        return repository.listFolders(includeArchived);
    }

    @Transactional
    public DocumentFolder createFolder(String rawName, String parentFolderId) {
        String name = DocumentModels.validateFolderName(rawName);
        String parent = null;
        if (parentFolderId != null && !parentFolderId.isBlank()) {
            parent = requireActiveFolder(parentFolderId.trim()).id();
        }
        Instant now = clock.instant();
        String id = TimeAndIdConfiguration.newEntityId();
        repository.insertFolder(id, name, parent, now);
        return repository.findFolderById(id).orElseThrow();
    }

    @Transactional
    public DocumentFolder updateFolder(String id, String rawName, Boolean archived) {
        DocumentFolder cur = requireFolder(id);
        String name = rawName != null ? DocumentModels.validateFolderName(rawName) : cur.name();
        Instant now = clock.instant();
        Instant nextArchived = archived != null ? (archived ? now : null) : cur.archivedAt();
        repository.updateFolder(id, name, cur.parentFolderId(), nextArchived, now);
        return repository.findFolderById(id).orElseThrow();
    }

    @Transactional
    public DocumentFolder moveFolder(String id, String newParentFolderId) {
        DocumentFolder cur = requireFolder(id);
        String nextParent = (newParentFolderId != null && !newParentFolderId.isBlank())
                ? requireActiveFolder(newParentFolderId.trim()).id()
                : null;
        if (nextParent != null) {
            if (nextParent.equals(id)) {
                throw new DomainValidationException("Invalid folder move", "A folder cannot be moved into itself.");
            }
            if (isDescendant(id, nextParent)) {
                throw new DomainValidationException(
                        "Circular folder hierarchy",
                        "A folder cannot be moved into one of its own subfolders.");
            }
        }
        repository.updateFolder(id, cur.name(), nextParent, cur.archivedAt(), clock.instant());
        return repository.findFolderById(id).orElseThrow();
    }

    @Transactional
    public void deleteFolder(String id) {
        requireFolder(id);
        if (repository.countDocumentsInFolder(id) > 0) {
            throw new DomainConflictException(
                    "Folder is not empty",
                    "Move or archive all documents in this folder before deleting it.");
        }
        if (repository.countChildFolders(id) > 0) {
            throw new DomainConflictException(
                    "Folder has subfolders",
                    "Delete or move all subfolders before deleting this folder.");
        }
        repository.deleteFolderById(id);
    }

    private boolean isDescendant(String ancestorId, String candidateId) {
        String cursor = candidateId;
        Set<String> visited = new HashSet<>();
        while (cursor != null && visited.add(cursor)) {
            Optional<DocumentFolder> f = repository.findFolderById(cursor);
            if (f.isEmpty()) break;
            String parent = f.get().parentFolderId();
            if (ancestorId.equals(parent)) return true;
            cursor = parent;
        }
        return false;
    }

    // ==================== CATEGORIES ====================

    @Transactional(readOnly = true)
    public List<DocumentCategory> listCategories() {
        return repository.listCategories();
    }

    @Transactional
    public DocumentCategory createCategory(String rawName) {
        String name = DocumentModels.validateCategoryName(rawName);
        if (repository.findCategoryByName(name).isPresent()) {
            throw new DomainConflictException("Category already exists", "A category named '" + name + "' already exists.");
        }
        Instant now = clock.instant();
        String id = TimeAndIdConfiguration.newEntityId();
        repository.insertCategory(id, name, now);
        return repository.findCategoryById(id).orElseThrow();
    }

    @Transactional
    public DocumentCategory updateCategory(String id, String rawName) {
        DocumentCategory cur = requireCategory(id);
        if (cur.system()) {
            throw new DomainConflictException("System category", "Built-in system categories cannot be renamed.");
        }
        String name = DocumentModels.validateCategoryName(rawName);
        Optional<DocumentCategory> dup = repository.findCategoryByName(name);
        if (dup.isPresent() && !dup.get().id().equals(id)) {
            throw new DomainConflictException("Category already exists", "A category named '" + name + "' already exists.");
        }
        repository.updateCategoryName(id, name, clock.instant());
        return repository.findCategoryById(id).orElseThrow();
    }

    // ==================== RELATIONSHIPS ====================

    @Transactional(readOnly = true)
    public List<DocumentReference> listReferences(String documentId) {
        requireDocument(documentId);
        return repository.listReferences(documentId);
    }

    @Transactional
    public DocumentReference addReference(String documentId, String rawTargetType, String targetId) {
        requireDocument(documentId);
        ReferenceTargetType targetType = ReferenceTargetType.parse(rawTargetType);
        TimeAndIdConfiguration.requireValidId(targetId, "targetId");
        String label = resolveTargetLabel(targetType, targetId);
        return addReferenceInternal(documentId, targetType, targetId, label, clock.instant());
    }

    @Transactional
    public void deleteReference(String documentId, String referenceId) {
        requireDocument(documentId);
        TimeAndIdConfiguration.requireValidId(referenceId, "referenceId");
        int removed = repository.deleteReference(documentId, referenceId);
        if (removed == 0) {
            throw new ResourceNotFoundException("DocumentReference", referenceId);
        }
        repository.insertAudit(documentId, "REFERENCE_REMOVED", "Removed linked record", clock.instant());
    }

    private DocumentReference addReferenceInternal(
            String documentId,
            ReferenceTargetType targetType,
            String targetId,
            String label,
            Instant now) {
        if (repository.referenceExists(documentId, targetType, targetId)) {
            throw new DomainConflictException("Reference already exists", "This record is already linked to the document.");
        }
        DocumentReference ref = new DocumentReference(
                TimeAndIdConfiguration.newEntityId(), documentId, targetType, targetId, label, now);
        repository.insertReference(ref);
        repository.insertAudit(documentId, "REFERENCE_ADDED", "Linked " + targetType + ": " + label, now);
        return ref;
    }

    private String resolveTargetLabel(ReferenceTargetType type, String targetId) {
        return switch (type) {
            case TASK -> taskService.getTaskDetails(targetId).task().title();
            case COMMITMENT -> commitmentService.getById(targetId).title();
            case BILL -> personalAdminService.getBill(targetId).title();
            case SUBSCRIPTION -> personalAdminService.getSubscription(targetId).name();
            case INSURANCE -> personalAdminService.getInsurance(targetId).policyName();
            case WARRANTY -> personalAdminService.getWarranty(targetId).productName();
            case EXPIRING_DOCUMENT -> personalAdminService.getExpiringDocument(targetId).documentName();
            case INBOX_ITEM -> inboxService.getItem(targetId).title();
        };
    }

    // ==================== STORAGE OVERVIEW ====================

    @Transactional(readOnly = true)
    public StorageOverview getStorageOverview() {
        return repository.getStorageOverview();
    }

    // ==================== EXTRACTION & HELPERS ====================

    private DocumentExtractionInfo runLocalExtraction(
            String documentId,
            String versionId,
            SupportedFileFormat format,
            Path absolutePath,
            byte[] bytes,
            Instant now) {
        if (format == SupportedFileFormat.TXT) {
            String text = new String(bytes, StandardCharsets.UTF_8);
            if (text.length() > DocumentModels.MAX_EXTRACTED_TEXT_LENGTH) {
                text = text.substring(0, DocumentModels.MAX_EXTRACTED_TEXT_LENGTH);
            }
            return new DocumentExtractionInfo(
                    documentId, versionId, ExtractionStatus.COMPLETED, ExtractionMethod.DIRECT_TEXT,
                    text, text.length(), null, null, null, now, now);
        }
        if (format == SupportedFileFormat.WEBP) {
            return new DocumentExtractionInfo(
                    documentId, versionId, ExtractionStatus.NOT_APPLICABLE, ExtractionMethod.NONE,
                    "", 0, null, null, null, null, now);
        }

        CaptureType captureType = switch (format) {
            case PDF -> CaptureType.PDF;
            case PNG -> CaptureType.PNG;
            case JPEG -> CaptureType.JPEG;
            default -> CaptureType.TEXT;
        };
        try {
            ExtractionResult res = inboxService.extractFile(captureType, absolutePath);
            ExtractionStatus status = switch (res.status()) {
                case READY_FOR_REVIEW -> ExtractionStatus.COMPLETED;
                case NEEDS_OCR -> ExtractionStatus.NEEDS_OCR;
                default -> ExtractionStatus.FAILED;
            };
            ExtractionMethod method = switch (res.method()) {
                case PDFBOX_TEXT -> ExtractionMethod.PDFBOX_TEXT;
                case TESSERACT_OCR -> ExtractionMethod.TESSERACT_OCR;
                case DIRECT_TEXT -> ExtractionMethod.DIRECT_TEXT;
                case NONE -> ExtractionMethod.NONE;
            };
            String safeText = res.extractedText() != null ? res.extractedText() : "";
            if (safeText.length() > DocumentModels.MAX_EXTRACTED_TEXT_LENGTH) {
                safeText = safeText.substring(0, DocumentModels.MAX_EXTRACTED_TEXT_LENGTH);
            }
            return new DocumentExtractionInfo(
                    documentId, versionId, status, method, safeText, safeText.length(),
                    res.pageCount(), res.errorCode(), res.errorMessage(), now, now);
        } catch (Exception ex) {
            log.warn("Local extraction failed safely for document {} ({}): {}",
                    documentId, format, ex.getMessage());
            return new DocumentExtractionInfo(
                    documentId, versionId, ExtractionStatus.FAILED, ExtractionMethod.NONE,
                    "", 0, null, "EXTRACTION_ERROR", "Local extraction could not process this file.", null, now);
        }
    }

    private DocumentSummary requireDocument(String id) {
        TimeAndIdConfiguration.requireValidId(id, "id");
        return repository.findSummaryById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Document", id));
    }

    private DocumentFolder requireFolder(String id) {
        TimeAndIdConfiguration.requireValidId(id, "id");
        return repository.findFolderById(id)
                .orElseThrow(() -> new ResourceNotFoundException("DocumentFolder", id));
    }

    private DocumentFolder requireActiveFolder(String id) {
        DocumentFolder f = requireFolder(id);
        if (f.archivedAt() != null) {
            throw new DomainConflictException("Folder archived", "Cannot assign documents to an archived folder.");
        }
        return f;
    }

    private DocumentCategory requireCategory(String id) {
        TimeAndIdConfiguration.requireValidId(id, "id");
        return repository.findCategoryById(id)
                .orElseThrow(() -> new ResourceNotFoundException("DocumentCategory", id));
    }

    private static String stripExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot > 0 ? filename.substring(0, dot) : filename;
    }

    private static String sanitizeFilenameStem(String raw) {
        if (raw == null || raw.isBlank()) return "document";
        return raw.trim().replaceAll("[^a-zA-Z0-9._-]+", "_");
    }
}
