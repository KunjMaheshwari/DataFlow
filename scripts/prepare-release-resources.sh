#!/usr/bin/env bash
set -euo pipefail

# DayFlow Zero — Production Release Resource Staging Script (macOS & Linux)
# Builds the Spring Boot backend JAR and a minimal Java 21 runtime via jlink,
# staging them under apps/desktop/src-tauri/resources/ for Tauri bundling.

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
BACKEND_DIR="$ROOT_DIR/apps/backend"
RESOURCES_DIR="$ROOT_DIR/apps/desktop/src-tauri/resources"
JRE_OUT="$RESOURCES_DIR/jre"
BACKEND_OUT="$RESOURCES_DIR/backend"

# Resolve JAVA_HOME (prefer explicit JAVA_HOME, then macOS Homebrew OpenJDK 21 / Temurin 21)
if [[ -z "${JAVA_HOME:-}" ]]; then
  if [[ -x "/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home/bin/jlink" ]]; then
    export JAVA_HOME="/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home"
  elif [[ -x "/usr/local/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home/bin/jlink" ]]; then
    export JAVA_HOME="/usr/local/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home"
  elif [[ -x "/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home/bin/jlink" ]]; then
    export JAVA_HOME="/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home"
  elif command -v java >/dev/null 2>&1; then
    export JAVA_HOME="$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")"
  else
    echo "ERROR: Java 21 JDK (with jlink) not found. Set JAVA_HOME to an OpenJDK/Temurin 21 JDK." >&2
    exit 1
  fi
fi

JLINK_BIN="$JAVA_HOME/bin/jlink"
if [[ ! -x "$JLINK_BIN" ]]; then
  echo "ERROR: jlink not found at $JLINK_BIN. Ensure JAVA_HOME points to a Java 21 JDK." >&2
  exit 1
fi

echo "==> Using JAVA_HOME=$JAVA_HOME"
"$JAVA_HOME/bin/java" -version

echo "==> 1. Building Spring Boot backend JAR..."
mvn -f "$BACKEND_DIR/pom.xml" clean package -DskipTests

JAR_SRC="$(ls "$BACKEND_DIR"/target/dayflow-zero-backend-*.jar | grep -v '\.original$' | head -n 1)"
if [[ ! -f "$JAR_SRC" ]]; then
  echo "ERROR: Backend executable JAR not found in $BACKEND_DIR/target" >&2
  exit 1
fi

echo "==> 2. Staging backend JAR -> $BACKEND_OUT/dayflow-zero-backend.jar"
rm -rf "$RESOURCES_DIR"
mkdir -p "$BACKEND_OUT"
cp "$JAR_SRC" "$BACKEND_OUT/dayflow-zero-backend.jar"

echo "==> 3. Creating minimal Java 21 runtime via jlink -> $JRE_OUT"
JAVA_MODULES="java.base,java.compiler,java.desktop,java.instrument,java.logging,java.management,java.naming,java.net.http,java.prefs,java.rmi,java.scripting,java.security.jgss,java.security.sasl,java.sql,java.transaction.xa,java.xml,jdk.crypto.ec,jdk.unsupported,jdk.zipfs"

"$JLINK_BIN" \
  --add-modules "$JAVA_MODULES" \
  --strip-debug \
  --no-man-pages \
  --no-header-files \
  --compress=zip-6 \
  --output "$JRE_OUT"

# Ensure owner-write permissions so Tauri bundler can safely copy/overwrite JRE files across builds
chmod -R u+w "$JRE_OUT"

echo "==> 4. Verifying staged resources..."
"$JRE_OUT/bin/java" -version
du -sh "$JRE_OUT" "$BACKEND_OUT/dayflow-zero-backend.jar"
echo "==> Release resources staged successfully in $RESOURCES_DIR"
