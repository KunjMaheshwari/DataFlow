# Personal Commitment Engine — DayFlow Zero

- **Status:** Implemented (Phase 6)
- **Module:** `com.dayflow.zero.commitments` (`api / application / domain / infrastructure`)
- **Migration:** `V4__tasks_and_commitments.sql`

---

## 1. Distinction from Tasks

Tasks represent actionable work steps; **Commitments** represent obligations, deadlines, bills, renewals, appointments, interviews, and expiries tracked independently of ordinary task lists. A commitment may optionally reference an `associated_task_id` (e.g., an Interview commitment linked to a preparation task) and/or a `source_inbox_item_id`.

---

## 2. Extensible Types & Derived Status Consistency

- **Commitment Types:** `BILL_PAYMENT`, `SUBSCRIPTION`, `INSURANCE`, `RENEWAL`, `APPOINTMENT`, `INTERVIEW`, `FOLLOW_UP`, `DOCUMENT_EXPIRY`, `WARRANTY`, `ASSIGNMENT`, `OTHER`.
- **Persisted vs. Derived Statuses:**
  - Persisted in SQLite: `UPCOMING`, `COMPLETED`, `CANCELLED`, `ARCHIVED`.
  - Derived dynamically from `due_at` vs. `Clock.instant()` on read: `DUE` (within 24 hours of `due_at`) and `OVERDUE` (`due_at < now`). This guarantees status data never goes stale.

---

## 3. Financial Metadata & Smart Inbox Conversion

- Optional `amount` (`>= 0`) and 3-letter ISO-4217 `currency` are stored and displayed only when applicable (zero payment processing or external bank integration).
- Explicit transactional conversion `POST /api/v1/inbox/{inboxItemId}/convert/commitment` creates a commitment linked to `source_inbox_item_id`, optionally creates an associated task in the same transaction (`createAssociatedTask: true`), and rejects duplicate conversions (`409 CONFLICT`).
- Module dependency graph remains strictly acyclic: `common` ← `inbox` ← `tasks` ← `commitments`.
