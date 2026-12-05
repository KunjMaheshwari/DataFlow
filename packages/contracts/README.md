# Shared Contracts (`packages/contracts`)

This package holds the canonical machine-readable API contracts shared between `apps/backend` (Java 21 / Spring Boot) and `apps/desktop` (React / TypeScript / Tauri 2).

- `openapi.yaml` — OpenAPI 3.1 specification for the local loopback HTTP/JSON API (`/api/v1/*`).
- Future phases can generate TypeScript API types directly from `openapi.yaml` (`openapi-typescript`) to guarantee zero drift between backend DTOs and frontend clients.
