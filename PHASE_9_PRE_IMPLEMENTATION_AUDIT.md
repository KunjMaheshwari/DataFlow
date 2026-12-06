# DayFlow Zero — Phase 9 Pre-Implementation Audit

**Date:** 2026-12-05  
**Repository:** `/Users/kunjmaheshwari/Desktop/DataFlow`  
**Phase:** Phase 9 — Personal Admin & Financial Obligations  
**Prerequisite Verification:** Phases 0–8 verified intact and restored at `c3ebfb5` (identical tree to Phase 8 completion commit `fbaba6f`, audited in `POST_PHASE_9_ROLLBACK_INTEGRITY_AUDIT.md`).

---

## 1. Existing Modules and Responsibilities

| Module (`com.dayflow.zero.*`) | Responsibility | Phase |
| :--- | :--- | :--- |
| `common` | Domain exception hierarchy (`DomainValidationException`, `DomainConflictException`, `ResourceNotFoundException`), RFC 9457 `ApiError`, `CorrelationIdFilter`, `Pagination`, `TimeAndIdConfiguration` (UTC `Clock` + UUIDv4), `DomainEntityEvents`. | Phase 0, 3, 6, 7 |
| `security` | `LocalSecurityFilter` (`X-DayFlow-Token` constant-time validation, loopback enforcement), `SessionTokenHolder` (`STDIN` handshake). | Phase 1 |
| `system` | Health/diagnostics endpoints (`/api/v1/system/health`, `/diagnostics`), persistent `ApplicationSettings` (`appearance`, `regional`, `general`, `notifications`, `productivity`), `ParentProcessWatchdog`. | Phase 1, 3, 4 |
| `profile` | Local user profile (`local_profile`), avatar upload/storage with size/MIME validation. | Phase 4 |
| `inbox` | Smart Inbox & Universal Capture (`inbox_items`), local PDFBox/OCR extraction, review/triage workflow. | Phase 5 |
| `tasks` | Hierarchical tasks, categories, tags, DAG dependencies, and `RecurrenceFrequency` timezone-aware recurrence engine. | Phase 6 |
| `commitments` | Personal commitments (`commitments`), status derivation (`UPCOMING`, `DUE_SOON`, `OVERDUE`, `COMPLETED`, `CANCELLED`, `ARCHIVED`), inbox-to-commitment conversion, calendar range queries. | Phase 6 |
| `calendar` | Unified read-only calendar aggregation (`calendar_events` + tasks + commitments). | Phase 7 |
| `reminders` | Persistent `reminders` & `notifications`, `ReminderScheduler`, event-driven auto-reminders (`SourceEntityCreatedEvent`) and orphan cleanup (`SourceEntityDeletedEvent`). | Phase 7 |
| `dashboard` | Read-only productivity command center (`DashboardService` aggregating `profile`, `tasks`, `commitments`, `calendar`, `inbox`, `reminders`). | Phase 8 |
| `documents` | Placeholder package (`package-info.java`); file references currently stored in `attachments` (`V1__init_schema.sql`). | Phase 0 |

---

## 2. Existing Commitment Types and Statuses

`CommitmentType` (`com.dayflow.zero.commitments.domain.CommitmentType`) already defines:
- `BILL_PAYMENT`
- `SUBSCRIPTION`
- `INSURANCE`
- `RENEWAL`
- `DOCUMENT_EXPIRY`
- `WARRANTY`
- `APPOINTMENT`, `INTERVIEW`, `FOLLOW_UP`, `ASSIGNMENT`, `OTHER`

`CommitmentStatus` defines persisted statuses (`UPCOMING`, `COMPLETED`, `CANCELLED`, `ARCHIVED`) and derived `EffectiveStatus` (`UPCOMING`, `DUE_SOON`, `OVERDUE`, `COMPLETED`, `CANCELLED`, `ARCHIVED`).

---

## 3. Existing Database Schema (Flyway V1–V5)

- **V1 (`V1__init_schema.sql`):** `app_settings`, `projects`, `notes`, `tags`, `entity_tags`, `entity_links`, `search_index` (FTS5), `attachments`, `document_extractions`, `ai_jobs`, `backup_history`.
- **V2 (`V2__local_profile.sql`):** `local_profile`.
- **V3 (`V3__smart_inbox.sql`):** `inbox_items`.
- **V4 (`V4__tasks_and_commitments.sql`):** `task_categories`, `task_tag_definitions`, `tasks`, `task_tags`, `task_dependencies`, `recurring_task_rules`, `commitments`.
- **V5 (`V5__calendar_and_reminders.sql`):** `calendar_events`, `reminders`, `notifications`.

**Next Available Migration:** `V6__personal_admin.sql`.

---

## 4. Existing Recurrence, Reminder, and Regional Capabilities

- **Recurrence (`RecurrenceFrequency`):** `tasks.domain.RecurrenceFrequency` provides deterministic `nextOccurrence(Instant baseUtc, int interval, String timezone)` handling DST transitions, month-end clamping (`Jan 31 + 1 month -> Feb 28/29`), and leap years for `DAILY`, `WEEKLY`, `MONTHLY`, and `YEARLY`.
  - **Reuse Strategy:** `BillingFrequency` (`WEEKLY`, `MONTHLY`, `QUARTERLY`, `HALF_YEARLY`, `YEARLY`, `CUSTOM`) delegates directly to `RecurrenceFrequency.nextOccurrence(...)` (`QUARTERLY` → `MONTHLY` × 3, `HALF_YEARLY` → `MONTHLY` × 6, `CUSTOM` → configurable unit + interval). No second recurrence engine is introduced.
- **Reminders (`ReminderService`):** Supports creating, updating, and cancelling reminders via application-layer methods, and automatically reacts to `CommitmentService` lifecycle events (`SourceEntityCreatedEvent`, `SourceEntityDeletedEvent`).
  - **Reuse Strategy:** No second reminder scheduler is created. Bills, Subscriptions, and Insurance policies synchronize idempotently with `CommitmentService` (`linked_commitment_id`) and optional `ReminderService` entries (`linked_reminder_id`). Warranties and Expiring Documents synchronize idempotently with `ReminderService` (`linked_reminder_id`), cancelling or updating reminders whenever expiration dates or statuses change.
- **Regional Settings (`ApplicationSettings.RegionalSettings`):** Stores `timezone`, `dateFormat`, `timeFormat`, `firstDayOfWeek`, and `language` (no dedicated `currency` column yet). Default currency for Personal Admin will be inferred from regional timezone/language (`Asia/Kolkata` or `hi` → `INR`, otherwise `USD`) while always allowing explicit ISO 4217 selection.

---

## 5. Existing Dashboard & Frontend Navigation Integration

- **Dashboard (`DashboardService`):** Aggregates read-only snapshots from module application services with per-section degradation isolation (`degradedSections`). Adding a `PersonalAdminSnapshot` via `PersonalAdminService.getOverview()` follows the exact Phase 8 pattern without duplicating aggregation logic or creating module cycles.
- **Navigation (`navConfig.ts`):** Already includes `"personal-admin"` (`label: "Personal Admin"`, `group: "library"`, `icon: Briefcase`). `App.tsx` currently routes `"personal-admin"` to `ModulePlaceholderView`; Phase 9 will wire it directly to `PersonalAdminView` with zero duplicate navigation entries.

---

## 6. Potential Duplicate Functionality & Architectural Guardrails

| Risk Area | Guardrail |
| :--- | :--- |
| Duplicate commitment system | Bills, Subscriptions, and Insurance policies maintain a stable 1:1 `linked_commitment_id` FK to `commitments(id)` managed exclusively through `CommitmentService`. |
| Duplicate recurrence engine | All next-due/next-renewal calculations delegate to `tasks.domain.RecurrenceFrequency.nextOccurrence(...)`. |
| Duplicate reminder scheduler | All reminders use `reminders.application.ReminderService` with a stable `linked_reminder_id` FK to `reminders(id)`. |
| Duplicate document storage | Administrative records store optional `attachment_id` (FK to `attachments(id)`) and/or a local descriptive `document_reference`; no duplicate file-vault table is created. |
| Floating-point monetary drift | All monetary amounts are stored as `INTEGER` minor units (`amount_minor`, `cost_minor`, `premium_minor`, `purchase_price_minor`) with explicit ISO 4217 `currency` codes; totals are grouped strictly by currency and never combined across currencies. |
| Cross-module repository access | `personaladmin` only calls `CommitmentService`, `ReminderService`, and `SettingsService` application interfaces; enforced by ArchUnit (`ModuleBoundaryArchTest`). |
| Sensitive data exposure | Policy numbers, serial numbers, and document numbers are optional, never written to logs, never included in dashboard summaries or error messages, and masked in overview/list contexts. |

---

## 7. Required Extensions & Migration Strategy

1. **Flyway Migration `V6__personal_admin.sql`:**
   - `admin_bills` (with `linked_commitment_id`, `linked_reminder_id`, `attachment_id`, `archived_at`)
   - `admin_bill_payments` (transactional payment history referencing `admin_bills(id)` `ON DELETE CASCADE`)
   - `admin_subscriptions` (with `linked_commitment_id`, `linked_reminder_id`, `archived_at`)
   - `admin_insurance_policies` (with `linked_commitment_id`, `linked_reminder_id`, `attachment_id`, `archived_at`)
   - `admin_warranties` (with `linked_reminder_id`, `attachment_id`, `archived_at`)
   - `admin_expiring_documents` (with `linked_reminder_id`, `attachment_id`, `archived_at`)
   - Indexes on due dates, renewal dates, expiration dates, statuses, and foreign keys.
2. **Backend Module `com.dayflow.zero.personaladmin`:**
   - `domain`: `BillingFrequency`, `CurrencyRules`, `PersonalAdminModels` (bills, payments, subscriptions, insurance, warranties, expiring documents, overview, derived statuses, exact integer minor-unit math).
   - `infrastructure`: `PersonalAdminRepository` (Spring `JdbcTemplate`, parameterized SQL, bounded pagination, allowlisted sort columns).
   - `application`: `PersonalAdminService` (CRUD, transactional payment recording + optional recurring next-cycle advance, idempotent Commitment & Reminder sync, overview aggregation).
   - `api`: `PersonalAdminController` (`/api/v1/personal-admin/*`).
3. **Dashboard Extension:**
   - Add `PersonalAdminSnapshot` to `DashboardModels` and `DashboardService.getOverview(...)`.
   - Render concise Personal Admin summary panel in `HomeDashboard.tsx`.
4. **Test Updates:**
   - Update `SystemEndpointsIntegrationTest` (`dbSchemaVersion` `"5"` → `"6"`).
   - Update `ModuleBoundaryArchTest` to enforce `personaladmin` boundaries.
   - Add `PersonalAdminDomainUnitTest`, `PersonalAdminIntegrationTest`, and `PersonalAdmin.test.tsx`.

---

## 8. Architectural Risks & Mitigations

- **Cycle risk between `dashboard` and `personaladmin`:** `dashboard` depends on `personaladmin.application.PersonalAdminService`; `personaladmin` never depends on `dashboard`. Verified by ArchUnit `modulesMustBeFreeOfCycles`.
- **Stale `DUE` / `OVERDUE` bill status:** Persisted `status` tracks explicit states (`ACTIVE`, `PAID`, `CANCELLED`); API responses always compute `effectiveStatus` (`UPCOMING`, `DUE`, `OVERDUE`, `PAID`, `CANCELLED`) from the injectable UTC `Clock` and `dueDate` in the user's timezone.
- **Multi-currency aggregation errors:** All cost summaries (e.g., subscription monthly/annual equivalents) return a per-currency breakdown list (`List<CurrencyCostSummary>`) and never sum different currencies.
