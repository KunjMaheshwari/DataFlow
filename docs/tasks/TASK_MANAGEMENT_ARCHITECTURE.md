# Task Management Architecture — DayFlow Zero

- **Status:** Implemented (Phase 6)
- **Module:** `com.dayflow.zero.tasks` (`api / application / domain / infrastructure`)
- **Migration:** `V4__tasks_and_commitments.sql`

---

## 1. Domain Model & Lifecycle

- **Task Statuses:** `TODO`, `IN_PROGRESS`, `BLOCKED`, `COMPLETED`, `CANCELLED`.
- **Validated Transitions:** Enforced in `TaskStatus.canTransitionTo(...)`. Reopening a completed task (`COMPLETED → TODO`) **preserves `completed_at`** so completion history is never silently discarded.
- **Priorities:** `LOW`, `MEDIUM`, `HIGH`, `URGENT`.
- **Subtasks & Hierarchy:** Represented via `tasks.parent_task_id` (`ON DELETE RESTRICT`, maximum depth = 3, ancestor-walk cycle prevention). Parent tasks display aggregate `completed/total` progress and require explicit parent completion.
- **Safe Deletion Policy:** Deleting a parent task that still has subtasks is rejected with `409 CONFLICT` so subtasks are never silently destroyed.

---

## 2. Task Dependencies (SQLite DAG)

- Persisted in `task_dependencies(task_id, depends_on_task_id)` with `CHECK (task_id != depends_on_task_id)`.
- `TaskService.addDependency` runs BFS reachability to reject circular dependency graphs (`409 CONFLICT`) and automatically transitions active dependent tasks to `BLOCKED` when a prerequisite is incomplete.
- Completing a prerequisite automatically unblocks dependent tasks whose prerequisites are all `COMPLETED`; reopening a prerequisite re-blocks active dependents.

---

## 3. Recurring Tasks & Timezone Handling

- Persisted in `recurring_task_rules(task_id, frequency, interval_value, timezone, next_occurrence_at, active)`.
- Supports `DAILY`, `WEEKLY`, `MONTHLY`, `YEARLY` with interval `1..365`.
- `RecurrenceFrequency.nextOccurrence` uses `ZonedDateTime` in the configured IANA timezone to handle month-end clamping (e.g., Jan 31 + 1 month → Feb 28/29), leap years, and DST transitions, storing all resulting timestamps in UTC.
- Completing a recurring task **preserves the completed occurrence** and creates a new `TODO` task for the next occurrence, transferring the active recurrence rule to the new occurrence.

---

## 4. Categories, Tags & Smart Inbox Conversion

- User-managed `task_categories` (`ON DELETE SET NULL` on tasks) and `task_tag_definitions` + `task_tags` (`UNIQUE COLLATE NOCASE`).
- Explicit conversion endpoint `POST /api/v1/inbox/{inboxItemId}/convert/task` preserves `source_inbox_item_id` and rejects duplicate active conversions (`409 CONFLICT`).
