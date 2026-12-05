#!/usr/bin/env bash
set -euo pipefail

echo "=== DayFlow Zero Environment Pre-Flight Check ==="

check_cmd() {
  local name="$1"
  local required="$2"
  shift 2
  if command -v "$1" >/dev/null 2>&1; then
    local out
    if out="$("$@" 2>&1)"; then
      echo "[OK]   $name: $(echo "$out" | head -n 1)"
    else
      echo "[WARN] $name installed but not configured: $(echo "$out" | head -n 1)"
    fi
  elif [[ "$required" == "required" ]]; then
    echo "[MISS] $name (REQUIRED)"
  else
    echo "[OPT]  $name (optional — not installed)"
  fi
}

check_cmd "Java"      required java -version
check_cmd "Maven"     required mvn -version
check_cmd "Node.js"   required node -v
check_cmd "pnpm"      required pnpm -v
check_cmd "Rustc"     required rustc --version
check_cmd "Cargo"     required cargo --version
check_cmd "SQLite3"   optional sqlite3 --version
check_cmd "Tesseract" optional tesseract --version
check_cmd "Ollama"    optional ollama --version
