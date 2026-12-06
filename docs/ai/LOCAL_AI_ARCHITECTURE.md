# DayFlow Zero — Optional Local AI Architecture (Phase 12)

## 1. Design Principles
- **100% Optional & Disabled by Default:** `settings.ai.enabled = false`, `provider = "none"`.
- **Zero Cloud Dependencies:** Only local loopback Ollama endpoints (`127.0.0.1`, `localhost`, `::1`) are accepted. External cloud AI endpoints are rejected with HTTP `400`.
- **No Automatic Model Downloads:** DayFlow Zero never downloads models silently. Users who want Optional Local AI install Ollama and pull a model manually outside the app.
- **Read-Only Suggestions Only:** Local AI never executes autonomous writes, shell commands, arbitrary filesystem reads, or arbitrary SQL queries.

## 2. Backend Module Structure (`com.dayflow.zero.ai`)
- `domain/AiModels.java` — Pure DTOs, untrusted-data boundary framing (`<UNTRUSTED_USER_DATA>`), control-character stripping, and length bounds (`12,000` chars context, `500` chars question, `16,000` chars output).
- `provider/AiProvider.java` — Provider abstraction.
- `provider/NoAiProvider.java` — Default provider; performs zero network calls.
- `provider/OllamaAiProvider.java` — Local Ollama provider.
- `infrastructure/OllamaHttpClient.java` — Java 21 `HttpClient` adapter with strict loopback host validation, configurable timeout (`2–120s`), `CompletableFuture` cancellation registry (`POST /api/v1/ai/cancel/{requestId}`), and bounded request/response sizes.
- `application/LocalAiService.java` — Scoped read-only orchestration for Inbox Assistance, Document Intelligence, Natural-Language Q&A, and Planning Assistance.
- `api/LocalAiController.java` — Authenticated loopback REST endpoints under `/api/v1/ai/*`.

## 3. Optional Local Ollama Setup (User-Initiated)
> **Note:** Installing Ollama and downloading a model is completely optional. DayFlow Zero remains 100% functional offline without Ollama.

1. Install Ollama locally from https://ollama.com.
2. Pull a local model manually in your terminal (for example: `ollama pull llama3.2`).
3. Ensure Ollama is running locally on `http://127.0.0.1:11434`.
4. Open **Settings → Local AI** in DayFlow Zero, click **Test Connection**, select your installed model, enable **Optional Local AI**, and click **Save AI Settings**.

## 4. Security Controls
- Prompt-injection framing around all document/inbox/user content (`<UNTRUSTED_USER_DATA>` with tag escaping).
- Strict JSON parsing with graceful fallback on malformed model output.
- Sensitive identifiers (`policyNumber`, `serialNumber`, `documentNumber`, `paymentMethod`, vault filesystem paths, `X-DayFlow-Token`) are never passed to the model.
- Request timeouts and explicit cancellation prevent hung UI states.
