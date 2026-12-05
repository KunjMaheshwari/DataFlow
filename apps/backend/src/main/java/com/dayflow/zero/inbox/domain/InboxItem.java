package com.dayflow.zero.inbox.domain;

import com.dayflow.zero.common.ApiError;
import com.dayflow.zero.common.DomainValidationException;
import java.time.Instant;
import java.util.List;

public record InboxItem(
        String id,
        String title,
        CaptureType captureType,
        String originalFilename,
        String storageReference,
        String mimeType,
        long fileSizeBytes,
        String sha256Checksum,
        ProcessingStatus processingStatus,
        String extractedText,
        int extractedTextLength,
        Integer pageCount,
        ExtractionMethod extractionMethod,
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
    public static final int MAX_TITLE_LENGTH = 200;
    public static final int MAX_TEXT_LENGTH = 100_000;
    public static final long MAX_UPLOAD_BYTES = 20L * 1024 * 1024;
    public static final int MAX_PDF_PAGES = 100;

    public static String validateTitle(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            throw new DomainValidationException(
                    "Invalid inbox title",
                    "Title must not be blank.",
                    List.of(new ApiError.FieldErrorDetail("title", "Title must not be blank.")));
        }
        String trimmed = raw.trim();
        if (trimmed.length() > MAX_TITLE_LENGTH) {
            throw new DomainValidationException(
                    "Title too long",
                    "Title must be at most " + MAX_TITLE_LENGTH + " characters.",
                    List.of(new ApiError.FieldErrorDetail("title", "Maximum length is " + MAX_TITLE_LENGTH)));
        }
        return trimmed;
    }

    public static String validateTextContent(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            throw new DomainValidationException(
                    "Empty text content",
                    "Captured text must not be blank.",
                    List.of(new ApiError.FieldErrorDetail("content", "Text content must not be blank.")));
        }
        if (raw.length() > MAX_TEXT_LENGTH) {
            throw new DomainValidationException(
                    "Text content too long",
                    "Captured text must be at most " + MAX_TEXT_LENGTH + " characters.",
                    List.of(new ApiError.FieldErrorDetail("content", "Maximum length is " + MAX_TEXT_LENGTH)));
        }
        return raw;
    }

    public static String validateEditableExtractedText(String raw) {
        if (raw == null) {
            return "";
        }
        if (raw.length() > MAX_TEXT_LENGTH) {
            throw new DomainValidationException(
                    "Extracted text too long",
                    "Extracted text must be at most " + MAX_TEXT_LENGTH + " characters.");
        }
        return raw;
    }
}
