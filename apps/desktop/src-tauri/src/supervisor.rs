use crate::http_client;
use serde::{Deserialize, Serialize};
use std::io::{BufRead, BufReader, Write};
use std::path::{Path, PathBuf};
use std::process::{Child, ChildStdin, Command, Stdio};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{mpsc, Arc, Mutex};
use std::thread;
use std::time::{Duration, Instant};

pub const MAX_RESTART_ATTEMPTS: u32 = 3;
const STARTUP_TIMEOUT: Duration = Duration::from_secs(30);
const SHUTDOWN_GRACE_PERIOD: Duration = Duration::from_secs(5);

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "lowercase")]
pub enum BackendStatus {
    Starting,
    Ready,
    Restarting,
    Crashed,
    Failed,
    Stopped,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct BackendConnectionInfo {
    pub base_url: Option<String>,
    pub token: Option<String>,
    pub status: BackendStatus,
    pub restart_count: u32,
    pub error: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct ReadyEvent {
    pub event: String,
    pub port: u16,
    pub pid: u64,
    pub version: String,
}

pub type EventEmitter = Arc<dyn Fn(&str, serde_json::Value) + Send + Sync>;

struct SupervisorState {
    child: Option<Child>,
    /// Kept open for the backend's entire lifetime so EOF signals parent death.
    stdin_guard: Option<ChildStdin>,
    port: Option<u16>,
    token: Option<String>,
    status: BackendStatus,
    restart_count: u32,
    error: Option<String>,
}

pub struct BackendSupervisor {
    data_dir: PathBuf,
    java_bin: PathBuf,
    backend_jar: PathBuf,
    allow_dev_origins: bool,
    state: Mutex<SupervisorState>,
    shutting_down: AtomicBool,
    emitter: Mutex<Option<EventEmitter>>,
}

impl BackendSupervisor {
    pub fn new(
        data_dir: PathBuf,
        java_bin: PathBuf,
        backend_jar: PathBuf,
        allow_dev_origins: bool,
    ) -> Self {
        Self {
            data_dir,
            java_bin,
            backend_jar,
            allow_dev_origins,
            state: Mutex::new(SupervisorState {
                child: None,
                stdin_guard: None,
                port: None,
                token: None,
                status: BackendStatus::Starting,
                restart_count: 0,
                error: None,
            }),
            shutting_down: AtomicBool::new(false),
            emitter: Mutex::new(None),
        }
    }

    pub fn set_emitter(&self, emitter: EventEmitter) {
        if let Ok(mut guard) = self.emitter.lock() {
            *guard = Some(emitter);
        }
    }

    pub fn connection_info(&self) -> BackendConnectionInfo {
        let guard = self.state.lock().unwrap();
        BackendConnectionInfo {
            base_url: guard.port.map(|p| format!("http://127.0.0.1:{}", p)),
            token: guard.token.clone(),
            status: guard.status.clone(),
            restart_count: guard.restart_count,
            error: guard.error.clone(),
        }
    }

    pub fn start(&self) -> Result<BackendConnectionInfo, String> {
        self.shutting_down.store(false, Ordering::SeqCst);

        if !self.backend_jar.is_file() {
            let msg = format!(
                "Backend JAR not found at {}. Run 'mvn package' in apps/backend first.",
                self.backend_jar.display()
            );
            self.set_failed(&msg);
            return Err(msg);
        }

        let token = generate_session_token()?;
        let parent_pid = std::process::id();

        let mut cmd = Command::new(&self.java_bin);
        cmd.arg("-Xmx256m")
            .arg("-jar")
            .arg(&self.backend_jar)
            .arg(format!("--dayflow.data-dir={}", self.data_dir.display()))
            .arg("--dayflow.security.token-source=STDIN")
            .arg("--dayflow.lifecycle.watch-stdin-eof=true")
            .arg(format!("--dayflow.lifecycle.parent-pid={}", parent_pid))
            .arg(format!(
                "--dayflow.security.allow-dev-origins={}",
                self.allow_dev_origins
            ))
            .stdin(Stdio::piped())
            .stdout(Stdio::piped())
            .stderr(Stdio::inherit());

        let mut child = cmd.spawn().map_err(|e| {
            let msg = format!(
                "Failed to spawn Java 21 backend using '{}': {}",
                self.java_bin.display(),
                e
            );
            self.set_failed(&msg);
            msg
        })?;

        // Deliver 256-bit token over stdin and KEEP stdin open for the entire backend lifetime
        let mut stdin = child
            .stdin
            .take()
            .ok_or_else(|| "Failed to capture backend stdin pipe".to_string())?;
        writeln!(stdin, "{}", token)
            .and_then(|_| stdin.flush())
            .map_err(|e| format!("Failed to deliver session token to backend stdin: {}", e))?;

        let stdout = child
            .stdout
            .take()
            .ok_or_else(|| "Failed to capture backend stdout pipe".to_string())?;

        // Read stdout lines in a dedicated thread; forward READY event via channel and keep draining
        let (tx, rx) = mpsc::channel::<ReadyEvent>();
        thread::spawn(move || {
            let reader = BufReader::new(stdout);
            let mut ready_sent = false;
            for line in reader.lines().map_while(Result::ok) {
                if !ready_sent {
                    if let Some(ev) = parse_ready_line(&line) {
                        let _ = tx.send(ev);
                        ready_sent = true;
                        continue;
                    }
                }
                eprintln!("[backend] {}", line);
            }
        });

        let ready = rx.recv_timeout(STARTUP_TIMEOUT).map_err(|_| {
            let _ = child.kill();
            let _ = child.wait();
            let msg = "Timed out waiting for Java backend READY event".to_string();
            self.set_failed(&msg);
            msg
        })?;

        // Verify authenticated loopback health before declaring readiness
        let mut healthy = false;
        for _ in 0..10 {
            if let Ok(true) = http_client::check_health(ready.port, &token) {
                healthy = true;
                break;
            }
            thread::sleep(Duration::from_millis(150));
        }

        if !healthy {
            let _ = child.kill();
            let _ = child.wait();
            let msg = format!(
                "Backend announced READY on port {} but failed authenticated health verification",
                ready.port
            );
            self.set_failed(&msg);
            return Err(msg);
        }

        {
            let mut guard = self.state.lock().unwrap();
            guard.child = Some(child);
            guard.stdin_guard = Some(stdin);
            guard.port = Some(ready.port);
            guard.token = Some(token);
            guard.status = BackendStatus::Ready;
            guard.error = None;
        }

        let info = self.connection_info();
        self.emit(
            "backend:ready",
            serde_json::json!({
                "status": "ready",
                "port": ready.port,
                "version": ready.version,
                "restartCount": info.restart_count
            }),
        );
        Ok(info)
    }

    pub fn spawn_watchdog(self: &Arc<Self>) {
        let supervisor = Arc::clone(self);
        thread::spawn(move || {
            let mut last_health_check = Instant::now();
            loop {
                thread::sleep(Duration::from_millis(500));
                if supervisor.shutting_down.load(Ordering::SeqCst) {
                    break;
                }

                let crashed = {
                    let mut guard = supervisor.state.lock().unwrap();
                    if guard.status != BackendStatus::Ready {
                        false
                    } else if let Some(child) = guard.child.as_mut() {
                        match child.try_wait() {
                            Ok(Some(_exit)) => true,
                            Ok(None) => false,
                            Err(_) => true,
                        }
                    } else {
                        false
                    }
                };

                let health_failed = if !crashed && last_health_check.elapsed() >= Duration::from_secs(15) {
                    last_health_check = Instant::now();
                    let (port_opt, token_opt, is_ready) = {
                        let guard = supervisor.state.lock().unwrap();
                        (
                            guard.port,
                            guard.token.clone(),
                            guard.status == BackendStatus::Ready,
                        )
                    };
                    if is_ready {
                        match (port_opt, token_opt) {
                            (Some(p), Some(t)) => !matches!(http_client::check_health(p, &t), Ok(true)),
                            _ => false,
                        }
                    } else {
                        false
                    }
                } else {
                    false
                };

                if (crashed || health_failed) && !supervisor.shutting_down.load(Ordering::SeqCst) {
                    supervisor.handle_unexpected_crash();
                }
            }
        });
    }

    fn handle_unexpected_crash(&self) {
        let attempt = {
            let mut guard = self.state.lock().unwrap();
            // Clean up dead/unresponsive child handles
            guard.stdin_guard = None;
            if let Some(mut c) = guard.child.take() {
                let _ = c.kill();
                let _ = c.wait();
            }
            guard.port = None;
            guard.token = None;
            guard.status = BackendStatus::Crashed;
            guard.restart_count += 1;
            guard.restart_count
        };

        self.emit(
            "backend:crashed",
            serde_json::json!({
                "attempt": attempt,
                "maxAttempts": MAX_RESTART_ATTEMPTS
            }),
        );

        if attempt > MAX_RESTART_ATTEMPTS {
            let msg = format!(
                "Local backend crashed and exceeded {} automatic restart attempts.",
                MAX_RESTART_ATTEMPTS
            );
            self.set_failed(&msg);
            self.emit("backend:failed", serde_json::json!({ "error": msg }));
            return;
        }

        {
            let mut guard = self.state.lock().unwrap();
            guard.status = BackendStatus::Restarting;
        }

        let backoff_secs = 1u64 << (attempt - 1); // 1s, 2s, 4s
        thread::sleep(Duration::from_secs(backoff_secs));

        if self.shutting_down.load(Ordering::SeqCst) {
            return;
        }

        if let Err(err) = self.start() {
            if attempt >= MAX_RESTART_ATTEMPTS {
                self.emit("backend:failed", serde_json::json!({ "error": err }));
            }
        }
    }

    pub fn restart(&self) -> Result<BackendConnectionInfo, String> {
        self.shutdown_child_only();
        {
            let mut guard = self.state.lock().unwrap();
            guard.restart_count = 0;
            guard.status = BackendStatus::Starting;
            guard.error = None;
        }
        self.start()
    }

    pub fn shutdown(&self) {
        self.shutting_down.store(true, Ordering::SeqCst);
        self.shutdown_child_only();
        let mut guard = self.state.lock().unwrap();
        guard.status = BackendStatus::Stopped;
    }

    fn shutdown_child_only(&self) {
        let (port_opt, token_opt, mut child_opt) = {
            let mut guard = self.state.lock().unwrap();
            // Drop stdin_guard to signal EOF to parent watchdog as well
            guard.stdin_guard = None;
            let p = guard.port.take();
            let t = guard.token.take();
            let c = guard.child.take();
            (p, t, c)
        };

        if let (Some(port), Some(token)) = (port_opt, token_opt) {
            let _ = http_client::request_shutdown(port, &token);
        }

        if let Some(ref mut child) = child_opt {
            let deadline = Instant::now() + SHUTDOWN_GRACE_PERIOD;
            loop {
                match child.try_wait() {
                    Ok(Some(_)) => return,
                    Ok(None) => {
                        if Instant::now() >= deadline {
                            let _ = child.kill();
                            let _ = child.wait();
                            return;
                        }
                        thread::sleep(Duration::from_millis(100));
                    }
                    Err(_) => return,
                }
            }
        }
    }

    fn set_failed(&self, message: &str) {
        let mut guard = self.state.lock().unwrap();
        guard.status = BackendStatus::Failed;
        guard.error = Some(message.to_string());
    }

    fn emit(&self, event_name: &str, payload: serde_json::Value) {
        if let Ok(guard) = self.emitter.lock() {
            if let Some(ref emit_fn) = *guard {
                emit_fn(event_name, payload);
            }
        }
    }

    #[cfg(test)]
    fn force_kill_child_for_test(&self) {
        let mut guard = self.state.lock().unwrap();
        if let Some(child) = guard.child.as_mut() {
            let _ = child.kill();
        }
    }
}

pub fn generate_session_token() -> Result<String, String> {
    let mut bytes = [0u8; 32];
    getrandom::fill(&mut bytes).map_err(|e| format!("CSPRNG failure: {}", e))?;
    let mut hex = String::with_capacity(64);
    for b in bytes {
        use std::fmt::Write;
        let _ = write!(&mut hex, "{:02x}", b);
    }
    Ok(hex)
}

pub fn parse_ready_line(line: &str) -> Option<ReadyEvent> {
    let trimmed = line.trim();
    if !trimmed.starts_with('{') || !trimmed.contains("\"READY\"") {
        return None;
    }
    let ev: ReadyEvent = serde_json::from_str(trimmed).ok()?;
    if ev.event == "READY" && ev.port > 0 {
        Some(ev)
    } else {
        None
    }
}

pub fn resolve_java_bin(resource_dir: Option<&Path>) -> PathBuf {
    if let Ok(explicit) = std::env::var("DAYFLOW_JAVA_BIN") {
        if !explicit.trim().is_empty() {
            return PathBuf::from(explicit);
        }
    }

    // 1. Bundled jlink JRE inside release application resources
    if let Some(res) = resource_dir {
        let bundled = if cfg!(windows) {
            res.join("jre").join("bin").join("java.exe")
        } else {
            res.join("jre").join("bin").join("java")
        };
        if bundled.is_file() {
            return bundled;
        }
    }

    // 2. Explicit JAVA_HOME
    if let Ok(java_home) = std::env::var("JAVA_HOME") {
        let candidate = PathBuf::from(java_home).join("bin").join(if cfg!(windows) {
            "java.exe"
        } else {
            "java"
        });
        if candidate.is_file() {
            return candidate;
        }
    }

    // 3. macOS Homebrew OpenJDK 21 / Temurin 21 conventional paths
    #[cfg(target_os = "macos")]
    {
        let mac_candidates = [
            "/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home/bin/java",
            "/usr/local/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home/bin/java",
            "/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home/bin/java",
        ];
        for path in mac_candidates {
            let p = PathBuf::from(path);
            if p.is_file() {
                return p;
            }
        }
    }

    PathBuf::from(if cfg!(windows) { "java.exe" } else { "java" })
}

pub fn resolve_backend_jar(resource_dir: Option<&Path>) -> PathBuf {
    if let Ok(explicit) = std::env::var("DAYFLOW_BACKEND_JAR") {
        if !explicit.trim().is_empty() {
            return PathBuf::from(explicit);
        }
    }

    if let Some(res) = resource_dir {
        let bundled = res.join("backend").join("dayflow-zero-backend.jar");
        if bundled.is_file() {
            return bundled;
        }
    }

    // Development monorepo lookup relative to src-tauri manifest or current dir
    let dev_candidates = [
        PathBuf::from(env!("CARGO_MANIFEST_DIR"))
            .join("..")
            .join("..")
            .join("backend")
            .join("target")
            .join("dayflow-zero-backend-1.0.0.jar"),
        PathBuf::from("apps/backend/target/dayflow-zero-backend-1.0.0.jar"),
        PathBuf::from("../backend/target/dayflow-zero-backend-1.0.0.jar"),
        PathBuf::from(env!("CARGO_MANIFEST_DIR"))
            .join("..")
            .join("..")
            .join("backend")
            .join("target")
            .join("dayflow-zero-backend-0.1.0-SNAPSHOT.jar"),
        PathBuf::from("apps/backend/target/dayflow-zero-backend-0.1.0-SNAPSHOT.jar"),
        PathBuf::from("../backend/target/dayflow-zero-backend-0.1.0-SNAPSHOT.jar"),
    ];
    for candidate in dev_candidates {
        if candidate.is_file() {
            return candidate;
        }
    }

    PathBuf::from("apps/backend/target/dayflow-zero-backend-1.0.0.jar")
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::fs;

    #[test]
    fn should_generate_unique_256bit_hex_tokens() {
        let t1 = generate_session_token().expect("token 1");
        let t2 = generate_session_token().expect("token 2");
        assert_eq!(t1.len(), 64);
        assert_eq!(t2.len(), 64);
        assert_ne!(t1, t2);
        assert!(t1.chars().all(|c| c.is_ascii_hexdigit()));
    }

    #[test]
    fn should_parse_ready_json_event() {
        let line = r#"{"event":"READY","port":51234,"pid":9999,"version":"0.1.0"}"#;
        let ev = parse_ready_line(line).expect("should parse READY event");
        assert_eq!(ev.port, 51234);
        assert_eq!(ev.pid, 9999);
        assert_eq!(ev.version, "0.1.0");
        assert!(parse_ready_line("INFO Starting Spring Boot").is_none());
    }

    #[test]
    fn should_launch_real_backend_verify_health_recover_from_crash_and_shutdown() {
        let jar = resolve_backend_jar(None);
        assert!(
            jar.is_file(),
            "Backend JAR must exist at {} for supervisor integration test",
            jar.display()
        );
        let java = resolve_java_bin(None);
        let data_dir = std::env::temp_dir().join(format!(
            "dayflow-supervisor-int-{}",
            std::process::id()
        ));
        let _ = fs::remove_dir_all(&data_dir);

        let supervisor = Arc::new(BackendSupervisor::new(data_dir.clone(), java, jar, false));

        // 1. Start backend, deliver token over stdin, receive READY, verify health
        let initial = supervisor.start().expect("backend should start cleanly");
        assert_eq!(initial.status, BackendStatus::Ready);
        let initial_url = initial.base_url.clone().expect("base_url set");
        let initial_token = initial.token.clone().expect("token set");
        assert_eq!(initial_token.len(), 64);

        // 2. Start watchdog and simulate unexpected backend crash (SIGKILL)
        supervisor.spawn_watchdog();
        supervisor.force_kill_child_for_test();

        // Wait up to 20s for automatic crash detection + backoff + restart
        let deadline = Instant::now() + Duration::from_secs(20);
        let mut recovered = false;
        while Instant::now() < deadline {
            let info = supervisor.connection_info();
            if info.status == BackendStatus::Ready && info.restart_count >= 1 {
                assert_ne!(
                    info.token.as_deref(),
                    Some(initial_token.as_str()),
                    "restarted backend must use a fresh session token"
                );
                assert!(info.base_url.is_some());
                assert_ne!(initial_url, "");
                recovered = true;
                break;
            }
            thread::sleep(Duration::from_millis(250));
        }
        assert!(recovered, "supervisor must detect crash and recover backend automatically");

        // 3. Graceful shutdown
        supervisor.shutdown();
        let after = supervisor.connection_info();
        assert_eq!(after.status, BackendStatus::Stopped);
        assert!(after.base_url.is_none());
        assert!(after.token.is_none());

        let _ = fs::remove_dir_all(&data_dir);
    }
}
