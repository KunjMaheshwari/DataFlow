# Delivery Roadmap — DayFlow Zero (18-Phase Development Plan)

This roadmap defines the complete **18-phase engineering plan (Phase 0 through Phase 17)** from architectural foundation through a production-ready v1.0 release. Each phase has explicit scope, deliverables, and exit criteria, keeping DayFlow Zero runnable and verifiable at every milestone.

---

## Foundation & Core Spine (Phases 0–2)

### Phase 0 — Product Foundation & Architecture Validation *(Verified)*
- **Scope:** Product vision, core principles, architecture, SQLite schema, API contracts, security model, dependency & license audit, ADRs (`0001`–`0007`), and clean monorepo initialization.
- **Exit Criteria:** Backend compiles and runs SQLite/Flyway migrations, frontend builds, Tauri Rust compiles, zero critical doc/architecture inconsistencies, zero mandatory paid dependencies (`PHASE_0_FINAL_AUDIT.md`).

### Phase 1 — Core Runtime, Security & Lifecycle Spine *(Next)*
- **Scope:** Tauri 2 Rust backend supervisor (single-instance lock, ephemeral port handshake, stdin 256-bit token injection, health watchdog, graceful shutdown, orphan-process protection), Spring Boot `LocalSecurityFilter` (`127.0.0.1` + `X-DayFlow-Token` + `Host`/`Origin`/CORS lockdown), `DAYFLOW_DATA_DIR` auto-bootstrap (`0700` permissions), SQLite `SQLExceptionTranslator`, `/api/v1/system/{health,diagnostics,settings,shutdown}`, and ArchUnit boundary enforcement.
- **Exit Criteria:** App boots end-to-end in < 3s, rejects unauthenticated/cross-origin/DNS-rebinding requests, auto-recovers from backend crash, and exits with zero orphan processes.

### Phase 2 — Desktop UI Shell, Design System & Typed IPC/API Client
- **Scope:** shadcn/ui base component library, Tailwind CSS theme system (Light/Dark/System), responsive application shell (sidebar navigation rail, status bar, connection banner), typed HTTP/SSE client (`src/lib/api/`), and typed Tauri IPC wrappers (`src/lib/tauri/`).
- **Exit Criteria:** Desktop shell connects live to the supervised backend, displays real health/diagnostics, and handles backend reconnect states cleanly.

---

## Core Productivity Loop (Phases 3–6)

### Phase 3 — Quick Capture & Inbox Triage (`capture` module)
- **Scope:** `inbox_items` CRUD, global OS quick-capture shortcut, clipboard/text intake, Inbox queue UI, and atomic conversion of inbox items into Tasks or Notes.
- **Exit Criteria:** User can capture from anywhere on the desktop in < 2 seconds and triage items offline.

### Phase 4 — Projects, Tasks & Checklists (`commitments` module — Part 1)
- **Scope:** `projects`, `tasks`, and `task_checklist_items` CRUD, drag-and-drop ordering, priority/status transitions, soft-delete/trash recovery, and core **Today**, **Upcoming**, **Projects**, and **Completed Logbook** views.
- **Exit Criteria:** Full task/project lifecycle verified offline with persistent SQLite state.

### Phase 5 — Recurrence Engine (`commitments` module — Part 2)
- **Scope:** RFC 5545 `RRULE` parser/expander, `recurrence_rules` persistence, timezone-aware next-occurrence calculation, and automatic next-instance generation on task completion.
- **Exit Criteria:** Daily, weekly, monthly, weekday, and custom interval recurrence rules pass deterministic clock-injected unit/integration tests.

### Phase 6 — Local Reminders, SSE Stream & Native OS Notifications
- **Scope:** `reminders` persistence, local reminder scheduler, authenticated `fetch`-based SSE stream (`/api/v1/events/stream`), Tauri native OS notification delivery, snooze (`10m`, `1h`, `tomorrow`), and system tray minimize-to-background mode.
- **Exit Criteria:** Reminders fire reliably while window is minimized to tray on macOS, Windows, and Linux with zero network access.

---

## Knowledge, Search & Documents (Phases 7–10)

### Phase 7 — Markdown Notes, Hierarchical Tags & Entity Links (`knowledge` module — Part 1)
- **Scope:** `notes`, `tags`, `entity_tags`, and `entity_links` CRUD, sanitized Markdown editor/preview (zero raw HTML XSS), pinning, and cross-linking notes with tasks/projects.
- **Exit Criteria:** Notes and hierarchical tags work across tasks and notes; XSS fuzzing payloads are safely neutralized.

### Phase 8 — Unified SQLite FTS5 Search & Command Palette (`knowledge` module — Part 2)
- **Scope:** Transactional `search_index` FTS5 synchronization across tasks, notes, tags, and document extractions, BM25 relevance ranking, snippet highlighting, and `Cmd/Ctrl+K` global Command Palette.
- **Exit Criteria:** 50,000-record FTS5 benchmark returns ranked results in < 100 ms.

### Phase 9 — Content-Addressed Document Vault & Apache PDFBox (`documents` module — Part 1)
- **Scope:** SHA-256 deduplicated local vault (`vault/<prefix>/<sha256>`), `attachments` & `document_extractions` CRUD, multipart upload, safe streaming viewer, and background PDF text extraction via Apache PDFBox 3.x feeding into FTS5.
- **Exit Criteria:** Attached PDFs are deduplicated, previewable locally, and full-text searchable within seconds.

### Phase 10 — Local OCR Engine (`documents` module — Part 2)
- **Scope:** `ProcessBuilder`-based Tesseract OCR subprocess adapter (explicit arg arrays, validated language codes, 30s per-page timeout, bounded worker queue), scanned PDF page rendering via PDFBox → Tesseract, and graceful degradation (`SKIPPED_NO_ENGINE`) when Tesseract is absent.
- **Exit Criteria:** PNG/JPEG receipts and scanned PDFs become locally searchable when Tesseract is installed; absence of Tesseract causes zero errors.

---

## Data Ownership & Optional Local AI (Phases 11–13)

### Phase 11 — Automated Local Backup & Guided Restore (`backup` module — Part 1)
- **Scope:** Online SQLite `VACUUM INTO` snapshots, `PRAGMA integrity_check`, SHA-256 `manifest.json` `.dayflow-backup.zip` bundling (DB + vault), scheduled retention (7 daily / 4 weekly), pre-migration & pre-restore automatic rollback snapshots, and Zip-Slip-hardened restore flow.
- **Exit Criteria:** Backup-and-restore round-trip achieves 100% logical parity; corrupted archives are rejected safely.

### Phase 12 — Open Data Export & Import Portability (`backup` module — Part 2)
- **Scope:** One-click workspace export to human-readable Markdown (YAML frontmatter) + JSON + original-filename attachments, plus standard JSON/Markdown import tooling.
- **Exit Criteria:** Exported bundle is fully readable without DayFlow Zero and re-importable cleanly.

### Phase 13 — Optional Local AI via Ollama (`ai` module)
- **Scope:** Strictly opt-in Ollama adapter (`http://127.0.0.1:11434` loopback allowlist), model discovery, note/document summarization, and human-in-the-loop task extraction suggestions (`ai_jobs` audit trail).
- **Exit Criteria:** Zero errors or UI clutter when AI is disabled or Ollama is absent; when enabled, suggestions require explicit user confirmation before any DB mutation.

---

## Polish, Packaging & Release (Phases 14–17)

### Phase 14 — Planning Views, Calendar/Timeline & Productivity Workflows
- **Scope:** Weekly/monthly calendar agenda view, daily focus mode, bulk triage actions, and saved filter views.
- **Exit Criteria:** Users can plan daily and weekly commitments seamlessly across keyboard and mouse.

### Phase 15 — Accessibility (WCAG 2.1 AA), Keyboard Ergonomics & Performance Tuning
- **Scope:** Full keyboard navigation audit, screen-reader ARIA landmarks, JVM memory/startup profiling (`-Xmx256m`, GC tuning, AppCDS evaluation), and SQLite query plan optimization.
- **Exit Criteria:** Cold start < 3.0s, idle combined RSS < 350 MB, API P95 < 30 ms, WCAG 2.1 AA checks pass.

### Phase 16 — Cross-Platform Packaging, `jlink` Bundling & CI Automation
- **Scope:** Custom `jlink`-trimmed Eclipse Temurin Java 21 runtime (~45–60 MB), Tauri 2 native installers (`.dmg`, `.msi`/`.exe`, `.AppImage`/`.deb`), GitHub Actions CI matrix, automated license audit, and SBOM generation.
- **Exit Criteria:** Clean-machine install on macOS, Windows, and Linux with zero pre-installed runtimes works out-of-the-box offline.

### Phase 17 — Security Hardening, Resilience Testing & v1.0 Public Release
- **Scope:** Independent security verification against `SECURITY.md`, crash/power-loss/WAL-recovery chaos testing, third-party license notices (`THIRD_PARTY_LICENSES`), contributor onboarding docs, and v1.0 public release.
- **Exit Criteria:** All v1.0 release gates pass in an air-gapped test environment; tagged v1.0.0 release published.
