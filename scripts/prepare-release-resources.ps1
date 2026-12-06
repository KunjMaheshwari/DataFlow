# DayFlow Zero — Production Release Resource Staging Script (Windows x64)
# Builds the Spring Boot backend JAR and a minimal Java 21 runtime via jlink,
# staging them under apps/desktop/src-tauri/resources/ for Tauri NSIS/MSI bundling.

$ErrorActionPreference = "Stop"

$RootDir = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$BackendDir = Join-Path $RootDir "apps\backend"
$ResourcesDir = Join-Path $RootDir "apps\desktop\src-tauri\resources"
$JreOut = Join-Path $ResourcesDir "jre"
$BackendOut = Join-Path $ResourcesDir "backend"

if (-not $env:JAVA_HOME) {
    throw "JAVA_HOME is not set. Point JAVA_HOME to an Eclipse Temurin 21 JDK installation."
}

$JlinkBin = Join-Path $env:JAVA_HOME "bin\jlink.exe"
if (-not (Test-Path $JlinkBin)) {
    throw "jlink.exe not found at $JlinkBin. Ensure JAVA_HOME points to a Java 21 JDK."
}

Write-Host "==> 1. Building Spring Boot backend JAR..."
& mvn -f (Join-Path $BackendDir "pom.xml") clean package -DskipTests
if ($LASTEXITCODE -ne 0) { throw "Maven package failed." }

$JarSrc = Get-ChildItem -Path (Join-Path $BackendDir "target") -Filter "dayflow-zero-backend-*.jar" |
    Where-Object { $_.Name -notlike "*.original" } |
    Select-Object -First 1

if (-not $JarSrc) {
    throw "Backend executable JAR not found in apps\backend\target"
}

Write-Host "==> 2. Staging backend JAR..."
if (Test-Path $ResourcesDir) { Remove-Item -Recurse -Force $ResourcesDir }
New-Item -ItemType Directory -Force -Path $BackendOut | Out-Null
Copy-Item $JarSrc.FullName (Join-Path $BackendOut "dayflow-zero-backend.jar")

Write-Host "==> 3. Creating minimal Java 21 runtime via jlink..."
$JavaModules = "java.base,java.compiler,java.desktop,java.instrument,java.logging,java.management,java.naming,java.net.http,java.prefs,java.rmi,java.scripting,java.security.jgss,java.security.sasl,java.sql,java.transaction.xa,java.xml,jdk.crypto.ec,jdk.unsupported,jdk.zipfs"

& $JlinkBin `
    --add-modules $JavaModules `
    --strip-debug `
    --no-man-pages `
    --no-header-files `
    --compress=zip-6 `
    --output $JreOut
if ($LASTEXITCODE -ne 0) { throw "jlink failed." }

Write-Host "==> 4. Verifying staged Java runtime..."
& (Join-Path $JreOut "bin\java.exe") -version
Write-Host "==> Release resources staged successfully in $ResourcesDir"
