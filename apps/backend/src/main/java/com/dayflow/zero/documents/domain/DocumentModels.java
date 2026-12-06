package com.dayflow.zero.documents.domain;

import com.dayflow.zero.common.DomainValidationException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Pure, framework-independent domain models and validation rules for the Documents library.
 */
public final class DocumentModels {

    public static final int MAX_UPLOAD_BYTES = 20 * 1024 * 1024;
    public static final int MAX_EXTRACTED_TEXT_LENGTH = 500_000;

    private DocumentModels() {}

    public enum SupportedFileFormat {
        PDF("pdf", "application/pdf", true),
        PNG("png", "image/png", true),
        JPEG("jpg", "image/jpeg", true),
        WEBP("webp", "image/webp", true),
        TXT("txt", "text/plain; charset=utf-8", true);

        private final String extension;
        private final String mimeType;
        private final boolean previewable;

        SupportedFileFormat(String extension, String mimeType, boolean previewable) {
            this.extension = extension;
            this.mimeType = mimeType;
            this.previewable = previewable;
        }

        public String extension() {
            return extension;
        }

        public String mimeType() {
            return mimeType;
        }

        public boolean previewable() {
            return previewable;
        }

        public static SupportedFileFormat fromMimeOrExtension(String mimeType, String filename) {
            String ext = "";
            if (filename != null) {
                int dot = filename.lastIndexOf('.');
                if (dot >= 0 && dot < filename.length() - 1) {
                    ext = filename.substring(dot + 1).trim().toLowerCase(Locale.ROOT);
                }
            }
            if ("pdf".equals(ext) || "application/pdf".equalsIgnoreCase(mimeType)) return PDF;
            if ("png".equals(ext) || "image/png".equalsIgnoreCase(mimeType)) return PNG;
            if ("jpg".equals(ext) || "jpeg".equals(ext) || "image/jpeg".equalsIgnoreCase(mimeType)) return JPEG;
            if ("webp".equals(ext) || "image/webp".equalsIgnoreCase(mimeType)) return WEBP;
            if ("txt".equals(ext) || (mimeType != null && mimeType.toLowerCase(Locale.ROOT).startsWith("text/plain"))) return TXT;
            return null;
        }
    }

    public enum DocumentSourceType {
        IMPORT,
        INBOX,
        MANUAL;

        public static DocumentSourceType parse(String raw) {
            if (raw == null || raw.isBlank()) return IMPORT;
            try {
                return DocumentSourceType.valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new DomainValidationException("Invalid source type", "Unsupported document source type.");
            }
        }
    }

    public enum ExtractionStatus {
        NOT_APPLICABLE,
        COMPLETED,
        NEEDS_OCR,
        FAILED
    }

    public enum ExtractionMethod {
        DIRECT_TEXT,
        PDFBOX_TEXT,
        TESSERACT_OCR,
        NONE
    }

    public enum ReferenceTargetType {
        TASK,
        COMMITMENT,
        BILL,
        SUBSCRIPTION,
        INSURANCE,
        WARRANTY,
        EXPIRING_DOCUMENT,
        INBOX_ITEM;

        public static ReferenceTargetType parse(String raw) {
            if (raw == null || raw.isBlank()) {
                throw new DomainValidationException("Missing target type", "Field 'targetType' is required.");
            }
            try {
                return ReferenceTargetType.valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new DomainValidationException(
                        "Invalid reference target type",
                        "Target type '" + raw + "' is not supported.");
            }
        }
    }

    public static String validateDisplayName(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainValidationException("Missing document name", "Display name cannot be blank.");
        }
        String trimmed = raw.trim();
        if (trimmed.length() > 200) {
            throw new DomainValidationException("Document name too long", "Display name cannot exceed 200 characters.");
        }
        return trimmed;
    }

    public static String validateFolderName(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainValidationException("Missing folder name", "Folder name cannot be blank.");
        }
        String trimmed = raw.trim();
        if (trimmed.length() > 120) {
            throw new DomainValidationException("Folder name too long", "Folder name cannot exceed 120 characters.");
        }
        return trimmed;
    }

    public static String validateCategoryName(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainValidationException("Missing category name", "Category name cannot be blank.");
        }
        String trimmed = raw.trim();
        if (trimmed.length() > 80) {
            throw new DomainValidationException("Category name too long", "Category name cannot exceed 80 characters.");
        }
        return trimmed;
    }

    public static String normalizeDescription(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        if (trimmed.length() > 4000) {
            throw new DomainValidationException("Description too long", "Description cannot exceed 4000 characters.");
        }
        return trimmed;
    }

    /**
     * Normalizes tag names: trims whitespace, collapses internal spaces, lowercases,
     * deduplicates case-insensitively, and enforces bounded count/length.
     */
    public static List<String> normalizeTags(List<String> rawTags) {
        if (rawTags == null || rawTags.isEmpty()) {
            return List.of();
        }
        Set<String> seen = new LinkedHashSet<>();
        for (String tag : rawTags) {
            if (tag == null) continue;
            String normalized = tag.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
            if (normalized.isEmpty()) continue;
            if (normalized.length() > 50) {
                throw new DomainValidationException("Tag too long", "Tag '" + normalized + "' exceeds 50 characters.");
            }
            seen.add(normalized);
            if (seen.size() > 30) {
                throw new DomainValidationException("Too many tags", "A document cannot have more than 30 tags.");
            }
        }
        return new ArrayList<>(seen);
    }

    public record DocumentFolder(
            String id,
            String name,
            String parentFolderId,
            long documentCount,
            Instant archivedAt,
            Instant createdAt,
            Instant updatedAt
    ) {}

    public record DocumentCategory(
            String id,
            String name,
            boolean system,
            long documentCount,
            Instant createdAt,
            Instant updatedAt
    ) {}

    public record DocumentVersion(
            String id,
            String documentId,
            int versionNumber,
            String originalFilename,
            String storageRef,
            String mimeType,
            String fileExtension,
            long fileSizeBytes,
            String sha256Checksum,
            Integer pageCount,
            String changeNote,
            boolean current,
            Instant createdAt
    ) {}

    public record DocumentExtractionInfo(
            String documentId,
            String versionId,
            ExtractionStatus status,
            ExtractionMethod method,
            String extractedText,
            int extractedTextLength,
            Integer pageCount,
            String errorCode,
            String errorMessage,
            Instant extractedAt,
            Instant updatedAt
    ) {}

    public record DocumentReference(
            String id,
            String documentId,
            ReferenceTargetType targetType,
            String targetId,
            String targetLabel,
            Instant createdAt
    ) {}

    public record DocumentAuditEntry(
            String id,
            String documentId,
            String action,
            String summary,
            Instant createdAt
    ) {}

    public record DocumentSummary(
            String id,
            String displayName,
            String description,
            String folderId,
            String folderName,
            String categoryId,
            String categoryName,
            String currentVersionId,
            int currentVersionNumber,
            String originalFilename,
            String mimeType,
            String fileExtension,
            long fileSizeBytes,
            String sha256Checksum,
            Integer pageCount,
            DocumentSourceType sourceType,
            String sourceInboxItemId,
            boolean starred,
            boolean previewable,
            ExtractionStatus extractionStatus,
            List<String> tags,
            long referenceCount,
            Instant lastAccessedAt,
            Instant archivedAt,
            Instant createdAt,
            Instant updatedAt
    ) {}

    public record DocumentDetails(
            DocumentSummary summary,
            DocumentExtractionInfo extraction,
            List<DocumentVersion> versions,
            List<DocumentReference> references,
            List<DocumentAuditEntry> auditLog
    ) {}

    public record ImportDocumentOutcome(
            boolean duplicateDetected,
            DocumentSummary existingDocument,
            DocumentDetails createdDocument
    ) {}

    public record DocumentPreviewMetadata(
            String documentId,
            String displayName,
            String mimeType,
            String fileExtension,
            long fileSizeBytes,
            Integer pageCount,
            boolean previewable,
            String previewKind,
            String textContent,
            String extractedText,
            Instant importedAt
    ) {}

    public record StorageTypeBreakdown(
            String fileExtension,
            String mimeType,
            long documentCount,
            long totalBytes
    ) {}

    public record StorageCategoryBreakdown(
            String categoryId,
            String categoryName,
            long documentCount,
            long totalBytes
    ) {}

    public record StorageOverview(
            long totalDocuments,
            long totalVersions,
            long totalStorageBytes,
            long activeDocuments,
            long archivedDocuments,
            long starredDocuments,
            long duplicateChecksumGroups,
            long duplicateExtraBytes,
            String logicalStorageLocation,
            String storageScopeNote,
            List<StorageTypeBreakdown> byFileType,
            List<StorageCategoryBreakdown> byCategory
    ) {}
}
