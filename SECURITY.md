# Security Model — DayFlow Zero

- **Status:** Phase 0 Foundation
- **Security Posture:** Zero-Trust Localhost, Offline-by-Default, Least-Privilege Desktop Shell

---

## 1. Threat Model

Because DayFlow Zero is a local-first desktop application with no cloud backend, its primary threat surface consists of **local and browser-pivoted attacks**:

| Threat ID | Threat Scenario | Impact | Primary Mitigations |
| :--- | :--- | :--- | :--- |
| **T-01** | Malicious website in user's browser sends cross-origin HTTP requests or DNS-rebinding requests to `localhost` backend | Unauthorized read/write/delete of personal tasks, notes, and documents | Ephemeral port, mandatory `X-DayFlow-Token` header, strict `Origin` & `Host` validation, no cookies |
| **T-02** | Another local unprivileged process on a shared multi-user machine connects to the local HTTP port | Unauthorized data access | Loopback-only binding (`127.0.0.1`), per-launch 256-bit CSPRNG token passed via stdin/env (never CLI args), `0600` file permissions on data dir |
| **T-03** | XSS inside the Tauri WebView (e.g., via malicious Markdown or OCR'd document content) | Arbitrary command execution or token exfiltration | Strict CSP (`default-src 'self'`), sanitized Markdown rendering (no raw HTML execution), minimal Tauri capabilities (no shell/fs-all plugins) |
| **T-04** | Command injection via malicious attachment filename passed to Tesseract OCR | Arbitrary OS command execution | Content-addressed vault filenames (`<sha256>`), `ProcessBuilder` with explicit argument arrays (zero shell invocation) |
| **T-05** | Path traversal during attachment upload or backup ZIP restore ("Zip Slip") | Overwriting arbitrary host files | Canonical path verification inside staging/vault root, rejecting `..` and symlink entries in ZIP extraction |
| **T-06** | Silent data exfiltration via Ollama configuration or accidental outbound network calls | Privacy breach | Ollama disabled by default; loopback-only allowlist (`127.0.0.1`, `localhost`, `[::1]`) unless user explicitly overrides with warning; zero telemetry |

---

## 2. Local Backend Communication Security Model

The Tauri desktop shell and Java 21 Spring Boot backend communicate exclusively over loopback HTTP with layered defense-in-depth:

### 2.1 Loopback-Only Binding & Ephemeral Port
- Spring Boot binds strictly to `server.address=127.0.0.1` and `server.port=0` (OS-assigned ephemeral port).
- Binding to `0.0.0.0` or external network interfaces is **prohibited**.

### 2.2 Per-Launch Cryptographic Session Token
- On every app launch, the Tauri Rust host generates a fresh **256-bit CSPRNG token** (64 lowercase hex characters).
- **Secret Delivery:** In production, the token is delivered to the Java child process via **stdin handshake** (never CLI arguments, which are world-readable via `ps aux` / `/proc/<pid>/cmdline`, and avoiding environment variables in production since same-user process inspection can read them). `DAYFLOW_SESSION_TOKEN` environment variable is used only in local `dev` profile.
- **Validation:** Spring Boot's `LocalSecurityFilter` validates `X-DayFlow-Token` using **constant-time comparison** (`MessageDigest.isEqual`) on every request to `/api/v1/**`.
- **No Query-String Tokens:** Tokens are never placed in URL query parameters (prevents leakage into logs or referrer headers). For SSE (`/api/v1/events/stream`), the frontend uses a `fetch`-based streaming reader that sends `X-DayFlow-Token` in the HTTP header.

### 2.3 Anti-DNS-Rebinding & CORS Lockdown
- **Host Header Validation:** Every incoming HTTP request MUST have a `Host` header matching `127.0.0.1:<bound-port>`. Any other `Host` header (e.g., `evil.com:<port>`) is rejected with `403 Forbidden`.
- **Origin Header Validation:** Only Tauri WebView origins (`tauri://localhost`, `https://tauri.localhost`, and `http://127.0.0.1:5173` / `http://localhost:5173` strictly in `dev` profile) are permitted by CORS. Requests with unknown `Origin` headers are rejected with `403 Forbidden`.
- **No Cookies:** The backend sets no cookies, eliminating ambient-credential CSRF.

---

## 3. Tauri Desktop Shell Hardening

- **Minimal Capabilities (Tauri 2):** `src-tauri/capabilities/default.json` grants only the exact permissions required (notifications, file dialog, window controls). Unrestricted filesystem (`fs:allow-all`) and shell execution (`shell:allow-execute`) are **never** exposed to the WebView.
- **Content Security Policy (CSP):** Configured in `tauri.conf.json` to disallow `unsafe-eval`, disallow remote scripts/styles/images, and restrict `connect-src` to `http://127.0.0.1:*` and `ipc: http://ipc.localhost`.
- **Markdown & Document Rendering:** All user-entered Markdown and extracted OCR text is rendered through a strict sanitizer (e.g., `DOMPurify` or AST-based `react-markdown` without `rehype-raw`). Raw HTML/script tags are stripped.

---

## 4. Local Data & File System Security

- **File Permissions:** On POSIX systems (macOS/Linux), `DAYFLOW_DATA_DIR`, `db/`, `vault/`, and `backups/` are created with `0700` directory permissions and `0600` file permissions so other local OS users cannot read workspace data.
- **Content-Addressed Vault & Local Avatars:** Uploaded files are never stored under user-supplied filenames. Attachments are hashed (`SHA-256`) under `vault/<first-2-hex>/<full-sha256>`. Local profile avatars (`vault/avatars/avatar-<uuid>.<ext>`, `0600` permissions) are validated by PNG/JPEG/WebP magic bytes and capped at 2 MB with canonical path-traversal checks; emails and personal profile fields are never logged or transmitted externally.
- **Smart Inbox File Security (`V3`):** All imported PDFs, PNGs, and JPEGs are treated as untrusted input: validated via magic bytes (`%PDF-`, PNG, JPEG), capped at 20 MB and 100 PDF pages, stored atomically under `vault/inbox/originals/<uuid>.<ext>` (`0600` permissions, canonical path-traversal checks), never executed, never transmitted externally, and never logged. Internal `storageReference` paths are omitted from REST responses.
- **Zip Slip Protection:** During backup restore, every ZIP entry's resolved canonical path is verified to remain strictly inside the temporary extraction directory; symlinks and absolute paths are rejected.
- **Encryption at Rest (Scope Note):** Full-disk encryption (FileVault on macOS, BitLocker on Windows, LUKS on Linux) is the primary OS-level defense for v1. Optional SQLCipher/encrypted-backup support is tracked as a post-v1 enhancement to avoid introducing complex native crypto key-management failure modes in v1.

---

## 5. Subprocess & Local AI Guardrails

### 5.1 Tesseract OCR Subprocess
- Invoked via `ProcessBuilder(List.of(tesseractBinaryPath, vaultFilePath, "stdout", "-l", validatedLang))`.
- Language parameter is validated against `^[a-zA-Z0-9_+]+$`.
- Hard execution timeout (default 30s per page) and bounded output buffer (max 10 MB text per document) prevent zip-bomb/image-bomb DoS.

### 5.2 Optional Ollama Integration
- Disabled by default (`ai.enabled = false`).
- Allowed endpoint URLs default strictly to loopback (`127.0.0.1`, `localhost`, `[::1]`).
- AI output is **never** trusted to directly execute mutations; extracted tasks are returned as untrusted JSON suggestions validated against strict schemas and presented for explicit user approval.

---

## 6. Vulnerability Disclosure

## Local Reminders & Native Desktop Notifications (Phase 7)

- All Calendar, Reminder, and Notification Center endpoints require the per-launch `X-DayFlow-Token` loopback session header and use parameterized SQLite queries.
- Native macOS notifications invoke `/usr/bin/osascript` via argument vectors (`on run argv ... -- title body`) with control characters stripped, preventing shell or AppleScript injection.
- Privacy Mode (`settings.notifications.genericNotificationText = true`) masks sensitive task/commitment titles and notes in OS notification banners and Notification Center previews.
- Reminder diagnostics (`/api/v1/reminders/diagnostics`) expose only safe operational counters and permission state — never tokens, file paths, or document contents.

Security issues should be reported privately via the repository's Security Advisories workflow rather than public issue trackers. Never commit secrets, personal databases, or real user documents to the repository.

---

## Personal Admin Privacy & Financial Safety (Phase 9)

- **Tracking-Only Design:** DayFlow Zero never connects to banking APIs, payment gateways, or subscription providers, and never initiates financial transactions.
- **Credential & Card Rejection:** DayFlow Zero never stores bank credentials, CVVs, or UPI PINs; `PersonalAdminService` rejects 13–19 digit card-number-like patterns in `paymentMethod` fields.
- **Sensitive Identifier Protection:** Optional `policyNumber` (insurance) and `documentNumber` (expiring documents) are stored strictly in local SQLite, masked (`****1234`) in list views, and never emitted to logs, error messages, Reminders, Commitments, or Dashboard summaries.

---

## Documents Library Security (Phase 10)

- **Untrusted Input & Signature Validation:** `DocumentVaultAdapter` validates magic bytes (`PDF`, `PNG`, `JPEG`, `WEBP`) and strict UTF-8 plain text (`TXT`), rejecting executables (`MZ`, `ELF`), null bytes, and oversized (>20 MB) uploads.
- **Vault Isolation:** Blobs are stored under `DAYFLOW_DATA_DIR/vault/documents/` with `0700`/`0600` POSIX permissions and canonical path-traversal checks; internal vault paths are never returned to the frontend.
- **Safe Serving & Rendering:** Content responses include `X-Content-Type-Options: nosniff` and require `X-DayFlow-Token`; text previews render safely without HTML/script execution.

---

## Global Search Security & Privacy (Phase 11)

- **Sensitive Field Exclusion:** Policy numbers, serial numbers, document identification numbers, payment methods/references, vault filesystem paths, and raw binary contents are excluded from `search_index` and `search_metadata`.
- **Safe FTS5 Query Construction:** User input is bounded (200 chars), stripped of control characters, and token-quoted so FTS5 operators cannot be injected; all SQL queries are strictly parameterized.
- **Local-Only History:** Recent search queries stay local in SQLite (`search_recent_queries`), are bounded to 15 entries, and can be cleared anytime.

---

## Optional Local AI & Local Workflow Automation Security (Phase 12)

- **Loopback-Only AI Enforcement (SSRF Prevention):** `AiSettings` and `OllamaHttpClient` reject any endpoint outside `127.0.0.1`, `localhost`, or `[::1]` with HTTP `400`. Cloud AI APIs and automatic model downloads are prohibited.
- **Prompt-Injection Defenses & Read-Only AI:** All untrusted inbox, document, and user inputs are sanitized, length-bounded, and framed inside `<UNTRUSTED_USER_DATA>` delimiters; Local AI performs zero autonomous writes and never receives auth tokens, vault paths, or sensitive identifiers (`policyNumber`, `serialNumber`, `documentNumber`, `paymentMethod`).
- **Safe Deterministic Automation:** No JavaScript, shell commands, raw SQL, payments, or file deletion are permitted. All triggers, condition fields/operators, and actions are allowlisted enums; consequential actions require explicit user approval (`PENDING_APPROVAL` → `/approve`), and recursion/duplicate guards prevent uncontrolled chains.

---

## Backup & Recovery Security (Phase 13)

- **ZIP-Slip & Symlink Defense:** `BackupArchiveAdapter` rejects `..`, absolute paths, symlinks, non-allowlisted entry prefixes (only `manifest.json`, `db/dayflow.db`, `vault/**`), and oversized archives (`> 10,000` files or `> 2 GB`).
- **Tamper Detection & Atomic Rollback:** Archive and per-file SHA-256 checksums plus standalone SQLite `PRAGMA integrity_check` and `foreign_key_check` are verified BEFORE touching live data; restoration requires explicit `confirmOverwrite=true` and automatically creates a `PRE_RESTORE` snapshot with rollback on failure.
