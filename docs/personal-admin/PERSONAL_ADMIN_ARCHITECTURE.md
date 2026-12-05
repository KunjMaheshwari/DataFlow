# DayFlow Zero — Personal Admin & Financial Obligations Architecture

**Module:** `com.dayflow.zero.personaladmin`  
**Schema Migration:** `V6__personal_admin.sql`  
**Principle:** Local-first personal financial organization (manual payment tracking only — never bank sync, never money movement, never AI financial advice).

## 1. Module Boundaries
- Layered strictly into `domain`, `infrastructure`, `application`, and `api` (enforced by `ModuleBoundaryArchTest` — 13/13 ArchUnit rules).
- Depends on `common`, `system` (`SettingsService` for regional timezone), and `reminders` (`ReminderService` for financial deadline alerts).
- Acyclic module graph preserved: `common` ← `system`, `reminders` ← `personaladmin`.

## 2. Core Workflows
1. **Financial Obligations:** One-time and recurring (`WEEKLY`, `MONTHLY`, `QUARTERLY`, `HALF_YEARLY`, `YEARLY`) obligations with fixed or variable amounts, explicit ISO-4217 currency, provider/payee metadata, and configurable lead-day reminders (`reminderDaysBefore`, `remindIfOverdue`).
2. **Append-Only Payment Tracking:**
   - Every payment appends an immutable `payment_records` row (`RECORDED`) using exact `BigDecimal` arithmetic.
   - Partial payments transition the obligation to `PARTIALLY_PAID` and recompute `totalPaid` and `remainingBalance`.
   - Duplicate submissions with the same `(obligation_id, idempotency_key)` are rejected (`409 CONFLICT`).
   - Full payment transitions the obligation to `PAID`, cancels pending reminders for that cycle via `SourceEntityDeletedEvent`, and deterministically generates the next recurring obligation guarded by a unique `(recurrence_group_id, due_date)` index.
   - Corrections never overwrite history: `POST /api/v1/personal-admin/payments/{id}/correct` marks the original row `REVERSED`, inserts a `CORRECTION` row referencing `corrects_payment_id`, and recomputes obligation balances.
3. **Subscription Management:** Tracks recurring services, next billing/renewal dates, auto-renewal status, monthly & annualized estimates per currency, forgotten-subscription flagging (`≥ 90 days` since last review), and local cancellation (stops future renewal reminders).
4. **Security & Privacy:** Never stores banking passwords, PINs, CVVs, or card numbers; never logs sensitive transaction references or payment amounts; all APIs require `X-DayFlow-Token` loopback authentication.
