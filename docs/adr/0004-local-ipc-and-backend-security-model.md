# ADR-0004: Local-Only HTTP Security Model (Loopback + Ephemeral Port + Per-Launch Token)

- **Status:** Accepted
- **Date:** 2026-12-05

## Context
Running a local HTTP server on `localhost` exposes a desktop application to cross-origin browser requests, DNS rebinding attacks, and unauthorized access from other processes on a shared machine if left unauthenticated or bound to a predictable port.

## Decision
1. Bind Spring Boot strictly to `127.0.0.1` on an OS-assigned ephemeral port (`server.port=0` in production; fixed loopback port `18420` only in `dev` profile).
2. Generate a fresh **256-bit CSPRNG session token** in the Tauri Rust host on every launch and pass it to the Java backend via stdin/private environment (never CLI arguments).
3. Require `X-DayFlow-Token` on every `/api/v1/**` request, validated with constant-time comparison (`MessageDigest.isEqual`).
4. Enforce strict `Host` (`127.0.0.1:<port>`) and `Origin` (Tauri WebView origins only) header validation; never set cookies; never accept tokens in URL query strings.

## Alternatives Considered
- **Unix Domain Sockets / Windows Named Pipes:** Considered, but requires custom HTTP/WebView transport shims across macOS/Linux/Windows. Loopback HTTP with ephemeral port + 256-bit header token + Host/Origin validation provides strong security with standard WebView `fetch` compatibility.
- **Unauthenticated Fixed Localhost Port:** Rejected due to severe browser CSRF and DNS-rebinding risk.

## Consequences
- **Positive:** Defense-in-depth against browser-pivoted and local attacks while keeping standard HTTP/JSON + OpenAPI tooling.
- **Negative:** Frontend must fetch `{ baseUrl, token }` from Tauri IPC at startup and use a `fetch`-based SSE reader (instead of browser `EventSource`) so the token stays in headers.
