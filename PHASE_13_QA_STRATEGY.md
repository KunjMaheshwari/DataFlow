# DayFlow Zero — Phase 13 QA & Testing Strategy

**Date:** 2026-12-06

## 1. Multi-Layer Test Pyramid
1. **Domain Unit Tests:** Pure validation, recurrence, currency, FTS5 query normalization, AI prompt-injection/SSRF defenses (`TasksAndCommitmentsDomainUnitTest`, `DocumentDomainUnitTest`, `PersonalAdminDomainUnitTest`, `CalendarAndReminderUnitTest`, `GlobalSearchUnitTest`, `LocalAiUnitTest`, `InboxExtractionUnitTest`, `BackendFoundationUnitTest`).
2. **Spring Boot + Real SQLite Integration Tests:** Every module tested over real HTTP loopback with `X-DayFlow-Token` and real Flyway migrations V1–V9 (`System`, `Security`, `Profile`, `Settings`, `Inbox`, `Tasks`, `Commitments`, `Calendar`, `Reminders`, `Dashboard`, `PersonalAdmin`, `Documents`, `GlobalSearch`, `LocalAi`, `Analytics`, `Automation`, `BackupAndRecovery`).
3. **Architecture Fitness Tests (`ModuleBoundaryArchTest`):** `19/19` ArchUnit rules enforcing acyclic modular monolith boundaries and infrastructure isolation across all modules.
4. **End-to-End Cross-Module Workflows (`Phase13SecurityAndE2EIntegrationTest`):**
   - **Workflow A:** Smart Inbox capture → review → task creation → completion → analytics update.
   - **Workflow B:** Personal Admin bill → commitment & reminder sync → analytics update.
   - **Workflow C:** Optional Local AI disabled fallback + mocked local Ollama assist + approval enforcement (`LocalAiIntegrationTest`).
   - **Workflow D:** Automation rule validation → trigger execution → recursion prevention → idempotency → approval gate (`AutomationIntegrationTest`).
   - **Workflow E:** Backup creation → SHA-256 & SQLite integrity validation → data mutation → confirmed restore → integrity/FK/FTS5 verification + restart recovery (`BackupAndRecoveryIntegrationTest` + live macOS test).
5. **Frontend Component & Integration Tests (Vitest + Testing Library):** `14` test files (`29` tests) covering all primary screens, dark/light themes, keyboard shortcuts, AI Settings, Analytics, Automations, and Backup & Recovery.
6. **Tauri Rust Tests (`cargo test`):** `7` tests verifying single-instance lock, token generation, loopback HTTP client, notification sanitization, backend launch, crash recovery, and clean shutdown.
7. **Native macOS Desktop QA:** Live packaged JAR + native `dayflow-zero-desktop` launch, migration V1–V9 verification, live backup/restore/restart/integrity/FK check, and zero orphan Java processes.
