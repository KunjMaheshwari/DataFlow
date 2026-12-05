# ADR-0005: Optional, Strictly Local AI Integration via Ollama

- **Status:** Accepted
- **Date:** 2026-12-05

## Context
Users may want AI assistance (summarizing long notes/PDFs, extracting suggested tasks from documents) without paying for cloud AI APIs or sending private personal data to third-party servers. At the same time, many users have hardware that cannot run local LLMs or prefer no AI at all.

## Decision
1. Integrate optionally with a user-installed local **Ollama** runtime (`http://127.0.0.1:11434` by default) via standard Java 21 `HttpClient`.
2. **Disabled by default:** AI features are strictly opt-in and hidden/gracefully degraded when disabled or when Ollama is not running.
3. **Human-in-the-loop:** AI endpoints only return structured suggestions; they never silently mutate user tasks or notes.
4. **No bundled models:** DayFlow Zero never bundles or redistributes LLM weights, keeping installer size small and avoiding non-OSI model weight license contamination.

## Alternatives Considered
- **Bundling `llama.cpp` + weights inside the installer:** Rejected due to multi-GB downloads, GPU driver/Metal/CUDA matrix complexity, and model license restrictions.
- **Cloud AI APIs (OpenAI/Anthropic/Gemini):** Rejected as a core dependency because it violates Principles 1, 3, and 4 (zero mandatory costs, offline-first, optional local AI).

## Consequences
- **Positive:** 100% privacy-preserving, zero cost, zero bloat for non-AI users, clean license posture.
- **Negative:** Users who want AI must install Ollama and pull a model separately (clearly guided in Settings).
