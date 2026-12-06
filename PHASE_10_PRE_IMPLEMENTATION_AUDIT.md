# DayFlow Zero — Phase 10 Pre-Implementation Audit

**Date:** 2026-12-06  
**Repository:** `/Users/kunjmaheshwari/Desktop/DataFlow`  
**Phase:** Phase 10 — Documents & Personal Knowledge Management  
**Prerequisite Verification:** Phases 0–9 are complete, tested, and verified (`PHASE_9_IMPLEMENTATION_REPORT.md`), with Flyway currently at `v6`.

---

## 1. Existing Document-Related Functionality & Distinction

| Component | Current State | Role |
| :--- | :--- | :--- |
| `com.dayflow.zero.inbox` (Phase 5) | Complete (`InboxItem`, `InboxFileStorageAdapter`, `CompositeDocumentExtractionEngine`, `PdfBoxExtractionAdapter`, `TesseractOcrAdapter`) | **Incoming capture & triage** (temporary capture queue, OCR/text extraction, review/archive). |
| `com.dayflow.zero.documents` (Phase 0 stub) | `package-info.java` only | **Target module for Phase 10**: organized, persistent local document library. |
| `V1__init_schema.sql` | `attachments`, `document_extractions`, `search_index` (FTS5) | `search_index` provides FTS5 (`unicode61 remove_diacritics 2`) reusable for `entity_type = 'DOCUMENT'`. |
| `apps/desktop/src/features/navigation/navConfig.ts` | `"documents"` route placeholder (`Library` group) | Reused directly for `DocumentsView`; no duplicate navigation entries needed. |
| `personaladmin` / `tasks` / `commitments` | Support `attachment_id` / `source_inbox_item_id` | Extended via application-layer `document_references` without modifying existing tables. |

**Architectural Boundary Preserved:** Smart Inbox remains the incoming capture/processing queue, while Documents is the persistent, structured personal library.

---

## 2. Existing File Storage, Extraction, and Security Controls

- **Vault Root:** `DAYFLOW_DATA_DIR/vault/` (established by `InboxFileStorageAdapter` under `vault/inbox/originals/`).
  - Phase 10 stores immutable document version blobs under `DAYFLOW_DATA_DIR/vault/documents/<2-char-sha-prefix>/<uuid>.<ext>` with `0700`/`0600` POSIX permissions, atomic `.tmp` + `ATOMIC_MOVE` writes, and canonical path-traversal guards.
- **Extraction Reuse:** `CompositeDocumentExtractionEngine` (`PdfBoxExtractionAdapter` + optional `TesseractOcrAdapter`) lives in `inbox.infrastructure`. To respect `ModuleBoundaryArchTest` (`inboxInfrastructureMustNotBeAccessedAcrossModules`), `InboxService` will expose `extractFile(CaptureType, Path)` at the application layer so `DocumentService` reuses PDFBox + Tesseract without duplicating extraction code.
- **Security Controls:**
  - Magic-byte file-signature verification (`PDF`, `PNG`, `JPEG`, `WEBP`, and UTF-8 `TXT` rejecting null bytes/executables/scripts).
  - 20 MB per-file upload limit, SHA-256 checksum deduplication, sanitized display filenames, `X-Content-Type-Options: nosniff` on content/preview endpoints, and zero exposure of internal filesystem paths to the frontend.

---

## 3. Required Extensions & Migration Strategy (`V7__documents_knowledge.sql`)

Without modifying `V1`–`V6`, add `V7__documents_knowledge.sql`:
- `document_folders` (self-referencing hierarchy with `ON DELETE RESTRICT` + cycle prevention in `DocumentService`)
- `document_categories` (11 seeded standard categories + user-editable custom categories)
- `documents` (user-editable metadata, `current_version_id`, `source_type`, `source_inbox_item_id`, `is_starred`, `last_accessed_at`, `archived_at`)
- `document_versions` (immutable version history with `sha256_checksum`, `storage_ref`, `file_size_bytes`, `page_count`, `change_note`)
- `document_tags` & `document_tag_assignments` (normalized tags, many-to-many)
- `document_extraction_metadata` (reused extraction text, status, method, error tracking)
- `document_references` (cross-module links to `TASK`, `COMMITMENT`, `BILL`, `SUBSCRIPTION`, `INSURANCE`, `WARRANTY`, `EXPIRING_DOCUMENT`, `INBOX_ITEM`)
- `document_audit_log` (lightweight metadata/version/lifecycle audit trail)

---

## 4. Architectural Risks & Mitigations

| Risk | Mitigation |
| :--- | :--- |
| Cross-module `infrastructure` coupling | Expose `InboxService.extractFile(...)` and validate cross-module references via `TaskService`, `CommitmentService`, `PersonalAdminService`, `InboxService`. Enforced by `ModuleBoundaryArchTest`. |
| Folder cycles or silent data loss on delete | Reject self/descendant moves (`HTTP 400`/`409`) and reject deleting non-empty folders (`HTTP 409`). |
| Overwriting historical versions | Every upload writes a new UUID filename in `vault/documents/`; restoring an older version updates `current_version_id` without mutating or deleting historical blobs. |
| Large file memory spikes in preview | Stream bytes from backend with `Resource` / bounded read and revoke frontend `URL.createObjectURL` blobs on unmount/switch. |
