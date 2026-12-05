# DayFlow Zero — Personal Admin API Reference

All endpoints require the `X-DayFlow-Token` loopback session header and return RFC 9457 error responses on validation or conflict errors.

## Overview
- `GET /api/v1/personal-admin/overview` — Financial overview (counts, completion rate, per-currency totals, category breakdown, upcoming 30-day & overdue deadlines).
- `GET /api/v1/personal-admin/subscriptions/summary` — Active/cancelled/upcoming/forgotten subscription counts and per-currency monthly & annualized estimates.

## Financial Obligations
- `POST /api/v1/personal-admin/obligations` — Create obligation (schedules lead-day & overdue reminders).
- `GET /api/v1/personal-admin/obligations?category=&status=&currency=&includeArchived=&limit=` — List obligations.
- `GET /api/v1/personal-admin/obligations/upcoming?days=30` — Upcoming unpaid/partially-paid obligations.
- `GET /api/v1/personal-admin/obligations/overdue` — Overdue obligations.
- `GET /api/v1/personal-admin/obligations/{id}` — Obligation details with append-only payment history.
- `PATCH /api/v1/personal-admin/obligations/{id}` — Update obligation (rejects currency change once payments exist).
- `POST /api/v1/personal-admin/obligations/{id}/archive` — Archive obligation and cancel pending reminders.

## Payment Tracking
- `POST /api/v1/personal-admin/obligations/{id}/payments` — Record full or partial payment (`idempotencyKey` prevents duplicates; full payment cancels cycle reminders and generates next recurrence).
- `GET /api/v1/personal-admin/payments?obligationId=&limit=` — Chronological payment ledger.
- `GET /api/v1/personal-admin/payments/{id}` — Retrieve single payment record.
- `POST /api/v1/personal-admin/payments/{id}/correct` — Auditable correction (marks original `REVERSED`, appends `CORRECTION`, recomputes obligation balance).

## Subscriptions
- `POST /api/v1/personal-admin/subscriptions` — Add recurring subscription (schedules 3-day renewal reminder).
- `GET /api/v1/personal-admin/subscriptions?status=&includeArchived=&limit=` — List subscriptions.
- `GET /api/v1/personal-admin/subscriptions/upcoming-renewals?days=30` — Active subscriptions renewing within N days.
- `PATCH /api/v1/personal-admin/subscriptions/{id}` — Edit subscription.
- `POST /api/v1/personal-admin/subscriptions/{id}/cancel` — Cancel subscription locally and cancel future renewal reminders.
- `POST /api/v1/personal-admin/subscriptions/{id}/archive` — Archive subscription.
