# DayFlow Zero — Phase 13 Pre-Implementation Audit

**Date:** 2026-12-06  
**Scope:** Phase 13 — Reliability, Security & Quality Engineering  
**Baseline State:** Phases 0–12 complete (`77/77` backend tests, `18/18` ArchUnit rules, `28/28` frontend tests, `7/7` Tauri Rust tests, Flyway V1–V9 applied).

---

## 1. Existing Security Architecture
- **Loopback Zero-Trust Filter (`LocalSecurityFilter`):** Enforces loopback remote IP (`127.0.0.1`, `::1`), strict `Host` header validation (anti-DNS-rebinding), allowlisted Tauri/dev `Origin` headers with explicit CORS preflight, rejection of tokens in URL query strings, constant-time `X-DayFlow-Token` comparison (`MessageDigest.isEqual`), and `Cache-Control: no-store` + `X-Content-Type-Options: nosniff`.
- **Session Token Bootstrap:** Tauri supervisor generates a 256-bit random hex token per launch and passes it to Java via `STDIN` (never CLI args or env vars).
- **Tauri Capabilities & CSP:** `capabilities/default.json` grants least-privilege `core:default` only (no broad `fs` or `shell` plugins exposed to JS). `tauri.conf.json` enforces `default-src 'self'; script-src 'self'; connect-src 'self' http://127.0.0.1:* ipc: http://ipc.localhost`.
- **Local AI & Automation Controls:** Loopback-only Ollama URL enforcement, `<UNTRUSTED_USER_DATA>` framing, read-only AI suggestions, allowlisted automation enums, `ThreadLocal` recursion guard, and approval gates for consequential actions.

## 2. Database & Filesystem Storage Architecture
- **Data Directory (`DataDirectoryEnvironmentPostProcessor`):** `DAYFLOW_DATA_DIR/{db,vault,backups,logs}` initialized with `0700` POSIX permissions.
- **Database:** SQLite `3.49` at `db/dayflow.db` with `journal_mode=WAL`, `synchronous=FULL`, `foreign_keys=on`, `busy_timeout=5000`, Flyway migrations `V1`–`V9`.
- **Vault:** `vault/avatars/` (profile avatars), `vault/inbox/` (Smart Inbox uploads), `vault/documents/` (immutable content-addressed document library blobs).
- **Backups:** `backups/` directory pre-created and measured by `LocalEnvironmentProbe.backupSizeBytes()`.

## 3. Existing Backup Functionality
- `com.dayflow.zero.backup` currently contains only `package-info.java`.
- `V1__init_schema.sql` already defines `backup_history (id, file_path, byte_size, sha256, trigger_type, status, error_message, created_at)` with `trigger_type IN ('MANUAL', 'SCHEDULED', 'PRE_MIGRATION', 'PRE_RESTORE')`.
- No backup creation, manifest verification, scheduled retention, or disaster-recovery restore service exists yet.

## 4. Current Recovery Mechanisms
- **Process Crash Recovery:** Tauri `supervisor.rs` monitors backend exit and supports restart; `ParentProcessWatchdog` exits Java cleanly if Tauri dies.
- **Inbox & Reminder Recovery:** `InboxProcessingExecutor.recoverOnStartup()` recovers interrupted extractions; `ReminderScheduler` recovers stuck `PROCESSING` reminders.
- **Missing:** Transactional database+vault backup snapshots, integrity/FK validation, and pre-restore rollback recovery.

## 5. Authentication & Authorization Boundaries
- All `/api/v1/**` endpoints pass through `LocalSecurityFilter` (`@Order(HIGHEST_PRECEDENCE + 10)`).
- Phase 13 must verify every newly added Phase 12 & 13 endpoint (`/api/v1/ai/*`, `/api/v1/analytics/*`, `/api/v1/automations/*`, `/api/v1/backups/*`) enforces `401` without a valid `X-DayFlow-Token`.

## 6. File Upload & Storage Security
- `InboxFileStorageAdapter` and `DocumentVaultAdapter` enforce magic-byte verification, size limits (`20 MB`), canonical path validation, and atomic temp-to-final moves.
- Phase 13 Backup & Restore must enforce strict ZIP-slip path traversal rejection (`normalize().startsWith(targetRoot)`), symlink rejection, destination directory validation, and SHA-256 verification before any restore write.

## 7. Existing Automated Test Coverage
- **Backend:** 24 test classes, `77` tests (including `18` ArchUnit rules).
- **Frontend:** 13 Vitest test files, `28` tests.
- **Tauri Rust:** `7` unit/integration tests (including real backend launch, crash recovery, and clean shutdown).
- **Gaps to Close in Phase 13:** End-to-end cross-module workflow tests (Workflows A–E), backup/restore + failed-restore rollback tests, corrupted-ZIP/tampered-checksum tests, full endpoint auth matrix test, and live macOS backup/restore/restart verification.

## 8. Performance Bottlenecks & Baseline Observations
- **Frontend Bundle:** `vite build` currently emits a single `620.65 kB` (`156.57 kB` gzip) JS chunk (`> 500 kB` advisory). Route-level `React.lazy` code-splitting for heavy secondary views (`AnalyticsView`, `AutomationsView`, `DocumentsView`, `PersonalAdminView`, `CalendarView`, `SettingsView`) will cut initial startup JS payload significantly.
- **Backend & SQLite:** HikariCP SQLite pool + WAL + FTS5 are fast (`2 ms` search on 5,400 rows, `10 ms` analytics on 504 rows). Need formal baseline measurements for cold startup, backup creation, restore, and `PRAGMA integrity_check` / `foreign_key_check`.

## 9. Dependency Security Status
- Zero third-party cloud SDKs; minimal Maven/pnpm/Cargo footprints. Full local audit will be executed and recorded in `DEPENDENCY_SECURITY_REPORT.md`.

## 10. Known Technical Debt
- 3 minor Rust dead-code compiler warnings in `src-tauri/src/{lock.rs,supervisor.rs}` (`SingleInstanceLock::path`, `ReadyEvent::pid`) — can be cleanly annotated or resolved.
- Single-chunk frontend bundle (`620.65 kB`) — will be split cleanly via `React.lazy` + `Suspense`.

## 11. Proposed Phase 13 Remediation Plan
1. **Workstream A (Backup & Recovery):** Implement `com.dayflow.zero.backup` (`BackupModels`, `BackupRepository`, `BackupArchiveAdapter`, `BackupService`, `BackupScheduler`, `BackupController`) using SQLite `VACUUM INTO`, coordinated `vault/` snapshot, SHA-256 manifest, safe restore with `PRE_RESTORE` rollback snapshot, `PRAGMA integrity_check` + `foreign_key_check`, FTS5 rebuild, scheduled auto-backup + retention cleanup, and UI in `Settings → Data & Storage`.
2. **Workstream B (Security Hardening):** Audit all endpoints, Tauri config, filesystem/ZIP-slip defenses, AI/Automation boundaries, and dependencies; write `PHASE_13_SECURITY_AUDIT.md` & `DEPENDENCY_SECURITY_REPORT.md`; add security regression tests.
3. **Workstream C (Performance & Reliability):** Measure and record `PHASE_13_PERFORMANCE_BASELINE.md`; implement route-level React lazy code-splitting; verify SQLite query plans and crash/interruption recovery.
4. **Workstream D (Comprehensive QA):** Write `PHASE_13_QA_STRATEGY.md` and implement E2E workflow tests (Workflows A–E) + migration/recovery tests.
5. **Workstream E (Final Verification & Acceptance):** Full Maven/Vitest/Cargo/Live macOS verification + updated docs + `PHASE_13_IMPLEMENTATION_REPORT.md` & `PHASE_13_FINAL_ACCEPTANCE_REPORT.md`.
