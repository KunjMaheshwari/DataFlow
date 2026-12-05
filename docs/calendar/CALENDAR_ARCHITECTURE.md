# DayFlow Zero — Calendar Architecture

**Module:** `com.dayflow.zero.calendar`  
**Schema Migration:** `V5__calendar_and_reminders.sql` (`calendar_events`)  
**Principle:** Unified read-model projection without duplicating Tasks or Personal Commitments.

## 1. Unified Calendar Event Model
`GET /api/v1/calendar` aggregates three local data sources into a single chronologically sorted, bounded `UnifiedCalendarResponse`:

| Category | Source Entity | Mapping & Deduplication Rules |
|---|---|---|
| `PERSONAL_EVENT` | `calendar_events` | Independently managed personal events (appointments, family events, travel, birthdays). |
| `TASK` | `tasks` (`start_at`) | Scheduled work blocks using `start_at` and `estimated_duration_minutes` (default 60 min). |
| `TASK_DEADLINE` | `tasks` (`due_at`) | Emitted when `start_at` is null, or when `due_at` falls on a different local calendar day than `start_at` (prevents duplicate same-day entries). |
| `APPOINTMENT` | `commitments` (`APPOINTMENT`) | Mapped directly from commitments with `commitment_type = APPOINTMENT`. |
| `INTERVIEW` | `commitments` (`INTERVIEW`) | Mapped directly from commitments with `commitment_type = INTERVIEW`. |
| `COMMITMENT` | `commitments` (all other types) | Bills, subscriptions, insurance, renewals, document expiries, warranties, assignments, follow-ups. |

## 2. Independent Personal Calendar Events
Persisted in `calendar_events` with strict validation:
- `title` (1–200 chars), optional `description` (≤ 4000 chars), optional `location` (≤ 200 chars), optional `category` & `color`.
- `starts_at` / `ends_at` stored as UTC ISO-8601 instants, `all_day` flag, and IANA `timezone`.
- Positive duration required for timed events; max duration capped at 366 days.
- Deleting a calendar event publishes `SourceEntityDeletedEvent("CALENDAR_EVENT", id)` so pending reminders are cancelled transactionally without leaving orphans.

## 3. Frontend Calendar Views
Implemented in `apps/desktop/src/features/calendar/CalendarView.tsx` with zero third-party calendar dependencies:
- **Month View:** 6×7 grid respecting `settings.regional.firstDayOfWeek`, today indicator, selected-day highlight, compact category dots, and `+N more` overflow indicator.
- **Week View:** 7-day columns with all-day strip, hourly timeline (`06:00`–`22:00`), and greedy side-by-side overlap layout.
- **Day View:** Chronological list and empty state with prev/next day navigation.
- Clicking Tasks or Commitments opens details with inline **Add Reminder** and direct **Open in Tasks / Commitments** navigation.
