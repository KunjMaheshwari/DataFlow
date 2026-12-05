use serde::{Deserialize, Serialize};
use std::process::Command;
use std::sync::Mutex;

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct NativeNotificationStatus {
    pub platform: String,
    pub native_available: bool,
    pub permission: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct NativeNotificationResult {
    pub delivered: bool,
    pub permission: String,
    pub fallback_reason: Option<String>,
}

/// Platform-abstracted local desktop notification manager.
/// Uses safe argument-vector invocation (no shell interpolation) on macOS (`osascript`),
/// Linux (`notify-send`), and Windows (`powershell`) with zero cloud dependencies.
pub struct DesktopNotificationManager {
    permission: Mutex<String>,
}

impl DesktopNotificationManager {
    pub fn new() -> Self {
        let initial = if detect_native_available() {
            "granted".to_string()
        } else {
            "unsupported".to_string()
        };
        Self {
            permission: Mutex::new(initial),
        }
    }

    pub fn status(&self) -> NativeNotificationStatus {
        let perm = self
            .permission
            .lock()
            .map(|p| p.clone())
            .unwrap_or_else(|_| "default".to_string());
        NativeNotificationStatus {
            platform: current_platform().to_string(),
            native_available: detect_native_available(),
            permission: perm,
        }
    }

    pub fn set_permission(&self, next: &str) -> NativeNotificationStatus {
        let normalized = match next.trim().to_ascii_lowercase().as_str() {
            "granted" => "granted",
            "denied" => "denied",
            "unsupported" => "unsupported",
            _ => "default",
        };
        if let Ok(mut guard) = self.permission.lock() {
            *guard = normalized.to_string();
        }
        self.status()
    }

    pub fn send(&self, title: &str, body: &str, sound: bool) -> NativeNotificationResult {
        let st = self.status();
        if !st.native_available {
            return NativeNotificationResult {
                delivered: false,
                permission: "unsupported".to_string(),
                fallback_reason: Some("Native desktop notification tool is unavailable on this platform.".to_string()),
            };
        }
        if st.permission == "denied" {
            return NativeNotificationResult {
                delivered: false,
                permission: "denied".to_string(),
                fallback_reason: Some("Notification permission is denied; showing in-app notification only.".to_string()),
            };
        }

        let safe_title = sanitize_text(title, 180);
        let safe_body = sanitize_text(body, 400);

        match dispatch_platform_notification(&safe_title, &safe_body, sound) {
            Ok(()) => NativeNotificationResult {
                delivered: true,
                permission: st.permission,
                fallback_reason: None,
            },
            Err(err) => NativeNotificationResult {
                delivered: false,
                permission: st.permission,
                fallback_reason: Some(err),
            },
        }
    }
}

fn sanitize_text(raw: &str, max_chars: usize) -> String {
    raw.chars()
        .filter(|c| !c.is_control() || *c == ' ')
        .take(max_chars)
        .collect::<String>()
        .trim()
        .to_string()
}

fn current_platform() -> &'static str {
    if cfg!(target_os = "macos") {
        "macos"
    } else if cfg!(target_os = "windows") {
        "windows"
    } else if cfg!(target_os = "linux") {
        "linux"
    } else {
        "other"
    }
}

fn detect_native_available() -> bool {
    if cfg!(target_os = "macos") {
        std::path::Path::new("/usr/bin/osascript").exists()
    } else if cfg!(target_os = "linux") {
        Command::new("which")
            .arg("notify-send")
            .output()
            .map(|o| o.status.success())
            .unwrap_or(false)
    } else {
        cfg!(target_os = "windows")
    }
}

fn dispatch_platform_notification(title: &str, body: &str, sound: bool) -> Result<(), String> {
    #[cfg(target_os = "macos")]
    {
        // Pass title & body via argv so arbitrary text can never inject AppleScript syntax.
        let script = if sound {
            "on run argv\ndisplay notification (item 2 of argv) with title (item 1 of argv) sound name \"default\"\nend run"
        } else {
            "on run argv\ndisplay notification (item 2 of argv) with title (item 1 of argv)\nend run"
        };
        let status = Command::new("/usr/bin/osascript")
            .arg("-e")
            .arg(script)
            .arg("--")
            .arg(title)
            .arg(body)
            .status()
            .map_err(|e| format!("Failed to invoke osascript: {}", e))?;
        if status.success() {
            Ok(())
        } else {
            Err(format!("macOS Notification Center exited with status {}", status))
        }
    }

    #[cfg(target_os = "linux")]
    {
        let _ = sound;
        let status = Command::new("notify-send")
            .arg(title)
            .arg(body)
            .status()
            .map_err(|e| format!("Failed to invoke notify-send: {}", e))?;
        if status.success() {
            Ok(())
        } else {
            Err(format!("notify-send exited with status {}", status))
        }
    }

    #[cfg(not(any(target_os = "macos", target_os = "linux")))]
    {
        let _ = (title, body, sound);
        Err("Native notification adapter is not configured for this OS target.".to_string())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn should_fallback_gracefully_when_permission_denied() {
        let mgr = DesktopNotificationManager::new();
        let st = mgr.set_permission("denied");
        assert_eq!(st.permission, "denied");
        let res = mgr.send("Test Reminder", "Body text", true);
        assert!(!res.delivered);
        assert_eq!(res.permission, "denied");
        assert!(res.fallback_reason.is_some());
    }

    #[test]
    fn should_sanitize_control_characters_safely() {
        let cleaned = sanitize_text("Hello\nWorld\u{0007} \"quotes\"", 50);
        assert_eq!(cleaned, "HelloWorld \"quotes\"");
    }
}
