# DayFlow Zero — Local Workflow Automation Architecture (Phase 12)

## 1. Design Principles
- **100% Local & Deterministic:** No cloud workflow engines, no third-party automation APIs, no arbitrary JavaScript, no shell execution, and no raw SQL execution.
- **Strict Allowlists:** Every trigger, condition field, condition operator, and action type is validated against compile-time enums (`AutomationModels`).
- **Safety First:** Recursion guards (`ThreadLocal` active execution ID), persisted idempotency keys (`automation_idempotency_keys`), bounded per-event evaluation (`MAX_RULES_PER_TRIGGER_EVENT = 20`), explicit approval gates for consequential actions, and full execution logging (`automation_executions`).

## 2. Supported Triggers (10)
`TASK_CREATED`, `TASK_COMPLETED`, `TASK_OVERDUE`, `COMMITMENT_CREATED`, `COMMITMENT_APPROACHING_DEADLINE`, `COMMITMENT_OVERDUE`, `DOCUMENT_ADDED`, `INBOX_ITEM_READY_FOR_REVIEW`, `REMINDER_DELIVERED`, `DAILY_SCHEDULED`.

## 3. Supported Condition Fields & Operators
- **Fields (9):** `TASK_PRIORITY`, `TASK_STATUS`, `COMMITMENT_TYPE`, `COMMITMENT_STATUS`, `DUE_DATE_WITHIN_DAYS`, `CATEGORY`, `TAGS`, `DOCUMENT_CATEGORY`, `INBOX_PROCESSING_STATUS`.
- **Operators (6):** `EQUALS`, `NOT_EQUALS`, `CONTAINS`, `IN`, `LTE`, `GTE`.

## 4. Supported Safe Actions (8)
- `CREATE_TASK` — Creates a validated task via `TaskService` (supports `{{title}}` interpolation).
- `UPDATE_TASK` — Updates title/description on a task.
- `CHANGE_TASK_PRIORITY` — Changes priority on a task.
- `ADD_TAG` — Adds a tag to a task (creating the tag if needed).
- `CREATE_COMMITMENT` *(consequential — requires explicit approval on automatic runs)* — Creates a commitment via `CommitmentService`.
- `CREATE_REMINDER` — Schedules a local reminder via `ReminderService`.
- `ARCHIVE_INBOX_ITEM` *(consequential — requires explicit approval on automatic runs)* — Archives a Smart Inbox item via `InboxService`.
- `CREATE_IN_APP_NOTIFICATION` — Queues an in-app notification via the existing `ReminderService` (no second scheduler).

## 5. Database Tables (`V9__local_automation.sql`)
- `automation_rules`
- `automation_executions`
- `automation_idempotency_keys`
