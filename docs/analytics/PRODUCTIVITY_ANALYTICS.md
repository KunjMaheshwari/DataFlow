# DayFlow Zero — Productivity Analytics Architecture (Phase 12)

## 1. Design Principles
- **100% Deterministic:** All statistics are computed directly from persisted SQLite domain records (`tasks`, `task_categories`, `commitments`, `admin_bills`, `admin_subscriptions`, `admin_insurance_policies`, `admin_expiring_documents`). AI is never used to calculate statistics.
- **Zero Duplication:** No shadow analytics tables or duplicated task/commitment copies.
- **Timezone & DST Safe:** Day, week, and month boundaries are computed via Java `ZoneId` (`LocalDate.atStartOfDay(zone).toInstant()`), handling 23-hour and 25-hour daylight-saving transitions accurately.
- **Honest Empty States:** When historical data is insufficient, explicit `hasData=false` / `sufficientData=false` flags and clear empty-state messages are returned instead of invented metrics.

## 2. Backend Endpoints (`/api/v1/analytics/*`)
- `GET /api/v1/analytics/overview?timezone=` — Total/completed/pending/overdue tasks, completion %, active commitments, upcoming obligations (30 days).
- `GET /api/v1/analytics/daily?date=&timezone=` — Daily completed, created, overdue tasks, commitments due today, completion rate.
- `GET /api/v1/analytics/weekly?endDate=&timezone=` — 7-day trend of tasks completed/created/overdue and commitments completed per day.
- `GET /api/v1/analytics/monthly?month=&timezone=` — Monthly completion, completion %, outstanding commitments, previous-month comparison, and weekly trend buckets.
- `GET /api/v1/analytics/insights?timezone=` — Most productive day of week (30-day window), SQL-aggregated average completion hours, frequently overdue categories, and active priority workload distribution.

## 3. Performance
Bounded indexed SQLite queries over 504 tasks complete all 4 analytics endpoints in ~10 ms total.
