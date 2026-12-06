# Personal Admin & Financial Obligations Architecture (Phase 9)

**Module:** `com.dayflow.zero.personaladmin`  
**Migration:** `V6__personal_admin.sql`  
**OpenAPI Base:** `/api/v1/personal-admin/*`

---

## 1. Module Boundaries & Dependencies

The Personal Admin module is implemented as a self-contained vertical slice in `com.dayflow.zero.personaladmin`:

- `domain`: Pure, framework-independent models (`PersonalAdminModels`), `BillingFrequency`, and `CurrencyRules`.
- `infrastructure`: `PersonalAdminRepository` using parameterized Spring `JdbcTemplate` queries, allowlisted sort columns, and bounded pagination.
- `application`: `PersonalAdminService` orchestrating validation, transactional payment history, recurrence advancement, and idempotent cross-module synchronization.
- `api`: `PersonalAdminController` exposing REST endpoints under `/api/v1/personal-admin`.

### Dependency Direction (Enforced by ArchUnit)
- `personaladmin` depends only on application-layer interfaces of `commitments`, `reminders`, `system`, and domain/common utilities (`tasks.domain.RecurrenceFrequency`, `common`).
- `dashboard` depends on `personaladmin.application.PersonalAdminService` for its read-only `PersonalAdminSnapshot`.
- `personaladmin` never accesses another module's `infrastructure` package, and no external module accesses `personaladmin.infrastructure`.

---

## 2. Database Design (`V6__personal_admin.sql`)

Six tables store local administrative obligations without duplicating `commitments`, `reminders`, or `attachments`:

| Table | Purpose | Key Links / Indexes |
| :--- | :--- | :--- |
| `admin_bills` | Recurring/one-off bills (`amount_minor`, `currency`, `billing_frequency`, `due_date`, `status`) | `linked_commitment_id -> commitments(id)`, `linked_reminder_id -> reminders(id)`, `attachment_id -> attachments(id)`; `idx_admin_bills_due_status` |
| `admin_bill_payments` | Immutable local payment history (`payment_date`, `amount_paid_minor`, `reference_id`) | `bill_id -> admin_bills(id) ON DELETE CASCADE`; `idx_admin_bill_payments_bill_date` |
| `admin_subscriptions` | Subscriptions (`cost_minor`, `currency`, `billing_frequency`, `next_renewal_date`, `auto_renew`) | `linked_commitment_id`, `linked_reminder_id`; `idx_admin_subscriptions_status_renewal` |
| `admin_insurance_policies` | Insurance policies (`coverage_type`, `premium_minor`, `start_date`, `expiration_date`) | `linked_commitment_id`, `linked_reminder_id`, `attachment_id`; `idx_admin_insurance_expiration` |
| `admin_warranties` | Product warranties (`purchase_date`, `warranty_start_date`, `warranty_expiration_date`) | `linked_reminder_id`, `attachment_id`; `idx_admin_warranties_expiration` |
| `admin_expiring_documents` | Expiring IDs/documents (`document_category`, `issue_date`, `expiration_date`) | `linked_reminder_id`, `attachment_id`; `idx_admin_documents_expiration` |

All primary records support soft archival (`archived_at`) so linked commitments/reminders can be cleanly cancelled when a record is removed.

---

## 3. Bill Lifecycle & Derived Status

Persisted bill status is restricted to `UPCOMING`, `PAID`, or `CANCELLED`.  
Read models derive `effectiveStatus` deterministically from the injectable UTC `Clock` in the user's configured IANA timezone:
- `PAID` / `CANCELLED` → preserved directly.
- `UPCOMING` with `dueDate < today` → **`OVERDUE`**.
- `UPCOMING` with `0 <= daysUntilDue <= 3` → **`DUE`**.
- `UPCOMING` with `daysUntilDue > 3` → **`UPCOMING`**.

---

## 4. Payment History & Recurrence

- Recording a payment (`POST /api/v1/personal-admin/bills/{id}/payments`) is strictly a local tracking operation. It never initiates payments or stores card/banking secrets.
- Inside a single database transaction:
  1. Inserts a row into `admin_bill_payments`.
  2. When `advanceToNextCycle` is `true` (default), advances `dueDate` via `BillingFrequency.nextDate(...)` and keeps `status = UPCOMING` while updating the linked commitment & reminder in place.
  3. When `advanceToNextCycle` is `false`, marks the bill `PAID`, completes its linked commitment, and cancels future reminders.
- **Recurrence Delegation:** `BillingFrequency` (`WEEKLY`, `MONTHLY`, `QUARTERLY`, `HALF_YEARLY`, `YEARLY`, `CUSTOM`) delegates directly to Phase 6's `RecurrenceFrequency.nextOccurrence(...)` using local noon (`12:00`) anchors to handle DST transitions, month-end clamping (`Jan 31 -> Feb 28/29`), and leap years.

---

## 5. Currency & Financial Calculation Rules

- **Integer Minor Units:** All monetary values (`amountMinor`, `costMinor`, `premiumMinor`, `purchasePriceMinor`) are stored and computed as 64-bit integers (`INTEGER`) in minor units (e.g., INR paise, USD cents, JPY yen). Floating-point arithmetic is never used.
- **ISO 4217 Validation:** Currency codes are validated via `java.util.Currency` (`CurrencyRules.validateRequiredCurrency`), defaulting to the user's regional currency (`Asia/Kolkata` / `hi` → `INR`, `Europe/London` → `GBP`, `Asia/Tokyo` → `JPY`, `Europe/*` → `EUR`, otherwise `USD`) while allowing explicit selection.
- **No Silent FX Conversion:** Different currencies are never combined into a single total. `subscriptionCostSummaries` returns one `CurrencyCostSummary` per currency.
- **Monthly & Annual Equivalents (BigDecimal `HALF_UP`):**
  - `MONTHLY`: monthly = `amount`, annual = `amount * 12`
  - `QUARTERLY`: monthly = `amount / 3`, annual = `amount * 4`
  - `HALF_YEARLY`: monthly = `amount / 6`, annual = `amount * 2`
  - `YEARLY`: monthly = `amount / 12`, annual = `amount`
  - `WEEKLY`: monthly = `(amount * 52) / 12`, annual = `amount * 52`
  - `CUSTOM` (`N` days): monthly = `(amount * 365) / (N * 12)`, annual = `(amount * 365) / N`

---

## 6. Commitment, Reminder, and Dashboard Integration

- **Commitments:** Bills (`BILL_PAYMENT`), Subscriptions (`SUBSCRIPTION`), and Insurance Policies (`INSURANCE`) maintain a 1:1 `linked_commitment_id`. Updates mutate the existing commitment idempotently rather than creating duplicates.
- **Reminders:** All 5 obligation types synchronize idempotently with `ReminderService` via `linked_reminder_id` (respecting `NotificationSettings.enabled()`), updating scheduled times on edits and cancelling reminders on cancellation or deletion.
- **Dashboard:** `DashboardService.getOverview` delegates to `PersonalAdminService.getOverview` inside its isolated `personalAdmin` section so `HomeDashboard` surfaces upcoming obligations and counts without duplicating queries.

---

## 7. Security, Privacy & Error Handling

- **No Financial Secrets:** Rejects card-number-like patterns (13–19 digits) in `paymentMethod` (`HTTP 400` RFC 9457). Never stores bank credentials, CVVs, or UPI PINs.
- **Protected Identifiers:** Optional `policyNumber` and `documentNumber` are masked (`****1234`) in list/overview projections, never written to application logs, and never placed in Commitments, Reminders, Dashboard summaries, or error messages.
- **RFC 9457 Errors & Correlation IDs:** All validation, conflict, and not-found errors return `application/problem+json` via `GlobalExceptionHandler` with `X-Request-Id`.
