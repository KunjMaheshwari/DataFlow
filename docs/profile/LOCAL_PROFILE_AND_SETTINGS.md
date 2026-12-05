# Local Profile & Persistent Application Settings — DayFlow Zero

- **Status:** Implemented (Phase 4)
- **Modules:** `com.dayflow.zero.profile` (new) + `com.dayflow.zero.system` (extended)
- **Migration:** `V2__local_profile.sql`

---

## 1. Local-First Privacy Guarantees

DayFlow Zero maintains a **single local personal workspace profile** — never multi-user authentication, cloud accounts, or telemetry:
- No registration, login, password, or remote sync.
- Optional email is stored strictly in local SQLite (`local_profile.email`) and is never logged or transmitted externally.
- Profile avatars are stored strictly in `${DAYFLOW_DATA_DIR}/vault/avatars/` (`0700` dir, `0600` file), validated by PNG/JPEG/WebP magic bytes and a 2 MB size cap, using server-generated UUID filenames (`avatar-<uuid>.<ext>`) with canonical path-traversal protection.

---

## 2. Database Model

- **`local_profile`** (`V2__local_profile.sql`): Single-row table enforced by `singleton_guard INTEGER NOT NULL DEFAULT 1 UNIQUE CHECK (singleton_guard = 1)`. Auto-initialized on first `GET /api/v1/profile` with `display_name = "Local User"` and a valid IANA timezone.
- **`app_settings`** (`V1__init_schema.sql`, reused): Persists structured JSON payloads under versionable category keys:
  - `settings.appearance`
  - `settings.regional`
  - `settings.general`
  - `settings.notifications`
  - `settings.productivity`

---

## 3. Settings Categories, Defaults & Validation

| Category | Fields & Defaults | Validation Rules |
| :--- | :--- | :--- |
| **`appearance`** | `theme: "system"`, `accentColor: "cobalt"`, `density: "comfortable"`, `sidebarCollapsed: false` | `theme` ∈ `{light,dark,system}`, `accentColor` ∈ `{cobalt,emerald,violet,amber,rose,slate}`, `density` ∈ `{comfortable,compact}` |
| **`regional`** | `timezone: "UTC"`, `dateFormat: "MMM D, YYYY"`, `timeFormat: "12h"`, `firstDayOfWeek: "monday"`, `language: "en"` | Valid IANA `ZoneId`; allowlisted date/time/day/language enums. Stored timestamps always remain UTC. |
| **`general`** | `confirmBeforeDelete: true`, `showOnboarding: true`, `defaultLandingPage: "home"` | `defaultLandingPage` ∈ `{home,inbox,tasks,commitments,calendar,planner}`. OS launch-at-startup & tray minimize are deferred to Phase 6 native tray integration. |
| **`notifications`** | `enabled: true`, `soundEnabled: true`, `reminderNotifications: true`, `upcomingCommitmentNotifications: true`, `defaultReminderLeadMinutes: 15` | `defaultReminderLeadMinutes` ∈ `[0, 1440]`. Configuration only; delivery arrives in Phase 6/7. |
| **`productivity`** | `defaultTaskDurationMinutes: 30`, `workingStartTime: "09:00"`, `workingEndTime: "17:00"`, `workingDays: ["mon".."fri"]`, `dailyPlanningDurationMinutes: 15`, `defaultTaskPriority: "medium"` | Task duration `5..480`, planning `5..120`, `HH:mm` format, `workingEndTime > workingStartTime`, non-empty valid weekday set, priority ∈ `{low,medium,high,urgent}`. |

Unknown fields and invalid types are strictly rejected (`400 VALIDATION_ERROR`, RFC 9457 `application/problem+json`).

---

## 4. API Endpoints & Reset Semantics

All endpoints require `X-DayFlow-Token` and loopback security enforcement:
- `GET /api/v1/profile` — Fetch (or auto-create) the singleton local profile.
- `PATCH /api/v1/profile` — Update display name, optional email, preferred language, or timezone.
- `POST /api/v1/profile/avatar` — Upload PNG/JPEG/WebP avatar (`multipart/form-data`, max 2 MB).
- `GET /api/v1/profile/avatar` — Stream raw avatar bytes (`Cache-Control: no-store`).
- `DELETE /api/v1/profile/avatar` — Delete avatar file from vault and clear profile reference.
- `GET /api/v1/settings` — Fetch all 5 categories merged with safe defaults.
- `GET /api/v1/settings/{category}` — Fetch one category.
- `PATCH /api/v1/settings/{category}` — Merge, validate, and persist partial updates to one category.
- `POST /api/v1/settings/reset` — Accepts `{}` (resets all 5 `settings.*` keys) or `{"category": "<slug>"}` (resets only that category). **Never modifies or deletes `local_profile`.**

---

## 5. Theme & Settings Initialization Flow

1. `ThemeProvider` reads a lightweight startup cache (`dayflow.theme.preference`) to avoid a flash of the wrong theme before the backend starts.
2. Once `BackendProvider` verifies `GET /api/v1/system/health`, `SettingsProvider` fetches `GET /api/v1/profile` and `GET /api/v1/settings` from SQLite.
3. SQLite settings act as the single source of truth: `SettingsProvider` reconciles `data-theme`, `data-accent`, `data-density`, and sidebar collapse state immediately.
4. Any subsequent theme or sidebar change persists directly to SQLite via `PATCH /api/v1/settings/appearance`.
