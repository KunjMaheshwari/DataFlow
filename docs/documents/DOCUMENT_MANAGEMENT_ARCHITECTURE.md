# Document Management & Personal Knowledge Architecture (Phase 10)

**Module:** `com.dayflow.zero.documents`  
**Migration:** `V7__documents_knowledge.sql`  
**OpenAPI Base:** `/api/v1/documents/*`

---

## 1. Document Lifecycle & Distinction from Smart Inbox

- **Smart Inbox (`inbox`):** Incoming capture queue for rapid triage and extraction.
- **Documents (`documents`):** Persistent, organized personal library supporting folders, categories, normalized tags, immutable version history, cross-module links, and FTS5 search.
- Smart Inbox items can be promoted into the Documents library via `POST /api/v1/documents/import-from-inbox/{inboxItemId}`, creating a library entry linked back to the source Inbox item.

---

## 2. Storage Architecture & Import Validation

`DocumentVaultAdapter` manages local storage under `DAYFLOW_DATA_DIR/vault/documents/<2-char-sha-prefix>/<uuid>.<ext>`:
- **Atomic Writes:** Writes to a hidden `.tmp` file with `0600` POSIX permissions inside `0700` directories, then atomically moves into place (`ATOMIC_MOVE`).
- **Signature & Format Validation:** Verifies actual magic bytes for `PDF` (`%PDF-`), `PNG`, `JPEG`, `WEBP` (`RIFF....WEBP`), and valid UTF-8 `TXT` (rejecting MZ/PE, ELF, null bytes, and executables). Enforces a 20 MB limit.
- **Path Traversal Protection:** Rejects `..`, leading `/`, `\`, and non-`documents/` references; verifies canonical path containment under `vault/documents`.
- **SHA-256 Duplicate Detection:** Computes SHA-256 on import. If an active document shares the checksum and `allowDuplicate=false`, returns `duplicateDetected=true` with the existing document summary without writing a duplicate file.

---

## 3. Folders, Categories & Tags

- **Folders (`document_folders`):** Hierarchical folders with cycle/self/descendant move prevention (`moveFolder`) and safe deletion (returns `409 Conflict` if the folder contains documents or subfolders; never silently deletes documents).
- **Categories (`document_categories`):** Seeds 11 standard categories (`Personal`, `Financial`, `Insurance`, `Employment`, `Education`, `Medical`, `Property`, `Vehicle`, `Travel`, `Legal`, `Other`) and supports creating/renaming custom categories.
- **Tags (`document_tags`, `document_tag_assignments`):** Normalizes tags (trimmed, single-spaced, lowercased, deduplicated) and indexes them into FTS5.

---

## 4. Immutable Version Management

- Every version is stored under its own UUID blob in `vault/documents/` and recorded in `document_versions` (`UNIQUE(document_id, version_number)`).
- Uploading a new version preserves all historical blobs and increments `version_number`.
- Restoring an earlier version updates `documents.current_version_id`, re-runs local extraction for the restored version, and refreshes FTS5 without overwriting or deleting newer blobs.

---

## 5. Extraction, FTS5 Search & Cross-Module Relationships

- **Extraction Reuse:** `DocumentService` calls `InboxService.extractFile(...)` (application-layer boundary) to reuse Phase 5's PDFBox + optional Tesseract OCR pipeline. Failures never corrupt stored files.
- **FTS5 Search:** Active documents are indexed in `search_index` (`entity_type = 'DOCUMENT'`) across `title`, `body` (description + extracted text), and `tags_text` (category + folder + tags). Archived documents are removed from `search_index` and re-indexed upon restore.
- **Relationships (`document_references`):** Links a single library document to `TASK`, `COMMITMENT`, `BILL`, `SUBSCRIPTION`, `INSURANCE`, `WARRANTY`, `EXPIRING_DOCUMENT`, or `INBOX_ITEM` via application-layer validation without copying files.

---

## 6. Security & Storage Calculations

- Content streaming sets `Content-Type`, `Content-Disposition: inline`, and `X-Content-Type-Options: nosniff`, and requires `X-DayFlow-Token`.
- Internal vault paths are never exposed to the frontend.
- `StorageOverview` aggregates persisted `documents` and `document_versions` rows by file type, category, active/archived/starred counts, and duplicate checksum groups without claiming full OS disk telemetry.
