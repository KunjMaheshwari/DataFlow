package com.dayflow.zero.inbox.domain;

public record ExtractionResult(
        ProcessingStatus status,
        String extractedText,
        Integer pageCount,
        ExtractionMethod method,
        String errorCode,
        String errorMessage
) {
    public static ExtractionResult ready(String text, Integer pageCount, ExtractionMethod method) {
        String safe = text == null ? "" : text;
        return new ExtractionResult(ProcessingStatus.READY_FOR_REVIEW, safe, pageCount, method, null, null);
    }

    public static ExtractionResult needsOcr(Integer pageCount, String reason) {
        return new ExtractionResult(
                ProcessingStatus.NEEDS_OCR, "", pageCount, ExtractionMethod.NONE, "OCR_UNAVAILABLE", reason);
    }

    public static ExtractionResult failed(Integer pageCount, String code, String message) {
        return new ExtractionResult(
                ProcessingStatus.FAILED, "", pageCount, ExtractionMethod.NONE, code, message);
    }
}
