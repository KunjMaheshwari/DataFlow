-- DayFlow Zero Schema Migration V3: Smart Inbox & Universal Capture (Phase 5)
-- Replaces the empty Phase 0 inbox_items stub with the full persistent capture & extraction lifecycle.

DROP TABLE IF EXISTS inbox_items;

CREATE TABLE inbox_items (
    id                       TEXT PRIMARY KEY,
    title                    TEXT NOT NULL CHECK (length(trim(title)) > 0),
    capture_type             TEXT NOT NULL CHECK (capture_type IN ('TEXT', 'PDF', 'PNG', 'JPEG')),
    original_filename        TEXT,
    storage_reference        TEXT,
    mime_type                TEXT NOT NULL,
    file_size_bytes          INTEGER NOT NULL DEFAULT 0 CHECK (file_size_bytes >= 0),
    sha256_checksum          TEXT,
    processing_status        TEXT NOT NULL CHECK (processing_status IN (
                                 'RECEIVED', 'QUEUED', 'PROCESSING',
                                 'READY_FOR_REVIEW', 'NEEDS_OCR', 'FAILED', 'ARCHIVED'
                             )),
    extracted_text           TEXT NOT NULL DEFAULT '',
    extracted_text_length    INTEGER NOT NULL DEFAULT 0 CHECK (extracted_text_length >= 0),
    page_count               INTEGER CHECK (page_count IS NULL OR page_count >= 0),
    extraction_method        TEXT CHECK (extraction_method IN ('DIRECT_TEXT', 'PDFBOX_TEXT', 'TESSERACT_OCR', 'NONE')),
    extraction_error_code    TEXT,
    extraction_error_message TEXT,
    captured_at              TEXT NOT NULL,
    processing_started_at    TEXT,
    processing_completed_at  TEXT,
    reviewed_at              TEXT,
    archived_at              TEXT,
    created_at               TEXT NOT NULL,
    updated_at               TEXT NOT NULL
);

CREATE INDEX idx_inbox_status_captured ON inbox_items(processing_status, captured_at DESC);
CREATE INDEX idx_inbox_type_captured   ON inbox_items(capture_type, captured_at DESC);
CREATE INDEX idx_inbox_sha256          ON inbox_items(sha256_checksum) WHERE sha256_checksum IS NOT NULL;
