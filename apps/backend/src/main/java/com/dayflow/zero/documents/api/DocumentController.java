package com.dayflow.zero.documents.api;

import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.common.pagination.Pagination;
import com.dayflow.zero.documents.application.DocumentService;
import com.dayflow.zero.documents.application.DocumentService.DocumentContentPayload;
import com.dayflow.zero.documents.application.DocumentService.UpdateMetadataCommand;
import com.dayflow.zero.documents.domain.DocumentModels.DocumentCategory;
import com.dayflow.zero.documents.domain.DocumentModels.DocumentDetails;
import com.dayflow.zero.documents.domain.DocumentModels.DocumentFolder;
import com.dayflow.zero.documents.domain.DocumentModels.DocumentPreviewMetadata;
import com.dayflow.zero.documents.domain.DocumentModels.DocumentReference;
import com.dayflow.zero.documents.domain.DocumentModels.DocumentSummary;
import com.dayflow.zero.documents.domain.DocumentModels.DocumentVersion;
import com.dayflow.zero.documents.domain.DocumentModels.ImportDocumentOutcome;
import com.dayflow.zero.documents.domain.DocumentModels.StorageOverview;
import java.io.IOException;
import java.util.List;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/documents")
public class DocumentController {

    private final DocumentService service;

    public DocumentController(DocumentService service) {
        this.service = service;
    }

    public record UpdateDocumentRequest(
            String displayName,
            String description,
            String folderId,
            Boolean clearFolder,
            String categoryId,
            Boolean clearCategory,
            List<String> tags
    ) {}

    public record ImportFromInboxRequest(
            String folderId,
            String categoryId
    ) {}

    public record FolderCreateRequest(
            String name,
            String parentFolderId
    ) {}

    public record FolderUpdateRequest(
            String name,
            Boolean archived
    ) {}

    public record FolderMoveRequest(
            String parentFolderId
    ) {}

    public record CategoryRequest(
            String name
    ) {}

    public record AddReferenceRequest(
            String targetType,
            String targetId
    ) {}

    // ==================== LIST, IMPORT & SEARCH ====================

    @GetMapping
    public Pagination.PageResponse<DocumentSummary> listDocuments(
            @RequestParam(defaultValue = "all") String view,
            @RequestParam(required = false) String folderId,
            @RequestParam(required = false) String categoryId,
            @RequestParam(required = false) String tag,
            @RequestParam(required = false) String fileExtension,
            @RequestParam(required = false) String query,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "30") int size,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "desc") String dir) {
        return service.listDocuments(
                view, folderId, categoryId, tag, fileExtension, query,
                Pagination.PageRequest.of(page, size, sort, dir));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ImportDocumentOutcome> importDocument(
            @RequestPart("file") MultipartFile file,
            @RequestParam(required = false) String displayName,
            @RequestParam(required = false) String description,
            @RequestParam(required = false) String folderId,
            @RequestParam(required = false) String categoryId,
            @RequestParam(required = false) List<String> tags,
            @RequestParam(defaultValue = "false") boolean allowDuplicate) {
        byte[] bytes = readMultipartBytes(file);
        ImportDocumentOutcome outcome = service.importDocument(
                file.getOriginalFilename(), bytes, displayName, description,
                folderId, categoryId, tags, allowDuplicate);
        HttpStatus status = outcome.duplicateDetected() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status).body(outcome);
    }

    @PostMapping("/import-from-inbox/{inboxItemId}")
    public ResponseEntity<DocumentDetails> importFromInbox(
            @PathVariable String inboxItemId,
            @RequestBody(required = false) ImportFromInboxRequest req) {
        DocumentDetails created = service.importFromInboxItem(
                inboxItemId,
                req != null ? req.folderId() : null,
                req != null ? req.categoryId() : null);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/search")
    public Pagination.PageResponse<DocumentSummary> searchDocuments(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String categoryId,
            @RequestParam(required = false) String folderId,
            @RequestParam(required = false) String fileExtension,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "30") int size) {
        return service.searchDocuments(q, categoryId, folderId, fileExtension,
                Pagination.PageRequest.of(page, size, null, "desc"));
    }

    @GetMapping("/storage")
    public StorageOverview getStorageOverview() {
        return service.getStorageOverview();
    }

    // ==================== FOLDERS ====================

    @GetMapping("/folders")
    public List<DocumentFolder> listFolders(
            @RequestParam(defaultValue = "false") boolean includeArchived) {
        return service.listFolders(includeArchived);
    }

    @PostMapping("/folders")
    public ResponseEntity<DocumentFolder> createFolder(@RequestBody FolderCreateRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.createFolder(req.name(), req.parentFolderId()));
    }

    @PatchMapping("/folders/{id}")
    public DocumentFolder updateFolder(@PathVariable String id, @RequestBody FolderUpdateRequest req) {
        return service.updateFolder(id, req.name(), req.archived());
    }

    @PostMapping("/folders/{id}/move")
    public DocumentFolder moveFolder(@PathVariable String id, @RequestBody FolderMoveRequest req) {
        return service.moveFolder(id, req.parentFolderId());
    }

    @DeleteMapping("/folders/{id}")
    public ResponseEntity<Void> deleteFolder(@PathVariable String id) {
        service.deleteFolder(id);
        return ResponseEntity.noContent().build();
    }

    // ==================== CATEGORIES ====================

    @GetMapping("/categories")
    public List<DocumentCategory> listCategories() {
        return service.listCategories();
    }

    @PostMapping("/categories")
    public ResponseEntity<DocumentCategory> createCategory(@RequestBody CategoryRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.createCategory(req.name()));
    }

    @PatchMapping("/categories/{id}")
    public DocumentCategory updateCategory(@PathVariable String id, @RequestBody CategoryRequest req) {
        return service.updateCategory(id, req.name());
    }

    // ==================== SINGLE DOCUMENT LIFECYCLE ====================

    @GetMapping("/{id}")
    public DocumentDetails getDocumentDetails(
            @PathVariable String id,
            @RequestParam(defaultValue = "false") boolean recordAccess) {
        return service.getDetails(id, recordAccess);
    }

    @PatchMapping("/{id}")
    public DocumentDetails updateDocumentMetadata(
            @PathVariable String id,
            @RequestBody UpdateDocumentRequest req) {
        return service.updateMetadata(id, new UpdateMetadataCommand(
                req.displayName(),
                req.description(),
                req.folderId() != null || Boolean.TRUE.equals(req.clearFolder()),
                Boolean.TRUE.equals(req.clearFolder()) ? null : req.folderId(),
                req.categoryId() != null || Boolean.TRUE.equals(req.clearCategory()),
                Boolean.TRUE.equals(req.clearCategory()) ? null : req.categoryId(),
                req.tags()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteDocument(@PathVariable String id) {
        service.deleteDocument(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/archive")
    public DocumentDetails archiveDocument(@PathVariable String id) {
        return service.archive(id);
    }

    @PostMapping("/{id}/restore")
    public DocumentDetails restoreDocument(@PathVariable String id) {
        return service.restore(id);
    }

    @PostMapping("/{id}/star")
    public DocumentDetails starDocument(@PathVariable String id) {
        return service.setStarred(id, true);
    }

    @DeleteMapping("/{id}/star")
    public DocumentDetails unstarDocument(@PathVariable String id) {
        return service.setStarred(id, false);
    }

    // ==================== CONTENT, PREVIEW & EXTRACTION ====================

    @GetMapping("/{id}/content")
    public ResponseEntity<byte[]> getDocumentContent(
            @PathVariable String id,
            @RequestParam(required = false) String versionId) {
        DocumentContentPayload payload = service.getContent(id, versionId);
        MediaType mediaType = MediaType.parseMediaType(payload.mimeType());
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(mediaType);
        headers.set("X-Content-Type-Options", "nosniff");
        headers.setContentDisposition(ContentDisposition.inline().filename(payload.originalFilename()).build());
        return new ResponseEntity<>(payload.bytes(), headers, HttpStatus.OK);
    }

    @GetMapping("/{id}/preview")
    public DocumentPreviewMetadata getDocumentPreview(@PathVariable String id) {
        return service.getPreviewMetadata(id);
    }

    @PostMapping("/{id}/extract")
    public DocumentDetails reprocessExtraction(@PathVariable String id) {
        return service.reprocessExtraction(id);
    }

    // ==================== VERSIONS ====================

    @GetMapping("/{id}/versions")
    public List<DocumentVersion> listVersions(@PathVariable String id) {
        return service.listVersions(id);
    }

    @PostMapping(path = "/{id}/versions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DocumentDetails> uploadVersion(
            @PathVariable String id,
            @RequestPart("file") MultipartFile file,
            @RequestParam(required = false) String changeNote) {
        byte[] bytes = readMultipartBytes(file);
        DocumentDetails updated = service.uploadNewVersion(id, file.getOriginalFilename(), bytes, changeNote);
        return ResponseEntity.status(HttpStatus.CREATED).body(updated);
    }

    @PostMapping("/{id}/versions/{versionId}/restore")
    public DocumentDetails restoreVersion(@PathVariable String id, @PathVariable String versionId) {
        return service.restoreVersion(id, versionId);
    }

    // ==================== RELATIONSHIPS ====================

    @GetMapping("/{id}/references")
    public List<DocumentReference> listReferences(@PathVariable String id) {
        return service.listReferences(id);
    }

    @PostMapping("/{id}/references")
    public ResponseEntity<DocumentReference> addReference(
            @PathVariable String id,
            @RequestBody AddReferenceRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.addReference(id, req.targetType(), req.targetId()));
    }

    @DeleteMapping("/{id}/references/{referenceId}")
    public ResponseEntity<Void> deleteReference(
            @PathVariable String id,
            @PathVariable String referenceId) {
        service.deleteReference(id, referenceId);
        return ResponseEntity.noContent().build();
    }

    private static byte[] readMultipartBytes(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new DomainValidationException("Empty upload", "An uploaded file is required.");
        }
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new DomainValidationException("Unreadable upload", "Could not read uploaded file bytes.");
        }
    }
}
