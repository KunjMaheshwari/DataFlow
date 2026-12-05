# DayFlow Zero — Dashboard & Productivity Overview Architecture

**Module:** `com.dayflow.zero.dashboard`  
**Schema Changes:** None (pure read-model aggregation over `V1`–`V5` SQLite tables).  
**Principle:** Single-source-of-truth read-model aggregation with zero duplicate storage and graceful partial degradation.

## 1. Architectural Role
`com.dayflow.zero.dashboard` sits at the top of the acyclic modular monolith graph (`common` ← `profile`, `system`, `inbox` ← `tasks` ← `commitments` ← `calendar` ← `reminders` ← `dashboard`).
- Consumes **only** application-layer services (`ProfileService`, `SettingsService`, `TaskService`, `CommitmentService`, `CalendarService`, `InboxService`, `ReminderService`, `ReminderScheduler`).
- Never directly accesses any other module's `infrastructure` repository (enforced by `ModuleBoundaryArchTest`).
- Never duplicates task, commitment, inbox, calendar, or reminder records.

## 2. Read-Only Aggregation Endpoints
All endpoints require `X-DayFlow-Token` loopback authentication and return RFC 9457 errors on invalid input:
- `GET /api/v1/dashboard/overview?timezone=` — Single round-trip daily command center payload (greeting, profile name, daily summary, Today's Focus, 7-day Upcoming Schedule, Smart Inbox snapshot, Upcoming Commitments, Reminder snapshot, 7-day Productivity metrics, and `degradedSections`).
- `GET /api/v1/dashboard/productivity?from=&to=&period=7d|14d|30d&timezone=` — Bounded (≤ 90 days) productivity metrics and daily completion trend.
- `GET /api/v1/dashboard/today?timezone=` — Focused view of today's summary, focus items, and today's calendar schedule.
- `GET /api/v1/dashboard/upcoming?days=7&timezone=` — Bounded (1–60 days) upcoming schedule and commitments.

## 3. Deterministic Metric Calculation Rules
All calculations use the injectable UTC `Clock` projected into the user's configured IANA timezone:
- **Active Pending Tasks:** `archived_at IS NULL AND status IN ('TODO', 'IN_PROGRESS', 'BLOCKED')`. (`COMPLETED`, `CANCELLED`, and `ARCHIVED` tasks are excluded.)
- **Overdue Tasks:** Active pending tasks where `due_at IS NOT NULL AND due_at < now`.
- **Tasks Completed Today:** `archived_at IS NULL AND status = 'COMPLETED'` with `completed_at` inside today's local day `[startOfToday..endOfToday]`.
- **Tasks Completed In Period:** `archived_at IS NULL AND status = 'COMPLETED'` with `completed_at` inside `[fromDate..toDate]`.
- **Completion Rate (%):**
  `round((completedInPeriod / (completedInPeriod + activePendingTasks)) * 100, 1 decimal)` (returns `0.0` when denominator is `0`). Tasks and commitments are never mixed in this metric.
- **Commitments Due Soon:** Sourced directly from `CommitmentService.getOverview().dueSoon()`.

## 4. Resilience & Performance
- **Bounded Queries:** All lists use explicit SQL `LIMIT`s (`focus <= 12`, `schedule <= 12`, `commitments <= 8`, `inbox recent <= 5`, `reminders <= 8`). Daily completion trend executes a single indexed range query over `completed_at`.
- **Partial Degradation:** `DashboardService.getOverview` runs without an outer transaction; each section catches unexpected failures independently, logs with correlation ID, records the section name in `degradedSections`, and returns an empty fallback so one unavailable section never crashes the Home screen.
- **No Unnecessary Caching:** Because SQLite is local on disk and queries are bounded and indexed, live reads stay sub-10ms with zero stale-cache invalidation risk.
