# Smart Inbox & Universal Capture Architecture — DayFlow Zero

- **Status:** Implemented (Phase 5)
- **Module:** `com.dayflow.zero.inbox` (`api / application / domain / infrastructure`)
- **Migration:** `V3__smart_inbox.sql`

---

## 1. Purpose & Product Boundary

Smart Inbox is the universal offline-first entry point for information entering DayFlow Zero (text notes, PDFs, PNGs, and JPEGs).

**Human-in-the-Loop Review Boundary:** Smart Inbox captures, stores, extracts, and presents information for user review. It **never** silently creates tasks, commitments, reminders, or calendar events without explicit user approval in later phases.

---

## 2. File Storage Architecture

Original imported files are stored outside SQLite under `${DAYFLOW_DATA_DIR}/vault/inbox/originals/`:
- **Filename generation:** UUID-based (`<uuid>.<ext>`), never trusting user-supplied paths. Original filenames are sanitized and stored strictly as SQLite metadata.
- **Atomic writes:** Written to `.tmp` with `0600` POSIX permissions inside `0700` directories, then atomically moved (`ATOMIC_MOVE`).
- **Compensating cleanup:** If SQLite metadata insertion fails after writing the file, the adapter deletes the orphaned file immediately.
- **Limits:**
  - Upload size: **20 MB** maximum (`InboxItem.MAX_UPLOAD_BYTES`)
  - PDF pages: **100 pages** maximum (`InboxItem.MAX_PDF_PAGES`)
  - Text capture: **100,000 characters** maximum (`InboxItem.MAX_TEXT_LENGTH`)
- **Security:** Magic-byte validation (`%PDF-`, PNG, JPEG), canonical path-traversal check, zero external network calls, zero execution of imported files, and `storageReference` is never exposed in REST responses.

---

## 3. Extraction Engine & Optional Local OCR

1. **Text Captures (`TEXT`):** Immediately `READY_FOR_REVIEW` (`DIRECT_TEXT`), no OCR required.
2. **Text-Based PDFs (`PDF`):** Extracted locally via **Apache PDFBox 3.0.4** (`PDFBOX_TEXT`), preserving `--- Page N ---` boundaries.
3. **Scanned PDFs & Images (`PDF` with < 20 embedded chars, `PNG`, `JPEG`):**
   - Rendered one page at a time (`150 DPI`, bounded memory) and passed to local **Tesseract OCR** via `ProcessBuilder` with explicit argument arrays, validated language codes (`^[a-zA-Z0-9_+]{2,24}$`), 30s per-page timeout, and 10 MB output cap.
   - **When Tesseract is absent or disabled:** Items transition cleanly to `NEEDS_OCR` with a clear explanation and a **Retry** button — never silently marked `READY_FOR_REVIEW` and never blocking app startup.

### Installing Optional Local OCR on macOS
```bash
brew install tesseract
# Verify installation
tesseract --version
```
Once installed, clicking **Retry** on any `NEEDS_OCR` item will extract its text locally.

---

## 4. Processing Lifecycle & Restart Recovery

States: `RECEIVED` → `QUEUED` → `PROCESSING` → `READY_FOR_REVIEW` | `NEEDS_OCR` | `FAILED` → `ARCHIVED`.
- Bounded single-worker `InboxProcessingExecutor` (queue cap 256) with per-item in-flight deduplication (`ConcurrentHashMap.newKeySet()`).
- **Startup Recovery:** On `ApplicationReadyEvent`, `InboxRepository.recoverInterruptedItems()` resets any `RECEIVED`/`PROCESSING` items left behind by an abrupt crash back to `QUEUED` and re-enqueues them automatically.

---

## 5. SHA-256 Duplicate Detection Policy

- Every uploaded file is hashed (`SHA-256`) before storage.
- If a **non-archived** (`archived_at IS NULL`) inbox item already has the same SHA-256 checksum, `POST /api/v1/inbox/files` returns `200 OK` with `{ duplicate: true, item: <existing> }` without storing a duplicate copy.
- **Archived items do not block re-import.**
- **Text captures are never deduplicated** by content.

---

## 6. REST Endpoints (`/api/v1/inbox`)

All endpoints require `X-DayFlow-Token` and loopback security enforcement:
- `POST /api/v1/inbox/text` — Capture a text note (`201 Created`).
- `POST /api/v1/inbox/files` — Upload PDF/PNG/JPEG (`201 Created` or `200 OK` if duplicate).
- `GET /api/v1/inbox` — Paginated list with `status`, `captureType`, `q`, `includeArchived`, `sortBy`, `direction`.
- `GET /api/v1/inbox/overview` — Real DB-backed counts (`total`, `awaitingReview`, `processing`, `processed`, `needsOcr`, `failed`, `archived`).
- `GET /api/v1/inbox/diagnostics` — Local OCR availability, installed languages, and upload limits.
- `GET /api/v1/inbox/{id}` — Retrieve single item.
- `GET /api/v1/inbox/{id}/content` — Stream original binary file (`Cache-Control: no-store`).
- `PATCH /api/v1/inbox/{id}` — Edit title and/or extracted text.
- `POST /api/v1/inbox/{id}/retry` — Re-queue file extraction.
- `POST /api/v1/inbox/{id}/review` — Record `reviewedAt` timestamp.
- `POST /api/v1/inbox/{id}/archive` — Archive item.
- `DELETE /api/v1/inbox/{id}` — Permanently delete item and its vault file.
