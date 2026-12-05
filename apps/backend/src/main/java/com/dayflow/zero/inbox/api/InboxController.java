package com.dayflow.zero.inbox.api;

import com.dayflow.zero.common.pagination.Pagination;
import com.dayflow.zero.inbox.application.InboxService;
import com.dayflow.zero.inbox.domain.CaptureType;
import com.dayflow.zero.inbox.domain.InboxItem;
import com.dayflow.zero.inbox.domain.InboxOverview;
import com.dayflow.zero.inbox.domain.ProcessingStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import org.springframework.http.CacheControl;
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
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/inbox")
public class InboxController {

    public record TextCaptureRequest(
            String title,
            @NotBlank(message = "Text content must not be blank") String content
    ) {}

    public record UpdateInboxItemRequest(
            String title,
            String extractedText
    ) {}

    /**
     * Public InboxItem DTO — deliberately omits internal storageReference paths.
     */
    public record InboxItemResponse(
            String id,
            String title,
            String captureType,
            String originalFilename,
            String mimeType,
            long fileSizeBytes,
            String sha256Checksum,
            String processingStatus,
            String extractedText,
            int extractedTextLength,
            Integer pageCount,
            String extractionMethod,
            String extractionErrorCode,
            String extractionErrorMessage,
            Instant capturedAt,
            Instant processingStartedAt,
            Instant processingCompletedAt,
            Instant reviewedAt,
            Instant archivedAt,
            Instant createdAt,
            Instant updatedAt
    ) {
        static InboxItemResponse from(InboxItem item) {
            return new InboxItemResponse(
                    item.id(),
                    item.title(),
                    item.captureType().name(),
                    item.originalFilename(),
                    item.mimeType(),
                    item.fileSizeBytes(),
                    item.sha256Checksum(),
                    item.processingStatus().name(),
                    item.extractedText(),
                    item.extractedTextLength(),
                    item.pageCount(),
                    item.extractionMethod() != null ? item.extractionMethod().name() : null,
                    item.extractionErrorCode(),
                    item.extractionErrorMessage(),
                    item.capturedAt(),
                    item.processingStartedAt(),
                    item.processingCompletedAt(),
                    item.reviewedAt(),
                    item.archivedAt(),
                    item.createdAt(),
                    item.updatedAt()
            );
        }
    }

    public record FileCaptureResponse(
            boolean duplicate,
            InboxItemResponse item
    ) {}

    private final InboxService inboxService;

    public InboxController(InboxService inboxService) {
        this.inboxService = inboxService;
    }

    @PostMapping("/text")
    public ResponseEntity<InboxItemResponse> captureText(@Valid @RequestBody TextCaptureRequest request) {
        InboxItem created = inboxService.captureText(request.title(), request.content());
        return ResponseEntity.status(HttpStatus.CREATED).body(InboxItemResponse.from(created));
    }

    @PostMapping(value = "/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<FileCaptureResponse> captureFile(@RequestParam("file") MultipartFile file)
            throws IOException {
        InboxService.FileCaptureOutcome outcome =
                inboxService.captureFile(file.getOriginalFilename(), file.getBytes());
        HttpStatus status = outcome.duplicate() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status)
                .body(new FileCaptureResponse(outcome.duplicate(), InboxItemResponse.from(outcome.item())));
    }

    @GetMapping
    public Pagination.PageResponse<InboxItemResponse> listInbox(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String captureType,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "false") boolean includeArchived,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(defaultValue = "capturedAt") String sortBy,
            @RequestParam(defaultValue = "desc") String direction) {

        ProcessingStatus statusFilter = (status != null && !status.isBlank())
                ? ProcessingStatus.parse(status)
                : null;
        CaptureType typeFilter = (captureType != null && !captureType.isBlank())
                ? CaptureType.parse(captureType)
                : null;
        Pagination.PageRequest pageReq = Pagination.PageRequest.of(page, size, sortBy, direction);

        Pagination.PageResponse<InboxItem> result =
                inboxService.listInbox(statusFilter, typeFilter, q, includeArchived, pageReq);
        List<InboxItemResponse> mapped = result.items().stream().map(InboxItemResponse::from).toList();
        return new Pagination.PageResponse<>(mapped, result.page());
    }

    @GetMapping("/overview")
    public InboxOverview getOverview() {
        return inboxService.getOverview();
    }

    @GetMapping("/diagnostics")
    public InboxService.InboxDiagnostics getDiagnostics() {
        return inboxService.getDiagnostics();
    }

    @GetMapping("/{id}")
    public InboxItemResponse getItem(@PathVariable String id) {
        return InboxItemResponse.from(inboxService.getItem(id));
    }

    @GetMapping("/{id}/content")
    public ResponseEntity<byte[]> getContent(@PathVariable String id) {
        InboxService.InboxContentPayload payload = inboxService.loadContent(id);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentDisposition(ContentDisposition.inline()
                .filename(payload.originalFilename() != null ? payload.originalFilename() : "document")
                .build());
        return ResponseEntity.ok()
                .headers(headers)
                .contentType(MediaType.parseMediaType(payload.mimeType()))
                .cacheControl(CacheControl.noStore())
                .body(payload.bytes());
    }

    @PatchMapping("/{id}")
    public InboxItemResponse updateItem(
            @PathVariable String id,
            @RequestBody UpdateInboxItemRequest request) {
        return InboxItemResponse.from(inboxService.updateItem(id, request.title(), request.extractedText()));
    }

    @PostMapping("/{id}/retry")
    public InboxItemResponse retry(@PathVariable String id) {
        return InboxItemResponse.from(inboxService.retryProcessing(id));
    }

    @PostMapping("/{id}/review")
    public InboxItemResponse review(@PathVariable String id) {
        return InboxItemResponse.from(inboxService.markReviewed(id));
    }

    @PostMapping("/{id}/archive")
    public InboxItemResponse archive(@PathVariable String id) {
        return InboxItemResponse.from(inboxService.archiveItem(id));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        inboxService.deleteItem(id);
        return ResponseEntity.noContent().build();
    }
}
