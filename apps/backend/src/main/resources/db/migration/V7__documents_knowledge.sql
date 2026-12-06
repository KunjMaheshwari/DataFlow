-- DayFlow Zero Schema Migration V7: Documents & Personal Knowledge Management (Phase 10)
-- Never modify previously applied migrations (V1-V6).

-- 1. Hierarchical Document Folders
CREATE TABLE document_folders (
    id                TEXT PRIMARY KEY,
    name              TEXT NOT NULL CHECK (length(trim(name)) > 0),
    parent_folder_id  TEXT REFERENCES document_folders(id) ON DELETE RESTRICT,
    archived_at       TEXT,
    created_at        TEXT NOT NULL,
    updated_at        TEXT NOT NULL
);

CREATE INDEX idx_document_folders_parent ON document_folders(parent_folder_id) WHERE archived_at IS NULL;

-- 2. Configurable Document Categories (11 standard categories seeded)
CREATE TABLE document_categories (
    id          TEXT PRIMARY KEY,
    name        TEXT NOT NULL UNIQUE COLLATE NOCASE CHECK (length(trim(name)) > 0),
    is_system   INTEGER NOT NULL DEFAULT 0 CHECK (is_system IN (0, 1)),
    created_at  TEXT NOT NULL,
    updated_at  TEXT NOT NULL
);

INSERT INTO document_categories (id, name, is_system, created_at, updated_at) VALUES
    ('cat-personal',   'Personal',   1, '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z'),
    ('cat-financial',  'Financial',  1, '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z'),
    ('cat-insurance',  'Insurance',  1, '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z'),
    ('cat-employment', 'Employment', 1, '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z'),
    ('cat-education',  'Education',  1, '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z'),
    ('cat-medical',    'Medical',    1, '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z'),
    ('cat-property',   'Property',   1, '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z'),
    ('cat-vehicle',    'Vehicle',    1, '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z'),
    ('cat-travel',     'Travel',     1, '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z'),
    ('cat-legal',      'Legal',      1, '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z'),
    ('cat-other',      'Other',      1, '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z');

-- 3. Persistent Library Documents (User-editable metadata separated from immutable version blobs)
CREATE TABLE documents (
    id                    TEXT PRIMARY KEY,
    display_name          TEXT NOT NULL CHECK (length(trim(display_name)) > 0),
    description           TEXT NOT NULL DEFAULT '',
    folder_id             TEXT REFERENCES document_folders(id) ON DELETE RESTRICT,
    category_id           TEXT REFERENCES document_categories(id) ON DELETE SET NULL,
    current_version_id    TEXT,
    source_type           TEXT NOT NULL DEFAULT 'IMPORT'
                          CHECK (source_type IN ('IMPORT', 'INBOX', 'MANUAL')),
    source_inbox_item_id  TEXT REFERENCES inbox_items(id) ON DELETE SET NULL,
    is_starred            INTEGER NOT NULL DEFAULT 0 CHECK (is_starred IN (0, 1)),
    last_accessed_at      TEXT,
    archived_at           TEXT,
    created_at            TEXT NOT NULL,
    updated_at            TEXT NOT NULL
);

CREATE INDEX idx_documents_folder      ON documents(folder_id) WHERE archived_at IS NULL;
CREATE INDEX idx_documents_category    ON documents(category_id) WHERE archived_at IS NULL;
CREATE INDEX idx_documents_starred     ON documents(is_starred, updated_at DESC) WHERE archived_at IS NULL;
CREATE INDEX idx_documents_recent      ON documents(last_accessed_at DESC, updated_at DESC) WHERE archived_at IS NULL;
CREATE INDEX idx_documents_archived    ON documents(archived_at DESC) WHERE archived_at IS NOT NULL;
CREATE INDEX idx_documents_inbox_src   ON documents(source_inbox_item_id) WHERE source_inbox_item_id IS NOT NULL;

-- 4. Immutable Document Versions
CREATE TABLE document_versions (
    id               TEXT PRIMARY KEY,
    document_id      TEXT NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    version_number   INTEGER NOT NULL CHECK (version_number >= 1),
    original_filename TEXT NOT NULL,
    storage_ref      TEXT NOT NULL,
    mime_type        TEXT NOT NULL,
    file_extension   TEXT NOT NULL,
    file_size_bytes  INTEGER NOT NULL CHECK (file_size_bytes >= 0),
    sha256_checksum  TEXT NOT NULL,
    page_count       INTEGER CHECK (page_count IS NULL OR page_count >= 0),
    change_note      TEXT NOT NULL DEFAULT '',
    created_at       TEXT NOT NULL,
    UNIQUE(document_id, version_number)
);

CREATE INDEX idx_doc_versions_doc    ON document_versions(document_id, version_number DESC);
CREATE INDEX idx_doc_versions_sha256 ON document_versions(sha256_checksum);
CREATE INDEX idx_doc_versions_ref    ON document_versions(storage_ref);

-- 5. Normalized Document Tags
CREATE TABLE document_tags (
    id          TEXT PRIMARY KEY,
    name        TEXT NOT NULL UNIQUE COLLATE NOCASE CHECK (length(trim(name)) > 0),
    created_at  TEXT NOT NULL
);

CREATE TABLE document_tag_assignments (
    document_id  TEXT NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    tag_id       TEXT NOT NULL REFERENCES document_tags(id) ON DELETE CASCADE,
    PRIMARY KEY (document_id, tag_id)
);

CREATE INDEX idx_doc_tag_assignments_tag ON document_tag_assignments(tag_id);

-- 6. Extraction Metadata (reuses Smart Inbox PDFBox / Tesseract OCR output)
CREATE TABLE document_extraction_metadata (
    document_id            TEXT PRIMARY KEY REFERENCES documents(id) ON DELETE CASCADE,
    version_id             TEXT REFERENCES document_versions(id) ON DELETE SET NULL,
    status                 TEXT NOT NULL DEFAULT 'NOT_APPLICABLE'
                           CHECK (status IN ('NOT_APPLICABLE', 'COMPLETED', 'NEEDS_OCR', 'FAILED')),
    method                 TEXT NOT NULL DEFAULT 'NONE'
                           CHECK (method IN ('DIRECT_TEXT', 'PDFBOX_TEXT', 'TESSERACT_OCR', 'NONE')),
    extracted_text         TEXT NOT NULL DEFAULT '',
    extracted_text_length  INTEGER NOT NULL DEFAULT 0 CHECK (extracted_text_length >= 0),
    page_count             INTEGER CHECK (page_count IS NULL OR page_count >= 0),
    error_code             TEXT,
    error_message          TEXT,
    extracted_at           TEXT,
    updated_at             TEXT NOT NULL
);

-- 7. Cross-Module Document Relationships (no duplicate file copies)
CREATE TABLE document_references (
    id            TEXT PRIMARY KEY,
    document_id   TEXT NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    target_type   TEXT NOT NULL CHECK (target_type IN (
                      'TASK', 'COMMITMENT', 'BILL', 'SUBSCRIPTION',
                      'INSURANCE', 'WARRANTY', 'EXPIRING_DOCUMENT', 'INBOX_ITEM'
                  )),
    target_id     TEXT NOT NULL,
    target_label  TEXT NOT NULL DEFAULT '',
    created_at    TEXT NOT NULL,
    UNIQUE(document_id, target_type, target_id)
);

CREATE INDEX idx_doc_refs_target ON document_references(target_type, target_id);
CREATE INDEX idx_doc_refs_doc    ON document_references(document_id);

-- 8. Lightweight Metadata & Lifecycle Audit Trail
CREATE TABLE document_audit_log (
    id           TEXT PRIMARY KEY,
    document_id  TEXT NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    action       TEXT NOT NULL,
    summary      TEXT NOT NULL DEFAULT '',
    created_at   TEXT NOT NULL
);

CREATE INDEX idx_doc_audit_doc ON document_audit_log(document_id, created_at DESC);
