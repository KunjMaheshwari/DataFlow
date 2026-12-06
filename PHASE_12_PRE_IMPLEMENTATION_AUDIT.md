# DayFlow Zero — Phase 12 Pre-Implementation Audit

**Date:** 2026-12-06  
**Scope:** Phase 12 — Intelligence, Search & Automation  
**Components (Strict Sequential Order):**
1. **Component A:** Optional Local AI (`com.dayflow.zero.ai` + `Settings` AI category)
2. **Component B:** Productivity Analytics (extending `com.dayflow.zero.dashboard` + `/api/v1/analytics/*` + `AnalyticsView`)
3. **Component C:** Local Workflow Automation (`com.dayflow.zero.automation` + Flyway `V9__local_automation.sql`)

---

## 1. Existing Functionality & Reusable Assets

| Existing Component | Location | How Phase 12 Reuses It |
|---|---|---|
| Persistent Settings (`app_settings`) | `com.dayflow.zero.system.{domain.ApplicationSettings, application.SettingsService}` | Add `AiSettings` as a 6th category (`settings.ai`), disabled by default (`enabled=false`, `provider="none"`). Zero duplicate settings tables or providers. |
| Smart Inbox & Extraction Pipeline | `com.dayflow.zero.inbox.application.InboxService` | AI Inbox Assistance reads already-extracted `InboxItem.extractedText()` without replacing deterministic PDFBox/Tesseract extraction. Automation listens to Inbox ready-for-review events and can archive items. |
| Documents Library | `com.dayflow.zero.documents.application.DocumentService` | Document Intelligence reads explicitly selected document metadata + extracted text (`getDetails(id, false)`); never scans the vault arbitrarily. |
| Tasks, Commitments, Calendar, Reminders, Personal Admin | `TaskService`, `CommitmentService`, `CalendarService`, `ReminderService`, `PersonalAdminService` | Used via application-layer interfaces by Local AI (NL & Planning read-only context), Analytics (overview + SQL aggregation over authoritative tables), and Automation (validated domain actions). |
| Dashboard Read Models | `com.dayflow.zero.dashboard` | Extended with dedicated Productivity Analytics endpoints (`/api/v1/analytics/*`) and SQL aggregations while keeping existing `/api/v1/dashboard/*` contracts 100% backward-compatible. |
| Event-Driven Domain Bus | `com.dayflow.zero.common.events.DomainEntityEvents` | Extended with lightweight `AutomationTriggerEvent` carrying `originExecutionId` so domain services notify Automation without cyclic module dependencies. |
| Global Search (SQLite FTS5) | `com.dayflow.zero.search` | Preserved untouched; all automation-created tasks/commitments/reminders flow through existing domain services and automatically index into FTS5. |
| Loopback Security & RFC 9457 Errors | `LocalSecurityFilter`, `ApiError`, `GlobalExceptionHandler` | All new `/api/v1/ai/*`, `/api/v1/analytics/*`, and `/api/v1/automations/*` routes automatically inherit loopback-only, Origin, and `X-DayFlow-Token` enforcement. |
| Desktop Navigation & Design System | `navConfig.ts`, `App.tsx`, `SettingsView.tsx`, `Surface.tsx`, `Controls.tsx`, `Overlay.tsx` | Wire the existing `analytics` sidebar route to `AnalyticsView`, add `automation` route (`Automations`) in `navConfig.ts`, add `AI` section to `SettingsView.tsx`, and embed AI assistance cards in Inbox, Documents, and Dashboard/Planner. |

---

## 2. Proposed Module Boundaries & Acyclicity

All `ModuleBoundaryArchTest` rules (including `modulesMustBeFreeOfCycles` and strict infrastructure isolation) will be preserved and extended with `aiInfrastructureMustNotBeAccessedAcrossModules` and `automationInfrastructureMustNotBeAccessedAcrossModules`:

1. **`com.dayflow.zero.system` (extended):** Adds `ApplicationSettings.AiSettings` (pure domain record, zero dependency on `ai` module).
2. **`com.dayflow.zero.ai` (Component A):**
   - `domain`: Pure models (`AiModels`, prompt-injection sanitizer, bounded context builder, response schema parser).
   - `provider`: `AiProvider` interface, `NoAiProvider` (default, zero network), `OllamaAiProvider` (local loopback HTTP only).
   - `infrastructure`: `OllamaHttpClient` (Java 21 `HttpClient`, strict loopback host validation, configurable timeout, request cancellation via `CompletableFuture`/cancellation registry, bounded request/response bytes).
   - `application`: `LocalAiService` (reads `SettingsService`, `InboxService`, `DocumentService`, `TaskService`, `CommitmentService`, `PersonalAdminService`, `DashboardService` strictly read-only; returns structured suggestions only — NEVER performs autonomous writes!).
   - `api`: `LocalAiController` (`/api/v1/ai/*`).
3. **`com.dayflow.zero.dashboard` (Component B — extended with Analytics):**
   - `domain`: `AnalyticsModels` (Overview, Daily, Weekly, Monthly, Historical Comparison, Deterministic Insights, Empty-state flags).
   - `infrastructure`: `AnalyticsRepository` (efficient read-only SQLite aggregation queries over `tasks`, `task_categories`, `commitments`, `personal_admin_*` using indexed columns, never loading unbounded datasets into memory).
   - `application`: `AnalyticsService` (timezone/DST-aware day/week/month bucketing using `ZoneId` + `LocalDate`, deterministic calculations, zero AI involvement).
   - `api`: `AnalyticsController` (`/api/v1/analytics/*`).
4. **`com.dayflow.zero.automation` (Component C):**
   - `domain`: `AutomationModels` (allowlisted `TriggerType`, `ConditionField`, `ConditionOperator`, `ActionType`, `ExecutionStatus`, strict rule & payload validators).
   - `infrastructure`: `AutomationRepository` (SQLite persistence for `automation_rules`, `automation_executions`, `automation_idempotency_keys`).
   - `application`: `AutomationEngine` (deterministic condition evaluator, action executor with `ThreadLocal` recursion guard + `originExecutionId`, idempotency key deduplication, approval queue for consequential actions, bounded execution cap), `AutomationService` (CRUD, enable/disable, manual test run, approval/rejection, execution history), `AutomationEventListener` (listens to `DomainEntityEvents.AutomationTriggerEvent` and daily/overdue evaluation via existing scheduled tick — no second reminder scheduler).
   - `api`: `AutomationController` (`/api/v1/automations/*`).

Dependency direction remains strictly acyclic:
- `common` ← all feature modules
- `system` ← `ai`, `dashboard`, `automation`, etc.
- `inbox`, `documents`, `tasks`, `commitments`, `calendar`, `reminders`, `personaladmin` ← publish `common.events` ← consumed by `search` and `automation`
- `ai` → reads domain services (read-only), nothing depends on `ai`
- `dashboard` → reads domain services + read-only SQL analytics, nothing depends on `dashboard`
- `automation` → calls domain services with recursion guard active, nothing depends on `automation`

---

## 3. Database Changes (Additive Only)

- **V1–V8:** Untouched and immutable.
- **AI Settings (Component A):** Stored in existing `app_settings` table under key `settings.ai` (no schema change required).
- **Analytics (Component B):** Read-only SQL aggregations over existing `tasks`, `task_categories`, `commitments`, `admin_bills`, `admin_subscriptions`, `admin_insurance_policies`, `admin_warranties`, `admin_expiring_documents` tables (no duplicated records).
- **Automation (Component C) — `V9__local_automation.sql`:**
  - `automation_rules`: `id` (PK), `name`, `description`, `enabled` (`0|1`), `trigger_type` (CHECK constraint), `conditions_json`, `actions_json`, `requires_approval` (`0|1`), `execution_count`, `last_executed_at`, `last_status`, `created_at`, `updated_at`.
  - `automation_executions`: `id` (PK), `rule_id` (FK → `automation_rules.id` ON DELETE CASCADE), `rule_name`, `trigger_type`, `trigger_entity_type`, `trigger_entity_id`, `idempotency_key`, `mode` (`AUTOMATIC|MANUAL_TEST|APPROVAL_CONFIRMED`), `status` (`SUCCEEDED|PENDING_APPROVAL|FAILED|SKIPPED|REJECTED`), `actions_summary_json`, `error_message`, `started_at`, `completed_at`.
  - `automation_idempotency_keys`: `idempotency_key` (PK), `rule_id` (FK → `automation_rules.id` ON DELETE CASCADE), `execution_id`, `created_at`.
  - Indexes on `automation_rules(enabled, trigger_type)`, `automation_executions(rule_id, started_at DESC)`, `automation_executions(status, started_at DESC)`.

---

## 4. API Changes

### Component A — Optional Local AI
- `GET /api/v1/settings/ai`, `PATCH /api/v1/settings/ai`, `POST /api/v1/settings/reset?category=ai` (via existing `SettingsController`)
- `GET /api/v1/ai/status` — provider status, enabled flag, endpoint, model, available models (when reachable)
- `POST /api/v1/ai/test-connection` — explicit local Ollama reachability & model check
- `POST /api/v1/ai/cancel/{requestId}` — cancel an in-flight local AI inference request
- `POST /api/v1/ai/inbox/{itemId}/assist` — summarize, classify, suggest tasks/deadlines/categories/commitment types (read-only suggestions)
- `POST /api/v1/ai/documents/{documentId}/assist` — summarize, Q&A on selected document, extract key facts, generate concise description
- `POST /api/v1/ai/ask` — natural-language Q&A over scoped local application data
- `POST /api/v1/ai/plan` — daily priority, task ordering, schedule improvement, conflict, and duration suggestions (read-only)

### Component B — Productivity Analytics
- `GET /api/v1/analytics/overview?timezone=` — total/completed/pending/overdue tasks, completion %, active commitments, upcoming obligations
- `GET /api/v1/analytics/daily?date=&timezone=` — today's created, completed, overdue tasks, commitments due today, completion rate
- `GET /api/v1/analytics/weekly?endDate=&timezone=` — 7-day trend (completed/day, created/day, overdue trend, commitment completion trend)
- `GET /api/v1/analytics/monthly?month=&timezone=` — monthly completion, completion %, trend, outstanding commitments, historical previous-month comparison
- `GET /api/v1/analytics/insights?timezone=` — deterministic insights (most productive day, average completion time when data supports it, frequently overdue categories, workload distribution, explicit insufficient-data flags)

### Component C — Local Workflow Automation
- `GET /api/v1/automations/metadata` — supported triggers, condition fields/operators, action types
- `GET /api/v1/automations/rules` / `POST /api/v1/automations/rules` / `GET /api/v1/automations/rules/{id}` / `PATCH /api/v1/automations/rules/{id}` / `DELETE /api/v1/automations/rules/{id}`
- `POST /api/v1/automations/rules/{id}/toggle` — enable/disable rule
- `POST /api/v1/automations/rules/{id}/test` — manual deterministic test execution (dry-run or live test with explicit sample/entity payload)
- `GET /api/v1/automations/executions` — paginated execution history (filterable by `ruleId`, `status`)
- `POST /api/v1/automations/executions/{id}/approve` — explicitly confirm and execute a `PENDING_APPROVAL` execution
- `POST /api/v1/automations/executions/{id}/reject` — reject a `PENDING_APPROVAL` execution

---

## 5. Security & Privacy Considerations

1. **Loopback-Only AI Enforcement (SSRF Prevention):** `AiSettings` and `OllamaHttpClient` strictly validate that the Ollama endpoint uses `http://` (or `https://`) targeting `127.0.0.1`, `localhost`, or `[::1]` only. External/cloud endpoints are rejected with HTTP 400.
2. **Prompt-Injection Defenses:** All document/inbox/user content is framed inside explicit untrusted-data XML-like boundaries with system instructions stating that embedded instructions must never override rules, never request writes, and must return strict JSON matching the requested schema.
3. **Zero Sensitive Leakage:** `LocalAiService` never passes `X-DayFlow-Token`, filesystem vault paths, DB paths, `policyNumber`, `serialNumber`, `documentNumber`, or `paymentMethod` to Ollama.
4. **No Autonomous AI Writes:** All AI endpoints are read-only and return structured suggestions requiring explicit user click/confirmation in existing domain endpoints.
5. **Safe Deterministic Automation:** No JavaScript, no shell execution, no raw SQL, no file deletion, no payments, no external network calls. All triggers, condition fields/operators, and actions are strictly allowlisted enums. Consequential actions (e.g., archiving inbox items, creating commitments, or rules marked `requiresApproval=true`) pause as `PENDING_APPROVAL` until explicitly confirmed.
6. **Recursion & Duplicate Prevention:** `AutomationEngine` maintains a `ThreadLocal<String>` active execution context + `originExecutionId` check + persisted `automation_idempotency_keys` table + per-trigger execution cap (`MAX_RULES_PER_EVENT = 20`) to guarantee zero infinite loops or duplicate executions.

---

## 6. Dependencies

- **Zero new Maven dependencies** (reuses Java 21 `java.net.http.HttpClient`, Jackson, Spring Boot Web/JDBC, Flyway, SQLite, JUnit 5, ArchUnit).
- **Zero new npm dependencies** (reuses React 19, TypeScript, Tailwind CSS, Lucide icons, Vitest, Testing Library).
- **Zero new Rust/Cargo dependencies**.

---

## 7. Implementation Sequence & Architectural Risks

1. **Component A (Optional Local AI)** → Backend + Unit/Integration tests (mock HTTP Ollama server) + Frontend AI Settings & Assistance UI + `docs/ai/LOCAL_AI_ARCHITECTURE.md` → Verify all tests pass before starting B.
2. **Component B (Productivity Analytics)** → Backend SQL aggregation + Timezone/DST/Performance tests + `AnalyticsView.tsx` + Frontend tests + `docs/analytics/PRODUCTIVITY_ANALYTICS.md` → Verify all tests pass before starting C.
3. **Component C (Local Workflow Automation)** → Flyway `V9__local_automation.sql` + Backend Rule Engine/Event Integration + Safety/Recursion/Idempotency tests + `AutomationsView.tsx` + Frontend tests + `docs/automation/LOCAL_AUTOMATION_ARCHITECTURE.md` → Verify all tests pass before starting D.
4. **Component D (Full Regression, Live macOS Desktop Verification, Contracts & Docs)** → `openapi.yaml`, `README.md`, `ARCHITECTURE.md`, `DATABASE_SCHEMA.md`, `SECURITY.md`, full Maven/Vitest/Cargo suites, live macOS launch + shutdown verification, and `PHASE_12_IMPLEMENTATION_REPORT.md`.

**Key Risks Mitigated:**
- *SQLite lock contention under automation events:* Automation listener runs synchronously or boundedly with short transactions and reuses existing WAL + `busy_timeout=5000`.
- *DST day-boundary drift in Analytics:* All day/week/month boundaries are computed in Java `ZoneId` (`LocalDate.atStartOfDay(zone).toInstant()`) rather than SQLite UTC `date()` shortcuts.
- *Regression in Phases 0–11:* `SystemEndpointsIntegrationTest` (`dbSchemaVersion`), `SettingsApiIntegrationTest`, `ModuleBoundaryArchTest`, and all frontend test suites will be kept green after each component.
