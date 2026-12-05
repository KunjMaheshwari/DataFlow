# DayFlow Zero — Financial Data Model (`V6__personal_admin.sql`)

All monetary values are stored as exact decimal `TEXT` strings (Java `BigDecimal` scale 2, `RoundingMode.HALF_UP`) to eliminate IEEE-754 floating-point drift. Every monetary row stores an explicit 3-letter ISO-4217 `currency`; overview totals are grouped by currency and never silently mixed.

## Tables

1. **`financial_obligations`**
   - Primary key: `id` (UUID TEXT).
   - Recurrence identity: `recurrence_group_id` + `due_date` protected by partial unique index `idx_obligations_unique_occurrence` (`WHERE archived_at IS NULL AND status != 'CANCELLED'`) to prevent duplicate recurrence generation.
   - Persisted statuses: `UNPAID`, `PARTIALLY_PAID`, `PAID`, `CANCELLED`.
   - Derived status: `OVERDUE` when `status IN ('UNPAID', 'PARTIALLY_PAID')` and `due_date < today` (in user timezone).
   - Indexed on `(status, due_date)`, `(category)`, and `(currency)`.

2. **`payment_records`**
   - Foreign key: `obligation_id REFERENCES financial_obligations(id) ON DELETE RESTRICT`.
   - Self-reference for auditable corrections: `corrects_payment_id REFERENCES payment_records(id) ON DELETE RESTRICT`.
   - Record statuses: `RECORDED`, `REVERSED`, `CORRECTION`.
   - Idempotency: partial unique index `idx_payments_idempotency ON payment_records(obligation_id, idempotency_key) WHERE idempotency_key IS NOT NULL`.

3. **`subscriptions`**
   - Persisted statuses: `ACTIVE`, `CANCELLED`, `ARCHIVED`.
   - Billing cycles: `WEEKLY`, `MONTHLY`, `QUARTERLY`, `HALF_YEARLY`, `YEARLY`.
   - Derived fields: `estimatedMonthlyAmount`, `estimatedAnnualAmount`, and `potentiallyForgotten` (`≥ 90` days since `last_reviewed_at` or `created_at`).
   - Indexed on `(status, next_billing_date)` and `(currency)`.
