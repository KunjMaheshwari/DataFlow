# Delivery Roadmap — DayFlow Zero

This roadmap sequences delivery from architectural foundation (Phase 0) through a production-ready v1.0 release. Each phase has explicit exit criteria and keeps the system runnable end-to-end at every milestone.

---

## Phase 0 — Product Foundation & Architecture Validation *(Current Phase)*

**Goal:** Establish vision, architecture, database schema, API contracts, security model, license audit, ADRs, and clean monorepo initialization.

**Deliverables:**
- [x] Monorepo structure (`apps/desktop`, `apps/backend`, `packages/contracts`, `docs/adr`)
- [x] Core specifications: `PRD.md`, `ARCHITECTURE.md`, `DATABASE_SCHEMA.md`, `API_REFERENCE.md`, `SECURITY.md`, `DEVELOPMENT.md`, `ROADMAP.md`, `DEPENDENCY_LICENSES.md`
- [x] Architecture Decision Records (`docs/adr/0001`–`0007`)
- [x] Initial Flyway migration (`V1__init_schema.sql`) and OpenAPI 3.1 starter contract
- [x] Minimal desktop and backend project scaffolds

**Exit Criteria:** Human review and approval of Phase 0 architecture, licenses, and technical risk mitigations.

---

## Phase 1 — Core Runtime, Security & Lifecycle Spine

**Goal:** Boot the Tauri 2 desktop app, automatically supervise the Java 21 Spring Boot backend, enforce loopback + token security, and verify SQLite + Flyway migrations.

**Deliverables:**
- Tauri Rust backend supervisor (ephemeral port discovery, 256-bit token injection, health watchdog, orphan cleanup, single-instance lock).
- Spring Boot security filter (`127.0.0.1` + `X-DayFlow-Token` + CORS lockdown).
- SQLite connection pool tuning (WAL mode, foreign keys, busy timeout) + Flyway `V1__init_schema.sql` verification.
- ArchUnit module boundary tests in `apps/backend`.
- Desktop shell frame with navigation rail, theme switcher, and live backend health indicator.

**Exit Criteria:** App launches in < 3s, survives backend crash via auto-restart, shuts down with zero orphan processes, and rejects unauthenticated or non-loopback requests.

---

## Phase 2 — Capture, Commitments & Local Reminders (MVP Core)

**Goal:** Deliver the daily productivity loop: capture → organize → schedule → remind → complete.

**Deliverables:**
- `capture` module: Quick Capture modal + global shortcut + Inbox triage.
- `commitments` module: Projects, Tasks, Subtasks/Checklists, RFC 5545 `RRULE` recurrence engine.
- Local reminder scheduler + SSE event stream + native OS notifications with snooze/complete actions.
- Core UI views: Inbox, Today, Upcoming, Projects, Completed Logbook.

**Exit Criteria:** End-to-end offline workflow tested on macOS, Windows, and Linux with zero network access.

---

## Phase 3 — Knowledge, Tags, Search & Document Vault

**Goal:** Add Markdown notes, cross-entity tagging, instant FTS5 search, PDF text extraction, and local OCR.

**Deliverables:**
- `knowledge` module: Markdown Notes editor, hierarchical Tags, SQLite FTS5 unified search & command palette (`Cmd/Ctrl+K`).
- `documents` module: Content-addressed SHA-256 vault, Apache PDFBox text extraction, Tesseract OCR subprocess worker with graceful fallback when Tesseract is absent.
- Attachment previewer for PDFs and images.

**Exit Criteria:** 50,000-record FTS5 benchmark < 100 ms; scanned PDFs and PNG receipts become searchable locally after OCR.

---

## Phase 4 — Backup, Recovery & Optional Local AI

**Goal:** Guarantee zero-lock-in data ownership and add opt-in Ollama local AI assistance.

**Deliverables:**
- `backup` module: Scheduled & manual `VACUUM INTO` snapshots, SHA-256 manifest verification, guided Restore with automatic rollback, Markdown + JSON export.
- `ai` module: Opt-in Ollama integration (health check, model picker, note/document summarization, task extraction with human-in-the-loop confirmation).
- Settings & Diagnostics screen showing local storage usage, Tesseract status, Ollama status, and backup history.

**Exit Criteria:** Backup/restore round-trip passes 100% parity test; disabling/removing Ollama causes zero errors across all flows.

---

## Phase 5 — Packaging, Hardening & v1.0 Release

**Goal:** Ship signed/verifiable, zero-prerequisite desktop installers for macOS, Windows, and Linux.

**Deliverables:**
- `jlink`-trimmed Eclipse Temurin Java 21 runtime bundled inside Tauri installers (`.dmg`, `.msi`/`.exe`, `.AppImage`/`.deb`).
- Automated CI matrix (GitHub Actions) running unit tests, ArchUnit tests, license audit, SBOM generation, and reproducible builds.
- Accessibility audit (WCAG 2.1 AA), performance profiling, and security review against `SECURITY.md`.
- Public v1.0 release notes and contributor onboarding guide.

**Exit Criteria:** Fresh install on clean macOS, Windows, and Linux machines with no Java/Node/Rust installed works out-of-the-box offline.
