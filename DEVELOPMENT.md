# Development Guide — DayFlow Zero

This guide provides reproducible instructions to set up, build, test, and run DayFlow Zero on macOS, Windows, and Linux.

---

## 1. Prerequisites

| Tool | Required Version | Purpose | License |
| :--- | :--- | :--- | :--- |
| **Java (Eclipse Temurin)** | **21 LTS** | Backend runtime & compiler (`--release 21`) | GPLv2+CE |
| **Apache Maven** | 3.9+ | Backend build & dependency management | Apache-2.0 |
| **Node.js** | 22 LTS+ | Frontend build toolchain | MIT |
| **pnpm** | 10+ | Fast, deterministic JS package manager | MIT |
| **Rust & Cargo** | 1.80+ (via `rustup`) | Tauri 2 native desktop host | MIT / Apache-2.0 |
| **Git** | 2.40+ | Version control | GPLv2 |
| **SQLite 3 CLI** *(optional)* | 3.45+ | Local DB inspection & debugging | Public Domain |
| **Tesseract OCR** *(optional)* | 5.x | Local OCR for scanned PDFs & images | Apache-2.0 |
| **Ollama** *(optional)* | Latest | Optional local AI runtime | MIT |

### Platform-Specific Setup

#### macOS (Apple Silicon / Intel)
```bash
# Install Eclipse Temurin 21, Maven, Node, pnpm, and optional Tesseract
brew install --cask temurin@21
brew install maven node pnpm tesseract

# Install/configure Rust toolchain
rustup default stable

# Verify Xcode Command Line Tools (required for Tauri)
xcode-select --install
```

#### Windows (x64)
- Install **Microsoft C++ Build Tools** (Desktop development with C++) and **WebView2** (pre-installed on Windows 11).
- Install **Eclipse Temurin 21**, **Maven**, **Node.js**, **pnpm**, and **Rust (`rustup-init.exe`)**.
- Optional: Install Tesseract via `winget install UB-Mannheim.TesseractOCR`.

#### Linux (Debian / Ubuntu)
```bash
sudo apt update
sudo apt install -y \
  build-essential curl wget file libssl-dev libgtk-3-dev \
  libayatana-appindicator3-dev librsvg2-dev libwebkit2gtk-4.1-dev \
  tesseract-ocr
```
Install Temurin 21 (Adoptium repo), Maven, Node.js, pnpm, and Rust via `rustup`.

---

## 2. Environment Verification

Run the following check from the repository root to verify your environment:

```bash
java -version        # Expect 21.x (Eclipse Temurin recommended)
mvn -version         # Expect 3.9+
node -v              # Expect v22+
pnpm -v              # Expect 10+
rustc --version      # Expect 1.80+ (ensure rustup default is set)
tesseract --version  # Optional; OCR degrades gracefully if absent
ollama --version     # Optional; AI features are disabled by default
```

---

## 3. Repository Structure

```text
.
├── apps/
│   ├── backend/          # Java 21 + Spring Boot 3.4 + Spring JDBC + SQLite + Flyway
│   └── desktop/          # Tauri 2 + React + TypeScript + Vite + Tailwind + shadcn/ui
├── packages/
│   └── contracts/        # OpenAPI 3.1 contract (openapi.yaml)
├── docs/adr/             # Architecture Decision Records
└── scripts/              # Dev convenience scripts
```

---

## 4. Running Locally (Development Mode)

In development, you can run the backend and desktop UI separately for fast hot-reload, or together via `scripts/dev.sh`.

### 4.1 Local Backend (`apps/backend`)
```bash
cd apps/backend

# Set an isolated dev data directory and dev session token
export DAYFLOW_DATA_DIR="$(pwd)/../../.dayflow-dev-data"
export DAYFLOW_SESSION_TOKEN="dev-local-token-change-in-prod-00000000000000000000000000000000"

# Compile and run (binds to 127.0.0.1:18420 in dev profile)
mvn spring-boot:run -Dspring-boot.run.profiles=dev
```

Verify health:
```bash
curl -H "X-DayFlow-Token: $DAYFLOW_SESSION_TOKEN" http://127.0.0.1:18420/api/v1/system/health
```

### 4.2 Desktop Shell (`apps/desktop`)
```bash
cd apps/desktop
pnpm install

# Web UI only (Vite HMR on http://localhost:5173)
pnpm dev

# Full Tauri 2 desktop window (requires Rust toolchain configured)
pnpm tauri dev
```

---

## 5. Testing & Quality Checks

### Backend Tests
```bash
cd apps/backend
mvn test
```

### Frontend Typecheck & Lint
```bash
cd apps/desktop
pnpm typecheck
pnpm build
```

### SQLite Database Inspection
```bash
sqlite3 .dayflow-dev-data/db/dayflow.db ".tables"
sqlite3 .dayflow-dev-data/db/dayflow.db "PRAGMA integrity_check;"
```

---

## 6. Configuration & Environment Variables

| Variable | Default | Description |
| :--- | :--- | :--- |
| `DAYFLOW_DATA_DIR` | OS app-data dir | Root directory for `db/`, `vault/`, `backups/`, `logs/` |
| `DAYFLOW_SESSION_TOKEN` | *(injected by Tauri)* | Per-launch 256-bit hex token for `X-DayFlow-Token` header |
| `DAYFLOW_TESSERACT_PATH` | `tesseract` (PATH lookup) | Explicit path to Tesseract OCR binary |
| `DAYFLOW_OLLAMA_URL` | `http://127.0.0.1:11434` | Local Ollama base URL (only used if AI enabled in settings) |
| `SPRING_PROFILES_ACTIVE` | `prod` | Use `dev` for fixed loopback port `18420` + Vite CORS origin |

---

## 7. Coding Standards

- **Java:** Java 21 language features (records, sealed interfaces, pattern matching); 4-space indentation; strict module package boundaries (no cross-module repository imports).
- **TypeScript / React:** Strict TypeScript (`strict: true`); 2-space indentation; feature-based folder organization; never bypass `src/lib/api/` for backend calls.
- **SQL / Flyway:** Never modify released migrations; always test migrations against a fresh SQLite DB and an upgraded DB.
- **Commits:** Conventional Commits (`feat:`, `fix:`, `docs:`, `arch:`, `chore:`).
