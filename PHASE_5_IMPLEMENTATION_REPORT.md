# Phase 5 Implementation Report — Smart Inbox & Universal Capture

- **Phase:** Phase 5 — Smart Inbox & Universal Capture
- **Status:** Complete & Verified (Awaiting Approval for Phase 6)
- **Date:** 2026-12-05

---

## 1. Architecture Implemented

Added a dedicated layered module `com.dayflow.zero.inbox` (`api / application / domain / infrastructure`) strictly enforcing modular monolith boundaries via ArchUnit (`ModuleBoundaryArchTest`):
- **Domain (`inbox/domain`):** `CaptureType` (`TEXT`, `PDF`, `PNG`, `JPEG`), `ProcessingStatus` (`RECEIVED`, `QUEUED`, `PROCESSING`, `READY_FOR_REVIEW`, `NEEDS_OCR`, `FAILED`, `ARCHIVED`), `ExtractionMethod` (`DIRECT_TEXT`, `PDFBOX_TEXT`, `TESSERACT_OCR`, `NONE`), `InboxItem`, `ExtractionResult`, `InboxOverview`.
- **Infrastructure (`inbox/infrastructure`):**
  - `InboxRepository` (parameterized Spring `JdbcClient`, `SortAllowlist`, bounded `Pagination`, real DB-backed `getOverview()`, and `recoverInterruptedItems()`).
  - `InboxFileStorageAdapter` (atomic writes, `0700`/`0600` permissions, magic-byte validation, SHA-256 hashing, filename sanitization, canonical path-traversal check, compensating cleanup).
  - `DocumentExtractionEngine` + `PdfBoxExtractionAdapter` + `TesseractOcrAdapter` + `CompositeDocumentExtractionEngine`.
  - `InboxProcessingExecutor` (bounded single-worker local `ThreadPoolExecutor`, per-item in-flight deduplication, `ApplicationReadyEvent` startup recovery, `@PreDestroy` graceful shutdown).
- **Application (`inbox/application`):** `InboxService` orchestrating text capture, file capture with SHA-256 duplicate detection, edits, retry, review, archive, delete, and diagnostics.
- **API (`inbox/api`):** `InboxController` exposing all `/api/v1/inbox/*` endpoints while omitting internal `storageReference` paths.

---

## 2. Database Migration (`V3__smart_inbox.sql`)

- Created `V3__smart_inbox.sql` replacing the empty Phase 0 `inbox_items` stub without modifying `V1` or `V2`.
- Stores all capture metadata, `sha256_checksum`, `processing_status`, `extracted_text`, `extracted_text_length`, `page_count`, `extraction_method`, error codes/messages, and lifecycle timestamps (`captured_at`, `processing_started_at`, `processing_completed_at`, `reviewed_at`, `archived_at`, `created_at`, `updated_at`).
- Indexes: `idx_inbox_status_captured`, `idx_inbox_type_captured`, and partial index `idx_inbox_sha256`.

---

## 3. File-Storage Design & Security Controls

- Originals stored strictly under `${DAYFLOW_DATA_DIR}/vault/inbox/originals/<uuid>.<ext>` using `.tmp` write + `ATOMIC_MOVE` + `0600` permissions.
- Magic-byte validation (`%PDF-`, PNG, JPEG), **20 MB** max file size, **100-page** PDF limit, **100,000-character** text limit, and `spring.servlet.multipart.max-file-size: 21MB`.
- Zero external network calls, zero execution of imported files, zero logging of extracted text, and authenticated content streaming (`GET /api/v1/inbox/{id}/content`, `Cache-Control: no-store`, `X-Content-Type-Options: nosniff`).

---

## 4. Extraction Engine & OCR Status (Honest Distinction)

- **Text Captures (`TEXT`):** Immediately `READY_FOR_REVIEW` (`DIRECT_TEXT`). **Empirically tested.**
- **Text-Based PDFs (`PDF`):** Extracted locally via **Apache PDFBox 3.0.4** (`PDFBOX_TEXT`), preserving `--- Page N ---` boundaries. **Empirically tested** in unit, API integration, and live macOS E2E suites.
- **Corrupted PDFs & >100-Page PDFs:** Classified as `FAILED` (`PDF_CORRUPTED`, `PAGE_LIMIT_EXCEEDED`). **Empirically tested.**
- **Scanned PDFs & PNG/JPEG Local OCR (`TesseractOcrAdapter`):**
  - **Implemented:** `ProcessBuilder`-based local `tesseract` CLI invocation (explicit arg array, validated language code, 30s per-page timeout, 10 MB output cap, single-page-at-a-time PDFBox rendering at 150 DPI with immediate temp PNG cleanup).
  - **Tested on This Host:** Because `tesseract` is **not installed** on this macOS host, **graceful degradation (`NEEDS_OCR` + `OCR_UNAVAILABLE` + Retry flow)** was empirically tested for scanned PDFs, PNGs, and JPEGs. Live Tesseract OCR text recognition itself was **implemented but not executed** on this host until `brew install tesseract` is installed.

---

## 5. Processing Lifecycle, Recovery & Duplicate Detection

- **Lifecycle:** `RECEIVED` → `QUEUED` → `PROCESSING` → `READY_FOR_REVIEW` | `NEEDS_OCR` | `FAILED` → `ARCHIVED`.
- **Restart Recovery:** `InboxProcessingExecutor.recoverOnStartup()` resets interrupted `RECEIVED`/`PROCESSING` items to `QUEUED` and re-enqueues them. Verified in `InboxApiIntegrationTest`.
- **SHA-256 Duplicate Detection:** Matches active (`archived_at IS NULL`) file items and returns `200 OK` with `{ duplicate: true, item }` without storing a second copy; UI offers **Open Existing**. Archived items do not block re-import; text captures are never deduplicated.

---

## 6. Frontend Components & Product Boundary

- Created `InboxView.tsx`, `InboxDetailPanel.tsx`, `DocumentImportDialog.tsx`, and `ProcessingStatusBadge.tsx`.
- Connected global `QuickCaptureDialog.tsx` directly to `POST /api/v1/inbox/text`.
- Removed hardcoded `"3"` mock badge from sidebar `Inbox` nav item.
- All destructive actions (`Archive`, `Delete`) use explicit `ConfirmDialog` confirmations.
- **Strict Review Boundary Preserved:** Zero automatic creation of tasks, commitments, reminders, or calendar events.

---

## 7. Dependencies & Licenses

- **Added:** **None (0 new backend, frontend, or Rust dependencies).** Reused Apache PDFBox 3.0.4 (Apache-2.0) and Spring Boot / React / Tauri stack.

---

## 8. Files Created & Modified

- **Created:**
  - `apps/backend/src/main/resources/db/migration/V3__smart_inbox.sql`
  - `apps/backend/src/main/java/com/dayflow/zero/inbox/{package-info,domain/CaptureType,domain/ProcessingStatus,domain/ExtractionMethod,domain/InboxItem,domain/ExtractionResult,domain/InboxOverview}.java`
  - `apps/backend/src/main/java/com/dayflow/zero/inbox/infrastructure/{InboxFileStorageAdapter,DocumentExtractionEngine,TesseractOcrAdapter,PdfBoxExtractionAdapter,CompositeDocumentExtractionEngine,InboxRepository,InboxProcessingExecutor}.java`
  - `apps/backend/src/main/java/com/dayflow/zero/inbox/{application/InboxService,api/InboxController}.java`
  - `apps/backend/src/test/java/com/dayflow/zero/inbox/{InboxExtractionUnitTest,InboxApiIntegrationTest}.java`
  - `apps/desktop/src/features/inbox/{ProcessingStatusBadge,DocumentImportDialog,InboxDetailPanel,InboxView}.tsx`
  - `apps/desktop/src/features/inbox/SmartInbox.test.tsx`
  - `docs/inbox/SMART_INBOX_ARCHITECTURE.md`
- **Modified:**
  - `apps/backend/src/main/resources/application.yml`
  - `apps/backend/src/test/java/com/dayflow/zero/{ModuleBoundaryArchTest,system/SystemEndpointsIntegrationTest}.java`
  - `apps/desktop/src/{App.tsx,lib/api/client.ts,features/quick-capture/QuickCaptureDialog.tsx,features/navigation/navConfig.ts,features/dashboard/DesignSystemShell.test.tsx}`
  - `packages/contracts/openapi.yaml`, `DATABASE_SCHEMA.md`, `SECURITY.md`

---

## 9. Executed Test, Build & Live Desktop E2E Results (OpenJDK `21.0.10`)

| Command / Verification | Result | Actual Counts & Details |
| :--- | :--- | :--- |
| `JAVA_HOME=... mvn clean package` (`apps/backend`) | **PASS** | **36/36 tests passed** (`InboxExtractionUnitTest` 4, `InboxApiIntegrationTest` 2, `ProfileIntegrationTest` 2, `SettingsApiIntegrationTest` 1, `SystemEndpointsIntegrationTest` 4, `SecurityFilterIntegrationTest` 7, `FoundationVerificationTest` 5, `BackendFoundationUnitTest` 3, `ModuleBoundaryArchTest` 8 ArchUnit rules). Fat JAR built (`8.264s`). |
| `pnpm test && pnpm typecheck && pnpm build` (`apps/desktop`) | **PASS** | **14/14 tests passed** (`SmartInbox` 1, `SettingsAndProfile` 3, `DesignSystemShell` 6, `BackendProvider` 4), 0 TS errors, Vite build (`654ms`). |
| `JAVA_HOME=... RUSTUP_TOOLCHAIN=1.98.0-aarch64-apple-darwin cargo test` | **PASS** | **5/5 tests passed**. |
| **Live macOS Tauri Launch + 2-Session Smart Inbox E2E** | **PASS** | Launched `dayflow-zero-desktop` → Flyway applied V1 + V2 + V3 (`0.002s`, schema `v3`) → booted in `1.129s` → verified text capture, real PDFBox PDF extraction (`Electricity Bill 2026`), SHA-256 duplicate detection (`200 duplicate=true`), scanned PDF/PNG/JPEG graceful `NEEDS_OCR`, title & extracted text editing, mark reviewed, archive, delete, full restart persistence (`total=4`, `archived=1`), `PRAGMA integrity_check = ok`, and **0 orphan backend processes**. |

---

## 10. Known Limitations & Technical Debt

1. **Live Tesseract OCR Execution Untested on Host:** Tesseract CLI is not installed on this machine; install via `brew install tesseract` to exercise live OCR on scanned PDFs and PNG/JPEG images.
2. **Interactive Click-Through Screenshots:** As documented in Phase 4, headless macOS Accessibility UI scripting is not granted to this shell; launch locally via `pnpm tauri dev` to interactively inspect all Smart Inbox dialogs and PDF/image previews in Light and Dark themes.
3. **PDF Preview Fallback:** Inline PDF preview uses an authenticated Blob URL inside an `<iframe>` (supported by macOS WKWebView); future phases may add a dedicated PDF page-thumbnail renderer if needed on Linux WebKitGTK.
