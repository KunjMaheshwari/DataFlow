# DayFlow Zero — Intelligent Reminder Engine Architecture

**Module:** `com.dayflow.zero.reminders`  
**Schema Migration:** `V5__calendar_and_reminders.sql` (`reminders`, `notifications`)  
**Principle:** Local-first, offline-first persistent scheduling with zero cloud push services or distributed brokers.

## 1. Module Boundaries & Acyclic Lifecycle Events
- `com.dayflow.zero.reminders` depends on `common`, `system`, `tasks`, `commitments`, and `calendar` for read/validation operations.
- Cross-module deletion cleanup and opt-in auto-reminder creation use lightweight `DomainEntityEvents` (`SourceEntityDeletedEvent`, `SourceEntityCreatedEvent`) in `common`, preserving a 100% acyclic ArchUnit-enforced dependency graph.

## 2. Reminder Lifecycle & Statuses
- **Persisted Statuses:** `SCHEDULED`, `PROCESSING`, `DELIVERED`, `DISMISSED`, `SNOOZED`, `FAILED`, `CANCELLED`.
- **Derived Status:** `DUE` (computed dynamically when `SCHEDULED` with `scheduled_at <= now` or `SNOOZED` with `snoozed_until <= now`).
- **Dismissal Guarantee:** Dismissing a reminder marks only the reminder `DISMISSED` and never completes or modifies its source task or commitment.

## 3. Scheduler Reliability & Delivery Pipeline
1. **Bounded Indexed Polling (`ReminderScheduler`):** Runs on a single-flight `AtomicBoolean` guard (15s poll interval in production; injectable `Clock` and `dayflow.reminders.scheduler.enabled=false` in tests).
2. **Atomic Transactional Claim (`ReminderRepository.claimDueBatch`):** Short SQLite transaction transitions up to 20 due `SCHEDULED`/`SNOOZED` reminders to `PROCESSING` with `claimed_at = now`.
3. **Non-Transactional Adapter Dispatch (`ReminderDeliveryService`):** Invokes `NotificationAdapter` **outside** any DB transaction so SQLite locks are never held during OS notification calls.
4. **Outcome Persistence & Retry Backoff:**
   - On success: marks `DELIVERED`, inserts into `notifications` (respecting `genericNotificationText` privacy mode), prunes old notifications beyond retention (200), and schedules the next deterministic recurring occurrence if `repeat_active = 1` (reusing Phase 6 `RecurrenceFrequency` with month-end clamping, leap-year safety, and DST wall-clock preservation).
   - On failure: increments `attempts`, schedules exponential backoff retry (`1m`, `5m`, `15m`) via `SNOOZED`, and transitions to `FAILED` once `attempts >= max_attempts` (3).
5. **Startup Recovery & Missed-Reminder Policy (`ReminderRecoveryService`):**
   - Resets any stale `PROCESSING` claims left by an unclean shutdown.
   - Applies user-configured `missedReminderPolicy` (`deliver_within_grace`, `deliver_all`, `mark_missed`) and `missedReminderGraceMinutes` (default `60`) so restarting after a long shutdown never floods the user.

## 4. Native Desktop Notifications & Graceful Fallback
- **Tauri Shell (`apps/desktop/src-tauri/src/notifications.rs`):** Platform-abstracted `DesktopNotificationManager` invoking `/usr/bin/osascript` via `argv` on macOS (preventing AppleScript injection), `notify-send` on Linux, with zero cloud dependencies.
- **Permission Denial Fallback:** When permission is `denied`, `send_native_notification` returns `{ delivered: false, permission: "denied" }` without crashing or prompting repeatedly; reminders continue delivering to the in-app Notification Center and toast feedback.

## 5. Timezone & Schedule Semantics
- `FIXED_INSTANT`: exact UTC instant.
- `WALL_CLOCK`: preserves local wall-clock hour across IANA timezone DST transitions (`ZonedDateTime.plusDays/Weeks/Months/Years`).
- `DATE_ONLY`: deadline date anchored to the user's configured regional timezone.
